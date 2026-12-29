package com.veyra.windows.data.sources

import kotlinx.serialization.Serializable
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Fout in de bronformatter (Apple: `SourceFormatterError`): de tekst ervan staat in de app. */
class SourceFormatterError(message: String) : Exception(message)

/**
 * Zelf aan te passen teksten voor "Selecteer bron" (Apple: `SourceFormatterTemplate`). De standaard
 * is de compacte naam met resolutie en de beschrijving met kwaliteit, beeld, geluid, talen,
 * ondertitels, grootte, bitrate, netwerk, bestandsnaam en indexeerder.
 */
@Serializable
data class SourceFormatterTemplate(
    val name: String,
    val description: String,
) {
    fun validate() {
        if (name.toByteArray(Charsets.UTF_8).size + description.toByteArray(Charsets.UTF_8).size > 32_768) {
            throw SourceFormatterError("De formatter is te groot (maximaal 32 KB).")
        }
        SourceFormatterEngine.render(name, emptyMap(), validate = true)
        SourceFormatterEngine.render(description, emptyMap(), validate = true)
    }

    companion object {
        val standard = SourceFormatterTemplate(
            name = """{stream.seasonPack::istrue["📦 "||"🎬 "]}""" +
                """{stream.resolution::=2160p["4K"||""]}""" +
                """{stream.resolution::=1080p["1080P"||""]}""" +
                """{stream.resolution::=720p["720P"||""]}""" +
                """{stream.resolution::=576p["SD"||""]}""" +
                """{stream.resolution::=480p["SD"||""]}""" +
                """{stream.resolution::=360p["SD"||""]}""" +
                """ {stream.title} {stream.year} {stream.formattedSeasons} {stream.formattedEpisodes}""" +
                """{stream.filename::~📚[" 📚"||""]}{stream.filename::~✅[" ✅"||""]}""" +
                """{stream.message::~Download["{tools.removeLine}"||""]}""",
            description = """{stream.quality::~WEB-DL::or::stream.quality::~Blu["✦ "||""]}{stream.quality::exists::and::stream.quality::~WEB-DL::isfalse::and::stream.quality::~Blu::isfalse["✧ "||""]}{stream.quality::exists::isfalse::and::stream.encode::exists["✧ "||""]}{stream.quality::exists["{stream.quality::title::replace('Bluray Remux','REMUX')::replace('Webrip','WEBRip')::replace('Web-dl','WEB-DL')::replace('Hdtv','HDTV')::replace('Bluray','BluRay')::replace('Dvd','DVD')}"||""]}{stream.quality::exists::and::stream.encode::exists[" · "||""]}{stream.encode::exists["{stream.encode}"||""]}
{stream.visualTags::exists["⛶ {stream.visualTags::join(' · ')}"||""]}
{stream.audioTags::exists::and::stream.audioChannels::exists["♫ {stream.audioTags::join(' · ')} {stream.audioChannels::join(' · ')}"||""]}{stream.audioTags::exists::and::stream.audioChannels::exists::isfalse["♫ {stream.audioTags::join(' · ')}"||""]}{stream.audioTags::exists::isfalse::and::stream.audioChannels::exists["♫ {stream.audioChannels::join(' · ')}"||""]}{stream.languageCodes::length::>2[" · MULTI"||""]}{stream.languageCodes::exists::and::stream.languageCodes::length::<=2[" ⚑ {stream.languageCodes::join(' \ ')::upper}"||""]}
{stream.subtitles::exists["✎ {stream.subtitles::join(', ')}"||""]}
{stream.size::>0["⛁ {stream.size::rbytes}"||""]}{stream.seasonPack::istrue[" (pack)"||""]}{stream.size::>0::and::stream.bitrate::exists[" · {stream.bitrate::rbitrate}"||""]}{stream.network::exists[" · {stream.network}"||""]}{stream.network::isfalse::and::stream.filename::~AMZN[" · Amazon"||""]}{stream.network::isfalse::and::stream.filename::~NF[" · Netflix"||""]}{stream.network::isfalse::and::stream.filename::~DSNP[" · Disney+"||""]}{stream.network::isfalse::and::stream.filename::~HMAX[" · HBO Max"||""]}{stream.network::isfalse::and::stream.filename::~APTV[" · Apple TV+"||""]}{stream.network::isfalse::and::stream.filename::~Hulu[" · Hulu"||""]}{stream.network::isfalse::and::stream.filename::~PMTP[" · Paramount+"||""]}
{stream.filename::exists["▸ {stream.filename::replace('📚','')::replace('✅','')}"||""]}
{stream.indexer::exists["⌕ {stream.indexer}"||""]}""",
        )

        /** De standaard vóór de indexeernaam; om te herkennen dat een opgeslagen formatter geen eigen keuze is. */
        val previousStandard = standard.copy(
            description = standard.description.replace("\n{stream.indexer::exists[\"⌕ {stream.indexer}\"||\"\"]}", ""),
        )
    }
}

