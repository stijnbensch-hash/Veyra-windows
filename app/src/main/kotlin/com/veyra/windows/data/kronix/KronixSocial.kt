package com.veyra.windows.data.kronix

import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import org.json.JSONArray
import org.json.JSONObject

/** Eén persoon in Kronix, als vriend of als afzender van een aanbeveling (Apple: `KronixPerson`). */
data class KronixPerson(val handle: String, val displayName: String)

/** Een aanbeveling van een vriend aan jou of andersom (Apple: `KronixRecommendation`). */
data class KronixRecommendation(
    val id: String,
    val from: KronixPerson,
    val to: KronixPerson,
    val contentID: String,
    val title: String,
    val poster: String? = null,
    val note: String = "",
    val createdAt: Long = 0L,
    val read: Boolean = false,
)

/** Een lijst of collectie die de eigenaar met een vriend deelt (Apple: `KronixShare`). */
data class KronixShare(
    val id: String,
    val owner: KronixPerson,
    val with: KronixPerson,
    /** "collection" of "list". */
    val kind: String,
    val key: String,
    val name: String,
    val canEdit: Boolean = false,
    val logo: String? = null,
    val artwork: String? = null,
    val artworkX: Double? = null,
    val artworkY: Double? = null,
    val artworkZoom: Double? = null,
    val listKind: String? = null,
    val sort: String? = null,
) {
    val isMusicVideoList: Boolean get() = listKind == "musicvideo"
}

/** Eén titel of clip in een gedeelde lijst (Apple: `KronixSharedEntry`). */
data class KronixSharedEntry(
    val contentID: String,
    val title: String,
    val poster: String? = null,
    val addedBy: String = "",
    val mine: Boolean = false,
    val logo: String? = null,
    val artist: String? = null,
    val year: Int? = null,
) {
    /** "Madball · 2005", of leeg als de regel geen clip met gegevens is. */
    val credits: String
        get() = listOfNotNull(artist?.takeIf { it.isNotBlank() }, year?.let { it.toString() }).joinToString(" · ")
}

/** Een titel in de plank "Gedeeld met jou" op Home (Apple: `KronixSharedItem`). */
data class KronixSharedItem(
    val contentID: String,
    val title: String,
    val poster: String? = null,
    val from: String = "",
    val isNew: Boolean = false,
)

/**
 * Eén regel in de activiteit van vrienden: gekeken (`watched`), een recensie (`review`) of een
 * gedeelde lijst (`share`). Apple: `KronixActivity`.
 */
data class KronixActivity(
    val id: String,
    val type: String,
    val friend: KronixPerson,
    val at: Long,
    val contentID: String = "",
    val title: String = "",
    val poster: String? = null,
    val reviewID: String = "",
    val score: Int? = null,
    val shareID: String = "",
    val shareName: String = "",
)

/** Wat één vriend deed, voor een overzicht per vriend; afleveringen van één serie vormen samen één regel. */
data class KronixFriendActivity(
    val friend: KronixPerson,
    val rows: List<Row>,
) {
    data class Row(
        val activity: KronixActivity,
        val episodes: Set<String>,
    )
}

/** Per vriend: wie smaak vergelijken aan heeft gezet (Apple: `KronixTasteConsent`). */
data class KronixTasteConsent(
    val friend: KronixPerson,
    val mine: Boolean,
    val theirs: Boolean,
)

data class KronixMatchTitle(val contentID: String, val title: String, val poster: String? = null)

/** De uitkomst van Taste Match, alleen met toestemming van beide kanten (Apple: `KronixTasteMatch`). */
data class KronixTasteMatch(
    val score: Int? = null,
    val genres: List<String> = emptyList(),
    val watchlist: List<KronixMatchTitle> = emptyList(),
    val liked: List<KronixMatchTitle> = emptyList(),
)

/** Een gedeelde lijst met al zijn regels (Apple: `KronixSharedContent`). */
data class KronixSharedContent(
    val share: KronixShare,
    val entries: List<KronixSharedEntry>,
    val canEdit: Boolean,
)

