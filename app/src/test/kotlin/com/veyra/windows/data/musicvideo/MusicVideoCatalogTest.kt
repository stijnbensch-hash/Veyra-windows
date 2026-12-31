package com.veyra.windows.data.musicvideo

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MusicVideoCatalogTest {
    private class Fake(var body: String = "{}", var code: Int = 200) {
        val urls = ArrayList<String>()
        val client: OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            urls += request.url.toString()
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("test")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
    }

    @Test
    fun leestEenRijUitDeCatalogus() {
        val row = JSONObject(
            """
            {
              "wrapperType":"track","kind":"music-video","trackId":123,"trackName":"One",
              "artistId":9,"artistName":"Metallica","collectionName":"The Videos",
              "primaryGenreName":"Metal","releaseDate":"1991-01-01T08:00:00Z",
              "trackTimeMillis":281000,
              "artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/x/100x100bb.jpg",
              "previewUrl":"https://video-ssl.itunes.apple.com/one.m4v",
              "trackViewUrl":"https://music.apple.com/nl/video/one/123"
            }
            """.trimIndent(),
        )
        val video = MusicVideoCatalog.video(row)
        assertEquals("musicvideo:itunes:123", video?.contentId)
        assertEquals(123, video?.trackId)
        assertEquals("One", video?.title)
        assertEquals("Metallica", video?.artist)
        assertEquals(9, video?.artistId)
        assertEquals("The Videos", video?.album)
        assertEquals("Metal", video?.genre)
        assertEquals(1991, video?.year)
        assertEquals(281.0, video?.durationSeconds)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/x/5000x5000bb.jpg", video?.artworkUrl)
        assertEquals("https://video-ssl.itunes.apple.com/one.m4v", video?.previewUrl)
        assertEquals("4:41", video?.durationText)
        assertEquals("Metallica · 1991", video?.subtitle)
    }

    @Test
    fun weigertWatGeenMuziekvideoIs() {
        assertNull(MusicVideoCatalog.video(JSONObject("""{"kind":"song","trackId":1,"trackName":"X"}""")))
        assertNull(MusicVideoCatalog.video(JSONObject("""{"kind":"music-video","trackId":0,"trackName":"X"}""")))
        assertNull(MusicVideoCatalog.video(JSONObject("""{"kind":"music-video","trackId":4,"trackName":" "}""")))
        assertNull(MusicVideoCatalog.video(JSONObject("""{"kind":"music-video","trackId":4}""")))
    }

    @Test
    fun leestDeTopFeedMetEnEenRij() {
        val one = MusicVideoCatalog.topVideos(
            JSONObject(
                """
                {"feed":{"entry":{
                  "im:name":{"label":"Firework"},
                  "im:artist":{"label":"Katy Perry"},
                  "im:image":[{"label":"https://is1-ssl.mzstatic.com/image/thumb/a/55x55bb.jpg"},
                              {"label":"https://is1-ssl.mzstatic.com/image/thumb/a/170x170bb.jpg"}],
                  "id":{"label":"https://music.apple.com/us/music-video/firework/719616133?uo=2"},
                  "im:releaseDate":{"label":"2010-08-24T00:00:00-07:00"},
                  "category":{"attributes":{"label":"Pop"}}
                }}}
                """.trimIndent(),
            ),
        )
        assertEquals(1, one.size)
        val video = one.first()
        assertEquals("musicvideo:itunes:719616133", video.contentId)
        assertEquals("Firework", video.title)
        assertEquals("Katy Perry", video.artist)
        assertEquals("Pop", video.genre)
        assertEquals(2010, video.year)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/a/5000x5000bb.jpg", video.artworkUrl)
        assertNull(video.previewUrl)
        assertEquals("https://music.apple.com/us/music-video/firework/719616133?uo=2", video.storeUrl)

        val many = MusicVideoCatalog.topVideos(
            JSONObject(
                """
                {"feed":{"entry":[
                  {"im:name":{"label":"A"},"id":{"label":"https://x/1"}},
                  {"im:name":{"label":"B"},"id":{"label":"https://x/2"}}
                ]}}
                """.trimIndent(),
            ),
        )
        assertEquals(listOf("A", "B"), many.map { it.title })
        assertEquals(emptyList(), MusicVideoCatalog.topVideos(JSONObject("{}")))
    }

    @Test
    fun trackIdUitLinkEnAdresregels() {
        assertEquals(719616133, MusicVideoCatalog.trackIdFromLink("https://music.apple.com/us/music-video/firework/719616133?uo=2"))
        assertEquals(42, MusicVideoCatalog.trackIdFromLink("https://x/42#fragment"))
        assertNull(MusicVideoCatalog.trackIdFromLink("https://x/geen-getal"))
        assertNull(MusicVideoCatalog.trackIdFromLink(""))
        assertEquals(1999, MusicVideoCatalog.releaseYear("1999-01-01"))
        assertEquals(1999, MusicVideoCatalog.releaseYear("1999"))
        assertNull(MusicVideoCatalog.releaseYear("99"))
        assertNull(MusicVideoCatalog.releaseYear("1800-01-01"))
        assertNull(MusicVideoCatalog.artworkUrl("http://is1-ssl.mzstatic.com/a/100x100bb.jpg"))
        assertNull(MusicVideoCatalog.artworkUrl("https://evil.example.com/a/100x100bb.jpg"))
        assertNull(MusicVideoCatalog.httpsUrl("http://example.com/x"))
        assertEquals("https://example.com/x", MusicVideoCatalog.httpsUrl(" https://example.com/x "))
    }

    @Test
    fun zoekenPauzeertEnBewaartAntwoorden() = runBlocking {
        val fake = Fake(
            body = """{"results":[{"kind":"music-video","trackId":7,"trackName":"Thriller","artistName":"Michael Jackson"}]}""",
        )
        val catalog = MusicVideoCatalog(country = "nl", transport = fake.client, base = "https://itunes.test", minGapMs = 0)
        val first = catalog.search("thriller", 10)
        assertEquals(listOf("Thriller"), first.map { it.title })
        val second = catalog.search("THRILLER", 10)
        assertEquals(first, second)
        assertEquals(1, fake.urls.size)
        assertTrue(fake.urls.first().startsWith("https://itunes.test/search?term=thriller"))
        assertTrue(fake.urls.first().contains("entity=musicVideo"))
        assertTrue(fake.urls.first().contains("country=nl"))
    }

    @Test
    fun artiestEnFoutAfhandeling() = runBlocking {
        val fake = Fake(
            body = """
            {"results":[
              {"wrapperType":"artist","artistName":"Anouk","primaryGenreName":"Rock","artistLinkUrl":"https://music.apple.com/nl/artist/anouk/1"},
              {"kind":"music-video","trackId":5,"trackName":"Nobody's Wife","artistName":"Anouk"}
            ]}
            """.trimIndent(),
        )
        val catalog = MusicVideoCatalog(country = "nl", transport = fake.client, base = "https://itunes.test", minGapMs = 0)
        val artist = catalog.artist(id = 1, limit = 10)
        assertEquals("Anouk", artist?.name)
        assertEquals("Rock", artist?.genre)
        assertEquals(MusicVideoIdentity.artist(1), artist?.contentId)
        assertEquals(listOf("Nobody's Wife"), artist?.videos?.map { it.title })

        fake.code = 429
        fake.body = "{}"
        val error = assertFailsWith<MusicVideoCatalogException> { catalog.search("iets", 10) }
        assertTrue(error.rateLimited)
        assertTrue(error.message!!.contains("Apple"))
    }
}
