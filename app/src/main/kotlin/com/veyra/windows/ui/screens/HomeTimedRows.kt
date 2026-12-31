package com.veyra.windows.ui.screens

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.runtime.Composable
import com.veyra.windows.data.home.NowTimedGroup
import com.veyra.windows.data.home.NowTimedLogic
import com.veyra.windows.data.home.TimedProgrammeItem
import com.veyra.windows.data.home.TimedProgrammeKind
import com.veyra.windows.data.home.TimedSportItem
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvProgramme
import com.veyra.windows.data.sports.SportsMatch
import com.veyra.windows.ui.NowDismissMenu

/** Eén kaart in een tijdvakrij van Home: een wedstrijd of een tv-uitzending. */
internal sealed interface TimedCard {
    val group: NowTimedGroup
    val dismissalKey: String

    data class Sport(val item: TimedSportItem) : TimedCard {
        override val group: NowTimedGroup get() = item.group
        override val dismissalKey: String get() = item.dismissalKey
    }

    data class Tv(val item: TimedProgrammeItem) : TimedCard {
        override val group: NowTimedGroup get() = item.group
        override val dismissalKey: String get() = item.dismissalKey
    }
}

/**
 * De tijdvakrijen van Apple's Now-pagina (JOUW TEAMS, NU, LATER VANDAAG, ZOJUIST) op Home: een
 * kop van `VeyraNowScreen.header` en daarna de wedstrijden en tv-uitzendingen als brede kaarten.
 * De wedstrijden staan vóór de uitzendingen (Apple geeft live sport een hogere prioriteit dan
 * live tv). Rechtsklik wegzetten gebruikt de eigen sleutel van de kaart (`ribbon-sport-*`,
 * `ribbon-live-*`, `ribbon-tv-*`, `ribbon-missed-*`), dezelfde als Apple's `VeyraNowSettings`.
 */
@Composable
internal fun HomeTimedSection(
    title: String,
    cards: List<TimedCard>,
    now: Long,
    hideScores: Boolean,
    onPlaySport: (SportsMatch) -> Unit,
    onChooseChannel: ((SportsMatch) -> Unit)?,
    onPlayProgramme: (IptvChannel, IptvProgramme, List<IptvProgramme>) -> Unit,
    onDismissNow: ((id: String, snooze: Boolean) -> Unit)?,
) {
    if (cards.isEmpty()) return
    HomeSection(title = title, count = cards.size) {
        HomeRail {
            itemsIndexed(
                items = cards,
                key = { index, card -> "timed:${card.dismissalKey}:$index" },
            ) { _, card ->
                when (card) {
                    is TimedCard.Sport -> TimedSportCard(
                        item = card.item,
                        now = now,
                        hideScores = hideScores,
                        onPlay = onPlaySport,
                        onChooseChannel = onChooseChannel,
                        onDismissNow = onDismissNow,
                    )
                    is TimedCard.Tv -> TimedTvCard(
                        item = card.item,
                        now = now,
                        onPlay = onPlayProgramme,
                        onDismissNow = onDismissNow,
                    )
                }
            }
        }
    }
}

/**
 * Een wedstrijdkaart (Apple: `VeyraNowScreen.ribbonCard` voor een sportitem): de twee teamlogo's
 * in het midden, de stand rechtsonder bij een lopende of afgelopen wedstrijd, het label links
 * boven ("SPORT · LIVE", "SPORT · STRAKS", "SPORT · EINDSTAND"; niet in "Jouw teams") en bij een
 * komende wedstrijd het tijdstip rechts. Rechtsklik: "Kijk live", "Kies zender…", "Niet
 * interessant", "Vandaag niet tonen".
 */
@Composable
private fun TimedSportCard(
    item: TimedSportItem,
    now: Long,
    hideScores: Boolean,
    onPlay: (SportsMatch) -> Unit,
    onChooseChannel: ((SportsMatch) -> Unit)?,
    onDismissNow: ((id: String, snooze: Boolean) -> Unit)?,
) {
    val match = item.match
    val choose = onChooseChannel
    val dismiss = onDismissNow
    ContextMenuArea(
        items = {
            buildList {
                // Apple's `VeyraSportWatchMenu` op een kaart: "Kijk live" bij een lopende wedstrijd
                // en altijd "Kies zender…"; daarna het wegzetten van de kaart.
                if (item.live) add(ContextMenuItem("Kijk live") { onPlay(match) })
                if (choose != null) add(ContextMenuItem("Kies zender…") { choose(match) })
                if (dismiss != null) {
                    add(ContextMenuItem("Niet interessant") { dismiss(item.dismissalKey, false) })
                    add(ContextMenuItem("Vandaag niet tonen") { dismiss(item.dismissalKey, true) })
                }
            }
        },
        enabled = item.live || choose != null || dismiss != null,
    ) {
        WideCard(
            artUrl = null,
            teamLogos = match.home to match.away,
            title = match.rankedTitle,
            subtitle = item.detail,
            // In "Jouw teams" zegt de rijtitel al dat het sport is: daar alleen wat er na de punt
            // komt ("LIVE", "STRAKS", "EINDSTAND"), en anders niets (Apple: `VeyraRibbonItem.cardLabel`,
            // 31 december 2026, `e855b3e5`). In de tijdvakken blijft het hele label staan.
            captionTag = if (item.group == NowTimedGroup.Teams) {
                item.label.substringAfter(" · ", "").takeIf { it.isNotBlank() }
            } else {
                item.label
            },
            captionTagLive = item.live,
            captionTrailing = if (item.live) null else NowTimedLogic.timeText(item.time, now),
            reason = item.reason,
            scoreText = item.scoreText(hideScores),
            backdropIcon = Icons.Filled.SportsSoccer,
            onClick = { onPlay(match) },
        )
    }
}

/**
 * Een tv-kaart (Apple: `VeyraNowScreen.ribbonCard` voor een live- of gemist-uitzending): de
 * zender als logo op de programma-achtergrond, het label ("LIVE NU", "VANDAAG LIVE", "GEMIST"),
 * de resterende tijd of het tijdstip rechts, en de zender in de ondertitel.
 */
@Composable
private fun TimedTvCard(
    item: TimedProgrammeItem,
    now: Long,
    onPlay: (IptvChannel, IptvProgramme, List<IptvProgramme>) -> Unit,
    onDismissNow: ((id: String, snooze: Boolean) -> Unit)?,
) {
    val card = @Composable {
        WideCard(
            artUrl = null,
            logoUrl = item.channel.logoUrl,
            logoFit = true,
            title = item.programme.title,
            subtitle = item.detail,
            captionTag = item.label,
            captionTagLive = item.live,
            captionTrailing = if (item.live) null else NowTimedLogic.timeText(item.time, now),
            reason = item.reason,
            backdropIcon = if (item.kind == TimedProgrammeKind.Missed) Icons.Filled.History else Icons.Filled.LiveTv,
            onClick = { onPlay(item.channel, item.programme, item.programmes) },
        )
    }
    if (onDismissNow == null) {
        card()
    } else {
        NowDismissMenu(
            onDismiss = { onDismissNow(item.dismissalKey, false) },
            onSnooze = { onDismissNow(item.dismissalKey, true) },
        ) {
            card()
        }
    }
}
