package com.veyra.windows.data.sports

import com.veyra.windows.data.settings.VeyraClock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * De sportmodellen van Apple's `Shared/Sports/SportsModels.swift` en `SportsLeagueExtras.swift`,
 * een op een overgenomen voor Windows. De competitielijst (`SportsLeague.all`), de ESPN-velden en
 * de Team-ids (het ESPN-pad als naamruimte, `soccer` voor voetbal) zijn gelijk aan Apple, zodat een
 * favoriet die op een Apple-toestel is gekozen straks ook op Windows hetzelfde team aanwijst.
 */
enum class SportCategory(val displayName: String) {
    Football("Voetbal"),
    AmericanFootball("American Football"),
    Basketball("Basketbal"),
}

data class SportsLeague(
    val id: String,
    val name: String,
    val path: String,
    val sport: SportCategory,
    /** Optionele ESPN `groups`-queryparameter (college-football-conferences). */
    val groups: String? = null,
    /** Optioneel eigen competitielogo; leeg betekent: het logo van ESPN zelf. */
    val logoUrl: String? = null,
    /** Alleen wedstrijden met minstens één team uit de Top 25 (ESPN `curatedRank`). */
    val rankedOnly: Boolean = false,
    /** Alleen na-seizoenswedstrijden (ESPN `season.type == 3`: bowls en play-offs). */
    val postseasonOnly: Boolean = false,
) {
    companion object {
        val all: List<SportsLeague> = listOf(
            SportsLeague("bel.1", "Belgische Pro League", "soccer/bel.1", SportCategory.Football),
            SportsLeague("uefa.champions", "Champions League", "soccer/uefa.champions", SportCategory.Football),
            SportsLeague("uefa.europa", "Europa League", "soccer/uefa.europa", SportCategory.Football),
            SportsLeague("eng.1", "Premier League", "soccer/eng.1", SportCategory.Football),
            SportsLeague("esp.1", "La Liga", "soccer/esp.1", SportCategory.Football),
            SportsLeague("ita.1", "Serie A", "soccer/ita.1", SportCategory.Football),
            SportsLeague("ger.1", "Bundesliga", "soccer/ger.1", SportCategory.Football),
            SportsLeague("fra.1", "Ligue 1", "soccer/fra.1", SportCategory.Football),
            SportsLeague("nfl", "NFL", "football/nfl", SportCategory.AmericanFootball),
            SportsLeague("college-football-acc", "College Football · ACC", "football/college-football", SportCategory.AmericanFootball, groups = "1"),
            SportsLeague("college-football-big12", "College Football · Big 12", "football/college-football", SportCategory.AmericanFootball, groups = "4"),
            SportsLeague("college-football-big-ten", "College Football · Big Ten (B1G)", "football/college-football", SportCategory.AmericanFootball, groups = "5"),
            SportsLeague("college-football-sec", "College Football · SEC", "football/college-football", SportCategory.AmericanFootball, groups = "8"),
            SportsLeague("college-football-pac12", "College Football · Pac-12", "football/college-football", SportCategory.AmericanFootball, groups = "9"),
            SportsLeague("college-football-aac", "College Football · American (AAC)", "football/college-football", SportCategory.AmericanFootball, groups = "151"),
            SportsLeague("college-football-cusa", "College Football · Conference USA", "football/college-football", SportCategory.AmericanFootball, groups = "12"),
            SportsLeague("college-football-mac", "College Football · MAC", "football/college-football", SportCategory.AmericanFootball, groups = "15"),
            SportsLeague("college-football-mwc", "College Football · Mountain West", "football/college-football", SportCategory.AmericanFootball, groups = "17"),
            SportsLeague("college-football-sunbelt", "College Football · Sun Belt", "football/college-football", SportCategory.AmericanFootball, groups = "37"),
            SportsLeague("college-football-top25", "College Football · Top 25", "football/college-football", SportCategory.AmericanFootball, rankedOnly = true),
            SportsLeague("college-football-postseason", "College Football · Bowls & Playoff", "football/college-football", SportCategory.AmericanFootball, groups = "80", postseasonOnly = true),
            SportsLeague("nba", "NBA", "basketball/nba", SportCategory.Basketball),
            SportsLeague("euroleague", "EuroLeague", "basketball/euroleague", SportCategory.Basketball),
        )

        fun byId(id: String): SportsLeague? = all.firstOrNull { it.id == id }

        fun forPath(path: String): List<SportsLeague> = all.filter { it.path == path }

        /**
         * De ESPN-naamruimte van een team-id: voetbalclubs delen in ESPN één id over meerdere
         * competities, dus krijgen alle voetbalpaden `soccer`; de rest gebruikt het pad zelf
         * (`football/nfl`, `basketball/nba`, `football/college-football`).
         */
        fun teamNamespace(path: String): String = if (path.startsWith("soccer/")) "soccer" else path
    }
}

/** Een gele of rode kaart in een live voetbalwedstrijd (uit de ESPN-gebeurtenissen). */
data class SportsCardEvent(
    val id: String,
    val isRed: Boolean,
    /** ESPN-team-id (zonder voorvoegsel), het deel na de laatste dubbele punt van `SportsTeam.id`. */
    val teamId: String,
    val minute: String,
    val player: String,
)