/** Waarde in de formatter (Apple: `SourceFormatterValue`). */
sealed class SourceFormatterValue {
    data class Str(val value: String) : SourceFormatterValue()
    data class Strings(val value: List<String>) : SourceFormatterValue()
    data class Num(val value: Double) : SourceFormatterValue()
    data class Bool(val value: Boolean) : SourceFormatterValue()

    val text: String
        get() = when (this) {
            is Str -> value
            is Strings -> value.joinToString(", ")
            is Num -> if (value.isFinite() && value == floor(value)) value.toLong().toString() else value.toString()
            is Bool -> if (value) "true" else "false"
        }

    val exists: Boolean get() = text.isNotEmpty()

    val number: Double
        get() = if (this is Num) value else text.toDoubleOrNull() ?: 0.0
}

/**
 * Kleine, begrensde sjabloonvertaler (port van Apple's `SourceFormatterEngine`): geen JavaScript,
 * geen netwerk, geen adressen of aanmeldgegevens. Velden zoals `{stream.resolution}`, bewerkingen
 * zoals `::upper`, `::replace('a','b')`, en voorwaarden zoals `::exists["ja"||"nee"]` of
 * `::>0["ja"||"nee"]`.
 */
object SourceFormatterEngine {
    val fields: Set<String> = buildSet {
        listOf(
            "resolution", "title", "year", "seasonEpisode", "quality", "encode", "visualTags",
            "bitrate", "audioTags", "audioChannels", "languages", "subtitles", "size", "folderSize",
            "duration", "seeders", "age", "indexer", "releaseGroup", "message", "folderName",
            "filename", "type", "nSeScore", "description", "seasonPack", "formattedSeasons",
            "formattedEpisodes", "languageCodes", "network",
        ).forEach { add("stream.$it") }
        addAll(
            listOf(
                "addon.name", "service.name", "service.shortName", "service.cached", "tools.removeLine",
                "stream.library", "stream.ready", "stream.readyIn",
            ),
        )
    }

    private class Budget(var remaining: Int = 1024)

    private data class Clause(val connector: String?, val parts: List<String>)