/**
 * Het sociale deel van de Kronix-API (Apple: `KronixClient`'s `social...`-methodes, Google TV:
 * `KronixClient`). Apart van [KronixApi] zodat de synchronisatie-tests een eenvoudige namaak kunnen
 * houden zonder alle sociale routes te kennen.
 */
interface KronixSocialApi {
    /** Je eigen handle als jouw sociale profiel bij Kronix aan staat; `null` als het uit staat. */
    suspend fun socialHandle(): String?

    suspend fun friends(): List<KronixPerson>

    /** Wat vrienden keken, beoordeelden en deelden, nieuwste eerst. Alleen lezen. */
    suspend fun socialActivity(): List<KronixActivity>

    suspend fun tasteConsents(): List<KronixTasteConsent>

    /** Zet je eigen toestemming om met deze vriend te vergelijken aan of uit. */
    suspend fun setTasteConsent(handle: String, on: Boolean)

    suspend fun tasteMatch(handle: String): KronixTasteMatch

    suspend fun recommendations(sent: Boolean = false): List<KronixRecommendation>

    suspend fun recommend(to: String, contentID: String, note: String)

    suspend fun markRecommendationRead(id: String)

    suspend fun deleteRecommendation(id: String)

    suspend fun block(handle: String)

    /** Meldt een aanbeveling (`recommendation`), een recensie (`review`) of een persoon (`user`). */
    suspend fun report(kind: String, ref: String)

    suspend fun shares(incoming: Boolean): List<KronixShare>

    suspend fun share(kind: String, key: String, with: String)

    suspend fun unshare(id: String)

    suspend fun sharedContent(id: String): KronixSharedContent

    suspend fun addSharedEntry(
        id: String,
        contentID: String,
        title: String? = null,
        artist: String? = null,
        year: Int? = null,
        clearLogo: String? = null,
        artwork: String? = null,
        kind: String? = null,
    )

    /** De lijst zelf aanpassen als meewerkende vriend: wat niet meegaat blijft staan. */
    suspend fun editSharedList(id: String, patch: JSONObject)

    suspend fun removeSharedEntry(id: String, contentID: String)
}

/**
 * De regels van het delen met Kronix, los van netwerk, Compose en schijf (Apple: `KronixSocial.swift`
 * en `KronixSharedRemovalRule`): groeperen per vriend, posters en titels omzetten, regels als
 * "Verwijder" en de zinnen op de knoppen.
 */
object KronixSocialRule {
    /** Hoeveel titels "Gedeeld met jou" op Home hoogstens toont. */
    const val SHARED_ITEMS_LIMIT = 30
    /** Hoeveel gedeelde lijsten met je titels meekomen in "Gedeeld met jou". */
    const val SHARED_LISTS_LIMIT = 8
    /** Hoeveel kaarten per vriend in "Wat vrienden kijken" op Home staan. */
    const val FRIENDS_CARDS_PER_FRIEND = 5
    /** Hoeveel kaarten "Wat vrienden kijken" op Home hoogstens heeft. */
    const val FRIENDS_CARDS_LIMIT = 30
    /** Hoeveel regels van één vriend het activiteitenscherm eerst toont. */
    const val ACTIVITY_PREVIEW_ROWS = 5

    /**
     * Groepeert de activiteit per vriend (Apple: `KronixFriendActivity.group`). `items` staan nieuwste
     * eerst, dus de vriend met het nieuwste staat bovenaan. Afleveringen van dezelfde serie vormen
     * één regel met het aantal afleveringen erin.
     */
    fun groupByFriend(items: List<KronixActivity>): List<KronixFriendActivity> {
        val groups = ArrayList<KronixFriendActivity>()
        val friendIndex = HashMap<String, Int>()
        val seriesIndex = HashMap<String, Int>()
        for (activity in items) {
            val groupPosition = friendIndex.getOrPut(activity.friend.handle) {
                groups.add(KronixFriendActivity(activity.friend, emptyList()))
                groups.lastIndex
            }
            val parts = activity.contentID.split(':')
            val isEpisode = activity.type == "watched" && parts.size >= 4 && parts[0] == "tmdb" &&
                parts[1] == "tv" && parts[2].toIntOrNull() != null
            if (isEpisode) {
                val series = "${activity.friend.handle}|${parts[2]}"
                val rowIndex = seriesIndex[series]
                if (rowIndex != null) {
                    val row = groups[groupPosition].rows[rowIndex]
                    val rows = groups[groupPosition].rows.toMutableList()
                    rows[rowIndex] = row.copy(episodes = row.episodes + activity.contentID)
                    groups[groupPosition] = groups[groupPosition].copy(rows = rows)
                    continue
                }
                seriesIndex[series] = groups[groupPosition].rows.size
            }
            val row = KronixFriendActivity.Row(activity, if (isEpisode) setOf(activity.contentID) else emptySet())
            groups[groupPosition] = groups[groupPosition].copy(rows = groups[groupPosition].rows + row)
        }
        return groups
    }

