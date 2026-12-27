package com.veyra.windows.data.podcast

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import javax.xml.parsers.SAXParserFactory

/** Leest een podcastfeed (RSS 2.0 met de gebruikelijke `itunes:`-velden), zoals Apple (`VeyraPodcastFeedParser`). */
object PodcastFeedParser {
    const val EPISODE_LIMIT = 500
    private const val TEXT_LIMIT = 20_000

    private class Item {
        var guid = ""
        var title = ""
        var summary = ""
        var date = ""
        var duration = ""
        var explicit = ""
        var media: String? = null
        var type = ""
        var artwork: String? = null
    }

    /** null als het geen RSS-feed is of er niets in staat dat af te spelen valt. */
    fun parse(data: ByteArray, feedUrl: String): PodcastFeed? {
        val handler = Handler()
        runCatching {
            val factory = SAXParserFactory.newInstance()
            // Externe entiteiten uit; niet elke lezer kent deze namen.
            for (feature in listOf(
                "http://xml.org/sax/features/external-general-entities",
                "http://xml.org/sax/features/external-parameter-entities",
            )) {
                runCatching { factory.setFeature(feature, false) }
            }
            val reader = factory.newSAXParser().xmlReader
            reader.contentHandler = handler
            reader.entityResolver = org.xml.sax.EntityResolver { _, _ -> InputSource(ByteArrayInputStream(ByteArray(0))) }
            // Een feed met een fout halverwege levert nog steeds de afleveringen die ervoor staan.
            reader.parse(InputSource(ByteArrayInputStream(data)))
        }
        if (!handler.sawChannel || handler.episodes.isEmpty()) return null
        val name = handler.title.ifEmpty {
            runCatching { java.net.URI(feedUrl).host }.getOrNull() ?: feedUrl
        }
        val podcast = Podcast(
            feedUrl = feedUrl,
            title = name,
            author = handler.author.ifEmpty { null },
            summary = handler.summary.take(2_000).ifEmpty { null },
            artworkUrl = handler.artwork,
            categories = handler.categories.take(8),
            hasVideo = handler.episodes.any { it.isVideo },
        )
        // Nieuwste eerst; zonder datum de volgorde van de feed.
        val ordered = handler.episodes.sortedByDescending { it.published ?: Long.MIN_VALUE }
        return PodcastFeed(podcast, ordered.take(EPISODE_LIMIT))
    }

    private class Handler : DefaultHandler() {
        var sawChannel = false
        var title = ""
        var author = ""
        var summary = ""
        var artwork: String? = null
        private var channelExplicit = ""
        val categories = ArrayList<String>()
        private val stack = ArrayList<String>()
        private val text = StringBuilder()
        private var item: Item? = null
        val episodes = ArrayList<PodcastEpisode>()
        private val seen = HashSet<String>()

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
            val name = (qName?.ifEmpty { null } ?: localName.orEmpty()).lowercase()
            stack.add(name)
            text.setLength(0)
            when (name) {
                "channel" -> sawChannel = true
                "item" -> item = Item()
                "enclosure" -> {
                    val current = item ?: return
                    if (current.media != null) return
                    val url = webUrl(attributes.getValue("url")) ?: return
                    val type = attributes.getValue("type").orEmpty().lowercase()
                    if (isPlayable(type, url)) {
                        current.media = url
                        current.type = type
                    }
                }
                "itunes:category" -> {
                    val value = attributes.getValue("text").orEmpty().trim()
                    if (item == null && value.isNotEmpty() && value !in categories) categories.add(value)
                }
                "itunes:image" -> {
                    val url = webUrl(attributes.getValue("href"))
                    val current = item
                    if (current != null) current.artwork = url else if (url != null) artwork = url
                }
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (text.length < TEXT_LIMIT) text.append(ch, start, minOf(length, TEXT_LIMIT - text.length))
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val name = (qName?.ifEmpty { null } ?: localName.orEmpty()).lowercase()
            val value = text.toString().trim()
            val parent = if (stack.size >= 2) stack[stack.size - 2] else ""
            stack.removeAt(stack.size - 1)
            text.setLength(0)
            if (name == "item") {
                finishItem()
                return
            }
            val current = item
            if (current != null) {
                if (parent != "item") return
                when (name) {
                    "guid" -> current.guid = value
                    "title" -> current.title = plainText(value)
                    "description" -> current.summary = plainText(value)
                    "itunes:summary" -> if (current.summary.isEmpty()) current.summary = plainText(value)
                    "pubdate" -> current.date = value
                    "itunes:duration" -> current.duration = value
                    "itunes:explicit" -> current.explicit = value
                }
            } else if (parent == "channel") {
                when (name) {
                    "title" -> title = plainText(value)
                    "description" -> summary = plainText(value)
                    "itunes:author" -> author = plainText(value)
                    "itunes:explicit" -> channelExplicit = value
                }
            } else if (parent == "image" && name == "url" && artwork == null) {
                artwork = webUrl(value)
            }
        }

