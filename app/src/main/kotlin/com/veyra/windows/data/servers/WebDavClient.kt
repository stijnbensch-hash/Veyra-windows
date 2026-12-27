package com.veyra.windows.data.servers

import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.URLDecoder
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * WebDAV als bron, port van Apple's `WebDAVClient.swift` en Google TV's `WebDavClient.kt`:
 * mappen lezen met `PROPFIND` (Depth 1), eerst met Basic en bij een Digest-challenge opnieuw met
 * Digest, en de inloggegevens alleen naar deze server sturen — nooit in het adres.
 */
class WebDavClient(
    private val baseUrlRaw: String,
    private val username: String,
    private val password: String,
    private val http: OkHttpClient = ServerHttp.client,
) {
    data class Entry(val url: String, val name: String, val isDirectory: Boolean, val size: Long?)

    val baseUrl: String = ServerAddress.normalize(baseUrlRaw) ?: baseUrlRaw.trim().trimEnd('/')

    private val base: HttpUrl? = ServerAddress.normalize(baseUrlRaw)?.toHttpUrlOrNull()

    private fun authorization(): String? =
        if (username.isEmpty()) null
        else "Basic " + java.util.Base64.getEncoder().encodeToString("$username:$password".toByteArray(Charsets.UTF_8))

    private val digestKey: String
        get() = "${base?.host.orEmpty()}|${base?.port ?: 0}|$username"

    private fun requestUri(url: HttpUrl): String {
        val path = url.encodedPath.ifEmpty { "/" }
        val query = url.encodedQuery
        return if (query.isNullOrEmpty()) path else "$path?$query"
    }

    /** Headers waarmee de speler een bestand uit deze map ophaalt (leeg bij een open map). */
    fun playbackHeaders(forUrl: String): Map<String, String> {
        if (username.isEmpty()) return emptyMap()
        val challenge = WebDavDigestCache.challengeFor(digestKey)
        if (challenge != null) {
            val url = forUrl.toHttpUrlOrNull()
            if (url != null) {
                val digest = WebDavDigestAuth.authorization(
                    challenge = challenge,
                    method = "GET",
                    uri = requestUri(url),
                    username = username,
                    password = password,
                    body = null,
                    cnonce = WebDavDigestAuth.makeCnonce(),
                    nonceCount = WebDavDigestCache.nextCount(digestKey),
                )
                if (digest != null) return mapOf("Authorization" to digest)
            }
        }
        return authorization()?.let { mapOf("Authorization" to it) } ?: emptyMap()
    }

    suspend fun list(url: String = baseUrl): List<Entry> {
        var target = ServerAddress.normalize(url)?.toHttpUrlOrNull()
            ?: throw ServerFailure("Het serveradres is ongeldig.")
        // Een NAS die de map zonder afsluitende streep krijgt, antwoordt soms met een verwijzing.
        // OkHttp volgt die voor PROPFIND niet, dus doen we het zelf, hooguit drie stappen.
        repeat(3) {
            val reply = propfind(target, depth = "1")
            if (reply.code == 301 || reply.code == 302 || reply.code == 307 || reply.code == 308) {
                val location = reply.headers["Location"] ?: throw ServerFailure("Deze server verwijst naar een adres dat niet te volgen is.", reply.code)
                val next = target.resolve(location) ?: throw ServerFailure("Deze server verwijst naar een adres dat niet te volgen is.", reply.code)
                if (next == target) throw ServerFailure("Deze server verwijst naar zichzelf.", reply.code)
                target = next
                return@repeat
            }
            when (reply.code) {
                207, 200 -> Unit
                401, 403 -> throw ServerFailure("Onjuiste gebruikersnaam of wachtwoord.", reply.code)
                404 -> throw ServerFailure("Deze map bestaat niet op de server. Controleer het adres.", reply.code)
                405, 501 -> throw ServerFailure("Deze server antwoordt niet als WebDAV. Controleer het adres en of WebDAV aan staat.", reply.code)
                else -> throw ServerFailure("De server gaf foutcode ${reply.code}.", reply.code)
            }
            return parseMultiStatus(reply.body, target)
        }
        throw ServerFailure("Deze server verwijst te vaak door.")
    }

    /**
     * Eén PROPFIND. Eerst met Basic; vraagt de server om Digest, dan wordt dezelfde vraag opnieuw gedaan
     * met een Digest-header (Apple: `WebDAVClient.propfind`). Zonder die tweede ronde weigerden Apache en
     * Nextcloud met "onjuiste gebruikersnaam of wachtwoord".
     */
    suspend fun propfind(target: HttpUrl, depth: String): HttpReply {
        val cached = WebDavDigestCache.challengeFor(digestKey)
        val proactive = if (cached != null) {
            WebDavDigestAuth.authorization(
                challenge = cached,
                method = "PROPFIND",
                uri = requestUri(target),
                username = username,
                password = password,
                body = PROPFIND_BODY.toByteArray(Charsets.UTF_8),
                cnonce = WebDavDigestAuth.makeCnonce(),
                nonceCount = WebDavDigestCache.nextCount(digestKey),
            )
        } else {
            null
        }
        var reply = sendPropfind(target, depth, proactive ?: authorization())
        if (reply.code == 401 && username.isNotEmpty()) {
            val header = reply.headers["WWW-Authenticate"]
            val challenge = header?.let { WebDavDigestAuth.parse(it) }
            if (challenge != null) {
                WebDavDigestCache.store(digestKey, challenge)
                val digest = WebDavDigestAuth.authorization(
                    challenge = challenge,
                    method = "PROPFIND",
                    uri = requestUri(target),
                    username = username,
                    password = password,
                    body = PROPFIND_BODY.toByteArray(Charsets.UTF_8),
                    cnonce = WebDavDigestAuth.makeCnonce(),
                    nonceCount = WebDavDigestCache.nextCount(digestKey),
                )
                if (digest != null) reply = sendPropfind(target, depth, digest)
            }
        }
        return reply
    }

    private suspend fun sendPropfind(target: HttpUrl, depth: String, authorization: String?): HttpReply {
        val builder = Request.Builder()
            .url(target)
            .method("PROPFIND", PROPFIND_BODY.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .header("Depth", depth)
            .header("Content-Type", "application/xml; charset=utf-8")
        if (authorization != null) builder.header("Authorization", authorization)
        return ServerHttp.call(
            request = builder.build(),
            http = http,
            maxBytes = 8L * 1024 * 1024,
            networkMessage = "Geen verbinding met de WebDAV-server.",
        )
    }

    companion object {
        const val PROPFIND_BODY =
            """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/></d:prop></d:propfind>"""

        /**
         * Leest een 207 multistatus; de gevraagde map zelf wordt overgeslagen. Alleen items op dezelfde
         * host en poort tellen mee. Namen worden percent-gedecodeerd.
         */
        fun parseMultiStatus(xml: String, requestUrl: HttpUrl): List<Entry> {
            val document = try {
                val factory = DocumentBuilderFactory.newInstance().apply {
                    isNamespaceAware = true
                    runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                    runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                    runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                }
                factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
            } catch (_: Exception) {
                throw ServerFailure("Deze server antwoordt niet als WebDAV. Controleer het adres en of WebDAV aan staat.")
            }

            val entries = ArrayList<Entry>()
            val responses = document.getElementsByTagNameNS("*", "response")
            for (index in 0 until responses.length) {
                val response = responses.item(index) as? Element ?: continue
                val href = firstText(response, "href")?.trim().orEmpty()
                if (href.isEmpty()) continue
                val resolved = requestUrl.resolve(href) ?: continue
                if (resolved.host != requestUrl.host || resolved.port != requestUrl.port) continue
                if (resolved.encodedPath.trimEnd('/') == requestUrl.encodedPath.trimEnd('/')) continue
                val collection = findFirst(response, "collection") != null
                val size = firstText(response, "getcontentlength")?.trim()?.toLongOrNull()
                val rawSegment = resolved.encodedPathSegments.lastOrNull { it.isNotEmpty() }.orEmpty()
                val name = runCatching { URLDecoder.decode(rawSegment.replace("+", "%2B"), "UTF-8") }.getOrDefault(rawSegment)
                if (name.isEmpty()) continue
                entries += Entry(resolved.toString(), name, collection, size)
            }
            return entries
        }

        private fun localName(node: Node): String =
            (node.localName ?: node.nodeName.substringAfter(':')).lowercase(Locale.ROOT)

        private fun firstText(parent: Element, wanted: String): String? =
            findFirst(parent, wanted)?.textContent

        private fun findFirst(parent: Element, wanted: String): Element? {
            val nodes = parent.getElementsByTagNameNS("*", wanted)
            if (nodes.length > 0) return nodes.item(0) as? Element
            // Sommige servers sturen zonder namespace; loop dan zelf door de kinderen.
            val stack = ArrayDeque<Element>()
            val children = parent.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                if (child is Element) stack.addLast(child)
            }
            while (stack.isNotEmpty()) {
                val current = stack.removeLast()
                if (localName(current) == wanted) return current
                val list = current.childNodes
                for (i in 0 until list.length) {
                    val child = list.item(i)
                    if (child is Element) stack.addLast(child)
                }
            }
            return null
        }

        /** Controleert adres en inloggegevens met één PROPFIND op de map zelf (Apple: `WebDAVClient.verify`). */
        suspend fun verify(
            serverUrl: String,
            username: String,
            password: String,
            http: OkHttpClient = ServerHttp.client,
        ): ServerFailure? {
            val client = WebDavClient(serverUrl, username, password, http)
            return try {
                client.list(client.baseUrl)
                null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: ServerFailure) {
                error
            }
        }

        /** Bereikbaar én bruikbaar: de map moet met deze gegevens leesbaar zijn (Depth 0). */
        suspend fun ping(account: MediaServerAccount, http: OkHttpClient = ServerHttp.client): Boolean {
            val client = WebDavClient(account.url, account.username, account.secret, http)
            val target = ServerAddress.normalize(account.url)?.toHttpUrlOrNull() ?: return false
            return try {
                val reply = client.propfind(target, depth = "0")
                when (reply.code) {
                    200, 207, 301, 302, 307, 308 -> true
                    401, 403, 404, 405, 501 -> false
                    else -> reply.code < 500
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
        }
    }
}
