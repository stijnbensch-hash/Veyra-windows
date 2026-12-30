package com.veyra.windows.data.playback

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/**
 * De gewoonte van de kijker: welke ondertitel je bij welke audiotaal kiest ("Engelse audio:
 * Nederlandse ondertitels; Nederlandse audio: geen"). Zuiver telwerk met een verval, zoals Apple's
 * `VeyraSubtitleHabit` (`Shared/Core/Now/VeyraSubtitleHabit.swift`).
 */
@Serializable
data class SubtitleHabit(
    /** audiotaal -> keuze ("off" of een taalcode) -> gewicht. */
    val table: Map<String, Map<String, Double>> = emptyMap(),
) {
    /** Eén keuze erbij: de oude rij verzwakt met [DECAY], de nieuwe keuze telt één keer. */
    fun recorded(audio: String, choice: String): SubtitleHabit {
        val row = HashMap<String, Double>()
        for ((key, weight) in table[audio].orEmpty()) {
            val decayed = weight * DECAY
            if (decayed > MINIMUM_WEIGHT) row[key] = decayed
        }
        val next = (row[choice] ?: 0.0) + 1.0
        if (next > MINIMUM_WEIGHT) row[choice] = next else row.remove(choice)
        return copy(table = table + (audio to row))
    }

    /** De gebruikelijke keuze bij deze audiotaal, alleen als die duidelijk voorop ligt. */
    fun suggestion(audio: String): String? {
        val row = table[audio]?.takeIf { it.isNotEmpty() } ?: return null
        val total = row.values.sum()
        if (total < MINIMUM_TOTAL) return null
        val best = row.entries.maxByOrNull { it.value } ?: return null
        return if (best.value / total >= MINIMUM_SHARE) best.key else null
    }

    /** Per audiotaal en keuze het hoogste gewicht (herhaalbaar zonder op te tellen), zoals Apple's `merged`. */
    fun merged(with: SubtitleHabit): SubtitleHabit {
        val result = table.toMutableMap()
        for ((audio, otherRow) in with.table) {
            val mine = result[audio].orEmpty().toMutableMap()
            for ((choice, weight) in otherRow) {
                mine[choice] = maxOf(mine[choice] ?: 0.0, weight)
            }
            result[audio] = mine
        }
        return copy(table = result)
    }

    companion object {
        const val OFF = "off"
        const val DECAY = 0.9
        const val MINIMUM_TOTAL = 3.0
        const val MINIMUM_SHARE = 0.7
        private const val MINIMUM_WEIGHT = 0.05
    }
}

/** Eén onthouden taalkeuze (Apple's `VeyraAudioMemory.Entry`). */
@Serializable
data class TrackMemoryEntry(
    val language: String,
    val updatedAt: Long = 0L,
)

/** Hoeveel seconden de kijker de ondertitel van een titel of serie verschoof (Apple: `VeyraTimingMemory`). */
@Serializable
data class SubtitleDelayEntry(val seconds: Double, val updatedAt: Long = 0L)

@Serializable
data class TrackMemoryData(
    val audio: Map<String, TrackMemoryEntry> = emptyMap(),
    val subtitles: Map<String, TrackMemoryEntry> = emptyMap(),
    val habit: SubtitleHabit = SubtitleHabit(),
    val delays: Map<String, SubtitleDelayEntry> = emptyMap(),
)

/**
 * Onthoudt op dit toestel per titel (en per serie voor afleveringen) welke audiotaal je koos en welke
 * ondertitel (of "uit"), plus de ondertitelgewoonte per audiotaal. Spiegelt Apple's `VeyraAudioMemory`,
 * het `subtitle-memory.json` daarvan en `VeyraSubtitleMind`. Alleen eigen keuzes van de kijker komen
 * erin; de automatische keuze van de speler niet. Live tv en een uitgeschakeld kijkgeheugen doen niet mee.
 */
