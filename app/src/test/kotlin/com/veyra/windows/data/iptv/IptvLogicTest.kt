package com.veyra.windows.data.iptv

import com.veyra.windows.data.servers.TitleQuery
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.zip.GZIPOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IptvLogicTest {
    private val amsterdam = ZoneId.of("Europe/Amsterdam")

    private fun epoch(text: String): Long = OffsetDateTime.parse(text).toInstant().toEpochMilli()

    private fun channel(
        id: String = "c1",
        name: String = "NL | NPO 1 FHD",
        tvgId: String? = "npo1.nl",
        streamUrl: String = "http://iptv.example.com:8080/live/user/pass/123.ts",
        providerId: String = "p1",
        catchUp: IptvCatchUpRule? = null,
        sourceType: IptvSourceType = IptvSourceType.M3u,
        archiveDays: Int = 0,
    ) = IptvChannel(
        id = id,
        name = name,
        streamUrl = streamUrl,
        tvgId = tvgId,
        providerId = providerId,
        providerName = "Provider",
        sourceType = sourceType,
        catchUp = catchUp,
        archiveDays = archiveDays,
    )

    @Test
    fun m3uParserLeestKanalenGroepenEnTerugkijken() {
        val playlist = """
            #EXTM3U url-tvg="https://gids.example.com/epg.xml"
            #EXTINF:-1 tvg-id="npo1.nl" tvg-logo="https://logos.example.com/npo1.png" group-title="Nederland",NL | NPO 1 FHD
            https://stream.example.com/live/npo1.m3u8
            #EXTINF:-1 tvg-id="npo2.nl" catchup="append" catchup-days="7",NPO 2
            http://stream.example.com/live/npo2.ts
            #EXTINF:-1 tvg-id="kapot",Geen webstroom
            file:///etc/passwd
        """.trimIndent()

        assertEquals("https://gids.example.com/epg.xml", M3uParser.epgSource(playlist))
        val channels = M3uParser.parse(playlist, providerId = "p1", providerName = "Provider")
        assertEquals(2, channels.size)
        val first = channels[0]
        assertEquals("NL | NPO 1 FHD", first.name)
        assertEquals("npo1.nl", first.tvgId)
        assertEquals("Nederland", first.group)
        assertEquals("https://logos.example.com/npo1.png", first.logoUrl)
        assertEquals("https://stream.example.com/live/npo1.m3u8", first.streamUrl)
        assertEquals("m3u-p1-npo1.nl", first.id)
        assertEquals(IptvCatchUpRule("append", null, 7), channels[1].catchUp)
        assertTrue(M3uParser.isHttp("http://example.com/stream.ts"))
        assertFalse(M3uParser.isHttp("rtmp://example.com/stream"))
    }

    @Test
    fun xtreamApiBouwtAdressenZonderInloggegevensInFoutzinnen() {
        val provider = IptvProvider.xtream("Portal", "http://iptv.example.com:8080", "user", "pass")
        assertEquals("http://iptv.example.com:8080", provider.portalUrl)
        assertEquals(
            "http://iptv.example.com:8080/player_api.php?username=user&password=pass&action=get_live_streams",
            XtreamApi.apiUrl(provider, "get_live_streams"),
        )
        assertEquals(
            "http://iptv.example.com:8080/xmltv.php?username=user&password=pass",
            XtreamApi.xmltvUrl(provider),
        )
        assertEquals(
            "http://iptv.example.com:8080/live/user/pass/42.ts",
            XtreamApi.liveUrl("iptv.example.com:8080", "user", "pass", "42"),
        )
        assertEquals("iptv.example.com", XtreamAddress.parse("iptv.example.com:8080/player_api.php")?.host)
        assertNull(XtreamAddress.parse("   "))
    }

    @Test
    fun xtreamClientLeestZendersFilmsSeriesEnAfleveringen() {
        val provider = IptvProvider.xtream("Portal", "http://iptv.example.com:8080", "user", "pass")
        assertEquals(
            listOf(IptvCategory("1", "Nederland")),
            XtreamApi.parseCategories("""[{"category_id":"1","category_name":"Nederland"}]"""),
        )

        val live = XtreamClient.parseLiveChannels(
            """[{"stream_id":42,"name":"NPO 1","stream_icon":"https://logos.example.com/npo1.png",
               "category_id":"1","epg_channel_id":"npo1.nl","tv_archive":1,"tv_archive_duration":3}]""",
            provider,
            categoryNames = mapOf("1" to "Nederland"),
        )
        assertEquals(1, live.size)
        val channel = live.single()
        assertEquals("xt-${provider.id}-42", channel.id)
        assertEquals("http://iptv.example.com:8080/live/user/pass/42.ts", channel.streamUrl)
        assertEquals("Nederland", channel.group)
        assertEquals("npo1.nl", channel.tvgId)
        assertEquals(3, channel.archiveDays)
        assertEquals(IptvSourceType.Xtream, channel.sourceType)

        val films = XtreamClient.parseFilms(
            """[{"stream_id":7,"name":"NL | The Matrix","stream_icon":"https://img.example.com/m.jpg",
               "container_extension":"mkv","year":"1999","rating":"8.2","added":"100","tmdb_id":"603"}]""",
            provider,
        )
        assertEquals(1, films.size)
        assertEquals("The Matrix", films.single().title)
        assertEquals(1999, films.single().year)
        assertEquals(603L, films.single().tmdbId)
        assertEquals("http://iptv.example.com:8080/movie/user/pass/7.mkv", films.single().streamUrl)

        val series = XtreamClient.parseSeries(
            """[{"series_id":9,"name":"DE: Dark","cover":"https://img.example.com/d.jpg","releaseDate":"2017-12-01"}]""",
            provider,
        )
        assertEquals("Dark", series.single().title)
        assertEquals(2017, series.single().year)

        val episodes = XtreamClient.parseEpisodes(
            """{"episodes":{"2":[{"id":"101","episode_num":1,"title":"Aflevering 1","container_extension":"mkv"}]}}""",
            provider,
        )
        assertEquals(1, episodes.size)
        assertEquals(2, episodes.single().season)
        assertEquals(1, episodes.single().number)
        assertEquals("http://iptv.example.com:8080/series/user/pass/101.mkv", episodes.single().streamUrl)
        assertEquals("The Matrix", XtreamClient.cleanTitle("NL | The Matrix"))
    }

    @Test
    fun xmltvParserLeestUitzendingenZonderStaxDepthVanDeJdk() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <channel id="npo1.nl"><display-name>NPO 1</display-name></channel>
              <programme start="20261227120000 +0100" stop="20261227130000 +0100" channel="npo1.nl">
                <title>Nieuws &amp; Weer</title>
                <desc>Het laatste nieuws.</desc>
                <episode-num system="xmltv_ns">1.4.0/2</episode-num>
                <icon src="https://img.example.com/nieuws.png"/>
              </programme>
              <programme start="20261227130000 +0100" stop="20261227140000 +0100" channel="npo1.nl">
                <title>Serie (herhaling)</title>
              </programme>
              <programme start="20261227140000 +0100" stop="20261227150000 +0100" channel="andere.nl">
                <title>Andere zender</title>
              </programme>
            </tv>
        """.trimIndent()
        val from = epoch("2026-12-27T00:00:00+01:00")
        val to = epoch("2026-12-28T00:00:00+01:00")

        val names = XmltvParser.channelNames(ByteArrayInputStream(xml.toByteArray()))
        assertEquals(mapOf("npo1.nl" to "NPO 1"), names)

        val found = XmltvParser.parse(ByteArrayInputStream(xml.toByteArray()), setOf("npo1.nl"), from, to)
        val programmes = found["npo1.nl"]
        assertNotNull(programmes)
        assertEquals(2, programmes.size)
        val first = programmes[0]
        assertEquals("Nieuws & Weer", first.title)
        assertEquals("Het laatste nieuws.", first.summary)
        assertEquals(epoch("2026-12-27T12:00:00+01:00"), first.start)
        assertEquals(epoch("2026-12-27T13:00:00+01:00"), first.end)
        assertEquals(2, first.season)
        assertEquals(5, first.episode)
        assertEquals("https://img.example.com/nieuws.png", first.iconUrl)
        assertFalse(first.isRepeat)
        assertTrue(programmes[1].isRepeat)
        assertFalse(found.containsKey("andere.nl"))

        // Gzip-gecomprimeerde gids wordt uitgepakt.
        val packed = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { gzip -> gzip.write(xml.toByteArray()) }
        }.toByteArray()
        val unzipped = XmltvParser.parse(ByteArrayInputStream(packed), setOf("npo1.nl"), from, to)
        assertEquals(2, unzipped["npo1.nl"]?.size)
    }

    @Test
    fun xmltvParserKrabtOverlappendeUitzendingenAfEnLeestDatums() {
        val first = IptvProgramme("c1", "A", start = 0, end = 7_200_000)
        val second = IptvProgramme("c1", "B", start = 3_600_000, end = 7_200_000)
        val finished = XmltvParser.finish(listOf(second, first, first))
        assertEquals(2, finished.size)
        assertEquals(3_600_000L, finished[0].end)
        assertEquals(second.start, finished[1].start)

        assertEquals(epoch("2026-01-01T12:00:00+01:00"), XmltvParser.parseDate("20260101120000 +0100"))
        assertEquals(epoch("2026-01-01T11:00:00Z"), XmltvParser.parseDate("20260101110000"))
        assertNull(XmltvParser.parseDate("morgen"))
        assertNull(XmltvParser.parseDate("20261301120000 +0100"))
        assertEquals("Nieuws & Weer", XmltvParser.decodeEntities("Nieuws &amp; Weer"))
    }

    @Test
    fun guideLogicKiestNuEnStraksEnVerdeeltHetVenster() {
        val now = 10_800_000L
        val programmes = listOf(
            IptvProgramme("c1", "Ochtend", start = 7_200_000, end = 10_800_000),
            IptvProgramme("c1", "Nieuws", start = 10_800_000, end = 12_600_000),
            IptvProgramme("c1", "Film", start = 12_600_000, end = 16_200_000),
        )
        val nowNext = GuideLogic.nowNext(programmes, now)
        assertEquals("Nieuws", nowNext.now?.title)
        assertEquals("Film", nowNext.next?.title)
        assertNull(GuideLogic.nowNext(emptyList(), now).now)
        assertEquals(0f, GuideLogic.progress(programmes[1], now))
        assertEquals(0.5f, GuideLogic.progress(programmes[1], now + 900_000), 0.001f)
        assertEquals(1f, GuideLogic.progress(programmes[1], now + 9_000_000))

        val windowStart = GuideLogic.currentWindowStart(now + 1_234)
        assertEquals(9_000_000L, windowStart)
        assertEquals(9_000_000L + GuideLogic.WINDOW_MS, windowStart + GuideLogic.WINDOW_MS)

        val slots = GuideLogic.slots(programmes, from = 10_800_000, to = 16_200_000)
        assertEquals(2, slots.size)
        assertEquals("Nieuws", slots[0].programme?.title)
        assertEquals("Film", slots[1].programme?.title)

        val gapped = GuideLogic.slots(
            listOf(IptvProgramme("c1", "A", start = 3_600_000, end = 5_400_000)),
            from = 0,
            to = 7_200_000,
        )
        assertEquals(3, gapped.size)
        assertNull(gapped[0].programme)
        assertEquals("A", gapped[1].programme?.title)
        assertNull(gapped[2].programme)

        assertEquals(7_200_000L, GuideLogic.moveWindow(3_600_000, 1, 0))
        assertEquals(-86_400_000L, GuideLogic.moveWindow(0, -100, 0))
        assertEquals(7 * 86_400_000L, GuideLogic.moveWindow(0, 1000, 0))

        val followed = GuideLogic.followedAirings(
            mapOf("c1" to programmes),
            setOf(GuideLogic.followKey("Nieuws!")),
            at = now,
        )
        assertEquals(listOf("Nieuws"), followed.map { it.title })
    }

    @Test
    fun nummersTitelsEnHerhalingenUitDeGids() {
        assertEquals(EpisodeNumbers.Numbers(2, 6), EpisodeNumbers.parseXmltvNs("1.5.0/2"))
        assertEquals(EpisodeNumbers.Numbers(2, 6), EpisodeNumbers.parseOnscreen("S02E06"))
        val inText = EpisodeNumbers.parseInText("Aflevering S02E06 Titel")
        assertNotNull(inText)
        assertEquals(EpisodeNumbers.Numbers(2, 6), inText.first)
        assertEquals("Aflevering Titel", inText.second)

        val parsed = ProgrammeTitle.parse("Film: The Equalizer (2014)")
        assertNotNull(parsed)
        assertEquals("The Equalizer", parsed.title)
        assertEquals(2014, parsed.year)
        assertTrue(parsed.matches("The Equalizer", 2014))
        assertFalse(parsed.matches("The Equalizer 2", 2018))

        assertEquals("Serie", RepeatRule.cleanTitle("Serie (herhaling)"))
        assertTrue(RepeatRule.isRepeat(false, "Serie (herhaling)", "", ""))
        assertTrue(RepeatRule.isRepeat(true, "Nieuws", "", ""))
        assertFalse(RepeatRule.isRepeat(false, "Film", "", ""))
    }

    @Test
    fun channelMatchingEnTerugkijkenOpM3uEnXtream() {
        assertEquals("npo1", ChannelMatching.normalizedName("NPO 1 FHD"))
        assertEquals("nlnpo1", ChannelMatching.guideName("NL | NPO 1 FHD"))
        assertEquals("NPO 1 FHD", ChannelMatching.displayName("NL | NPO 1 FHD"))
        assertEquals("Fox Sports 503", ChannelMatching.displayName("AU: Fox Sports 503"))
        assertEquals("NPO 1", ChannelMatching.baseName("NPO 1 · Provider"))

        val started = ZonedDateTime.of(2026, 12, 27, 12, 0, 0, 0, amsterdam).toInstant().toEpochMilli()
        val archive = Timeshift.url(
            "http://iptv.example.com:8080/live/user/pass/123.ts",
            started,
            60,
            zone = amsterdam,
        )
        assertEquals(
            "http://iptv.example.com:8080/timeshift/user/pass/60/2026-12-27:12-00-00/123.ts",
            archive,
        )
        assertEquals(
            "http://iptv.example.com:8080/timeshift/user/pass/60/2026-12-27:12-00-00/123",
            Timeshift.alternate(archive!!),
        )

        val now = started + 3 * 3_600_000L
        val airing = IptvProgramme("c1", "Film", start = started, end = started + 3_600_000)
        val xtream = channel(sourceType = IptvSourceType.Xtream, archiveDays = 2)
        val source = LiveCatchUp.source(xtream, airing, now)
        assertNotNull(source)
        assertTrue(source.url.startsWith("http://iptv.example.com:8080/timeshift/user/pass/60/"))
        assertNull(LiveCatchUp.source(channel(sourceType = IptvSourceType.Xtream, archiveDays = 0), airing, now))
        assertNull(LiveCatchUp.source(channel(), airing, now))

        val rule = IptvCatchUpRule("append", null, 7)
        val m3u = LiveCatchUp.source(channel(catchUp = rule), airing, now)
        assertNotNull(m3u)
        assertTrue(m3u.url.startsWith("http://iptv.example.com:8080/live/user/pass/123.ts?utc="))
        assertTrue(m3u.url.contains("&lutc="))

        val template = Timeshift.m3uCatchUpUrl(
            "http://iptv.example.com:8080/live/user/pass/123.ts",
            IptvCatchUpRule("append", "https://catchup.example/{start}/{duration}", 7),
            started,
            started + 3_600_000,
            now,
            amsterdam,
        )
        assertEquals("https://catchup.example/20261227120000/60", template)

        // Een uitzending die net begon is gewoon live.
        assertNull(LiveCatchUp.source(channel(catchUp = rule), airing.copy(start = now - 60_000, end = now + 3_540_000), now))
    }

    @Test
    fun archiveCheckKeurtUitzendingenEenKeerPerZender() {
        val started = ZonedDateTime.of(2026, 12, 27, 12, 0, 0, 0, amsterdam).toInstant().toEpochMilli()
        val now = started + 3 * 3_600_000L
        val airing = IptvProgramme("c1", "Film", start = started, end = started + 3_600_000)
        val xtream = channel(sourceType = IptvSourceType.Xtream, archiveDays = 2)
        val check = LiveCatchUp.archiveCheck(xtream, now)
        assertTrue(Timeshift.hasLiveArchiveAddress(xtream.streamUrl))
        assertTrue(check.canCatchUp(airing))
        // Een lopende uitzending is pas vanaf begin te zien na drie minuten.
        val live = airing.copy(start = now - 10 * 60_000L, end = now + 50 * 60_000L)
        assertTrue(check.canWatchFromStart(live))
        assertFalse(check.canWatchFromStart(live.copy(start = now - 60_000L, end = now + 59 * 60_000L)))
        // Ouder dan het archief van de zender: niet terug te kijken, ook al is de URL-vorm goed.
        assertFalse(check.canCatchUp(airing.copy(start = now - 3 * 86_400_000L, end = now - 3 * 86_400_000L + 3_600_000L)))
        // Een adres zonder herkenbaar timeshift-pad heeft geen archief, zonder een URL te bouwen.
        val wrong = channel(sourceType = IptvSourceType.Xtream, archiveDays = 2, streamUrl = "http://example.test/stream/123")
        assertFalse(Timeshift.hasLiveArchiveAddress(wrong.streamUrl))
        assertFalse(LiveCatchUp.archiveCheck(wrong, now).canCatchUp(airing))

        // M3U-regel: één dag archief, een ouder programma valt af.
        val rule = IptvCatchUpRule("append", null, 1)
        val m3uCheck = LiveCatchUp.archiveCheck(channel(catchUp = rule), now)
        assertTrue(m3uCheck.canCatchUp(airing))
        assertFalse(m3uCheck.canCatchUp(airing.copy(start = now - 2 * 86_400_000L, end = now - 2 * 86_400_000L + 3_600_000L)))
    }

    @Test
    fun liveFoldersEnMultiviewHoudenDeVolgordeEnHetActieveVakBij() {
        assertEquals("Sport", LiveFolders.canAdd(emptyList(), "  Sport  "))
        assertNull(LiveFolders.canAdd(listOf(LiveFolder(title = "Sport")), "sport"))
        assertNull(LiveFolders.cleanTitle("   "))
        val folders = listOf(LiveFolder(id = "f1", title = "Sport"))
        assertEquals("__folder:f1", LiveFolders.categoryId("f1"))
        assertEquals(folders.first(), LiveFolders.folderOf(LiveFolders.categoryId("f1"), folders))
        assertEquals("Sport", LiveFolders.canRename(folders, "f1", "Sport"))

        val a = channel(id = "a", name = "A")
        val b = channel(id = "b", name = "B")
        val c = channel(id = "c", name = "C")
        val folder = LiveFolder(id = "f1", title = "Mijn", channelIds = listOf("c", "a", "weg"))
        assertEquals(listOf("C", "A"), LiveFolders.channels(folder, listOf(a, b, c)).map { it.name })

        assertEquals(2, Multiview.columns(2))
        assertEquals(2, Multiview.columns(3))
        assertEquals(2, Multiview.columns(4))
        assertEquals(1, Multiview.rows(2))
        assertEquals(2, Multiview.rows(3))
        assertEquals(2, Multiview.rows(4))

        val started = Multiview.start(3, favorites = listOf(a), others = listOf(a, b, c))
        assertEquals(listOf("A", "B", "C"), started.channels.map { it?.name })
        assertEquals(0, started.active)
        // Wat de aanbieder niet meer toelaat blijft weg; het vak blijft leeg.
        val limited = Multiview.start(3, listOf(a, b, c), emptyList()) { _, picked -> if (picked.size < 2) null else 2 }
        assertEquals(listOf("A", "B", null), limited.channels.map { it?.name })
        assertEquals(mapOf(2 to 2), limited.refused)
        assertEquals(emptyMap<Int, Int>(), Multiview.set(limited, 2, c).refused)
        val four = Multiview.State(listOf(a, b, c, null), active = 0)
        assertEquals(1, Multiview.move(four, 1, 0))
        assertEquals(1, Multiview.move(Multiview.State(four.channels, active = 1), 1, 0))
        assertEquals(3, Multiview.move(Multiview.State(four.channels, active = 1), 0, 1))
        assertEquals(0, Multiview.move(four, -1, 0))
        assertNull(Multiview.set(four, 2, null).channels[2])
        assertEquals("C", Multiview.set(four, 9, null).channels[2]?.name)
        assertEquals(1, Multiview.activate(four, 1).active)
        assertEquals(listOf("B", "C"), Multiview.others(Multiview.State(listOf(a, b, c), active = 0)).map { it.name })
    }

    @Test
    fun loopdetectieEnHerstelBlijvenBinnenDeGrenzen() {
        val detector = LiveLoopDetector()
        assertFalse(detector.observe(10.0, 16_000, startedAt = 0))
        assertFalse(detector.observe(10.2, 22_000, startedAt = 0))
        assertTrue(detector.observe(10.3, 27_000, startedAt = 0))
        detector.reset()
        assertFalse(detector.observe(10.0, 16_000, startedAt = 0))
        assertFalse(detector.observe(12.0, 22_000, startedAt = 0))
        assertFalse(detector.observe(14.0, 27_000, startedAt = 0))
        // Voor de grace-periode na start wordt niets gemeten.
        assertFalse(LiveLoopDetector().observe(1.0, 5_000, startedAt = 0))

        val recovery = LiveLoopRecovery()
        assertEquals(LiveLoopRecovery.Action.SoftReload, recovery.action(0))
        assertEquals(LiveLoopRecovery.Action.Reconnect, recovery.action(1_000))
        assertNull(recovery.action(2_000))
        assertEquals(LiveLoopRecovery.Action.SoftReload, recovery.action(1_000 + 300_001))

        val drops = LiveDropRecovery()
        assertEquals(listOf(1_000L, 2_000L, 5_000L, null), listOf(0L, 3_000L, 6_000L, 12_000L).map(drops::pauseAt))
        // Een minuut goed gespeeld: het tellen begint opnieuw.
        assertEquals(1_000L, drops.pauseAt(12_000L + 60_001L))

        val stall = StallPauseRecovery()
        stall.noteBuffering(1_000)
        assertFalse(stall.shouldRecover(isPaused = false, at = 2_000))
        assertFalse(stall.shouldRecover(isPaused = true, at = 5_000))
        assertTrue(stall.shouldRecover(isPaused = true, at = 10_000))

        assertTrue(LiveEpisodeWatch.watchedEnough(1620, 1800))
        assertFalse(LiveEpisodeWatch.watchedEnough(1619, 1800))
        assertFalse(LiveEpisodeWatch.watchedEnough(540, 600))
        val airing = IptvProgramme("c1", "Film", start = 0, end = 3_600_000)
        assertTrue(LiveEpisodeWatch.watchedEnoughLive(2_700, joinedAt = 600_000, airing = airing))
        assertFalse(LiveEpisodeWatch.watchedEnoughLive(2_000, joinedAt = 600_000, airing = airing))
    }

    @Test
    fun andereStreamKiestDezelfdeZenderBijEenAndereProvider() {
        val identity = LiveChannelMatch.identity("NL | NPO 1 FHD", "npo1.nl")
        assertEquals("nl", identity.country)
        assertEquals("npo1", identity.name)
        assertEquals(LiveChannelMatch.Quality.Full, identity.quality)

        val same = LiveChannelMatch.identity("NPO 1 HD")
        val other = LiveChannelMatch.identity("DE: NPO 1")
        assertNotNull(LiveChannelMatch.score(identity, same))
        assertNull(LiveChannelMatch.score(identity, other))

        val dutch = channel(id = "nl1", name = "NL | NPO 1 FHD", tvgId = "npo1.nl")
        val belgian = channel(
            id = "be1",
            name = "BE | NPO 1",
            tvgId = "npo1.be",
            streamUrl = "http://iptv.example.com:8080/live/user/pass/789.ts",
        )
        val duplicate = channel(
            id = "nl2",
            name = "NL | NPO 1 HD",
            tvgId = "npo1.nl",
            streamUrl = "http://iptv.example.com:8080/live/user/pass/456.ts",
        )
        val alternatives = LiveChannelMatch.alternatives(dutch, listOf(dutch, belgian, duplicate))
        assertTrue(alternatives.any { it.id == "nl2" })
        assertFalse(alternatives.any { it.id == "nl1" })

        assertEquals(
            "https://backup.example.com:8443/live/user/pass/123.ts",
            LiveChannelMatch.swappingHost("http://iptv.example.com:8080/live/user/pass/123.ts", "https://backup.example.com:8443"),
        )
    }

    @Test
    fun iptvRepositoryKoppeltDeGidsAanDeZender() {
        val xml = """
            <tv>
              <channel id="npo1.nl"><display-name>NPO 1</display-name></channel>
              <programme start="20261227120000 +0100" stop="20261227130000 +0100" channel="npo1.nl">
                <title>Nieuws</title>
              </programme>
            </tv>
        """.trimIndent()
        val dir = Files.createTempDirectory("veyra-iptv-gids")
        val file = dir.resolve("gids.xml")
        Files.writeString(file, xml)
        val repository = IptvRepository()
        val now = epoch("2026-12-27T12:30:00+01:00")
        val guide = repository.parseGuideFile(
            file,
            listOf(channel()),
            now,
            priority = emptySet(),
        )
        assertEquals("Nieuws", guide.byChannel["c1"]?.single()?.title)
        assertEquals(epoch("2026-12-27T12:00:00+01:00"), guide.byChannel["c1"]?.single()?.start)
    }

    @Test
    fun deGidsKomtHeelTerugVanSchijf() {
        val before = IptvGuideCache.directory
        val dir = Files.createTempDirectory("veyra-iptv-gidscache")
        IptvGuideCache.directory = dir
        try {
            val provider = IptvProvider.xtream("Portal", "http://iptv.example.com:8080", "user", "pass")
            val news = listOf(IptvProgramme("npo1.nl", "Nieuws\nvan nu", start = 1_000, end = 2_000, season = 1, episode = 2))
            val film = listOf(IptvProgramme("npo2.nl", "Film", start = 1_000, end = 9_000, summary = "Ünder \"dak\""))
            val guide = IptvRepository.ProviderGuide(
                byChannel = mapOf("c1" to news, "c2" to film),
                byKey = mapOf("npo1.nl" to news, "npo1" to news, "npo2.nl" to film),
            )
            assertTrue(IptvGuideCache.write(provider, guide, now = 5_000))
            val stored = assertNotNull(IptvGuideCache.read(provider))
            assertEquals(5_000, stored.savedAt)
            assertEquals(guide, stored.guide)
            // Een ander wachtwoord is een andere aanbieder; na verwijderen is de gids weg.
            assertNull(IptvGuideCache.read(provider.copy(password = "nieuw")))
            IptvGuideCache.delete(provider.id)
            assertNull(IptvGuideCache.read(provider))
        } finally {
            IptvGuideCache.directory = before
            Files.deleteIfExists(dir)
        }
    }

    @Test
    fun iptvStoreBewaartProvidersFavorietenMappenEnMultiview() {
        val dir = Files.createTempDirectory("veyra-iptv-store")
        val path = dir.resolve("iptv.json")
        val store = IptvStore(path)
        val provider = IptvProvider.xtream("Portal", "http://iptv.example.com:8080", "user", "pass")
        store.addProvider(provider)
        assertEquals(1, store.state.providers.size)
        assertEquals("Portal", store.state.providers.single().displayName)

        val channelId = "xt-${provider.id}-42"
        store.toggleFavoriteChannel(channelId)
        store.rememberChannel(channelId)
        val folder = store.addFolder("Sport", listOf(channelId))
        assertNotNull(folder)
        assertNull(store.addFolder("sport"))
        store.toggleFollowedTitle("Nieuws")
        store.toggleHiddenCategory(provider.id, "1")
        store.toggleMultiview(channelId)

        val reloaded = IptvStore(path).state
        assertEquals(1, reloaded.providers.size)
        assertEquals(listOf(channelId), reloaded.favoriteChannelIds)
        assertEquals(channelId, reloaded.lastChannelId)
        assertEquals(1, reloaded.folders.size)
        assertEquals(listOf(channelId), reloaded.folders.single().channelIds)
        assertTrue("Nieuws" in reloaded.followedTitles)
        assertTrue("${provider.id}:1" in reloaded.hiddenCategories)
        assertEquals(listOf(channelId), reloaded.multiviewChannelIds)

        store.removeProvider(provider.id)
        assertTrue(store.state.providers.isEmpty())
        assertTrue(store.state.favoriteChannelIds.isEmpty())
        assertTrue(store.state.folders.single().channelIds.isEmpty())
        assertNull(store.state.lastChannelId)
        assertTrue(store.state.multiviewChannelIds.isEmpty())
    }

    @Test
    fun iptvVodZoektAlleenBijXtreamEnBewaartGeenSleutels() = runBlocking {
        assertTrue(IptvVodSourceProvider.lookup(emptyList(), TitleQuery(title = "Dune", year = 2021)).isEmpty())
        val m3u = IptvProvider.m3u("Lijst", "http://iptv.example.com/playlist.m3u")
        assertTrue(IptvVodSourceProvider.lookup(listOf(m3u), TitleQuery(title = "Dune", year = 2021)).isEmpty())
    }

    @Test
    fun iptvVodMatchtTitelOpWoordenZoalsApple() {
        // Apple's IPTVVODSourceProvider.normalizedTitle: leestekens, jaartal en kwaliteitslabels vallen weg.
        assertEquals("power book ii ghost", IptvVodSourceProvider.normalizedTitle("Power Book II: Ghost"))
        assertEquals("power book ii ghost", IptvVodSourceProvider.normalizedTitle("Power Book II Ghost (2020) 1080p"))
        assertEquals("amelie", IptvVodSourceProvider.normalizedTitle("Amélie"))
        assertEquals("", IptvVodSourceProvider.normalizedTitle("dolby vision"))
        assertEquals("", IptvVodSourceProvider.normalizedTitle("(2020)"))

        val target = IptvVodSourceProvider.normalizedTitle("Power Book II: Ghost")
        // Zonder dubbele punt is dezelfde titel: hoge score (zonder jaartalbonus 1000).
        assertEquals(1000, IptvVodSourceProvider.matchScore(target, "power book ii ghost", null, null))
        // Met extra label mag het nog (900); met een ander woord niet meer dan een zwakke gok.
        assertEquals(900, IptvVodSourceProvider.matchScore(target, "power book ii ghost nl", null, null))
        assertEquals(520, IptvVodSourceProvider.matchScore(target, "power book ii ghost nederlands", null, null))
        // Een ander jaartal is een andere titel.
        assertEquals(0, IptvVodSourceProvider.matchScore(target, "power book ii ghost", 2020, 2010))
        assertEquals(1100, IptvVodSourceProvider.matchScore(target, "power book ii ghost", 2020, 2020))
    }
}
