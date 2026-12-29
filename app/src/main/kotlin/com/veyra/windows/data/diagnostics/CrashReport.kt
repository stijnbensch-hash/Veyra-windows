package com.veyra.windows.data.diagnostics

import com.veyra.windows.data.AppInfo
import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.kronix.KronixConfiguration
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

// Port van Apple's `VeyraCrashCapture` + `VeyraCrashUpload` (W872) en de regel in het logboek
// (`3cff81ea`, W1499/W1500): de Windows-app bewaart wat de JVM vertelt als de app omvalt en
// stuurt dat bij de volgende start door naar het open crashkanaal van Kronix, onder dezelfde
// opt-in als de technische metingen. Alleen uitzondering, stapel, versie en besturingssysteem,
// nooit een titel, adres of token.

/** Eén frame zoals het crashkanaal van Kronix het leest (`appCrashFrame` in de hub). */
@Serializable
data class CrashFrame(
    val image: String,
    val symbol: String,
    val file: String? = null,
    val line: Int? = null,
)

/** Eén bewaard crashrapport op deze pc (Apple: `VeyraCrashRecord`). */
@Serializable
data class CrashRecord(
    val id: String,
    val receivedAt: Long,
    val exceptionType: String,
    val terminationReason: String,
    val signal: String,
    val appVersion: String,
    val osVersion: String,
    val deviceModel: String,
    val stack: List<String>,
    val frames: List<CrashFrame> = emptyList(),
    val text: String,
)

object CrashReportPolicy {
    const val maximumReports = 5
    const val maximumBytes = 128 * 1024
    const val maximumFrames = 60
    const val maxUploadFrames = 32
    const val maxFieldCharacters = 400
    const val maxReportsPerRound = 5
    const val openPath = "v1/ai/app/crash/open"
    /** De hub kent deze woorden; `windows` valt onder de Windows-telling. */
    val platforms = setOf("ios", "ipados", "macos", "tvos", "android", "androidtv", "googletv", "tizen", "samsung", "windows", "win")

    /** De versie met de build tussen haakjes, zoals de hub `BuildOf` leest. */
    fun version(marketing: String, build: String?): String {
        val short = marketing.trim().take(40)
        val number = build?.trim().orEmpty().take(20)
        return when {
            short.isNotEmpty() && number.isNotEmpty() -> "$short ($number)"
            short.isNotEmpty() -> short
            number.isNotEmpty() -> "($number)"
            else -> "onbekend"
        }
    }

    /** Eén tekstveld binnen de grens van de hub: regeleinden worden spaties, de rest wordt gekapt. */
    fun field(raw: String): String = raw
        .replace("\r\n", " ")
        .replace('\n', ' ')
        .replace('\r', ' ')
        .trim()
        .take(maxFieldCharacters)

    /**
     * Het tekstformaat van een klassiek crashrapport (Apple: `VeyraCrashRecordLogic.text`): de
     * eerste regels noemen wat er misging en daaronder staan de frames.
     */
    fun text(
        exceptionType: String,
        terminationReason: String,
        signal: String,
        appVersion: String,
        osVersion: String,
        deviceModel: String,
        stack: List<String>,
    ): String {
        val lines = ArrayList<String>()
        if (deviceModel.isNotEmpty()) lines.add("Hardware Model:      $deviceModel")
        if (appVersion.isNotEmpty()) lines.add("Version:             $appVersion")
        if (osVersion.isNotEmpty()) lines.add("OS Version:          $osVersion")
        lines.add("Exception Type:      ${exceptionType.ifEmpty { "onbekend" }}")
        if (terminationReason.isNotEmpty()) lines.add("Termination Reason:  ${terminationReason.lineSequence().firstOrNull()?.take(240).orEmpty()}")
        if (signal.isNotEmpty()) lines.add("Signal:              $signal")
        lines.add("")
        lines.add("Thread 0 Crashed:")
        if (stack.isEmpty()) {
            lines.add("0   onbekend   geen stapel ontvangen")
            return lines.joinToString("\n")
        }
        stack.take(maximumFrames).forEachIndexed { index, frame -> lines.add("$index   $frame") }
        var report = lines.joinToString("\n")
        if (report.toByteArray(Charsets.UTF_8).size > maximumBytes) {
            val half = stack.take(maximumFrames / 2)
            report = text(exceptionType, terminationReason, signal, appVersion, osVersion, deviceModel, half)
        }
        return report
    }

