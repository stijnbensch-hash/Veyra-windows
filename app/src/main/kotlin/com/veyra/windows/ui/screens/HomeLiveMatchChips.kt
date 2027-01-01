package com.veyra.windows.ui.screens

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.personal.NowDismissals
import com.veyra.windows.data.sports.SportsFormat
import com.veyra.windows.data.sports.SportsMatch
import com.veyra.windows.data.sports.SportsTeam
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.headerGlass
import com.veyra.windows.ui.rememberRemoteBitmap

/**
 * De livebalkjes op Home (Apple: `VeyraHomeLiveMatches` + `VeyraHomeLiveMatchCard`): een favoriet
 * team dat nu speelt of binnen [LEAD_MS] begint, hoogstens drie, rechtsonder de klok op de hero
 * (of boven de rijen als er geen hero staat). Een klik start de wedstrijd; rechtsklik geeft het
 * wedstrijdmenu van Apple's `VeyraSportWatchMenu` ("Kijk live" bij een lopende wedstrijd, "Kies
 * zender…") gevolgd door "Vandaag niet tonen" (sleutel `ribbon-sport-<id>`, dezelfde als Apple's
 * `VeyraNowSettings`). "Vanaf het begin" ontbreekt: de Windows-speler kent geen inhaalroute voor
 * sport.
 */
internal object HomeLiveMatches {
    /** Vanaf zoveel milliseconden vóór de aftrap staat een wedstrijd in het balkje (Apple: `VeyraHomeLiveMatches.lead`). */
    const val LEAD_MS = 30 * 60_000L

    /** Hoe vaak de wedstrijden op Home worden opgehaald terwijl er een wedstrijd van je team loopt. */
    const val LIVE_REFRESH_MS = 60_000L

    /** En anders, zoals voorheen: elke vijf minuten. */
    const val IDLE_REFRESH_MS = 300_000L

    /**
     * Apple's `VeyraBentoSportModel` (26 december 2026, `0714b5ee`): een lopende wedstrijd van je
     * team ververst elke minuut, anders is vijf minuten genoeg.
     */
    fun refreshIntervalMs(matches: List<SportsMatch>, favoriteIds: Set<String>, now: Long): Long {
        val live = matches.any { it.phase == SportsMatch.Phase.Live && shows(it, favoriteIds, now) }
        return if (live) LIVE_REFRESH_MS else IDLE_REFRESH_MS
    }

    /** Hoort deze wedstrijd in het balkje? Live, of een van mijn teams dat binnen [LEAD_MS] begint. */
    fun shows(match: SportsMatch, favoriteIds: Set<String>, now: Long): Boolean {
        if (match.home.id !in favoriteIds && match.away.id !in favoriteIds) return false
        if (match.phase == SportsMatch.Phase.Live) return true
        if (match.phase != SportsMatch.Phase.Scheduled) return false
        val wait = match.date - now
        return wait > 0 && wait <= LEAD_MS
    }

    /** Live eerst, dan wat zo begint (Apple: `VeyraHomeLiveMatches.ordered`). */
    fun ordered(matches: List<SportsMatch>, favoriteIds: Set<String>, now: Long): List<SportsMatch> =
        matches.filter { shows(it, favoriteIds, now) }
            .sortedWith(compareBy<SportsMatch> { if (it.phase == SportsMatch.Phase.Live) 0 else 1 }.thenBy { it.date })
}

/** De sleutel waaronder een livebalkje weggezet wordt (Apple: `ribbon-sport-<event.id>`). */
internal fun liveMatchChipKey(match: SportsMatch): String = "ribbon-sport-${match.id}"

/** Hoogstens zoveel balkjes onder elkaar (Apple: `VeyraHomeLiveMatchCard.shown`). */
private const val LIVE_MATCH_SHOWN = 4

