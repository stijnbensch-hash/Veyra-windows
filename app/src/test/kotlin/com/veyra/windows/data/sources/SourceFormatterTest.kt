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
        val source = PlayableSource(
            id = "plex-1",
            serverId = "acc",
            serverName = "NAS",
            name = "NAS · Voorbeeldfilm",
            description = "2160p · HEVC · MKV · 12,5 GB",
            url = "https://nas.local/stream",
            releaseName = "Voorbeeldfilm.2026.2160p.WEB-DL.HEVC.DDP5.1.Atmos.EN.NL.mkv",
            group = "NAS",
            sizeBytes = 12_500_000_000L,
            audioLanguages = listOf("Nederlands", "Engels"),
        )
        val values = SourceFormatterContext.values(source, "Voorbeeldfilm", 2026)
        assertEquals("2160p", (values["stream.resolution"] as SourceFormatterValue.Str).value)
        assertEquals("WEB-DL", (values["stream.quality"] as SourceFormatterValue.Str).value)
        assertEquals("HEVC", (values["stream.encode"] as SourceFormatterValue.Str).value)
        assertEquals(listOf("Atmos", "DD+"), (values["stream.audioTags"] as SourceFormatterValue.Strings).value)
        assertEquals(listOf("5.1"), (values["stream.audioChannels"] as SourceFormatterValue.Strings).value)
        assertEquals(listOf("NL", "EN"), (values["stream.languageCodes"] as SourceFormatterValue.Strings).value)
        assertTrue((values["stream.size"] as SourceFormatterValue.Num).value == 12_500_000_000.0)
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
