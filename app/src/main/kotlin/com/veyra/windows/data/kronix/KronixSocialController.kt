package com.veyra.windows.data.kronix

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.notify.NotificationItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.nio.file.Files
import java.nio.file.Path

/**
 * Het lokale geheugen van het sociale deel (Apple bewaart hetzelfde in `UserDefaults`): welke titels
 * je uit "Gedeeld met jou" verborg (alleen op dit toestel), of je de regels voor delen aanvaardde,
 * en wat er al gemeld is (alleen tijdstippen en id's, geen namen of titels).
 */
@Serializable
data class KronixSocialPrefsData(
    val hiddenSharedIDs: List<String> = emptyList(),
    val rulesAccepted: Boolean = false,
    val alertSince: Map<String, Long> = emptyMap(),
    val alertIDs: Map<String, List<String>> = emptyMap(),
)

class KronixSocialPrefs(private val file: Path) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private var data: KronixSocialPrefsData = load()

    private fun load(): KronixSocialPrefsData = runCatching {
        if (!Files.exists(file)) return@runCatching KronixSocialPrefsData()
        json.decodeFromString<KronixSocialPrefsData>(Files.readString(file))
    }.getOrDefault(KronixSocialPrefsData())

    private fun save() {
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(data))
        }
    }

    @Synchronized
    fun hiddenIDs(): Set<String> = data.hiddenSharedIDs.toSet()

    /** Verbergt een titel alleen op dit toestel; geeft `true` als hij er nog niet in stond. */
    @Synchronized
    fun hide(contentID: String): Boolean {
        if (contentID in data.hiddenSharedIDs) return false
        data = data.copy(hiddenSharedIDs = data.hiddenSharedIDs + contentID)
        save()
        return true
    }

    @Synchronized
    fun rulesAccepted(): Boolean = data.rulesAccepted

    @Synchronized
    fun acceptRules() {
        if (data.rulesAccepted) return
        data = data.copy(rulesAccepted = true)
        save()
    }

    @Synchronized
    fun alertSince(handle: String): Long? = data.alertSince[handle]

    @Synchronized
    fun alertIDs(handle: String): Set<String> = data.alertIDs[handle].orEmpty().toSet()

    @Synchronized
    fun saveAlert(handle: String, since: Long, ids: List<String>) {
        data = data.copy(
            alertSince = data.alertSince + (handle to since),
            alertIDs = data.alertIDs + (handle to ids),
        )
        save()
    }
}

/**
 * Welke nieuwe aanbevelingen een melding verdienen (Apple: `KronixSocialAlerts`). De eerste ronde na
 * het koppelen zet alleen de lat; wat er toen al stond is geen nieuws. Meer dan drie op één avond is
 * ruis en wordt één melding met het aantal. Titels die privé gemarkeerd zijn blijven ongenoemd.
 */
object KronixSocialAlerts {
    const val MAX_INDIVIDUAL = 3

    data class Plan(
        val items: List<NotificationItem>,
        val since: Long,
        val knownIDs: List<String>,
    )

    fun plan(
        inbox: List<KronixRecommendation>,
        baseline: Long?,
        knownIDs: Set<String>,
        hidden: (String) -> Boolean = { false },
    ): Plan? {
        val unread = inbox.filter { !it.read }
        if (unread.isEmpty()) return null
        val newest = unread.maxOf { it.createdAt }
        if (baseline == null) return Plan(emptyList(), newest, knownIDs.toList().takeLast(200))
        val fresh = unread.filter { it.createdAt > baseline }
        if (fresh.isEmpty()) return null
        val shown = fresh.filterNot { it.id in knownIDs }.sortedByDescending { it.createdAt }
        val known = knownIDs + shown.map { it.id }
        return Plan(messages(shown, hidden), newest, known.toList().takeLast(200))
    }

    fun messages(items: List<KronixRecommendation>, hidden: (String) -> Boolean = { false }): List<NotificationItem> {
        if (items.isEmpty()) return emptyList()
        if (items.size > MAX_INDIVIDUAL) {
            val from = items.first().from.displayName
            return listOf(
                NotificationItem(
                    key = "kronix-social-summary-${items.first().id}",
                    title = "$from beveelt je ${items.size} titels aan",
                    body = "Tik om ze te bekijken.",
                ),
            )
        }
        return items.reversed().map { item ->
            val masked = hidden(item.title)
            val from = "Aanbevolen door ${item.from.displayName}"
            NotificationItem(
                key = "kronix-social-${item.id}",
                title = if (masked) "Veyra" else KronixSocialRule.displayTitle(item.title, item.contentID),
                body = when {
                    masked -> "Er is een aanbeveling voor je."
                    item.note.isNotBlank() -> "$from: ${item.note}"
                    else -> from
                },
            )
        }
    }
}

