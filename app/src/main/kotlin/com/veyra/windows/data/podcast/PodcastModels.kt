package com.veyra.windows.data.podcast

import kotlinx.serialization.Serializable
import java.net.URI
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Eén abonnement: een openbare RSS-feed die de gebruiker zelf heeft toegevoegd
 * (Apple: `VeyraPodcast`, Google TV: `com.veyra.tv.podcast.Podcast`).
 */
@Serializable
data class Podcast(
    val feedUrl: String,
    val title: String,
    val author: String? = null,
    val summary: String? = null,
    val artworkUrl: String? = null,
    /** De onderwerpen uit de feed (`itunes:category`), voor aanbevelingen. */
    val categories: List<String> = emptyList(),
    /** Of de feed afleveringen met video heeft. */
    val hasVideo: Boolean = false,
    /** Wanneer je je abonneerde, in milliseconden; voor de Kronix-sync (`podcastfeed`, Apple: `addedAt`). */
    val addedAt: Long = 0L,
) {
    val id: String get() = feedUrl
}

@Serializable
data class PodcastEpisode(
    /** De `guid` uit de feed, of anders het adres van het bestand. */
    val id: String,
    val title: String,
    val summary: String? = null,
    val published: Long? = null,
    val duration: Long? = null,
    val mediaUrl: String,
    val isVideo: Boolean = false,
    val artworkUrl: String? = null,
    val isExplicit: Boolean = false,
)

/** De volgorde van de afleveringen op de pagina van een podcast. */
enum class PodcastOrder(val title: String) {
    Newest("Nieuwste eerst"),
    Oldest("Oudste eerst"),
    Unheard("Niet beluisterd eerst"),
}

/** Waar je in een aflevering gebleven bent, in seconden; de aflevering gaat zonder beschrijving mee. */
@Serializable
data class PodcastProgress(
    val feedId: String,
    val episode: PodcastEpisode,
    val position: Long,
    val duration: Long,
    val completed: Boolean,
    val updatedAt: Long,
) {
    val key: String get() = key(feedId, episode.id)
    val fraction: Float get() = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f

    companion object {
        fun key(feedId: String, episodeId: String) = feedId + "\n" + episodeId
    }
}

/** Een aflevering met de podcast waar ze bij hoort: een plek in de wachtrij of in de lijst met nieuwe afleveringen. */
@Serializable
data class PodcastQueueEntry(val feedId: String, val episode: PodcastEpisode) {
    val key: String get() = PodcastProgress.key(feedId, episode.id)
}

/** "Tot hier beluisterd": alles tot en met [through] geldt als gehoord (Apple: `VeyraPodcastHeardMark`). */
@Serializable
data class PodcastHeardMark(val through: Long, val setAt: Long)

/** Wanneer de podcast vanzelf stopt: uit, na zoveel minuten, of aan het einde van de aflevering. */
data class PodcastSleep(val minutes: Int = 0, val endOfEpisode: Boolean = false) {
    val next: PodcastSleep get() = choices[(choices.indexOf(this) + 1) % choices.size]

    val title: String
        get() = when {
            endOfEpisode -> "Stopt na deze aflevering"
            minutes > 0 -> "Stopt na $minutes min"
            else -> "Slaaptimer uit"
        }

    companion object {
        val OFF = PodcastSleep()
        val choices = listOf(OFF, PodcastSleep(15), PodcastSleep(30), PodcastSleep(60), PodcastSleep(endOfEpisode = true))
    }
}

@Serializable
data class PodcastFeed(val podcast: Podcast, val episodes: List<PodcastEpisode>)

/** Dezelfde regels als op Apple (`VeyraPodcastRules`) en Google TV (`PodcastRules`). */
object PodcastRules {
    const val COMPLETED_TAIL = 60L
    const val STARTED_AFTER = 10L
    const val PROGRESS_LIMIT = 150
    const val NEW_DAYS = 14L
    const val NEW_LIMIT = 60
    const val QUEUE_LIMIT = 100

    fun isCompleted(position: Long, duration: Long): Boolean =
        duration > 0 && position >= duration - COMPLETED_TAIL && position >= duration * 0.9

    fun continueListening(progress: Collection<PodcastProgress>, subscribed: Set<String>): List<PodcastProgress> =
        progress.filter { !it.completed && it.position >= STARTED_AFTER && it.feedId in subscribed }
            .sortedByDescending { it.updatedAt }

    fun trimmed(progress: Collection<PodcastProgress>): List<PodcastProgress> =
        progress.sortedByDescending { it.updatedAt }.take(PROGRESS_LIMIT)

    /** Iets wat je ná het merkteken met die aflevering deed gaat voor op het merkteken. */
    fun isHeard(published: Long?, progress: PodcastProgress?, mark: PodcastHeardMark?): Boolean {
        if (mark != null && published != null && published <= mark.through) {
            return if (progress != null && progress.updatedAt > mark.setAt) progress.completed else true
        }
        return progress?.completed == true
    }

