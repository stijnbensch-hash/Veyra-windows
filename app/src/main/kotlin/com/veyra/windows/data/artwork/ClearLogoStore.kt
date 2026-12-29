package com.veyra.windows.data.artwork

import androidx.compose.runtime.mutableStateMapOf
import com.veyra.windows.data.MediaKind
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

/**
 * Clearlogo's onder posters (Apple: `VeyraClearLogoURLCache` + `VeyraPosterLogoLoader`): één adres
 * per titel voor de hele sessie, ook als er geen logo is, en hooguit drie verzoeken tegelijk zodat
 * een raster vol posters TMDB niet overspoelt. De kaarten lezen [cached] in de compositie, dus
 * zodra een logo binnen is tekent elke kaart van die titel meteen het logo in plaats van de tekst.
 * De hero en de catalogus-hero halen hun logo zelf op; de tekstbalk van de Now-kaarten toont zoals
 * op Apple de titeltekst, geen logo.
 */
object ClearLogoStore {
    private val logos = mutableStateMapOf<String, String?>()
    private val pending = ConcurrentHashMap.newKeySet<String>()
    private val limit = Semaphore(3)

    @Volatile
    private var resolver: (suspend (MediaKind, Int, String) -> String?)? = null

    fun configure(resolver: (suspend (MediaKind, Int, String) -> String?)?) {
        this.resolver = resolver
    }

    private fun key(kind: MediaKind, id: Int): String {
        // De taalkeuze hoort in de sleutel: bij een andere taal hoort een ander logo.
        val langs = "${ArtworkOverrides.logoLanguage.code},${ArtworkOverrides.logoFallbackLanguage.code}"
        return "${if (kind == MediaKind.Movie) "movie" else "series"}:$id:$langs"
    }

    /**
     * Het eerder opgezochte adres; `null` als er nog niets bekend is of als de titel er geen heeft.
     * Een eigen gekozen logo ("Artwork aanpassen") gaat altijd vóór, ook op kaarten en in de hero;
     * die lezing hangt aan de snapshot-state van de override-store, zodat alles meteen bijtekent.
     */
    fun cached(kind: MediaKind, id: Int): String? {
        if (id <= 0) return null
        ArtworkOverrides.clearLogoUrl(kind, id)?.let { return it }
        return logos[key(kind, id)]
    }

    /** Zoekt het clearlogo één keer op (ook de uitslag "geen logo" wordt onthouden). */
    suspend fun load(kind: MediaKind, id: Int, title: String) {
        if (id <= 0) return
        val name = key(kind, id)
        if (logos.containsKey(name)) return
        val resolve = resolver ?: return
        if (!pending.add(name)) return
        try {
            // Alleen een geslaagde opvraging onthouden (ook "geen logo"): een hapering in het netwerk
            // mag de titel niet voor de rest van de sessie logo-loos maken.
            val outcome = limit.withPermit {
                try {
                    Result.success(resolve(kind, id, title))
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Result.failure(error)
                }
            }
            if (outcome.isSuccess) logos[name] = outcome.getOrNull()
        } finally {
            pending.remove(name)
        }
    }

    fun clear() {
        logos.clear()
        pending.clear()
    }
}
