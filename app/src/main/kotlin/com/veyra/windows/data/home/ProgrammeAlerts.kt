package com.veyra.windows.data.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.iptv.GuideLogic
import com.veyra.windows.data.iptv.IptvChannel
import com.veyra.windows.data.iptv.IptvChannelOverrides
import com.veyra.windows.data.iptv.IptvProgramme
import com.veyra.windows.data.iptv.IptvRepository
import com.veyra.windows.data.iptv.IptvStore
import com.veyra.windows.data.iptv.RepeatRule
import com.veyra.windows.data.personal.WatchMemoryStore
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.headerGlass
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Een uitzending van iets wat je volgt, met de begintijd uit de gids (Apple: `VeyraProgrammeStart`).
 */
data class ProgrammeStart(
    /** Het id uit de gids: `<zender>|<begintijd>|<titel>`. */
    val id: String,
    /** Genormaliseerde titel (`GuideLogic.followKey`). */
    val key: String,
    val title: String,
    val subtitle: String = "",
    val channelId: String,
    val channelName: String,
    val channelLogoUrl: String? = null,
    val imageUrl: String? = null,
    val start: Long,
    val end: Long,
    val season: Int? = null,
    val episode: Int? = null,
    val isFavorite: Boolean = false,
    val isPinned: Boolean = true,
) {
    /** Hetzelfde id als de kaart "NU OP TV": na de melding vooraf komt die er niet nog eens achteraan. */
    val alertId: String get() = "ribbon-tv-$id"
}

/** Een zender met haar gids, voor het verzamelen van begintijden (Apple: `VeyraProgrammeAlerts.Channel`). */
data class ProgrammeAlertChannel(
    val id: String,
    val name: String,
    val logoUrl: String?,
    val isFavorite: Boolean,
    val isSports: Boolean,
    val programmes: List<IptvProgramme>,
)

/**
 * De zuivere regels voor "dit programma begint zo" (Apple: `VeyraProgrammeAlertRule`), zodat ze te
 * toetsen zijn zonder Compose of netwerk.
 */
object ProgrammeAlertRule {
    /** Zo lang na het begin mag de melding nog ("Begint nu"), bijvoorbeeld omdat er een andere balk stond. */
    const val GRACE_MS = 60_000L
    /** Zo ver vooruit worden begintijden klaargezet. */
    const val HORIZON_MS = 14 * 3_600_000L
    /** Dezelfde uitzending op een tweede zender (HD-variant, "+1") binnen deze tijd is geen nieuwe melding. */
    const val RERUN_WINDOW_MS = 3 * 3_600_000L

    /** Wat je volgt: zelf gekozen (vastgezet), met het TMDB-id als dat bekend is. */
    data class Wanted(val isPinned: Boolean, val tmdbId: Long? = null)

    /**
     * De begintijden waarvoor een melding klaargezet wordt. [airings] mag ook uitzendingen bevatten
     * die al lopen of net voorbij zijn: daaraan is te zien dat iets een vervolg of een herhaling is.
     */
    fun upcoming(airings: List<ProgrammeStart>, now: Long): List<ProgrammeStart> {
        val result = ArrayList<ProgrammeStart>()
        for (group in airings.groupBy { it.key }.values) {
            val sorted = group.sortedWith(
                compareBy<ProgrammeStart>({ it.start }, { if (it.isFavorite) 0 else 1 }, { it.channelId }),
            )
            val kept = ArrayList<ProgrammeStart>()
            for (candidate in sorted) {
                if (candidate.start <= now - GRACE_MS || candidate.start >= now + HORIZON_MS) continue
                // Meteen aansluitend op dezelfde zender (een dubbele aflevering): je zit er al in.
                val continues = sorted.any {
                    it.channelId == candidate.channelId && it.start < candidate.start &&
                        it.end >= candidate.start - 120_000L
                }
                // Dezelfde uitzending liep of begint al op een andere zender.
                val rerun = sorted.any {
                    it.channelId != candidate.channelId && it.start < candidate.start &&
                        it.start > candidate.start - RERUN_WINDOW_MS && isSameEpisode(it, candidate)
                } || kept.any {
                    it.channelId != candidate.channelId && it.start == candidate.start && isSameEpisode(it, candidate)
                }
                if (continues || rerun) continue
                kept += candidate
            }
            result += kept
        }
        return result.sortedWith(compareBy<ProgrammeStart>({ it.start }, { it.id }))
    }

    /** Zonder gegevens die iets anders zeggen is het dezelfde aflevering. */
    private fun isSameEpisode(lhs: ProgrammeStart, rhs: ProgrammeStart): Boolean {
        val a = lhs.season
        val b = lhs.episode
        val c = rhs.season
        val d = rhs.episode
        if (a != null && b != null && c != null && d != null) return a == c && b == d
        if (lhs.subtitle.isNotEmpty() && rhs.subtitle.isNotEmpty()) return lhs.subtitle == rhs.subtitle
        return true
    }

