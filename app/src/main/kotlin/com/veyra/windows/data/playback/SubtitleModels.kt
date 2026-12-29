package com.veyra.windows.data.playback

/**
 * Waar een online ondertitel vandaan komt (Apple: `VeyraSubtitleResult.Provider`, Google TV: `SubtitleProvider`).
 * Eén lijst voor de kijker; de bron blijft per regel zichtbaar en bepaalt waar het bestand wordt opgehaald.
 */
enum class SubtitleProvider(val title: String) {
    OpenSubtitles("OpenSubtitles"),
    SubDL("SubDL"),
    SubSource("SubSource");

    companion object {
        fun of(title: String?): SubtitleProvider =
            entries.firstOrNull { it.title.equals(title?.trim(), ignoreCase = true) } ?: OpenSubtitles
    }
}

/**
 * Eén gevonden ondertitel, ongeacht de bron (Apple: `VeyraSubtitleResult`). De velden na [forced] dienen
 * voor het kiezen van de beste (zie [SubtitleMatch]); ze hebben een standaardwaarde zodat een antwoord van
 * OpenSubtitles zo kort mogelijk blijft.
 */
data class SubtitleResult(
    val id: String,
    val fileID: Int,
    val language: String,
    val displayLanguage: String,
    val name: String,
    val hearingImpaired: Boolean,
    val forced: Boolean,
    val provider: SubtitleProvider = SubtitleProvider.OpenSubtitles,
    /** Het downloadpad van SubDL (`/subtitle/...`); SubDL heeft geen bestands-id. */
    val subDlPath: String? = null,
    /** Het nummer van SubSource, voor de download (`/subtitles/{id}/download`). */
    val subSourceId: Int? = null,
    val downloadCount: Int = 0,
    val rating: Double = 0.0,
    val votes: Int = 0,
    val trusted: Boolean = false,
    val aiTranslated: Boolean = false,
    val machineTranslated: Boolean = false,
    /** De beeldsnelheid waarvoor de ondertitel is gemaakt; een andere loopt langzaam uit de pas. */
    val fps: Double? = null,
    /** De bron zegt dat deze ondertitel precies bij dit bestand hoort (moviehash). */
    val hashMatch: Boolean = false,
    /** Een heel seizoen in één bestand: bruikbaar, maar minder precies dan één aflevering. */
    val fullSeason: Boolean = false,
    /** Hoe de ondertitel heet: de release- of bestandsnaam, voor het ontdubbelen. */
    val releaseKey: String? = null,
) {
    val displayName: String
        get() {
            val parts = mutableListOf(displayLanguage)
            if (hearingImpaired) parts.add("SDH")
            if (forced) parts.add("Forced")
            return parts.joinToString(" · ")
        }

    /** Een korte hint voor de lijst: waarom deze bovenaan staat, of juist niet (Apple: `qualityNote`). */
    val qualityNote: String?
        get() = when {
            hashMatch -> "Past bij dit bestand"
            machineTranslated -> "Machinevertaald"
            aiTranslated -> "Vertaald met AI"
            fullSeason -> "Compleet seizoen"
            else -> null
        }

    /** De sleutel waarop ontdubbeld wordt: dezelfde ondertitel van twee bronnen is er één. */
    val duplicateKey: String
        get() {
            val release = (releaseKey ?: name).lowercase().filter { it.isLetterOrDigit() }
            return "$language|$release|$hearingImpaired|$forced"
        }
}

sealed class SubtitleError(override val message: String) : Exception(message) {
    object NotConfigured : SubtitleError("Vul een OpenSubtitles-, SubDL- of SubSource-sleutel in via Instellingen → Ondertitels.")
    object MissingOpenSubtitlesKey : SubtitleError("Er is geen OpenSubtitles API-sleutel ingesteld.")
    object InvalidImdbId : SubtitleError("De IMDb-ID is ongeldig.")
    object InvalidResponse : SubtitleError("De ondertitelbron gaf een ongeldig antwoord.")
    object BadCredentials : SubtitleError("OpenSubtitles herkent deze gebruikersnaam of dit wachtwoord niet.")
    object ImplausibleLength : SubtitleError("Deze ondertitel hoort bij een andere versie van de film.")
    object OnlyHearingImpaired : SubtitleError("Er zijn alleen ondertitels met geluidsbeschrijving gevonden. Zet 'Slechthorenden' op 'Liever niet' om ze te zien.")
    object MissingSubDlKey : SubtitleError("Er is geen SubDL-sleutel ingesteld.")
    object BadSubDlKey : SubtitleError("SubDL herkent deze sleutel niet. Controleer hem in je SubDL-account.")
    object InvalidSubDlQuery : SubtitleError("SubDL heeft een titel of identificatie nodig om te zoeken.")
    object InvalidSubDlPath : SubtitleError("De downloadlink van SubDL is ongeldig.")
    object MissingSubSourceKey : SubtitleError("Er is geen SubSource-sleutel ingesteld.")
    object BadSubSourceKey : SubtitleError("SubSource herkent deze sleutel niet. Controleer hem in je SubSource-account.")
    object SubSourceRateLimited : SubtitleError("SubSource heeft het maximum aantal aanvragen bereikt. Probeer het zo meteen opnieuw.")
    object SubSourceNotFound : SubtitleError("SubSource heeft deze titel of ondertitel niet.")
    object InvalidSubSourcePath : SubtitleError("De downloadlink van SubSource is ongeldig.")
    object EmptyArchive : SubtitleError("In het bestand zat geen leesbare ondertitel.")
    object NoSource : SubtitleError("Geen enkele ondertitelbron gaf een bruikbaar bestand terug.")
    class HttpError(val code: Int, val source: String) : SubtitleError(
        if (source == "OpenSubtitles" && code == 406) "OpenSubtitles heeft het dagquotum bereikt."
        else "$source gaf HTTP $code.",
    ) {
        /** 406 is het dagquotum van OpenSubtitles: een volgend bestand van die bron komt dan ook niet (Apple, 3036c665). */
        val isDayQuota: Boolean get() = source == "OpenSubtitles" && code == 406
    }
    class Server(message: String, source: String) : SubtitleError(if (message.isBlank()) "$source gaf een fout terug." else "$source: $message")
    class NotFound(source: String) : SubtitleError("$source vond de ondertitel niet.")
}

/** Een geladen ondertitelbestand dat aan de speler is gegeven (Apple: `VeyraLoadedSubtitle`). */
data class LoadedSubtitle(
    val path: String,
    val result: SubtitleResult?,
    val displayName: String,
    val language: String?,
    /** Vertraging in seconden die de kijker of het vorige onthouden had; mpv krijgt die via `sub-delay`. */
    val delaySeconds: Double = 0.0,
)

object SubtitleRetry {
    /** Welke fouten de moeite van een tweede poging waard zijn (Apple: `SubtitleService.isTransient`). */
    fun isTransient(error: Throwable): Boolean = when (error) {
        is java.io.IOException -> true
        is SubtitleError.HttpError -> error.message?.let { Regex("HTTP (\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull() }
            ?.let { it == 408 || it == 429 || it >= 500 } == true
        is SubtitleError.InvalidResponse -> true
        else -> false
    }
}