    /**
     * Het adres van een poster van Kronix: een pad op de eigen server, of een volledig adres (de hoes
     * van een muziekvideo ligt buiten Kronix, Apple: `KronixSocialStore.posterURL`).
     */
    fun posterUrl(poster: String?, baseURL: String = KronixConfiguration.baseURL): String? {
        val clean = poster?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (clean.startsWith("https://") || clean.startsWith("http://")) return clean
        return baseURL.trimEnd('/') + if (clean.startsWith("/")) clean else "/$clean"
    }

    /**
     * De titel uit een gedeelde lijst of aanbeveling als [CatalogItem], om de gewone titelpagina te
     * openen (Apple: `KronixSocialStore.mediaItem`). Een aflevering opent haar serie. De poster mag
     * alleen van TMDB komen of van de eigen Kronix-server, nooit van een andere host.
     */
    fun mediaItem(
        contentID: String,
        title: String,
        poster: String?,
        baseURL: String = KronixConfiguration.baseURL,
    ): CatalogItem? {
        var parts = contentID.split(':')
        if (parts.size >= 4 && parts[1] == "tv") parts = parts.take(3)
        if (parts.size != 3 || parts[0] != "tmdb") return null
        val id = parts[2].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val isMovie = when (parts[1]) {
            "movie" -> true
            "tv" -> false
            else -> return null
        }
        val cleanBase = baseURL.trimEnd('/')
        val safePoster = posterUrl(poster, cleanBase)?.takeIf {
            it.startsWith("https://image.tmdb.org/") || it.startsWith("$cleanBase/")
        }
        return CatalogItem(
            id = id,
            kind = if (isMovie) MediaKind.Movie else MediaKind.Series,
            title = title.ifEmpty { contentID },
            overview = "",
            posterPath = null,
            backdropPath = null,
            year = null,
            rating = null,
            imdbId = null,
            posterUrlOverride = safePoster,
        )
    }

    /** De Kronix-content-id van een film of serie (`tmdb:movie:N` of `tmdb:tv:N`), of `null`. */
    fun contentIDFor(item: CatalogItem): String? {
        if (item.id <= 0) return null
        return "tmdb:${if (item.kind == MediaKind.Movie) "movie" else "tv"}:${item.id}"
    }

    /** De regel onder een activiteit in de lijst van een vriend (Apple: `KronixActivityView.line`). */
    fun activityLine(activity: KronixActivity, episodes: Int): String = when (activity.type) {
        "review" -> activity.score?.let { "Beoordeeld met een $it" } ?: "Recensie geschreven"
        "share" -> "Met je gedeeld"
        else -> if (episodes > 1) "$episodes afleveringen gekeken" else "Gekeken"
    }

    /** De meldingsregel van een gedeelde lijst: "Van Jan · Lijst · Meewerken". */
    fun shareMeta(prefix: String, share: KronixShare): String = buildString {
        append(prefix).append(' ')
        append(if (prefix == "Van") share.owner.displayName else share.with.displayName)
        append(" · ").append(if (share.kind == "list") "Lijst" else "Collectie")
        if (share.canEdit) append(" · Meewerken")
    }