    /** De uitzending waarvoor nú een balk hoort te komen: vanaf [leadMs] vóór het begin tot een minuut erna. */
    fun due(starts: List<ProgrammeStart>, now: Long, leadMs: Long, shown: Set<String>): ProgrammeStart? =
        starts
            .filter {
                it.alertId !in shown && it.start - now <= leadMs + 1_000L && now - it.start <= GRACE_MS
            }
            .minWithOrNull(compareBy<ProgrammeStart>({ if (it.isPinned) 0 else 1 }, { it.start }, { it.id }))

    /** Wanneer de eerstvolgende melding hoort af te gaan; `null` als er niets meer komt. */
    fun nextFire(starts: List<ProgrammeStart>, now: Long, leadMs: Long, shown: Set<String>): Long? =
        starts
            .filter { it.alertId !in shown }
            .map { it.start - leadMs }
            .filter { it > now }
            .minOrNull()

    /** Hoeveel minuten het nog duurt, op het moment van tonen. Nul = het begint nu. */
    fun minutes(until: Long, now: Long): Int =
        maxOf(0, ((until - now) / 60_000.0).roundToInt())

    /** De uitzendingen van je zenders die bij [wanted] horen, uit de volledige gids. */
    fun collect(
        channels: List<ProgrammeAlertChannel>,
        wanted: Map<String, Wanted>,
        now: Long,
    ): List<ProgrammeStart> {
        if (wanted.isEmpty()) return emptyList()
        val airings = ArrayList<ProgrammeStart>()
        val from = now - RERUN_WINDOW_MS
        val until = now + HORIZON_MS
        for (channel in channels) {
            for (programme in channel.programmes) {
                if (programme.end <= from || programme.start >= until) continue
                var key = GuideLogic.followKey(programme.title)
                if (key !in wanted) {
                    // "Familie (herhaling)" hoort bij "Familie".
                    val clean = RepeatRule.cleanTitle(programme.title)
                    if (clean == programme.title) continue
                    key = GuideLogic.followKey(clean)
                }
                val want = wanted[key] ?: continue
                if (NewOnChannelsRule.isFiller(programme.title)) continue
                // Op een sportzender alleen wat je zelf koos: een serietitel is daar vaak iets anders.
                if (!want.isPinned && channel.isSports) continue
                airings += ProgrammeStart(
                    id = programme.id,
                    key = key,
                    title = programme.title,
                    subtitle = programme.subtitle,
                    channelId = channel.id,
                    channelName = channel.name,
                    channelLogoUrl = channel.logoUrl,
                    imageUrl = programme.iconUrl,
                    start = programme.start,
                    end = programme.end,
                    season = programme.season,
                    episode = programme.episode,
                    isFavorite = channel.isFavorite,
                    isPinned = want.isPinned,
                )
            }
        }
        return upcoming(airings, now)
    }
}

/** De gids en zenders waaruit de begintijden kwamen, zodat een tik op de balk de zender kan starten. */
data class ProgrammeGuideSnapshot(
    val starts: List<ProgrammeStart>,
    val channels: Map<String, IptvChannel>,
    val programmes: Map<String, List<IptvProgramme>>,
)

/**
 * Verzamelt de begintijden van wat je volgt (Apple: `VeyraProgrammeAlerts.update`). Zowel wat je op
 * Home in de gids volgt (`WatchMemoryStore`, vastgezet) als wat je in Live tv volgt
 * (`IptvStore.followedTitles`).
 */
suspend fun loadProgrammeGuide(
    store: IptvStore,
    repository: IptvRepository,
    watchMemory: WatchMemoryStore?,
    privacy: PrivacyGate?,
    now: Long = System.currentTimeMillis(),
): ProgrammeGuideSnapshot {
    val state = store.state
    val wanted = LinkedHashMap<String, ProgrammeAlertRule.Wanted>()
    fun want(title: String) {
        val key = GuideLogic.followKey(title)
        if (key.isNotEmpty()) wanted.putIfAbsent(key, ProgrammeAlertRule.Wanted(isPinned = true))
    }
    state.followedTitles.forEach(::want)
    watchMemory?.all()?.filter { it.pinned }?.forEach { want(it.title) }
    if (wanted.isEmpty()) return ProgrammeGuideSnapshot(emptyList(), emptyMap(), emptyMap())
    val providers = PrivacyFilter.visibleProviders(state.providers.filter { it.enabled }, privacy)
    if (providers.isEmpty()) return ProgrammeGuideSnapshot(emptyList(), emptyMap(), emptyMap())
    val raw = PrivacyFilter.visibleChannels(repository.allChannels(providers, now = now).channels, privacy)
    val channels = raw.map { IptvChannelOverrides.apply(it, state) }
    val favourites = state.favoriteChannelIds.toSet()
    val guide = repository.guide(providers, channels, now = now).programmes
    val active = channels.filterNot { it.id in state.hiddenChannelIds }
    val lineup = active.map { channel ->
        val programmes = guide[channel.id].orEmpty()
        ProgrammeAlertChannel(
            id = channel.id,
            name = channel.name,
            logoUrl = channel.logoUrl,
            isFavorite = channel.id in favourites,
            isSports = channel.group.orEmpty().lowercase().contains("sport") ||
                channel.name.lowercase().contains("sport"),
            programmes = programmes,
        )
    }
    val starts = ProgrammeAlertRule.collect(lineup, wanted, now)
    val byId = active.associateBy { it.id }
    val programmeById = active.associate { it.id to guide[it.id].orEmpty() }
    return ProgrammeGuideSnapshot(starts, byId, programmeById)
}

