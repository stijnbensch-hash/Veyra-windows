package com.veyra.windows.data.sources

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.ReleaseNameParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Eén badge op een bronrij (Apple: `SourceBadge`, Google TV: `SourceBadge`). [pattern] is een
 * reguliere expressie met inline vlaggen zoals `(?i)` en `(?-i:TS)`; Kotlin's JVM-regex begrijpt die.
 * [tagColor], [borderColor] en [textColor] zijn `#RRGGBB` of `#AARRGGBB`; [imageUrl] wijst naar een
 * badge-afbeelding (bij FR-Badges een PNG of een geanimeerde WebP).
 */
data class SourceBadge(
    val id: String,
    val name: String,
    val pattern: String = "",
    val tagColor: String? = null,
    val borderColor: String? = null,
    val textColor: String? = null,
    val imageUrl: String? = null,
    val enabled: Boolean = true,
) {
    private val regex: Regex? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        if (pattern.isEmpty()) null else runCatching { Regex(pattern) }.getOrNull()
    }

    fun matches(text: String): Boolean =
        enabled && runCatching { regex?.containsMatchIn(text) == true }.getOrDefault(false)

    companion object {
        /** "#RRGGBB" of "#AARRGGBB" als ARGB-getal; null bij iets anders, dan valt de kaart terug op cyaan. */
        fun argb(hex: String?): Int? {
            val digits = hex?.trim()?.removePrefix("#") ?: return null
            val value = digits.toLongOrNull(16)?.takeIf { it in 0..0xFFFFFFFFL } ?: return null
            return when (digits.length) {
                8 -> value.toInt()
                6 -> (0xFF000000L or value).toInt()
                else -> null
            }
        }
    }
}

data class SourceBadgePack(val id: String, val name: String, val address: String, val badges: List<SourceBadge>)

/** Welke badges naast de bronnen staan (Apple: `SourceBadgeMode`, Google TV: `SourceBadgeMode`). */
sealed interface SourceBadgeMode {
    data object Off : SourceBadgeMode
    data object BuiltIn : SourceBadgeMode
    data class Pack(val id: String) : SourceBadgeMode

    fun encode(): String = when (this) {
        Off -> "off"
        BuiltIn -> "builtIn"
        is Pack -> "pack:$id"
    }

    companion object {
        /** Zonder keuze staan de ingebouwde badges aan, net als op Apple en Google TV. */
        fun decode(raw: String?): SourceBadgeMode = when {
            raw == "off" -> Off
            raw != null && raw.startsWith("pack:") && raw.length > 5 -> Pack(raw.removePrefix("pack:"))
            else -> BuiltIn
        }
    }
}

data class SourceBadgeState(
    val mode: SourceBadgeMode = SourceBadgeMode.BuiltIn,
    val packs: List<SourceBadgePack> = emptyList(),
)

/** Welke tekst een badge ziet en hoeveel badges een rij maximaal toont (Apple: `SourceBadgeStore.badges`). */
object SourceBadgeRules {
    const val LIMIT = 8

    /** Een patroon kijkt door de hele tekst heen; een lange serverbeschrijving mag de lijst niet ophouden. */
    const val MAXIMUM_TEXT = 2_000

    /** De patronen zijn geschreven voor één regel (`^(?=.*...)`); alles plat naar één regel. */
    fun text(parts: List<String?>): String =
        parts.filterNotNull().joinToString(" ")
            .replace(Regex("[\\r\\n\\u0085\\u2028\\u2029]+"), " ")
            .replace(Regex(" {2,}"), " ")
            .trim()
            .take(MAXIMUM_TEXT)

    fun matching(text: String, badges: List<SourceBadge>, limit: Int = LIMIT): List<SourceBadge> {
        if (text.isBlank()) return emptyList()
        val found = ArrayList<SourceBadge>(limit)
        for (badge in badges) if (badge.matches(text)) {
            found.add(badge)
            if (found.size >= limit) break
        }
        return found
    }

