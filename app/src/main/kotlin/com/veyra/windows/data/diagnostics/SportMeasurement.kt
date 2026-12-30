package com.veyra.windows.data.diagnostics

import com.veyra.windows.data.kronix.KronixHealthReply
import com.veyra.windows.data.sports.SportCategory
import com.veyra.windows.data.sports.SportsMatch
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId

/**
 * De tellers van één sportavond (Apple: `VeyraSportTally`; Google TV: `SportTally`; server: `sportmetrics`, contract 1.1.0).
 *
 * Alleen wat Windows echt kan meten staat hierin. ESPN zegt niet wanneer een doelpunt viel, dus hoe laat een melding kwam blijft
 * "niet gemeten" ([goalsUnmeasured]) in plaats van "op tijd". Om dezelfde reden is er geen teller voor een verouderde stand.
 */
@Serializable
data class SportTally(
    /** Het begin van de dag waarop deze avond viel. */
    val day: Long,
    val sessions: Int = 1,
    val cardsSeen: Int = 0,
    /** Een kaart waarvan de teams geen naam hebben: niet te controleren, en dat is niet hetzelfde als goed. */
    val unverifiable: Int = 0,
    /** Een stand bij een wedstrijd die niet begonnen is. */
    val imaginaryScore: Int = 0,
    val goals: Int = 0,
    val goalsInSource: Int = 0,
    val goalsMissed: Int = 0,
    val goalsUnmeasured: Int = 0,
    val reminders: Int = 0,
    val remindersLate: Int = 0,
    val remindersMissed: Int = 0,
) {
    val measuredAnything: Boolean get() = cardsSeen > 0 || goals > 0 || reminders > 0

    operator fun plus(other: SportTally) = SportTally(
        day = minOf(day, other.day),
        sessions = sessions + other.sessions,
        cardsSeen = cardsSeen + other.cardsSeen,
        unverifiable = unverifiable + other.unverifiable,
        imaginaryScore = imaginaryScore + other.imaginaryScore,
        goals = goals + other.goals,
        goalsInSource = goalsInSource + other.goalsInSource,
        goalsMissed = goalsMissed + other.goalsMissed,
        goalsUnmeasured = goalsUnmeasured + other.goalsUnmeasured,
        reminders = reminders + other.reminders,
        remindersLate = remindersLate + other.remindersLate,
        remindersMissed = remindersMissed + other.remindersMissed,
    )
}

/** De vorm van één inzending en wat een antwoord betekent. */
object SportUpload {
    const val PATH = "v1/ai/sport/metrics"
    private const val CONTRACT = "1.1.0"
    private const val NAMESPACE = "veyra.sport.submission.v1"

    fun body(tally: SportTally): String = JSONObject()
        .put("contract", CONTRACT)
        .put("platform", TechnicalEventContract.PLATFORM)
        .put("submission", submission(tally))
        .put("sessions", tally.sessions)
        .put("cards_seen", tally.cardsSeen)
        .put("wrong_match", 0)
        .put("wrong_competition", 0)
        .put("unverifiable", tally.unverifiable)
        .put("imaginary_score", tally.imaginaryScore)
        .put("expired_as_shown", 0)
        .put("goals", tally.goals)
        .put("goals_in_source", tally.goalsInSource)
        .put("goals_missed", tally.goalsMissed)
        .put("goals_late", 0)
        .put("goals_unmeasured", tally.goalsUnmeasured)
        .put("goal_latency_median_ms", 0)
        .put("reminders", tally.reminders)
        .put("reminders_late", tally.remindersLate)
        .put("reminders_missed", tally.remindersMissed)
        .toString()

    /** Dezelfde avonden geven altijd hetzelfde nummer, zodat een herhaalde verzending geen tweede meting wordt. */
    fun submission(tally: SportTally): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(NAMESPACE.toByteArray())
        digest.update(0)
        digest.update(TechnicalEventContract.PLATFORM.toByteArray())
        digest.update(0)
        digest.update(tally.toString().toByteArray())
        val bytes = digest.digest().copyOf(16)
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x80).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
        val hex = bytes.joinToString("") { "%02x".format(it) }
        return listOf(hex.substring(0, 8), hex.substring(8, 12), hex.substring(12, 16), hex.substring(16, 20), hex.substring(20)).joinToString("-")
    }

    /** Of de server deze avonden heeft gezien, goed of fout; bij een storing blijven ze staan. */
    fun settled(status: Int): Boolean = status in setOf(200, 201, 400, 422)

    fun waitMs(status: Int, retryAfterSeconds: Long?): Long = when (status) {
        200, 201, 400, 422 -> 0L
        401, 403 -> 300_000L
        404, 405, 501 -> 6 * 3_600_000L
        429 -> (retryAfterSeconds ?: 30L).coerceIn(1L, 3600L) * 1000L
        else -> 600_000L
    }
}

