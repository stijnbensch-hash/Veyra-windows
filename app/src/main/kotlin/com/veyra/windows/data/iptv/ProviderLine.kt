package com.veyra.windows.data.iptv

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Eén verbinding per aanbieder, voor de hele app (Apple: `ProviderLine`).
 *
 * Een IPTV-abonnement laat vaak maar één verbinding toe en een aanbieder blokkeert wie er meer opent. Elke speler opent zijn
 * zender of film daarom via deze ene deur. Er is één kijkbeurt tegelijk, en een volgende stroom gaat pas open als de vorige
 * dicht is, met een korte rust erna. Sluit de vorige niet op tijd, dan gaat er niets open.
 *
 * De vakken van Multiview zijn samen één kijkbeurt. Zij mogen er zoveel openen als het abonnement toelaat; zegt de aanbieder
 * niets, dan is dat er één.
 *
 * De gids, de lijsten en de stand van het abonnement gaan langs dezelfde deur ([ask], via [ProviderQuestions]): één tegelijk, en
 * nooit naast een stroom. Begint er iets te spelen, dan breekt de vraag af.
 */
class ProviderLine(
    private val accountOf: (String) -> String? = { IptvAccounts.shared.subscription(it) },
    private val maximum: (String) -> Int? = { IptvAccounts.shared.maximum(it) },
    private val otherViewer: (String, String) -> String? = { url, account -> IptvLineWatch.shared.refusal(url, account) },
    private val used: (String) -> Unit = { IptvLineWatch.shared.note(it) },
    private val restMs: Long = REST_MS,
    private val patienceMs: Long = PATIENCE_MS,
) {
    /** Eén kijkbeurt: een speler. De vakken van Multiview hebben elk hun eigen plek binnen dezelfde beurt ([within]). */
    class Viewing(internal val within: Viewing? = null) {
        internal val root: Viewing get() = within ?: this

        /** Sluiten de spelers van deze beurt als er ergens anders in de app gekeken gaat worden. */
        internal val closers = CopyOnWriteArrayList<() -> Unit>()

        /** Bij welke abonnementen deze beurt iets speelt; ook tussen twee zenders in. Onder het slot. */
        internal val accounts = HashSet<String>()
    }

    /** Een vraag aan de aanbieder die geen stroom is. */
    class Question internal constructor(internal val account: String, internal val cancel: () -> Unit) {
        @Volatile
        var dropped = false
            internal set
        internal var asking = false
        internal var droppedAt = 0L
    }

    /** Een open stroom; teruggeven met [give]. */
    class Hold internal constructor(internal val account: String, internal val viewing: Viewing)

    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private val open = ArrayList<Hold>()
    private val restUntil = HashMap<String, Long>()
    private val questions = ArrayList<Question>()

    /** Wanneer er per abonnement een stroom openging, van de laatste tien minuten. */
    private val opened = HashMap<String, ArrayDeque<Long>>()
    private var front: Viewing? = null
    private var refusedQuestion = false
    private val _missed = MutableStateFlow(0)

    /** Telt op als er weer ruimte is nadat een gids of lijst moest wijken; dan mag die opnieuw gevraagd worden. */
    val missed: StateFlow<Int> = _missed.asStateFlow()

    /** Of er nu iets van een aanbieder openstaat. */
    val isBusy: Boolean get() = lock.withLock { open.isNotEmpty() }

    /** Of deze stroom langs de deur moet. */
    fun counts(url: String): Boolean = accountOf(url) != null

    /** Deze kijkbeurt gaat beginnen. Een andere die nog liep sluit nu, en mag niet uit zichzelf terugkomen. */
    fun begin(viewing: Viewing) {
        val previous = lock.withLock { front.also { front = viewing.root; changed.signalAll() } }
        if (previous != null && previous !== viewing.root) previous.closers.forEach { it() }
    }

    fun end(viewing: Viewing) = lock.withLock {
        if (front === viewing.root) front = null
        viewing.root.accounts.clear()
        tellMissed()
        changed.signalAll()
    }

    /**
     * Wacht tot de vorige stroom dicht is en geeft dan de plek; `null` als dit adres niet bij een abonnement hoort. Blokkeert,
     * dus nooit op de hoofdthread. [isGone] zegt of de vrager intussen iets anders wil.
     */
    fun take(url: String, viewing: Viewing, isGone: () -> Boolean = { false }): Hold? {
        val account = accountOf(url) ?: return null
        waitForRoom(account, viewing, isGone)
        waitForCalm(account, viewing, isGone)
        // Buiten het slot: de aanbieder laten antwoorden mag een andere speler niet ophouden.
        otherViewer(url, account)?.let { throw LineRefused(it) }
        val hold = lock.withLock {
            waitForRoom(account, viewing, isGone)
            opened.getOrPut(account) { ArrayDeque() }.addLast(System.nanoTime())
            viewing.root.accounts += account
            Hold(account, viewing).also { open += it }
        }
        used(account)
        return hold
    }

    private fun waitForRoom(account: String, viewing: Viewing, isGone: () -> Boolean) = lock.withLock {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(patienceMs)
        while (true) {
            val now = System.nanoTime()
            if (isGone() || (front != null && front !== viewing.root)) throw LineRefused(LineRefused.OVERTAKEN)
            dropQuestions(account, now)
            val pause = (restUntil[account] ?: now) - now
            // Een afgebroken vraag krijgt even om te sluiten; daarna is haar verbinding hoe dan ook weg.
            val asked = questions.any { it.account == account && it.asking && now - it.droppedAt < TimeUnit.SECONDS.toNanos(2) }
            val room = !asked && hasRoom(account, viewing)
            if (room && pause <= 0) return@withLock
            if (now >= deadline) throw LineRefused(LineRefused.STILL_OPEN)
            rest(if (room) minOf(pause, deadline - now) else minOf(deadline - now, TimeUnit.MILLISECONDS.toNanos(200)))
        }
    }

    /** Onder het slot. */
    private fun rest(nanos: Long) {
        try {
            changed.awaitNanos(nanos)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException()
        }
    }

    private fun hasRoom(account: String, viewing: Viewing): Boolean {
        if (open.any { it.viewing.root !== viewing.root }) return false
        val room = if (viewing.within != null) maximum(account) ?: 1 else 1
        return open.count { it.account == account } < room
    }

    /** Wie telkens opnieuw verbindt wacht even: een zender die blijft wegvallen opende anders tientallen verbindingen. */
    private fun waitForCalm(account: String, viewing: Viewing, isGone: () -> Boolean) = lock.withLock {
        while (true) {
            val now = System.nanoTime()
            if (isGone() || (front != null && front !== viewing.root)) throw LineRefused(LineRefused.OVERTAKEN)
            val times = opened[account] ?: return@withLock
            while (times.isNotEmpty() && now - times.first() > TimeUnit.MINUTES.toNanos(10)) times.removeFirst()
            val last = times.lastOrNull() ?: return@withLock
            val wanted = TimeUnit.MILLISECONDS.toNanos(spacing(times.map { TimeUnit.NANOSECONDS.toMillis(now - it) }))
            val left = wanted - (now - last)
            if (left <= 0) return@withLock
            rest(minOf(left, TimeUnit.MILLISECONDS.toNanos(200)))
        }
    }

    /** Wacht op de beurt en geeft dan de vraag vrij. [first] gaat voor op wat er al gevraagd wordt: de controle vlak voor het spelen. */
    fun ask(account: String, first: Boolean = false, isCanceled: () -> Boolean = { false }, cancel: () -> Unit = {}): Question {
        val question = Question(account, cancel)
        lock.withLock {
            if (first) dropQuestions(account, System.nanoTime())
            questions += question
            try {
                while (!isNext(question)) {
                    if (isCanceled()) throw InterruptedIOException("Canceled")
                    rest(TimeUnit.MILLISECONDS.toNanos(200))
                }
                question.asking = true
            } catch (failure: IOException) {
                questions -= question
                changed.signalAll()
                throw failure
            }
        }
        return question
    }

    /** Onder het slot. Staat er een stroom open, dan komt deze vraag er niet door. */
    private fun isNext(question: Question): Boolean {
        val account = question.account
        val isWatching = open.any { it.account == account } || front?.accounts?.contains(account) == true
        if (question.dropped || isWatching) {
            refusedQuestion = true
            throw LineRefused(LineRefused.BUSY)
        }
        val before = questions.subList(0, questions.indexOf(question))
        return before.none { it.account == account } && questions.none { it !== question && it.account == account && it.asking }
    }

    fun answered(question: Question) = lock.withLock {
        questions -= question
        if (question.dropped) refusedQuestion = true
        changed.signalAll()
    }

    /** Onder het slot. */
    private fun dropQuestions(account: String, now: Long) {
        for (question in questions.toList()) {
            if (question.account != account || question.dropped) continue
            question.dropped = true
            question.droppedAt = now
            runCatching { question.cancel() }
        }
    }

    fun give(hold: Hold) {
        lock.withLock {
            if (!open.remove(hold)) return
            // De aanbieder merkt pas een tel later dat een stroom dicht is.
            restUntil[hold.account] = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(restMs)
            tellMissed()
            changed.signalAll()
        }
        used(hold.account)
    }

    /** Onder het slot. */
    private fun tellMissed() {
        if (!refusedQuestion || open.isNotEmpty() || front != null) return
        refusedQuestion = false
        _missed.update { it + 1 }
    }

    /** Zolang er beeld loopt: wordt de app afgebroken, dan weet ze na een herstart nog dat die stroom van haar was. */
    fun stillWatching(hold: Hold) = IptvLineWatch.shared.stillWatching(hold.account)

    internal val openCount: Int get() = lock.withLock { open.size }

    companion object {
        const val REST_MS = 600L
        const val PATIENCE_MS = 5_000L
        val shared: ProviderLine by lazy { ProviderLine() }

        /** Zo lang hoort er minstens tussen twee stromen te zitten, in milliseconden. Zappen blijft vrij. */
        internal fun spacing(ages: List<Long>): Long = when {
            ages.count { it < 600_000 } >= 40 -> 10_000
            ages.count { it < 60_000 } >= 10 -> 5_000
            else -> 0
        }
    }
}

