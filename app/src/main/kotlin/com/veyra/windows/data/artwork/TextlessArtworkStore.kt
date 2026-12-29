package com.veyra.windows.data.artwork

import androidx.compose.runtime.mutableStateMapOf
import com.veyra.windows.data.MediaKind
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

/**
 * De tekstloze poster en achtergrond per titel (Apple: `VeyraTextlessPoster` en de tekstloze
 * keuze in `VeyraTMDBArtwork`), voor de hele sessie onthouden. De kaarten lezen [cachedPosterPath]
 * en [cachedBackdropPath] in de compositie: zodra de keuze binnen is, tekenen alle kaarten van die
 * titel meteen het beeld zonder titel erop.
 *
 * Alleen een geslaagde opvraging wordt onthouden, ook als TMDB geen tekstloos beeld heeft: een
 * netwerkhapering mag een titel niet voor de rest van de sessie zonder tekstloos beeld maken.
 * Een eigen keuze ("Artwork aanpassen") en beeld van Kronix (`/art/...`) gaan altijd vóór; die
 * keuze is al gemaakt en hoeft hier niet opnieuw.
 */
object TextlessArtworkStore {
    private val posters = mutableStateMapOf<String, String?>()
    private val backdrops = mutableStateMapOf<String, String?>()
    private val pendingPosters = ConcurrentHashMap.newKeySet<String>()
    private val pendingBackdrops = ConcurrentHashMap.newKeySet<String>()
    private val limit = Semaphore(3)

    @Volatile
    private var posterResolver: (suspend (MediaKind, Int) -> String?)? = null

    @Volatile
    private var backdropResolver: (suspend (MediaKind, Int) -> String?)? = null

    fun configure(
        poster: (suspend (MediaKind, Int) -> String?)?,
        backdrop: (suspend (MediaKind, Int) -> String?)?,
    ) {
        posterResolver = poster
        backdropResolver = backdrop
    }

    private fun key(kind: MediaKind, id: Int): String =
        "${if (kind == MediaKind.Movie) "movie" else "series"}:$id"

    /** Het eerder gekozen tekstloze posterpad; `null` als het nog niet bekend is of als er geen is. */
    fun cachedPosterPath(kind: MediaKind, id: Int): String? {
        if (id <= 0) return null
        return posters[key(kind, id)]
    }

    /** Het eerder gekozen tekstloze achtergrondpad; `null` als het nog niet bekend is of als er geen is. */
    fun cachedBackdropPath(kind: MediaKind, id: Int): String? {
        if (id <= 0) return null
        return backdrops[key(kind, id)]
    }

    /** Zoekt de tekstloze poster één keer op (ook de uitslag "geen" wordt onthouden). */
    suspend fun loadPoster(kind: MediaKind, id: Int) {
        if (id <= 0) return
        val name = key(kind, id)
        if (posters.containsKey(name)) return
        val resolve = posterResolver ?: return
        if (!pendingPosters.add(name)) return
        try {
            val outcome = limit.withPermit {
                try {
                    Result.success(resolve(kind, id))
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Result.failure(error)
                }
            }
            if (outcome.isSuccess) posters[name] = outcome.getOrNull()
        } finally {
            pendingPosters.remove(name)
        }
    }

    /** Zoekt de tekstloze achtergrond één keer op (ook de uitslag "geen" wordt onthouden). */
    suspend fun loadBackdrop(kind: MediaKind, id: Int) {
        if (id <= 0) return
        val name = key(kind, id)
        if (backdrops.containsKey(name)) return
        val resolve = backdropResolver ?: return
        if (!pendingBackdrops.add(name)) return
        try {
            val outcome = limit.withPermit {
                try {
                    Result.success(resolve(kind, id))
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Result.failure(error)
                }
            }
            if (outcome.isSuccess) backdrops[name] = outcome.getOrNull()
        } finally {
            pendingBackdrops.remove(name)
        }
    }

    fun clear() {
        posters.clear()
        backdrops.clear()
        pendingPosters.clear()
        pendingBackdrops.clear()
    }
}