/**
 * Houdt één sportavond bij (Apple: `VeyraSportMeter`; Google TV: `SportMeasurementCenter`): welke kaarten er stonden, of elk doelpunt van
 * een favoriet zijn melding kreeg en of de melding voor de aftrap op tijd was. Nooit welke teams of wedstrijden dat waren.
 *
 * De dag is de grens en niet hoe vaak de app open ging. Pas een afgesloten avond gaat weg, onder "Metingen delen" en met een
 * Kronix-koppeling; het register `sport-metingen.json` bewaart er veertig.
 */
object SportMeasurementCenter {
    private const val KEEP = 40

    /** Een balk die na een minuut niet in beeld kwam, komt niet meer. */
    private const val GOAL_SETTLE_MS = 60_000L

    /** Een ronde duurt drie kwart minuut; pas daarna is een melding te laat. */
    private const val REMINDER_SLACK_MS = 60_000L

    private class Planned(val kickoff: Long, val leadMs: Long)

    private val json = Json { ignoreUnknownKeys = true }
    private var file: Path? = null
    private var enabled = false
    private var evening: SportTally? = null
    private val cards = HashSet<String>()
    private val goals = ArrayList<Pair<String, Long>>()
    private val planned = HashMap<String, Planned>()
    private var waitUntil = 0L

    @Synchronized
    fun configure(register: Path, on: Boolean) {
        file = register
        enabled = on
        if (!on) {
            evening = null
            forgetDetails()
            runCatching { Files.deleteIfExists(register) }
        }
    }