/** Geen toegang: er is al een verbinding met deze aanbieder. */
class LineRefused(message: String) : IOException(message) {
    /** Een andere speler in de app nam het over; daar hoort geen melding bij. */
    val isOvertaken: Boolean get() = message == OVERTAKEN

    companion object {
        /** Dezelfde zinnen als Apple's `IPTVLineWatch` en `ProviderLineBusy`. */
        const val OTHER_DEVICE = "Er kijkt al een ander toestel met dit abonnement. Stop daar eerst, en probeer het dan opnieuw."
        const val OVERTAKEN = "Er speelt nu iets anders in Veyra. Dit abonnement laat maar één verbinding toe."
        const val BUSY = "Er speelt nu iets van deze aanbieder. De gids en de lijsten volgen daarna."
        const val STILL_COUNTED = "De aanbieder telt nog een verbinding met dit abonnement. Kijkt er geen ander toestel, wacht dan een minuut en probeer het opnieuw."
        const val STILL_OPEN = "De vorige zender is nog niet afgesloten bij de aanbieder. Probeer het zo opnieuw."

        /** De weigering achter een fout, of `null` bij elke andere fout. */
        fun of(error: Throwable?): LineRefused? =
            generateSequence(error) { it.cause }.take(8).filterIsInstance<LineRefused>().firstOrNull()
    }
}
