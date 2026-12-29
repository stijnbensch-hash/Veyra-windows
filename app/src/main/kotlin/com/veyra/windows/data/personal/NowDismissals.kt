package com.veyra.windows.data.personal

import com.veyra.windows.data.CatalogItem
import java.time.Instant
import java.time.ZoneId

/**
 * "Niet interessant" en "Vandaag niet" (Apple: `VeyraNowSettings.dismissedIDs` / `snoozedUntil`
 * en `VeyraNowSettingsStore.dismiss` / `snoozeForToday`): een weggetikte titel blijft uit de
 * aanbevelingen van Home, of komt morgenochtend vroeg terug. Alleen de titelsleutel gaat mee;
 * geen titel, geen account.
 */
object NowDismissals {
    /** De sleutel waaronder een titel weggetikt wordt: "tmdb:movie:603" of "tmdb:tv:1399", anders de titelsleutel. */
    fun id(item: CatalogItem): String = TitleKey.contentId(TitleKey.of(item)) ?: TitleKey.of(item)

    /** De sleutel van een "Verder kijken"-kaart (Apple: `ribbon-continue-<id>`). */
    fun continueId(contentId: String): String = "ribbon-continue-$contentId"

    /** De sleutel van een "Binnenkort"-kaart (Apple: `ribbon-upcoming-<id>`). */
    fun upcomingId(titleKey: String): String = "ribbon-upcoming-$titleKey"

    /** "Niet interessant" blijft weg; "Vandaag niet" tot het begin van de volgende kalenderdag. */
    fun isHidden(dismissedIds: Collection<String>, snoozedUntil: Map<String, Long>, id: String, now: Long): Boolean {
        if (id in dismissedIds) return true
        val until = snoozedUntil[id] ?: return false
        return until > now
    }

    /** Hoeveel titels er nu weggetikt zijn, voor "Weggetikte items terugzetten" in Instellingen. */
    fun activeCount(dismissedIds: Collection<String>, snoozedUntil: Map<String, Long>, now: Long): Int {
        val dismissed = dismissedIds.toSet()
        return dismissed.size + snoozedUntil.count { (id, until) -> until > now && id !in dismissed }
    }

    /** "Niet interessant": blijvend weg, en een eerder uitstel vervalt. */
    fun dismiss(
        dismissedIds: List<String>,
        snoozedUntil: Map<String, Long>,
        id: String,
    ): Pair<List<String>, Map<String, Long>> =
        (if (id in dismissedIds) dismissedIds else dismissedIds + id) to (snoozedUntil - id)

    /**
     * "Interessant" (Apple: `VeyraHeroSpotlightController.restore` / `VeyraTasteProfile.recordInterest(true)`):
     * haalt de titel uit de weggetik-lijst en uit een lopend uitstel, zodat hij weer voorgesteld mag worden.
     */
    fun restore(
        dismissedIds: List<String>,
        snoozedUntil: Map<String, Long>,
        id: String,
    ): Pair<List<String>, Map<String, Long>> =
        dismissedIds.filterNot { it == id } to (snoozedUntil - id)

    /**
     * "Vandaag niet": komt morgenochtend vroeg terug. Telt één kalenderdag in [zone] (Apple:
     * `snoozeForToday`, DST-safe) in plaats van een vaste 24 uur.
     */
    fun snoozeForToday(
        snoozedUntil: Map<String, Long>,
        id: String,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Map<String, Long> {
        val tomorrow = Instant.ofEpochMilli(now)
            .atZone(zone)
            .toLocalDate()
            .plusDays(1)
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()
        return snoozedUntil + (id to tomorrow)
    }

    /** Verwijdert uitstellen die voorbij zijn; die titels mogen weer voorgesteld worden. */
    fun prune(snoozedUntil: Map<String, Long>, now: Long): Map<String, Long> =
        snoozedUntil.filterValues { it > now }

    /** De titels die nu voorgesteld mogen worden (Apple: `isHidden(id, now:)` op elk item). */
    fun <T> visible(
        items: List<T>,
        dismissedIds: Collection<String>,
        snoozedUntil: Map<String, Long>,
        id: (T) -> String,
        now: Long,
    ): List<T> = items.filterNot { isHidden(dismissedIds, snoozedUntil, id(it), now) }
}