@Composable
internal fun HomeLiveMatchChips(
    matches: List<SportsMatch>,
    favoriteIds: Set<String>,
    now: Long,
    hideScores: Boolean,
    dismissedIds: Collection<String>,
    snoozedUntil: Map<String, Long>,
    onPlay: (SportsMatch) -> Unit,
    /** "Kies zender…" (Apple: `VeyraSportWatchMenu`, `onPlay(event, .chooseChannel)`). */
    onChooseChannel: ((SportsMatch) -> Unit)? = null,
    onDismiss: ((SportsMatch) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val shown = remember(matches, favoriteIds, now, dismissedIds, snoozedUntil) {
        HomeLiveMatches.ordered(matches, favoriteIds, now)
            .filterNot { NowDismissals.isHidden(dismissedIds, snoozedUntil, liveMatchChipKey(it), now) }
    }
    if (shown.isEmpty()) return
    // Naast elkaar op één rij (Apple: `VeyraHomeLiveMatchCard`, 31 december 2026; eerder onder
    // elkaar rechts). Wat niet in de breedte past telt het laatste balkje als "+n".
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        shown.take(LIVE_MATCH_SHOWN).forEachIndexed { index, match ->
            val more = if (index == LIVE_MATCH_SHOWN - 1) shown.size - LIVE_MATCH_SHOWN else 0
            val chip = @Composable {
                LiveMatchChip(
                    match = match,
                    hideScores = hideScores,
                    more = more,
                    onClick = { onPlay(match) },
                )
            }
            val live = match.phase == SportsMatch.Phase.Live
            val choose = onChooseChannel
            val dismiss = onDismiss
            ContextMenuArea(
                items = {
                    buildList {
                        // Apple's `VeyraSportWatchMenu`: "Kijk live" alleen bij een lopende wedstrijd,
                        // "Kies zender…" altijd, en daarna het wegzetten van Apple's balkje.
                        if (live) add(ContextMenuItem("Kijk live") { onPlay(match) })
                        if (choose != null) add(ContextMenuItem("Kies zender…") { choose(match) })
                        if (dismiss != null) add(ContextMenuItem("Vandaag niet tonen") { dismiss(match) })
                    }
                },
                enabled = live || choose != null || dismiss != null,
            ) {
                chip()
            }
        }
    }
}

/**
 * Eén balkje (Apple's `label(_:more:)`): het rode bolletje met de minuut of "LIVE" (of de aftrap
 * in cyaan), de clublogo's of korte namen, de stand ertussen en "+n" als er meer wedstrijden zijn.
 * Hetzelfde glas als de meldingsbalken (Apple: `veyraNoticeGlass`); live houdt daarbovenop de
 * rode rand (W1617/W1618).
 */
@Composable
private fun LiveMatchChip(
    match: SportsMatch,
    hideScores: Boolean,
    more: Int,
    onClick: () -> Unit,
) {
    val live = match.phase == SportsMatch.Phase.Live
    val capsule = RoundedCornerShape(50)
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            // Hetzelfde glas als de meldingsbalken, in de vorm van het balkje; live houdt de rode rand.
            .clip(capsule)
            .background(Color.Black.copy(alpha = 0.40f), capsule)
            .headerGlass(capsule)
            .then(
                if (live) {
                    Modifier.border(1.5.dp, VeyraColors.red.copy(alpha = 0.85f), capsule)
                } else {
                    Modifier
                },
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (live) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(VeyraColors.red))
            val minute = match.detail.trim()
            Text(
                text = if (!hideScores && minute.isNotEmpty()) minute else "LIVE",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = if (!hideScores && minute.isNotEmpty()) FontWeight.SemiBold else FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
        } else {
            Text(
                text = SportsFormat.time(match.date),
                color = VeyraColors.cyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
        }
        TeamBadge(match.home)
        Text(
            text = if (live && !hideScores) {
                "${match.homeScore ?: "–"} - ${match.awayScore ?: "–"}"
            } else {
                "–"
            },
            color = if (live && !hideScores) Color.White else Color.White.copy(alpha = 0.7f),
            fontSize = 15.sp,
            fontWeight = if (live && !hideScores) FontWeight.ExtraBold else FontWeight.SemiBold,
            maxLines = 1,
        )
        TeamBadge(match.away)
        if (more > 0) {
            Text(
                text = "+$more",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/** Het clublogo (22 punten) of, zonder logo, de korte naam (Apple's `badge(_:name:symbol:)`). */
@Composable
private fun TeamBadge(team: SportsTeam) {
    val url = team.logoUrl
    val bitmap = rememberRemoteBitmap(url?.takeIf { it.isNotBlank() })
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = team.name,
            modifier = Modifier.size(22.dp),
            contentScale = ContentScale.Fit,
        )
    } else {
        Text(
            text = team.abbreviation.ifBlank { team.name.take(3).uppercase() },
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