    /** Zet een uitzondering om in één bewaard rapport. */
    fun record(
        throwable: Throwable,
        appVersion: String,
        osVersion: String,
        deviceModel: String,
        now: Long = System.currentTimeMillis(),
        id: String = UUID.randomUUID().toString(),
    ): CrashRecord {
        val stackTrace = throwable.stackTrace.take(maximumFrames)
        val stack = stackTrace.mapIndexed { index, frame ->
            val file = frame.fileName?.let { "$it:${frame.lineNumber}" } ?: "onbekend"
            "$index   ${frame.className}.${frame.methodName}($file)"
        }
        val frames = stackTrace.map { frame ->
            val app = frame.className.startsWith("com.veyra")
            CrashFrame(
                image = if (app) "Veyra" else "JVM",
                symbol = "${frame.className}.${frame.methodName}",
                file = frame.fileName,
                line = frame.lineNumber.takeIf { it > 0 },
            )
        }
        val reason = buildString {
            append(throwable.javaClass.name)
            throwable.message?.takeIf { it.isNotBlank() }?.let { append(": ").append(it) }
        }
        return CrashRecord(
            id = id,
            receivedAt = now,
            exceptionType = throwable.javaClass.name,
            terminationReason = reason,
            signal = "",
            appVersion = appVersion,
            osVersion = osVersion,
            deviceModel = deviceModel,
            stack = stack,
            frames = frames,
            text = text(
                exceptionType = throwable.javaClass.name,
                terminationReason = reason,
                signal = "",
                appVersion = appVersion,
                osVersion = osVersion,
                deviceModel = deviceModel,
                stack = stack,
            ),
        )
    }
}

/** Bewaart de laatste crashrapporten in `crashes.json`, naast de andere appgegevens. */
class CrashReportStore(
    val path: Path = AppPaths.dataDir().resolve("crashes.json"),
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val lock = Any()

    val sentPath: Path get() = path.resolveSibling("crashes-upload.json")

    private fun read(): List<CrashRecord> = runCatching {
        if (!Files.exists(path)) emptyList()
        else json.decodeFromString<List<CrashRecord>>(Files.readString(path))
    }.getOrDefault(emptyList()).sortedByDescending { it.receivedAt }

    private fun write(values: List<CrashRecord>) {
        runCatching {
            Files.createDirectories(path.parent)
            val temp = path.resolveSibling("${path.fileName}.tmp")
            Files.writeString(temp, json.encodeToString(values.take(CrashReportPolicy.maximumReports)))
            runCatching { Files.move(temp, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING) }
                .getOrElse {
                    Files.deleteIfExists(temp)
                    Files.writeString(path, json.encodeToString(values.take(CrashReportPolicy.maximumReports)))
                }
        }
    }

    fun reports(): List<CrashRecord> = synchronized(lock) { read() }

    fun latestText(): String? = reports().firstOrNull()?.text

    fun add(record: CrashRecord): Boolean = synchronized(lock) {
        val values = read()
        if (values.any { it.text == record.text }) return false
        write((listOf(record) + values).take(CrashReportPolicy.maximumReports))
        true
    }

    fun removeAll() = synchronized(lock) {
        runCatching { Files.deleteIfExists(path) }
        Unit
    }
}

/** Pure regels van het crashkanaal (Apple: `VeyraCrashUploadLogic`). */
object CrashUploadLogic {
    enum class Outcome { Accepted, Rejected, Malformed, Unsupported, Unauthorized, Unavailable, RetryAfter }