/**
 * Delen met Kronix voor de hele app (Apple: `KronixSocialStore`, Google TV: `KronixSocialStore`):
 * aanbevelingen van vrienden, gedeelde lijsten, activiteit en Taste Match. Net als bij Apple staat
 * alles bij Kronix en in het geheugen van de app; alleen de verborgen titels en de meldinglat staan
 * op schijf. Een koppeling van vóór het recht `social` zet [needsRelink].
 */
class KronixSocialController(
    private val api: KronixSocialApi,
    private val active: () -> Boolean,
    private val prefs: KronixSocialPrefs,
    private val now: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    var handle by mutableStateOf<String?>(null)
        private set
    var friends by mutableStateOf<List<KronixPerson>>(emptyList())
        private set
    var inbox by mutableStateOf<List<KronixRecommendation>>(emptyList())
        private set
    var sharedWithMe by mutableStateOf<List<KronixShare>>(emptyList())
        private set
    var sharedByMe by mutableStateOf<List<KronixShare>>(emptyList())
        private set
    /** Titels voor de plank "Gedeeld met jou" op Home: aanbevelingen en wat in gedeelde lijsten staat. */
    var sharedItems by mutableStateOf<List<KronixSharedItem>>(emptyList())
        private set
    /** Wat vrienden keken en beoordeelden, voor de plank "Wat vrienden kijken" op Home. */
    var activity by mutableStateOf<List<KronixActivity>>(emptyList())
        private set
    var isLoading by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(false)
        private set
    var needsRelink by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    /** Roept de app aan bij een nieuwe aanbeveling (VeyraRoot koppelt de systeemmelding). */
    var onNotify: (NotificationItem) -> Unit = {}

    /** Of een titel privé gemarkeerd is; zo'n titel blijft uit een melding weg. */
    var hidden: (String) -> Boolean = { false }

    val unreadCount: Int get() = inbox.count { !it.read }
    val isEnabled: Boolean get() = handle != null

    private val lock = Mutex()
    private var activityAt: Long? = null

    /** De verborgen titels van dit toestel, voor de schermen. */
    fun hiddenSharedIDs(): Set<String> = prefs.hiddenIDs()

    fun rulesAccepted(): Boolean = prefs.rulesAccepted()

    fun acceptRules() = prefs.acceptRules()

    /** Ververs in de achtergrond (na koppelen of synchroniseren); een lopende ronde laat zich niet storen. */
    fun scheduleRefresh() {
        scope.launch { refresh() }
    }

    /**
     * De ronde van nu: handle, vrienden, inbox en gedeelde lijsten, daarna de plank "Gedeeld met jou".
     * Een mislukte ronde laat staan wat er stond; geen foutmelding in beeld bij een time-out.
     */
    suspend fun refresh() = lock.withLock {
        if (!active() || isLoading) return@withLock
        isLoading = true
        try {
            val me = api.socialHandle()
            handle = me
            needsRelink = false
            if (me == null) {
                friends = emptyList()
                inbox = emptyList()
                sharedWithMe = emptyList()
                sharedByMe = emptyList()
                sharedItems = emptyList()
                errorMessage = null
                loaded = true
                return@withLock
            }
            val (friendsNow, inboxNow, incoming, outgoing) = coroutineScope {
                val friendsTask = async { api.friends() }
                val inboxTask = async { api.recommendations() }
                val incomingTask = async { api.shares(incoming = true) }
                val outgoingTask = async { api.shares(incoming = false) }
                Quad(friendsTask.await(), inboxTask.await(), incomingTask.await(), outgoingTask.await())
            }
            friends = friendsNow
            inbox = inboxNow
            sharedWithMe = incoming
            sharedByMe = outgoing
            errorMessage = null
            loaded = true
            rebuildSharedItems()
            noteNewRecommendations(inboxNow, me)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: KronixException) {
            if (error.forbidden) {
                needsRelink = true
                loaded = true
            } else if (!loaded) {
                errorMessage = error.message ?: "Kronix gaf geen antwoord."
            }
        } catch (error: Exception) {
            if (!loaded) errorMessage = error.message?.takeIf { it.isNotBlank() } ?: "Het delen met Kronix lukte niet."
        } finally {
            isLoading = false
        }
    }

    private data class Quad(
        val friends: List<KronixPerson>,
        val inbox: List<KronixRecommendation>,
        val sharedWithMe: List<KronixShare>,
        val sharedByMe: List<KronixShare>,
    )

    /** Meldt nieuwe ongelezen aanbevelingen aan de meldingbalk en onthoudt de lat per handle. */
    private fun noteNewRecommendations(items: List<KronixRecommendation>, me: String) {
        val plan = KronixSocialAlerts.plan(items, prefs.alertSince(me), prefs.alertIDs(me), hidden) ?: return
        prefs.saveAlert(me, plan.since, plan.knownIDs)
        plan.items.forEach { item -> runCatching { onNotify(item) } }
    }

    /**
     * De plank "Gedeeld met jou": eerst de aanbevelingen (nieuwste eerst), dan de titels uit lijsten
     * die vrienden met je delen (hoogstens acht lijsten).
     */
    private suspend fun rebuildSharedItems() {
        val seen = prefs.hiddenIDs().toMutableSet()
        val items = ArrayList<KronixSharedItem>()
        for (recommendation in inbox.sortedByDescending { it.createdAt }) {
            if (seen.add(recommendation.contentID)) {
                items += KronixSharedItem(
                    contentID = recommendation.contentID,
                    title = recommendation.title,
                    poster = recommendation.poster,
                    from = recommendation.from.displayName,
                    isNew = !recommendation.read,
                )
            }
        }
        for (share in sharedWithMe.take(KronixSocialRule.SHARED_LISTS_LIMIT)) {
            val content = try {
                api.sharedContent(share.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                continue
            }
            for (entry in content.entries) {
                if (seen.add(entry.contentID)) {
                    items += KronixSharedItem(
                        contentID = entry.contentID,
                        title = entry.title,
                        poster = entry.poster,
                        from = share.owner.displayName,
                        isNew = false,
                    )
                }
            }
        }
        sharedItems = items.take(KronixSocialRule.SHARED_ITEMS_LIMIT)
    }

    /** Wat vrienden keken, hoogstens eens per vijf minuten; mislukt het, dan blijft staan wat er stond. */
    suspend fun refreshActivity() {
        if (!active()) return
        val last = activityAt
        if (activity.isNotEmpty() && last != null && now() - last < ACTIVITY_TTL_MS) return
        if (!loaded) refresh()
        if (!isEnabled) return
        try {
            val items = api.socialActivity()
            activity = items
            activityAt = now()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: KronixException) {
            if (error.forbidden) needsRelink = true
        } catch (_: Exception) {
        }
    }

    /** Wat vrienden keken en beoordeelden ophalen voor het activiteitenscherm (altijd vers). */
    suspend fun activityNow(): List<KronixActivity> {
        val items = api.socialActivity()
        activity = items
        activityAt = now()
        return items
    }

    suspend fun markRead(recommendation: KronixRecommendation) {
        if (recommendation.read) return
        inbox = inbox.map { if (it.id == recommendation.id) it.copy(read = true) else it }
        sharedItems = sharedItems.map { if (it.contentID == recommendation.contentID) it.copy(isNew = false) else it }
        runCatching { api.markRecommendationRead(recommendation.id) }
    }

    /**
     * "Verwijder" bij een titel in "Gedeeld door vrienden". Een aanbeveling gaat bij Kronix uit je
     * inbox (ook op je andere toestellen); een titel uit een gedeelde lijst wordt alleen op dit
     * toestel verborgen.
     */
    suspend fun hideSharedItem(item: KronixSharedItem) {
        val id = KronixSocialRule.recommendationIDFor(item.contentID, inbox)
        if (id == null) {
            hideLocally(item.contentID)
            return
        }
        for (recommendation in inbox.filter { it.contentID == item.contentID }) {
            removeRecommendation(recommendation)
        }
    }

    suspend fun removeRecommendation(recommendation: KronixRecommendation) {
        hideLocally(recommendation.contentID)
        inbox = inbox.filterNot { it.id == recommendation.id }
        runCatching { api.deleteRecommendation(recommendation.id) }
    }

    /** Alleen op dit toestel: de titel komt niet terug in "Gedeeld met jou", ook niet na een ronde. */
    private fun hideLocally(contentID: String) {
        prefs.hide(contentID)
        sharedItems = sharedItems.filterNot { it.contentID == contentID }
    }

    /** Beveelt een titel aan bij een vriend; `null` als het gelukt is, anders de zin voor in beeld. */
    suspend fun recommend(contentID: String, to: KronixPerson, note: String): String? = try {
        api.recommend(to.handle, contentID, note.trim())
        null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: KronixException) {
        if (error.forbidden) {
            needsRelink = true
            "Koppel Kronix opnieuw om te kunnen delen."
        } else {
            error.message ?: "Aanbevelen lukte niet."
        }
    } catch (error: Exception) {
        error.message?.takeIf { it.isNotBlank() } ?: "Aanbevelen lukte niet."
    }

    suspend fun share(kind: String, key: String, with: KronixPerson): String? = try {
        api.share(kind, key, with.handle)
        sharedByMe = runCatching { api.shares(incoming = false) }.getOrDefault(sharedByMe)
        null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: KronixException) {
        if (error.forbidden) {
            needsRelink = true
            "Koppel Kronix opnieuw om te kunnen delen."
        } else {
            error.message ?: "Delen lukte niet."
        }
    } catch (error: Exception) {
        error.message?.takeIf { it.isNotBlank() } ?: "Delen lukte niet."
    }

    suspend fun unshare(share: KronixShare) {
        runCatching { api.unshare(share.id) }
        sharedByMe = sharedByMe.filterNot { it.id == share.id }
        sharedWithMe = sharedWithMe.filterNot { it.id == share.id }
    }

    /** Meldt iets bij de beheerder van de Kronix-server; de tekst voor in beeld komt terug. */
    suspend fun report(kind: String, ref: String): String = try {
        api.report(kind, ref)
        "Gemeld. De beheerder van je Kronix-server kijkt ernaar."
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: KronixException) {
        if (error.forbidden) {
            needsRelink = true
            "Koppel Kronix opnieuw om te kunnen delen."
        } else {
            error.message ?: "Melden is niet gelukt."
        }
    } catch (error: Exception) {
        error.message?.takeIf { it.isNotBlank() } ?: "Melden is niet gelukt."
    }

    /** Blokkeert iemand en haalt alles van die persoon meteen uit beeld; `null` als het gelukt is. */
    suspend fun block(person: KronixPerson): String? {
        try {
            api.block(person.handle)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: KronixException) {
            return if (error.forbidden) {
                needsRelink = true
                "Koppel Kronix opnieuw om te kunnen delen."
            } else {
                error.message ?: "Blokkeren lukte niet."
            }
        } catch (error: Exception) {
            return error.message?.takeIf { it.isNotBlank() } ?: "Blokkeren lukte niet."
        }
        friends = friends.filterNot { it.handle == person.handle }
        activity = activity.filterNot { it.friend.handle == person.handle }
        inbox = inbox.filterNot { it.from.handle == person.handle }
        sharedWithMe = sharedWithMe.filterNot { it.owner.handle == person.handle }
        sharedByMe = sharedByMe.filterNot { it.with.handle == person.handle }
        lock.withLock { rebuildSharedItems() }
        return null
    }

    suspend fun content(share: KronixShare): KronixSharedContent = api.sharedContent(share.id)

    /** Voegt een film of serie toe aan een gedeelde lijst waar je aan mag meewerken; `null` als het lukte. */
    suspend fun addEntry(share: KronixShare, contentID: String): String? = try {
        api.addSharedEntry(share.id, contentID)
        null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: KronixException) {
        // 409: staat al op de lijst; dat is geen fout voor de kijker.
        if (error.status == 409) null else error.message ?: "Toevoegen lukte niet."
    } catch (error: Exception) {
        error.message?.takeIf { it.isNotBlank() } ?: "Toevoegen lukte niet."
    }

    suspend fun removeEntry(share: KronixShare, contentID: String): String? = try {
        api.removeSharedEntry(share.id, contentID)
        null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: KronixException) {
        error.message ?: "Weghalen lukte niet."
    } catch (error: Exception) {
        error.message?.takeIf { it.isNotBlank() } ?: "Weghalen lukte niet."
    }

    /** De lijst zelf aanpassen als meewerkende vriend (naam bijvoorbeeld); `null` als het lukte. */
    suspend fun editList(share: KronixShare, patch: JSONObject): String? = try {
        api.editSharedList(share.id, patch)
        null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: KronixException) {
        error.message ?: "Opslaan lukte niet."
    } catch (error: Exception) {
        error.message?.takeIf { it.isNotBlank() } ?: "Opslaan lukte niet."
    }

    /** De gedeelde lijsten van vrienden waarin je titels mag zetten (Apple: `editableShares`). */
    val editableShares: List<KronixShare>
        get() = sharedWithMe.filter { it.canEdit && it.kind == "list" }

    suspend fun tasteConsents(): List<KronixTasteConsent> = api.tasteConsents()

    suspend fun setTasteConsent(handle: String, on: Boolean) = api.setTasteConsent(handle, on)

    suspend fun tasteMatch(handle: String): KronixTasteMatch = api.tasteMatch(handle)

    /** Bij ontkoppelen of uitloggen: niets van vrienden blijft in het geheugen. */
    fun reset() {
        handle = null
        friends = emptyList()
        inbox = emptyList()
        sharedWithMe = emptyList()
        sharedByMe = emptyList()
        sharedItems = emptyList()
        activity = emptyList()
        activityAt = null
        loaded = false
        needsRelink = false
        errorMessage = null
    }

    private companion object {
        /** Vijf minuten: hoe vaak `refreshActivity` hoogstens langs Kronix gaat. */
        const val ACTIVITY_TTL_MS = 300_000L
    }
}
