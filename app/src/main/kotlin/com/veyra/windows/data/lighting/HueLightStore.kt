package com.veyra.windows.data.lighting

import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.credential.SecretKeys
import com.veyra.windows.data.credential.SecretVault
import com.veyra.windows.data.credential.SecretVaults
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** De instellingen van de verlichting (Apple: de `@Published`-velden van `HueLightStore`, Google TV: `lighting/HueLightStore.kt`). */
data class HueSettings(
    val isEnabled: Boolean = false,
    /** Zet de lampen van de gekozen ruimte aan zodra de app opent, en uit als hij sluit. Standaard uit. */
    val turnsOnAtLaunch: Boolean = false,
    val configurationId: String? = null,
    val followsPicture: Boolean = true,
    /** 0...1,3: hoe sterk de kleuren van het beeld worden overgenomen; boven 1 versterkt "extra hoog". */
    val intensity: Double = 0.85,
    /** 0...1,3: bovengrens, ook bij een fel beeld; boven 1 versterkt "extra hoog" de helderheid. */
    val maxBrightness: Double = 0.85,
    val pauseBehavior: HuePauseBehavior = HuePauseBehavior.Dim,
    val restoreBehavior: HueRestoreBehavior = HueRestoreBehavior.Previous,
    val restoreSceneId: String? = null,
    /** Beeldbemonsteringen per seconde (2...30). */
    val samplesPerSecond: Int = 10,
    /** Wanneer de verlichting meedoet; standaard altijd, zoals voor deze instelling bestond. */
    val whenMode: HueWhenMode = HueWhenMode.Always,
    /** Tijdschema in minuten sinds middernacht, voor "volgens een tijdschema" en als vangnet. */
    val scheduleStart: Int = HueDarkness.DEFAULT_SCHEDULE_START,
    val scheduleEnd: Int = HueDarkness.DEFAULT_SCHEDULE_END,
    /** De gezondheidswaarschuwing is één keer getoond, vóór het eerste gebruik. */
    val hasShownHealthNotice: Boolean = false,
)

/** Het profiel dat bij de huidige instellingen past, of null als er iets handmatig is bijgesteld (Apple: `HueLightStore.activeProfile`). */
val HueSettings.activeProfile: HueAmbientProfile?
    get() = HueAmbientProfile.matching(intensity, maxBrightness, samplesPerSecond)

/** Zet intensiteit, maximale helderheid en tempo in een keer op de waarden van het profiel (Apple: `HueLightStore.apply`). */
fun HueSettings.apply(profile: HueAmbientProfile): HueSettings =
    copy(intensity = profile.intensity, maxBrightness = profile.maxBrightness, samplesPerSecond = profile.samplesPerSecond)

/**
 * Waar de koppeling en de instellingen bewaard blijven (Apple: `HueLightStore`, Google TV: `lighting/HueLightStore.kt`).
 * De sleutels van de bridge staan in de Windows Credential Manager (`SecretKeys.HUE_CREDENTIALS`) en komen niet in
 * `hue.json` of een back-up: elke bridge hoort bij het netwerk van deze pc. De instellingen zelf zijn gewone JSON.
 */
object HueLightStore {
    private val credentialsFlow = MutableStateFlow<HueBridgeCredentials?>(null)
    private val configurationsFlow = MutableStateFlow<List<HueEntertainmentConfiguration>>(emptyList())
    private val lightsFlow = MutableStateFlow<List<HueLightRecord>>(emptyList())
    private val scenesFlow = MutableStateFlow<List<HueSceneRecord>>(emptyList())
    private val busyFlow = MutableStateFlow(false)
    private val errorFlow = MutableStateFlow<String?>(null)
    private val settingsFlow = MutableStateFlow(HueSettings())

    val credentials: StateFlow<HueBridgeCredentials?> get() = credentialsFlow
    val configurations: StateFlow<List<HueEntertainmentConfiguration>> get() = configurationsFlow
    val lights: StateFlow<List<HueLightRecord>> get() = lightsFlow
    val scenes: StateFlow<List<HueSceneRecord>> get() = scenesFlow
    val isBusy: StateFlow<Boolean> get() = busyFlow
    val lastError: StateFlow<String?> get() = errorFlow
    val settings: StateFlow<HueSettings> get() = settingsFlow
    val isPaired: Boolean get() = credentialsFlow.value != null

    val discovery: HueBridgeDiscovery by lazy { HueBridgeDiscovery() }

