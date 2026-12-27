package com.veyra.windows.data.lighting

import kotlin.math.min
import org.json.JSONObject

/**
 * De gegevensvormen van de rechtstreekse Philips Hue-koppeling (Apple: `Shared/Lighting/HueTypes.swift`,
 * Google TV: `lighting/HueTypes.kt`). Gewone waarden zonder gedrag, zodat de kleurberekening en de sessie te
 * controleren zijn zonder bridge, netwerk of speler.
 */

/** Zo vaak gaat er een stand naar de lampen (25 per seconde, zoals Apple sinds 10 december 2026): zachtere overgangen dan twintig. */
const val HUE_SEND_INTERVAL_MILLIS = 40L

/** Wat Veyra van de bridge nodig heeft om te mogen praten en streamen. Een andere vingerafdruk betekent een andere bridge en wordt geweigerd. */
data class HueBridgeCredentials(
    val host: String,
    val applicationKey: String,
    val clientKey: String,
    val bridgeId: String,
    val certificateFingerprint: String?,
)

data class HueXY(val x: Double, val y: Double)

/** De toestand van één lamp, zoals Veyra hem aantreft en later terugzet. */
data class HueLightState(
    val isOn: Boolean,
    val brightness: Double?,
    val xy: HueXY?,
    val mirek: Int?,
)

data class HueLightRecord(
    val id: String,
    val name: String,
    val state: HueLightState,
    val supportsColor: Boolean,
    val supportsColorTemperature: Boolean,
    val gradientPoints: Int?,
    val gamut: HueGamut? = null,
) {
    val isGradient: Boolean get() = (gradientPoints ?: 0) > 0
}

data class HueSceneRecord(val id: String, val name: String)

/** Eén kanaal van een entertainmentruimte; `id` is het nummer in het UDP-pakket, de positie bepaalt welk deel van het beeld erbij hoort. */
data class HueEntertainmentChannel(
    val id: Int,
    val x: Double,
    val y: Double,
    val z: Double,
    val lightIds: List<String>,
)

data class HueEntertainmentConfiguration(
    val id: String,
    val name: String,
    val status: String,
    val channels: List<HueEntertainmentChannel>,
) {
    val lightIds: List<String> get() = channels.flatMap { it.lightIds }.distinct()
}

/** Eén kleurwaarde voor één kanaal; helderheid 0...1, al begrensd door de ingestelde maximale helderheid. */
data class HueChannelColor(val channelId: Int, val x: Double, val y: Double, val brightness: Double)

/** Een rechthoek in het beeld in 0...1, onafhankelijk van de resolutie. */
data class HueZone(val minX: Double, val maxX: Double, val minY: Double, val maxY: Double) {
    fun clamped() = HueZone(
        minX.coerceIn(0.0, 0.98),
        maxX.coerceIn(0.02, 1.0),
        minY.coerceIn(0.0, 0.98),
        maxY.coerceIn(0.02, 1.0),
    )

    companion object {
        val FULL = HueZone(0.0, 1.0, 0.0, 1.0)
    }
}

/** Wat er vóór het overnemen stond. Eén keer per kijkbeurt vastgelegd, ook niet aangeraakt bij zappen of een volgende aflevering. */
data class HueSnapshot(
    val bridgeId: String,
    val configurationId: String,
    val createdAt: Long,
    val lights: Map<String, HueLightState>,
    /**
     * De Hue-scène die bij het starten actief was in deze lampen (bijvoorbeeld door een automatisering van de Hue-app);
     * bij het stoppen komt die terug, de lampwaarden zijn het vangnet.
     */
    val activeSceneId: String? = null,
    /**
     * De slimme scène (tijdgestuurde automatisering van de Hue-app, zoals natuurlijk licht) die bij het starten actief
     * was; bij "Hue-automatisering laten overnemen" wordt die na het kijken opnieuw geactiveerd (Apple: `activeSmartSceneID`).
     */
    val activeSmartSceneId: String? = null,
) {
    /**
     * Welke lampen staan na het herstel nog niet zoals ze stonden?
     *
     * Op 4 november 2026 bleven de lampen na het stoppen branden terwijl ze uit stonden. De bridge bouwt de
     * entertainmentruimte nog even af en kan een schrijfopdracht in die tijd naast zich neerleggen. Een herstel dat
     * niets terugleest merkt dat niet: het meldt succes en wist daarna de bewaarde stand, waarna er niets meer terug te
     * zetten is.
     *
     * Alleen wat je ziet telt: aan of uit, en de helderheid als de lamp aan staat. Kleurverschillen binnen de
     * afronding van de bridge zijn geen fout.
     */
    fun lightsThatDiffer(from: List<HueLightRecord>): List<HueLightRecord> = from.filter { light ->
        val wanted = lights[light.id] ?: return@filter false
        if (light.state.isOn != wanted.isOn) return@filter true
        if (!wanted.isOn) return@filter false
        val brightness = wanted.brightness ?: return@filter false
        val actual = light.state.brightness ?: return@filter true
        // De bridge werkt met hele procenten; een verschil van een punt is afronding.
        kotlin.math.abs(actual - brightness) > 1.5
    }
}

