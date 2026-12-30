package com.veyra.windows.playback.mpv

import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Leest een film van een IPTV-aanbieder met nooit meer dan één verbinding tegelijk (Apple:
 * `HTTPRangeByteSource` met `oneConnection`, 30 december 2026).
 *
 * De HTTP-lezer in mpv (ffmpeg) opent bij elke sprong eerst de nieuwe verbinding en sluit de oude
 * pas daarna, en alleen al het openen van een MKV springt twee keer (naar de inhoudsopgave achteraan
 * en terug). Een aanbieder die één verbinding toelaat ziet dan twee kijkers. Deze lezer sluit eerst en
 * opent dan pas.
 *
 * Alle functies behalve [cancel] worden door één thread van mpv tegelijk gebruikt.
 */
class SingleConnectionReader(
    private val url: String,
    private val headers: Map<String, String> = emptyMap(),
    private val client: OkHttpClient = defaultClient,
    private val pauseMs: (Int) -> Long = { attempt -> 500L shl attempt },
) {
    companion object {
        /** Zo ver vooruit is doorlezen goedkoper dan een nieuwe verbinding. */
        const val SKIP_LIMIT = 1L * 1024 * 1024
        const val ATTEMPTS = 3
        private const val USER_AGENT = "Veyra v0.3"

        /** Alleen een gewoon bestand; een afspeellijst bestaat uit losse stukken en gaat via mpv zelf. */
        fun suits(url: String): Boolean {
            val lower = url.lowercase()
            if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
            val path = lower.substringBefore('?').substringBefore('#')
            return !path.endsWith(".m3u8") && !path.endsWith(".mpd")
        }

        // Geen bewaarde verbindingen: wat klaar is, is bij de aanbieder ook echt dicht.
        internal fun clientBuilder(): OkHttpClient.Builder = OkHttpClient.Builder()
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .followRedirects(true)

        private val defaultClient: OkHttpClient by lazy { clientBuilder().build() }
    }

    @Volatile
    private var cancelled = false

    @Volatile
    private var call: Call? = null
    private var response: Response? = null
    private var body: InputStream? = null
    private var position = 0L

    /** De grootte van het bestand, of -1 als de aanbieder die niet noemt. */
    var size: Long = -1L
        private set

    /** Of springen kan: alleen als de aanbieder een deel van het bestand wil geven. */
    var seekable: Boolean = false
        private set

    /** Opent het bestand aan het begin; `false` als de aanbieder het niet geeft. */
    fun open(): Boolean = connect()

    /** Leest hooguit [count] bytes in [into]; 0 aan het einde en -1 als het bestand niet verder komt. */
    fun read(into: ByteArray, count: Int): Int {
        if (count <= 0) return 0
        var attempt = 0
        while (!cancelled) {
            if (size in 0..position) return 0
            if (body == null && !connect()) {
                if (!pause(attempt++)) return -1
                continue
            }
            try {
                val read = body!!.read(into, 0, minOf(count, into.size))
                if (read > 0) {
                    position += read
                    return read
                }
                close()
                // Zonder bekende grootte is dit het einde; met een grootte brak de aanbieder te vroeg af.
                if (size < 0 || position >= size) return 0
            } catch (_: IOException) {
                close()
            }
            if (!seekable || !pause(attempt++)) return -1
        }
        return -1
    }

    /** Verplaatst de leesplek; de nieuwe verbinding komt pas bij het lezen, als de oude dicht is. */
    fun seek(offset: Long): Long {
        if (offset < 0 || (size in 0 until offset)) return -1
        if (offset == position) return offset
        if (!seekable) return -1
        val ahead = offset - position
        if (body != null && ahead in 1..SKIP_LIMIT && skip(ahead)) return offset
        close()
        position = offset
        return offset
    }

    /** Breekt een lopend verzoek af, ook vanaf een andere thread. */
    fun cancel() {
        cancelled = true
        call?.cancel()
    }

    /** Sluit de verbinding. `cancel` en niet alleen `close`: dat laatste leest eerst nog even door. */
    fun close() {
        call?.cancel()
        call = null
        runCatching { response?.close() }
        response = null
        body = null
    }

    private fun connect(): Boolean {
        close()
        if (cancelled) return false
        val request = try {
            Request.Builder().url(url).header("User-Agent", USER_AGENT).also { builder ->
                for ((name, value) in headers) if (name.isNotBlank() && value.isNotBlank()) builder.header(name, value)
            }.header("Range", "bytes=$position-").header("Accept-Encoding", "identity").build()
        } catch (_: IllegalArgumentException) {
            return false
        }
        val next = client.newCall(request)
        call = next
        // `cancel` kan net hiervoor gekomen zijn en zag dan de vorige aanvraag.
        if (cancelled) next.cancel()
        val answer = try {
            next.execute()
        } catch (_: IOException) {
            call = null
            return false
        }
        response = answer
        val stream = answer.body?.byteStream()
        val partial = answer.code == 206
        if (stream == null || !answer.isSuccessful || (!partial && position > 0)) {
            close()
            return false
        }
        if (partial) {
            seekable = true
            answer.header("Content-Range")?.substringAfterLast('/')?.trim()?.toLongOrNull()?.let { size = it }
        } else {
            answer.body?.contentLength()?.takeIf { it > 0 }?.let { size = it }
        }
        body = stream
        return true
    }

    private fun skip(bytes: Long): Boolean {
        val stream = body ?: return false
        var left = bytes
        val scratch = ByteArray(64 * 1024)
        try {
            while (left > 0) {
                val read = stream.read(scratch, 0, minOf(left, scratch.size.toLong()).toInt())
                if (read <= 0) return false
                left -= read
                position += read
            }
        } catch (_: IOException) {
            return false
        }
        return true
    }

    /** Even wachten voor een nieuwe poging; `false` als het genoeg geweest is. */
    private fun pause(attempt: Int): Boolean {
        if (attempt >= ATTEMPTS || cancelled) return false
        var left = pauseMs(attempt)
        while (left > 0 && !cancelled) {
            val step = minOf(left, 100L)
            try {
                Thread.sleep(step)
            } catch (_: InterruptedException) {
                return false
            }
            left -= step
        }
        return !cancelled
    }
}
