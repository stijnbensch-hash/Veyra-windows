package com.veyra.windows.data.lighting

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.NetworkInterface

/** Een gevonden bridge: naam en adres, nog niet gekoppeld. */
data class HueFoundBridge(val name: String, val host: String)

/**
 * Zoekt bridges op het eigen netwerk via mDNS `_hue._tcp` (Apple: `HueBridgeDiscovery`, Google TV:
 * `lighting/HueBridgeDiscovery.kt`). Alleen lokaal; er gaat niets naar een externe dienst.
 *
 * Op Windows en macOS levert de JVM geen mDNS-browser; daarom verstuurt dit zelf een DNS-SD-vraag naar
 * 224.0.0.251:5353 (of de eigen netwerkinterface) en leest de antwoorden (PTR, SRV en A). Lukt dat niet — een
 * firewall die multicast tegenhoudt — dan blijft het adres zelf invullen in Instellingen > Verlichting altijd werken.
 */
class HueBridgeDiscovery {
    private val foundFlow = MutableStateFlow<List<HueFoundBridge>>(emptyList())
    private val searchingFlow = MutableStateFlow(false)
    val found: StateFlow<List<HueFoundBridge>> get() = foundFlow
    val isSearching: StateFlow<Boolean> get() = searchingFlow

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var socket: MulticastSocket? = null

