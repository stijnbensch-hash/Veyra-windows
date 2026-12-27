package com.veyra.windows.data.iptv

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.text.Normalizer
import java.util.Locale

/**
 * Is dit bij een andere provider dezelfde zender? Port van Apple's `VeyraLiveChannelMatch` via
 * Google TV's `LiveChannelMatch.kt`. Elke provider schrijft het anders: "NL | NPO 1 FHD",
 * "┃NL┃ NPO 1 ᴴᴰ" en "NPO 1" zijn één zender, "NL: Discovery" en "DE: Discovery" niet. Het juiste
 * land weegt zwaarder dan dezelfde naam, zodat "Andere stream" nooit stilletjes een andere taal kiest.
 */
object LiveChannelMatch {
    enum class Quality { Low, Unknown, Ultra, High, Full }

    /** "NL NPO 1" zonder teken ertussen: dat kan gewoon de naam zijn, dus telt alleen als de andere kant hetzelfde land noemt. */
    data class Spaced(val country: String, val name: String)

    /** [country] uit de naam ("NL | …") of anders uit het gids-id ("npo1.nl"); null als de provider niets zegt. */
    data class Identity(
        val name: String,
        val country: String?,
        val guideId: String,
        val quality: Quality,
        val spaced: Spaced?,
    ) {
        val isUsable: Boolean get() = name.length > 1 || guideId.isNotEmpty()
    }

    private val accents = Regex("\\p{Mn}+")
    private val qualityWords = setOf(
        "hd", "fhd", "uhd", "sd", "lq", "4k", "fullhd", "ultrahd", "hdr", "hevc", "h264", "h265",
        "50fps", "60fps", "2160p", "1080p", "1080i", "1080", "720p", "raw", "backup", "rec",
    )
    private val countries = mapOf(
        "nl" to "nl", "ned" to "nl", "be" to "be", "bel" to "be", "vl" to "be", "de" to "de", "ger" to "de",
        "at" to "at", "ch" to "ch", "uk" to "uk", "gb" to "uk", "en" to "uk", "ie" to "ie", "us" to "us",
        "usa" to "us", "ca" to "ca", "au" to "au", "fr" to "fr", "fra" to "fr", "lu" to "lu", "es" to "es",
        "pt" to "pt", "it" to "it", "ita" to "it", "gr" to "gr", "tr" to "tr", "pl" to "pl", "cz" to "cz",
        "sk" to "sk", "hu" to "hu", "ro" to "ro", "bg" to "bg", "hr" to "hr", "rs" to "rs", "al" to "al",
        "dk" to "dk", "se" to "se", "no" to "no", "fi" to "fi", "is" to "is", "ma" to "ma", "ar" to "ar",
        "sr" to "sr",
    )
    /** Zenders die de ene provider vol uitschrijft en de andere kort. */
    private val shortNames = mapOf(
        "investigationdiscovery" to "id",
        "nederland1" to "npo1",
        "nederland2" to "npo2",
        "nederland3" to "npo3",
        "vrt1" to "een",
        "vrtcanvas" to "canvas",
    )

    fun identity(rawName: String, rawGuideId: String? = null): Identity {
        // Alles naar gewone letters: "ᴴᴰ" wordt "hd", "Één" wordt "een". Een plus hoort bij de naam ("Canal+", "Discovery +1").
        val wide = if (rawName.all { it.code < 128 }) rawName else {
            Normalizer.normalize(Normalizer.normalize(rawName, Normalizer.Form.NFKC), Normalizer.Form.NFD).replace(accents, "")
        }
        val text = wide.replace("+", " plus ").lowercase(Locale.ROOT)
        val words = ArrayList<String>()
        var firstEnd = 0
        var secondStart = 0
        var at = 0
        while (at < text.length) {
            if (!text[at].isLetterOrDigit()) {
                at++
                continue
            }
            val from = at
            while (at < text.length && text[at].isLetterOrDigit()) at++
            if (words.isEmpty()) firstEnd = at else if (words.size == 1) secondStart = from
            words += text.substring(from, at)
        }
        var named: String? = null
        var spaced: Spaced? = null
        var rest: List<String> = words
        val code = if (words.size > 1) countries[words[0]] else null
        if (code != null) {
            if (text.substring(firstEnd, secondStart).any { !it.isWhitespace() }) {
                named = code
                rest = words.drop(1)
                if (rest.size > 1 && rest[0] == "vip") rest = rest.drop(1)
            } else {
                spaced = Spaced(code, plain(words.drop(1)))
            }
        }
        val guideId = rawGuideId?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val ending = guideId.split('.').filter { it.isNotEmpty() }
        return Identity(
            name = plain(rest),
            country = named ?: if (ending.size > 1) countries[ending.last()] else null,
            guideId = guideId,
            quality = quality(rest),
            spaced = spaced,
        )
    }

