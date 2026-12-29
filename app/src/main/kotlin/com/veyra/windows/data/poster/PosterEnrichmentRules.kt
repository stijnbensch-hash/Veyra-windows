package com.veyra.windows.data.poster

import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Wat het lint bovenaan een poster zegt (Apple: `VeyraPosterRibbon.Kind` in
 * `Shared/Components/PosterEnrichmentDataStore.swift`). Hoogstens één lint per poster.
 */
sealed interface PosterRibbonKind {
    data object InCinema : PosterRibbonKind
    data class Rank(val rank: Int) : PosterRibbonKind
    data object Fresh : PosterRibbonKind
    data object Returning : PosterRibbonKind
    data object Trending : PosterRibbonKind
}

/**
 * De regels achter Posterverrijking, los van netwerk en opslag zodat ze te toetsen zijn:
 * Apple's `PosterEnrichmentDataStore` (trending, bioscoop, "Nieuw") en
 * `VeyraDigitalReleaseRules` (`Shared/Core/Now/VeyraDigitalReleaseRules.swift`).
 */
object PosterEnrichmentRules {
    /** Apple: `isRecentlyReleased` — minder dan 21 dagen geleden uitgebracht. */
    const val FRESH_DAYS = 21L
    /** Apple: alleen de top 10 van de trendinglijst krijgt een ranglint ("#N Vandaag"). */
    const val MAX_RANK_TRENDING = 10
    /** TMDB's `release_dates`-type voor een digitale release. */
    const val DIGITAL_RELEASE_TYPE = 4
    /** Voorkeurslanden voor de digitale releasedatum: Nederland eerst, dan België, dan Amerika. */
    val PREFERRED_COUNTRIES = listOf("NL", "BE", "US")
    /** Apple: `loadTrendingIfNeeded` ververst de lijst na een uur. */
    const val TRENDING_TTL_MS = 3_600_000L
    /** Apple: `recheckUnknown` — een film zonder digitale datum wordt na drie dagen opnieuw gevraagd. */
    const val RECHECK_UNKNOWN_MS = 3 * 86_400_000L
    /** Apple: `recheckUpcoming` — een aangekondigde datum schuift soms een paar dagen op. */
    const val RECHECK_UPCOMING_MS = 86_400_000L
    /** Apple: `keepAfterRelease` — een digitale release die is geweest blijft twee maanden staan. */
    const val KEEP_AFTER_RELEASE_MS = 60 * 86_400_000L
    /** Apple: `keepUnknown` — "nog geen datum" blijft drie weken staan. */
    const val KEEP_UNKNOWN_MS = 21 * 86_400_000L
    /** Apple: `maxRecords` — bovengrens voor de bewaarde lijst. */
    const val MAX_RECORDS = 600

    data class Release(
        val country: String,
        val type: Int,
        val date: LocalDate?,
        val certification: String? = null,
    )

    /** Apple's `VeyraDigitalReleaseRecord`: datum (als TMDB die kent) en moment van laatste controle. */
    data class DigitalRecord(val date: LocalDate?, val checkedAt: Long)

    /** TMDB schrijft "yyyy-MM-dd" of een ISO-tijdstip; de eerste tien tekens zijn de dag. */
    fun parseDate(raw: String?): LocalDate? {
        val text = raw?.trim().orEmpty()
        if (text.length < 10) return null
        return runCatching { LocalDate.parse(text.take(10)) }.getOrNull()
    }

    /** Begin van [date] in UTC, zoals TMDB's releasedatums (middernacht UTC) bedoeld zijn. */
    private fun startOfDayUtc(date: LocalDate): Long =
        date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    /** Apple's `isRecentlyReleased`: uitgegeven in de laatste 21 dagen, niet in de toekomst. */
    fun isFresh(releaseDateRaw: String?, now: Long): Boolean {
        val date = parseDate(releaseDateRaw) ?: return false
        val interval = now - startOfDayUtc(date)
        return interval >= 0 && interval < FRESH_DAYS * 86_400_000L
    }

