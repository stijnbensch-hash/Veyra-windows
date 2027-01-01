package com.veyra.windows.data.servers

import com.veyra.windows.data.iptv.ProviderQuestions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Een antwoord met status, tekst en koppen; dezelfde vorm voor elke serversoort. */
data class HttpReply(val code: Int, val body: String, val headers: Headers)

/**
 * Gedeelde transportlaag voor de mediaservers. Blokkeert op een IO-thread (zoals de Android-clients)
 * en leest nooit meer dan [maxBytes], zodat een kapotte of vijandige server het geheugen niet vult.
 */
object ServerHttp {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            // Een vraag aan een IPTV-aanbieder gaat nooit naast een stroom open; andere adressen merken hier niets van.
            .addInterceptor(ProviderQuestions())
            .build()
    }

    fun defaultClient(): OkHttpClient = client

    suspend fun call(
        request: Request,
        http: OkHttpClient = client,
        maxBytes: Long = 4L * 1024 * 1024,
        networkMessage: String = "Geen verbinding met de server.",
    ): HttpReply = withContext(Dispatchers.IO) {
        val response = try {
            http.newCall(request).execute()
        } catch (error: IOException) {
            throw ServerFailure(networkMessage)
        }
        response.use { reply ->
            val source = reply.body?.source()
            val body = if (source == null) "" else {
                source.request(maxBytes + 1)
                if (source.buffer.size > maxBytes) throw ServerFailure("Het antwoord van de server is te groot.")
                source.readUtf8()
            }
            HttpReply(reply.code, body, reply.headers)
        }
    }
}
