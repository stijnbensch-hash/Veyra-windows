package com.veyra.windows.data.iptv

import com.veyra.windows.data.AppPaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.URI
import java.net.URLDecoder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.ZoneId
import kotlin.math.abs

/**
 * Wat het paneel van een Xtream-account over zichzelf zegt (Apple: `IPTVProviderClock` en
 * `IPTVConnectionLimit`).
 *
 * - Zijn klok en tijdzone: de gids is op de klok van de aanbieder gemaakt, en het adres van een
 *   terugkijkuitzending bevat die tijd. Loopt de klok voor of achter, of staat het paneel in een
 *   andere tijdzone dan deze pc, dan begon terugkijken naast het programma. Minder dan een halve
 *   minuut verschil is gewone speling.
 * - Hoeveel stromen het account tegelijk mag openen (`max_connections`). Wie er meer opent, ziet de
 *   verbinding geweigerd of een andere afgebroken worden.
 *
 * Het is één klein verzoek, hooguit eens per uur en alleen als Live tv opent; er gaat geen zender
 * voor open. Bewaard onder een afdruk van gebruiker en wachtwoord, nooit het adres zelf. Het hoofdadres, het
 * reserveadres en de server waar een aanbieder naar doorstuurt zijn voor hem hetzelfde abonnement; per adres
 * geteld konden er twee stromen naast elkaar open.
 */