/** Waarom een lichtsessie eindigde: bepaalt of er hersteld wordt. */
enum class HueSessionEndReason { PlaybackStopped, TakenOver, BridgeUnreachable, StoppedByViewer }

/** Wat de lichtsessie doet als er na de wachttijd nog geen leesbaar beeld is. */
enum class HueStartupDecision {
    /** Er speelt nog niets; de lampen blijven met rust. */
    GiveUp,

    /** Er speelt wel iets, maar het beeld is niet te lezen: de vaste filmstand. */
    UseFixedColors,
    ;

    companion object {
        fun afterTimeout(isPlaying: Boolean, followsPicture: Boolean, alreadyUsingFixedColors: Boolean): HueStartupDecision {
            if (!isPlaying) return GiveUp
            // Wie de vaste stand al koos (of kreeg) hoeft niet nog eens terug te vallen.
            if (!followsPicture || alreadyUsingFixedColors) return GiveUp
            return UseFixedColors
        }
    }
}

/**
 * Een zenderwissel binnen dezelfde kijkbeurt is geen einde van het kijken (Apple: `HueChannelHandoff`). Zonder deze
 * overdracht zou de verlichting bij elke zap terugspringen en weer worden overgenomen, en zou Veyra's eigen kleur als
 * "oorspronkelijk" worden vastgelegd. De overdracht geldt kort; komt er geen nieuwe zender, dan eindigt de sessie.
 */
class HueChannelHandoff {
    private var startedAt: Long? = null

    fun begin(nowMillis: Long) { startedAt = nowMillis }

    fun isActive(nowMillis: Long): Boolean {
        val start = startedAt ?: return false
        val elapsed = nowMillis - start
        // Een klok die achteruit is gegaan telt niet als wissel.
        return elapsed >= 0 && elapsed <= WINDOW_MILLIS
    }

    /** Een wissel die begon en niet is opgelost, ook als het venster al verstreken is: de bewaker na het venster moet het kijken dan beëindigen. */
    fun isPending(): Boolean = startedAt != null

    fun cancel() { startedAt = null }

    companion object {
        const val WINDOW_MILLIS = 6_000L
        const val MARGIN_MILLIS = 750L
    }
}

/** Wat er bij pauzeren gebeurt (Apple: `HuePauseBehavior`). */
enum class HuePauseBehavior(val title: String) {
    Hold("Laten staan"),
    Dim("Langzaam dimmen"),
    Restore("Terug naar de oude verlichting"),
}

/** Wat er na het kijken gebeurt (Apple: `HueRestoreBehavior`). */
enum class HueRestoreBehavior(val title: String) {
    Previous("De oude verlichting terugzetten"),
    Scene("Een Hue-scène activeren"),
    Automation("Hue-automatisering laten overnemen"),
}

/** Vier niveaus voor intensiteit en maximale helderheid (Apple: `HueLevel`). "Extra hoog" versterkt de helderheid en de kleur. */
enum class HueLevel(val title: String, val value: Double) {
    Low("laag", 0.4),
    Medium("midden", 0.7),
    High("hoog", 1.0),
    Extra("extra hoog", HueColorMath.MAX_LEVEL),
    ;

    companion object {
        fun nearest(value: Double) = entries.minBy { kotlin.math.abs(it.value - value) }
    }
}

/**
 * Zes vaste standen voor de ambient-verlichting, als snelkeuze boven de losse regelaars (Apple: `HueAmbientProfile`).
 * Een profiel is niets anders dan een combinatie van intensiteit, maximale helderheid en tempo (beeldmetingen per
 * seconde): er komt geen nieuw algoritme en geen nieuwe instelling bij. Stelt de kijker daarna zelf iets bij, dan klopt
 * de combinatie niet meer en laat het profiel vanzelf los (`matching`).
 */