    fun dayOf(at: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(at).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

    /** Eén kaart zoals hij op het scherm staat. Per avond telt een kaart één keer, hoe vaak hij ook opnieuw getekend wordt. */
    @Synchronized
    fun noteCard(match: SportsMatch, now: Long = System.currentTimeMillis()) {
        val tally = tonight(now) ?: return
        if (!cards.add(match.id)) return
        val named = match.home.name.isNotBlank() && match.away.name.isNotBlank()
        val shown = match.showsScore && !match.homeScore.isNullOrBlank() && !match.awayScore.isNullOrBlank()
        // De bron zegt dat er gespeeld wordt terwijl de aftrap nog moet komen; een kwartier speling voor een vroege start.
        val tooEarly = shown && match.date - now > 15 * 60_000L
        evening = tally.copy(
            cardsSeen = tally.cardsSeen + 1,
            unverifiable = tally.unverifiable + if (named) 0 else 1,
            imaginaryScore = tally.imaginaryScore + if (tooEarly) 1 else 0,
        )
        save(now)
    }

    /**
     * Een favoriet scoorde: [scored] is hoeveel er sinds de vorige ronde bij kwam. Een basketbalploeg scoort de hele tijd en telt niet
     * mee, en zes of zeven punten in American football zijn samen één score.
     */
    @Synchronized
    fun goalDetected(match: SportsMatch, scored: Int, now: Long = System.currentTimeMillis()) {
        val sport = match.league.sport
        if (scored <= 0 || sport == SportCategory.Basketball) return
        val tally = tonight(now) ?: return
        goals += match.id to now
        evening = tally.copy(
            goals = tally.goals + 1,
            goalsInSource = tally.goalsInSource + if (sport == SportCategory.Football) scored else 1,
        )
        save(now)
    }

    /** De balk van deze wedstrijd kwam echt in beeld. */
    @Synchronized
    fun goalShown(matchId: String, now: Long = System.currentTimeMillis()) {
        val index = goals.indexOfFirst { it.first == matchId }
        if (index < 0) return
        goals.removeAt(index)
        val tally = tonight(now) ?: return
        evening = tally.copy(goalsUnmeasured = tally.goalsUnmeasured + 1)
        save(now)
    }

    /** Een wedstrijd waarvoor straks een melding hoort te komen; alleen als dat moment nog niet voorbij is. */
    @Synchronized
    fun reminderPlanned(matchId: String, kickoff: Long, leadMs: Long, now: Long = System.currentTimeMillis()) {
        if (!enabled || kickoff - now <= leadMs) return
        planned[matchId] = Planned(kickoff, leadMs)
    }

    @Synchronized
    fun reminderShown(matchId: String, now: Long = System.currentTimeMillis()) {
        val plan = planned.remove(matchId) ?: return
        val tally = tonight(now) ?: return
        val missed = now >= plan.kickoff
        val late = !missed && now - (plan.kickoff - plan.leadMs) > REMINDER_SLACK_MS
        evening = tally.copy(
            reminders = tally.reminders + 1,
            remindersLate = tally.remindersLate + if (late) 1 else 0,
            remindersMissed = tally.remindersMissed + if (missed) 1 else 0,
        )
        save(now)
    }

    /** De avond van dit moment; is het intussen een andere dag, dan sluit de vorige. `null` als er niet gemeten wordt. */
    private fun tonight(now: Long): SportTally? {
        if (!enabled) return null
        val day = dayOf(now)
        evening?.takeIf { it.day == day }?.let { return it }
        if (evening != null) {
            settle(now)
            write(records().filterNot { it.day == evening?.day } + listOfNotNull(evening))
            forgetDetails()
        }
        // Na een herstart op dezelfde dag gaat de avond verder waar het register stond.
        return (records().firstOrNull { it.day == day } ?: SportTally(day)).also { evening = it }
    }

    /** Wat niet meer in beeld kwam, telt als gemist. */
    private fun settle(now: Long) {
        val tally = evening ?: return
        val lostGoals = goals.count { now - it.second > GOAL_SETTLE_MS }
        goals.removeAll { now - it.second > GOAL_SETTLE_MS }
        val lostReminders = planned.filterValues { it.kickoff <= now }.keys.toList()
        lostReminders.forEach(planned::remove)
        if (lostGoals == 0 && lostReminders.isEmpty()) return
        evening = tally.copy(
            goalsMissed = tally.goalsMissed + lostGoals,
            reminders = tally.reminders + lostReminders.size,
            remindersMissed = tally.remindersMissed + lostReminders.size,
        )
    }

    private fun forgetDetails() {
        cards.clear()
        goals.clear()
        planned.clear()
    }

    private fun save(now: Long) {
        settle(now)
        val current = evening ?: return
        write(records().filterNot { it.day == current.day } + current)
    }

    @Synchronized
    fun records(): List<SportTally> = runCatching {
        val from = file?.takeIf { Files.exists(it) } ?: return emptyList()
        json.decodeFromString<List<SportTally>>(Files.readString(from))
    }.getOrDefault(emptyList())

    private fun write(records: List<SportTally>) {
        val to = file ?: return
        runCatching {
            to.parent?.let { Files.createDirectories(it) }
            Files.writeString(to, json.encodeToString(records.sortedBy { it.day }.takeLast(KEEP)))
        }
    }

    /** Brengt de afgesloten avonden weg als dat mag en er iets te zeggen valt. */
    suspend fun submitIfDue(push: suspend (path: String, body: String, platform: String) -> KronixHealthReply?) {
        val now = System.currentTimeMillis()
        val closed = synchronized(this) {
            if (!enabled || now < waitUntil) return
            tonight(now)
            save(now)
            records().filter { it.day < dayOf(now) }
        }
        val measured = closed.filter { it.measuredAnything }
        if (measured.isEmpty()) return
        val reply = try {
            push(SportUpload.PATH, SportUpload.body(measured.reduce(SportTally::plus)), TechnicalEventContract.PLATFORM) ?: return
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            KronixHealthReply(0)
        }
        synchronized(this) {
            waitUntil = now + SportUpload.waitMs(reply.status, reply.retryAfterSeconds)
            val sent = closed.map { it.day }.toSet()
            if (SportUpload.settled(reply.status)) write(records().filterNot { it.day in sent })
        }
        if (reply.status == 422) AppHealthLog.warn("sportmeting geweigerd", "sport")
    }
}