    fun render(template: String, values: Map<String, SourceFormatterValue>, validate: Boolean = false): String {
        val budget = Budget()
        val result = render(template, values, validate, 0, budget)
        return result.split("\n")
            .filter { !it.contains('\u001E') }
            .map { it.replace(Regex(" {2,}"), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun render(
        template: String,
        values: Map<String, SourceFormatterValue>,
        validate: Boolean,
        depth: Int,
        budget: Budget,
    ): String {
        if (depth >= 12) throw SourceFormatterError("Te veel geneste formatterregels.")
        val chars = template.toList()
        var i = 0
        val output = StringBuilder()
        while (i < chars.size) {
            val c = chars[i]
            if (c != '{') {
                if (c == '}') throw SourceFormatterError("Los sluitteken } in de formatter.")
                output.append(c)
                i++
                continue
            }
            budget.remaining -= 1
            if (budget.remaining < 0) throw SourceFormatterError("Te veel formattervelden.")
            val start = i + 1
            var nesting = 1
            i += 1
            while (i < chars.size && nesting > 0) {
                if (chars[i] == '{') nesting++
                if (chars[i] == '}') nesting--
                i++
            }
            if (nesting != 0) throw SourceFormatterError("Een formatterveld mist het sluitteken }.")
            output.append(expression(chars.subList(start, i - 1).joinToString(""), values, validate, depth, budget))
            if (output.toString().toByteArray(Charsets.UTF_8).size > 65_536) {
                throw SourceFormatterError("De opgemaakte tekst is te groot.")
            }
        }
        return output.toString()
    }

    /** Splits alleen op het huidige niveau, met respect voor aanhalingstekens en geneste velden. */
    private fun split(s: String, delimiter: String): List<String> {
        val a = s.toList()
        val sep = delimiter.toList()
        val result = ArrayList<String>()
        var start = 0
        var i = 0
        var nesting = 0
        var quote: Char? = null
        var escaped = false
        while (i < a.size) {
            val c = a[i]
            if (escaped) { escaped = false; i++; continue }
            if (c == '\\') { escaped = true; i++; continue }
            if (quote != null) { if (c == quote) quote = null; i++; continue }
            if (c == '"' || c == '\'') { quote = c; i++; continue }
            if (c == '(' || c == '[' || c == '{') nesting++
            if (c == ')' || c == ']' || c == '}') nesting--
            if (nesting == 0 && i + sep.size <= a.size && a.subList(i, i + sep.size) == sep) {
                result.add(a.subList(start, i).joinToString(""))
                i += sep.size
                start = i
            } else {
                i++
            }
        }
        result.add(a.subList(start, a.size).joinToString(""))
        return result
    }

    private fun quoted(s: String): String {
        val chars = s.toList()
        if (chars.size < 2 || (chars.first() != '\'' && chars.first() != '"') || chars.last() != chars.first()) {
            throw SourceFormatterError("Zet formattertekst tussen aanhalingstekens.")
        }
        return chars.subList(1, chars.size - 1).joinToString("")
            .replace("\\n", "\n")
            .replace("\\\"", "\"")
            .replace("\\'", "'")
    }

    private fun truth(value: SourceFormatterValue): Boolean = when (value) {
        is SourceFormatterValue.Bool -> value.value
        else -> value.exists
    }

    /** Bestandsgrootte als tekst zoals Apple's `ByteCountFormatter(.file)`; null als er geen geldige maat is. */
    fun fileSizeText(bytes: Double): String? {
        if (!bytes.isFinite() || bytes <= 0 || bytes >= Long.MAX_VALUE.toDouble()) return null
        return formatBytes(bytes)
    }

    private fun formatBytes(n: Double): String {
        if (!n.isFinite() || n < 0 || n >= Long.MAX_VALUE.toDouble()) return ""
        val bytes = n.toLong()
        fun scaled(value: Double, unit: String): String {
            val rounded = kotlin.math.round(value * 10) / 10
            val text = if (rounded == floor(rounded)) rounded.toLong().toString() else rounded.toString()
            return "$text $unit"
        }
        return when {
            bytes >= 1_000_000_000_000L -> scaled(bytes / 1_000_000_000_000.0, "TB")
            bytes >= 1_000_000_000L -> scaled(bytes / 1_000_000_000.0, "GB")
            bytes >= 1_000_000L -> scaled(bytes / 1_000_000.0, "MB")
            bytes >= 1_000L -> scaled(bytes / 1_000.0, "KB")
            else -> "$bytes bytes"
        }
    }

    private fun clock(seconds: Int): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) "$h:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
        else "$m:${s.toString().padStart(2, '0')}"
    }

    private fun apply(
        op: String,
        input: SourceFormatterValue,
        field: String,
        missing: Boolean,
    ): SourceFormatterValue {
        var value = input
        if (op.startsWith("join(") && op.endsWith(")")) {
            val separator = quoted(op.substring(5, op.length - 1))
            if (value is SourceFormatterValue.Strings) value = SourceFormatterValue.Str(value.value.joinToString(separator))
            return value
        }
        if (op.startsWith("replace(") && op.endsWith(")")) {
            val args = split(op.substring(8, op.length - 1), ",")
            if (args.size != 2) throw SourceFormatterError("replace vereist twee teksten.")
            val from = quoted(args[0].trim())
            val to = quoted(args[1].trim())
            return SourceFormatterValue.Str(value.text.replace(from, to))
        }
        if (op == "exists") return SourceFormatterValue.Bool(value.exists)
        if (op == "istrue") {
            return SourceFormatterValue.Bool(if (value is SourceFormatterValue.Bool) value.value else value.text == "true")
        }
        if (op == "isfalse") {
            val outcome = when {
                value is SourceFormatterValue.Bool -> !value.value
                value.text.isEmpty() -> !(missing && field == "service.cached")
                else -> value.text == "false"
            }
            return SourceFormatterValue.Bool(outcome)
        }
        if (op == "first") {
            if (value is SourceFormatterValue.Strings) return SourceFormatterValue.Str(value.value.firstOrNull() ?: "")
            return value
        }
        if (op == "last") {
            if (value is SourceFormatterValue.Strings) return SourceFormatterValue.Str(value.value.lastOrNull() ?: "")
            return value
        }
        if (op == "bytes" || op == "rbytes") {
            if (value is SourceFormatterValue.Num) return SourceFormatterValue.Str(formatBytes(value.value))
            return value
        }
        if (op == "sbitrate") {
            if (value is SourceFormatterValue.Num) {
                val mbps = value.value / 1_000_000
                val rounded = kotlin.math.round(mbps * 10) / 10
                val text = if (rounded == floor(rounded)) rounded.toLong().toString() else rounded.toString()
                return SourceFormatterValue.Str("$text Mbps")
            }
            return value
        }
        if (op == "rbitrate") {
            when (value) {
                is SourceFormatterValue.Num -> {
                    val n = value.value
                    return SourceFormatterValue.Str(
                        if (n >= 1_000_000) "${(n / 1_000_000).roundToInt()} Mbps"
                        else "${(n / 1_000).roundToInt()} Kbps",
                    )
                }
                else -> {
                    val match = Regex("^\\s*(\\d+(?:\\.\\d+)?)\\s*(\\S*)").find(value.text)
                    if (match != null) {
                        val scanned = match.value
                        val number = Regex("^[0-9.]+").find(scanned.trim())?.value?.toDoubleOrNull() ?: 0.0
                        val unit = scanned.trim().dropWhile { it.isDigit() || it == '.' }.trim()
                        return SourceFormatterValue.Str("${number.roundToInt()} $unit".trim())
                    }
                    return value
                }
            }
        }
        if (op == "time") {
            if (value is SourceFormatterValue.Num && value.value.isFinite() && value.value >= 0 && value.value < 10_000_000) {
                return SourceFormatterValue.Str(clock(value.value.toInt()))
            }
            return value
        }
        if (op == "upper") return SourceFormatterValue.Str(value.text.uppercase())
        if (op == "lower") return SourceFormatterValue.Str(value.text.lowercase())
        if (op == "title") {
            return SourceFormatterValue.Str(
                value.text.split(" ").map { word ->
                    if (word.isEmpty()) "" else word.substring(0, 1).uppercase() + word.substring(1).lowercase()
                }.joinToString(" "),
            )
        }
        if (op == "length") {
            return SourceFormatterValue.Num(
                when (value) {
                    is SourceFormatterValue.Strings -> value.value.size.toDouble()
                    else -> value.text.length.toDouble()
                },
            )
        }
        if (op == "smallcaps") {
            val normal = "abcdefghijklmnopqrstuvwxyz".toList()
            val small = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ".toList()
            return SourceFormatterValue.Str(
                value.text.lowercase().map { ch ->
                    val index = normal.indexOf(ch)
                    if (index >= 0 && index < small.size) small[index] else ch
                }.joinToString(""),
            )
        }
        if (op == "star") {
            val raw = value.number
            val n = if (raw.isFinite()) max(0.0, min(5.0, raw)).toInt() else 0
            return SourceFormatterValue.Str(if (value.exists) "★".repeat(n) + "☆".repeat(5 - n) else "")
        }
        if (op.startsWith(">=")) {
            val n = op.drop(2).toDoubleOrNull() ?: throw SourceFormatterError("Onbekende bewerking of voorwaarde: $op")
            return SourceFormatterValue.Bool(value.number >= n)
        }
        if (op.startsWith("<=")) {
            val n = op.drop(2).toDoubleOrNull() ?: throw SourceFormatterError("Onbekende bewerking of voorwaarde: $op")
            return SourceFormatterValue.Bool(value.number <= n)
        }
        if (op.startsWith(">")) {
            val n = op.drop(1).toDoubleOrNull() ?: throw SourceFormatterError("Onbekende bewerking of voorwaarde: $op")
            return SourceFormatterValue.Bool(value.number > n)
        }
        if (op.startsWith("<")) {
            val n = op.drop(1).toDoubleOrNull() ?: throw SourceFormatterError("Onbekende bewerking of voorwaarde: $op")
            return SourceFormatterValue.Bool(value.number < n)
        }
        if (op.startsWith("=")) return SourceFormatterValue.Bool(value.text.equals(op.drop(1), ignoreCase = true))
        if (op.startsWith("~")) return SourceFormatterValue.Bool(value.text.contains(op.drop(1), ignoreCase = true))
        throw SourceFormatterError("Onbekende bewerking of voorwaarde: $op")
    }

    private fun expression(
        expression: String,
        values: Map<String, SourceFormatterValue>,
        validate: Boolean,
        depth: Int,
        budget: Budget,
    ): String {
        val tokens = split(expression, "::").toMutableList()
        val first = tokens.firstOrNull()
        if (first == null || first !in fields) {
            throw SourceFormatterError("Onbekend formatterveld: ${first ?: expression}")
        }
        var branchText: String? = null
        if (tokens.size > 1) {
            val last = tokens.last()
            if (!last.startsWith("replace(") && !last.startsWith("join(")) {
                val bracket = last.indexOf('[')
                if (bracket >= 0) {
                    if (!last.endsWith("]")) throw SourceFormatterError("Een voorwaarde hoort aan het einde van een veld.")
                    branchText = last.substring(bracket + 1, last.length - 1)
                    tokens[tokens.size - 1] = last.substring(0, bracket)
                }
            }
        }

        val clauses = ArrayList<Clause>()
        var current = ArrayList<String>()
        var connector: String? = null
        tokens.forEachIndexed { index, token ->
            if (index > 0 && (token == "and" || token == "or")) {
                clauses.add(Clause(connector, current))
                current = ArrayList()
                connector = token
            } else {
                current.add(token)
            }
        }
        clauses.add(Clause(connector, current))

        fun evaluate(parts: List<String>): SourceFormatterValue {
            val field = parts.firstOrNull()
            if (field == null || field !in fields) throw SourceFormatterError("Onbekend formatterveld: ${field ?: ""}")
            val missing = !values.containsKey(field)
            var value: SourceFormatterValue = if (field == "tools.removeLine") {
                SourceFormatterValue.Str("\u001E")
            } else {
                values[field] ?: SourceFormatterValue.Str("")
            }
            for (op in parts.drop(1)) value = apply(op, value, field, missing)
            return value
        }

        val branch = branchText ?: run {
            if (clauses.size != 1) throw SourceFormatterError("and/or kan alleen in een voorwaarde.")
            return evaluate(clauses[0].parts).text.take(16_384)
        }
        val branches = split(branch, "||")
        if (branches.size != 2) throw SourceFormatterError("Een voorwaarde vereist twee teksten, gescheiden door ||.")
        val yes = quoted(branches[0])
        val no = quoted(branches[1])

        // "and" bindt sterker dan "or".
        var result = false
        var all = true
        for (clause in clauses) {
            val outcome = truth(evaluate(clause.parts))
            when (clause.connector) {
                "or" -> { result = result || all; all = outcome }
                "and" -> all = all && outcome
                else -> all = outcome
            }
        }
        result = result || all

        if (validate) {
            render(yes, values, validate = true, depth = depth + 1, budget = budget)
            render(no, values, validate = true, depth = depth + 1, budget = budget)
            return ""
        }
        return render(if (result) yes else no, values, validate = false, depth = depth + 1, budget = budget)
    }
}