    /**
     * Wat over een bron bekend is: de ruwe teksten, wat de formatter toont en wat de server of de
     * releasenaam herkende (Apple's `sourceBadges(for:formatted:)`, Google TV's `SourceBadgeRules.text`).
     */
    fun text(source: PlayableSource, shown: SourcePresentation?): String {
        val named = SourceFormatterContext.withoutLibraryMark(source.name)
        val parsed = ReleaseNameParser.parse(named, "$named\n${source.description}")
        val metadata = source.metadata
        return text(
            listOf(
                source.originLabel,
                source.serverName,
                source.name,
                source.description,
                source.releaseName,
                shown?.name,
                shown?.description,
                parsed.resolution,
                parsed.videoCodec,
                parsed.quality,
                parsed.providerName,
                parsed.releaseName,
                metadata?.resolution,
                metadata?.videoCodec,
                metadata?.quality,
                metadata?.providerName,
                metadata?.releaseName,
            ) +
                parsed.dynamicRange + parsed.audio + parsed.languages +
                metadata?.dynamicRange.orEmpty() + metadata?.audio.orEmpty() + metadata?.languages.orEmpty(),
        )
    }
}

/**
 * Het netwerkformaat van een badgepakket: `{"name":…,"filters":[…]}`. Eén rare regel mag niet het
 * hele pakket laten mislukken, dus elk veld valt terug op een veilige standaardwaarde.
 */
object SourceBadgeCodec {
    const val MAXIMUM_BYTES = 2_000_000L
    private const val MAXIMUM_BADGES = 1_000

    class Wire(val name: String?, val badges: List<SourceBadge>)

    fun decode(json: String): Wire {
        val root = JSONObject(json)
        val filters = root.optJSONArray("filters") ?: JSONArray()
        val badges = ArrayList<SourceBadge>(minOf(filters.length(), MAXIMUM_BADGES))
        for (index in 0 until minOf(filters.length(), MAXIMUM_BADGES)) {
            decodeBadge(filters.optJSONObject(index), index)?.let { badges.add(it) }
        }
        return Wire(text(root, "name"), badges)
    }

    fun decodeBadges(array: JSONArray?): List<SourceBadge> {
        if (array == null) return emptyList()
        val badges = ArrayList<SourceBadge>(minOf(array.length(), MAXIMUM_BADGES))
        for (index in 0 until minOf(array.length(), MAXIMUM_BADGES)) {
            decodeBadge(array.optJSONObject(index), index)?.let { badges.add(it) }
        }
        return badges
    }

    private fun decodeBadge(o: JSONObject?, index: Int): SourceBadge? {
        if (o == null) return null
        return SourceBadge(
            id = text(o, "id") ?: "badge-$index",
            name = text(o, "name") ?: "Badge",
            pattern = o.opt("pattern") as? String ?: "",
            tagColor = text(o, "tagColor"),
            borderColor = text(o, "borderColor"),
            textColor = text(o, "textColor"),
            imageUrl = text(o, "imageURL")?.trim()?.takeIf { it.toHttpUrlOrNull() != null },
            enabled = o.optBoolean("isEnabled", true),
        )
    }

    fun encodeBadge(badge: SourceBadge): JSONObject = JSONObject()
        .put("id", badge.id)
        .put("name", badge.name)
        .put("pattern", badge.pattern)
        .put("isEnabled", badge.enabled)
        .apply {
            badge.tagColor?.let { put("tagColor", it) }
            badge.borderColor?.let { put("borderColor", it) }
            badge.textColor?.let { put("textColor", it) }
            badge.imageUrl?.let { put("imageURL", it) }
        }

    private fun text(o: JSONObject, key: String): String? =
        (o.opt(key) as? String)?.takeIf { it.isNotBlank() }