class IptvAccounts(
    private val path: Path? = AppPaths.dataDir().resolve("iptv-accounts.json"),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    companion object {
        const val VALID_MS = 60 * 60_000L
        const val SKEW_THRESHOLD_MS = 30_000L
        private const val TIMEOUT_MS = 8_000L

        /** Een eigen mediaserver stuurt alleen door; daar vult Multiview gewoon zijn vakken (Apple: 4). */
        private const val OWN_SERVER_MAXIMUM = 4

        private val KINDS = setOf("live", "timeshift", "movie", "series")

        val shared: IptvAccounts by lazy { IptvAccounts() }
    }

    @Serializable
    private data class Entry(
        val timeZoneId: String? = null,
        val skewMs: Long = 0L,
        val maxConnections: Int = 0,
        val savedAt: Long = 0L,
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val entries = HashMap<String, Entry>()
    private val asking = HashSet<String>()

    /** De adressen van de gekoppelde mediaservers, als `host:poort`. */
    @Volatile
    private var ownServers: Set<String> = emptySet()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        runCatching {
            val file = path ?: return@runCatching
            if (Files.exists(file)) entries.putAll(json.decodeFromString<Map<String, Entry>>(Files.readString(file)))
        }
    }

    /** Vraagt op de achtergrond wat ouder is dan een uur; de gids wacht hier nooit op. */
    fun refreshStale(providers: List<IptvProvider>) {
        for (provider in providers) {
            if (provider.kind != IptvSourceType.Xtream) continue
            val key = key(provider.portalUrl, provider.username, provider.password) ?: continue
            synchronized(lock) {
                val known = entries[key]
                if (key in asking || (known != null && clock() - known.savedAt <= VALID_MS)) return@synchronized
                asking.add(key)
                scope.launch {
                    try {
                        refresh(provider)
                    } finally {
                        synchronized(lock) { asking.remove(key) }
                    }
                }
            }
        }
    }

    /** Een aanbieder die rust heeft wordt overgeslagen; daarna telt het reserveadres. */
    private suspend fun refresh(provider: IptvProvider) {
        val servers = listOfNotNull(provider.portalUrl, provider.backupServerUrl?.trim()?.takeIf { it.isNotEmpty() })
        for (server in servers) {
            if (!IptvHostCircuit.shared.canProbe(server)) continue
            val url = XtreamApi.apiUrl(server, provider.username, provider.password) ?: continue
            val answer = runCatching { XtreamApi.fetchText(url, timeoutMs = TIMEOUT_MS) }.getOrNull() ?: continue
            val info = XtreamClient.parseAccount(answer) ?: continue
            remember(provider, info)
            return
        }
    }

    /** Het maximum geldt voor het hoofd- en het reserveadres: het is hetzelfde account. */
    fun remember(provider: IptvProvider, info: IptvAccountInfo) {
        val now = clock()
        synchronized(lock) {
            for (server in listOfNotNull(provider.portalUrl, provider.backupServerUrl)) {
                val key = key(server, provider.username, provider.password) ?: continue
                val previous = entries[key]
                val skew = info.serverTimeMs?.let { it - now }?.let { if (abs(it) >= SKEW_THRESHOLD_MS) it else 0L }
                entries[key] = Entry(
                    timeZoneId = zone(info.timeZoneId)?.id ?: previous?.timeZoneId,
                    skewMs = skew ?: previous?.skewMs ?: 0L,
                    maxConnections = info.maxConnections ?: 0,
                    savedAt = now,
                )
            }
            save()
        }
    }

    /** Hoeveel milliseconden er bij de programmastart horen, en in welke tijdzone het adres staat. */
    fun adjustment(streamUrl: String): Pair<Long, ZoneId> {
        val settings = IptvPlayback.settings
        if (settings.catchUpOffsetMode == IptvCatchUpOffsetMode.Manual) {
            return settings.catchUpOffsetSeconds * 1_000L to ZoneId.systemDefault()
        }
        val entry = streamKey(streamUrl)?.let { synchronized(lock) { entries[it] } }
            ?: return 0L to ZoneId.systemDefault()
        return entry.skewMs to (zone(entry.timeZoneId) ?: ZoneId.systemDefault())
    }

    /** Het abonnement achter een stroom of vraag als afdruk; `null` als het adres niet bij een aanbieder hoort. */
    fun subscription(url: String): String? {
        if (ownServers.isNotEmpty() && place(url) in ownServers) return null
        return streamKey(url)
    }

    /** Hoeveel stromen de aanbieder toelaat, of `null` als hij dat niet zei. */
    fun maximum(subscription: String): Int? = synchronized(lock) { entries[subscription]?.maxConnections }?.takeIf { it > 0 }

    /** Welke adressen van een eigen mediaserver zijn en dus geen abonnement van een aanbieder. */
    fun linkServers(urls: List<String>) {
        ownServers = urls.mapNotNull(::place).toSet()
    }

    /**
     * Het maximum als deze stroom er niet meer bij past naast [others]; `null` als hij mag. Zolang de aanbieder
     * zijn maximum niet noemde telt het als één: te veel openen kost een blokkade, een vak te weinig alleen een vak.
     */
    fun exceeded(streamUrl: String, others: List<String>): Int? {
        val wanted = account(streamUrl)
        val known = if (wanted in ownServers) OWN_SERVER_MAXIMUM else synchronized(lock) { entries[wanted]?.maxConnections }
        val maximum = known?.takeIf { it > 0 } ?: 1
        return if (others.count { account(it) == wanted } < maximum) null else maximum
    }

    /** Het abonnement achter een adres; zonder gebruiker in het adres (een gewone afspeellijst) telt de server. */
    private fun account(url: String): String = streamKey(url) ?: place(url) ?: url

    private fun place(url: String): String? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return "$host:${port(uri)}"
    }

    private fun port(uri: URI): Int = if (uri.port > 0) uri.port else if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80

    /** `/live/gebruiker/wachtwoord/1.ts`, `/movie/gebruiker/wachtwoord/1.mkv`, `/gebruiker/wachtwoord/1` of `?username=`. */
    private fun streamKey(url: String): String? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val parts = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
        val query = uri.rawQuery?.split('&').orEmpty()
        query.firstOrNull { it.startsWith("username=") }?.let { user ->
            val password = query.firstOrNull { it.startsWith("password=") }?.removePrefix("password=").orEmpty()
            val path = parts.dropLast(1).filter { it.lowercase() != "streaming" }
            return key(uri, path, plain(user.removePrefix("username=")), plain(password))
        }
        val marker = parts.indexOfFirst { it.lowercase() in KINDS }
        if (marker >= 0 && marker + 3 < parts.size) {
            return key(uri, parts.take(marker), plain(parts[marker + 1]), plain(parts[marker + 2]))
        }
        if (parts.size < 3 || !parts.last().substringBeforeLast('.').all(Char::isDigit)) return null
        return key(uri, parts.dropLast(3), plain(parts[parts.size - 3]), plain(parts[parts.size - 2]))
    }

    private fun key(server: String, user: String, password: String): String? {
        val uri = runCatching { URI(server.trim()) }.getOrNull() ?: return null
        return key(uri, uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() && !it.endsWith(".php") }, user, password)
    }

    /** Op een eigen server zitten soms meerdere aanbieders achter hetzelfde account, elk onder een eigen pad; dan telt het adres mee. */
    private fun key(uri: URI, path: List<String>, user: String, password: String): String? {
        val host = uri.host?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        if (user.isBlank()) return null
        val place = if (path.isEmpty()) "" else "$host:${port(uri)}/${path.joinToString("/")}"
        return MessageDigest.getInstance("SHA-256")
            .digest("$place\n$user\n$password".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    /** In een adres staat een teken soms versleuteld (`%40`), in de instellingen niet. */
    private fun plain(text: String): String =
        if ('%' in text) runCatching { URLDecoder.decode(text.replace("+", "%2B"), Charsets.UTF_8) }.getOrDefault(text) else text

    private fun zone(identifier: String?): ZoneId? {
        val trimmed = identifier?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return runCatching { ZoneId.of(trimmed) }.getOrNull()
    }

    /** Onder het slot. */
    private fun save() {
        val file = path ?: return
        runCatching {
            file.toAbsolutePath().parent?.let(Files::createDirectories)
            val temp = file.resolveSibling(file.fileName.toString() + ".tmp")
            Files.writeString(temp, json.encodeToString<Map<String, Entry>>(entries))
            runCatching { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
                .getOrElse { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING) }
        }
    }
}
