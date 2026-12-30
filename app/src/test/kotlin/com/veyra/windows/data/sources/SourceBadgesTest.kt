package com.veyra.windows.data.sources

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SourceBadgesTest {
    @Test
    fun voorinstellingenBevattenAlle22FrBadgesStijlen() {
        val presets = SourceBadgePresets.frBadges
        assertEquals(22, presets.size)
        assertEquals(4, presets.count { it.animated })
        assertEquals(presets.size, presets.map { it.address }.distinct().size)
        assertTrue(presets.take(4).all { it.animated })
        assertTrue(SourceBadgePresets.frBadges.any { it.name == "Midnight Teal" })
        assertTrue(SourceBadgePresets.frBadges.any { it.name == "Typewriter Icon" })
    }

    @Test
    fun ingebouwdeBadgesHebbenGeldigePatronen() {
        assertTrue(BUILT_IN_SOURCE_BADGES.size >= 100)
        assertEquals(BUILT_IN_SOURCE_BADGES.size, BUILT_IN_SOURCE_BADGES.map { it.id }.distinct().size)
        for (badge in BUILT_IN_SOURCE_BADGES) {
            assertTrue(badge.name.isNotBlank(), "badge ${badge.id} mist een naam")
            assertTrue(runCatching { Regex(badge.pattern) }.isSuccess, "badge ${badge.id} heeft een ongeldig patroon")
        }
    }

    @Test
    fun geanimeerdeWebpBadgeWordtGelezen() {
        val json = """
            {
              "name": "FR Test",
              "filters": [
                {
                  "id": "4k-animated",
                  "name": "4K",
                  "pattern": "(?i)\\b4k\\b",
                  "imageURL": "https://raw.githubusercontent.com/farizmohd70/FR-Badges/main/webp/4k.webp",
                  "tagColor": "#112233",
                  "borderColor": "#445566",
                  "textColor": "#FFFFFF",
                  "isEnabled": true
                }
              ]
            }
        """.trimIndent()
        val wire = SourceBadgeCodec.decode(json)
        assertEquals("FR Test", wire.name)
        val badge = wire.badges.single()
        assertEquals("4K", badge.name)
        assertTrue(badge.imageUrl!!.endsWith(".webp"))
        assertEquals(0xFF112233.toInt(), SourceBadge.argb(badge.tagColor))
        assertTrue(badge.matches("Film 2026 4K HDR"))
        val encoded = SourceBadgeCodec.encodeBadge(badge)
        assertEquals(badge, SourceBadgeCodec.decode("""{"filters":[$encoded]}""").badges.single())
    }

    @Test
    fun regelsOnthoudenHooguitAchtBadgesEnVlaktTekst() {
        val badges = (1..12).map { index ->
            SourceBadge(id = "b$index", name = "Badge $index", pattern = "(?i)4k")
        }
        val text = SourceBadgeRules.text(listOf("4K\nHDR", null, "  Film  "))
        assertEquals("4K HDR Film", text)
        assertEquals(8, SourceBadgeRules.matching(text, badges).size)
        assertEquals(3, SourceBadgeRules.matching(text, badges, limit = 3).size)
        assertTrue(SourceBadgeRules.matching("", badges).isEmpty())
    }

    @Test
    fun modusEnPakketWordenBewaard() {
        val dir = Files.createTempDirectory("veyra-badges-test")
        val first = dir.resolve("source-badges.json")
        SourceBadgeStore.configure(first)
        SourceBadgeStore.setMode(SourceBadgeMode.Off)
        assertEquals(SourceBadgeMode.Off, SourceBadgeStore.state.mode)
        val stored = Files.readString(first)
        assertTrue(stored.contains("\"mode\":\"off\""))

        val second = dir.resolve("source-badges-2.json")
        Files.writeString(
            second,
            """
                {
                  "mode": "pack:11111111-1111-1111-1111-111111111111",
                  "packs": [
                    {
                      "id": "11111111-1111-1111-1111-111111111111",
                      "name": "Eigen pakket",
                      "address": "https://voorbeeld.app/badges.json",
                      "badges": [
                        {"id": "a", "name": "HDR", "pattern": "(?i)\\bhdr\\b", "isEnabled": true}
                      ]
                    }
                  ]
                }
            """.trimIndent(),
        )
        SourceBadgeStore.configure(second)
        assertEquals(SourceBadgeMode.Pack("11111111-1111-1111-1111-111111111111"), SourceBadgeStore.state.mode)
        val pack = SourceBadgeStore.state.packs.single()
        assertEquals("Eigen pakket", pack.name)
        assertEquals(listOf("HDR"), SourceBadgeStore.badges("Film HDR").map { it.name })
        assertTrue(SourceBadgeStore.badges("Film 1080p").isEmpty())

        SourceBadgeStore.removePack(pack.id)
        assertEquals(SourceBadgeMode.Off, SourceBadgeStore.state.mode)
        assertTrue(SourceBadgeStore.state.packs.isEmpty())

        assertNotNull(SourceBadgeMode.decode("pack:abc"))
    }
}