    /** Zonder eigen naam heet een pakket naar zijn bestand, of anders naar zijn host (Apple: `derivedName`). */
    fun derivedName(address: String): String {
        val url = address.toHttpUrlOrNull() ?: return "Badgepakket"
        val stem = url.pathSegments.lastOrNull { it.isNotBlank() }?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
        return stem ?: url.host.ifBlank { "Badgepakket" }
    }
}

/** Een vooraf ingevulde badge-stijl uit FR-Badges (MIT). De vier geanimeerde stijlen gebruiken geanimeerde WebP. */
data class SourceBadgePreset(val id: String, val name: String, val address: String, val animated: Boolean)

object SourceBadgePresets {
    private const val BASE = "https://raw.githubusercontent.com/farizmohd70/FR-Badges/main/"

    private fun preset(id: String, name: String, file: String, animated: Boolean = false) =
        SourceBadgePreset("fr-$id", name, BASE + file, animated)

    /** Alle 22 stijlen van FR-Badges, de vier geanimeerde vooraan (Apple: `SourceBadgePresets.frBadges`). */
    val frBadges: List<SourceBadgePreset> = listOf(
        preset("midnight-teal", "Midnight Teal", "badges-midnight-teal.json", true),
        preset("shimmer", "Shimmer", "badges-shimmer.json", true),
        preset("typewriter", "Typewriter", "badges-typewriter.json", true),
        preset("typewriter-icon", "Typewriter Icon", "badges-typewriter-icon.json", true),
        preset("glass", "Glass", "badges.json"),
        preset("glass-vibrant", "Glass Vibrant", "badges-glass-vibrant.json"),
        preset("frost", "Frost", "badges-frost.json"),
        preset("black-white", "Black & White", "badges-black-white.json"),
        preset("white-black", "White & Black", "badges-white-black.json"),
        preset("solid", "Solid", "badges-solid.json"),
        preset("minimal", "Minimal", "badges-minimal.json"),
        preset("pastel", "Pastel", "badges-pastel.json"),
        preset("light", "Light", "badges-light.json"),
        preset("icon-dark", "Icon Dark", "badges-icon-dark.json"),
        preset("icon-light", "Icon Light", "badges-icon-light.json"),
        preset("split", "Split", "badges-split.json"),
        preset("text-white", "Text White", "badges-text-white.json"),
        preset("text-black", "Text Black", "badges-text-black.json"),
        preset("neon", "Neon", "badges-neon.json"),
        preset("neon-icon", "Neon Icon", "badges-neon-icon.json"),
        preset("glow-bar", "Glow Bar", "badges-glow-bar.json"),
        preset("pixel", "Pixel", "badges-pixel.json"),
    )
}

/**
 * De badgekeuze en de pakketten van de kijker (Apple: `SourceBadgeStore`, Google TV: `SourceBadgeStore`).
 * Bewaard in `%APPDATA%\Veyra\source-badges.json`: de modus, de pakketten en hun badges. Een nieuw of
 * gekozen pakket wordt van zijn URL gehaald; de badges zelf blijven daarna lokaal staan.
 */
object SourceBadgeStore {
    private val jsonLock = Any()
    private var file: Path? = null
    private var loaded = false

    var state by mutableStateOf(SourceBadgeState())
        private set
    /** Telt op bij elke wijziging; de bronlijst gebruikt dit als sleutel voor zijn cache. */
    var revision by mutableIntStateOf(0)
        private set

    private var badgeCache = HashMap<String, List<SourceBadge>>()
    private val VALID_ID = Regex("[0-9a-fA-F-]{8,64}")
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    fun configure(path: Path = AppPaths.dataDir().resolve("source-badges.json")) {
        synchronized(jsonLock) {
            if (loaded && file == path) return
            file = path
            loaded = true
        }
        load()
    }

    /** Na een synchronisatie: lees het bestand opnieuw. */
    fun reload() = load()

    private fun load() {
        val next = readState(file)
        publish(next)
    }

    private fun publish(next: SourceBadgeState) {
        state = next
        revision += 1
        synchronized(badgeCache) { badgeCache.clear() }
    }

