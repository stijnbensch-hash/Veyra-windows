package com.veyra.windows.data.servers

import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Digest-authenticatie voor WebDAV (RFC 7616, met de MD5-vorm van RFC 2617), port van Apple's
 * `WebDAVDigestAuth.swift`. Niet elke NAS doet Basic: Apache, Nextcloud en sommige Synology-instellingen
 * eisen Digest. De berekening staat los van het netwerk, zodat hij zonder server te testen is.
 */
object WebDavDigestAuth {
    data class Challenge(
        val realm: String,
        val nonce: String,
        val opaque: String?,
        /** "MD5", "MD5-sess", "SHA-256" of "SHA-256-sess". */
        val algorithm: String,
        /** Wat de server aanbiedt: "auth" en/of "auth-int"; leeg betekent de oude vorm zonder qop. */
        val qops: List<String>,
        val stale: Boolean,
    )

    /** Leest de `WWW-Authenticate`-header. Alleen de Digest-vorm; Basic verstuurt de client zelf al. */
    fun parse(header: String): Challenge? {
        val trimmed = header.trim()
        if (!trimmed.lowercase(Locale.ROOT).startsWith("digest ")) return null
        var rest = trimmed.substring("digest ".length)

        val fields = LinkedHashMap<String, String>()
        while (true) {
            rest = rest.trimStart { it == ' ' || it == ',' || it == '\t' || it == '\n' || it == '\r' }
            val equals = rest.indexOf('=')
            if (equals < 0) break
            val name = rest.substring(0, equals).trim().lowercase(Locale.ROOT)
            rest = rest.substring(equals + 1)

            val value: String
            if (rest.startsWith("\"")) {
                rest = rest.substring(1)
                val out = StringBuilder()
                var escaped = false
                var index = 0
                while (index < rest.length) {
                    val ch = rest[index]
                    index++
                    if (escaped) {
                        out.append(ch)
                        escaped = false
                        continue
                    }
                    if (ch == '\\') {
                        escaped = true
                        continue
                    }
                    if (ch == '"') break
                    out.append(ch)
                }
                rest = rest.substring(index)
                value = out.toString()
            } else {
                val comma = rest.indexOf(',')
                val raw = if (comma < 0) rest else rest.substring(0, comma)
                rest = if (comma < 0) "" else rest.substring(comma)
                value = raw.trim()
            }
            if (name.isNotEmpty()) fields[name] = value
        }

        val realm = fields["realm"] ?: return null
        val nonce = fields["nonce"]?.takeIf { it.isNotEmpty() } ?: return null
        val qops = (fields["qop"] ?: "")
            .split(',')
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
        return Challenge(
            realm = realm,
            nonce = nonce,
            opaque = fields["opaque"],
            algorithm = fields["algorithm"] ?: "MD5",
            qops = qops,
            stale = (fields["stale"] ?: "").lowercase(Locale.ROOT) == "true",
        )
    }

    /**
     * De `Authorization`-header voor één verzoek, of null bij een algoritme dat deze code niet kent
     * (dan blijft de oorspronkelijke fout staan in plaats van een verkeerd antwoord te sturen).
     */
    fun authorization(
        challenge: Challenge,
        method: String,
        uri: String,
        username: String,
        password: String,
        body: ByteArray?,
        cnonce: String,
        nonceCount: Int,
    ): String? {
        val algorithm = challenge.algorithm.lowercase(Locale.ROOT)
        val session = algorithm.endsWith("-sess")
        val base = if (session) algorithm.removeSuffix("-sess") else algorithm

        fun hex(data: ByteArray): String? {
            val name = when (base) {
                "md5" -> "MD5"
                "sha-256" -> "SHA-256"
                else -> return null
            }
            return runCatching {
                MessageDigest.getInstance(name).digest(data).joinToString("") { "%02x".format(it) }
            }.getOrNull()
        }
        fun hash(text: String): String? = hex(text.toByteArray(Charsets.UTF_8))

        // qop: liever auth (geen body-hash) dan auth-int; de server moet het aangebodene accepteren.
        val qop = when {
            challenge.qops.contains("auth") -> "auth"
            challenge.qops.contains("auth-int") -> "auth-int"
            else -> null
        }

        var ha1 = hash("$username:${challenge.realm}:$password") ?: return null
        val ha2Part = hash("$method:$uri") ?: return null
        if (session) {
            ha1 = hash("$ha1:${challenge.nonce}:$cnonce") ?: return null
        }

        val ha2: String
        if (qop == "auth-int") {
            val bodyHash = hex(body ?: ByteArray(0)) ?: return null
            ha2 = hash("$method:$uri:$bodyHash") ?: return null
        } else {
            ha2 = ha2Part
        }

        val nc = "%08x".format(nonceCount)
        val response = if (qop != null) {
            hash("$ha1:${challenge.nonce}:$nc:$cnonce:$qop:$ha2") ?: return null
        } else {
            hash("$ha1:${challenge.nonce}:$ha2") ?: return null
        }

        val parts = ArrayList<String>()
        parts += "username=\"$username\""
        parts += "realm=\"${challenge.realm}\""
        parts += "nonce=\"${challenge.nonce}\""
        parts += "uri=\"$uri\""
        parts += "algorithm=${challenge.algorithm}"
        parts += "response=\"$response\""
        if (qop != null) {
            parts += "qop=$qop"
            parts += "nc=$nc"
            parts += "cnonce=\"$cnonce\""
        }
        challenge.opaque?.let { parts += "opaque=\"$it\"" }
        return "Digest " + parts.joinToString(", ")
    }

    /** Een verse `cnonce` voor één verzoek; houdt de nonce-teller uniek. */
    fun makeCnonce(): String = UUID.randomUUID().toString().replace("-", "").lowercase(Locale.ROOT)
}

/**
 * De Digest-challenge per server en gebruiker. Eén challenge geldt voor alle mappen van die server;
 * de teller (`nc`) hoort bij elke volgende vraag op te hogen, anders kan een strikte server de herhaling
 * als replay weigeren. Port van Apple's `WebDAVDigestCache`.
 */
object WebDavDigestCache {
    private val challenges = ConcurrentHashMap<String, WebDavDigestAuth.Challenge>()
    private val counts = ConcurrentHashMap<String, Int>()

    fun challengeFor(key: String): WebDavDigestAuth.Challenge? = challenges[key]

    fun store(key: String, challenge: WebDavDigestAuth.Challenge) {
        // Een nieuwe challenge (nieuwe nonce) begint weer bij 1.
        if (challenges[key]?.nonce != challenge.nonce) counts[key] = 0
        challenges[key] = challenge
    }

    fun nextCount(key: String): Int = synchronized(counts) {
        val next = (counts[key] ?: 0) + 1
        counts[key] = next
        next
    }

    fun forget(key: String) {
        challenges.remove(key)
        counts.remove(key)
    }

    fun removeAll() {
        challenges.clear()
        counts.clear()
    }
}