class TrackMemoryStore(
    val file: Path,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private fun load(): TrackMemoryData = runCatching {
        if (!Files.exists(file)) return@runCatching TrackMemoryData()
        json.decodeFromString<TrackMemoryData>(Files.readString(file))
    }.getOrDefault(TrackMemoryData())

    private fun save(data: TrackMemoryData) {
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(data))
        }
    }

    private fun update(change: (TrackMemoryData) -> TrackMemoryData) {
        save(change(load()))
    }

    /** De onthouden audiotaal voor deze titel, of die van de serie. */
    fun audioLanguage(contentId: String): String? {
        val data = load()
        return (data.audio[contentId] ?: seriesKey(contentId)?.let { data.audio[it] })?.language
    }

    /** De onthouden ondertitelkeuze ("off" of een taalcode) voor deze titel, of die van de serie. */
    fun subtitleChoice(contentId: String): String? {
        val data = load()
        return (data.subtitles[contentId] ?: seriesKey(contentId)?.let { data.subtitles[it] })?.language
    }

    /** De verschuiving die de kijker zelf koos voor deze titel, of die van de serie. */
    fun subtitleDelay(contentId: String): Double {
        val data = load()
        return (data.delays[contentId] ?: seriesKey(contentId)?.let { data.delays[it] })?.seconds ?: 0.0
    }

    /** Onthoudt de verschuiving, ook voor de serie; nul haalt haar bij allebei weg. */
    fun rememberSubtitleDelay(contentId: String, seconds: Double) = update { data ->
        val keys = listOfNotNull(contentId, seriesKey(contentId))
        val next = if (kotlin.math.abs(seconds) < 0.05) {
            data.delays - keys.toSet()
        } else {
            data.delays + keys.associateWith { SubtitleDelayEntry(seconds, now()) }
        }
        data.copy(
            delays = if (next.size <= MAX_ENTRIES) {
                next
            } else {
                next.entries.sortedByDescending { it.value.updatedAt }.take(MAX_ENTRIES).associate { it.key to it.value }
            },
        )
    }

    fun habit(): SubtitleHabit = load().habit

    /** Aantal onthouden audiotaalkeuzes voor "Wat Veyra onthoudt" (Apple: `VeyraWatchHistory.audio.count`). */
    fun audioCount(): Int = load().audio.size

    /** Aantal onthouden ondertitelkeuzes per titel. */
    fun subtitleCount(): Int = load().subtitles.size

    /**
     * Leesbare regels voor het overzicht, bijvoorbeeld "Engelse audio: Nederlandse ondertitels"
     * (Apple: `VeyraSubtitleMind.lines`).
     */
    fun habitLines(): List<String> {
        val data = load()
        val display = java.util.Locale.forLanguageTag("nl-NL")
        fun name(code: String): String {
            val raw = java.util.Locale.forLanguageTag(code).getDisplayLanguage(display)
            val text = raw.ifBlank { code }
            return text.replaceFirstChar { if (it.isLowerCase()) it.titlecase(display) else it.toString() }
        }
        return data.habit.table.keys.sorted().mapNotNull { audio ->
            val choice = data.habit.suggestion(audio) ?: return@mapNotNull null
            val audioName = name(audio)
            if (choice == SubtitleHabit.OFF) {
                "$audioName audio: geen ondertitels"
            } else {
                "$audioName audio: ${name(choice)} ondertitels"
            }
        }
    }

    /**
     * "Vergeet audiokeuzes" wist de onthouden audiotaal én ondertitel per titel, zoals Apple's
     * `VeyraWatchHistory.audio.reset()` + `subtitles.reset()`; de aangeleerde gewoonte blijft.
     */
    fun forgetAudio() {
        update { it.copy(audio = emptyMap(), subtitles = emptyMap(), delays = emptyMap()) }
    }

    /**
     * "Vergeet ondertitelgewoonte" wist alleen de aangeleerde gewoonte per audiotaal; de keuze per
     * titel hoort bij "Vergeet audiokeuzes" (Apple's `VeyraWatchHistory.subtitles.reset()`).
     */
    fun forgetSubtitleHabit() {
        update { it.copy(habit = SubtitleHabit()) }
    }

    /** Onthoudt één keuze, ook onder de serie van een aflevering. */
    private fun put(
        entries: Map<String, TrackMemoryEntry>,
        contentId: String,
        language: String,
    ): Map<String, TrackMemoryEntry> {
        val entry = TrackMemoryEntry(language, now())
        val next = HashMap(entries)
        next[contentId] = entry
        seriesKey(contentId)?.let { next[it] = entry }
        if (next.size > MAX_ENTRIES) {
            val overflow = next.size - MAX_ENTRIES
            next.entries.sortedBy { it.value.updatedAt }.take(overflow).map { it.key }.forEach { next.remove(it) }
        }
        return next
    }

    fun rememberAudio(contentId: String, language: String) {
        val code = PlaybackLanguages.normalizedLanguage(language) ?: return
        update { it.copy(audio = put(it.audio, contentId, code)) }
    }

    /** [language] is `null` voor "uit"; een leeg spoor zonder taal zegt niets en wordt niet onthouden. */
    fun rememberSubtitle(contentId: String, language: String?) {
        val code = if (language == null) {
            SubtitleHabit.OFF
        } else {
            PlaybackLanguages.normalizedLanguage(language) ?: return
        }
        update { it.copy(subtitles = put(it.subtitles, contentId, code)) }
    }

    /** Leert welke ondertitel de kijker bij deze audiotaal kiest (Apple's `VeyraSubtitleMind.record`). */
    fun recordHabit(audioLanguage: String?, subtitleLanguage: String?) {
        val audio = PlaybackLanguages.normalizedLanguage(audioLanguage) ?: return
        val choice = PlaybackLanguages.normalizedLanguage(subtitleLanguage) ?: SubtitleHabit.OFF
        update { it.copy(habit = it.habit.recorded(audio, choice)) }
    }

    /**
     * De kijker koos een audiotaal. De eerste vier seconden van een sessie zijn de automatische keuze
     * van Veyra zelf (Apple's `audioChosen`), dus dan wordt de taal niet als keuze onthouden; de
     * ondertitelgewoonte leert wel mee.
     */
    fun recordAudioChosen(
        contentId: String,
        language: String?,
        subtitleLanguage: String?,
        storeLanguage: Boolean,
    ) {
        if (storeLanguage) PlaybackLanguages.normalizedLanguage(language)?.let { rememberAudio(contentId, it) }
        recordHabit(language, subtitleLanguage)
    }

    /**
     * De kijker koos een ondertitel of "uit" ([language] `null`). Een spoor zonder taal (lege tekst)
     * wordt niet onthouden en zegt niets over een gewoonte (Apple's `subtitleChosen`).
     */
    fun recordSubtitleChosen(contentId: String, language: String?, audioLanguage: String?) {
        if (language == null) {
            rememberSubtitle(contentId, null)
        } else if (language.isNotBlank()) {
            rememberSubtitle(contentId, language)
        }
        if (language == null || language.isNotBlank()) recordHabit(audioLanguage, language)
    }

    companion object {
        const val MAX_ENTRIES = 500

        /**
         * De serieleutel van een aflevering: "tmdb:tv:ID:S:E" -> "tmdb:tv:ID" (Apple's
         * `VeyraTimingMemory.seriesKey`). Alles wat geen TMDB-aflevering is, heeft geen serie.
         */
        fun seriesKey(contentId: String): String? {
            if (!contentId.startsWith("tmdb:tv:")) return null
            val parts = contentId.split(':')
            if (parts.size <= 3) return null
            return parts.take(3).joinToString(":")
        }
    }
}
