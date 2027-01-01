package com.veyra.windows.data.playback

import com.veyra.windows.data.iptv.ProviderLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.concurrent.TimeUnit

/**
 * Wat een aanbieder stuurde in plaats van de zender (Apple: `LiveRefusal`, `f276f375`).
 *
 * Bij snel zappen telt een paneel de vorige zender soms nog een paar tellen als bezet en antwoordt
 * het met een foutstatus, een lege verbinding, een regel tekst of een kort filmpje. Even later
 * speelt dezelfde zender gewoon. Zonder dit onderscheid gaf de speler na één weigering op en
 * schakelde hij meteen door naar een andere aanbieder.
 */
sealed class LiveRefusal {
    data class Status(val code: Int) : LiveRefusal()
    data object Empty : LiveRefusal()
    data object Text : LiveRefusal()
    data object Clip : LiveRefusal()

    /**
     * Hoe lang wachten vóór een volgende poging; `null` als nog eens vragen niets oplevert.
     *
     * Een bezette plek komt in seconden vrij, dus daar vier keer kort achter elkaar. Bij een
     * serverfout, een weigering zonder reden of een mededeling één keer: het kan toeval zijn, maar
     * de kijker hoort er niet op te wachten.
     */
    fun pauseAfterAttempts(attempts: Int): Long? {
        val pauses: List<Long> = when (this) {
            Empty, Text -> listOf(500L, 1_000L, 1_000L, 1_500L)
            is Status -> when (code) {
                429, 458, 503, 509 -> listOf(500L, 1_000L, 1_000L, 1_500L)
                403, 406 -> listOf(800L)
                in 500..599 -> listOf(800L)
                else -> emptyList()
            }
            Clip -> listOf(800L)
        }
        return pauses.getOrNull(attempts)
    }

    /** Of dit over het account gaat (bezet, geweigerd) en dus niets zegt over deze ene zender. */
    val isAboutAccount: Boolean
        get() = this !is Status || code in ACCOUNT_CODES

    /** Hetzelfde in het woord dat de hub voor zo'n uitkomst gebruikt (`livesource.Outcome`), voor de metingen. */
    fun outcomeWord(archive: Boolean): String = when {
        this is Status && code in setOf(404, 410) -> if (archive) "archive_missing" else "channel_missing"
        this is Status && code == 401 -> "provider_auth"
        archive -> "archive_refused"
        this is Status && code == 403 -> "provider_auth"
        this is Status && code in 500..599 && code !in ACCOUNT_CODES -> "provider_unreachable"
        this is Status && code !in ACCOUNT_CODES -> "unknown"
        else -> "provider_throttled"
    }

    /** Hetzelfde in de foutklassen van het gebeurtenissencontract. */
    val errorClass: String
        get() = when {
            this !is Status -> "http_upstream"
            code == 401 || code == 403 -> "http_auth"
            // Bezet: het account mag niet meer kijkers tegelijk.
            code in ACCOUNT_CODES -> "http_rate_limited"
            else -> "http_upstream"
        }

    /** Voor het logboek; nooit de inhoud van het antwoord, daar kan een adres in staan. */
    val text: String
        get() = when (this) {
            is Status -> "de aanbieder weigert met status $code"
            Empty -> "de aanbieder sloot de verbinding zonder beeld"
            Text -> "de aanbieder stuurt een tekst in plaats van de zender"
            Clip -> "de aanbieder stuurt een bestand in plaats van de zender"
        }