        private fun finishItem() {
            val current = item ?: return
            item = null
            val media = current.media ?: return
            val id = current.guid.ifEmpty { media }
            if (!seen.add(id)) return
            val explicit = current.explicit.ifEmpty { channelExplicit }.lowercase()
            episodes.add(
                PodcastEpisode(
                    id = id,
                    title = current.title.ifEmpty { media.substringAfterLast('/') },
                    summary = current.summary.take(2_000).ifEmpty { null },
                    published = date(current.date),
                    duration = duration(current.duration),
                    mediaUrl = media,
                    isVideo = isVideo(current.type, media),
                    artworkUrl = current.artwork,
                    isExplicit = explicit == "yes" || explicit == "true" || explicit == "explicit",
                ),
            )
        }
    }

    private val audio = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "flac", "wav")
    private val video = setOf("mp4", "m4v", "mov", "webm", "mkv")

    private fun extension(url: String) =
        url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase()

    fun isPlayable(type: String, url: String) =
        type.startsWith("audio/") || type.startsWith("video/") || extension(url).let { it in audio || it in video }

    fun isVideo(type: String, url: String) = when {
        type.startsWith("video/") -> true
        type.startsWith("audio/") -> false
        else -> extension(url) in video
    }

    fun webUrl(text: String?): String? {
        val clean = text?.trim().orEmpty()
        val lower = clean.lowercase()
        return if (lower.startsWith("https://") || lower.startsWith("http://")) clean else null
    }

    /** "3725", "62:05" of "1:02:05", in seconden. */
    fun duration(text: String): Long? {
        val parts = text.split(':')
        if (parts.size > 3) return null
        var total = 0.0
        for (part in parts) {
            val value = part.trim().toDoubleOrNull() ?: return null
            if (value < 0 || !value.isFinite()) return null
            total = total * 60 + value
        }
        return total.toLong().takeIf { it > 0 }
    }

    /** De datumvormen die in feeds voorkomen, in milliseconden. */
    fun date(text: String): Long? {
        if (text.isEmpty()) return null
        for (pattern in listOf(
            "EEE, d MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm:ss zzz",
            "d MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm Z",
            "yyyy-MM-dd'T'HH:mm:ssX",
        )) {
            val position = ParsePosition(0)
            val parsed = SimpleDateFormat(pattern, Locale.US).parse(text, position)
            if (parsed != null && position.index == text.length) return parsed.time
        }
        return null
    }

    /** Beschrijvingen staan vaak als HTML in de feed; de app toont platte tekst. */
    fun plainText(html: String): String {
        var text = html.replace(Regex("(?i)<br\\s*/?>|</p>|</li>"), "\n").replace(Regex("<[^>]+>"), "")
        for ((entity, character) in listOf(
            "&nbsp;" to " ",
            "&lt;" to "<",
            "&gt;" to ">",
            "&quot;" to "\"",
            "&#39;" to "'",
            "&apos;" to "'",
            "&amp;" to "&",
        )) {
            text = text.replace(entity, character)
        }
        return text.replace(Regex("\n{3,}"), "\n\n").trim()
    }
}