    /**
     * Apple's `VeyraDigitalReleaseRules.digitalDate`: de vroegste digitale datum per voorkeursland,
     * en onbekende landen als laatste redmiddel.
     */
    fun digitalDate(releases: List<Release>): LocalDate? {
        val digital = releases.filter { it.type == DIGITAL_RELEASE_TYPE }
        if (digital.isEmpty()) return null
        for (country in PREFERRED_COUNTRIES) {
            digital.filter { it.country == country }.mapNotNull { it.date }.minOrNull()?.let { return it }
        }
        return digital.mapNotNull { it.date }.minOrNull()
    }

    /**
     * Apple's `pickCertification`: Nederland eerst, dan de Verenigde Staten, anders de eerste
     * niet-lege classificatie in de volgorde die de bron gaf. Leeg of null = geen classificatie.
     */
    fun pickCertification(entries: List<Pair<String, List<String>>>): String? {
        fun firstValue(country: String): String? =
            entries.firstOrNull { it.first == country }?.second?.firstOrNull { it.isNotBlank() }
        return firstValue("NL")
            ?: firstValue("US")
            ?: entries.flatMap { it.second }.firstOrNull { it.isNotBlank() }
    }

    /** De classificatie van een film uit dezelfde `release_dates` als het digitale releasemerk. */
    fun certification(releases: List<Release>): String? {
        val entries = LinkedHashMap<String, MutableList<String>>()
        releases.forEach { release ->
            val cert = release.certification?.trim().orEmpty()
            if (cert.isNotEmpty()) {
                entries.getOrPut(release.country) { ArrayList() }.add(cert)
            }
        }
        return pickCertification(entries.map { it.key to it.value })
    }

    /** Apple's `isAvailable`: een datum in de toekomst telt niet. */
    fun isAvailable(record: DigitalRecord?, now: Long): Boolean {
        val date = record?.date ?: return false
        return startOfDayUtc(date) <= now
    }

    /** Apple's `shouldRecheck`: alleen aangekondigde of onbekende titels, met hun eigen termijn. */
    fun shouldRecheck(record: DigitalRecord, now: Long): Boolean {
        if (isAvailable(record, now)) return false
        val interval = if (record.date == null) RECHECK_UNKNOWN_MS else RECHECK_UPCOMING_MS
        return now - record.checkedAt >= interval
    }

    /** Apple's `pruned`: oude nietszeggende regels weg, bij te veel de laatst gecontroleerde over. */
    fun pruned(records: Map<Int, DigitalRecord>, now: Long): Map<Int, DigitalRecord> {
        val kept = records.filter { (_, record) ->
            val date = record.date
            if (date == null) {
                now - record.checkedAt < KEEP_UNKNOWN_MS
            } else {
                now - startOfDayUtc(date) < KEEP_AFTER_RELEASE_MS
            }
        }
        if (kept.size <= MAX_RECORDS) return kept
        return kept.entries
            .sortedByDescending { it.value.checkedAt }
            .take(MAX_RECORDS)
            .associate { it.key to it.value }
    }

    /**
     * Welk lint deze titel bovenaan de poster krijgt (Apple's `VeyraPosterRibbon.kind`):
     * bioscoop → rang in de top 10 → nieuw → keert terug (serie) → trending.
     */
    fun ribbon(
        isMovie: Boolean,
        inCinema: Boolean,
        rank: Int?,
        isFresh: Boolean,
        returning: Boolean,
    ): PosterRibbonKind? {
        if (isMovie && inCinema) return PosterRibbonKind.InCinema
        if (rank != null && rank <= MAX_RANK_TRENDING) return PosterRibbonKind.Rank(rank)
        if (isFresh) return PosterRibbonKind.Fresh
        if (!isMovie && returning) return PosterRibbonKind.Returning
        return if (rank == null) null else PosterRibbonKind.Trending
    }
}