    companion object {
        /** Tekst boven deze maat is geen mededeling meer. */
        const val NOTICE_LIMIT: Int = 64 * 1024

        private val ACCOUNT_CODES = setOf(401, 403, 429, 458, 503, 509)

        /**
         * Leest de weigering af aan wat de aanbieder antwoordde. `null` als het om iets anders gaat
         * (een echte zender, een afspeellijst of een server die nog bezig is).
         */
        fun read(status: Int?, bytes: ByteArray, finished: Boolean): LiveRefusal? {
            if (status != null && status >= 400) return Status(status)
            if (isPlainFile(bytes) == true) return Clip
            if (!finished) return null
            if (bytes.isEmpty()) return Empty
            if (bytes.size <= NOTICE_LIMIT && isNotice(bytes)) return Text
            return null
        }

        /** Leesbare tekst die geen afspeellijst is. */
        fun isNotice(bytes: ByteArray): Boolean {
            if (bytes.isEmpty() || bytes[0] == 0x47.toByte()) return false
            val head = bytes.copyOfRange(0, minOf(bytes.size, 512))
            val text = decodeStrictUtf8(head) ?: return false
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return false
            if (trimmed.startsWith("#EXT") || trimmed.startsWith("\uFEFF#EXT")) return false
            return trimmed.none { it.code < 0x20 && it != '\n' && it != '\r' && it != '\t' }
        }

        /**
         * Of deze eerste bytes van een gewoon MP4-bestand zijn (Apple:
         * `FragmentedMP4StreamDemuxer.isPlainFile`). `null` als dat hieraan nog niet te zien is.
         */
        fun isPlainFile(bytes: ByteArray): Boolean? {
            var at = 0
            while (bytes.size - at >= 8) {
                val size = ((bytes[at].toLong() and 0xFF) shl 24) or
                    ((bytes[at + 1].toLong() and 0xFF) shl 16) or
                    ((bytes[at + 2].toLong() and 0xFF) shl 8) or
                    (bytes[at + 3].toLong() and 0xFF)
                val type = ascii(bytes, at + 4, 4) ?: return null
                val remaining = bytes.size - at
                when (type) {
                    "ftyp", "styp", "free", "skip", "wide" -> {
                        if (size < 8 || size > remaining) return null
                        at += size.toInt()
                    }
                    "mdat" -> return true
                    "moof" -> return false
                    "moov" -> {
                        if (containsAscii(bytes, at, bytes.size - at, "mvex")) return false
                        return if (size >= 8 && size <= remaining) true else null
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun ascii(bytes: ByteArray, offset: Int, length: Int): String? {
            if (offset < 0 || length < 0 || offset + length > bytes.size) return null
            val chars = CharArray(length)
            for (i in 0 until length) {
                val value = bytes[offset + i].toInt() and 0xFF
                if (value < 0x20 || value > 0x7E) return null
                chars[i] = value.toChar()
            }
            return String(chars)
        }

        private fun containsAscii(bytes: ByteArray, start: Int, length: Int, needle: String): Boolean {
            if (length < needle.length) return false
            val end = start + length - needle.length
            var at = start
            while (at <= end) {
                if (ascii(bytes, at, needle.length) == needle) return true
                at++
            }
            return false
        }

        private fun decodeStrictUtf8(bytes: ByteArray): String? {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            return runCatching { decoder.decode(ByteBuffer.wrap(bytes)).toString() }.getOrNull()
        }
    }
}

/**
 * Kijkt na een mislukte start wat de aanbieder antwoordde. Een korte eigen aanvraag, zodat de
 * speler zelf niet opnieuw een decoder hoeft te starten om te zien dat er een tekst of filmpje kwam.
 *
 * Sluit de kijker de speler, dan breekt de aanvraag meteen af: anders hield hij de verbinding nog tot
 * vier tellen bezet terwijl de volgende zender al startte.
 */
object LiveRefusalProbe {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .callTimeout(4, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun examine(
        url: String,
        headers: Map<String, String> = emptyMap(),
        http: OkHttpClient = client,
        /** De kijkbeurt van de speler die net losliet: ook deze korte aanvraag is voor een aanbieder een verbinding. */
        viewing: ProviderLine.Viewing? = null,
    ): LiveRefusal? {
        val request = try {
            Request.Builder().url(url).get()
        } catch (_: IllegalArgumentException) {
            return null
        }
        for ((key, value) in headers) {
            if (key.isBlank() || value.isBlank()) continue
            if (key.any { it == '\r' || it == '\n' } || value.any { it == '\r' || it == '\n' }) continue
            runCatching { request.header(key, value) }
        }
        val call = http.newCall(request.build())
        return coroutineScope {
            val answer = async(Dispatchers.IO) {
                val line = ProviderLine.shared
                val hold = try {
                    if (viewing == null) null else line.take(url, viewing) { !isActive }
                } catch (_: IOException) {
                    return@async null
                }
                try {
                    read(call)
                } finally {
                    hold?.let(line::give)
                }
            }
            try {
                answer.await()
            } catch (cancelled: CancellationException) {
                call.cancel()
                throw cancelled
            }
        }
    }

    private fun read(call: Call): LiveRefusal? {
        return try {
            call.execute().use { response ->
                if (!response.isSuccessful) return LiveRefusal.Status(response.code)
                val body = response.body ?: return LiveRefusal.Empty
                val output = ByteArrayOutputStream()
                val input = body.byteStream()
                val buffer = ByteArray(2048)
                var finished = false
                try {
                    while (output.size() <= LiveRefusal.NOTICE_LIMIT) {
                        val read = input.read(buffer)
                        if (read < 0) {
                            finished = true
                            break
                        }
                        if (read == 0) continue
                        output.write(buffer, 0, read)
                        val bytes = output.toByteArray()
                        // Een zender in MPEG-TS begint met 0x47, een playlist met #EXT; die hoeven
                        // niet verder te worden binnengehaald.
                        if (bytes[0] == 0x47.toByte()) return null
                        if (bytes.size >= 4 && isExtPlaylist(bytes)) return null
                        val plain = LiveRefusal.isPlainFile(bytes)
                        if (plain == true) return LiveRefusal.Clip
                        if (plain == false) return null
                    }
                } catch (_: IOException) {
                    // De verbinding bleef hangen na de eerste bytes: beoordeel wat er al is.
                    val bytes = output.toByteArray()
                    if (bytes.isNotEmpty() && LiveRefusal.isNotice(bytes)) return LiveRefusal.Text
                    return null
                }
                LiveRefusal.read(status = response.code, bytes = output.toByteArray(), finished = finished)
            }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun isExtPlaylist(bytes: ByteArray): Boolean {
        val prefix = String(bytes, 0, minOf(bytes.size, 4), Charsets.US_ASCII)
        return prefix == "#EXT"
    }
}