    fun start() {
        stop()
        foundFlow.value = emptyList()
        searchingFlow.value = true
        job = scope.launch {
            var ms = runCatching { openSocket() }.getOrNull()
            if (ms == null) {
                searchingFlow.value = false
                return@launch
            }
            socket = ms
            val query = queryPacket(SERVICE)
            val target = InetAddress.getByName(GROUP)
            try {
                // Drie rondes van een seconde: UDP is verliesbaar en de bridge antwoordt niet altijd op de eerste.
                for (round in 0 until REPEAT) {
                    if (ms.isClosed || !isActiveCoroutine()) return@launch
                    runCatching { ms.send(DatagramPacket(query, query.size, java.net.InetSocketAddress(target, PORT))) }
                    val until = System.nanoTime() / 1_000_000L + 1_000L
                    while (System.nanoTime() / 1_000_000L < until && !ms.isClosed && isActiveCoroutine()) {
                        val buffer = ByteArray(4096)
                        val packet = DatagramPacket(buffer, buffer.size)
                        runCatching {
                            ms.soTimeout = 250
                            ms.receive(packet)
                        }.onSuccess {
                            val parsed = parseResponse(buffer.copyOf(packet.length))
                            if (parsed.isNotEmpty()) addAll(parsed)
                        }
                    }
                    if (foundFlow.value.isNotEmpty() && round == 0) break
                }
            } finally {
                runCatching { ms.close() }
                socket = null
                searchingFlow.value = false
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        runCatching { socket?.close() }
        socket = null
        searchingFlow.value = false
    }

    private fun isActiveCoroutine(): Boolean = job?.isActive == true

    @Synchronized
    private fun addAll(bridges: List<HueFoundBridge>) {
        var current = foundFlow.value
        for (bridge in bridges) {
            if (current.none { it.host == bridge.host }) current = current + bridge
        }
        foundFlow.value = current
    }

    private fun openSocket(): MulticastSocket {
        // Eerst reuseAddress, dan pas binden: anders kan de mDNS-dienst van Windows poort 5353 al bezet houden.
        val ms = MulticastSocket(null)
        ms.reuseAddress = true
        ms.timeToLive = 255
        ms.bind(java.net.InetSocketAddress(PORT))
        val group = InetAddress.getByName(GROUP)
        var joined = false
        // Op Windows hangt multicast aan één netwerkkaart; join op elke actieve IPv4-kaart met multicast.
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }.getOrDefault(emptyList())
        for (nif in interfaces) {
            if (!nif.isUp || nif.isLoopback) continue
            val hasIpv4 = nif.inetAddresses.toList().any { it.address.size == 4 }
            if (!hasIpv4) continue
            val ok = runCatching { ms.joinGroup(java.net.InetSocketAddress(group, PORT), nif) }.isSuccess
            if (ok) joined = true
        }
        if (!joined) runCatching { ms.joinGroup(group) }
        return ms
    }

    companion object {
        private const val GROUP = "224.0.0.251"
        private const val PORT = 5353
        private const val SERVICE = "_hue._tcp.local"
        private const val REPEAT = 3

        /** De mDNS-vraag: kop met één PTR-vraag voor `_hue._tcp.local`, unicast-antwoord gevraagd (QU-bit). */
        fun queryPacket(service: String = SERVICE): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(0); out.write(0) // id 0 (mDNS)
            out.write(0) // flags: standaardvraag
            out.write(0)
            out.write(0); out.write(1) // 1 vraag
            out.write(0); out.write(0) // geen antwoord
            out.write(0); out.write(0) // geen autoriteit
            out.write(0); out.write(0) // geen extra
            for (label in service.split('.')) {
                if (label.isEmpty()) continue
                val bytes = label.toByteArray(Charsets.UTF_8)
                out.write(bytes.size)
                out.write(bytes)
            }
            out.write(0)
            out.write(0); out.write(0x0C) // type PTR
            out.write(0); out.write(1) // klasse IN
            return out.toByteArray()
        }

        /**
         * Leest de antwoorden uit een mDNS-pakket en geeft de bridges terug waarvan het adres bekend is.
         * Namen met compressie (`0xC0`-verwijzing) worden gevolgd.
         */
        fun parseResponse(data: ByteArray): List<HueFoundBridge> {
            if (data.size < 12) return emptyList()
            val qd = u16(data, 4)
            val an = u16(data, 6)
            val ns = u16(data, 8)
            val ar = u16(data, 10)
            var cursor = 12
            repeat(qd) {
                val (_, next) = readName(data, cursor) ?: return emptyList()
                cursor = next + 4
                if (cursor > data.size) return emptyList()
            }
            val ptr = LinkedHashMap<String, String>() // dienstnaam (volledig) -> instantienaam (volledig)
            val srv = LinkedHashMap<String, String>() // instantienaam -> target host
            val addresses = LinkedHashMap<String, String>() // host -> IPv4
            val records = an + ns + ar
            for (record in 0 until records) {
                val parsedName = readName(data, cursor) ?: break
                val name = parsedName.first
                cursor = parsedName.second
                if (cursor + 10 > data.size) break
                val type = u16(data, cursor)
                val rdLength = u16(data, cursor + 8)
                val rdStart = cursor + 10
                val rdEnd = rdStart + rdLength
                if (rdEnd > data.size) break
                when (type) {
                    0x0C -> { // PTR
                        val target = readName(data, rdStart)?.first
                        if (target != null) ptr[name] = target
                    }
                    0x21 -> { // SRV
                        if (rdLength >= 6) {
                            val target = readName(data, rdStart + 6)?.first
                            if (target != null) srv[name] = target
                        }
                    }
                    0x01 -> { // A
                        if (rdLength == 4) {
                            addresses[name] = "${data[rdStart].toInt() and 0xFF}.${data[rdStart + 1].toInt() and 0xFF}." +
                                "${data[rdStart + 2].toInt() and 0xFF}.${data[rdStart + 3].toInt() and 0xFF}"
                        }
                    }
                }
                cursor = rdEnd
            }
            val out = ArrayList<HueFoundBridge>()
            for ((service, instance) in ptr) {
                if (!service.lowercase().startsWith(SERVICE.lowercase())) continue
                val hostName = srv[instance] ?: continue
                val ip = addresses[hostName]
                    ?: runCatching { InetAddress.getByName(hostName.trimEnd('.')).hostAddress }.getOrNull()
                    ?: continue
                if (ip.contains(':')) continue // IPv4 eerst: de bridge-API werkt met een gewoon adres
                val label = instance.substringBefore("._hue._tcp.local", instance).substringBefore('.')
                val name = label.ifEmpty { "Hue Bridge" }
                out += HueFoundBridge(name, ip)
            }
            return out
        }

        private fun u16(data: ByteArray, offset: Int): Int =
            ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

        private fun readName(data: ByteArray, start: Int): Pair<String, Int>? {
            val labels = ArrayList<String>()
            var cursor = start
            var after = -1
            var guard = 0
            while (cursor < data.size && guard++ < 128) {
                val len = data[cursor].toInt() and 0xFF
                if (len == 0) {
                    if (after < 0) after = cursor + 1
                    break
                }
                if ((len and 0xC0) == 0xC0) {
                    if (cursor + 1 >= data.size) return null
                    val pointer = ((len and 0x3F) shl 8) or (data[cursor + 1].toInt() and 0xFF)
                    if (after < 0) after = cursor + 2
                    cursor = pointer
                    continue
                }
                if (cursor + 1 + len > data.size) return null
                labels += String(data, cursor + 1, len, Charsets.UTF_8)
                cursor += 1 + len
            }
            if (after < 0) after = cursor
            return labels.joinToString(".") to after
        }
    }
}
