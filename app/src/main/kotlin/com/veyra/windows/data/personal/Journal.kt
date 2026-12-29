package com.veyra.windows.data.personal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/**
 * Eén notitie bij een film of serie in het kijkdagboek (Apple: `VeyraJournalNote`). De sleutel is
 * dezelfde titelsleutel als in de aanbevelingen: "tmdb:movie:123" of "tmdb:tv:456".
 */
@Serializable
data class JournalNote(
    val text: String,
    val updatedAt: Long = 0L,
    val title: String? = null,
    /** Het Kronix-profiel waar deze notitie zo gezien is; staat ze daar niet meer, dan is ze elders gewist. */
    val syncedWith: String? = null,
)

/**
 * "Kijkdagboek" (Apple: `VeyraJournal` in Shared/Core/History/VeyraJournal.swift): je eigen notitie
 * bij een film of serie, in `journal.json` naast `history.json`. Nooit meer dan [MAX_LENGTH]
 * tekens per notitie en [MAX_NOTES] notities; de oudste notities vallen er dan af.
 *
 * Met Kronix gaan de notities mee naar je andere apparaten (Apple: `KronixJournalSync`). Elk
 * kijkprofiel heeft zijn eigen bestand (Apple: `VeyraJournal.url` per `VeyraWatchProfiles.active`).
 */
class JournalStore(
    val file: Path,
    /** Het actieve kijkprofiel; leeg of null blijft `journal.json`. */
    private val profile: () -> String? = { null },
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }
    private var loadedFile: Path = activeFile()
    private var notes: MutableMap<String, JournalNote> = load(loadedFile)

    private fun activeFile(): Path = WatchProfilesStore.scopedFile(file, profile())

    /** Wisselt van kijkprofiel: het dagboek van dat profiel wordt geladen. */
    private fun ensureProfile() {
        val target = activeFile()
        if (target != loadedFile) {
            loadedFile = target
            notes = load(target)
            revision++
        }
    }

    /** Wordt na een bewaarde of gewiste notitie aangeroepen (voor de Kronix-wachtrij). */
    @Volatile
    var onChanged: ((key: String, title: String, note: JournalNote?) -> Unit)? = null

    /**
     * Telt elke wijziging van de notities, ook die van buiten het bewerkingsscherm (bijvoorbeeld
     * een Kronix-ronde terwijl het dagboek openstaat). Compose-schermen lezen dit om te verversen.
     */
    var revision by mutableIntStateOf(0)
        private set

    private fun load(target: Path): MutableMap<String, JournalNote> = runCatching {
        if (!Files.exists(target)) return@runCatching LinkedHashMap()
        val text = Files.readString(target)
        val stored = runCatching { json.decodeFromString<Map<String, JournalNote>>(text) }
            .getOrElse {
                runCatching { Files.writeString(target.resolveSibling("${target.fileName}.unreadable"), text) }
                emptyMap()
            }
        LinkedHashMap(stored.filterKeys { it.isNotBlank() })
    }.getOrDefault(LinkedHashMap())

    @Synchronized
    fun notes(): Map<String, JournalNote> {
        ensureProfile()
        return notes.toMap()
    }

    @Synchronized
    fun note(key: String): JournalNote? {
        ensureProfile()
        return notes[key]
    }

    /**
     * Bewaart of wist (leeg) de notitie en geeft terug of ze op schijf staat. `false` als schrijven
     * mislukte; dan blijft de oude stand in het geheugen.
     */
    @Synchronized
    fun set(key: String, text: String, title: String? = null): Boolean {
        ensureProfile()
        if (key.isBlank()) return false
        val trimmed = text.trim().take(MAX_LENGTH)
        val updated = LinkedHashMap(notes)
        if (trimmed.isEmpty()) {
            updated.remove(key)
        } else {
            updated[key] = JournalNote(
                text = trimmed,
                updatedAt = now(),
                title = title?.takeIf { it.isNotBlank() } ?: notes[key]?.title,
            )
        }
        if (updated.size > MAX_NOTES) {
            val keep = updated.entries.sortedByDescending { it.value.updatedAt }.take(MAX_NOTES)
            val trimmedMap = LinkedHashMap<String, JournalNote>()
            keep.forEach { trimmedMap[it.key] = it.value }
            updated.clear()
            updated.putAll(trimmedMap)
        }
        return if (save(updated)) {
            notes = updated
            revision++
            onChanged?.invoke(key, updated[key]?.title ?: title.orEmpty(), updated[key])
            true
        } else {
            false
        }
    }

    /** Vervangt alle notities in een keer, bijvoorbeeld bij het herstellen van een back-up. */
    @Synchronized
    fun replaceAll(stored: Map<String, JournalNote>): Boolean {
        ensureProfile()
        val clean = LinkedHashMap<String, JournalNote>()
        stored.filterKeys { it.isNotBlank() }.forEach { (key, note) ->
            val text = note.text.trim().take(MAX_LENGTH)
            if (text.isNotEmpty()) clean[key] = note.copy(text = text)
        }
        return if (save(clean)) {
            notes = clean
            revision++
            true
        } else {
            false
        }
    }

    private fun save(stored: Map<String, JournalNote>): Boolean = runCatching {
        Files.createDirectories(loadedFile.parent)
        Files.writeString(loadedFile, json.encodeToString(stored))
        true
    }.getOrDefault(false)

    companion object {
        const val MAX_LENGTH = 2_000
        const val MAX_NOTES = 500
    }
}

