package com.veyra.windows.data.simkl

import com.veyra.windows.data.AppInfo
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * De Simkl-API (AUTH V2), de tegenhanger van Apple's `SimklClient` en Google TV's `SimklClient`.
 *
 * Alleen de device/PIN-flow wordt gebruikt: de pc toont een korte code, de gebruiker keurt die op
 * simkl.com/pin goed en de app pollt tot het token er is. Er gaat dus nooit een wachtwoord door de
 * app en er is geen `client_secret` nodig; de `client_id` is openbaar.
 *
 * Wat de app met Simkl doet blijft beperkt tot lezen en bijhouden: de kijklijsten en statussen, en
 * -- alleen als de gebruiker dat zelf aanzet -- de titel die speelt en het percentage. Simkl levert
 * geen streams.
 *
 * Blokkerend: aanroepen vanaf een IO-draad.
 */
class SimklClient(
    private val credentials: SimklCredentials,
    private val appVersion: String = AppInfo.VERSION,
    private val api: String = "https://api.simkl.com",
    private val http: OkHttpClient = defaultHttp(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val userAgent: String get() = "Veyra/$appVersion (Windows)"

    /** Een snelheidslimiet wordt onthouden voor zijn `Retry-After`, zodat de volgende aanroep niet blijft hameren. */
    @Volatile private var retryAt: Long = 0

    private fun call(
        path: String,
        method: String,
        query: Map<String, String> = emptyMap(),
        form: Map<String, String>? = null,
        body: JSONObject? = null,
        access: String? = null,
    ): String {
        if (!credentials.configured) throw SimklFailure("Simkl is niet ingesteld: vul in Instellingen > Simkl de client-id van je Simkl-app in.")
        val now = clock()
        val paused = retryAt
        if (paused > now) {
            throw SimklFailure("Simkl vraagt even te wachten. Probeer het later opnieuw.", 429, null, (paused - now) / 1000)
        }
        val url = api.toHttpUrl().newBuilder().addPathSegments(path.trim('/')).apply {
            addQueryParameter("client_id", credentials.clientId)
            addQueryParameter("app-name", "Veyra")
            addQueryParameter("app-version", appVersion)
            query.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
        val payload = when {
            form != null -> FormBody.Builder().apply {
                form.toSortedMap().forEach { (key, value) -> add(key, value) }
            }.build()
            body != null -> body.toString().toRequestBody("application/json".toMediaType())
            method == "POST" -> ByteArray(0).toRequestBody()
            else -> null
        }
        val request = Request.Builder().url(url).header("User-Agent", userAgent).apply {
            access?.let { header("Authorization", "Bearer $it") }
        }.method(method, payload).build()
        val response = try {
            http.newCall(request).execute()
        } catch (_: IOException) {
            throw SimklFailure("Geen verbinding met Simkl.")
        }
        response.use {
            val text = it.body?.string().orEmpty()
            if (it.code !in 200..299) {
                val reason = runCatching {
                    JSONObject(text).optString("error").takeIf { e -> e.isNotEmpty() }
                }.getOrNull()
                val retry = it.header("Retry-After")?.toLongOrNull()
                if (it.code == 429) retryAt = now + (retry ?: 10) * 1000
                throw SimklFailure(message(it.code, reason), it.code, reason, retry)
            }
            retryAt = 0
            return text
        }
    }

    /**
     * Dezelfde zinnen als Apple's `SimklError`, zodat beide apps hetzelfde zeggen. Nooit de ruwe
     * tekst van de server: die kan interne zaken noemen waar de gebruiker niets aan heeft.
     */
    private fun message(status: Int, reason: String?): String = when (status) {
        401 -> "Je Simkl-koppeling is verlopen. Koppel je account opnieuw."
        403 -> "Simkl geeft geen toegang tot deze functie."
        404 -> "Dit item of deze koppelcode bestaat niet meer in Simkl."
        409 -> "Deze actie is al verwerkt. Vernieuw de gegevens."
        429 -> "Simkl vraagt even te wachten. Probeer het later opnieuw."
        in 500..599 -> "Simkl is tijdelijk niet bereikbaar. Probeer het later opnieuw."
        else -> if (reason.isNullOrBlank()) "Simkl kon de actie niet uitvoeren ($status)." else "Simkl kon de actie niet uitvoeren ($reason)."
    }

    // MARK: - Koppelen

    fun deviceCode(): SimklDeviceCode {
        // `media:write` wordt gevraagd omdat de app voortgang kan terugsturen; zonder die scope verlaagt Simkl het token naar alleen-lezen.
        val o = JSONObject(call("oauth2/device", "POST", form = mapOf("client_id" to credentials.clientId, "scope" to "media:read media:write")))
        return SimklDeviceCode(
            o.getString("device_code"),
            o.getString("user_code"),
            o.optString("verification_uri", "https://simkl.com/pin"),
            o.optString("verification_uri_complete").takeIf { it.isNotBlank() },
            o.optLong("expires_in", 900),
            o.optLong("interval", 5),
        )
    }

    /**
     * Pollt tot de gebruiker de code goedkeurt en geeft dan het token. Null betekent "nog niet":
     * Simkl blijft `authorization_pending` antwoorden als er niets is gebeurd, dus de aanroeper
     * bepaalt wanneer de code is verlopen.
     */
    fun pollToken(code: SimklDeviceCode, now: Long): SimklToken? = try {
        SimklToken.parse(
            JSONObject(
                call(
                    "oauth2/token",
                    "POST",
                    form = mapOf(
                        "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                        "client_id" to credentials.clientId,
                        "device_code" to code.deviceCode,
                    ),
                ),
            ),
            now,
        )
    } catch (e: SimklFailure) {
        when {
            e.status == 400 && e.reason == "expired_token" ->
                throw SimklFailure("De koppelcode is verlopen. Vraag een nieuwe code aan.", e.status, e.reason)
            // `slow_down` vraagt om langer te wachten tussen de polls; de aanroeper telt er vijf seconden bij op.
            e.status == 400 && e.reason == "slow_down" -> throw e
            // `authorization_pending` betekent dat de gebruiker nog niet heeft goedgekeurd; de deadline is aan de aanroeper.
            e.status == 400 -> null
            e.status == 429 -> null
            else -> throw e
        }
    }

    fun refresh(token: SimklToken, now: Long): SimklToken {
        val refreshToken = token.refreshToken ?: throw SimklFailure("Koppel je Simkl-account opnieuw.", 401)
        return SimklToken.parse(
            JSONObject(
                call(
                    "oauth2/token",
                    "POST",
                    form = mapOf(
                        "grant_type" to "refresh_token",
                        "refresh_token" to refreshToken,
                        "client_id" to credentials.clientId,
                    ),
                ),
            ),
            now,
        )
    }

    /** Best effort: het lokale token gaat weg of Simkl nu antwoordt of niet. */
    fun revoke(token: SimklToken) {
        runCatching { call("oauth2/revoke", "POST", form = mapOf("token" to token.accessToken, "client_id" to credentials.clientId)) }
    }

    // MARK: - Lezen en bijhouden

    /**
     * De hele bibliotheek in een keer. Simkl raadt aan eerst `/sync/activities` te lezen en dan
     * alleen het verschil op te halen; de app leest dit bewust alleen wanneer de gebruiker het scherm
     * opent of op "Nu synchroniseren" drukt, nooit op een timer.
     */
    fun library(access: String): SimklLibrary =
        SimklLibrary.parse(call("sync/all-items", "GET", query = mapOf("extended" to "full"), access = access))

    /** Alleen wat de app nodig heeft om de koppeling te benoemen: de accountnaam. */
    fun userName(access: String): String? = runCatching {
        val user = JSONObject(call("users/settings", "GET", access = access)).optJSONObject("user")
        user?.optString("name")?.takeIf { it.isNotBlank() } ?: user?.optString("username")?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /** `start`, `pause` of `stop` met hetzelfde lichaam: het item en het percentage. Een 409 betekent dat Simkl het al heeft. */
    fun scrobble(access: String, action: String, body: JSONObject) {
        require(action in listOf("start", "pause", "stop"))
        try {
            call("scrobble/$action", "POST", body = body, access = access)
        } catch (e: SimklFailure) {
            if (e.status != 409) throw e
        }
    }

    companion object {
        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()
    }
}