    private fun readState(path: Path?): SourceBadgeState {
        if (path == null || !Files.exists(path)) return SourceBadgeState()
        val size = runCatching { Files.size(path) }.getOrDefault(0L)
        if (size <= 0L || size > 5L * 1024 * 1024) return SourceBadgeState()
        return runCatching {
            val root = JSONObject(Files.readString(path))
            val rawMode = root.opt("mode") as? String
            val array = root.optJSONArray("packs") ?: JSONArray()
            val packs = ArrayList<SourceBadgePack>()
            for (index in 0 until minOf(array.length(), 200)) {
                val o = array.optJSONObject(index) ?: continue
                val id = o.opt("id") as? String
                if (id == null || !VALID_ID.matches(id)) continue
                val name = (o.opt("name") as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: "Badgepakket"
                val address = ((o.opt("address") as? String) ?: (o.opt("url") as? String)).orEmpty()
                val badges = SourceBadgeCodec.decodeBadges(o.optJSONArray("badges"))
                packs.add(SourceBadgePack(id, name, address, badges))
            }
            SourceBadgeState(SourceBadgeMode.decode(rawMode), packs)
        }.getOrDefault(SourceBadgeState())
    }

    private fun encodeState(value: SourceBadgeState): String {
        val packs = JSONArray()
        for (pack in value.packs) {
            val badges = JSONArray()
            for (badge in pack.badges) badges.put(SourceBadgeCodec.encodeBadge(badge))
            packs.put(
                JSONObject()
                    .put("id", pack.id)
                    .put("name", pack.name)
                    .put("address", pack.address)
                    .put("badges", badges),
            )
        }
        return JSONObject().put("mode", value.mode.encode()).put("packs", packs).toString()
    }

    private fun persist(value: SourceBadgeState): Boolean = runCatching {
        val path = file ?: AppPaths.dataDir().resolve("source-badges.json").also { file = it }
        Files.createDirectories(path.parent)
        val text = encodeState(value)
        val temp = path.resolveSibling(path.fileName.toString() + ".tmp")
        Files.writeString(temp, text)
        runCatching { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING) }.getOrElse {
            Files.writeString(path, text)
            runCatching { Files.deleteIfExists(temp) }
        }
    }.isSuccess

    fun setMode(mode: SourceBadgeMode) {
        val next = state.copy(mode = mode)
        persist(next)
        publish(next)
    }

    /** De eerste badges die bij [text] passen, in de volgorde van de actieve set. */
    fun badges(text: String, limit: Int = SourceBadgeRules.LIMIT): List<SourceBadge> {
        val now = state
        val candidates = when (val mode = now.mode) {
            SourceBadgeMode.Off -> return emptyList()
            SourceBadgeMode.BuiltIn -> BUILT_IN_SOURCE_BADGES
            is SourceBadgeMode.Pack -> now.packs.firstOrNull { it.id == mode.id }?.badges ?: return emptyList()
        }
        val key = "$limit|$text"
        synchronized(badgeCache) { badgeCache[key] }?.let { return it }
        val found = SourceBadgeRules.matching(text, candidates, limit)
        synchronized(badgeCache) {
            if (state === now) {
                if (badgeCache.size >= 512) badgeCache.clear()
                badgeCache[key] = found
            }
        }
        return found
    }

    private class BadgePackFailure(message: String) : Exception(message)

