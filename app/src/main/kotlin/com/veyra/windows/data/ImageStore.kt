package com.veyra.windows.data

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Laadt poster- en achtergrondbeelden van TMDB, decodet ze met Skia (dezelfde decode als Compose Desktop
 * gebruikt) en bewaart een begrensd aantal in het geheugen. Napret van Coil in Strand, maar zonder
 * een aparte ImageLoader-configuratie: op Windows telt elke beginstap die zonder extra afhankelijkheid werkt.
 */
object ImageStore {
    private val memory = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > 160
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** Een beeldsleutel die de kop (bijv. een Jellyfin-token) niet bewaart, maar wel onderscheidt. */
    private fun key(url: String, headers: Map<String, String>): String {
        if (headers.isEmpty()) return url
        val signature = headers.toSortedMap().entries.joinToString(";") { "${it.key}=${it.value}" }
        return "$url#${signature.hashCode()}"
    }

    fun peek(url: String, headers: Map<String, String> = emptyMap()): ImageBitmap? =
        synchronized(memory) { memory[key(url, headers)] }

    suspend fun load(url: String, headers: Map<String, String> = emptyMap()): ImageBitmap? {
        val cacheKey = key(url, headers)
        peek(url, headers)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "image/*")
                    .apply { headers.forEach { (name, value) -> header(name, value) } }
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@runCatching null
                    val bytes = response.body?.bytes() ?: return@runCatching null
                    if (bytes.isEmpty()) return@runCatching null
                    org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()
                }
            }.getOrNull()
        }?.also { bitmap -> synchronized(memory) { memory[cacheKey] = bitmap } }
    }
}
