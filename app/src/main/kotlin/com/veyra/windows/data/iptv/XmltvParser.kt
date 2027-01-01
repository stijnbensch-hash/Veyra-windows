package com.veyra.windows.data.iptv

import java.io.InputStream
import java.io.PushbackInputStream
import java.util.zip.GZIPInputStream
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants
import javax.xml.stream.XMLStreamReader

/**
 * Streamende XMLTV-lezer (Apple: `VeyraXMLTVReader`, Google TV: `XmltvParser`). Alleen uitzendingen
 * van gevraagde zenders binnen het tijdvenster blijven in het geheugen, dus ook een gids van
 * tienduizenden zenders blijft binnen de perken. Gebruikt de StAX-lezer van de JDK; DTD's en externe
 * entiteiten staan uit.
 */
object XmltvParser {
    const val MAX_PROGRAMMES_PER_CHANNEL = 80
    const val MAX_TOTAL_PROGRAMMES = 60_000
    private const val MAX_RAW_PER_CHANNEL = 160
    const val MAX_CHANNEL_NAMES = 80_000

    private fun factory(): XMLInputFactory = XMLInputFactory.newFactory().apply {
        setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false)
        setProperty(XMLInputFactory.SUPPORT_DTD, false)
        setProperty(XMLInputFactory.IS_COALESCING, true)
        setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, false)
    }

    /** Pakt een gzip-gecomprimeerde gids uit als de eerste twee bytes dat zeggen. */
    /** Wat [parse] onderweg zag: hoeveel uitzendingen het bestand noemt, en of het onderweg afbrak. */
    class Notes {
        var listed = 0
        var isPartial = false
    }

    fun open(stream: InputStream): InputStream {
        val pushback = PushbackInputStream(stream, 2)
        val head = ByteArray(2)
        val read = pushback.read(head)
        if (read > 0) pushback.unread(head, 0, read)
        return if (read == 2 && head[0] == 0x1f.toByte() && head[1] == 0x8b.toByte()) GZIPInputStream(pushback) else pushback
    }

    fun parse(
        input: InputStream,
        channelIds: Set<String>,
        from: Long,
        to: Long,
        priority: Set<String> = emptySet(),
        maxTotal: Int = MAX_TOTAL_PROGRAMMES,
        notes: Notes? = null,
    ): Map<String, List<IptvProgramme>> {
        val wanted = channelIds.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val priorityKeys = priority.map { it.trim().lowercase() }.toSet()
        val found = HashMap<String, MutableList<IptvProgramme>>()
        var total = 0
        open(input).use { stream ->
            val reader = DepthReader(factory().createXMLStreamReader(stream))
            try {
                while (reader.hasNext()) {
                    val event = reader.next()
                    if (event != XMLStreamConstants.START_ELEMENT || reader.localName() != "programme") continue
                    notes?.let { it.listed += 1 }
                    val programme = readProgramme(reader, wanted, from, to) ?: continue
                    val key = programme.channelId.lowercase()
                    val list = found.getOrPut(key) { ArrayList() }
                    if (list.size < MAX_RAW_PER_CHANNEL && (total < maxTotal || key in priorityKeys)) {
                        list.add(programme)
                        total++
                    }
                }
            } catch (error: Exception) {
                // Het bestand houdt halverwege op of heeft ergens een fout. Alles wat ervoor stond is gewoon goed
                // (Apple: `VeyraXMLTVReader.read`).
                if (notes == null || total == 0) throw error
                notes.isPartial = true
            } finally {
                runCatching { reader.close() }
            }
        }
        return found.mapValues { (_, list) -> finish(list) }
    }

    private fun readProgramme(
        reader: DepthReader,
        wanted: Set<String>,
        from: Long,
        to: Long,
    ): IptvProgramme? {
        val channel = reader.attribute("channel")?.trim().orEmpty()
        val start = parseDate(reader.attribute("start").orEmpty())
        val stop = parseDate(reader.attribute("stop").orEmpty())
        var title = ""
        var subtitle = ""
        var summary = ""
        var iconUrl: String? = null
        var season: Int? = null
        var episode: Int? = null
        var numbersRank = Int.MAX_VALUE
        var disputed = false
        var previously = false
        val depth = reader.depth
        while (reader.hasNext()) {
            val event = reader.next()
            if (event == XMLStreamConstants.END_ELEMENT && reader.depth < depth) break
            if (event != XMLStreamConstants.START_ELEMENT) continue
            when (reader.localName()) {
                "title" -> if (title.isEmpty()) title = text(reader)
                "sub-title" -> if (subtitle.isEmpty()) subtitle = text(reader)
                "desc" -> if (summary.isEmpty()) summary = text(reader)
                "previously-shown" -> previously = true
                "icon" -> {
                    if (iconUrl == null) iconUrl = reader.attribute("src")?.trim()?.takeIf { M3uParser.isHttp(it) }
                    skipElement(reader)
                }
                "episode-num" -> {
                    val system = reader.attribute("system")?.trim()?.lowercase().orEmpty()
                    val rank = when (system) {
                        "xmltv_ns" -> 0
                        "onscreen" -> 1
                        else -> 2
                    }
                    val raw = text(reader)
                    val numbers = if (system == "onscreen") EpisodeNumbers.parseOnscreen(raw) else EpisodeNumbers.parseXmltvNs(raw)
                    if (numbers != null && numbers.isComplete) {
                        if (season != null && (season != numbers.season || episode != numbers.episode)) disputed = true
                        if (rank < numbersRank) {
                            season = numbers.season
                            episode = numbers.episode
                            numbersRank = rank
                        }
                    }
                }
            }
        }
        if (channel.isEmpty() || start == null || title.isEmpty()) return null
        if (wanted.isNotEmpty() && channel.lowercase() !in wanted) return null
        val end = stop ?: (start + 30 * 60_000L)
        if (end <= start || end < from || start > to) return null
        return IptvProgramme(
            channelId = channel,
            title = decodeEntities(title).trim(),
            subtitle = decodeEntities(subtitle).trim(),
            summary = decodeEntities(summary).take(400).trim(),
            start = start,
            end = end,
            estimatedEnd = stop == null,
            iconUrl = iconUrl,
            season = season,
            episode = episode,
            isRepeat = RepeatRule.isRepeat(previously, title, subtitle, summary),
            numbersDisputed = disputed,
        )
    }

    private fun skipElement(reader: DepthReader) {
        val depth = reader.depth
        while (reader.hasNext()) {
            val event = reader.next()
            if (event == XMLStreamConstants.END_ELEMENT && reader.depth < depth) break
        }
    }

    private fun text(reader: DepthReader): String {
        val builder = StringBuilder()
        val depth = reader.depth
        while (reader.hasNext()) {
            val event = reader.next()
            if (event == XMLStreamConstants.END_ELEMENT && reader.depth < depth) break
            if (event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA) builder.append(reader.text())
        }
        return builder.toString().trim()
    }

    /** De vijf benoemde entiteiten en de numerieke nog één keer, voor panelen die dubbel escapen. */
    fun decodeEntities(value: String): String {
        if ('&' !in value) return value
        val out = StringBuilder(value.length)
        var index = 0
        while (index < value.length) {
            val letter = value[index]
            if (letter == '&') {
                val end = value.indexOf(';', index + 1)
                if (end > index + 1 && end - index <= 12) {
                    val body = value.substring(index + 1, end)
                    val decoded = when {
                        body == "amp" -> "&"
                        body == "lt" -> "<"
                        body == "gt" -> ">"
                        body == "quot" -> "\""
                        body == "apos" -> "'"
                        body.startsWith("#x") || body.startsWith("#X") ->
                            body.substring(2).toIntOrNull(16)?.takeIf { it in 1..0x10FFFF }?.let { String(Character.toChars(it)) }
                        body.startsWith("#") ->
                            body.substring(1).toIntOrNull()?.takeIf { it in 1..0x10FFFF }?.let { String(Character.toChars(it)) }
                        else -> null
                    }
                    if (decoded != null) {
                        out.append(decoded)
                        index = end + 1
                        continue
                    }
                }
            }
            out.append(letter)
            index++
        }
        return out.toString()
    }

    /**
     * De `<channel>`-blokken boven in het XMLTV-bestand: EPG-id naar de eerste weergavenaam. Lezen
     * stopt bij de eerste `<programme>`.
     */
    fun channelNames(input: InputStream, maxEntries: Int = MAX_CHANNEL_NAMES): Map<String, String> {
        val names = LinkedHashMap<String, String>()
        open(input).use { stream ->
            val reader = DepthReader(factory().createXMLStreamReader(stream))
            try {
                var current: String? = null
                while (reader.hasNext()) {
                    val event = reader.next()
                    if (event == XMLStreamConstants.START_ELEMENT) {
                        when (reader.localName()) {
                            "programme" -> break
                            "channel" -> current = reader.attribute("id")?.trim()?.takeIf { it.isNotEmpty() }
                            "display-name" -> {
                                val id = current
                                val name = text(reader)
                                if (id != null && name.isNotEmpty() && id !in names) {
                                    names[id] = name
                                    if (names.size >= maxEntries) break
                                }
                            }
                        }
                    } else if (event == XMLStreamConstants.END_ELEMENT && reader.localName() == "channel") {
                        current = null
                    }
                }
            } finally {
                runCatching { reader.close() }
            }
        }
        return names
    }

    /** Gesorteerd en zonder dubbelen; overlappende uitzendingen worden op de volgende start afgekapt. */
    fun finish(list: List<IptvProgramme>): List<IptvProgramme> {
        val sorted = list.sortedBy { it.start }.distinctBy { it.start to it.title }
        val fixed = sorted.mapIndexed { index, item ->
            val next = sorted.getOrNull(index + 1)
            if (next != null && next.start < item.end && next.start > item.start) item.copy(end = next.start) else item
        }
        return fixed.take(MAX_PROGRAMMES_PER_CHANNEL)
    }

    /** `20260101120000 +0100`, optionele seconden, optionele zonamen. */
    fun parseDate(raw: String): Long? {
        val value = raw.trim()
        val digits = value.takeWhile { it in '0'..'9' }
        if (digits.length != 12 && digits.length != 14) return null
        val zone = value.drop(digits.length).trim().let {
            when (it.uppercase()) {
                "", "Z", "UTC", "GMT" -> "+0000"
                "BST", "CET" -> "+0100"
                "CEST" -> "+0200"
                else -> it.replace(":", "")
            }
        }
        if (zone.length != 5 || (zone[0] != '+' && zone[0] != '-') || !zone.drop(1).all { it.isDigit() }) return null
        val padded = if (digits.length == 12) digits + "00" else digits
        val year = padded.substring(0, 4).toInt()
        val month = padded.substring(4, 6).toInt()
        val day = padded.substring(6, 8).toInt()
        val hour = padded.substring(8, 10).toInt()
        val minute = padded.substring(10, 12).toInt()
        val second = padded.substring(12, 14).toInt()
        if (month !in 1..12 || day !in 1..31 || hour > 23 || minute > 59 || second > 60) return null
        val days = daysFromCivil(year, month, day)
        val offset = (zone.substring(1, 3).toInt() * 3600 + zone.substring(3, 5).toInt() * 60) * (if (zone[0] == '-') -1 else 1)
        return (days * 86400L + hour * 3600L + minute * 60L + second - offset) * 1000L
    }

    private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
        val y = if (month <= 2) year - 1 else year
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (month + (if (month > 2) -3 else 9)) + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097L + doe - 719468L
    }

    /**
     * Houdt de diepte van de lezer bij: `XMLStreamReader` van de JDK heeft geen `depth`, StAX2 wel.
     * Zo kan [readProgramme] het einde van zijn eigen element vinden zonder de rest van de gids te lezen.
     */
    private class DepthReader(private val reader: XMLStreamReader) {
        var depth = 0
            private set

        fun hasNext(): Boolean = reader.hasNext()

        fun next(): Int {
            val event = reader.next()
            if (event == XMLStreamConstants.START_ELEMENT) depth++
            else if (event == XMLStreamConstants.END_ELEMENT) depth--
            return event
        }

        fun localName(): String = reader.localName

        fun attribute(name: String): String? = reader.getAttributeValue(null, name)

        fun text(): String = reader.text

        fun close() {
            reader.close()
        }
    }
}
