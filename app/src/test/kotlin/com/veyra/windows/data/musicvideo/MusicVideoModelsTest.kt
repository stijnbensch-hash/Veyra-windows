package com.veyra.windows.data.musicvideo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MusicVideoModelsTest {
    private fun clip(
        id: Int,
        title: String,
        artist: String = "Artiest",
        year: Int? = null,
    ) = MusicVideo(contentId = MusicVideoIdentity.video(id), trackId = id, title = title, artist = artist, year = year)

    @Test
    fun identityLeestBeideVindplaatsen() {
        assertEquals("musicvideo:itunes:42", MusicVideoIdentity.video(42))
        assertEquals(42, MusicVideoIdentity.trackId("musicvideo:itunes:42"))
        assertEquals(42, MusicVideoIdentity.trackId("42"))
        assertNull(MusicVideoIdentity.trackId("musicvideo:itunes:0"))
        assertNull(MusicVideoIdentity.trackId("musicvideo:youtube:abc123"))
        assertEquals("abc123", MusicVideoIdentity.youTubeId("musicvideo:youtube:abc123"))
        assertNull(MusicVideoIdentity.youTubeId("musicvideo:youtube:a"))
        assertNull(MusicVideoIdentity.youTubeId("musicvideo:youtube:abc!def"))
        assertEquals("artist:itunes:7", MusicVideoIdentity.artist(7))
        assertEquals(7, MusicVideoIdentity.artistId("artist:itunes:7"))
        assertTrue(MusicVideoIdentity.isMusicVideo("musicvideo:itunes:1"))
        assertFalse(MusicVideoIdentity.isMusicVideo("tmdb:movie:1"))
    }

    @Test
    fun clipIdEnHerkenning() {
        val catalog = clip(5, "One")
        assertEquals("musicvideo:itunes:5", catalog.id)
        assertTrue(catalog.isCatalog)
        assertFalse(catalog.isLibrary)
        val own = MusicVideo(contentId = "", title = "Eigen", libraryAccountId = "a", libraryItemId = "i")
        assertEquals("library:a:i", own.id)
        assertTrue(own.isLibrary)
        assertFalse(own.isCatalog)
        assertFalse(MusicVideoAddRule.canAdd(own.contentId))
        assertTrue(MusicVideoAddRule.canAdd(catalog.contentId))
    }

    @Test
    fun streamAdresWordtNietBewaard() {
        val video = clip(5, "One").copy(previewUrl = "https://example.com/p.m4v")
        assertNull(video.withoutStream().previewUrl)
        assertEquals("One", video.withoutStream().title)
    }

    @Test
    fun sectieletterEnSecties() {
        assertEquals("E", MusicVideoListRule.sectionLetter("Élodie"))
        assertEquals("#", MusicVideoListRule.sectionLetter("1979"))
        assertEquals("#", MusicVideoListRule.sectionLetter("  "))
        assertEquals("#", MusicVideoListRule.sectionLetter(null))
        val videos = listOf(clip(1, "Beta", "Zanger"), clip(2, "Alpha", "Anouk"), clip(3, "1979", "Anouk"))
        val sections = MusicVideoListRule.sections(videos, MusicVideoListRule.SectionField.ARTIST)
        assertEquals(listOf("A", "Z"), sections.map { it.first })
        assertEquals(listOf("Alpha", "1979"), sections[0].second.map { it.title })
    }

    @Test
    fun lijstregels() {
        assertTrue(MusicVideoListRule.isMusicVideoList("musicvideo", emptyList()))
        assertTrue(MusicVideoListRule.isMusicVideoList(null, listOf("musicvideo:itunes:1")))
        assertFalse(MusicVideoListRule.isMusicVideoList(null, listOf("tmdb:movie:1")))
        assertFalse(MusicVideoListRule.isMusicVideoList("titles", listOf("musicvideo:itunes:1")))
        assertTrue(MusicVideoListRule.canTakeClip(null, emptyList()))
        assertFalse(MusicVideoListRule.canTakeClip(null, listOf("tmdb:movie:1")))
        assertFalse(MusicVideoListRule.canHoldTitle(listOf("musicvideo:itunes:1")))
        assertTrue(MusicVideoListRule.canHoldTitle(listOf("tmdb:movie:1")))
    }

    @Test
    fun zoekregelsEnSamenvoegen() {
        assertFalse(MusicVideoSearchSectionRule.canSearch("a"))
        assertTrue(MusicVideoSearchSectionRule.canSearch("ab"))
        val catalog = listOf(clip(1, "One", "Metallica"))
        val own = listOf(
            MusicVideo(contentId = "", title = "One", artist = "Metallica", libraryAccountId = "a", libraryItemId = "x"),
            MusicVideo(contentId = "", title = "Two", artist = "Metallica", libraryAccountId = "a", libraryItemId = "y"),
        )
        val merged = MusicVideoSearchRule.merge(catalog, own, 10)
        assertEquals(2, merged.size)
        assertTrue(merged.first().isCatalog)
        assertEquals("Two", merged.last().title)
        assertEquals(listOf("Two"), MusicVideoSearchRule.ownOnly(catalog, own).map { it.title })
        assertEquals("one|metallica", MusicVideoSearchRule.sameTitle("Óne!", "Metallica"))
    }

    @Test
    fun artiestRoute() {
        assertNull(MusicVideoSearchSectionRule.artistRoute(emptyList()))
        assertNull(MusicVideoSearchSectionRule.artistRoute(listOf(clip(1, "One", "  "))))
        val metId = clip(1, "One", "Anouk").copy(artistId = 9)
        assertEquals(MusicVideoArtistRoute("artist:itunes:9", 9, "Anouk"), MusicVideoSearchSectionRule.artistRoute(listOf(metId)))
        val withoutId = clip(2, "Two", "Anouk")
        assertEquals(MusicVideoArtistRoute("name|Anouk", 0, "Anouk"), MusicVideoSearchSectionRule.artistRoute(listOf(withoutId)))
    }

    @Test
    fun membershipKiestBibliotheekBovenLijst() {
        val held = listOf(
            MusicVideoSearchSectionRule.Held("musicvideo:itunes:1", "Roadtrip", false),
            MusicVideoSearchSectionRule.Held("musicvideo:itunes:1", "Bibliotheek", true),
        )
        assertEquals("In bibliotheek", MusicVideoSearchSectionRule.membership("musicvideo:itunes:1", held))
        assertEquals("Roadtrip", MusicVideoSearchSectionRule.membership("musicvideo:itunes:1", listOf(held[0])))
        assertNull(MusicVideoSearchSectionRule.membership("musicvideo:itunes:2", held))
    }

    @Test
    fun requestPaceReserveertBeurt() {
        assertEquals(2000L to 3000L, MusicVideoRequestPace.slot(now = 1000, last = 0, gap = 3000))
        assertEquals(3000L to 4000L, MusicVideoRequestPace.slot(now = 1000, last = 1000, gap = 3000))
        assertEquals(0L to 5000L, MusicVideoRequestPace.slot(now = 5000, last = 1000, gap = 3000))
    }

    @Test
    fun wachtrijStoptAanHetEinde() {
        assertTrue(MusicVideoQueueRule.continuesAfterEnd(false))
        assertFalse(MusicVideoQueueRule.continuesAfterEnd(true))
        val order = listOf(2, 0, 1)
        assertEquals(1, MusicVideoQueueRule.next(0, order))
        assertNull(MusicVideoQueueRule.next(2, order))
        assertNull(MusicVideoQueueRule.previous(0, order))
        assertEquals(0, MusicVideoQueueRule.previous(1, order))
        val videos = listOf(clip(1, "A"), clip(2, "B"), clip(3, "C"))
        assertEquals("C", MusicVideoQueueRule.videoAt(0, order, videos)?.title)
        assertNull(MusicVideoQueueRule.videoAt(5, order, videos))
    }

    @Test
    fun nuSpeeltKaartRegels() {
        assertTrue(MusicVideoMtvRule.shows(1000, 180_000, hasClip = true, screenFree = true, preview = false))
        assertFalse(MusicVideoMtvRule.shows(1000, 180_000, hasClip = true, screenFree = true, preview = true))
        assertFalse(MusicVideoMtvRule.shows(20_000, 180_000, hasClip = true, screenFree = true, preview = false))
        assertTrue(MusicVideoMtvRule.shows(172_000, 180_000, hasClip = true, screenFree = true, preview = false))
        assertFalse(MusicVideoMtvRule.shows(160_000, 180_000, hasClip = true, screenFree = true, preview = false))
        assertTrue(MusicVideoMtvRule.isEnding(175_000, 180_000))
        assertFalse(MusicVideoMtvRule.isEnding(0, 180_000))
    }

    @Test
    fun bekekenTellingVolgtTienMinutenEnDeHelft() {
        val events = listOf(
            MusicVideoWatch("musicvideo:itunes:1", 0, 60_000, 60_000, 60_000, completed = true),
            // Twee minuten later: te snel na de vorige, telt niet.
            MusicVideoWatch("musicvideo:itunes:1", 120_000, 180_000, 60_000, 60_000, completed = true),
            // Ruim tien minuten later en helemaal gespeeld: telt wel.
            MusicVideoWatch("musicvideo:itunes:1", 800_000, 860_000, 60_000, 60_000, completed = true),
            // Halverwege gestopt en niet voltooid: telt niet.
            MusicVideoWatch("musicvideo:itunes:2", 0, 30_000, 30_000, 60_000, completed = false),
        )
        val plays = MusicVideoFavorites.plays(events)
        assertEquals(2, plays["musicvideo:itunes:1"])
        assertNull(plays["musicvideo:itunes:2"])
        assertEquals("♥  ✓ 2×", MusicVideoFavorites.mark(true, 2))
        assertEquals("✓ Bekeken", MusicVideoFavorites.mark(false, 1))
        assertNull(MusicVideoFavorites.mark(false, 0))
    }

    @Test
    fun toevoegenAanLijstRegels() {
        val sources = listOf(
            MusicVideoAddRule.Source("musicvideo:library", "Bibliotheek", "musicvideo", listOf("musicvideo:itunes:1")),
            MusicVideoAddRule.Source("local:road", "Roadtrip", "musicvideo", listOf("musicvideo:itunes:2")),
            MusicVideoAddRule.Source("films", "Films", "titles", listOf("tmdb:movie:3")),
            MusicVideoAddRule.Source("leeg", "Leeg", null, emptyList()),
        )
        val targets = MusicVideoAddRule.targets(sources, "musicvideo:itunes:1")
        assertEquals(listOf("Bibliotheek", "Roadtrip"), targets.map { it.name })
        assertTrue(targets.first().isLibrary)
        assertTrue(targets.first().included)
        assertFalse(targets.last().included)
        assertEquals("local:road", MusicVideoAddRule.listNamed("  roadtrip ", sources)?.id)
        assertNull(MusicVideoAddRule.listNamed("Films", sources))
        assertNull(MusicVideoAddRule.listNamed(" ", sources))
        assertEquals("Bibliotheek", MusicVideoAddRule.targets(emptyList(), "musicvideo:itunes:1").first().name)
    }

    @Test
    fun filtersEnSortering() {
        val videos = listOf(
            clip(1, "Beta", year = 1985),
            clip(2, "Alpha", year = 1992),
            MusicVideo(contentId = MusicVideoIdentity.video(3), trackId = 3, title = "Zonder jaar"),
        )
        assertEquals(listOf(1990, 1980, 0), MusicVideoFilterRule.decades(videos))
        assertEquals(listOf("Alpha"), MusicVideoFilterRule.filtered(videos, 1990, null, MusicVideoListRule.SectionField.TITLE).map { it.title })
        assertEquals(listOf("Zonder jaar"), MusicVideoFilterRule.filtered(videos, 0, null, MusicVideoListRule.SectionField.TITLE).map { it.title })
        assertEquals(listOf("Beta"), MusicVideoFilterRule.filtered(videos, 1980, "B", MusicVideoListRule.SectionField.TITLE).map { it.title })

        val entries = listOf(
            MusicVideoListEntry("musicvideo:itunes:1", "Beta", addedAt = 100, position = 0),
            MusicVideoListEntry("musicvideo:itunes:2", "Alpha", addedAt = 300, position = 1),
        )
        assertEquals(listOf("Alpha", "Beta"), MusicVideoFilterRule.lastAdded(videos, entries).take(2).map { it.title })
        assertEquals(listOf("Alpha", "Beta", "Zonder jaar"), MusicVideoSortRule.sorted(videos, MusicVideoSort.TitleAsc).map { it.title })
        assertEquals(listOf("Zonder jaar", "Beta", "Alpha"), MusicVideoSortRule.sorted(videos, MusicVideoSort.TitleDesc).map { it.title })
        assertEquals(listOf("Beta"), MusicVideoSortRule.sorted(videos, MusicVideoSort.MostPlayed, plays = mapOf("musicvideo:itunes:1" to 3)).map { it.title })
    }

    @Test
    fun tekensOpEenClip() {
        assertEquals("Official", MusicVideoBadgeRule.kindBadge("official"))
        assertEquals("Alt", MusicVideoBadgeRule.kindBadge("alternate"))
        assertNull(MusicVideoBadgeRule.kindBadge("other"))
        assertEquals("In bibliotheek", MusicVideoBadgeRule.placeBadge(true, listOf("Roadtrip")))
        assertEquals("Roadtrip", MusicVideoBadgeRule.placeBadge(false, listOf("", "Roadtrip")))
        assertNull(MusicVideoBadgeRule.placeBadge(null, listOf("Roadtrip")))
        assertEquals(listOf("In bibliotheek"), MusicVideoBadgeRule.shelfBadges("musicvideo:itunes:1", false, setOf("musicvideo:itunes:1"), emptyMap()))
        assertEquals(
            listOf("Roadtrip", "Avond", "+1"),
            MusicVideoBadgeRule.shelfBadges(
                "musicvideo:itunes:1", true, emptySet(),
                mapOf("musicvideo:itunes:1" to listOf("Roadtrip", "Avond", "Zomer")),
            ),
        )
        assertEquals(listOf("official", "live", "lyric", "alternate", "other"), MusicVideoKind.all)
        assertEquals("live", MusicVideoKind.fold(" LIVE "))
        assertNull(MusicVideoKind.fold("onbekend"))
        assertNotNull(MusicVideoKind.fold("official"))
    }

    @Test
    fun lijstVolgordeEnClips() {
        val lists = listOf(
            MusicVideoList("local:2", "Zomer"),
            MusicVideoList("musicvideo:favorites", "Favorieten"),
            MusicVideoList("musicvideo:library", "Bibliotheek"),
            MusicVideoList("local:1", "Avond"),
        )
        assertEquals(
            listOf("Bibliotheek", "Favorieten", "Zomer", "Avond"),
            MusicVideoList.ordered(lists).map { it.name },
        )
        val list = MusicVideoList(
            "local:1", "Avond", entries = listOf(
                MusicVideoListEntry("musicvideo:itunes:2", "Tweede", position = 1, addedAt = 50),
                MusicVideoListEntry("musicvideo:itunes:1", "Eerste", artist = "Anouk", position = 0, addedAt = 10),
            ),
        )
        assertEquals(listOf("Eerste", "Tweede"), list.videos().map { it.title })
        assertEquals(setOf("musicvideo:itunes:1", "musicvideo:itunes:2"), list.contentIds.toSet())
        assertEquals(1, list.videos().first().trackId)
        assertEquals("Anouk", list.videos().first().artist)
    }
}