data class SportsTeam(
    val id: String,
    val name: String,
    val abbreviation: String,
    val logoUrl: String? = null,
    /** Clubkleur (RGB) uit de ESPN-teamkleuren als die op een donkere achtergrond werkt. */
    val accentRgb: Int? = null,
) {
    companion object {
        /**
         * Kiest uit de ESPN-kleuren (hex zonder #) de kleur die op een donkere kaart werkt: de
         * hoofdkleur, of anders de tweede als de eerste te donker is (bv. marineblauw), en nooit
         * bijna-wit of grijs. Gelijk aan Apple's `SportsTeam.accent`.
         */
        fun accent(primary: String?, alternate: String?): Int? {
            class Parsed(val r: Double, val g: Double, val b: Double, val rgb: Int) {
                val usable: Boolean
                    get() {
                        val maxC = maxOf(r, g, b)
                        val minC = minOf(r, g, b)
                        val saturation = if (maxC == 0.0) 0.0 else (maxC - minC) / maxC
                        val luminance = 0.299 * r + 0.587 * g + 0.114 * b
                        return luminance >= 0.2 && saturation >= 0.25
                    }
            }
            fun parse(hex: String?): Parsed? {
                if (hex == null || hex.length != 6) return null
                val value = hex.toIntOrNull(16) ?: return null
                val r = ((value shr 16) and 0xFF) / 255.0
                val g = ((value shr 8) and 0xFF) / 255.0
                val b = (value and 0xFF) / 255.0
                return Parsed(r, g, b, value)
            }
            parse(primary)?.takeIf { it.usable }?.let { return it.rgb }
            parse(alternate)?.takeIf { it.usable }?.let { return it.rgb }
            return null
        }
    }
}

data class SportsMatch(
    val id: String,
    val league: SportsLeague,
    /** Epoch millis (UTC). */
    val date: Long,
    val home: SportsTeam,
    val away: SportsTeam,
    val homeScore: String? = null,
    val awayScore: String? = null,
    val phase: Phase = Phase.Scheduled,
    val detail: String = "",
    val venue: String? = null,
    val tvBroadcast: String? = null,
    /** Live down/distance/balbezit (American football, via ESPN `situation`). */
    val situation: String? = null,
    /** Resterende time-outs "thuis–uit" (American football, live), bv. "3–2". */
    val timeouts: String? = null,
    /** Laatste spelactie als tekst (American football, live). */
    val lastPlay: String? = null,
    /** Gele en rode kaarten tot nu toe (voetbal, live). */
    val cards: List<SportsCardEvent> = emptyList(),
    /** Positie op de ranglijst van thuis/uit (alleen college-sporten), bv. 4 voor "#4". */
    val homeRank: Int? = null,
    val awayRank: Int? = null,
    /** Naam van de bowl of play-offronde zoals ESPN die noemt ("Rose Bowl"), als de wedstrijd er een heeft. */
    val bowlName: String? = null,
) {
    enum class Phase { Scheduled, Live, Finished, Postponed }

    val showsScore: Boolean get() = phase == Phase.Live || phase == Phase.Finished

    /** De naam onder de wedstrijd op een kaart: de bowlnaam als ESPN die kent, anders de competitie. */
    val cardCompetition: String get() = bowlName?.takeIf { it.isNotBlank() } ?: league.name

    /**
     * De duur van een wedstrijd per sport (Apple: `SportEvent.init(match:)` in
     * `VeyraBentoAdapters.swift`): American football 200 minuten, basketbal 150, voetbal 110.
     * Daaruit volgt de eindtijd die de zenderkeuze aan de server meegeeft.
     */
    val durationMinutes: Int
        get() = when (league.sport) {
            SportCategory.AmericanFootball -> 200
            SportCategory.Basketball -> 150
            SportCategory.Football -> 110
        }

    /** De verwachte eindtijd: aftrap plus [durationMinutes]. */
    val endDate: Long get() = date + durationMinutes * 60_000L

    val homeLabel: String get() = homeRank?.let { "#$it ${home.name}" } ?: home.name
    val awayLabel: String get() = awayRank?.let { "#$it ${away.name}" } ?: away.name
    val rankedTitle: String get() = "$homeLabel – $awayLabel"

    /** Apple's `SportsMatch.status`: "LIVE · 67'", "AFGELOPEN · FT", of het tijdstip voor een programma. */
    fun statusLabel(zone: ZoneId = ZoneId.systemDefault()): String = when (phase) {
        Phase.Live -> "LIVE · $detail"
        Phase.Finished -> "AFGELOPEN · $detail"
        Phase.Postponed -> detail
        Phase.Scheduled -> SportsFormat.time(date, zone)
    }
}

// MARK: - Stand, nieuws, wedstrijddetail en team

data class SportsStandingRow(
    val id: String,
    val teamId: String,
    val rank: Int,
    val name: String,
    val logoUrl: String?,
    /** Drie kolommen die per sport verschillen (zie `SportsStandingGroup.headers`). */
    val columns: List<String>,
)