    private fun plain(words: List<String>): String {
        val name = words.filter { it !in qualityWords }.joinToString("")
        return shortNames[name] ?: name
    }

    /** 4K staat onder HD: bij een provider is dat de zwaarste stroom en meestal niet de gekozen zender. */
    private fun quality(words: List<String>): Quality = when {
        words.any { it == "sd" || it == "backup" || it == "lq" } -> Quality.Low
        words.any { it == "4k" || it == "uhd" || it == "ultrahd" || it == "2160p" } -> Quality.Ultra
        words.any { it == "fhd" || it == "fullhd" || it == "1080p" || it == "1080i" || it == "1080" } -> Quality.Full
        words.any { it == "hd" || it == "720p" } -> Quality.High
        else -> Quality.Unknown
    }

    /** Hoe goed deze zender past; null als het een andere zender is. [nearby]: de landen van de kijker. */
    fun score(wanted: Identity, candidate: Identity, nearby: Set<String> = emptySet()): Int? {
        if (wanted.country != null && candidate.country != null && wanted.country != candidate.country) return null
        val sameGuide = wanted.guideId.isNotEmpty() && wanted.guideId == candidate.guideId
        // Providers hangen soms een gids-id aan de verkeerde zender, dus los telt het alleen binnen hetzelfde land.
        val certain = sameName(wanted, candidate)
            ?: return if (sameGuide && wanted.country != null && wanted.country == candidate.country) 60 else null
        var result = (if (certain) 100 else 80) + (if (sameGuide) 60 else 0)
        if (!certain && (candidate.country ?: wanted.country) in nearby) result += 10
        return result + (if (candidate.quality == wanted.quality) 5 else candidate.quality.ordinal)
    }

    /** null: andere naam. true: dezelfde naam en hetzelfde land. false: dezelfde naam, land onbekend. */
    private fun sameName(wanted: Identity, candidate: Identity): Boolean? {
        if (wanted.name.length > 1 && wanted.name == candidate.name) {
            return wanted.country != null && wanted.country == candidate.country
        }
        for ((loose, other) in listOf(wanted.spaced to candidate, candidate.spaced to wanted)) {
            if (loose != null && loose.name.length > 1 && loose.country == other.country && loose.name == other.name) return true
        }
        return null
    }

    /** De landen die bij dit toestel horen, uit de regio en de taal. */
    fun nearby(locale: Locale = Locale.getDefault()): Set<String> {
        val result = HashSet<String>()
        countries[locale.country.lowercase(Locale.ROOT)]?.let { result += it }
        when (locale.language) {
            "nl" -> result += listOf("nl", "be")
            "de" -> result += listOf("de", "at", "ch")
            else -> countries[locale.language]?.let { result += it }
        }
        return result
    }

    /** "Andere stream": dezelfde zender bij elke ingestelde provider, de beste treffer eerst. */
    fun alternatives(current: IptvChannel, all: List<IptvChannel>): List<IptvChannel> {
        val wanted = identity(ChannelMatching.baseName(current.name), current.tvgId)
        if (!wanted.isUsable) return emptyList()
        val nearby = nearby()
        val seen = HashSet<String>().apply { add(current.streamUrl) }
        return all.mapNotNull { channel ->
            score(wanted, identity(ChannelMatching.baseName(channel.name), channel.tvgId), nearby)?.let { it to channel }
        }.sortedByDescending { it.first }.map { it.second }.filter { seen.add(it.streamUrl) }
    }

    /** Dezelfde stroom op de reserve-server van dezelfde provider (host, poort en schema omgewisseld). */
    fun swappingHost(streamUrl: String, backupServer: String): String? {
        val stream = streamUrl.toHttpUrlOrNull() ?: return null
        val backup = backupServer.toHttpUrlOrNull() ?: return null
        return stream.newBuilder().scheme(backup.scheme).host(backup.host).port(backup.port).build().toString()
    }
}
