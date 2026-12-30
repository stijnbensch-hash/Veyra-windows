package com.veyra.windows.data.playback

import com.veyra.windows.data.servers.PlayableSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * De online ondertitelbronnen achter één zoekopdracht: OpenSubtitles, SubDL en SubSource (Apple: `SubtitleService`,
 * Google TV: `SubtitleService`). Eén bron die faalt houdt de andere niet op; een lijst is nuttiger dan de fout
 * van één bron, en alleen als er niets gevonden is wordt de fout getoond. Alles draait buiten de UI-thread.
 */
class SubtitleService(private val settings: () -> PlaybackSettings) {

    /** De moviehash van wat speelt, één keer per adres berekend in plaats van per zoekopdracht. */
    @Volatile
    private var hashOf: Pair<String, String?>? = null

    /**
     * Zoekt ondertitels in de ingestelde taal (en de terugvaltaal). Zonder enige sleutel volgt [SubtitleError.NotConfigured].
     * Het [sound] van wat speelt is [PlayableSource] met adres en koppen, voor de hash.
     */
    suspend fun search(
        request: PlaybackRequest,
        language: PlaybackLanguage,
        source: PlayableSource,
    ): List<SubtitleResult> {
        val config = settings()
        if (!config.hasSubtitleSource) throw SubtitleError.NotConfigured
        val release = request.releaseName
        val languages = linkedSetOf(language).apply { add(config.subtitleFallback) }
        val results = mutableListOf<SubtitleResult>()
        var firstError: Throwable? = null
        var anyFound = false

        for (lang in languages) {
            val outcomes = try {
                searchLanguage(request, lang, source, config)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                if (firstError == null) firstError = failure
                continue
            }
            results += outcomes
            if (outcomes.isNotEmpty()) {
                anyFound = true
                break
            }
        }

        val merged = results.filter { config.subtitleHearing.keeps(it.hearingImpaired) }
        if (merged.isEmpty()) {
            if (results.isNotEmpty()) throw SubtitleError.OnlyHearingImpaired
            firstError?.let { throw it }
            return emptyList()
        }
        if (!anyFound) return emptyList()
        return SubtitleMatch.ranked(
            values = merged,
            release = release,
            videoFps = SubtitleMatch.frameRate(release),
            fullTrack = config.subtitleMode != SubtitleMode.ForcedOnly,
            prefersHearing = config.subtitleHearing == HearingPreference.Prefer,
        )
    }

    private suspend fun searchLanguage(
        request: PlaybackRequest,
        language: PlaybackLanguage,
        source: PlayableSource,
        config: PlaybackSettings,
    ): List<SubtitleResult> {
        val openKey = config.openSubtitlesApiKey
        // De vingerafdruk leest begin en einde van het bestand naast de speler om. Bij een IPTV-aanbieder is
        // dat een tweede kijker, dus daar zoekt Veyra alleen op titel.
        val hash = if (openKey.isNotBlank() && !source.isFromIptv) movieHash(source.url, source.headers) else null
        val open = openSubtitlesSearch(request, language, openKey, hash)
        val outcomes = listOfNotNull(open) + listOfNotNull(
            runCatchingProvider { searchSubDl(request, language, config.subDLKey) },
            runCatchingProvider { searchSubSource(request, language, config.subSourceKey) },
        )
        // fout van de eerste bron doorspelen als er niets gevonden is
        val found = outcomes.flatMap { it.results }
        if (found.isEmpty()) {
            outcomes.firstNotNullOfOrNull { it.error }?.let { throw it }
        }
        return found
    }

    private data class Outcome(val results: List<SubtitleResult>, val error: Throwable?) {
        constructor() : this(emptyList(), null)
    }

    private suspend fun runCatchingProvider(block: suspend () -> List<SubtitleResult>): Outcome? = try {
        Outcome(block(), null)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: SubtitleError.MissingSubDlKey) {
        null
    } catch (failure: SubtitleError.MissingSubSourceKey) {
        null
    } catch (failure: SubtitleError.InvalidSubDlQuery) {
        Outcome(emptyList(), failure)
    } catch (failure: Exception) {
        Outcome(emptyList(), failure)
    }

    private suspend fun openSubtitlesSearch(
        request: PlaybackRequest,
        language: PlaybackLanguage,
        apiKey: String,
        hash: String?,
    ): Outcome? {
        if (apiKey.isBlank()) return null
        val client = OpenSubtitlesClient(apiKey)
        val type = if (request.isEpisode) "episode" else "movie"
        val languages = listOf(language.primaryCode)
        val first = openAttempt(client, request, type, languages, hash)
        val error = first.error ?: return first
        if (!SubtitleRetry.isTransient(error)) return first
        delay(800)
        return openAttempt(client, request, type, languages, hash)
    }

