package com.veyra.windows.data.iptv

import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.servers.PlayableSource
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveFallbackTest {
    private fun liveRequest(
        channelId: String = "c1",
        channelName: String = "NL | NPO 1 FHD",
        url: String = "http://primary.example.com:8080/live/user/pass/1.ts",
        providerName: String = "Aanbieder A",
    ): PlaybackRequest {
        val source = PlayableSource(
            id = "live-$channelId",
            serverId = "iptv-p1",
            serverName = providerName,
            name = "NPO 1",
            description = "NL | Live",
            url = url,
            group = "IPTV",
        )
        return PlaybackRequest(
            source = source,
            title = "NPO 1",
            subtitle = "NPO 1 · 20:00–21:00",
            queryTitle = "NPO 1",
            contentId = "live:$channelId",
            isLive = true,
        )
    }

    private fun channel(
        id: String,
        name: String,
        url: String,
        provider: IptvProvider,
    ) = IptvChannel(
        id = id,
        name = name,
        streamUrl = url,
        providerId = provider.id,
        providerName = provider.displayName,
        sourceType = provider.kind,
    )

    @Test
    fun channelKeyIgnoresQualityAndAccents() {
        assertEquals(LiveFallbackRule.channelKey("NPO 1 HD"), LiveFallbackRule.channelKey("NPO 1 FHD"))
        assertEquals("een", LiveFallbackRule.channelKey("Één 4K"))
        assertEquals("nlnpo3", LiveFallbackRule.channelKey("NL | NPO 3 SD · Aanbieder A"))
        assertTrue(LiveFallbackRule.channelKey("NPO 1").isNotEmpty())
    }

    @Test
    fun sameChannelOnSameHostIsNotRecovery() {
        val identity = LiveSourceIdentity("npo1", "cdn.example.com", "Aanbieder A", "npo1.nl")
        val same = LiveFallbackRule.assess(identity, identity, LiveFallbackKind.OtherProvider)
        assertTrue(same is LiveFallbackVerdict.NoRecovery)
        assertEquals("same_channel", same.reason)

        val backupSameHost = LiveFallbackRule.assess(identity, identity, LiveFallbackKind.BackupHost)
        assertTrue(backupSameHost is LiveFallbackVerdict.NoRecovery)

        val sameProvider = LiveFallbackRule.assess(
            identity,
            identity.copy(host = "other.example.com"),
            LiveFallbackKind.OtherProvider,
        )
        assertTrue(sameProvider is LiveFallbackVerdict.NoRecovery)
        assertEquals("same_provider_same_channel", sameProvider.reason)

        val otherProvider = LiveFallbackRule.assess(
            identity,
            identity.copy(host = "other.example.com", providerName = "Aanbieder B"),
            LiveFallbackKind.OtherProvider,
        )
        assertEquals(LiveFallbackKind.OtherProvider, (otherProvider as LiveFallbackVerdict.Recovery).kind)
    }

    @Test
    fun backupHostIsTriedBeforeAnotherProvider() {
        val provider = IptvProvider(
            id = "p1",
            kind = IptvSourceType.Xtream,
            name = "Aanbieder A",
            serverUrl = "http://primary.example.com:8080",
            username = "user",
            password = "pass",
            backupServerUrl = "https://backup.example.com:8443",
        )
        val other = IptvProvider(id = "p2", kind = IptvSourceType.M3u, name = "Aanbieder B", playlistUrl = "http://b.example/playlist.m3u")
        val cached = mapOf(
            "p1" to listOf(channel("c1", "NL | NPO 1 FHD", "http://primary.example.com:8080/live/user/pass/1.ts", provider)),
            "p2" to listOf(channel("c2", "NPO 1 HD", "http://b.example/live/2.ts", other)),
        )
        val next = LiveChannelFallback.resolve(
            failed = liveRequest(),
            triedUrls = setOf("http://primary.example.com:8080/live/user/pass/1.ts"),
            providers = listOf(provider, other),
            cachedChannels = { cached[it] },
            hostGone = true,
        )
        assertNotNull(next)
        assertEquals("https://backup.example.com:8443/live/user/pass/1.ts", next.source.url)
        assertEquals("live:c1", next.contentId)
    }

    @Test
    fun backupHostIsNotRecoveryWhileTheHostStillAnswers() {
        val provider = IptvProvider(
            id = "p1",
            kind = IptvSourceType.Xtream,
            name = "Aanbieder A",
            serverUrl = "http://primary.example.com:8080",
            username = "user",
            password = "pass",
            backupServerUrl = "https://backup.example.com:8443",
        )
        val cached = mapOf(
            "p1" to listOf(channel("c1", "NL | NPO 1 FHD", "http://primary.example.com:8080/live/user/pass/1.ts", provider)),
        )
        val failed = liveRequest()
        assertNull(
            LiveChannelFallback.resolve(
                failed = failed,
                triedUrls = setOf(failed.source.url),
                providers = listOf(provider),
                cachedChannels = { cached[it] },
                hostGone = false,
            ),
        )
    }

    @Test
    fun sameChannelAtAnotherProviderRecoversWhenTheBackupIsGone() {
        val provider = IptvProvider(
            id = "p1",
            kind = IptvSourceType.Xtream,
            name = "Aanbieder A",
            serverUrl = "http://primary.example.com:8080",
            username = "user",
            password = "pass",
        )
        val other = IptvProvider(id = "p2", kind = IptvSourceType.M3u, name = "Aanbieder B", playlistUrl = "http://b.example/playlist.m3u")
        val cached = mapOf(
            "p1" to listOf(channel("c1", "NL | NPO 1 FHD", "http://primary.example.com:8080/live/user/pass/1.ts", provider)),
            "p2" to listOf(
                channel("c2", "DE: NPO 1 HD", "http://b.example/live/de.ts", other),
                channel("c3", "NPO 1 HD", "http://b.example/live/2.ts", other),
            ),
        )
        val failed = liveRequest()
        val next = LiveChannelFallback.resolve(
            failed = failed,
            triedUrls = setOf(failed.source.url),
            providers = listOf(provider, other),
            cachedChannels = { cached[it] },
        )
        assertNotNull(next)
        assertEquals("http://b.example/live/2.ts", next.source.url)
        assertEquals("iptv-p2", next.source.serverId)
        assertEquals("live:c3", next.contentId)
        assertEquals("Aanbieder B", next.source.serverName)
    }

    @Test
    fun verborgenZenderOfCategorieDoetNietMeeEnEigenNaamEnLogoGaanVoor() {
        val provider = IptvProvider(
            id = "p1",
            kind = IptvSourceType.Xtream,
            name = "Aanbieder A",
            serverUrl = "http://primary.example.com:8080",
            username = "user",
            password = "pass",
        )
        val other = IptvProvider(id = "p2", kind = IptvSourceType.M3u, name = "Aanbieder B", playlistUrl = "http://b.example/playlist.m3u")
        val cached = mapOf(
            "p1" to listOf(channel("c1", "NL | NPO 1 FHD", "http://primary.example.com:8080/live/user/pass/1.ts", provider)),
            "p2" to listOf(
                channel("c2", "NPO 1 HD", "http://b.example/live/verborgen-categorie.ts", other).copy(categoryId = "nieuws"),
                channel("c3", "NPO 1 HD", "http://b.example/live/verborgen-zender.ts", other).copy(group = "Sport"),
                channel("c4", "NPO 1 HD", "http://b.example/live/2.ts", other).copy(
                    categoryId = "algemeen",
                    logoUrl = "https://b.example/logo.png",
                ),
            ),
        )
        val persisted = IptvPersistedState(
            hiddenCategories = listOf("p2:nieuws"),
            hiddenChannelIds = listOf("c3"),
            channelNames = mapOf("c4" to "Mijn NPO 1"),
            channelLogos = mapOf("c4" to "https://eigen.example/logo.png"),
        )
        val failed = liveRequest()
        val next = LiveChannelFallback.resolve(
            failed = failed,
            triedUrls = setOf(failed.source.url),
            providers = listOf(provider, other),
            cachedChannels = { cached[it] },
            persisted = persisted,
        )
        assertNotNull(next)
        assertEquals("http://b.example/live/2.ts", next.source.url)
        assertEquals("Mijn NPO 1", next.source.name)
        assertEquals("Mijn NPO 1", next.source.releaseName)
        assertEquals("https://eigen.example/logo.png", next.posterUrl)
    }

    @Test
    fun alleenEenVerborgenZenderOverBetekentGeenFallback() {
        val provider = IptvProvider(
            id = "p1",
            kind = IptvSourceType.Xtream,
            name = "Aanbieder A",
            serverUrl = "http://primary.example.com:8080",
            username = "user",
            password = "pass",
        )
        val other = IptvProvider(id = "p2", kind = IptvSourceType.M3u, name = "Aanbieder B", playlistUrl = "http://b.example/playlist.m3u")
        val cached = mapOf(
            "p1" to listOf(channel("c1", "NL | NPO 1 FHD", "http://primary.example.com:8080/live/user/pass/1.ts", provider)),
            "p2" to listOf(channel("c2", "NPO 1 HD", "http://b.example/live/2.ts", other)),
        )
        val failed = liveRequest()
        val next = LiveChannelFallback.resolve(
            failed = failed,
            triedUrls = setOf(failed.source.url),
            providers = listOf(provider, other),
            cachedChannels = { cached[it] },
            persisted = IptvPersistedState(hiddenChannelIds = listOf("c2")),
        )
        assertNull(next)
    }

    @Test
    fun zenderDieBijTweeAanbiedersStukIsSpringtNietHeenEnWeer() {
        val start = 1_000L
        var now = start
        val trail = LiveFallbackTrail(clock = { now })
        val first = "http://a.example.com/1.ts"
        val second = "http://b.example.com/9.ts"
        assertEquals(setOf(first), trail.note(first, now))
        assertEquals(setOf(first, second), trail.note(second, start + 9_000L))
        // Later mag de eerste weer: de server kan terug zijn.
        now = start + 125_000L
        assertEquals(setOf(second), trail.note(second, now))
    }

    @Test
    fun eenEerderMislukteRouteWordtOvergeslagen() {
        val provider = IptvProvider(
            id = "p1",
            kind = IptvSourceType.Xtream,
            name = "Aanbieder A",
            serverUrl = "http://primary.example.com:8080",
            username = "user",
            password = "pass",
            backupServerUrl = "https://backup.example.com:8443",
        )
        val other = IptvProvider(id = "p2", kind = IptvSourceType.M3u, name = "Aanbieder B", playlistUrl = "http://b.example/playlist.m3u")
        val firstUrl = "http://primary.example.com:8080/live/user/pass/1.ts"
        val backupUrl = "https://backup.example.com:8443/live/user/pass/1.ts"
        val secondUrl = "http://b.example/live/2.ts"
        val cached = mapOf(
            "p1" to listOf(channel("c1", "NL | NPO 1 FHD", firstUrl, provider)),
            "p2" to listOf(channel("c2", "NPO 1 HD", secondUrl, other)),
        )
        val trail = LiveFallbackTrail(clock = { 10_000L })
        val failed = liveRequest()
        val next = LiveChannelFallback.resolve(
            failed = failed,
            triedUrls = setOf(firstUrl),
            providers = listOf(provider, other),
            cachedChannels = { cached[it] },
            trail = trail,
            hostGone = true,
        )
        assertNotNull(next)
        assertEquals(backupUrl, next.source.url)

        // De reservehost faalt ook: de eerste en de reservehost staan in het spoor, dus nu de andere aanbieder.
        val backupFailed = next.copy(
            source = next.source.copy(
                url = backupUrl,
                id = "live-c1",
                serverName = "Aanbieder A",
            ),
        )
        val second = LiveChannelFallback.resolve(
            failed = backupFailed,
            triedUrls = setOf(firstUrl, backupUrl),
            providers = listOf(provider, other),
            cachedChannels = { cached[it] },
            trail = trail,
        )
        assertNotNull(second)
        assertEquals(secondUrl, second.source.url)
    }

    @Test
    fun antwoordendeAanbiederGaatVoorZwijgendeEnEenZwijgendeWordtNietOvergeslagen() {
        val failedProvider = IptvProvider(
            id = "p1",
            kind = IptvSourceType.Xtream,
            name = "Aanbieder A",
            serverUrl = "http://primary.example.com:8080",
            username = "user",
            password = "pass",
        )
        val silent = IptvProvider(id = "p2", kind = IptvSourceType.M3u, name = "Aanbieder B", playlistUrl = "http://b.example/playlist.m3u")
        val answering = IptvProvider(id = "p3", kind = IptvSourceType.M3u, name = "Aanbieder C", playlistUrl = "http://c.example/playlist.m3u")
        val cached = mapOf(
            "p1" to listOf(channel("c1", "NL | NPO 1 FHD", "http://primary.example.com:8080/live/user/pass/1.ts", failedProvider)),
            "p2" to listOf(channel("c2", "NPO 1 HD", "http://b.example/live/2.ts", silent)),
            "p3" to listOf(channel("c3", "NPO 1 HD", "http://c.example/live/2.ts", answering)),
        )
        val circuit = IptvHostCircuit(path = null)
        circuit.noteAbsent(silent.playlistUrl)
        circuit.noteSuccess(answering.playlistUrl)
        val failed = liveRequest()
        val next = LiveChannelFallback.resolve(
            failed = failed,
            triedUrls = setOf(failed.source.url),
            providers = listOf(failedProvider, silent, answering),
            cachedChannels = { cached[it] },
            circuit = circuit,
        )
        assertNotNull(next)
        assertEquals("http://c.example/live/2.ts", next.source.url)

        // Zweeg iedereen, dan valt er niets voor te trekken en doet de eerste deelnemer gewoon mee.
        val deaf = IptvHostCircuit(path = null)
        deaf.noteAbsent(silent.playlistUrl)
        deaf.noteAbsent(answering.playlistUrl)
        val stillThere = LiveChannelFallback.resolve(
            failed = failed,
            triedUrls = setOf(failed.source.url),
            providers = listOf(failedProvider, silent, answering),
            cachedChannels = { cached[it] },
            circuit = deaf,
        )
        assertNotNull(stillThere)
        assertEquals("http://b.example/live/2.ts", stillThere.source.url)
    }

    @Test
    fun noOtherProviderMeansNoRecovery() {
        val provider = IptvProvider(
            id = "p1",
            kind = IptvSourceType.Xtream,
            name = "Aanbieder A",
            serverUrl = "http://primary.example.com:8080",
            username = "user",
            password = "pass",
        )
        val cached = mapOf(
            "p1" to listOf(channel("c1", "NL | NPO 1 FHD", "http://primary.example.com:8080/live/user/pass/1.ts", provider)),
        )
        val failed = liveRequest()
        assertNull(
            LiveChannelFallback.resolve(
                failed = failed,
                triedUrls = setOf(failed.source.url),
                providers = listOf(provider),
                cachedChannels = { cached[it] },
            ),
        )
    }

    @Test
    fun aanbiederZonderBewaardeLijstWordtBijEenLaadfoutAlsNogOpgehaald() = runBlocking {
        val provider = IptvProvider(
            id = "p1",
            kind = IptvSourceType.Xtream,
            name = "Aanbieder A",
            serverUrl = "http://primary.example.com:8080",
            username = "user",
            password = "pass",
        )
        val other = IptvProvider(id = "p2", kind = IptvSourceType.M3u, name = "Aanbieder B", playlistUrl = "http://b.example/playlist.m3u")
        val cached = mapOf(
            "p1" to listOf(channel("c1", "NL | NPO 1 FHD", "http://primary.example.com:8080/live/user/pass/1.ts", provider)),
        )
        val failed = liveRequest()
        val asked = ArrayList<String>()
        val next = LiveChannelFallback.resolveWithMissing(
            failed = failed,
            triedUrls = setOf(failed.source.url),
            providers = listOf(provider, other),
            cachedChannels = { cached[it] },
            loadChannels = { asked += it.id; listOf(channel("c2", "NPO 1 HD", "http://b.example/live/2.ts", it)) },
            hostAnswers = { false },
        )
        assertNotNull(next)
        assertEquals(listOf("p2"), asked)
        assertEquals("http://b.example/live/2.ts", next.source.url)
        assertEquals("iptv-p2", next.source.serverId)

        // Lukt het ophalen niet, dan blijft het bij geen herstel.
        assertNull(
            LiveChannelFallback.resolveWithMissing(
                failed = failed,
                triedUrls = setOf(failed.source.url),
                providers = listOf(provider, other),
                cachedChannels = { cached[it] },
                loadChannels = { null },
                hostAnswers = { false },
            ),
        )
    }

    @Test
    fun terugkijkenKrijgtEenAndereArchiefvormMaarNietHetzelfdePad() {
        val first = "http://portal.example.com/timeshift/user/pass/60/2026-12-29:20-00-00/12345.ts"
        val failed = PlaybackRequest(
            source = PlayableSource(
                id = "live-catchup-c1-0",
                serverId = "iptv-p1",
                serverName = "Aanbieder A",
                name = "Journaal",
                description = "NPO 1 · Terugkijken",
                url = first,
                group = "IPTV",
            ),
            title = "Journaal",
            queryTitle = "Journaal",
            contentId = "live-catchup:c1:0",
            isLive = true,
        )
        val next = LiveArchiveFallback.resolve(failed, setOf(first))
        assertNotNull(next)
        assertEquals("http://portal.example.com/timeshift/user/pass/60/2026-12-29:20-00-00/12345", next.source.url)
        val php = LiveArchiveFallback.resolve(next, setOf(first, next.source.url))
        assertNotNull(php)
        assertTrue(php.source.url.endsWith("/streaming/timeshift.php?username=user&password=pass&stream=12345&start=2026-12-29:20-00&duration=60"))
        assertNull(LiveArchiveFallback.resolve(php, setOf(first, next.source.url, php.source.url)))

        // Hetzelfde pad met een andere query is geen nieuwe route.
        assertTrue(
            LiveFallbackRule.assessArchive(
                "http://portal.example.com/streaming/timeshift.php?username=user&duration=60",
                "http://portal.example.com/streaming/timeshift.php?username=user&duration=90",
            ) is LiveFallbackVerdict.NoRecovery,
        )
    }
}