data class SportsStandingGroup(
    val id: String,
    val name: String,
    val headers: List<String>,
    val rows: List<SportsStandingRow>,
)

data class SportsNewsItem(
    val id: String,
    val headline: String,
    val summary: String? = null,
    val url: String? = null,
    val imageUrl: String? = null,
)

data class SportsMatchStatRow(
    val id: String,
    val label: String,
    val home: String,
    val away: String,
)

data class SportsMatchPlay(
    val id: String,
    val clock: String,
    val text: String,
    val team: String? = null,
)

data class SportsLineupEntry(
    val id: String,
    val title: String,
    val detail: String,
)

data class SportsLineupGroup(
    val id: String,
    val title: String,
    val entries: List<SportsLineupEntry>,
)

data class SportsHighlight(
    val id: String,
    val headline: String,
    val duration: String? = null,
    val thumbnailUrl: String? = null,
    val videoUrl: String,
)

data class SportsMatchDetail(
    val homeName: String = "",
    val awayName: String = "",
    val stats: List<SportsMatchStatRow> = emptyList(),
    val plays: List<SportsMatchPlay> = emptyList(),
    val lineups: List<SportsLineupGroup> = emptyList(),
    val highlights: List<SportsHighlight> = emptyList(),
    /** "Opstelling" (voetbal) of "Leiders" (andere sporten): bepaalt de kop boven `lineups`. */
    val lineupTitleIsLeaders: Boolean = false,
)

data class SportsTeamGame(
    val id: String,
    val date: Long?,
    val opponent: String,
    val opponentLogo: String? = null,
    val isHome: Boolean,
    val myScore: String? = null,
    val opponentScore: String? = null,
    val won: Boolean? = null,
)

data class SportsRankingEntry(
    val id: String,
    val rank: Int,
    val name: String,
    val logoUrl: String? = null,
    val record: String? = null,
    val points: String? = null,
    val teamId: String = "",
    /** Verschil met de vorige peiling ("+2", "-1", "-" als onveranderd). */
    val trend: String? = null,
)

data class SportsRankingList(
    val id: String,
    val name: String,
    val entries: List<SportsRankingEntry>,
)

// MARK: - Opgeslagen favorieten

/** Een favoriet team zoals Apple's `StoredFavoriteTeam`: id + naam + afkorting + logo. */
@kotlinx.serialization.Serializable
data class StoredFavoriteTeam(
    val id: String,
    val name: String,
    val abbreviation: String,
    val logoUrl: String? = null,
    /**
     * De competitie waarin het team speelt. Apple leidt dat af uit de wedstrijden; op Windows
     * leggen we het vast zodat het teamscherm zijn stand en nieuws kent zonder eerst te zoeken.
     */
    val leagueId: String? = null,
)

// MARK: - Weergavehulpjes

/** Datum- en tijdlabels in dezelfde vorm als Apple's `VeyraHomeFormat` ("Vandaag 20:00", "Morgen 20:00", "za 27 dec · 20:00"). */
object SportsFormat {
    private val locale = Locale.Builder().setLanguage("nl").setRegion("NL").build()

    private val weekdayDayMonth = DateTimeFormatter.ofPattern("EEE d MMM", locale)

    fun time(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).format(VeyraClock.formatter(locale))

    /** "za 27 dec" */
    fun dayShort(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).format(weekdayDayMonth)

    /** "Vandaag", "Morgen", "Gisteren" of "za 27 dec". */
    fun dayName(epochMillis: Long, nowMillis: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
        val day = dayNumber(epochMillis, zone)
        val today = dayNumber(nowMillis, zone)
        return when (day - today) {
            0L -> "Vandaag"
            1L -> "Morgen"
            -1L -> "Gisteren"
            else -> dayShort(epochMillis, zone)
        }
    }

    /** Gelijk aan Apple's `VeyraHomeFormat.when`: "Vandaag 20:00", "Morgen 20:00", "za 27 dec · 20:00". */
    fun whenLabel(epochMillis: Long, nowMillis: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
        val day = dayNumber(epochMillis, zone)
        val today = dayNumber(nowMillis, zone)
        val time = time(epochMillis, zone)
        return when (day - today) {
            0L -> "Vandaag $time"
            1L -> "Morgen $time"
            else -> "${dayShort(epochMillis, zone)} · $time"
        }
    }

    /** Het kalendernummer van de dag in de opgegeven zone (voor dagvergelijkingen en dagnavigatie). */
    fun dayNumber(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate().toEpochDay()

    /** Het begin van de dag (00:00) van [epochMillis] in de zone, als epoch millis. */
    fun startOfDay(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(epochMillis).atZone(zone).truncatedTo(ChronoUnit.DAYS).toInstant().toEpochMilli()

    /** De dag [days] op of neer vanaf de dag van [epochMillis], op 00:00 in de zone. */
    fun shiftDay(epochMillis: Long, days: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(startOfDay(epochMillis, zone)).atZone(zone).plusDays(days).toInstant().toEpochMilli()
}