    private suspend fun openAttempt(
        client: OpenSubtitlesClient,
        request: PlaybackRequest,
        type: String,
        languages: List<String>,
        hash: String?,
    ): Outcome = try {
        val results = when {
            !request.imdbId.isNullOrBlank() -> runCatching {
                client.search(request.imdbId!!, type, request.season, request.episode, languages, hash)
            }.getOrElse { error ->
                if (error is SubtitleError.InvalidImdbId) numberOrTitleSearch(client, request, type, languages, hash)
                else throw error
            }
            else -> numberOrTitleSearch(client, request, type, languages, hash)
        }
        Outcome(results, null)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Outcome(emptyList(), failure)
    }

    /**
     * Zonder geldig IMDb-nummer eerst het TMDB-nummer, en pas als dat niet kan de titel (Apple, 3036c665):
     * een Nederlandse titel vindt bij OpenSubtitles vaak niets.
     */
    private suspend fun numberOrTitleSearch(
        client: OpenSubtitlesClient,
        request: PlaybackRequest,
        type: String,
        languages: List<String>,
        hash: String?,
    ): List<SubtitleResult> {
        val tmdb = request.tmdbId
        if (tmdb != null && tmdb > 0) {
            try {
                return client.searchByTmdb(tmdb, type, request.season, request.episode, languages, hash)
            } catch (failure: SubtitleError.InvalidImdbId) {
                // Geen bruikbaar TMDB-nummer: val terug op de titel.
            }
        }
        return client.searchByTitle(request.queryTitle, type, request.year, request.season, request.episode, languages, hash)
    }

    private suspend fun searchSubDl(request: PlaybackRequest, language: PlaybackLanguage, apiKey: String): List<SubtitleResult> =
        SubDLClient().search(
            imdbID = request.imdbId,
            tmdbID = request.tmdbId,
            title = request.queryTitle,
            type = if (request.isEpisode) "Episode" else "Movie",
            year = request.year,
            seasonNumber = request.season,
            episodeNumber = request.episode,
            languageCode = language.primaryCode,
            displayLanguage = language.label,
            apiKey = apiKey,
        )

    private suspend fun searchSubSource(request: PlaybackRequest, language: PlaybackLanguage, apiKey: String): List<SubtitleResult> =
        SubSourceClient().search(
            imdbId = request.imdbId,
            title = request.queryTitle,
            type = if (request.isEpisode) "Episode" else "Movie",
            year = request.year,
            seasonNumber = request.season,
            episodeNumber = request.episode,
            languageCode = language.primaryCode,
            displayLanguage = language.label,
            apiKey = apiKey,
        )

    /**
     * Downloadt één uitkomst en geeft het losse bestand terug. Met een [durationSeconds] wordt de lengte van de
     * ondertitel eerst tegen die van wat speelt gelegd: een ondertitel van een andere versie eindigt veel te
     * vroeg of te laat en mag niet stil de gekozen ondertitel worden.
     */
    suspend fun download(
        result: SubtitleResult,
        durationSeconds: Double? = null,
    ): File = withContext(Dispatchers.IO) {
        val config = settings()
        val file = when (result.provider) {
            SubtitleProvider.OpenSubtitles -> {
                if (config.openSubtitlesApiKey.isBlank()) throw SubtitleError.MissingOpenSubtitlesKey
                downloadOpenSubtitles(result, config.openSubtitlesApiKey)
            }
            SubtitleProvider.SubDL -> {
                if (config.subDLKey.isBlank()) throw SubtitleError.MissingSubDlKey
                SubDLClient().download(result.subDlPath ?: "", config.subDLKey)
            }
            SubtitleProvider.SubSource -> {
                if (config.subSourceKey.isBlank()) throw SubtitleError.MissingSubSourceKey
                SubSourceClient().download(result.subSourceId ?: 0, config.subSourceKey)
            }
        }
        if (durationSeconds != null && durationSeconds > 600) {
            val end = runCatching { SubtitleFiles.lastCueEnd(SubtitleFiles.decode(file.readBytes())) }.getOrNull()
            if (end != null && !SubtitleMatch.isPlausible(end, durationSeconds)) {
                file.delete()
                throw SubtitleError.ImplausibleLength
            }
        }
        file
    }

    private suspend fun downloadOpenSubtitles(result: SubtitleResult, apiKey: String): File {
        val client = OpenSubtitlesClient(apiKey)
        val link = client.download(result.fileID)
        val transport = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
        return transport.newCall(Request.Builder().url(link).build()).execute().use { response ->
            if (!response.isSuccessful) throw SubtitleError.HttpError(response.code, "OpenSubtitles")
            val bytes = response.body?.bytes() ?: throw SubtitleError.InvalidResponse
            SubtitleFiles.temp("veyra-open-", bytes, null)
        }
    }

    suspend fun movieHash(url: String, headers: Map<String, String> = emptyMap()): String? {
        if (url.isBlank()) return null
        hashOf?.let { (known, value) -> if (known == url) return value }
        val value = withContext(Dispatchers.IO) { MovieHash.compute(url, headers) }
        hashOf = url to value
        return value
    }
}
