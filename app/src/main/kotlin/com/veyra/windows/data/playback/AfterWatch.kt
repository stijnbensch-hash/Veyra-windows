package com.veyra.windows.data.playback

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/**
 * Wanneer toont Veyra na het kijken het venster "Vergelijkbaar"? Gelijk aan Apple's
 * `VeyraSimilarAfterWatchRule`: alleen als je klaar bent met een titel en er niets meer is om
 * verder te kijken, nooit tijdens het kijken, en uit te zetten onder Instellingen > Afspelen.
 */
object AfterWatchRule {
    enum class Kind { Movie, Episode, Other }

    enum class Decision {
        /** Geen venster. */
        Skip,

        /** Meteen tonen (een film). */
        Suggest,

        /** Een aflevering: alleen tonen als er geen volgende aflevering is. */
        SuggestIfNoNextEpisode,
    }

    /** Dezelfde titel hooguit eens per zes uur, zodat een film die je twee keer bekijkt je niet elke keer onderbreekt. */
    const val COOLDOWN_MS = 6 * 3_600_000L

    /** Hoogstens vijftien titels in het venster. */
    const val LIMIT = 15

    fun decide(
        enabled: Boolean,
        completed: Boolean,
        isLive: Boolean,
        isPrivate: Boolean,
        isAdult: Boolean,
        kind: Kind,
    ): Decision {
        if (!enabled || !completed || isLive || isPrivate || isAdult) return Decision.Skip
        return when (kind) {
            Kind.Movie -> Decision.Suggest
            Kind.Episode -> Decision.SuggestIfNoNextEpisode
            Kind.Other -> Decision.Skip
        }
    }

    /** Mag dit nu getoond worden? Niet binnen de rusttijd van dezelfde titel. */
    fun mayShow(titleKey: String, lastShown: Map<String, Long>, now: Long): Boolean {
        val last = lastShown[titleKey] ?: return true
        val age = now - last
        // Een klok die terugspringt mag het venster niet voor altijd blokkeren.
        return age < 0 || age >= COOLDOWN_MS
    }

    fun kindOf(request: PlaybackRequest): Kind = when {
        request.isLive -> Kind.Other
        request.isEpisode -> Kind.Episode
        else -> Kind.Movie
    }

    /** "tmdb:movie:ID" of "tmdb:tv:ID"; `null` zonder TMDB-id. */
    fun titleKey(request: PlaybackRequest): String? {
        val tmdb = request.tmdbId?.takeIf { it > 0 } ?: return null
        return "tmdb:" + (if (request.isEpisode) "tv" else "movie") + ":$tmdb"
    }

    /** De naam die in de kop staat: de serietitel bij een aflevering, anders de titel. */
    fun displayTitle(request: PlaybackRequest): String =
        if (request.isEpisode) request.seriesTitle?.takeIf { it.isNotBlank() } ?: request.queryTitle
        else request.title
}

/** Onthoudt per titel wanneer het venster "Vergelijkbaar" na het kijken voor het laatst getoond is. */
class AfterWatchStore(
    private val file: Path = AppPaths.dataDir().resolve("after-watch.json"),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    @Synchronized
    fun load(): Map<String, Long> = runCatching {
        if (!Files.exists(file)) emptyMap()
        else json.decodeFromString<Map<String, Long>>(Files.readString(file))
    }.getOrDefault(emptyMap())

    @Synchronized
    fun markShown(titleKey: String, at: Long = now()) {
        val next = load().toMutableMap()
        next[titleKey] = at
        // Alleen de recente sleutels bewaren; een oude tijd valt toch buiten de rusttijd.
        val cutoff = at - 7 * 24 * 3_600_000L
        val trimmed = next.filterValues { it >= cutoff }
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(trimmed))
        }
    }
}
