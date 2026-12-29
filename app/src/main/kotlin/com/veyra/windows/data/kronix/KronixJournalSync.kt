package com.veyra.windows.data.kronix

import com.veyra.windows.data.personal.JournalLogic
import com.veyra.windows.data.personal.JournalNote
import com.veyra.windows.data.personal.JournalStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/**
 * Het kijkdagboek via Kronix (Apple: `KronixJournalSync` in `Shared/Kronix/KronixJournalSync.swift`):
 * de notities staan als `note`-rijen in je Kronix-bibliotheek, dezelfde die de website bij een titel
 * toont. Bij het ophalen wint de nieuwste notitie, wat elders gewist is verdwijnt, en wat dit toestel
 * nog niet verstuurd had blijft staan.
 */
class KronixJournalSync(
    private val api: KronixApi,
    private val journal: JournalStore,
    private val outbox: KronixOutbox,
    private val account: () -> String?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val scope: CoroutineScope,
    private val active: () -> Boolean = { true },
    private val onQueued: () -> Unit = {},
) {
    private val mutex = Mutex()

    /** Leest de notities van Kronix, voegt ze samen met dit toestel en zet wat hier nieuwer is in de wachtrij. */
    suspend fun refresh() {
        mutex.withLock {
            if (!active()) return
            val profile = account()?.takeIf { it.isNotBlank() } ?: return
            val rows = runCatching { api.libraryRows("note") }.getOrNull() ?: return
            val remote = LinkedHashMap<String, JournalNote>()
            for (row in rows) {
                val value = runCatching { JSONObject(row.valueJSON) }.getOrNull() ?: continue
                val text = value.optString("text")
                if (text.isEmpty()) continue
                remote[row.contentID] = JournalNote(
                    text = text,
                    updatedAt = row.updatedAt,
                    title = row.title.takeIf { it.isNotBlank() },
                )
            }
            // Na het wachten kan de koppeling intussen verbroken zijn.
            if (!active()) return
            val pending = outbox.pendingLibrary()
                .filter { it.kind == "note" }
                .mapTo(HashSet()) { it.contentID }
            val result = JournalLogic.merge(journal.notes(), remote, pending, profile)
            if (!journal.replaceAll(result.notes)) return
            if (result.upload.isNotEmpty()) {
                outbox.addLibrary(result.upload.map { (key, note) -> change(key, note) })
                onQueued()
            }
        }
    }

    /**
     * Na bewaren of wissen op dit toestel. Alleen titels met een TMDB-nummer en veilige tekst gaan
     * naar Kronix; de rest blijft lokaal (Apple: `KronixJournalSync.changed`).
     */
    fun onLocalChanged(key: String, title: String) {
        if (!active()) return
        scope.launch {
            mutex.withLock {
                if (!active() || !key.startsWith("tmdb:")) return@withLock
                val note = journal.note(key)
                val change = if (note != null) {
                    if (!JournalLogic.canSync(note.text, key)) return@withLock
                    change(key, note)
                } else {
                    KronixLibraryChange("note", key, title.take(200), null, clock(), deleted = true)
                }
                outbox.addLibrary(listOf(change))
                onQueued()
            }
        }
    }

    private fun change(key: String, note: JournalNote): KronixLibraryChange {
        val value = JSONObject().put("text", note.text)
        note.title?.takeIf { it.isNotBlank() }?.let { value.put("title", it.take(200)) }
        return KronixLibraryChange(
            kind = "note",
            contentID = key,
            title = note.title?.take(200).orEmpty(),
            score = null,
            updatedAt = note.updatedAt,
            deleted = false,
            valueJSON = value.toString(),
        )
    }
}
