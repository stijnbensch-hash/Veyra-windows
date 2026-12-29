package com.veyra.windows.data.sources

import com.veyra.windows.data.servers.PlayableSource
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SourceFormatterTest {
    @Test
    fun standaardIsGeldig() {
        SourceFormatterTemplate.standard.validate()
        SourceFormatterTemplate.previousStandard.validate()
        assertFalse(SourceFormatterTemplate.standard == SourceFormatterTemplate.previousStandard)
    }

    @Test
    fun voorwaardentekstenBewerkingenEnVelden() {
        val values = mapOf(
            "stream.resolution" to SourceFormatterValue.Str("2160p"),
            "stream.title" to SourceFormatterValue.Str("Voorbeeldfilm"),
            "stream.quality" to SourceFormatterValue.Str("web-dl"),
            "stream.size" to SourceFormatterValue.Num(12_000_000_000.0),
            "stream.audioTags" to SourceFormatterValue.Strings(listOf("Atmos", "DD+")),
            "stream.languageCodes" to SourceFormatterValue.Strings(listOf("NL", "EN")),
        )
        assertEquals("4K Voorbeeldfilm", SourceFormatterEngine.render("""{stream.resolution::=2160p["4K"||""]} {stream.title}""", values))
        assertEquals("Web-dl", SourceFormatterEngine.render("{stream.quality::title}", values))
        assertEquals("WEB-DL", SourceFormatterEngine.render("{stream.quality::title::replace('Web-dl','WEB-DL')}", values))
        assertEquals("Atmos + DD+", SourceFormatterEngine.render("{stream.audioTags::join(' + ')}", values))
        assertEquals("12 GB", SourceFormatterEngine.render("{stream.size::rbytes}", values))
        assertEquals("MULTI", SourceFormatterEngine.render("""{stream.languageCodes::length::>1["MULTI"||"EEN"]}""", values))
        assertEquals("EEN", SourceFormatterEngine.render("""{stream.languageCodes::length::<2["MULTI"||"EEN"]}""", values))
        assertEquals("", SourceFormatterEngine.render("""{stream.duration::exists["ja"||""]}""", values))
        assertEquals("NL", SourceFormatterEngine.render("{stream.languageCodes::first}", values))
    }

    @Test
    fun ongeldigeFormatterGeeftEenFout() {
        assertFailsWith<SourceFormatterError> { SourceFormatterEngine.render("{bestaat.niet}", emptyMap()) }
        assertFailsWith<SourceFormatterError> { SourceFormatterEngine.render("{stream.title", emptyMap()) }
        assertFailsWith<SourceFormatterError> { SourceFormatterEngine.render("los } teken", emptyMap()) }
        assertFailsWith<SourceFormatterError> { SourceFormatterTemplate("x".repeat(40_000), "").validate() }
    }

    @Test
    fun broncontextLeestWatDeBronMeegeeft() {
        val release = "Voorbeeldfilm.2026.2160p.WEB-DL.HEVC.DDP5.1.Atmos.EN.NL.mkv"
        val source = PlayableSource(
            id = "jellyfin-1",
            serverId = "acc",
            serverName = "NAS",
            name = "🎬 4K Voorbeeldfilm 2026",
            description = "2160p · HEVC · MKV · 12.5 GB\n♫ EAC3 · 5.1\n⚑ Dutch · English\n▸ $release",
            url = "https://nas.local/stream",
            group = "NAS",
            sizeBytes = 12_500_000_000L,
            metadata = com.veyra.windows.data.servers.SourceMetadata(
                resolution = "4K",
                videoCodec = "HEVC",
                dynamicRange = listOf("HDR10"),
                quality = "WEB-DL",
                size = "12.5 GB",
                bitrate = "18.0 Mbps",
                languages = listOf("Dutch", "English"),
                audio = listOf("ATMOS", "EAC3"),
                releaseName = release,
                providerName = "Voorbeeldindexer",
            ),
        )
        val values = SourceFormatterContext.values(source, "Voorbeeldfilm", 2026)
        assertEquals("2160p", (values["stream.resolution"] as SourceFormatterValue.Str).value)
        assertEquals("WEB-DL", (values["stream.quality"] as SourceFormatterValue.Str).value)
        assertEquals("HEVC", (values["stream.encode"] as SourceFormatterValue.Str).value)
        assertEquals(listOf("HDR10"), (values["stream.visualTags"] as SourceFormatterValue.Strings).value)
        assertEquals(listOf("ATMOS", "EAC3"), (values["stream.audioTags"] as SourceFormatterValue.Strings).value)
        assertEquals(listOf("5.1"), (values["stream.audioChannels"] as SourceFormatterValue.Strings).value)
        assertEquals(listOf("NL", "EN"), (values["stream.languageCodes"] as SourceFormatterValue.Strings).value)
        assertEquals("18.0 Mbps", (values["stream.bitrate"] as SourceFormatterValue.Str).value)
        assertEquals("Voorbeeldindexer", (values["stream.indexer"] as SourceFormatterValue.Str).value)
        assertEquals(release, (values["stream.filename"] as SourceFormatterValue.Str).value)
        assertTrue((values["stream.size"] as SourceFormatterValue.Num).value == 12_500_000_000.0)
    }

    @Test
    fun formatterVolgtAppleBijOnbekendeBrontekst() {
        val values = SourceFormatterContext.values(
            PlayableSource(
                id = "iptv-1",
                serverId = "iptv-x",
                serverName = "IPTV",
                name = "NPO 1",
                description = "Nederland",
                url = "https://iptv.example/stream",
                group = "IPTV",
            ),
            "NPO 1",
        )
        assertEquals("NPO 1", (values["stream.title"] as SourceFormatterValue.Str).value)
        assertFalse(values.containsKey("stream.resolution"))
        assertFalse(values.containsKey("stream.size"))
    }

    @Test
    fun jellyfinBronKrijgtAppleBeschrijvingEnFormatter() {
        val account = com.veyra.windows.data.servers.MediaServerAccount(
            id = "acc",
            name = "NAS",
            kind = com.veyra.windows.data.servers.ServerKind.Jellyfin,
            url = "https://nas.local",
            userId = "u1",
            secret = "t",
        )
        val client = com.veyra.windows.data.servers.JellyfinClient(account)
        val raw = """
            {"MediaSources":[{
              "Id":"s1","Name":"","Path":"/media/Film.mkv","Container":"mkv",
              "Size":12500000000,"Bitrate":18000000,
              "MediaStreams":[
                {"Type":"Video","Codec":"hevc","Width":3840,"Height":2160,"VideoRangeType":"DOVI"},
                {"Type":"Audio","Codec":"eac3","DisplayTitle":"Atmos 5.1","Language":"nld"},
                {"Type":"Subtitle","Language":"eng"}
              ],
              "SourceGroup":"Voorbeeldgroep","CachedBy":"torbox",
              "aiostreams":{
                "description":"2160p · WEB-DL · 12.5 GB\n▸ Film.mkv\n⌕ Voorbeeldindexer",
                "filename":"Film.mkv","resolution":"2160p","quality":"WEB-DL","encode":"hevc",
                "visualTags":["HDR10"],"audioTags":["DD+"],"audioChannels":["5.1"],"languages":["nl"]
              }
            }]}
        """.trimIndent()
        val sources = client.parseSources("item1", raw, "Voorbeeldfilm", "Voorbeeldfilm", "Omschrijving")
        assertEquals(1, sources.size)
        val source = sources.single()
        assertEquals("NAS · Voorbeeldfilm", source.name)
        assertEquals("torbox", source.readyService)
        assertTrue(source.description.startsWith("2160p · WEB-DL · 12.5 GB"))
        assertTrue(source.description.contains("⚑ "))
        assertTrue(source.metadata?.dynamicRange?.contains("DV") == true)
        assertTrue(source.metadata?.dynamicRange?.contains("HDR10") == true)
        assertTrue(source.metadata?.audio?.contains("EAC3") == true)
        assertTrue(source.metadata?.audio?.contains("ATMOS") == true)
        assertTrue(source.metadata?.audio?.contains("5.1") == true)
        assertEquals("Film.mkv", source.metadata?.releaseName)
        assertEquals("Voorbeeldindexer", source.metadata?.providerName)

        val values = SourceFormatterContext.values(source, "Voorbeeldfilm", 2026)
        assertEquals("2160p", (values["stream.resolution"] as SourceFormatterValue.Str).value)
        assertEquals("WEB-DL", (values["stream.quality"] as SourceFormatterValue.Str).value)
        assertEquals("HEVC", (values["stream.encode"] as SourceFormatterValue.Str).value)
        assertEquals("Voorbeeldindexer", (values["stream.indexer"] as SourceFormatterValue.Str).value)
        assertEquals("Voorbeeldgroep", (values["addon.name"] as SourceFormatterValue.Str).value)
        assertEquals(true, (values["stream.ready"] as SourceFormatterValue.Bool).value)
        assertEquals("Klaar om te spelen", (values["stream.readyIn"] as SourceFormatterValue.Str).value)
    }

    @Test
    fun eigenFormatterWordtBewaardEnTeruggezet() {
        val dir = Files.createTempDirectory("veyra-formatter-test")
        val file = dir.resolve("source-formatter.json")
        SourceFormatterStore.configure(file)
        SourceFormatterStore.reset()
        assertFalse(SourceFormatterStore.usesCustom)

        val custom = SourceFormatterTemplate("{stream.resolution} {stream.title}", "{stream.quality}")
        SourceFormatterStore.save(custom)
        assertTrue(SourceFormatterStore.usesCustom)
        assertTrue(Files.exists(file))

        SourceFormatterStore.reset()
        assertFalse(SourceFormatterStore.usesCustom)
        assertFalse(Files.exists(file))

        val decoded = SourceFormatterStore.decode("""{"name":"{stream.title}","description":"{stream.resolution}"}""")
        assertEquals("{stream.title}", decoded.name)
        assertFailsWith<SourceFormatterError> { SourceFormatterStore.decode("{geen json") }
    }

    @Test
    fun presentatieHoudtNaamZonderTechnischeGegevens() {
        val dir = Files.createTempDirectory("veyra-formatter-test-2")
        SourceFormatterStore.configure(dir.resolve("source-formatter.json"))
        SourceFormatterStore.reset()
        val iptv = PlayableSource(
            id = "iptv-1",
            serverId = "iptv-x",
            serverName = "IPTV",
            name = "NPO 1",
            description = "Nederland",
            url = "https://iptv.example/stream",
            group = "IPTV",
        )
        val shown = SourceFormatterStore.presentation(iptv, "NPO 1")
        assertEquals("NPO 1", shown.name)
        assertTrue(shown.description.contains("Nederland"))

        val preview = SourceFormatterStore.preview(SourceFormatterTemplate.standard)
        assertNotNull(preview)
        assertTrue(preview.first.contains("Voorbeeldfilm"))
        assertTrue(preview.second.contains("WEB-DL"))
        assertTrue(preview.second.contains("HDR10"))
    }
}