enum class HueAmbientProfile(
    val title: String,
    val detail: String,
    val intensity: Double,
    val maxBrightness: Double,
    val samplesPerSecond: Int,
) {
    /** Het beeld zoals het is: de standaardwaarden. */
    Original("Origineel", "Het beeld zoals het is", 0.85, 0.85, 10),

    /** Rustig en gedempt, voor een film in een donkere kamer. */
    Cinema("Cinema", "Rustig en gedempt", 0.7, 0.7, 8),

    /** Fel en snel, voor sport en actie. */
    Sports("Sport", "Fel en snel", 1.0, 1.0, 16),

    /** Sterke kleuren die snel meebewegen, voor concerten en muziekvideo's. */
    Music("Muziek", "Sterke kleuren die snel meebewegen", HueLevel.Extra.value, 1.0, 16),

    /** Zacht en laag, voor 's avonds laat. */
    Night("Nacht", "Zacht en laag", 0.4, 0.4, 6),

    /** Volle kleur en helderheid, de kamer gaat helemaal mee. */
    Immersive("Meeslepend", "Volle kleur en helderheid", HueLevel.Extra.value, 1.0, 14),
    ;

    companion object {
        /** Het profiel dat bij deze waarden hoort, of null als de kijker zelf iets bijstelde. */
        fun matching(intensity: Double, maxBrightness: Double, samplesPerSecond: Int): HueAmbientProfile? =
            entries.firstOrNull {
                kotlin.math.abs(it.intensity - intensity) < 0.005 &&
                    kotlin.math.abs(it.maxBrightness - maxBrightness) < 0.005 &&
                    it.samplesPerSecond == samplesPerSecond
            }
    }
}

/** Welke scène was actief toen Veyra begon? Los van het netwerk zodat het te controleren is (Apple: `HueActiveScene`). */
object HueActiveScene {
    data class Candidate(val id: String, val active: String?, val lightIds: Set<String>)

    fun isActive(status: String?) = status != null && status != "inactive"

    /** De actieve scène die de meeste van deze lampen aanstuurt; bij gelijk aantal wint de scène die alleen deze lampen raakt, daarna de id. */
    fun pick(scenes: List<Candidate>, lights: Set<String>): String? {
        if (lights.isEmpty()) return null
        return scenes.filter { isActive(it.active) }
            .map { it to it.lightIds.intersect(lights).size }
            .filter { it.second > 0 }
            .minWithOrNull(
                compareBy<Pair<Candidate, Int>>(
                    { -it.second },
                    { it.first.lightIds.size - it.second },
                    { it.first.id },
                ),
            )
            ?.first?.id
    }
}

/** De oude stand per kanaal als kleur, om vanaf te beginnen met glijden; uit begint op nul, een lamp zonder kleur op wit (Apple: `fadeSeeds`). */
fun HueSnapshot.fadeSeeds(channels: List<HueEntertainmentChannel>, maxBrightness: Double): List<HueChannelColor> =
    channels.mapNotNull { channel ->
        val state = channel.lightIds.firstNotNullOfOrNull { lights[it] } ?: return@mapNotNull null
        val xy = state.xy ?: HueColorMath.WHITE_POINT
        val level = if (state.isOn) ((state.brightness ?: 100.0) / 100).coerceIn(0.0, 1.0) else 0.0
        HueChannelColor(channel.id, xy.x, xy.y, min(level, maxBrightness))
    }

/** Welk patroon de test naar de lampen stuurt (Apple: `HueTestPattern`). */
enum class HueTestPattern {
    /** Rustige kleurwisseling voor alle lampen: werkt de keten? */
    ColorWheel,

    /** Eén lamp tegelijk, van links naar rechts: staan de posities goed? */
    LampByLamp,
    ;

    companion object {
        /** Hoeveel stappen van 0,2 seconde elke lamp licht geeft (drie seconden). */
        const val STEPS_PER_LAMP = 15

        /** De kanalen van links naar rechts, zoals de Hue-app ze plaatst. Gelijke positie: op nummer. */
        fun leftToRight(channels: List<HueEntertainmentChannel>): List<HueEntertainmentChannel> =
            channels.sortedWith(compareBy({ it.x }, { it.id }))

        /** Een herkenbare kleur per lamp, zodat je ze kunt tellen: rood, groen, blauw, geel, magenta, cyaan. */
        private val PALETTE = listOf(
            HueXY(0.675, 0.322), HueXY(0.30, 0.60), HueXY(0.17, 0.05),
            HueXY(0.44, 0.52), HueXY(0.38, 0.16), HueXY(0.17, 0.34),
        )

        /** Alleen de gekozen lamp brandt; de rest is zo goed als uit (niet helemaal, de stream blijft in leven). */
        fun colors(
            channels: List<HueEntertainmentChannel>,
            lit: HueEntertainmentChannel,
            lampNumber: Int,
            brightness: Double,
        ): List<HueChannelColor> {
            val xy = PALETTE[lampNumber % PALETTE.size]
            return channels.map { c -> HueChannelColor(c.id, xy.x, xy.y, if (c.id == lit.id) brightness else 0.01) }
        }
    }
}

