package com.veyra.windows.playback.mpv

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** De lezer voor films van een aanbieder die één verbinding toelaat. */
class SingleConnectionReaderTest {
    private val file = ByteArray(4 * 1024 * 1024) { (it * 31 + it / 257).toByte() }
    private val requests = AtomicInteger(0)
    private val executor = Executors.newCachedThreadPool()
    private lateinit var server: HttpServer

    /** Zoveel bytes geeft de server per antwoord voordat hij afbreekt; `null` is het hele stuk. */
    @Volatile
    private var breakAfter: Int? = null

    @Volatile
    private var ranges = true

    private val open = AtomicInteger(0)
    private val mostOpen = AtomicInteger(0)

    private val client = SingleConnectionReader.clientBuilder()
        .eventListener(object : EventListener() {
            override fun connectionAcquired(call: Call, connection: Connection) {
                val now = open.incrementAndGet()
                mostOpen.updateAndGet { maxOf(it, now) }
            }

            override fun connectionReleased(call: Call, connection: Connection) {
                open.decrementAndGet()
            }
        })
        .build()

    @BeforeTest
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = executor
        server.createContext("/film.mkv", ::answer)
        server.start()
    }

    @AfterTest
    fun stop() {
        server.stop(0)
        executor.shutdownNow()
    }

    private fun answer(exchange: HttpExchange) {
        requests.incrementAndGet()
        val from = exchange.requestHeaders.getFirst("Range")?.removePrefix("bytes=")?.substringBefore('-')?.toIntOrNull() ?: 0
        val start = if (ranges) from else 0
        try {
            if (ranges) exchange.responseHeaders.add("Content-Range", "bytes $start-${file.size - 1}/${file.size}")
            exchange.sendResponseHeaders(if (ranges) 206 else 200, (file.size - start).toLong())
            val limit = breakAfter
            exchange.responseBody.write(file, start, if (limit == null) file.size - start else minOf(limit, file.size - start))
        } catch (_: IOException) {
            // De lezer brak af; dat hoort zo.
        } finally {
            exchange.close()
        }
    }

    private fun reader() = SingleConnectionReader(
        url = "http://127.0.0.1:${server.address.port}/film.mkv",
        client = client,
        pauseMs = { 1L },
    )

    private fun SingleConnectionReader.take(count: Int): ByteArray {
        val out = ByteArray(count)
        val part = ByteArray(32 * 1024)
        var at = 0
        while (at < count) {
            val read = read(part, minOf(part.size, count - at))
            if (read <= 0) break
            part.copyInto(out, at, 0, read)
            at += read
        }
        return out.copyOf(at)
    }

    @Test
    fun springenGeeftNooitTweeVerbindingen() {
        val reader = reader()
        assertTrue(reader.open())
        assertTrue(reader.seekable)
        assertEquals(file.size.toLong(), reader.size)
        assertContentEquals(file.copyOfRange(0, 1000), reader.take(1000))

        val end = file.size - 5000
        assertEquals(end.toLong(), reader.seek(end.toLong()))
        assertContentEquals(file.copyOfRange(end, file.size), reader.take(10_000))
        assertEquals(0, reader.read(ByteArray(10), 10))

        assertEquals(2000L, reader.seek(2000))
        assertContentEquals(file.copyOfRange(2000, 3000), reader.take(1000))
        reader.close()

        assertEquals(3, requests.get())
        assertEquals(1, mostOpen.get())
        assertEquals(0, open.get())
    }

    @Test
    fun eenKleinStukVooruitLeestGewoonDoor() {
        val reader = reader()
        assertTrue(reader.open())
        reader.take(1000)
        assertEquals(200_000L, reader.seek(200_000))
        assertContentEquals(file.copyOfRange(200_000, 201_000), reader.take(1000))
        reader.close()
        assertEquals(1, requests.get())
    }

    @Test
    fun eenAfgebrokenAntwoordGaatVerderOpDezelfdePlek() {
        breakAfter = 1_500_000
        val reader = reader()
        assertTrue(reader.open())
        assertContentEquals(file, reader.take(file.size))
        reader.close()
        assertEquals(1, mostOpen.get())
    }

    @Test
    fun zonderDelenKanErNietGesprongenWorden() {
        ranges = false
        val reader = reader()
        assertTrue(reader.open())
        assertFalse(reader.seekable)
        assertEquals(-1L, reader.seek(3_000_000))
        reader.close()
    }

    @Test
    fun naAfbrekenKomtErNietsMeer() {
        val reader = reader()
        assertTrue(reader.open())
        reader.cancel()
        assertEquals(-1, reader.read(ByteArray(10), 10))
        assertFalse(reader.open())
        reader.close()
    }

    @Test
    fun alleenGewoneBestanden() {
        assertTrue(SingleConnectionReader.suits("http://iptv.example.com/movie/a/b/1.mkv"))
        assertFalse(SingleConnectionReader.suits("http://iptv.example.com/movie/a/b/1.m3u8?x=1"))
        assertFalse(SingleConnectionReader.suits("file:///C:/film.mkv"))
    }
}