    private suspend fun fetch(address: String): SourceBadgeCodec.Wire = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(address).header("Accept", "application/json").build()
        client.newCall(request).execute().use { reply ->
            if (!reply.isSuccessful) throw BadgePackFailure("Kon het pakket niet ophalen van die URL.")
            val source = reply.body?.source() ?: throw BadgePackFailure("Kon het pakket niet ophalen van die URL.")
            source.request(SourceBadgeCodec.MAXIMUM_BYTES + 1L)
            if (source.buffer.size > SourceBadgeCodec.MAXIMUM_BYTES) throw BadgePackFailure("Dit pakket is te groot.")
            val text = source.readUtf8()
            try {
                SourceBadgeCodec.decode(text)
            } catch (_: JSONException) {
                throw BadgePackFailure("Kon het pakket niet lezen: ongeldige JSON.")
            } catch (_: Exception) {
                throw BadgePackFailure("Kon het pakket niet lezen: ongeldige JSON.")
            }
        }
    }

    /**
     * Haalt een pakket van een URL en zet het aan als het het eerste pakket is of als er nu geen
     * badges aan staan. Dezelfde URL bijwerken vervangt het bestaande pakket. Geeft de foutmelding
     * terug, of null als het gelukt is (Apple: `addPack(fromURLString:name:)`).
     */
    suspend fun addPack(rawAddress: String, suggestedName: String? = null): String? {
        val address = rawAddress.trim()
        val parsed = address.toHttpUrlOrNull()
        if (parsed == null || (parsed.scheme != "http" && parsed.scheme != "https")) return "Dit is geen geldige URL."
        val wire = try {
            fetch(address)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: BadgePackFailure) {
            return failure.message
        } catch (_: Exception) {
            return "Kon het pakket niet ophalen van die URL."
        }
        if (wire.badges.isEmpty()) return "Dit pakket bevat geen badges."
        val before = state
        val id = before.packs.firstOrNull { it.address == address }?.id ?: UUID.randomUUID().toString()
        val name = wire.name?.trim()?.takeIf { it.isNotEmpty() }
            ?: suggestedName?.trim()?.takeIf { it.isNotEmpty() }
            ?: SourceBadgeCodec.derivedName(address)
        val pack = SourceBadgePack(id, name, address, wire.badges)
        val packs = if (before.packs.any { it.id == id }) {
            before.packs.map { if (it.id == id) pack else it }
        } else {
            before.packs + pack
        }
        val mode = if (before.mode == SourceBadgeMode.Off || packs.size == 1) SourceBadgeMode.Pack(id) else before.mode
        val next = before.copy(mode = mode, packs = packs)
        if (!persist(next)) return "Kon het pakket niet bewaren."
        publish(next)
        return null
    }

    /**
     * Kiest een vooraf ingevulde FR-Badges-stijl: haalt hem op als hij nog ontbreekt en maakt hem
     * actief. Geeft de foutmelding terug, of null als het gelukt is.
     */
    suspend fun choosePreset(preset: SourceBadgePreset): String? {
        val existing = state.packs.firstOrNull { it.address == preset.address }
        if (existing != null && existing.badges.isNotEmpty()) {
            setMode(SourceBadgeMode.Pack(existing.id))
            return null
        }
        val error = addPack(preset.address, preset.name)
        if (error != null) return error
        state.packs.firstOrNull { it.address == preset.address }?.let { setMode(SourceBadgeMode.Pack(it.id)) }
        return null
    }

    /** Een pakket dat van een ander apparaat kwam heeft wel zijn adres maar nog geen badges: stil ophalen. */
    suspend fun fetchMissing() {
        for (pack in state.packs.filter { it.badges.isEmpty() && it.address.toHttpUrlOrNull() != null }) {
            val wire = try {
                fetch(pack.address)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                continue
            }
            if (wire.badges.isEmpty()) continue
            val filled = pack.copy(badges = wire.badges)
            val next = state.copy(packs = state.packs.map { if (it.id == pack.id) filled else it })
            if (!persist(next)) continue
            publish(next)
        }
    }

    fun removePack(id: String) {
        val left = state.packs.filterNot { it.id == id }
        var next = state.copy(packs = left)
        if (state.mode == SourceBadgeMode.Pack(id)) {
            next = next.copy(mode = left.firstOrNull()?.let { SourceBadgeMode.Pack(it.id) } ?: SourceBadgeMode.Off)
        }
        persist(next)
        publish(next)
    }
}