    /** De eerstvolgende nieuwere die je nog niet hoorde; [episodes] staat met de nieuwste vooraan. */
    fun following(
        episodeId: String,
        episodes: List<PodcastEpisode>,
        heard: (PodcastEpisode) -> Boolean,
    ): PodcastEpisode? {
        val index = episodes.indexOfFirst { it.id == episodeId }
        return if (index <= 0) null else episodes.subList(0, index).asReversed().firstOrNull { !heard(it) }
    }

    /** [episodes] staat met de nieuwste vooraan. */
    fun sorted(
        episodes: List<PodcastEpisode>,
        order: PodcastOrder,
        heard: (PodcastEpisode) -> Boolean,
    ): List<PodcastEpisode> = when (order) {
        PodcastOrder.Newest -> episodes
        PodcastOrder.Oldest -> episodes.asReversed()
        PodcastOrder.Unheard -> episodes.filter { !heard(it) } + episodes.filter(heard)
    }

    /** Binnen een podcast: de eerstvolgende na de laatst beluisterde, anders de eerste die je nog niet hoorde. */
    fun nextToPlay(
        after: String?,
        episodes: List<PodcastEpisode>,
        order: PodcastOrder,
        heard: (PodcastEpisode) -> Boolean,
    ): PodcastEpisode? =
        after?.let { following(it, episodes, heard) }
            ?: if (order == PodcastOrder.Oldest) episodes.lastOrNull { !heard(it) } else episodes.firstOrNull { !heard(it) }

    /** Wat de laatste twee weken verscheen en nog niet beluisterd is, nieuwste eerst. */
    fun fresh(
        entries: List<PodcastQueueEntry>,
        now: Long,
        heard: (PodcastQueueEntry) -> Boolean,
    ): List<PodcastQueueEntry> {
        val oldest = now - NEW_DAYS * 86_400_000L
        return entries.filter { entry ->
            val at = entry.episode.published
            at != null && at >= oldest && at <= now + 86_400_000L && !heard(entry)
        }.sortedByDescending { it.episode.published ?: 0L }.take(NEW_LIMIT)
    }

    /**
     * De volgorde onder Mijn podcasts: eerst de laatst beluisterde, dan wat de laatste twee weken iets
     * uitbracht (nieuwste eerst), daarna de rest op hoeveel je al hoorde. [latest]: nieuwste aflevering
     * (ms); [share]: gehoord deel.
     */
    fun libraryOrder(
        ids: List<String>,
        lastListened: String?,
        latest: Map<String, Long>,
        share: Map<String, Double>,
        now: Long,
    ): List<String> {
        val oldest = now - NEW_DAYS * 86_400_000L
        fun group(id: String) = if (id == lastListened) 0 else if ((latest[id] ?: Long.MIN_VALUE) >= oldest) 1 else 2
        fun weight(id: String): Double = when (group(id)) {
            1 -> -(latest.getValue(id).toDouble())
            2 -> -(share[id] ?: 0.0)
            else -> 0.0
        }
        return ids.sortedWith(compareBy<String> { group(it) }.thenBy { weight(it) })
    }

    /** De drie onderwerpen die het vaakst bij je podcasts staan. */
    fun topCategories(podcasts: List<Podcast>): List<String> = podcasts.flatMap { it.categories.distinct() }
        .groupingBy { it }.eachCount()
        .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(3).map { it.key }

    /** Wat de gebruiker intikt of plakt als feedadres; null als het geen webadres kan zijn. */
    fun feedUrl(input: String): String? {
        var text = input.trim()
        for (prefix in listOf("feed://", "podcast://", "itpc://")) {
            if (text.lowercase().startsWith(prefix)) text = "https://" + text.substring(prefix.length)
        }
        if (!text.contains("://")) text = "https://$text"
        val uri = runCatching { URI(text) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") return null
        return if (uri.host?.contains('.') == true) text else null
    }

    /** "1:02:05" of "4:07". */
    fun clock(seconds: Long): String {
        val total = seconds.coerceAtLeast(0)
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    /** De regel onder een afleveringstitel: datum en duur, of hoeveel er nog te gaan is. */
    fun details(episode: PodcastEpisode, progress: PodcastProgress?): String {
        val parts = mutableListOf<String>()
        episode.published?.let { published ->
            val date = runCatching {
                Instant.ofEpochMilli(published).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("nl-NL")))
            }.getOrNull()
            if (!date.isNullOrBlank()) parts += date
        }
        if (progress != null && !progress.completed && progress.position >= STARTED_AFTER && progress.duration > 0) {
            parts += "nog ${clock(progress.duration - progress.position)}"
        } else {
            episode.duration?.let { parts += clock(it) }
        }
        if (episode.isExplicit) parts += "expliciet"
        return parts.joinToString("  ·  ")
    }
}
