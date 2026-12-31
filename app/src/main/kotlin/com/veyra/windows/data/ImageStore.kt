package com.veyra.windows.data

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Laadt poster- en achtergrondbeelden van TMDB, decodet ze met Skia (dezelfde decode als Compose Desktop
 * gebruikt) en bewaart een begrensd aantal in het geheugen. Napret van Coil in Strand, maar zonder
 * een aparte ImageLoader-configuratie: op Windows telt elke beginstap die zonder extra afhankelijkheid werkt.
 *
 * Eenzelfde adres wordt maar één keer tegelijk opgehaald: een kaart vraagt het beeld voor de
 * poster-tint (`PosterTint`) én voor de weergave zelf, en zonder deze samenvoeging ging elk beeld
 * twee keer over de lijn. Dat scheelt vooral bij Kronix, wiens `/art/`-route een limiet per adres
 * heeft (150 ineens, daarna 2 per seconde). Krijgt die route toch 429 of 503, dan wacht het laden
 * even en probeert het opnieuw in plaats van een lege kaart te laten staan.
 */
object ImageStore {
    private const val MAX_ATTEMPTS = 6

    private val memory = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > 160
    }

    /** De ophaalacties die lopen; een tweede vraag om hetzelfde adres wacht op dezelfde actie. */
    private val inFlight = HashMap<String, kotlinx.coroutines.Deferred<ImageBitmap?>>()
    private val lock = Any()

    /** De downloads hangen niet aan het scherm dat vroeg: scrollt een kaart weg, dan maakt de download af en staat het beeld klaar. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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

    /** Beelden waar bij de laatste poging geen antwoord op kwam: geen verbinding, of de server bleef om geduld vragen. */
    private val unanswered = ConcurrentHashMap.newKeySet<String>()

    /**
     * Bleef het antwoord uit bij de laatste poging? Een antwoord zonder beeld (404) zegt iets over dit ene beeld; geen
     * antwoord zegt iets over de server.
     */
    fun wasUnanswered(url: String, headers: Map<String, String> = emptyMap()): Boolean = key(url, headers) in unanswered

    private fun noteAnswer(cacheKey: String, missing: Boolean) {
        if (!missing) {
            unanswered.remove(cacheKey)
            return
        }
        if (unanswered.size > 500) unanswered.clear()
        unanswered.add(cacheKey)
    }

    /** Wist de bewaarde beelden in het geheugen (Instellingen > Data > Afbeeldingscache wissen). */
    fun clearMemory() {
        synchronized(memory) { memory.clear() }
    }

    suspend fun load(url: String, headers: Map<String, String> = emptyMap()): ImageBitmap? {
        val cacheKey = key(url, headers)
        peek(url, headers)?.let { return it }
        val job = synchronized(lock) {
            inFlight[cacheKey] ?: scope.async(start = CoroutineStart.LAZY) {
                try {
                    val bitmap = fetch(url, headers)
                    if (bitmap != null) synchronized(memory) { memory[cacheKey] = bitmap }
                    bitmap
                } finally {
                    synchronized(lock) { inFlight.remove(cacheKey) }
                }
            }.also { created ->
                inFlight[cacheKey] = created
                created.start()
            }
        }
        return runCatching { job.await() }.getOrNull()
    }

    /** Een ophaalactie met een korte herkansing voor de Kronix-beeldroute (429/503) en de 4xx/5xx-fout. */
    private suspend fun fetch(url: String, headers: Map<String, String>): ImageBitmap? =
        withContext(Dispatchers.IO) {
            var attempt = 0
            while (attempt < MAX_ATTEMPTS) {
                attempt += 1
                val outcome = runCatching {
                    val request = Request.Builder()
                        .url(url)
                        .header("Accept", "image/*")
                        .apply { headers.forEach { (name, value) -> header(name, value) } }
                        .build()
                    client.newCall(request).execute().use { response ->
                        when {
                            response.code == 429 || response.code == 503 || response.code == 408 -> {
                                val seconds = response.header("Retry-After")?.trim()?.toLongOrNull()
                                val wait = if (seconds != null && seconds > 0) seconds * 1000L else 400L * attempt
                                Attempt.Wait(wait.coerceIn(200L, 8_000L))
                            }
                            !response.isSuccessful -> Attempt.Done(null)
                            else -> {
                                val bytes = response.body?.bytes()
                                val bitmap = if (bytes == null || bytes.isEmpty()) {
                                    null
                                } else {
                                    org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()
                                }
                                Attempt.Done(bitmap)
                            }
                        }
                    }
                }.getOrElse { error -> Attempt.Done(null, unanswered = error is IOException) }
                when (outcome) {
                    is Attempt.Done -> {
                        noteAnswer(key(url, headers), missing = outcome.unanswered)
                        return@withContext outcome.bitmap
                    }
                    is Attempt.Wait -> {
                        if (attempt >= MAX_ATTEMPTS) {
                            noteAnswer(key(url, headers), missing = true)
                            return@withContext null
                        }
                        delay(outcome.millis)
                    }
                }
            }
            null
        }

    private sealed interface Attempt {
        data class Done(val bitmap: ImageBitmap?, val unanswered: Boolean = false) : Attempt
        data class Wait(val millis: Long) : Attempt
    }
}