    fun platform(raw: String): String? = raw.trim().lowercase().takeIf { it in CrashReportPolicy.platforms }

    fun frame(frame: CrashFrame): JSONObject? {
        val image = CrashReportPolicy.field(frame.image)
        val symbol = CrashReportPolicy.field(frame.symbol)
        if (image.isEmpty() && symbol.isEmpty()) return null
        val objectValue = JSONObject()
        if (image.isNotEmpty()) objectValue.put("image", image)
        if (symbol.isNotEmpty()) objectValue.put("symbol", symbol)
        frame.file?.let { CrashReportPolicy.field(it) }?.takeIf { it.isNotEmpty() }?.let { objectValue.put("file", it) }
        frame.line?.takeIf { it > 0 }?.let { objectValue.put("line", it) }
        return objectValue
    }

    /** Het lichaam van één crashmelding, of null als er niets te sturen valt. */
    fun body(record: CrashRecord, platformWord: String = "windows"): JSONObject? {
        val platform = platform(platformWord) ?: return null
        val identifier = record.id.trim().lowercase()
        if (runCatching { UUID.fromString(identifier) }.isFailure) return null
        val version = CrashReportPolicy.version(record.appVersion, null)
        val objectValue = JSONObject()
            .put("platform", platform)
            .put("version", version)
            .put("submission", identifier)
            .put("at", Instant.ofEpochMilli(record.receivedAt).toString())
        CrashReportPolicy.field(record.exceptionType).takeIf { it.isNotEmpty() }?.let { objectValue.put("exception", it) }
        CrashReportPolicy.field(record.terminationReason).takeIf { it.isNotEmpty() }?.let { objectValue.put("termination", it) }
        CrashReportPolicy.field(record.signal).takeIf { it.isNotEmpty() }?.let { objectValue.put("signal", it) }
        val frames = JSONArray()
        record.frames.take(CrashReportPolicy.maxUploadFrames).forEach { frame ->
            frame(frame)?.let { frames.put(it) }
        }
        if (frames.length() > 0) objectValue.put("frames", frames)
        val hasWords = listOf("exception", "signal", "termination").any { objectValue.optString(it).isNotEmpty() }
        if (!hasWords && frames.length() == 0) return null
        return objectValue
    }

    fun classify(status: Int, retryAfter: Boolean = false): Outcome = when (status) {
        200, 201 -> Outcome.Accepted
        401, 403 -> Outcome.Unauthorized
        404, 405 -> Outcome.Unsupported
        408, 429 -> Outcome.RetryAfter
        422 -> Outcome.Rejected
        500, 502, 503, 504 -> Outcome.Unavailable
        in 400..499 -> Outcome.Malformed
        else -> Outcome.Unavailable
    }

    /**
     * De regels zoals ze in het logboek van de app horen (Apple: `VeyraCrashUploadLogic.logLines`):
     * welke versie, wanneer het binnenkwam en de bovenste frames, zodat de plek later terug te vinden is.
     */
    fun logLines(record: CrashRecord, limit: Int = 32, perLine: Int = 8): List<String> {
        val version = record.appVersion.ifBlank { "onbekend" }
        val kind = listOf(CrashReportPolicy.field(record.exceptionType), CrashReportPolicy.field(record.signal), CrashReportPolicy.field(record.terminationReason).take(120))
            .filter { it.isNotEmpty() }.joinToString(", ")
        val head = "crashrapport van versie $version, binnengekomen ${Instant.ofEpochMilli(record.receivedAt)}: ${kind.ifEmpty { "onbekend" }} · crash ${record.id.take(8)}"
        if (record.stack.isEmpty()) return listOf("$head · geen stapel ontvangen")
        val places = record.stack.take(limit).map { line -> line.split(' ').filter { !it.startsWith("0x") }.joinToString(" ") }
        val parts = places.chunked(perLine.coerceAtLeast(1)).mapIndexed { partIndex, chunk ->
            val start = partIndex * perLine.coerceAtLeast(1)
            "crash ${record.id.take(8)} stapel $start-${start + chunk.size - 1}: ${chunk.joinToString(" < ")}"
        }
        return listOf(head) + parts
    }
}

