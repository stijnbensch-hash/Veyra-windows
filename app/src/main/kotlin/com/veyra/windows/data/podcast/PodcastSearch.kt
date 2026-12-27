package com.veyra.windows.data.podcast

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

/** Een nieuwe aflevering van een gevolgde aanbieder, met de podcast waar ze bij hoort. */
data class PodcastProviderItem(val show: PodcastSearchResult, val episode: PodcastEpisode) {
    val key: String get() = show.feedUrl + "\n" + episode.id
}

data class PodcastSearchResult(
    val feedUrl: String,
    val title: String,
    val author: String?,
    val artworkUrl: String?,
    val language: String?,
    /** Het nummer bij de zoekdienst, om na te vragen of de afleveringen video zijn. */
    val indexId: Long = 0,
) {
    val id: String get() = feedUrl
}

/**
 * Podcasts zoeken bij Podcast Index (Apple: `VeyraPodcastSearch`, Google TV: `PodcastSearch`).
 * Alleen beschikbaar als de gebruiker zijn eigen sleutel en geheim heeft ingevuld; die staan in de
 * Windows Credential Manager. Zonder sleutel is er geen zoekveld en blijven abonneren op een
 * feedadres en alles daarna gewoon werken. Alleen zoektermen, en voor aanbevelingen onderwerpen,
 * taal en land, gaan naar die dienst.
 */