    /** De stand van smaak vergelijken voor één vriend (Apple: `KronixTasteListView.status`). */
    fun tasteStatus(mine: Boolean, theirs: Boolean): String = when {
        mine && theirs -> "Vergelijken staat aan"
        mine -> "Wacht tot je vriend het ook aanzet."
        theirs -> "Je vriend heeft het al aangezet."
        else -> "Uit"
    }

    /**
     * De richtlijn voor delen (Apple: `KronixSharingRulesSection`). Delen kan pas nadat je hiermee
     * akkoord ging.
     */
    const val SHARING_RULES =
        "Deel niets dat beledigend, haatdragend, bedreigend, seksueel expliciet of onwettig is. Wat je " +
            "deelt kan gemeld worden. Meldingen worden bekeken, en wie zich niet aan de regels houdt " +
            "kan worden geblokkeerd of verwijderd. Zelf kun je anderen melden en blokkeren."

    /**
     * Welke aanbeveling bij "Verwijder" van een titel in "Gedeeld met jou" bij Kronix weg moet
     * (Apple: `KronixSharedRemovalRule`): een aanbeveling uit je inbox verdwijnt ook bij je vriend en
     * op je andere toestellen; een titel uit een gedeelde lijst blijft bij die lijst en wordt alleen
     * op dit toestel verborgen.
     */
    fun recommendationIDFor(contentID: String, inbox: List<KronixRecommendation>): String? =
        inbox.firstOrNull { it.contentID == contentID }?.id

    /** De muziekvideo-regel ("musicvideo:itunes:123") is geen film of serie voor de titelpagina. */
    fun isMusicVideo(contentID: String): Boolean = contentID.startsWith("musicvideo:")

    /** De titel of de content-id als er geen titel bekend is. */
    fun displayTitle(title: String, contentID: String): String = title.ifEmpty { contentID }
}

/** Lezers voor de sociale antwoorden van Kronix (Apple: `KronixClient`'s `person` en `social...`). */
object KronixSocialParsers {
    fun person(raw: JSONObject?): KronixPerson? {
        val handle = raw?.optString("handle", "")?.takeIf { it.isNotBlank() } ?: return null
        val name = raw.optString("displayName", "").takeIf { it.isNotBlank() } ?: handle
        return KronixPerson(handle, name)
    }

    fun friends(answer: JSONObject): List<KronixPerson> {
        val array = answer.optJSONArray("friends") ?: return emptyList()
        return (0 until array.length()).mapNotNull { person(array.optJSONObject(it)) }
    }

    /** Eén activiteit uit `/v1/dev/social/activity`; het nummer in de lijst maakt de id uniek. */
    fun activity(item: JSONObject, index: Int): KronixActivity? {
        val type = item.optString("type", "").takeIf { it.isNotBlank() } ?: return null
        val friend = person(item.optJSONObject("friend")) ?: return null
        val at = KronixDates.parse(item.optString("at")) ?: return null
        return KronixActivity(
            id = "$index-$type-${friend.handle}",
            type = type,
            friend = friend,
            at = at,
            contentID = item.optString("contentID", ""),
            title = item.optString("title", ""),
            poster = item.optString("poster", "").takeIf { it.isNotEmpty() },
            reviewID = item.optString("reviewID", ""),
            score = if (item.has("score")) item.optInt("score") else null,
            shareID = item.optString("shareID", ""),
            shareName = item.optString("shareName", ""),
        )
    }