/** Eén titel in het kijkdagboek: de sleutel ("tmdb:movie:123") en de titel die je kent. */
data class JournalEntry(val id: String, val title: String)

/**
 * De regels van het kijkdagboek zoals Apple's `VeyraJournalView.entries`: hoogstens honderd titels,
 * de laatst gekeken eerst, en titels met een notitie blijven er altijd bij.
 */
object JournalLogic {
    const val LIMIT = 100

    fun entries(events: List<WatchEvent>, notes: Map<String, JournalNote>): List<JournalEntry> {
        val seen = HashSet<String>()
        val result = ArrayList<JournalEntry>()
        for (event in events.sortedByDescending { it.startedAt }) {
            if (event.kind != "movie" && event.kind != "episode") continue
            val key = Replay.titleKey(event.contentId)
            if (!seen.add(key)) continue
            if (result.size >= LIMIT && notes[key] == null) continue
            result.add(JournalEntry(key, titleOf(event)))
        }
        return result
    }

    /** De titel die in het dagboek staat: bij een aflevering de serie, anders de titel zelf. */
    fun titleOf(event: WatchEvent): String =
        if (event.kind == "episode") event.seriesTitle?.takeIf { it.isNotBlank() } ?: event.title else event.title

    /**
     * Kan deze notitie naar Kronix? Alleen bij een film of serie met een TMDB-nummer; Kronix neemt
     * geen adressen of sleutels aan en hoogstens 2000 bytes (Apple: `VeyraJournal.canSync`).
     */
    fun canSync(text: String, key: String): Boolean {
        if (!key.startsWith("tmdb:movie:") && !key.startsWith("tmdb:tv:")) return false
        if (text.toByteArray(Charsets.UTF_8).size > JournalStore.MAX_LENGTH) return false
        val lower = text.lowercase()
        return !lower.contains("://") && !lower.contains("api_key=") && !lower.contains("token=")
    }

    /** Het samenvoegresultaat van [merge]: de nieuwe stand en wat nog naar Kronix moet. */
    data class MergeResult(val notes: Map<String, JournalNote>, val upload: Map<String, JournalNote>)

    /**
     * Voegt de notities van dit toestel en van Kronix samen: de nieuwste wint, wat elders gewist is
     * verdwijnt, en wat nog onderweg is (`pending`) blijft met rust (Apple: `VeyraJournal.merge`).
     */
    fun merge(
        local: Map<String, JournalNote>,
        remote: Map<String, JournalNote>,
        pending: Set<String>,
        account: String,
    ): MergeResult {
        val notes = LinkedHashMap(local)
        val upload = LinkedHashMap<String, JournalNote>()
        for (key in (local.keys + remote.keys).toSet()) {
            if (key in pending) continue
            val mine = notes[key]
            val theirs = remote[key]
            if (theirs != null) {
                if (mine != null && mine.text != theirs.text && mine.updatedAt >= theirs.updatedAt) {
                    if (canSync(mine.text, key)) upload[key] = mine
                } else {
                    notes[key] = theirs.copy(
                        title = theirs.title ?: mine?.title,
                        syncedWith = account,
                    )
                }
            } else if (mine != null) {
                if (mine.syncedWith == account) {
                    notes.remove(key)
                } else if (canSync(mine.text, key)) {
                    upload[key] = mine
                }
            }
        }
        return MergeResult(notes, upload)
    }
}
