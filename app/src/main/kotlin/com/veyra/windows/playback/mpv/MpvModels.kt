package com.veyra.windows.playback.mpv

import com.veyra.windows.data.playback.SubtitleName
import com.veyra.windows.data.playback.TrackDescriptor

/** Eén track uit mpv's `track-list`: audio of ingebakken/externe ondertitel. */
data class MpvTrack(
    val id: Int,
    /** "audio", "video" of "sub". */
    val type: String,
    val language: String? = null,
    val title: String? = null,
    val forced: Boolean = false,
    val selected: Boolean = false,
    val external: Boolean = false,
    /** Aantal kanalen van een audiotrack (`demux-channel-count`); `null` als mpv het niet zegt. */
    val channels: Int? = null,
    /** Of mpv dit spoor als standaardspoor markeert (`default`). */
    val isDefault: Boolean = false,
    /** De soort van het spoor (`codec`), bijvoorbeeld "subrip" of "hdmv_pgs_subtitle". */
    val codec: String? = null,
) {
    val displayName: String
        get() {
            val languageName = language?.trim()?.takeIf { it.isNotEmpty() && it != "und" }?.let { code ->
                java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.forLanguageTag("nl-NL"))
                    .takeIf { it.isNotBlank() && !it.equals(code, ignoreCase = true) }
                    ?.replaceFirstChar { it.uppercase() } ?: code.uppercase()
            }
            val parts = mutableListOf<String>()
            if (languageName != null) parts += languageName
            if (!title.isNullOrBlank()) parts += title.trim()
            if (forced) parts += "Verplicht"
            if (parts.isEmpty()) parts += if (type == "audio") "Audiotrack $id" else "Ondertitel $id"
            return parts.joinToString(" · ")
        }

    fun toDescriptor(): TrackDescriptor = TrackDescriptor(
        language = language,
        title = title,
        // Apple's `VeyraSubtitleName`: ook een spoor dat alleen in zijn naam "forced" heet telt als
        // verplicht, en SDH/CC/HI in de naam herkent een spoor voor doven en slechthorenden.
        forced = SubtitleName.isForced(forced, title),
        channels = channels,
        isDefault = isDefault,
        hearingImpaired = SubtitleName.isHearingImpaired(title),
    )
}

/** Eén hoofdstuk uit mpv's `chapter-list` (Apple: `VeyraChapter`). */
data class MpvChapter(
    val title: String,
    val startSeconds: Double,
)

/** Waarom mpv het bestand heeft gestopt. */
enum class MpvEndReason {
    Eof, Stopped, Error, Redirect, Unknown;

    companion object {
        fun of(raw: Int): MpvEndReason = when (raw) {
            LibMpv.END_FILE_EOF -> Eof
            LibMpv.END_FILE_STOP -> Stopped
            LibMpv.END_FILE_ERROR -> Error
            LibMpv.END_FILE_REDIRECT -> Redirect
            else -> Unknown
        }
    }
}

/**
 * Het volume van de speler (mpv: `volume`, standaard begrensd op 130%). De kijker verstelt het in de
 * spelerbalk en met de pijltjestoetsen (de Windows-uitzondering naast de volumeknoppen van de pc).
 * Eén plek voor de grens, zodat de balk, de toetsen en mpv hetzelfde maximum aanhouden.
 */
object PlaybackVolume {
    const val MAX = 130

    /** Volgende stand na [delta] (bijvoorbeeld +5 of −5), binnen 0..[MAX]. */
    fun step(current: Int, delta: Int): Int = (current + delta).coerceIn(0, MAX)
}

/** De momentopname van de speler die het scherm toont. */
data class MpvState(
    val loaded: Boolean = false,
    /** Er staat echt beeld; [loaded] is al waar zodra mpv het bestand heeft geopend. */
    val pictureShown: Boolean = false,
    val paused: Boolean = false,
    val buffering: Boolean = false,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val eofReached: Boolean = false,
    val audioTracks: List<MpvTrack> = emptyList(),
    val subtitleTracks: List<MpvTrack> = emptyList(),
    val selectedAudioId: Int? = null,
    val selectedSubtitleId: Int? = null,
    /** Tweede ondertitel naast de gewone (mpv: `secondary-sid`; Apple: `selectSecondSubtitle`). */
    val secondarySubtitleId: Int? = null,
    /** Hoofdstukken van de bron; leeg als de bron er geen heeft of er maar één is (Apple: `chapters`). */
    val chapters: List<MpvChapter> = emptyList(),
    val subtitlesDisabled: Boolean = false,
    val volume: Int = 100,
    val loadError: String? = null,
)

/** Een fout van mpv omgezet naar een zin die de kijker iets zegt (Apple: `PlaybackRecovery`). */
data class MpvError(
    val code: Int,
    val message: String,
    val raw: String?,
) {
    val recoverable: Boolean get() = code != 0

    /** Er liep al een verbinding met deze aanbieder; er is niets geopend (Apple: `ProviderLineBusy`). */
    val isLineBusy: Boolean get() = code == LINE_BUSY

    companion object {
        /** Geen code van mpv: die zijn nooit lager dan -100. */
        const val LINE_BUSY = -1_000
    }
}

/** Welke foutcodes van mpv opnieuw proberen waard zijn en hoe ze in gewone taal klinken (Apple: `PlaybackRecovery`). */
object MpvRecovery {
    /**
     * Stopte het bestand ruim voor zijn einde? Dan viel de bron weg en is er niets uitgekeken. Zonder
     * bekende duur (live) valt dat niet te zeggen.
     */
    fun endedEarly(positionSeconds: Double, durationSeconds: Double): Boolean =
        durationSeconds > 0 && durationSeconds - positionSeconds > maxOf(30.0, durationSeconds * 0.05)

    /**
     * mpv's foutcodes uit `client.h`: -2 = geen geheugen, -4 = ongeldige parameter,
     * -8 = eigenschap bestaat niet, -9 = verkeerd eigenschapsformaat, -10 = eigenschap niet beschikbaar,
     * -12 = commando mislukt, -13 = laden mislukt, -14 = audio-uitvoer mislukt, -15 = video-uitvoer mislukt,
     * -16 = onbekend formaat, -17 = niets om af te spelen, -18 = onbekende inhoud, -19 = niet ondersteund.
     *
     * Netwerk- en demuxfouten komen als -13 (laden mislukt) binnen, een decoderfout als -16/-18/-19.
     * Een tweede poging heeft zin bij -13 en -17 (soms een hapering van de server); een verkeerde
     * parameter (-4) of een onbekende eigenschap (-8) lost een nieuwe poging niet op.
     */
    fun isRetryable(code: Int): Boolean = code == -13 || code == -17 || code == -16 || code == -18

    fun message(error: Int, raw: String?): String = when (error) {
        -2 -> "Er is geen geheugen meer vrij voor de speler."
        -4 -> "De speler kreeg een ongeldige parameter."
        -8 -> "Deze instelling bestaat niet in de speler."
        -12 -> "De opdracht aan de speler mislukte."
        -13 -> "De bron kon niet worden geladen. De server antwoordt niet of de link is verlopen."
        -14 -> "De audio-uitvoer kon niet worden gestart."
        -15 -> "De video-uitvoer kon niet worden gestart."
        -16 -> "De video- of audiostream kon niet worden gedecodeerd."
        -17 -> "Er is niets om af te spelen."
        -18 -> "De inhoud van de bron is niet herkend."
        -19 -> "Deze bron wordt door de speler niet ondersteund."
        else -> raw?.takeIf { it.isNotBlank() } ?: "De speler gaf foutcode $error."
    }
}