    @Volatile
    private var dataDir: Path? = null

    @Volatile
    private var vault: SecretVault? = null

    @Volatile
    private var client: HueBridgeClient? = null

    @Volatile
    private var initialized = false

    fun init(
        directory: Path = AppPaths.dataDir(),
        secretVault: SecretVault = SecretVaults.platform(directory),
    ) {
        if (initialized) return
        initialized = true
        dataDir = directory
        vault = secretVault
        reload()
        loadCredentials()
    }

    private fun settingsFile(): Path? = dataDir?.resolve("hue.json")

    private fun reload() {
        val file = settingsFile() ?: return
        val raw = runCatching { if (Files.exists(file)) Files.readString(file) else null }.getOrNull() ?: return
        val p = runCatching { JSONObject(raw) }.getOrNull() ?: return
        val d = HueSettings()
        fun enumOr(name: String, fallback: HuePauseBehavior) = HuePauseBehavior.entries.firstOrNull { it.name == p.optString(name, null) } ?: fallback
        settingsFlow.value = HueSettings(
            isEnabled = p.optBoolean("enabled", d.isEnabled),
            turnsOnAtLaunch = p.optBoolean("turnsOnAtLaunch", d.turnsOnAtLaunch),
            configurationId = p.optString("configurationId", "").ifEmpty { null },
            followsPicture = p.optBoolean("followsPicture", d.followsPicture),
            intensity = p.optDouble("intensity", d.intensity).takeIf { !it.isNaN() } ?: d.intensity,
            maxBrightness = p.optDouble("maxBrightness", d.maxBrightness).takeIf { !it.isNaN() } ?: d.maxBrightness,
            pauseBehavior = enumOr("pauseBehavior", d.pauseBehavior),
            restoreBehavior = HueRestoreBehavior.entries.firstOrNull { it.name == p.optString("restoreBehavior", null) } ?: d.restoreBehavior,
            restoreSceneId = p.optString("restoreSceneId", "").ifEmpty { null },
            samplesPerSecond = p.optInt("samplesPerSecond", d.samplesPerSecond).coerceIn(2, 30),
            whenMode = HueWhenMode.entries.firstOrNull { it.name == p.optString("whenMode", null) } ?: d.whenMode,
            scheduleStart = p.optInt("scheduleStart", d.scheduleStart).coerceIn(0, 24 * 60 - 1),
            scheduleEnd = p.optInt("scheduleEnd", d.scheduleEnd).coerceIn(0, 24 * 60 - 1),
            hasShownHealthNotice = p.optBoolean("healthNotice", false),
        )
    }

