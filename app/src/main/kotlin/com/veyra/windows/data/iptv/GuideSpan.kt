package com.veyra.windows.data.iptv

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/**
 * Alleen de dagen vragen die de app toont (Apple: `VeyraGuideSpan`), en bewaren wat er van een afgebroken gids al binnen is.
 *
 * Een Xtream-aanbieder zet in `xmltv.php` alles wat hij heeft: vaak een week terug en een week vooruit, tientallen tot honderden
 * MB. Het meeste daarvan gooit de app na het lezen weer weg. Veel panelen kennen `prev_days` en `next_days`; een paneel dat ze niet
 * kent, negeert ze meestal. Weigert een server het adres mét dagen, dan vraagt de app één keer zonder en onthoudt dat een maand.
 */
class GuideSpan(
    private val file: Path = AppPaths.dataDir().resolve("iptv-guide-span.json"),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Hetzelfde gidsadres met alleen de dagen tussen [from] en [to]. `null` als dat hier niet kan: een ander soort adres, een
     * adres dat al dagen noemt, of een server die dat eerder weigerde.
     */
    fun address(url: String, from: Long, to: Long, now: Long = clock()): String? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        if (!parsed.pathSegments.lastOrNull().equals("xmltv.php", ignoreCase = true)) return null
        val names = parsed.queryParameterNames.map { it.lowercase() }
        if ("username" !in names || "prev_days" in names || "next_days" in names || isRefused(url)) return null
        val (past, next) = days(from, to, now)
        return parsed.newBuilder()
            .addQueryParameter("prev_days", past.toString())
            .addQueryParameter("next_days", next.toString())
            .build().toString()
    }

    fun isRefused(url: String): Boolean {
        val key = key(url) ?: return false
        return synchronized(lock) { key in refusals() }
    }

    fun noteRefused(url: String) {
        val key = key(url) ?: return
        synchronized(lock) {
            val list = refusals() + (key to clock())
            runCatching {
                file.parent?.let { Files.createDirectories(it) }
                Files.writeString(file, json.encodeToString(list))
            }
        }
    }

    private fun refusals(): Map<String, Long> = runCatching {
        if (!Files.exists(file)) {
            emptyMap()
        } else {
            val now = clock()
            json.decodeFromString<Map<String, Long>>(Files.readString(file)).filterValues { now - it < REFUSED_MS }
        }
    }.getOrDefault(emptyMap())

    /** Een vingerafdruk van de server, zonder naam of wachtwoord. */
    private fun key(url: String): String? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        return MessageDigest.getInstance("SHA-256").digest("${parsed.host}:${parsed.port}".toByteArray())
            .take(8).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val DAY_MS = 86_400_000L

        /** Een aanbieder die zijn paneel bijwerkt, krijgt hierna een nieuwe kans. */
        const val REFUSED_MS = 30 * DAY_MS

        /**
         * Hele dagen, naar boven afgerond, en één extra vooruit: een paneel telt misschien vanaf het begin van zijn eigen dag in
         * plaats van vanaf nu, en dan zouden de laatste uren ontbreken.
         */
        fun days(from: Long, to: Long, now: Long): Pair<Int, Int> {
            fun whole(ms: Long) = Math.floorDiv(ms + DAY_MS - 1, DAY_MS).toInt()
            return maxOf(1, whole(now - from)) to maxOf(2, whole(to - now) + 1)
        }

        /**
         * Kan deze fout van de dagen in het adres komen? Alleen als de server antwoordde, en niet als hij zegt dat de
         * inloggegevens niet kloppen of dat het te druk is: dan helpt nog een vraag niet.
         */
        fun mayBeRefusal(error: Throwable): Boolean =
            error is GuideUnreadable || (error as? IptvFailure)?.status in setOf(400, 404, 405, 406, 414, 422, 500, 501)

        /**
         * Wat er van een afgebroken gids binnen is, aangevuld met wat er al stond. Een gidsbestand loopt zender voor zender: waar
         * het ophield, heeft de laatste zender een deel van zijn programma's en ontbreken de zenders erna. Per zender geldt daarom
         * de verse gids tot en met zijn laatste programma, en daarna wat er bewaard was.
         */
        fun joined(
            fresh: Map<String, List<IptvProgramme>>,
            saved: Map<String, List<IptvProgramme>>,
            from: Long,
        ): Map<String, List<IptvProgramme>> {
            val result = HashMap(fresh)
            saved.forEach { (channel, programmes) ->
                val mine = fresh[channel].orEmpty()
                val end = mine.lastOrNull()?.end ?: Long.MIN_VALUE
                val rest = programmes.filter { it.end > from && it.start >= end }
                if (rest.isNotEmpty()) result[channel] = mine + rest
            }
            return result
        }
    }
}

/** Het antwoord was geen gids. */
class GuideUnreadable(message: String) : IptvFailure(message)
