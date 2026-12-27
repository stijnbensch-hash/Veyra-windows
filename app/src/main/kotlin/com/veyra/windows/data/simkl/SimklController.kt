package com.veyra.windows.data.simkl

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Houdt de Simkl-koppeling van dit toestel bij voor de hele app (Apple: `SimklStore`,
 * Google TV: `SimklViewModel`): koppelen met een code op simkl.com/pin, de kijklijsten en
 * statussen lezen, en -- alleen als de gebruiker dat zelf aanzet -- de kijkvoortgang doorgeven.
 *
 * Simkl is geen mediaserver: het levert titels, statussen en voortgang, nooit streams. Zonder
 * koppeling of zonder de schakelaar wordt er niets naar Simkl gestuurd.
 */
class SimklController(
    val store: SimklStore = SimklStore(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val clientFactory: (SimklCredentials) -> SimklClient = { SimklClient(it) },
) {
    private val initialToken = store.token()
    var configured by mutableStateOf(store.credentials().configured)
        private set
    var connected by mutableStateOf(initialToken != null)
        private set
    /** Een token zonder `media:write` kan niets delen, dus dan staat de schakelaar ook niet aan. */
    var scrobbling by mutableStateOf(store.scrobblingEnabled && (initialToken?.canWrite ?: true))
        private set
    /** Simkl verlaagt een token zonder `media:write` naar alleen-lezen; dan is delen niet mogelijk. */
    var canWrite by mutableStateOf(initialToken?.canWrite ?: true)
        private set
    var userName by mutableStateOf<String?>(null)
        private set
    var code by mutableStateOf<SimklDeviceCode?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var syncing by mutableStateOf(false)
        private set
    var lastSync by mutableStateOf<Long?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    /** Wat Simkl zegt dat je volgt. Leeg zonder koppeling en alleen in het geheugen. */
    var library by mutableStateOf(SimklLibrary.empty)
        private set

    private var linkCancelled = false

    val watching: List<SimklEntry> get() = library.watching
    val planToWatch: List<SimklEntry> get() = library.planToWatch

    private fun client(): SimklClient = clientFactory(store.credentials())

    private fun failureText(error: Throwable): String = when (error) {
        is SimklFailure -> error.message ?: "Simkl gaf geen antwoord."
        is UnknownHostException, is ConnectException -> "Geen verbinding met Simkl. Controleer je netwerk en probeer het opnieuw."
        is SocketTimeoutException -> "Simkl reageert niet op tijd. Probeer het later opnieuw."
        else -> error.message?.takeIf { it.isNotBlank() } ?: "De Simkl-koppeling lukte niet."
    }

    fun changeMessage(text: String?) {
        message = text
    }

    /** Bewaart de client-id van de eigen Simkl-app in de kluis. Leeg wissen mag. */
    fun saveClientId(clientId: String) {
        store.saveClientId(clientId)
        configured = store.credentials().configured
        message = if (configured) "De Simkl-app is bewaard." else "Vul de client-id van je Simkl-app in."
    }

    private fun revoked() {
        connected = false
        scrobbling = false
        library = SimklLibrary.empty
        message = "De Simkl-koppeling is verlopen. Koppel opnieuw."
    }

    private fun access(): String? = SimklSession(store, client(), clock).accessToken { revoked() }

    fun cancelLink() {
        linkCancelled = true
        if (!connected) code = null
        message = null
    }

    /**
     * Start de device-code-koppeling: vraagt een code op, toont hem en wacht tot de kijker hem op
     * simkl.com/pin invoert. Daarna staat het token in de kluis. Suspenderend; vanaf een UI-scope.
     */
    suspend fun link() {
        if (connected || !configured || busy) return
        busy = true
        linkCancelled = false
        message = null
        try {
            val client = client()
            val deviceCode = withContext(Dispatchers.IO) { client.deviceCode() }
            code = deviceCode
            val deadline = clock() + deviceCode.expiresIn.coerceAtLeast(60) * 1000L
            var interval = deviceCode.interval.coerceAtLeast(1)
            while (!linkCancelled && clock() < deadline) {
                delay(interval * 1000L)
                if (linkCancelled || clock() >= deadline) break
                // Een weggevallen verbinding tijdens het wachten mag de code op het scherm niet
                // weggooien: blijf vragen tot hij verloopt. `slow_down` betekent langere tussenpozen.
                val token = try {
                    withContext(Dispatchers.IO) { client.pollToken(deviceCode, clock()) }
                } catch (e: SimklFailure) {
                    if (e.reason == "slow_down") {
                        interval += 5
                        null
                    } else {
                        throw e
                    }
                }
                if (token != null) {
                    store.saveToken(token)
                    connected = true
                    canWrite = token.canWrite
                    if (!token.canWrite) {
                        store.scrobblingEnabled = false
                        scrobbling = false
                    }
                    message = if (token.canWrite) {
                        "Gekoppeld met Simkl."
                    } else {
                        "Gekoppeld met Simkl, maar Simkl gaf alleen leestoegang. Kijkvoortgang delen kan daardoor niet aan."
                    }
                    return
                }
            }
            if (!linkCancelled) message = "De koppelcode is verlopen. Vraag een nieuwe code aan."
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            message = failureText(error)
        } finally {
            code = null
            busy = false
        }
    }

    /** Verbreekt de koppeling: het token wordt bij Simkl ingetrokken (als dat lukt) en hier gewist. */
    suspend fun disconnect() {
        if (busy) return
        busy = true
        linkCancelled = true
        try {
            val previous = store.token()
            store.clear()
            library = SimklLibrary.empty
            connected = false
            scrobbling = false
            canWrite = true
            userName = null
            lastSync = null
            message = "Simkl is ontkoppeld."
            // Niets mag nog met een token dat de gebruiker zojuist weghaalde; het intrekken is best effort.
            if (previous != null) {
                withContext(Dispatchers.IO) { runCatching { client().revoke(previous) } }
            }
        } finally {
            busy = false
        }
    }

    fun setScrobbleEnabled(on: Boolean) {
        // Aanzetten is alleen eerlijk als de app echt mag schrijven; Simkl zou het anders aannemen en niets doen.
        if (on && !canWrite) {
            message = "Simkl gaf deze koppeling alleen leestoegang. Koppel opnieuw om kijkvoortgang te kunnen delen."
            return
        }
        store.scrobblingEnabled = on
        scrobbling = on
    }

    // MARK: - Synchroniseren

    /** Leest een keer als het scherm opengaat, hooguit elke vijf minuten (Apple: `refreshIfNeeded`). */
    suspend fun refreshIfNeeded() {
        if (!connected) return
        val last = lastSync
        if (last != null && clock() - last < 5 * 60_000L) return
        refresh()
    }

    /**
     * Leest de kijklijsten. Nooit op een timer: alleen wanneer de gebruiker het scherm opent of op
     * "Nu synchroniseren" drukt, net als Apple Simkls herhaalde volledige reads vermijdt.
     */
    suspend fun refresh(force: Boolean = false) {
        if (!connected || syncing) return
        if (!force && lastSync != null && clock() - (lastSync ?: 0L) < 5 * 60_000L) return
        syncing = true
        try {
            val loaded = withContext(Dispatchers.IO) {
                val access = access() ?: throw SimklFailure("De Simkl-koppeling is verlopen. Koppel opnieuw.")
                val client = client()
                val lib = client.library(access)
                val name = client.userName(access)
                lib to name
            }
            if (!connected) return
            library = loaded.first
            userName = loaded.second ?: userName
            lastSync = clock()
            message = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            message = failureText(error)
        } finally {
            syncing = false
        }
    }

    // MARK: - Kijkvoortgang

    /**
     * Meldt kijkvoortgang aan Simkl (Apple: `SimklStore.scrobble`). Alleen na de expliciete keuze
     * en alleen als het token mag schrijven. Net als bij Android is er geen uitgaande wachtrij:
     * Simkl houdt geen geschiedenis bij die een late melding kan herstellen, en een oud percentage
     * zou een hervatpunt overschrijven waar de kijker al voorbij is.
     */
    suspend fun scrobble(action: String, ref: SimklRef, progress: Double) {
        if (!connected || !scrobbling || !canWrite || !progress.isFinite()) return
        if (action !in listOf("start", "pause", "stop")) return
        if (action != "start" && progress < 1.0) return
        val body = SimklTitles.scrobbleBody(ref, progress) ?: return
        withContext(Dispatchers.IO) {
            val access = access() ?: return@withContext
            try {
                client().scrobble(access, action, body)
            } catch (e: SimklFailure) {
                if (e.status == 401) message = "Je Simkl-koppeling is verlopen. Koppel opnieuw."
            } catch (_: Exception) {
            }
        }
    }
}
