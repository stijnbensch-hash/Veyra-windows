package com.veyra.windows.data.servers

import kotlinx.coroutines.CancellationException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Begrensde wandeling door een WebDAV-map, tien minuten bewaard per account (Apple: `WebDAVLibraryIndex`,
 * Google TV: `WebDavLibrary`). WebDAV heeft geen catalogus; de bestandsnamen zeggen welk film of aflevering
 * het is, via [WebDavNameParser].
 */
class WebDavLibrary(private val now: () -> Long = System::currentTimeMillis) {
    data class File(val url: String, val name: String, val folders: List<String>, val size: Long?)

    private val cache = ConcurrentHashMap<String, Pair<Long, List<File>>>()

    fun forget(accountId: String) {
        cache.remove(accountId)
    }

    fun forgetAll() {
        cache.clear()
    }

    suspend fun files(account: MediaServerAccount, client: WebDavClient): List<File> {
        cache[account.id]?.takeIf { now() - it.first < CACHE_TTL_MS }?.let { return it.second }
        val result = crawl(client)
        // Een lege of mislukte wandeling wordt niet bewaard; anders zou een tijdelijk weggevallen NAS
        // tien minuten "geen bron" blijven zeggen.
        if (result.isNotEmpty()) cache[account.id] = now() to result
        return result
    }

    private suspend fun crawl(client: WebDavClient): List<File> {
        data class Folder(val url: String, val path: List<String>)

        var level = listOf(Folder(client.baseUrl, emptyList()))
        val files = ArrayList<File>()
        var visited = 0
        for (depth in 0..MAX_DEPTH) {
            if (level.isEmpty() || visited >= MAX_FOLDERS || files.size >= MAX_FILES) break
            val next = ArrayList<Folder>()
            for (folder in level) {
                if (visited >= MAX_FOLDERS) break
                visited++
                val entries = try {
                    client.list(folder.url)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: ServerFailure) {
                    if (depth == 0) throw error else continue
                }
                for (entry in entries) {
                    if (entry.isDirectory) {
                        if (depth < MAX_DEPTH) next += Folder(entry.url, folder.path + entry.name)
                    } else if (WebDavNameParser.isVideo(entry.name)) {
                        files += File(entry.url, entry.name, folder.path, entry.size)
                    }
                }
            }
            level = next
        }
        return files
    }

    suspend fun sources(query: TitleQuery, account: MediaServerAccount, client: WebDavClient): List<PlayableSource> {
        val all = files(account, client)
        val matches = all.filter { file ->
            if (query.isEpisode) {
                val season = query.season
                val episode = query.episode
                season != null && episode != null &&
                    WebDavNameParser.matchesEpisode(file.name, file.folders, query.title, season, episode)
            } else {
                WebDavNameParser.matchesMovie(file.name, file.folders, query.title, query.year)
            }
        }
        return matches.map { file ->
            val parsed = WebDavNameParser.parse(file.name)
            val extension = file.name.substringAfterLast('.', "").uppercase(Locale.ROOT).takeIf { it.isNotEmpty() }
            val parts = listOfNotNull(
                parsed.resolution,
                parsed.codec,
                extension,
                formatSizeBytes(file.size),
            )
            PlayableSource(
                id = "webdav-${account.id}-${file.url.hashCode()}",
                serverId = account.id,
                serverName = account.name,
                name = file.name,
                description = parts.joinToString(" · "),
                url = file.url,
                headers = client.playbackHeaders(file.url),
                releaseName = file.name,
                group = account.name,
                sizeBytes = file.size,
                container = file.name.substringAfterLast('.', "").lowercase(Locale.ROOT).takeIf { it.isNotEmpty() },
            )
        }
    }

    companion object {
        private const val CACHE_TTL_MS = 10 * 60_000L
        private const val MAX_DEPTH = 5
        private const val MAX_FOLDERS = 400
        private const val MAX_FILES = 6_000
    }
}