/** Wanneer de verlichting meedoet (Apple: `HueWhenMode`): altijd, als het donker is (daglichtsensor van de bridge), op de lichtsterkte in de kamer of op een tijdschema. */
enum class HueWhenMode(val title: String) {
    Always("Altijd"),
    Dark("Als het donker is"),
    RoomLight("Lichtsensor in de kamer"),
    Schedule("Volgens een tijdschema"),
}

/** Wat de bridge zegt over het licht: donker of licht. */
enum class HueDarkSignal { Dark, Light }

/** Wat de sensoren van de bridge nu melden; elk deel is null als de bridge die sensor niet heeft. */
data class HueSensorReadings(val room: HueDarkSignal? = null, val daylight: HueDarkSignal? = null)

/** De beslissing "doet de verlichting nu mee?", los van het netwerk (Apple: `HueDarkness`). */
object HueDarkness {
    /** Standaard tijdschema: van 19:00 tot 07:00, in minuten sinds middernacht. */
    const val DEFAULT_SCHEDULE_START = 19 * 60
    const val DEFAULT_SCHEDULE_END = 7 * 60

    /** Leest het antwoord van de sensoren van de bridge. Bij meer lichtsensors beslist de meerderheid (gelijk: donker). */
    fun readings(json: String): HueSensorReadings {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return HueSensorReadings()
        var darkVotes = 0
        var lightVotes = 0
        var daylight: Boolean? = null
        for (key in root.keys()) {
            val sensor = root.optJSONObject(key) ?: continue
            val state = sensor.optJSONObject("state") ?: continue
            when (sensor.optString("type")) {
                "ZLLLightLevel" -> if (state.has("dark") && !state.isNull("dark")) {
                    if (state.optBoolean("dark")) darkVotes++ else lightVotes++
                }
                "Daylight" -> if (state.has("daylight") && !state.isNull("daylight")) daylight = state.optBoolean("daylight")
            }
        }
        val room = if (darkVotes + lightVotes > 0) (if (darkVotes >= lightVotes) HueDarkSignal.Dark else HueDarkSignal.Light) else null
        val day = daylight?.let { if (it) HueDarkSignal.Light else HueDarkSignal.Dark }
        return HueSensorReadings(room, day)
    }

    /** Valt dit moment binnen het schema? Een schema dat over middernacht loopt (19:00-07:00) telt. */
    fun isWithinSchedule(minuteOfDay: Int, start: Int, end: Int): Boolean {
        if (start == end) return true
        return if (start < end) minuteOfDay >= start && minuteOfDay < end else minuteOfDay >= start || minuteOfDay < end
    }

    /** De gekozen sensor gaat voor, de andere sensor is het eerste vangnet en het tijdschema het laatste. */
    fun shouldRun(mode: HueWhenMode, readings: HueSensorReadings, minuteOfDay: Int, scheduleStart: Int, scheduleEnd: Int): Boolean {
        val schedule = isWithinSchedule(minuteOfDay, start = scheduleStart, end = scheduleEnd)
        return when (mode) {
            HueWhenMode.Always -> true
            HueWhenMode.Dark -> (readings.daylight ?: readings.room)?.let { it == HueDarkSignal.Dark } ?: schedule
            HueWhenMode.RoomLight -> (readings.room ?: readings.daylight)?.let { it == HueDarkSignal.Dark } ?: schedule
            HueWhenMode.Schedule -> schedule
        }
    }

    /** Een uur verder, rond om middernacht; de minuten blijven. */
    fun stepHour(minutes: Int): Int {
        val m = minutes.coerceIn(0, 24 * 60 - 1)
        return ((m / 60 + 1) % 24) * 60 + m % 60
    }

    /** Een kwartier verder binnen hetzelfde uur (00, 15, 30, 45); het uur blijft. */
    fun stepQuarter(minutes: Int): Int {
        val m = minutes.coerceIn(0, 24 * 60 - 1)
        return m / 60 * 60 + (m % 60 / 15 * 15 + 15) % 60
    }

    /** "19:00" uit minuten sinds middernacht. */
    fun timeText(minutes: Int): String {
        val m = minutes.coerceIn(0, 24 * 60 - 1)
        return "%02d:%02d".format(m / 60, m % 60)
    }
}
