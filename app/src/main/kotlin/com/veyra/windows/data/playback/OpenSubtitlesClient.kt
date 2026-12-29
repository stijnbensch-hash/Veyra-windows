package com.veyra.windows.data.playback

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * OpenSubtitles (REST v1), de hoofdbron voor online ondertitels (Apple: `OpenSubtitlesClient`,
 * Google TV: `com.veyra.tv.data.OpenSubtitlesClient`). Zoekt op IMDb-id, kan op titel zoeken als er
 * geen id is, en kan inloggen zodat een download op de eigen teller van de kijker gaat.
 */
class OpenSubtitlesClient(
    private val apiKey: String,
    private val transport: OkHttpClient = SubtitleHttp.client,
) {
    private val base = "https://api.opensubtitles.com/api/v1/".toHttpUrl()

    suspend fun search(
        imdbID: String,
        type: String,
        seasonNumber: Int?,
        episodeNumber: Int?,
        languages: List<String>,
        movieHash: String? = null,
    ): List<SubtitleResult> {
        val numericID = normalizeIMDbID(imdbID) ?: throw SubtitleError.InvalidImdbId
        return searchNumber("imdb_id", numericID, type, seasonNumber, episodeNumber, languages, movieHash)
    }

    /**
     * Zoeken op het TMDB-nummer voor een titel zonder bekend IMDb-nummer (Apple's `OpenSubtitlesClient`,
     * 27 december 2026, 3036c665): even precies, terwijl zoeken op de (vaak Nederlandse) titel dan niets vindt.
     */
    suspend fun searchByTmdb(
        tmdbID: Long,
        type: String,
        seasonNumber: Int?,
        episodeNumber: Int?,
        languages: List<String>,
        movieHash: String? = null,
    ): List<SubtitleResult> {
        if (tmdbID <= 0) throw SubtitleError.InvalidImdbId
        return searchNumber("tmdb_id", tmdbID.toString(), type, seasonNumber, episodeNumber, languages, movieHash)
    }

    private suspend fun searchNumber(
        numberKey: String,
        number: String,
        type: String,
        seasonNumber: Int?,
        episodeNumber: Int?,
        languages: List<String>,
        movieHash: String?,
    ): List<SubtitleResult> = withContext(Dispatchers.IO) {
        if (type == "episode" && (seasonNumber == null || episodeNumber == null)) return@withContext emptyList()
        if (type != "movie" && type != "episode") return@withContext emptyList()

        val url = base.newBuilder()
            .addPathSegment("subtitles")
            .addQueryParameter("languages", languages.joinToString(","))
            .apply {
                if (type == "movie") {
                    addQueryParameter(numberKey, number)
                    addQueryParameter("type", "movie")
                } else {
                    addQueryParameter("parent_$numberKey", number)
                    addQueryParameter("season_number", seasonNumber.toString())
                    addQueryParameter("episode_number", episodeNumber.toString())
                    addQueryParameter("type", "episode")
                }
                if (!movieHash.isNullOrBlank()) addQueryParameter("moviehash", movieHash)
            }.build()

        parse(request(url))
    }

    suspend fun searchByTitle(
        query: String,
        type: String,
        year: Int?,
        seasonNumber: Int?,
        episodeNumber: Int?,
        languages: List<String>,
        movieHash: String? = null,
    ): List<SubtitleResult> = withContext(Dispatchers.IO) {
        val text = query.trim()
        if (text.isEmpty()) return@withContext emptyList()
        val series = type == "episode"
        val url = base.newBuilder()
            .addPathSegment("subtitles")
            .addQueryParameter("query", text)
            .addQueryParameter("languages", languages.joinToString(","))
            .addQueryParameter("type", if (series) "episode" else "movie")
            .apply {
                year?.let { addQueryParameter("year", it.toString()) }
                if (series) {
                    seasonNumber?.let { addQueryParameter("season_number", it.toString()) }
                    episodeNumber?.let { addQueryParameter("episode_number", it.toString()) }
                }
                if (!movieHash.isNullOrBlank()) addQueryParameter("moviehash", movieHash)
            }.build()
        parse(request(url))
    }

    suspend fun signIn(username: String, password: String): String = withContext(Dispatchers.IO) {
        val body = JSONObject().put("username", username.trim()).put("password", password)
        val url = base.newBuilder().addPathSegment("login").build()
        transport.newCall(
            Request.Builder().url(url)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .header("Api-Key", apiKey)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build(),
        ).execute().use { response ->
            if (response.code == 401) throw SubtitleError.BadCredentials
            if (!response.isSuccessful) throw SubtitleError.HttpError(response.code, "OpenSubtitles")
            val json = JSONObject(response.body?.string() ?: throw SubtitleError.InvalidResponse)
            json.optString("token").takeIf { it.isNotBlank() } ?: throw SubtitleError.BadCredentials
        }
    }

    suspend fun userInfo(token: String): OpenSubtitlesUser = withContext(Dispatchers.IO) {
        val url = base.newBuilder().addPathSegment("infos").addPathSegment("user").build()
        transport.newCall(
            Request.Builder().url(url)
                .header("Api-Key", apiKey)
                .header("Authorization", "Bearer $token")
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build(),
        ).execute().use { response ->
            if (response.code == 401) throw SubtitleError.BadCredentials
            if (!response.isSuccessful) throw SubtitleError.HttpError(response.code, "OpenSubtitles")
            val data = JSONObject(response.body?.string() ?: throw SubtitleError.InvalidResponse).optJSONObject("data")
                ?: throw SubtitleError.InvalidResponse
            OpenSubtitlesUser(
                userName = data.optString("user_name").takeIf { it.isNotBlank() },
                remainingDownloads = data.optInt("remaining_downloads", -1).takeIf { it >= 0 },
                allowedDownloads = data.optInt("allowed_downloads", 0),
                level = data.optString("level").takeIf { it.isNotBlank() },
                vip = data.optBoolean("vip", false),
            )
        }
    }

    suspend fun download(fileID: Int, token: String? = null): String = withContext(Dispatchers.IO) {
        val url = base.newBuilder().addPathSegment("download").build()
        val body = JSONObject().put("file_id", fileID)
        transport.newCall(
            Request.Builder().url(url)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .header("Api-Key", apiKey)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .apply { if (!token.isNullOrBlank()) header("Authorization", "Bearer $token") }
                .build(),
        ).execute().use { response ->
            if (response.code == 401) throw SubtitleError.BadCredentials
            if (!response.isSuccessful) throw SubtitleError.HttpError(response.code, "OpenSubtitles")
            JSONObject(response.body?.string() ?: throw SubtitleError.InvalidResponse).getString("link")
        }
    }

    private fun request(url: HttpUrl): Request =
        Request.Builder().url(url)
            .header("Api-Key", apiKey)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()

    private fun parse(request: Request): List<SubtitleResult> {
        transport.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw SubtitleError.HttpError(response.code, "OpenSubtitles")
            val body = response.body?.string() ?: throw SubtitleError.InvalidResponse
            val data = JSONObject(body).optJSONArray("data") ?: JSONArray()

            val results = mutableListOf<SubtitleResult>()
            val seenFileIds = mutableSetOf<Int>()
            for (i in 0 until data.length()) {
                val subtitle = data.optJSONObject(i) ?: continue
                val attributes = subtitle.optJSONObject("attributes") ?: continue
                val files = attributes.optJSONArray("files") ?: continue
                if (files.length() == 0) continue
                val file = files.optJSONObject(0) ?: continue
                val fileId = file.optInt("file_id")
                if (!seenFileIds.add(fileId)) continue

                val lang = normalizeLanguage(attributes.optString("language"))
                val release = attributes.optString("release").trim().takeIf { it.isNotBlank() }
                    ?: file.optString("file_name").trim().takeIf { it.isNotBlank() }
                results += SubtitleResult(
                    id = "${subtitle.optString("id")}-$fileId",
                    fileID = fileId,
                    language = lang,
                    displayLanguage = displayLanguage(lang),
                    name = release ?: "OpenSubtitles",
                    hearingImpaired = attributes.optBoolean("hearing_impaired", false),
                    forced = attributes.optBoolean("forced", false),
                    provider = SubtitleProvider.OpenSubtitles,
                    downloadCount = attributes.optInt("download_count", 0),
                    rating = attributes.optDouble("ratings", 0.0),
                    votes = attributes.optInt("votes", 0),
                    trusted = attributes.optBoolean("from_trusted", false),
                    aiTranslated = attributes.optBoolean("ai_translated", false),
                    machineTranslated = attributes.optBoolean("machine_translated", false),
                    fps = attributes.optDouble("fps", 0.0).takeIf { it > 0.0 },
                    hashMatch = attributes.optBoolean("moviehash_match", false),
                    releaseKey = release,
                )
            }
            return results
        }
    }

    private fun normalizeIMDbID(id: String): String? {
        val cleaned = id.trim().lowercase()
        val numeric = if (cleaned.startsWith("tt")) cleaned.drop(2) else cleaned
        return if (numeric.all { it.isDigit() } && numeric.isNotEmpty()) numeric else null
    }

    private fun normalizeLanguage(lang: String?): String = when (lang?.trim()?.lowercase()) {
        "dut", "nld" -> "nl"
        "eng" -> "en"
        null -> "und"
        else -> lang.trim().lowercase()
    }

    private fun displayLanguage(lang: String): String = when (lang) {
        "nl" -> "Nederlands"
        "en" -> "Engels"
        else -> java.util.Locale.forLanguageTag(lang).getDisplayLanguage(java.util.Locale.forLanguageTag("nl-NL"))
            .takeIf { it.isNotBlank() && !it.equals(lang, ignoreCase = true) }
            ?.replaceFirstChar { it.uppercase() } ?: lang.uppercase()
    }

    private companion object {
        const val USER_AGENT = "Veyra v0.3"
    }
}

/** Wat het ingelogde account over zichzelf zegt (Apple: `OpenSubtitlesAccount`). */
data class OpenSubtitlesUser(
    val userName: String?,
    /** Downloads die vandaag over zijn; null als de API het niet zei. */
    val remainingDownloads: Int?,
    val allowedDownloads: Int,
    val level: String?,
    val vip: Boolean,
) {
    val quotaLine: String
        get() {
            val left = remainingDownloads
            val limit = when {
                vip -> 1000
                allowedDownloads > 0 -> allowedDownloads
                else -> 20
            }
            return if (left != null) "$left van $limit downloads vandaag over." else "$limit downloads per dag met dit account."
        }
}
