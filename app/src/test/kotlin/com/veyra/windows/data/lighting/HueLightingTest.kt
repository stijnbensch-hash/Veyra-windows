package com.veyra.windows.data.lighting

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HueLightingTest {
    // MARK: Kleurberekening

    @Test
    fun sRGBNaarLineairEnXY() {
        assertEquals(0.0, HueColorMath.linear(0.0), 1e-9)
        assertEquals(1.0, HueColorMath.linear(1.0), 1e-9)
        val white = HueColorMath.xy(1.0, 1.0, 1.0)
        assertEquals(0.3127, white.x, 0.002)
        assertEquals(0.3290, white.y, 0.002)
        val black = HueColorMath.xy(0.0, 0.0, 0.0)
        assertEquals(HueXY(0.3227, 0.3290), black)
        val red = HueColorMath.xy(1.0, 0.0, 0.0)
        assertTrue(red.x > 0.6)
        assertTrue(red.y < 0.4)
    }

    @Test
    fun toonCurveGeeftWitPreciesEenEnVerhoogtDonker() {
        assertEquals(1.0, HueColorMath.toneMap(1.0), 1e-9)
        assertEquals(0.0, HueColorMath.toneMap(0.0), 1e-9)
        // De curve is monotoon: fel en heel fel blijven uit elkaar.
        assertTrue(HueColorMath.toneMap(0.8) > HueColorMath.toneMap(0.6))
        assertTrue(HueColorMath.toneMap(0.6) > HueColorMath.toneMap(0.4))
        assertEquals(HueColorMath.BLACK_LIFT, HueColorMath.lift(0.0), 1e-9)
        assertEquals(1.0, HueColorMath.lift(1.0), 1e-9)
        assertEquals(1.0 / Math.sqrt(0.25), HueColorMath.luminanceCompensation(0.25), 1e-9)
        assertEquals(1.0 / Math.sqrt(HueColorMath.COMPENSATION_FLOOR), HueColorMath.luminanceCompensation(0.0), 1e-9)
    }

    @Test
    fun niveausDemptenEnExtraHoogVersterkt() {
        val base = HueChannelColor(1, 0.65, 0.30, 0.8)
        val low = HueColorMath.applyLevels(base, 0.5, 1.0)
        assertTrue(low.brightness < base.brightness)
        assertTrue(low.x < base.x) // richting neutraal warm

        val capped = HueColorMath.applyLevels(base, 1.0, 0.7)
        assertEquals(0.7, capped.brightness, 1e-9)

        val extra = HueColorMath.applyLevels(HueChannelColor(1, 0.60, 0.35, 0.7), HueColorMath.MAX_LEVEL, 1.3)
        val high = HueColorMath.applyLevels(HueChannelColor(1, 0.60, 0.35, 0.7), 1.0, 1.0)
        assertTrue(extra.brightness > high.brightness)
        val (_, rHigh) = HueColorMath.polar(HueXY(high.x, high.y))
        val (_, rExtra) = HueColorMath.polar(HueXY(extra.x, extra.y))
        assertTrue(rExtra > rHigh)
    }

    @Test
    fun mengenGaatOverDeKortsteKleurtoonboog() {
        val from = HueXY(0.68, 0.31)
        val to = HueXY(0.30, 0.60)
        val mid = HueColorMath.blend(from, to, 0.5)
        // Niet vlak langs het witpunt (een witte flits hoort er niet in te zitten).
        val (_, radius) = HueColorMath.polar(mid)
        assertTrue(radius > 0.15)
        assertEquals(from.x, HueColorMath.blend(from, to, 0.0).x, 1e-9)
        assertEquals(to.x, HueColorMath.blend(from, to, 1.0).x, 1e-9)
    }

    // MARK: Gamut

    @Test
    fun gamutBevatKlemtEnKnijpt() {
        val gamut = HueGamut.GAMUT_C
        assertTrue(gamut.contains(HueColorMath.WHITE_POINT))
        assertFalse(gamut.contains(HueXY(0.9, 0.05)))
        val clamped = gamut.clamp(HueXY(0.9, 0.05))
        assertTrue(gamut.contains(clamped))
        val squeezed = gamut.squeezed(HueXY(0.9, 0.05))
        assertTrue(gamut.contains(squeezed))
        // De kleurtoon blijft gelijk bij samenknijpen.
        val (hueBefore, _) = HueColorMath.polar(HueXY(0.9, 0.05))
        val (hueAfter, _) = HueColorMath.polar(squeezed)
        var delta = hueBefore - hueAfter
        while (delta > Math.PI) delta -= 2 * Math.PI
        while (delta < -Math.PI) delta += 2 * Math.PI
        assertTrue(kotlin.math.abs(delta) < 1e-6)
        assertEquals(HueGamut.GAMUT_A, HueGamut.ofType("A"))
        assertEquals(HueGamut.GAMUT_B, HueGamut.ofType("b"))
        assertEquals(HueGamut.GAMUT_C, HueGamut.ofType("C"))
        assertNull(HueGamut.ofType("Z"))
        // Wit geeft op volle sterkte ongeveer het volle licht.
        assertEquals(1.0, gamut.relativeLuminance(HueColorMath.WHITE_POINT), 0.05)
        // Diep blauw geeft veel minder licht dan wit.
        assertTrue(gamut.relativeLuminance(HueXY(0.17, 0.05)) < 0.3)
    }

    // MARK: Zones en raster

    @Test
    fun zonesVerdelenHetBeeldOpPositie() {
        val channels = listOf(
            HueEntertainmentChannel(1, 0.0, 0.0, 0.0, listOf("a")),
            HueEntertainmentChannel(2, 0.5, 0.0, 0.0, listOf("b")),
            HueEntertainmentChannel(3, 1.0, 0.0, 0.0, listOf("c")),
        )
        val zones = HueZoneLayout.zones(channels)
        assertEquals(HueZone.FULL, HueZoneLayout.zones(listOf(channels[0]))[1])
        assertEquals(0.0, zones[1]!!.minX, 1e-9)
        assertEquals(1.0 / 3.0, zones[1]!!.maxX, 1e-9)
        assertEquals(1.0 / 3.0, zones[2]!!.minX, 1e-9)
        assertEquals(2.0 / 3.0, zones[3]!!.minX, 1e-9)
        assertTrue(zones[2]!!.minY == 0.0 && zones[2]!!.maxY == 1.0)
        val hi = HueZone(0.95, 1.2, -0.1, 0.5).clamped()
        assertTrue(hi.minX <= 0.98 && hi.maxX <= 1.0 && hi.minY >= 0.0 && hi.maxY >= 0.02)
    }

    @Test
    fun meerDanDrieLampenKrijgenElkHunEigenHart() {
        val channels = (0 until 5).map { i -> HueEntertainmentChannel(i + 1, i / 4.0, 0.0, 0.0, listOf("l$i")) }
        val centers = HueZoneLayout.centers(channels)
        assertEquals(5, centers.size)
        val xs = centers.values.map { it.x }.sorted()
        assertEquals(5, xs.distinct().size)
        assertTrue(xs.first() < 0.1 && xs.last() > 0.9)
        val softness = HueZoneLayout.softnessFor(centers)
        assertTrue(softness in 0.05..HueZoneLayout.SOFTNESS)
        assertEquals(HueZoneLayout.SOFTNESS, HueZoneLayout.softnessFor(HueZoneLayout.centers(channels.take(2))))
    }

    @Test
    fun rasterWitGeeftWitEnRoodGeeftRood() {
        val white = grid { _, _ -> Triple(1.0, 1.0, 1.0) }
        val channels = listOf(HueEntertainmentChannel(1, 0.5, 0.0, 0.0, listOf("a")))
        val whiteColor = white.colors(channels).single()
        assertEquals(0.31, whiteColor.x, 0.03)
        assertEquals(0.33, whiteColor.y, 0.03)
        assertTrue(whiteColor.brightness > 0.9)

        val red = grid { _, _ -> Triple(1.0, 0.0, 0.0) }
        val redColor = red.colors(channels).single()
        assertTrue(redColor.x > 0.55 && redColor.y < 0.4)
        assertTrue(redColor.brightness > 0.3)

        val black = grid { _, _ -> Triple(0.0, 0.0, 0.0) }
        assertNull(black.activeArea())
        assertTrue(black.colors(channels).isEmpty())
    }

    @Test
    fun zwarteBalkenBlijvenBuitenHetActieveBeeld() {
        // Boven- en onderbalk zwart (25% elk), midden wit.
        val letterbox = grid { _, row -> if (row in 2..6) Triple(1.0, 1.0, 1.0) else Triple(0.0, 0.0, 0.0) }
        val area = letterbox.activeArea()
        assertNotNull(area)
        assertEquals(2, area.minY)
        assertEquals(6, area.maxY)
        assertEquals(0, area.minX)
        assertEquals(15, area.maxX)
    }

    @Test
    fun areaTrackerNeemtNieuweUitsnedePasNaDrieFramesOver() {
        val tracker = HueAreaTracker()
        val first = HueArea(0, 15, 0, 8)
        val second = HueArea(0, 15, 1, 7)
        assertEquals(first, tracker.resolve(first))
        assertEquals(first, tracker.resolve(second))
        assertEquals(first, tracker.resolve(second))
        assertEquals(second, tracker.resolve(second)) // het derde frame bevestigt en gebruikt hem meteen
        assertEquals(second, tracker.resolve(null)) // donkere frame: laatste uitsnede blijft
    }

    // MARK: Demping, flitsen, kleurtoon en beweging

    @Test
    fun montageNeemtMeteenOverEnFlitsWachtOpBevestiging() {
        val smoother = HueColorSmoother()
        smoother.seed(listOf(HueChannelColor(1, 0.4, 0.4, 0.5)))
        val cut = smoother.smooth(listOf(HueChannelColor(1, 0.65, 0.30, 0.9)), 0.1).single()
        assertEquals(0.65, cut.x, 1e-9) // kleursprong groter dan cutColorDistance: meteen
        assertEquals(0.9, cut.brightness, 1e-9)

        val smoother2 = HueColorSmoother()
        smoother2.seed(listOf(HueChannelColor(1, 0.65, 0.30, 0.3)))
        val spike = smoother2.smooth(listOf(HueChannelColor(1, 0.65, 0.30, 0.9)), 0.1, isNewSample = true).single()
        assertTrue(spike.brightness < 0.6) // één frame is een uitschieter
        val confirmed = smoother2.smooth(listOf(HueChannelColor(1, 0.65, 0.30, 0.9)), 0.1, isNewSample = true).single()
        assertTrue(confirmed.brightness > spike.brightness)
        val reused = smoother2.smooth(listOf(HueChannelColor(1, 0.65, 0.30, 0.9)), 0.1, isNewSample = true).single()
        assertTrue(reused.brightness >= confirmed.brightness)
        smoother2.reset()
        assertTrue(smoother2.smooth(listOf(HueChannelColor(1, 0.1, 0.2, 0.1)), 0.1).single().brightness == 0.1)
    }

    @Test
    fun flitsbegrenzerZietZesWisselsPerSeconde() {
        val limiter = HueFlashLimiter()
        val bright = listOf(HueChannelColor(1, 0.31, 0.33, 0.9))
        val dark = listOf(HueChannelColor(1, 0.31, 0.33, 0.2))
        // Zeven wissels over anderhalve seconde: binnen het venster van een seconde zijn het er zes.
        for (i in 0 until 6) {
            limiter.apply(if (i % 2 == 0) bright else dark, 0.12)
            limiter.apply(if (i % 2 == 0) dark else bright, 0.05)
        }
        assertTrue(limiter.isLimiting)
        // Rustige kleur daarna: na vier of minder wissels binnen het venster laat de begrenzer weer los.
        repeat(16) { limiter.apply(bright, 0.1) }
        assertFalse(limiter.isLimiting)
        limiter.reset()
        assertFalse(limiter.isLimiting)
    }

    @Test
    fun kleurtoonvakBlijftStaanTenzijEenUitdagerTweeFramesSterkerIs() {
        val tracker = HueBinTracker()
        val first = DoubleArray(HueColorMath.HUE_BIN_COUNT).also { it[2] = 1.0 }
        assertEquals(2 to null, tracker.resolve(1, first))
        val challenger = DoubleArray(HueColorMath.HUE_BIN_COUNT).also { it[5] = 2.0; it[2] = 1.0 }
        assertEquals(2 to null, tracker.resolve(1, challenger)) // eerste frame: nog niet
        assertEquals(5 to null, tracker.resolve(1, challenger)) // tweede frame: overname
        val mix = DoubleArray(HueColorMath.HUE_BIN_COUNT).also { it[5] = 1.0; it[6] = 0.7 }
        assertEquals(5 to 6, tracker.resolve(1, mix))
        tracker.reset()
        val empty = DoubleArray(HueColorMath.HUE_BIN_COUNT)
        assertEquals(-1 to null, tracker.resolve(1, empty))
    }

    @Test
    fun bewegingBepaaltTempoEnAftiteling() {
        val motion = HueMotionTracker()
        val still = grid { _, _ -> Triple(0.3, 0.3, 0.3) }
        motion.update(still, 0.1)
        val interval0 = motion.interval(0.1)
        assertEquals(0.0, motion.level, 1e-6)
        assertTrue(interval0 in 0.2..0.21)
        assertTrue(motion.timeScale > 1.0)
        // Snel bewegend beeld.
        val motionFast = HueMotionTracker()
        var frame = 0
        repeat(30) {
            frame++
            val f = frame
            motionFast.update(grid { _, _ -> Triple(if (f % 2 == 0) 0.9 else 0.0, 0.5, 0.2) }, 0.1)
        }
        assertTrue(motionFast.level > 0.4)
        assertTrue(motionFast.interval(0.1) < 0.15)
        assertTrue(motionFast.timeScale < 1.5)
        // Donker, schaars beeld met een bewegend lichtje: na drie seconden een aftiteling.
        val credits = HueMotionTracker()
        var litColumn = 0
        repeat(40) {
            litColumn = (litColumn + 1) % HueFrameGrid.COLUMNS
            val lit = litColumn
            credits.update(grid { col, row -> if (col == lit && row == 0) Triple(0.9, 0.9, 0.9) else Triple(0.0, 0.0, 0.0) }, 0.1)
        }
        assertTrue(credits.isCredits)
        assertEquals(3.0, credits.timeScale, 1e-9)
    }

    @Test
    fun inglijdenLooptVanOudeStandNaarBeeldInZesTienden() {
        val fade = HueFadeIn()
        val seed = listOf(HueChannelColor(1, 0.31, 0.33, 0.0))
        val target = listOf(HueChannelColor(1, 0.65, 0.30, 0.9))
        assertFalse(fade.isRunning)
        fade.begin(seed)
        assertTrue(fade.isRunning)
        val early = fade.apply(target, 0.0).single()
        assertEquals(0.0, early.brightness, 1e-9)
        val mid = fade.apply(target, 0.3).single()
        assertTrue(mid.brightness > 0.0 && mid.brightness < 0.9)
        val done = fade.apply(target, 0.31).single()
        assertEquals(target.single(), done)
        assertFalse(fade.isRunning)
        fade.reset()
        assertFalse(fade.isRunning)
    }

    // MARK: Bridge, koppeling en bediening

    @Test
    fun streamPakketHeeftDeJuisteBytes() {
        val key = HuePacket.clientKeyBytes("00112233445566778899AABBCCDDEEFF")
        assertNotNull(key)
        assertEquals(16, key.size)
        assertEquals(0x00, key[0])
        assertEquals(0xFF.toByte(), key[15])
        assertNull(HuePacket.clientKeyBytes("niet-hex"))
        assertNull(HuePacket.clientKeyBytes("0011"))

        val configurationId = "12345678-1234-1234-1234-123456789abc"
        val colors = listOf(
            HueChannelColor(1, 0.5, 0.25, 1.0),
            HueChannelColor(2, 0.7, 0.3, 0.5),
        )
        val packet = HuePacket.build(configurationId, colors, 42)
        assertEquals(52 + 2 * 7, packet.size)
        assertEquals("HueStream", String(packet, 0, 9, Charsets.UTF_8))
        assertEquals(0x02, packet[9].toInt())
        assertEquals(0x00, packet[10].toInt())
        assertEquals(42, packet[11].toInt() and 0xFF)
        assertEquals(0x00, packet[12].toInt())
        assertEquals(0x00, packet[13].toInt())
        assertEquals(HuePacket.COLOR_SPACE_XY, packet[14].toInt())
        assertEquals(0x00, packet[15].toInt())
        assertEquals(configurationId, String(packet, 16, 36, Charsets.UTF_8))
        var offset = 52
        assertEquals(1, packet[offset].toInt() and 0xFF)
        assertEquals(32768, ((packet[offset + 1].toInt() and 0xFF) shl 8) or (packet[offset + 2].toInt() and 0xFF))
        assertEquals(16384, ((packet[offset + 3].toInt() and 0xFF) shl 8) or (packet[offset + 4].toInt() and 0xFF))
        assertEquals(65535, ((packet[offset + 5].toInt() and 0xFF) shl 8) or (packet[offset + 6].toInt() and 0xFF))
        offset += 7
        assertEquals(2, packet[offset].toInt() and 0xFF)
        assertEquals(32768, ((packet[offset + 5].toInt() and 0xFF) shl 8) or (packet[offset + 6].toInt() and 0xFF))
        // Meer dan twintig kanalen gaan niet in één pakket.
        val many = (1..25).map { HueChannelColor(it, 0.5, 0.5, 0.5) }
        assertEquals(52 + 20 * 7, HuePacket.build(configurationId, many, 0).size)
    }

    @Test
    fun vingerafdrukIsSha256InKleineLetters() {
        val der = byteArrayOf(1, 2, 3, 4)
        assertEquals("9f64a747e1b97f131fabb6b447296c9b6f0201e79fb3c5356e6c77e89b6a806a", HueBridgeClient.fingerprintOf(der))
    }

    @Test
    fun sensorenEnTijdschemaBepalenOfDeVerlichtingMeedoet() {
        val json = """
            {
              "1": {"type": "ZLLLightLevel", "state": {"dark": true}},
              "2": {"type": "ZLLLightLevel", "state": {"dark": true}},
              "3": {"type": "ZLLLightLevel", "state": {"dark": false}},
              "4": {"type": "Daylight", "state": {"daylight": false}},
              "5": {"type": "Daylight", "state": {"daylight": null}}
            }
        """.trimIndent()
        val readings = HueDarkness.readings(json)
        assertEquals(HueDarkSignal.Dark, readings.room) // meerderheid donker
        assertEquals(HueDarkSignal.Dark, readings.daylight)

        val empty = HueDarkness.readings("geen json")
        assertNull(empty.room)
        assertNull(empty.daylight)

        assertTrue(HueDarkness.isWithinSchedule(20 * 60, 19 * 60, 7 * 60))
        assertTrue(HueDarkness.isWithinSchedule(2 * 60, 19 * 60, 7 * 60))
        assertFalse(HueDarkness.isWithinSchedule(12 * 60, 19 * 60, 7 * 60))
        assertTrue(HueDarkness.isWithinSchedule(12 * 60, 12 * 60, 12 * 60))
        assertTrue(HueDarkness.isWithinSchedule(13 * 60, 12 * 60, 18 * 60))

        // Geen sensor: het tijdschema is het vangnet.
        assertTrue(HueDarkness.shouldRun(HueWhenMode.Dark, HueSensorReadings(), 20 * 60, 19 * 60, 7 * 60))
        assertFalse(HueDarkness.shouldRun(HueWhenMode.Dark, HueSensorReadings(), 12 * 60, 19 * 60, 7 * 60))
        // Gekozen sensor gaat voor de andere.
        val darkRoomLightDay = HueSensorReadings(room = HueDarkSignal.Dark, daylight = HueDarkSignal.Light)
        assertTrue(HueDarkness.shouldRun(HueWhenMode.RoomLight, darkRoomLightDay, 12 * 60, 19 * 60, 7 * 60))
        assertFalse(HueDarkness.shouldRun(HueWhenMode.Dark, darkRoomLightDay, 20 * 60, 19 * 60, 7 * 60))
        assertTrue(HueDarkness.shouldRun(HueWhenMode.Always, HueSensorReadings(), 12 * 60, 19 * 60, 7 * 60))
        assertTrue(HueDarkness.shouldRun(HueWhenMode.Schedule, darkRoomLightDay, 20 * 60, 19 * 60, 7 * 60))

        assertEquals("19:00", HueDarkness.timeText(19 * 60))
        assertEquals("23:59", HueDarkness.timeText(24 * 60 + 30))
        assertEquals(20 * 60 + 15, HueDarkness.stepHour(19 * 60 + 15))
        assertEquals(0, HueDarkness.stepHour(23 * 60))
        assertEquals(19 * 60 + 30, HueDarkness.stepQuarter(19 * 60 + 15))
        assertEquals(19 * 60, HueDarkness.stepQuarter(19 * 60 + 45))
    }

    @Test
    fun actieveSceneKiestDeMeesteLampen() {
        val scenes = listOf(
            HueActiveScene.Candidate("huis", "active", setOf("a", "b", "c", "d")),
            HueActiveScene.Candidate("kamer", "dynamic_palette", setOf("a", "b")),
            HueActiveScene.Candidate("uit", "inactive", setOf("a", "b", "c", "d")),
            HueActiveScene.Candidate("keuken", "static", setOf("c")),
        )
        assertEquals("kamer", HueActiveScene.pick(scenes, setOf("a", "b")))
        assertEquals("huis", HueActiveScene.pick(scenes, setOf("a", "c", "d")))
        assertNull(HueActiveScene.pick(scenes, emptySet()))
        assertNull(HueActiveScene.pick(scenes, setOf("z")))
        assertTrue(HueActiveScene.isActive("static"))
        assertFalse(HueActiveScene.isActive("inactive"))
        assertFalse(HueActiveScene.isActive(null))
    }

    @Test
    fun lampenAanBijOpenenEnUitBijSluiten() {
        assertTrue(HueLaunch.eligible(enabled = true, turnsOnAtLaunch = true, paired = true))
        assertFalse(HueLaunch.eligible(enabled = false, turnsOnAtLaunch = true, paired = true))
        assertFalse(HueLaunch.eligible(enabled = true, turnsOnAtLaunch = false, paired = true))
        assertFalse(HueLaunch.eligible(enabled = true, turnsOnAtLaunch = true, paired = false))
        assertTrue(HueLaunch.shouldSwitch(true, null, 0, 1000))
        assertFalse(HueLaunch.shouldSwitch(true, true, 1000, 2000))
        assertTrue(HueLaunch.shouldSwitch(false, true, 1000, 2000))
        assertTrue(HueLaunch.shouldSwitch(true, true, 1000, 1000 + HueLaunch.COALESCING_MILLIS))
        assertTrue(HueLaunch.shouldSwitch(true, true, 5000, 1000)) // klok terug: gewoon schakelen
    }

    @Test
    fun standTerugzettenEnGlijdenVanuitDeOudeStand() {
        val snapshot = HueSnapshot(
            bridgeId = "bridge",
            configurationId = "config",
            createdAt = 1L,
            lights = mapOf(
                "a" to HueLightState(true, 80.0, HueXY(0.6, 0.3), null),
                "b" to HueLightState(false, null, null, null),
                "c" to HueLightState(true, 50.0, null, 370),
            ),
        )
        val lights = listOf(
            HueLightRecord("a", "Lamp A", HueLightState(true, 80.0, HueXY(0.6, 0.3), null), true, true, null),
            HueLightRecord("b", "Lamp B", HueLightState(true, 100.0, null, null), false, false, null),
            HueLightRecord("c", "Lamp C", HueLightState(true, 50.0, null, 370), false, true, null),
            HueLightRecord("d", "Lamp D", HueLightState(true, 100.0, null, null), true, true, null),
        )
        val differ = snapshot.lightsThatDiffer(lights)
        assertEquals(listOf("b"), differ.map { it.id })
        // Een verschil van één procent is afronding van de bridge.
        val close = snapshot.lightsThatDiffer(listOf(lights[0].copy(state = lights[0].state.copy(brightness = 81.0))))
        assertTrue(close.isEmpty())

        val channels = listOf(
            HueEntertainmentChannel(1, 0.0, 0.0, 0.0, listOf("a")),
            HueEntertainmentChannel(2, 0.5, 0.0, 0.0, listOf("b")),
            HueEntertainmentChannel(3, 1.0, 0.0, 0.0, listOf("c")),
        )
        val seeds = snapshot.fadeSeeds(channels, 0.85)
        assertEquals(3, seeds.size)
        assertEquals(0.6, seeds[0].x)
        assertEquals(0.8, seeds[0].brightness, 1e-9) // 80% van 100, onder het plafond
        assertEquals(0.0, seeds[1].brightness, 1e-9) // uit
        assertEquals(HueColorMath.WHITE_POINT, HueXY(seeds[2].x, seeds[2].y)) // alleen kleurtemperatuur: wit
        assertEquals(0.5, seeds[2].brightness, 1e-9)
    }

    @Test
    fun startbeslissingEnZenderwissel() {
        assertEquals(HueStartupDecision.GiveUp, HueStartupDecision.afterTimeout(false, true, false))
        assertEquals(HueStartupDecision.UseFixedColors, HueStartupDecision.afterTimeout(true, true, false))
        assertEquals(HueStartupDecision.GiveUp, HueStartupDecision.afterTimeout(true, false, false))
        assertEquals(HueStartupDecision.GiveUp, HueStartupDecision.afterTimeout(true, true, true))

        val handoff = HueChannelHandoff()
        assertFalse(handoff.isActive(1000))
        assertFalse(handoff.isPending())
        handoff.begin(1000)
        assertTrue(handoff.isPending())
        assertTrue(handoff.isActive(1000))
        assertTrue(handoff.isActive(1000 + HueChannelHandoff.WINDOW_MILLIS))
        assertFalse(handoff.isActive(1000 + HueChannelHandoff.WINDOW_MILLIS + 1))
        assertTrue(handoff.isPending()) // nog steeds onopgelost
        handoff.cancel()
        assertFalse(handoff.isPending())
    }

    @Test
    fun profielPastBijDeJuisteWaarden() {
        assertEquals(HueAmbientProfile.Original, HueAmbientProfile.matching(0.85, 0.85, 10))
        assertEquals(HueAmbientProfile.Cinema, HueAmbientProfile.matching(0.7, 0.7, 8))
        assertNull(HueAmbientProfile.matching(0.85, 0.85, 11))
        assertEquals(HueLevel.High, HueLevel.nearest(0.9))
        assertEquals(HueLevel.Low, HueLevel.nearest(0.1))
        assertEquals(HueLevel.Extra, HueLevel.nearest(1.2))
        val settings = HueSettings().apply(HueAmbientProfile.Music)
        assertEquals(HueAmbientProfile.Music, settings.activeProfile)
        assertEquals(1.3, settings.intensity, 1e-9)
        assertEquals(1.0, settings.maxBrightness, 1e-9)
        assertEquals(16, settings.samplesPerSecond)
    }

    @Test
    fun testPatroonVanLinksNaarRechtsEnKleurWiel() {
        val channels = listOf(
            HueEntertainmentChannel(3, 0.9, 0.0, 0.0, listOf("c")),
            HueEntertainmentChannel(1, 0.1, 0.0, 0.0, listOf("a")),
            HueEntertainmentChannel(2, 0.9, 0.0, 0.0, listOf("b")),
        )
        val order = HueTestPattern.leftToRight(channels)
        assertEquals(listOf(1, 2, 3), order.map { it.id }) // gelijke positie: op nummer
        val colors = HueTestPattern.colors(channels, order[1], 1, 0.9)
        val lit = colors.first { it.channelId == 2 }
        val dark = colors.first { it.channelId == 1 }
        assertEquals(0.9, lit.brightness)
        assertEquals(0.01, dark.brightness)
        assertEquals(15, HueTestPattern.STEPS_PER_LAMP)
    }

    @Test
    fun openstaandeStandBewarenEnTeruglezen() {
        val snapshot = HueSnapshot(
            bridgeId = "b1",
            configurationId = "c1",
            createdAt = 1700000000000L,
            lights = mapOf(
                "l1" to HueLightState(true, 72.5, HueXY(0.55, 0.41), 250),
                "l2" to HueLightState(false, null, null, null),
            ),
            activeSceneId = "scene-1",
            activeSmartSceneId = "smart-1",
        )
        val decoded = HuePendingSession.decode(HuePendingSession.encode(snapshot))
        assertEquals(snapshot, decoded)
        val minimal = HueSnapshot("b1", "c1", 1L, mapOf("l1" to HueLightState(false, null, null, null)))
        assertEquals(minimal, HuePendingSession.decode(HuePendingSession.encode(minimal)))
    }

    // MARK: mDNS en Windows-beeldbron

    @Test
    fun mdnsVraagEnAntwoordLeverenBridgeOp() {
        val query = HueBridgeDiscovery.queryPacket("_hue._tcp.local")
        assertEquals(12 + 5 + 5 + 6 + 1 + 4, query.size)
        assertEquals("_hue", String(query, 13, 4, Charsets.UTF_8))
        assertEquals(0x0C, ((query[query.size - 4].toInt() and 0xFF) shl 8) or (query[query.size - 3].toInt() and 0xFF))

        val response = ByteArrayOutputStream()
        fun u16(v: Int) { response.write(v shr 8); response.write(v and 0xFF) }
        fun u32(v: Int) { u16(v shr 16); u16(v and 0xFFFF) }
        fun name(text: String) {
            for (label in text.split('.')) {
                val bytes = label.toByteArray(Charsets.UTF_8)
                response.write(bytes.size)
                response.write(bytes)
            }
            response.write(0)
        }
        fun record(n: String, type: Int, rdata: ByteArray) {
            name(n)
            u16(type)
            u16(1)
            u32(120)
            u16(rdata.size)
            response.write(rdata)
        }
        u16(0); u16(0x8400) // antwoord
        u16(0); u16(3); u16(0); u16(0) // 3 antwoorden
        val instance = "Hue Bridge 1234._hue._tcp.local"
        val target = "huehost.local"
        val ptrData = ByteArrayOutputStream().apply {
            for (label in instance.split('.')) {
                val bytes = label.toByteArray(Charsets.UTF_8)
                write(bytes.size)
                write(bytes)
            }
            write(0)
        }.toByteArray()
        record("_hue._tcp.local", 0x0C, ptrData)
        val srvData = ByteArrayOutputStream().apply {
            write(0); write(0) // prioriteit
            write(0); write(0) // gewicht
            write(1); write(0xBB) // poort 443
            for (label in target.split('.')) {
                val bytes = label.toByteArray(Charsets.UTF_8)
                write(bytes.size)
                write(bytes)
            }
            write(0)
        }.toByteArray()
        record(instance, 0x21, srvData)
        record(target, 0x01, byteArrayOf(192.toByte(), 168.toByte(), 1, 20))
        val found = HueBridgeDiscovery.parseResponse(response.toByteArray())
        assertEquals(listOf(HueFoundBridge("Hue Bridge 1234", "192.168.1.20")), found)
    }

    @Test
    fun rawBeeldVanMpvWordtEenKleinRasterZonderVolledigeKopie() {
        val width = 64
        val height = 36
        val stride = width * 4
        val bytes = ByteArray(stride * height)
        for (i in 0 until width * height) {
            // BGRA: blauw 0, groen 0, rood 255, alpha 255
            bytes[i * 4] = 0
            bytes[i * 4 + 1] = 0
            bytes[i * 4 + 2] = 255.toByte()
            bytes[i * 4 + 3] = 255.toByte()
        }
        val source = HueMpvFrameSource { "item-1" }
        source.onFrame(bytes, width, height, stride, "item-1")
        source.onFrame(bytes, width, height, stride, "item-1") // eerste frame zet alleen het item
        val grid = source.sample()
        assertNotNull(grid)
        assertEquals(HueFrameGrid.COLUMNS * HueFrameGrid.ROWS, grid.red.size)
        assertEquals(1.0, grid.red[0], 1e-9)
        assertEquals(0.0, grid.green[0], 1e-9)
        assertEquals(0.0, grid.blue[0], 1e-9)
        assertEquals(16, grid.columns)
        assertEquals(9, grid.rows)
        // Een sprong of een ander item: het bewaarde raster hoort bij het vorige beeld en wordt weggegooid.
        source.pictureDidJump()
        assertNull(source.sample())
        assertEquals(1L, source.jumpVersion)
        source.detach()
        assertNull(source.sample())
    }

    @Test
    fun legeClientZonderKoppelingWeigertMetLeesbareFout() {
        val error = HueBridgeException.notPaired()
        assertEquals(HueBridgeException.Kind.NotPaired, error.kind)
        assertEquals("De bridge is nog niet gekoppeld.", error.message)
        assertEquals(
            "Druk op de ronde knop op de Hue Bridge en probeer het daarna opnieuw.",
            HueBridgeException.linkButton().message,
        )
        assertEquals("De bridge antwoordde met fout 503.", HueBridgeException.http(503).message)
        val json = JSONObject().put("data", 1)
        assertEquals(1, json.getInt("data"))
    }

    private fun grid(cell: (Int, Int) -> Triple<Double, Double, Double>): HueFrameGrid {
        val g = HueFrameGrid(HueFrameGrid.COLUMNS, HueFrameGrid.ROWS)
        for (row in 0 until g.rows) {
            for (col in 0 until g.columns) {
                val (r, gr, b) = cell(col, row)
                g.set(col, row, r, gr, b)
            }
        }
        return g
    }
}