/**
 * Werkt de bewaarde rapporten af bij de volgende start (Apple: `VeyraCrashUploader`). Alleen als
 * de opt-in voor de technische metingen aan staat; wat aankwam of definitief geweigerd werd,
 * onthouden we zodat een herkansing niet twee regels oplevert.
 */
class CrashReportUploader(
    private val store: CrashReportStore = CrashReportStore(),
    private val baseURL: String = KronixConfiguration.baseURL,
    private val platformWord: String = "windows",
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private fun sentIds(): Set<String> = runCatching {
        if (!Files.exists(store.sentPath)) emptySet()
        else json.decodeFromString<Set<String>>(Files.readString(store.sentPath))
    }.getOrDefault(emptySet())

    private fun rememberSent(ids: Set<String>) {
        val current = store.reports().mapTo(HashSet()) { it.id }
        runCatching {
            Files.createDirectories(store.sentPath.parent)
            Files.writeString(store.sentPath, json.encodeToString(ids.intersect(current)))
        }
    }

    /** Geeft terug hoeveel rapporten in deze ronde verstuurd zijn. */
    fun sendPending(optIn: Boolean = true): Int {
        if (!optIn) return 0
        val platform = CrashUploadLogic.platform(platformWord) ?: return 0
        var sent = sentIds()
        var delivered = 0
        val reports = store.reports().take(CrashReportPolicy.maxReportsPerRound)
        for (record in reports) {
            if (record.id in sent) continue
            val body = CrashUploadLogic.body(record, platform) ?: run {
                sent = sent + record.id
                continue
            }
            val request = Request.Builder()
                .url("${baseURL.trimEnd('/')}/${CrashReportPolicy.openPath}")
                .header("Content-Type", "application/json")
                .header("X-Veyra-Platform", platform)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            val status = runCatching {
                client.newCall(request).execute().use { response ->
                    val retryAfter = response.header("Retry-After") != null
                    when (CrashUploadLogic.classify(response.code, retryAfter)) {
                        CrashUploadLogic.Outcome.Accepted -> CrashUploadLogic.Outcome.Accepted
                        CrashUploadLogic.Outcome.Rejected,
                        CrashUploadLogic.Outcome.Malformed,
                        CrashUploadLogic.Outcome.Unsupported -> CrashUploadLogic.Outcome.Rejected
                        CrashUploadLogic.Outcome.RetryAfter -> CrashUploadLogic.Outcome.RetryAfter
                        CrashUploadLogic.Outcome.Unauthorized -> CrashUploadLogic.Outcome.Unauthorized
                        CrashUploadLogic.Outcome.Unavailable -> CrashUploadLogic.Outcome.Unavailable
                    }
                }
            }.getOrNull()
            when (status) {
                CrashUploadLogic.Outcome.Accepted -> {
                    sent = sent + record.id
                    delivered++
                }
                CrashUploadLogic.Outcome.Rejected -> sent = sent + record.id
                else -> {
                    rememberSent(sent)
                    return delivered
                }
            }
            rememberSent(sent)
        }
        rememberSent(sent)
        return delivered
    }
}

/** Vangt onafgevangen uitzonderingen van de JVM en bewaart ze op deze pc. */
object CrashReporter {
    @Volatile
    private var installed = false

    fun install(
        store: CrashReportStore = CrashReportStore(),
        appVersion: String = CrashReportPolicy.version(AppInfo.VERSION, AppInfo.SERIES.toString()),
    ) {
        if (installed) return
        installed = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val os = System.getProperty("os.name").orEmpty() + " " + System.getProperty("os.version").orEmpty()
                val device = System.getProperty("os.arch").orEmpty().ifBlank { "PC" }
                val record = CrashReportPolicy.record(
                    throwable = error,
                    appVersion = appVersion,
                    osVersion = os.trim(),
                    deviceModel = device,
                )
                store.add(record)
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