class PodcastSearchClient(
    private val keyProvider: () -> String,
    private val secretProvider: () -> String,
    private val localeProvider: () -> Locale = { Locale.getDefault() },
    private val baseUrl: String = "https://api.podcastindex.org",
    private val http: OkHttpClient = PodcastStore.defaultClient(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val isAvailable: Boolean get() = keyProvider().isNotBlank() && secretProvider().isNotBlank()

    /** De taal en het land van het toestel, voor aanbevelingen en zoekvolgorde. */
    val systemLocale: Locale get() = localeProvider()

    /** Bekende aanbieders als knoppen op de pagina Toevoegen (geen ingebouwde lijst met feeds). */
    fun providers(locale: Locale = systemLocale): List<String> {
        val flemish = listOf(
            "VRT", "Radio 1", "Studio Brussel", "MNM", "Klara", "HLN", "De Standaard", "Het Nieuwsblad",
            "De Morgen", "De Tijd", "Knack", "Humo", "VTM", "RTBF",
        )
        val dutch = listOf("NPO", "NOS", "BNR", "de Volkskrant", "NRC", "AD", "FD", "Tonny Media", "Dag en Nacht")
        return when (locale.language) {
            "nl" -> if (locale.country == "BE") flemish + dutch else dutch + listOf("VRT", "De Standaard")
            "fr" -> (if (locale.country == "BE") listOf("RTBF", "Le Soir") else emptyList()) +
                listOf("France Inter", "France Culture", "Arte", "Europe 1", "RTL")
            "de" -> listOf("ARD", "Deutschlandfunk", "ZDF", "ZEIT ONLINE", "DER SPIEGEL", "ORF", "SRF")
            else -> listOf("BBC", "NPR", "The New York Times", "The Guardian", "Wondery", "iHeart", "Vox", "CNN", "TED", "Slate")
        }
    }

    /** Welke resultaten echt van deze aanbieder zijn: de naam staat als heel woord bij de maker of in de titel. */
    fun publishedBy(provider: String, results: List<PodcastSearchResult>): List<PodcastSearchResult> {
        val wanted = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(provider) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
        val byAuthor = results.filter { it.author?.let(wanted::containsMatchIn) == true }
        return byAuthor.ifEmpty { results.filter { wanted.containsMatchIn(it.title) } }
    }

    /** De afleveringen uit een antwoord van `episodes/byfeedid`, bij de podcasts waar ze bij horen. */
    fun providerItems(body: String, shows: List<PodcastSearchResult>): List<PodcastProviderItem> {
        val items = runCatching { JSONObject(body).getJSONArray("items") }.getOrNull() ?: return emptyList()
        val byNumber = shows.filter { it.indexId > 0 }.associateBy { it.indexId }
        return (0 until items.length()).mapNotNull { i ->
            val item = items.optJSONObject(i) ?: return@mapNotNull null
            val show = byNumber[item.optLong("feedId")] ?: return@mapNotNull null
            val media = PodcastFeedParser.webUrl(item.optString("enclosureUrl")) ?: return@mapNotNull null
            val title = item.optString("title").ifEmpty { return@mapNotNull null }
            PodcastProviderItem(
                show,
                PodcastEpisode(
                    id = item.optString("guid").ifEmpty { media },
                    title = title,
                    published = item.optLong("datePublished").takeIf { it > 0 }?.times(1000),
                    duration = item.optLong("duration").takeIf { it > 0 },
                    mediaUrl = media,
                    isVideo = PodcastFeedParser.isVideo(item.optString("enclosureType").lowercase(), media),
                    artworkUrl = PodcastFeedParser.webUrl(item.optString("image")),
                    isExplicit = item.optInt("explicit") == 1,
                ),
            )
        }
    }

    /** Wat de gevolgde aanbieders de laatste twee weken uitbrachten, nieuwste eerst. */
    suspend fun newFromProviders(providers: List<String>, limit: Int = 30): List<PodcastProviderItem> {
        val since = clock() / 1000 - 14 * 86_400
        val found = ArrayList<List<PodcastProviderItem>>()
        for (provider in providers) {
            val shows = publishedBy(
                provider,
                optional("search/byterm", mapOf("q" to provider, "max" to "40")),
            ).filter { it.indexId > 0 }.take(20)
            if (shows.isEmpty()) continue
            val body = try {
                fetch(
                    "episodes/byfeedid",
                    mapOf(
                        "id" to shows.joinToString(",") { it.indexId.toString() },
                        "since" to since.toString(),
                        "max" to "40",
                    ),
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                continue
            }
            found.add(providerItems(body, shows))
        }
        return spread(found, limit)
    }

    /**
     * Zet de aanbieders en hun podcasts om en om: eerst van elke podcast de nieuwste, dan pas de tweede;
     * van één podcast hoogstens twee, want een nieuwsbulletin van elk uur vult anders de hele lijst.
     */
    fun spread(providers: List<List<PodcastProviderItem>>, limit: Int): List<PodcastProviderItem> {
        fun alternate(lists: List<List<PodcastProviderItem>>) =
            (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { round -> lists.mapNotNull { it.getOrNull(round) } }
        val mixed = providers.map { items ->
            alternate(
                items.groupBy { it.show.feedUrl }.values.map { show ->
                    show.sortedByDescending { it.episode.published ?: 0L }.take(2)
                }.sortedByDescending { it.first().episode.published ?: 0L },
            )
        }
        return alternate(mixed).distinctBy { it.key }.take(limit)
    }

    /** SHA-1 van sleutel, geheim en tijdstip, als hex. */
    fun authorization(key: String, secret: String, time: String): String =
        MessageDigest.getInstance("SHA-1").digest((key + secret + time).toByteArray())
            .joinToString("") { "%02x".format(it) }

    /** De waarden voor `lang`: feeds noemen hun taal met en zonder land ("en", "en-us"). */
    fun languages(locale: Locale): String {
        val code = locale.language.lowercase().ifEmpty { "en" }
        val common = when (code) {
            "en" -> listOf("us", "gb")
            "nl" -> listOf("nl", "be")
            else -> listOf(code)
        }
        val regions = listOf(locale.country.lowercase()).filter { it.isNotEmpty() } + common
        return (listOf(code) + regions.map { "$code-$it" }).distinct().joinToString(",")
    }

    fun results(body: String, locale: Locale = systemLocale): List<PodcastSearchResult> {
        val feeds = runCatching { JSONObject(body).getJSONArray("feeds") }.getOrNull() ?: return emptyList()
        val found = (0 until feeds.length()).mapNotNull { i ->
            val feed = feeds.optJSONObject(i) ?: return@mapNotNull null
            val url = PodcastFeedParser.webUrl(feed.optString("url")) ?: return@mapNotNull null
            val title = feed.optString("title").ifEmpty { return@mapNotNull null }
            PodcastSearchResult(
                feedUrl = url,
                title = title,
                author = feed.optString("author").ifEmpty { null },
                artworkUrl = PodcastFeedParser.webUrl(feed.optString("artwork"))
                    ?: PodcastFeedParser.webUrl(feed.optString("image")),
                language = feed.optString("language").ifEmpty { null },
                indexId = feed.optLong("id"),
            )
        }.distinctBy { it.feedUrl }
        // Wat in de taal van het toestel is eerst; verder de volgorde van de dienst.
        return found.sortedBy {
            if (it.language?.lowercase()?.startsWith(locale.language.lowercase()) == true) 0 else 1
        }
    }

    suspend fun search(term: String): List<PodcastSearchResult> =
        request("search/byterm", mapOf("q" to term, "max" to "40"))

    /** Zoekwoorden om Belgische podcasts in de aanbevelingen te krijgen: veel feeds noemen alleen "nl", zonder land. */
    val belgianRecommendationTerms = listOf("VRT", "HLN", "De Standaard", "Studio Brussel")

    /** Om en om, zonder dubbele: eerst iets van dichtbij, dan iets algemeen. */
    fun mixed(
        local: List<PodcastSearchResult>,
        general: List<PodcastSearchResult>,
        limit: Int = 20,
    ): List<PodcastSearchResult> =
        (0 until maxOf(local.size, general.size))
            .flatMap { listOfNotNull(local.getOrNull(it), general.getOrNull(it)) }
            .distinctBy { it.feedUrl }.take(limit)

    /** De taal van het toestel in het eigen land ("nl-be"), als dat land bekend is. */
    private val localLanguage: String?
        get() {
            val locale = systemLocale
            return locale.country.lowercase().takeIf { it.isNotEmpty() }?.let { locale.language.lowercase() + "-" + it }
        }

    private suspend fun optional(path: String, query: Map<String, String>): List<PodcastSearchResult> =
        try {
            request(path, query)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

    /** Populair in de taal van het toestel, bij voorkeur binnen de onderwerpen van je podcasts, gemengd met het eigen land. */
    suspend fun recommended(categories: List<String>): List<PodcastSearchResult> {
        val locale = systemLocale
        val language = languages(locale)
        var general = if (categories.isEmpty()) emptyList()
        else request("podcasts/trending", mapOf("max" to "20", "lang" to language, "cat" to categories.joinToString(",")))
        if (general.size < 5) general = request("podcasts/trending", mapOf("max" to "20", "lang" to language))
        val own = localLanguage ?: return general
        val local = ArrayList<PodcastSearchResult>()
        if (own == "nl-be") {
            for (term in belgianRecommendationTerms) {
                local += optional("search/byterm", mapOf("q" to term, "max" to "10"))
                    .filter { it.language?.lowercase()?.startsWith("nl") == true }.take(3)
            }
        }
        local += optional("podcasts/trending", mapOf("max" to "20", "lang" to own))
        return mixed(local, general)
    }

    /** Podcasts in de taal van het toestel die net iets nieuws uitbrachten, ook uit het eigen land. */
    suspend fun released(): List<PodcastSearchResult> {
        val general = request("recent/feeds", mapOf("max" to "20", "lang" to languages(systemLocale)))
        val own = localLanguage ?: return general
        return mixed(optional("recent/feeds", mapOf("max" to "20", "lang" to own)), general)
    }

    /** Of de aflevering(en) in een antwoord van `episodes/byfeedid` video zijn. */
    fun hasVideoEpisode(body: String): Boolean {
        val items = runCatching { JSONObject(body).getJSONArray("items") }.getOrNull() ?: return false
        return (0 until items.length()).any {
            items.optJSONObject(it)?.optString("enclosureType")?.lowercase()?.startsWith("video/") == true
        }
    }

    /** Welke resultaten video zijn: per podcast de nieuwste aflevering navragen, acht tegelijk. */
    suspend fun videoIds(results: List<PodcastSearchResult>, limit: Int = 60): Set<String> = coroutineScope {
        results.filter { it.indexId > 0 }.distinctBy { it.feedUrl }.take(limit).chunked(8).flatMap { batch ->
            batch.map { result ->
                async {
                    val video = try {
                        hasVideoEpisode(fetch("episodes/byfeedid", mapOf("id" to result.indexId.toString(), "max" to "1")))
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                    if (video) result.feedUrl else null
                }
            }.awaitAll().filterNotNull()
        }
    }.toSet()

    /** Videopodcasts in de taal van het toestel, na controle dat ze echt video zijn. */
    suspend fun videoPodcasts(): List<PodcastSearchResult> {
        val locale = systemLocale
        val code = locale.language.lowercase()
        val own = (
            optional("podcasts/bymedium", mapOf("medium" to "video", "max" to "200")) +
                optional("search/byterm", mapOf("q" to "video podcast", "max" to "40"))
            ).filter { it.language?.lowercase()?.startsWith(code) == true }.distinctBy { it.feedUrl }
        val video = videoIds(own, 40)
        return own.filter { it.feedUrl in video }
    }

    private suspend fun request(path: String, query: Map<String, String>): List<PodcastSearchResult> =
        results(fetch(path, query))

    private suspend fun fetch(path: String, query: Map<String, String>): String = withContext(Dispatchers.IO) {
        val key = keyProvider()
        val secret = secretProvider()
        if (key.isBlank() || secret.isBlank()) throw PodcastException("Zoeken lukt nu niet.")
        val builder = "${baseUrl.trimEnd('/')}/api/1.0/$path".toHttpUrl().newBuilder()
        query.forEach { (name, value) -> builder.addQueryParameter(name, value) }
        val time = (clock() / 1000).toString()
        val request = Request.Builder()
            .url(builder.build())
            .header("User-Agent", "Veyra/1.0")
            .header("X-Auth-Key", key)
            .header("X-Auth-Date", time)
            .header("Authorization", authorization(key, secret, time))
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw PodcastException("Zoeken lukt nu niet.")
            response.body?.string().orEmpty()
        }
    }
}