/** Eén balk in beeld: het programma met de zender en het kanaal-logo. */
data class ProgrammeAlert(
    val id: Long,
    val label: String,
    val start: ProgrammeStart,
)

/**
 * Zet de begintijden klaar en toont de balk op het juiste moment (Apple: `VeyraNowAlertBar`'s
 * programma-melding). De titel in de balk is alleen de programmatitel naast het zenderlogo; de
 * zendernaam staat er niet in de tekst.
 */
class ProgrammeAlertCenter {
    var current: ProgrammeAlert? by mutableStateOf(null)
        private set

    private var starts: List<ProgrammeStart> = emptyList()
    private val shown = LinkedHashSet<String>()
    private var nextId = 1L
    private val waiting = ArrayDeque<ProgrammeAlert>()

    /** Nieuwe begintijden uit de gids; de meldingen die al klaarstonden blijven staan. */
    fun update(newStarts: List<ProgrammeStart>) {
        starts = newStarts
        // Wat oud is geworden mag uit de lijst van al-getoonde meldingen weg.
        if (shown.size > 500) {
            val keep = newStarts.mapTo(HashSet()) { it.alertId }
            shown.retainAll(keep)
        }
    }

    fun dismiss(id: Long) {
        if (current?.id == id) current = waiting.removeFirstOrNull()
    }

    /** Sluit de balk die nu staat (na een tik, wanneer de zender start). */
    fun dismissCurrent() {
        current?.let { dismiss(it.id) }
    }

    private fun show(start: ProgrammeStart, now: Long) {
        val minutes = ProgrammeAlertRule.minutes(start.start, now)
        val label = if (minutes > 0) "BEGINT OVER $minutes MIN" else "BEGINT NU"
        val next = ProgrammeAlert(nextId++, label, start)
        if (current == null) {
            current = next
        } else {
            waiting += next
            while (waiting.size > 5) waiting.removeFirst()
        }
    }

    /**
     * De ronde die de balk op tijd laat afgaan: slaapt tot de eerstvolgende begintijd (of tot een
     * nieuwe gids binnen is) en controleert daarnaast elke [TICK_MS] milliseconden.
     */
    suspend fun watch(
        leadMinutes: () -> Int,
        enabled: () -> Boolean,
        suppress: (ProgrammeStart) -> Boolean = { false },
    ) {
        while (true) {
            val now = System.currentTimeMillis()
            val lead = leadMinutes().coerceIn(1, 120) * 60_000L
            if (enabled()) {
                while (true) {
                    val start = ProgrammeAlertRule.due(starts, now, lead, shown) ?: break
                    shown += start.alertId
                    if (suppress(start)) continue
                    show(start, now)
                }
            }
            val at = System.currentTimeMillis()
            val fire = if (enabled()) ProgrammeAlertRule.nextFire(starts, at, lead, shown) else null
            val target = minOf(fire ?: Long.MAX_VALUE, at + TICK_MS)
            delay((target - at).coerceAtLeast(250L))
        }
    }

    private companion object {
        const val TICK_MS = 15_000L
    }
}

/** De meldingsbalk bovenin (Apple: `VeyraNowAlertBar` met `channelLogoURL`), rechts het zenderlogo. */
@Composable
fun ProgrammeAlertOverlay(center: ProgrammeAlertCenter, onOpen: (ProgrammeStart) -> Unit) {
    val current = center.current ?: return
    LaunchedEffect(current.id) {
        delay(12_000)
        center.dismiss(current.id)
    }
    Box(
        modifier = Modifier.fillMaxSize().padding(top = 26.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        val shape = RoundedCornerShape(16.dp)
        Row(
            modifier = Modifier
                // Hetzelfde glas als de kop, met een donkere laag eronder: de balk ligt vaak over een licht beeld.
                .clip(shape)
                .background(Color.Black.copy(alpha = 0.40f), shape)
                .headerGlass(shape)
                .clickable {
                    center.dismissCurrent()
                    onOpen(current.start)
                }
                .padding(horizontal = 22.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Icoon links, tekst gecentreerd tussen de randen, zenderlogo rechts (Apple: `c5b573ad`).
            Icon(
                imageVector = Icons.Filled.Notifications,
                contentDescription = null,
                tint = VeyraColors.cyan,
                modifier = Modifier.size(16.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = current.label,
                    color = VeyraColors.cyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = current.start.title,
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
            if (!current.start.channelLogoUrl.isNullOrBlank()) {
                RemoteImage(
                    url = current.start.channelLogoUrl,
                    contentDescription = current.start.channelName,
                    modifier = Modifier.height(34.dp).widthIn(max = 96.dp),
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
}
