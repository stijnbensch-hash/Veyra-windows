package com.veyra.windows.data.iptv

import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import java.io.IOException

/**
 * Laat elke vraag aan een IPTV-aanbieder langs [ProviderLine] gaan: de stand van het abonnement, de lijsten en de gids (Apple:
 * `ProviderLine.ask`). Zit in de gedeelde client, zodat ook een nieuwe vraag er niet omheen kan. Andere adressen gaan er
 * ongemerkt doorheen; een stroom regelt de speler zelf.
 */
class ProviderQuestions(
    private val accountOf: (String) -> String? = { IptvAccounts.shared.subscription(it) },
    private val line: () -> ProviderLine = { ProviderLine.shared },
) : Interceptor {
    /** Voor de controle vlak voor het spelen. */
    object First

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        val isQuestion = url.pathSegments.lastOrNull()?.lowercase() in PAGES && url.queryParameter("username") != null
        val account = if (isQuestion) accountOf(url.toString()) else null
        if (account == null) return chain.proceed(request)
        val call = chain.call()
        val door = line()
        val question = door.ask(account, request.tag(First::class.java) != null, { call.isCanceled() }, { call.cancel() })
        val response = try {
            chain.proceed(request)
        } catch (failure: Throwable) {
            door.answered(question)
            if (question.dropped && failure is IOException) throw LineRefused(LineRefused.BUSY)
            throw failure
        }
        val body = response.body ?: return response.also { door.answered(question) }
        // De verbinding loopt tot het antwoord gelezen of gesloten is.
        val source = object : ForwardingSource(body.source()) {
            override fun read(sink: Buffer, byteCount: Long): Long = try {
                super.read(sink, byteCount)
            } catch (failure: IOException) {
                if (question.dropped) throw LineRefused(LineRefused.BUSY)
                throw failure
            }

            override fun close() {
                try {
                    super.close()
                } finally {
                    door.answered(question)
                }
            }
        }
        return response.newBuilder().body(source.buffer().asResponseBody(body.contentType(), body.contentLength())).build()
    }

    private companion object {
        val PAGES = setOf("player_api.php", "xmltv.php", "get.php")
    }
}