    fun activities(answer: JSONObject): List<KronixActivity> {
        val array = answer.optJSONArray("items") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let { activity(it, index) }
        }
    }

    fun tasteConsents(answer: JSONObject): List<KronixTasteConsent> {
        val array = answer.optJSONArray("items") ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val friend = person(item.optJSONObject("friend")) ?: return@mapNotNull null
            KronixTasteConsent(friend, item.optBoolean("mine", false), item.optBoolean("theirs", false))
        }
    }

    private fun matchTitles(answer: JSONObject, key: String): List<KronixMatchTitle> {
        val array = answer.optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val contentID = item.optString("contentID", "").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            KronixMatchTitle(
                contentID = contentID,
                title = item.optString("title", ""),
                poster = item.optString("poster", "").takeIf { it.isNotEmpty() },
            )
        }
    }

    fun tasteMatch(answer: JSONObject): KronixTasteMatch = KronixTasteMatch(
        score = if (answer.has("score")) answer.optInt("score") else null,
        genres = answer.optJSONArray("genres")?.let { array ->
            (0 until array.length()).mapNotNull { array.optString(it, "").takeIf { text -> text.isNotEmpty() } }
        }.orEmpty(),
        watchlist = matchTitles(answer, "watchlist"),
        liked = matchTitles(answer, "liked"),
    )

    fun recommendation(item: JSONObject): KronixRecommendation? {
        val id = item.optString("id", "").takeIf { it.isNotEmpty() } ?: return null
        val contentID = item.optString("contentID", "").takeIf { it.isNotEmpty() } ?: return null
        val from = person(item.optJSONObject("from")) ?: return null
        val to = person(item.optJSONObject("to")) ?: return null
        return KronixRecommendation(
            id = id,
            from = from,
            to = to,
            contentID = contentID,
            title = item.optString("title", ""),
            poster = item.optString("poster", "").takeIf { it.isNotEmpty() },
            note = item.optString("note", ""),
            createdAt = KronixDates.parse(item.optString("createdAt")) ?: 0L,
            read = item.optBoolean("read", false),
        )
    }

    fun recommendations(answer: JSONObject): List<KronixRecommendation> {
        val array = answer.optJSONArray("items") ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let(::recommendation) }
    }

    fun share(item: JSONObject, fallbackID: String = ""): KronixShare? {
        val id = item.optString("id", "").ifEmpty { fallbackID }.takeIf { it.isNotEmpty() } ?: return null
        val owner = person(item.optJSONObject("owner")) ?: return null
        val with = person(item.optJSONObject("with")) ?: return null
        val kind = item.optString("kind", "").takeIf { it.isNotEmpty() } ?: return null
        val key = item.optString("key", "").takeIf { it.isNotEmpty() } ?: return null
        fun optNullableDouble(name: String): Double? = if (item.has(name) && !item.isNull(name)) item.optDouble(name) else null
        return KronixShare(
            id = id,
            owner = owner,
            with = with,
            kind = kind,
            key = key,
            name = item.optString("name", ""),
            canEdit = item.optBoolean("canEdit", false),
            logo = item.optString("logo", "").takeIf { it.isNotEmpty() },
            artwork = item.optString("artwork", "").takeIf { it.isNotEmpty() },
            artworkX = optNullableDouble("artworkX"),
            artworkY = optNullableDouble("artworkY"),
            artworkZoom = optNullableDouble("artworkZoom"),
            listKind = item.optString("listKind", "").takeIf { it.isNotEmpty() },
            sort = item.optString("sort", "").takeIf { it.isNotEmpty() },
        )
    }

    fun shares(answer: JSONObject): List<KronixShare> {
        val array = answer.optJSONArray("items") ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let { item -> share(item) } }
    }

    private fun sharedEntry(item: JSONObject): KronixSharedEntry? {
        val contentID = item.optString("contentID", "").takeIf { it.isNotEmpty() } ?: return null
        return KronixSharedEntry(
            contentID = contentID,
            title = item.optString("title", ""),
            poster = item.optString("poster", "").takeIf { it.isNotEmpty() },
            addedBy = item.optString("addedBy", ""),
            mine = item.optBoolean("mine", false),
            logo = item.optString("logo", "").takeIf { it.isNotEmpty() },
            artist = item.optString("artist", "").takeIf { it.isNotEmpty() },
            year = if (item.has("year") && !item.isNull("year")) item.optInt("year").takeIf { it > 0 } else null,
        )
    }

    fun sharedContent(answer: JSONObject, fallbackID: String): KronixSharedContent? {
        val shareObject = answer.optJSONObject("share") ?: return null
        val share = share(shareObject, fallbackID) ?: return null
        val array = answer.optJSONArray("entries") ?: JSONArray()
        val entries = (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let(::sharedEntry) }
        return KronixSharedContent(share = share, entries = entries, canEdit = answer.optBoolean("canEdit", false))
    }
}
