package com.veyra.windows.data.playback

import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * OpenSubtitles' moviehash van een bestand dat via HTTP speelt (Apple/Android: `MovieHash`). Leest alleen het
 * eerste en het laatste blok van 64 KiB met Range-aanvragen, zodat een film van 20 GB niet wordt gedownload.
 * Ondersteunt de server geen Range (geen 206), dan is er geen hash en blijft `moviehash_match` uit.
 */
object MovieHash {
    private const val CHUNK = 64 * 1024
    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    fun compute(url: String, headers: Map<String, String> = emptyMap()): String? {
        return runCatching {
            val first = range(url, headers, 0L, CHUNK - 1L) ?: return null
            val total = first.second ?: return null
            if (total < 2L * CHUNK) return null
            val head = first.first
            val tail = range(url, headers, total - CHUNK, total - 1)?.first ?: return null
            if (head.size < CHUNK || tail.size < CHUNK) return null

            var hash = total
            for (offset in 0 until CHUNK step 8) {
                hash += readUInt64(head, offset) + readUInt64(tail, offset)
            }
            String.format(Locale.ROOT, "%016x", hash)
        }.getOrNull()
    }

    /** Geeft (bytes, totaalgrootte) van het gevraagde bereik, of null als de server geen 206 teruggeeft. */
    private fun range(url: String, headers: Map<String, String>, start: Long, end: Long): Pair<ByteArray, Long?>? {
        val builder = Request.Builder().url(url).header("Range", "bytes=$start-$end")
        headers.forEach { (key, value) -> builder.header(key, value) }
        http.newCall(builder.build()).execute().use { response ->
            if (response.code != 206) return null
            val total = response.header("Content-Range")?.substringAfterLast('/')?.trim()?.toLongOrNull()
            val bytes = response.body?.bytes() ?: return null
            return bytes to total
        }
    }

    private fun readUInt64(bytes: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0 until 8) {
            value = value or ((bytes[offset + i].toLong() and 0xFF) shl (8 * i))
        }
        return value
    }
}