    fun update(change: (HueSettings) -> HueSettings) {
        settingsFlow.update(change)
        val s = settingsFlow.value
        val file = settingsFile() ?: return
        val json = JSONObject()
            .put("enabled", s.isEnabled)
            .put("turnsOnAtLaunch", s.turnsOnAtLaunch)
            .put("configurationId", s.configurationId ?: "")
            .put("followsPicture", s.followsPicture)
            .put("intensity", s.intensity)
            .put("maxBrightness", s.maxBrightness)
            .put("pauseBehavior", s.pauseBehavior.name)
            .put("restoreBehavior", s.restoreBehavior.name)
            .put("restoreSceneId", s.restoreSceneId ?: "")
            .put("samplesPerSecond", s.samplesPerSecond.coerceIn(2, 30))
            .put("whenMode", s.whenMode.name)
            .put("scheduleStart", s.scheduleStart)
            .put("scheduleEnd", s.scheduleEnd)
            .put("healthNotice", s.hasShownHealthNotice)
        runCatching {
            val temp = file.resolveSibling("hue.json.tmp")
            Files.writeString(temp, json.toString(2))
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** Het werk van openen en sluiten overleeft het venster: de app moet de bridge nog kunnen bereiken bij het sluiten. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastSwitchOn: Boolean? = null

    @Volatile
    private var lastSwitchAt: Long = Long.MIN_VALUE / 2

    /** Zet bij het openen van de app de lampen van de gekozen ruimte aan, zoals ze in Hue staan ingesteld (Apple: `lightUpAtLaunch`). */
    fun lightUpAtLaunchAsync() { appScope.launch { lightUpAtLaunch() } }

    suspend fun lightUpAtLaunch() {
        val s = settingsFlow.value
        if (!HueLaunch.eligible(s.isEnabled, s.turnsOnAtLaunch, isPaired)) return
        if (configurationsFlow.value.isEmpty()) runCatching { refresh() }
        val c = makeClient() ?: return
        val configuration = selectedConfiguration ?: return
        switchSelectedLights(true, c, configuration)
    }

    /** En weer uit als de app sluit. Hoort bij dezelfde keuze (Apple: `lightsOffAtClose`). */
    fun lightsOffAtCloseAsync() { appScope.launch { lightsOffAtClose() } }

    suspend fun lightsOffAtClose() {
        val s = settingsFlow.value
        if (!HueLaunch.eligible(s.isEnabled, s.turnsOnAtLaunch, isPaired)) return
        val c = makeClient() ?: return
        val configuration = selectedConfiguration ?: return
        // De lopende sessie stopt zonder de oude stand terug te zetten: bij het sluiten is er maar even tijd, en de
        // lampen gaan meteen daarna uit.
        HueLightSession.closesLights = true
        try {
            if (HueLightSession.phase.value != HueLightSession.Phase.Idle) runCatching { HueLightSession.end(HueSessionEndReason.PlaybackStopped) }
            runCatching { c.waitUntilEntertainmentEnds(configuration.id, 3_000) }
        } finally {
            HueLightSession.closesLights = false
        }
        switchSelectedLights(false, c, configuration)
    }

    private suspend fun switchSelectedLights(on: Boolean, client: HueBridgeClient, configuration: HueEntertainmentConfiguration) {
        val now = System.nanoTime() / 1_000_000L
        val go = synchronized(this) {
            if (!HueLaunch.shouldSwitch(on, lastSwitchOn, lastSwitchAt, now)) false
            else {
                lastSwitchOn = on
                lastSwitchAt = now
                true
            }
        }
        if (!go) return
        val lights = configuration.lightIds
        var firstError: Exception? = null
        // Aanzetten laat kleur en helderheid aan Hue: loopt er een automatisering voor deze lampen, dan kiest die de
        // stand van dit moment; anders houdt elke lamp zijn laatste kleur en helderheid.
        if (on) {
            val smart = runCatching { client.activeSmartSceneId(lights.toSet()) }.getOrNull()
            if (smart != null) runCatching { client.recallSmartScene(smart) }
        }
        for (light in lights) {
            try {
                client.setLight(light, on)
            } catch (e: Exception) {
                if (firstError == null) firstError = e
            }
        }
        if (firstError != null) {
            lastSwitchOn = null
            lastSwitchAt = Long.MIN_VALUE / 2
        }
    }

    // MARK: Koppelen

    /** Koppelt met een gevonden of ingevulde bridge. De gebruiker moet op de knop drukken. */
    suspend fun pair(host: String) {
        busyFlow.value = true
        errorFlow.value = null
        try {
            val first = HueBridgeClient(host)
            val (applicationKey, clientKey) = first.pair()
            val fingerprint = first.fingerprint
            val pinned = HueBridgeClient(host, applicationKey, fingerprint)
            val id = pinned.bridgeId(applicationKey)
            val stored = HueBridgeCredentials(host, applicationKey, clientKey, id, fingerprint)
            save(stored)
            credentialsFlow.value = stored
            client = pinned
            refresh()
        } catch (e: Exception) {
            errorFlow.value = e.message ?: e.javaClass.simpleName
        } finally {
            busyFlow.value = false
        }
    }

    fun unpair() {
        runCatching { vault?.delete(SecretKeys.HUE_CREDENTIALS) }
        credentialsFlow.value = null
        client = null
        configurationsFlow.value = emptyList()
        lightsFlow.value = emptyList()
        scenesFlow.value = emptyList()
        HuePendingSession.clear()
    }

    private fun save(c: HueBridgeCredentials) {
        val json = JSONObject()
            .put("host", c.host)
            .put("applicationKey", c.applicationKey)
            .put("clientKey", c.clientKey)
            .put("bridgeId", c.bridgeId)
            .put("fingerprint", c.certificateFingerprint ?: JSONObject.NULL)
        // Lukt het bewaren niet, dan blijft er niets half achter: de koppeling mislukt zichtbaar.
        val v = vault ?: throw HueBridgeException.transport("De sleutel kon niet worden bewaard.")
        runCatching { v.put(SecretKeys.HUE_CREDENTIALS, json.toString()) }
            .getOrElse { throw HueBridgeException.transport("De sleutel kon niet worden bewaard.") }
    }

    private fun loadCredentials() {
        val raw = vault?.get(SecretKeys.HUE_CREDENTIALS) ?: return
        val c = runCatching {
            val o = JSONObject(raw)
            HueBridgeCredentials(
                o.getString("host"),
                o.getString("applicationKey"),
                o.getString("clientKey"),
                o.getString("bridgeId"),
                o.optString("fingerprint").ifEmpty { null },
            )
        }.getOrNull() ?: return
        credentialsFlow.value = c
        client = HueBridgeClient(c.host, c.applicationKey, c.certificateFingerprint)
    }

    // MARK: Verversen

    suspend fun refresh() {
        val c = client ?: return
        if (credentialsFlow.value == null) return
        busyFlow.value = true
        errorFlow.value = null
        try {
            lightsFlow.value = c.lights()
            configurationsFlow.value = c.entertainmentConfigurations()
            scenesFlow.value = c.scenes()
            val id = settingsFlow.value.configurationId
            if (id != null && configurationsFlow.value.none { it.id == id }) update { it.copy(configurationId = null) }
        } catch (e: Exception) {
            errorFlow.value = e.message ?: e.javaClass.simpleName
        } finally {
            busyFlow.value = false
        }
    }

    /** De gekozen entertainmentruimte, of de eerste die er is. */
    val selectedConfiguration: HueEntertainmentConfiguration?
        get() = configurationsFlow.value.let { all -> all.firstOrNull { it.id == settingsFlow.value.configurationId } ?: all.firstOrNull() }

    val selectedRestoreScene: HueSceneRecord?
        get() = settingsFlow.value.restoreSceneId?.let { id -> scenesFlow.value.firstOrNull { it.id == id } }

    /** Een client met app-sleutel, voor de sessie. */
    fun makeClient(): HueBridgeClient? = client

    fun reportError(message: String?) { errorFlow.value = message }

    internal fun pendingFile(): Path? = dataDir?.resolve("hue-pending-session.json")
}

/**
 * Een sessie die niet netjes is afgesloten (crash, geforceerd stoppen, stroom eraf) laat een spoor achter. Bij de
 * volgende start kan de gebruiker de oude toestand alsnog terugzetten; automatisch herstellen doen we niet, want de
 * kamer kan intussen anders zijn (Apple: `HuePendingSession`).
 */
object HuePendingSession {
    fun save(snapshot: HueSnapshot) {
        val file = HueLightStore.pendingFile() ?: return
        runCatching {
            val temp = file.resolveSibling("hue-pending-session.json.tmp")
            Files.writeString(temp, encode(snapshot))
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    fun load(): HueSnapshot? {
        val file = HueLightStore.pendingFile() ?: return null
        return runCatching { decode(Files.readString(file)) }.getOrNull()
    }

    fun clear() { runCatching { HueLightStore.pendingFile()?.let { Files.deleteIfExists(it) } } }

    fun encode(s: HueSnapshot): String {
        val lights = JSONObject()
        for ((id, st) in s.lights) {
            lights.put(
                id,
                JSONObject().put("on", st.isOn).apply {
                    st.brightness?.let { put("brightness", it) }
                    st.xy?.let { put("x", it.x); put("y", it.y) }
                    st.mirek?.let { put("mirek", it) }
                },
            )
        }
        return JSONObject()
            .put("bridgeId", s.bridgeId)
            .put("configurationId", s.configurationId)
            .put("createdAt", s.createdAt)
            .put("lights", lights)
            .apply {
                s.activeSceneId?.let { put("activeSceneId", it) }
                s.activeSmartSceneId?.let { put("activeSmartSceneId", it) }
            }
            .toString()
    }

    fun decode(raw: String): HueSnapshot {
        val o = JSONObject(raw)
        val l = o.getJSONObject("lights")
        return HueSnapshot(
            o.getString("bridgeId"),
            o.getString("configurationId"),
            o.getLong("createdAt"),
            l.keys().asSequence().associateWith { id ->
                val s = l.getJSONObject(id)
                HueLightState(
                    s.getBoolean("on"),
                    if (s.has("brightness")) s.getDouble("brightness") else null,
                    if (s.has("x") && s.has("y")) HueXY(s.getDouble("x"), s.getDouble("y")) else null,
                    if (s.has("mirek")) s.getInt("mirek") else null,
                )
            },
            o.optString("activeSceneId").ifEmpty { null },
            o.optString("activeSmartSceneId").ifEmpty { null },
        )
    }
}
