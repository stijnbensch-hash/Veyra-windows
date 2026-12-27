package com.veyra.windows.data.mdblist

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Houdt de MDBList-koppeling bij voor de hele app (Apple: `MDBListShelfSection` en de
 * sleutelopslag, Google TV: `MdbListViewModel`): de API-sleutel controleren en bewaren, lijsten
 * zoeken en als planken op Home kiezen, en cijfers bij een titel ophalen.
 */
class MdbListController(
    val store: MdbListStore = MdbListStore(),
    private val client: MdbListClient = MdbListClient(),
) {
    var hasKey by mutableStateOf(store.apiKey() != null)
        private set
    var lists by mutableStateOf(store.lists())
        private set
    var choices by mutableStateOf<List<MdbShelfList>?>(null)
        private set
    var choicesTitle by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    fun apiKey(): String? = store.apiKey()

    fun changeMessage(text: String?) {
        message = text
    }

    private fun note(text: String?) {
        message = text
        busy = false
    }

    /**
     * Controleert de sleutel met een proefaanroep (de populaire lijsten) voordat een werkende sleutel
     * wordt vervangen: een leeg antwoord betekent dat MDBList de sleutel niet accepteert.
     */
    suspend fun saveKey(raw: String) {
        val key = raw.trim()
        if (key.isEmpty() || key.length > 200 || key.any { it.isWhitespace() || it.isISOControl() }) {
            note("Gebruik de API-sleutel van mdblist.com zonder spaties.")
            return
        }
        busy = true
        message = null
        try {
            val accepted = withContext(Dispatchers.IO) { client.topLists(key).isNotEmpty() }
            if (!accepted) {
                note("MDBList accepteert deze sleutel niet, of het antwoord was leeg. Controleer de sleutel.")
                return
            }
            try {
                store.saveApiKey(key)
            } catch (error: Exception) {
                note(error.message?.takeIf { it.isNotBlank() } ?: "De sleutel kon niet veilig worden opgeslagen.")
                return
            }
            hasKey = true
            note("MDBList is verbonden.")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            note(error.message?.takeIf { it.isNotBlank() } ?: "MDBList kon niet worden gecontroleerd.")
        } finally {
            busy = false
        }
    }

    fun removeKey() {
        store.clear()
        hasKey = false
        lists = emptyList()
        choices = null
        message = "MDBList is losgekoppeld."
    }

    private suspend fun fetch(title: String, block: (String) -> List<MdbShelfList>) {
        val key = store.apiKey() ?: return
        busy = true
        message = null
        try {
            val found = withContext(Dispatchers.IO) { block(key) }
            choices = found
            choicesTitle = title
            if (found.isEmpty()) message = "Geen lijsten gevonden."
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            message = error.message?.takeIf { it.isNotBlank() } ?: "MDBList gaf geen antwoord."
        } finally {
            busy = false
        }
    }

    suspend fun showMine() = fetch("Mijn lijsten") { client.myLists(it) }
    suspend fun showTop() = fetch("Populaire lijsten") { client.topLists(it) }
    suspend fun search(query: String) {
        val text = query.trim()
        if (text.isNotEmpty()) fetch("Zoekresultaten") { client.search(it, text) }
    }

    fun closeChoices() {
        choices = null
        message = null
    }

    suspend fun addByLink(input: String) {
        val key = store.apiKey() ?: return
        busy = true
        message = null
        try {
            val list = withContext(Dispatchers.IO) { client.resolve(key, input) }
            if (list == null) {
                note("Die lijst is niet gevonden. Gebruik een mdblist.com-link of het nummer van de lijst.")
            } else {
                add(list)
                message = null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            message = error.message?.takeIf { it.isNotBlank() } ?: "MDBList gaf geen antwoord."
        } finally {
            busy = false
        }
    }

    fun add(list: MdbShelfList) {
        val current = lists
        if (current.any { it.id == list.id }) {
            note("Die lijst staat al op Home.")
            return
        }
        if (current.size >= MdbListStore.MAX_LISTS) {
            note("Je kunt maximaal ${MdbListStore.MAX_LISTS} lijsten tonen.")
            return
        }
        val updated = current + list
        store.saveLists(updated)
        lists = updated
        choices = null
        message = "\"${list.name}\" staat nu op Home."
    }

    fun remove(id: Int) {
        val updated = lists.filterNot { it.id == id }
        store.saveLists(updated)
        lists = updated
    }

    /** Scores voor de titelpagina; null zonder sleutel, bij een netwerkfout of als de titel geen cijfers heeft. */
    suspend fun scores(tmdbId: Long, isMovie: Boolean): MdbScores? {
        val key = store.apiKey() ?: return null
        if (tmdbId <= 0) return null
        return withContext(Dispatchers.IO) { client.scores(key, tmdbId, isMovie) }
    }

    /** De titels van een gekozen lijst voor de plank op Home. */
    suspend fun items(listId: Int): List<MdbListEntry> {
        val key = store.apiKey() ?: return emptyList()
        return withContext(Dispatchers.IO) { client.items(key, listId) }
    }
}
