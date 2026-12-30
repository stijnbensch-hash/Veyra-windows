package com.veyra.windows.data.iptv

/** Zuivere regels voor eigen kanaalmappen (Apple: `LiveTVFolder`, Google TV: `LiveFolders.kt`). */
object LiveFolders {
    const val CATEGORY_PREFIX = "__folder:"
    const val MAX_FOLDERS = 30
    const val MAX_CHANNELS = 500
    const val MAX_TITLE = 40

    fun categoryId(folderId: String): String = CATEGORY_PREFIX + folderId

    fun folderOf(category: String, folders: List<LiveFolder>): LiveFolder? =
        if (category.startsWith(CATEGORY_PREFIX)) {
            folders.firstOrNull { it.id == category.removePrefix(CATEGORY_PREFIX) }
        } else null

    fun cleanTitle(raw: String): String? =
        raw.replace(Regex("\\s+"), " ").trim().take(MAX_TITLE).trim().takeIf { it.isNotEmpty() }

    /** De zenders van een map die in de geladen lijst bestaan, in mapvolgorde. */
    fun channels(folder: LiveFolder, all: List<IptvChannel>): List<IptvChannel> {
        val byId = all.associateBy { it.id }
        return folder.channelIds.mapNotNull { byId[it] }
    }

    /** Kan deze titel als nieuwe map? Null bij leeg, al in gebruik (hoofdletterongevoelig) of vol. */
    fun canAdd(folders: List<LiveFolder>, title: String): String? {
        val clean = cleanTitle(title) ?: return null
        if (folders.size >= MAX_FOLDERS || folders.any { it.title.equals(clean, ignoreCase = true) }) return null
        return clean
    }

    fun canRename(folders: List<LiveFolder>, id: String, title: String): String? {
        val clean = cleanTitle(title) ?: return null
        if (folders.none { it.id == id } || folders.any { it.id != id && it.title.equals(clean, ignoreCase = true) }) return null
        return clean
    }
}

/**
 * Meerdere live-zenders naast elkaar (Apple: `MultiviewController`, Google TV: `Multiview.kt`).
 * Alleen het actieve vak heeft geluid. Twee tot vier zenders; het raster is twee kolommen vanaf drie.
 */
object Multiview {
    const val MIN = 2
    const val MAX = 4

    data class State(val channels: List<IptvChannel?>, val active: Int = 0)

    fun columns(count: Int): Int = if (count <= 2) count.coerceAtLeast(1) else 2
    fun rows(count: Int): Int = if (count <= 2) 1 else (count + 1) / 2

    /**
     * Vult de vakken met favorieten in volgorde, dan met andere zenders; minder zenders dan vakken laat
     * vakken leeg. [fits] zegt of een zender nog past naast de zenders die al gekozen zijn: wat de
     * aanbieder niet meer toelaat blijft weg, anders breekt hij een vak af dat al speelt.
     */
    fun start(
        count: Int,
        favorites: List<IptvChannel>,
        others: List<IptvChannel>,
        fits: (IptvChannel, List<IptvChannel>) -> Boolean = { _, _ -> true },
    ): State {
        val n = count.coerceIn(MIN, MAX)
        val picked = ArrayList<IptvChannel>(n)
        for (channel in favorites + others) {
            if (picked.size == n) break
            if (picked.any { it.id == channel.id } || !fits(channel, picked)) continue
            picked += channel
        }
        return State(List(n) { picked.getOrNull(it) }, 0)
    }

    /** Verplaatst het actieve vak in het raster; blijft staan als die richting geen vak heeft. */
    fun move(state: State, dx: Int, dy: Int): Int {
        val cols = columns(state.channels.size)
        val row = state.active / cols
        val col = state.active % cols
        val target = (row + dy) * cols + (col + dx)
        val sameRow = col + dx in 0 until cols
        return if (sameRow && row + dy >= 0 && target in 0 until state.channels.size) target else state.active
    }

    fun set(state: State, index: Int, channel: IptvChannel?): State {
        if (index !in state.channels.indices) return state
        return state.copy(channels = state.channels.mapIndexed { i, current -> if (i == index) channel else current })
    }

    fun activate(state: State, index: Int): State =
        if (index in state.channels.indices) state.copy(active = index) else state

    /** De zenders die nu in beeld staan, op het actieve vak na. */
    fun others(state: State): List<IptvChannel> =
        state.channels.filterIndexed { index, _ -> index != state.active }.filterNotNull()
}
