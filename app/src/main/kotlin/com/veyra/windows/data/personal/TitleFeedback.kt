package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.home.GenreAversion
import com.veyra.windows.data.home.TasteRailRule
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Een oordeel uit het kaartmenu: hoeveel het telt voor de titel en, in het klein, voor zijn genres. */
enum class TitleJudgement(val title: Int, val genre: Int) {
    More(1, 1),
    Less(-1, -1),
    Interested(2, 1),
    NotInterested(-2, -1),
}

/**
 * Wat je van voorstellen vond (Apple: `VeyraNowBrain.giveFeedback` en `giveTitleFeedback`): per titel en per genre een
 * stand van -4 tot 4. Titels staan er onder hun nummer in, zonder naam.
 */
@Serializable
data class TitleFeedback(val titles: Map<String, Int> = emptyMap(), val genres: Map<String, Int> = emptyMap()) {
    fun with(key: String, genreSlugs: List<String>, judgement: TitleJudgement): TitleFeedback {
        val before = titles[key] ?: 0
        val after = when (judgement) {
            TitleJudgement.Interested -> (before + judgement.title).coerceIn(1, LIMIT)
            TitleJudgement.NotInterested -> (before + judgement.title).coerceIn(-LIMIT, -1)
            else -> (before + judgement.title).coerceIn(-LIMIT, LIMIT)
        }
        val nextGenres = genres.toMutableMap()
        // De eerste twee genres zeggen waar een titel over gaat; de rest is bijzaak.
        genreSlugs.distinct().take(2).forEach { slug ->
            nextGenres[slug] = ((nextGenres[slug] ?: 0) + judgement.genre).coerceIn(-LIMIT, LIMIT)
        }
        return TitleFeedback(
            titles = (titles + (key to after)).filterValues { it != 0 },
            genres = nextGenres.filterValues { it != 0 },
        )
    }

    /** Vaker "Minder zoals dit" op dezelfde titel telt als weggetikt (Apple: `isTitleDismissed`). */
    fun isRejected(key: String): Boolean = (titles[key] ?: 0) <= REJECTED

    /** De genregewichten uit je lijsten, bijgesteld met je oordelen. */
    fun adjusted(weights: Map<String, Double>): Map<String, Double> {
        if (genres.isEmpty()) return weights
        return weights + genres.mapValues { (slug, score) -> ((weights[slug] ?: 0.0) + score * GENRE_STEP).coerceIn(0.0, 1.0) }
    }

    /** De rem op genres waar je vaak mee stopt, met "Minder zoals dit" erbij. */
    fun aversion(base: Map<String, Double>): Map<String, Double> {
        val less = genres.filterValues { it < 0 }
        if (less.isEmpty()) return base
        return base + less.mapValues { (slug, score) ->
            ((base[slug] ?: 0.0) - score * GENRE_STEP).coerceIn(0.0, GenreAversion.MAXIMUM)
        }
    }

    /** Hoe ver een voorstel naar achteren schuift; onder nul schuift het naar voren. */
    fun penalty(key: String, genreSlugs: List<String>): Double {
        if (titles.isEmpty() && genres.isEmpty()) return 0.0
        val genre = genreSlugs.distinct().take(2).sumOf { genres[it] ?: 0 }
        return -(titles[key] ?: 0) * TITLE_STEP - genre * GENRE_STEP
    }

    companion object {
        const val LIMIT = 4
        const val REJECTED = -3
        const val GENRE_STEP = 0.1
        const val TITLE_STEP = 0.3

        /** De sleutel van een titel, dezelfde als in de smaakrij ("movie:603"). */
        fun key(item: CatalogItem): String =
            if (item.id > 0) TasteRailRule.graphKey(item) else "titel:${item.title.trim().lowercase()}"
    }
}

/** Bewaart [TitleFeedback] in `title-feedback.json`; elk kijkprofiel heeft zijn eigen oordelen. */
class TitleFeedbackStore(
    private val file: Path,
    private val profile: () -> String? = { null },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun activeFile(): Path = WatchProfilesStore.scopedFile(file, profile())

    fun load(): TitleFeedback = runCatching {
        val active = activeFile()
        if (Files.exists(active)) json.decodeFromString<TitleFeedback>(Files.readString(active)) else TitleFeedback()
    }.getOrDefault(TitleFeedback())

    /** Noteert een oordeel en geeft de nieuwe stand terug. */
    @Synchronized
    fun record(item: CatalogItem, judgement: TitleJudgement): TitleFeedback {
        val next = load().with(TitleFeedback.key(item), TasteRailRule.genreSlugs(item), judgement)
        save(next)
        return next
    }

    @Synchronized
    fun clear() = save(TitleFeedback())

    private fun save(feedback: TitleFeedback) {
        runCatching {
            val active = activeFile()
            active.parent?.let { Files.createDirectories(it) }
            Files.writeString(active, json.encodeToString(feedback))
        }
    }
}
