package com.veyra.windows.ui

import androidx.compose.runtime.Composable
import com.veyra.windows.data.CatalogItem

/**
 * De acties van Apple's `VeyraTitleMenuItems` (`Shared/Components/VeyraTitleMenu.swift`) en
 * `traktMarkWatchedMenu` (`Shared/Components/VeyraWatchedBadge.swift`) op een kaart in een raster
 * (Kijklijst, Films, Series): dezelfde oordelen, rij- en volgacties, "Vergelijkbaar", "Ander beeld",
 * "Weer tonen in Verder kijken" (alleen voor een verborgen titel), "Maak privé" en, uit
 * `traktMarkWatchedMenu`, "Voortgang resetten" en "Markeer als (niet) bekeken"
 * als op Home en Veyra Now. Eén object in plaats van tien losse callbacks, zodat elk raster
 * hetzelfde menu krijgt; een `null`-actie laat de knop weg.
 */
data class CardTitleMenu(
    val onInterested: ((CatalogItem) -> Unit)? = null,
    val onNotInterested: ((CatalogItem) -> Unit)? = null,
    val onToggleQueue: ((CatalogItem) -> Unit)? = null,
    val queueLabel: (CatalogItem) -> String = { "Zet in mijn rij" },
    val onToggleFollow: ((CatalogItem) -> Unit)? = null,
    val followLabel: (CatalogItem) -> String = { "Volg deze serie" },
    val onOpenSimilar: ((CatalogItem) -> Unit)? = null,
    val onOpenArtwork: ((CatalogItem) -> Unit)? = null,
    /** "Weer tonen in Verder kijken" (Apple: `VeyraTitleMenuItems`): alleen voor een verborgen titel. */
    val onUnhide: ((CatalogItem) -> Unit)? = null,
    /** Apple's `VeyraHiddenTitles.isHidden(tmdbID:isMovie:)`: een verborgen film of serie. */
    val canUnhide: (CatalogItem) -> Boolean = { false },
    val onTogglePrivacy: ((CatalogItem) -> Unit)? = null,
    val privacyLabel: (CatalogItem) -> String = { "Maak privé" },
    val onToggleWatched: ((CatalogItem) -> Unit)? = null,
    val watchedLabel: (CatalogItem) -> String = { "Markeer als bekeken" },
    /** Apple's `showWatchedToggle`: een film of serie met een TMDB-id. */
    val canToggleWatched: (CatalogItem) -> Boolean = { it.id > 0 },
    val onResetProgress: ((CatalogItem) -> Unit)? = null,
    /** Apple's `canResetProgress`: alleen een film of losse aflevering met een hervatpunt. */
    val canResetProgress: (CatalogItem) -> Boolean = { false },
)

/**
 * Zet [CardTitleMenu] om in het rechtsklikmenu van één kaart, met eventueel een verwijderknop.
 * [deleteFirst] zet die knop vooraan, zoals Apple's kijklijstmenu; anders staat hij na de
 * titelacties, zoals "Verwijder uit favorieten" op Apple's favorietenraster.
 */
@Composable
fun CardTitleMenuHost(
    menu: CardTitleMenu?,
    item: CatalogItem,
    onDelete: (() -> Unit)? = null,
    deleteLabel: String = "",
    deleteFirst: Boolean = false,
    /** Kijklijst-herordening (Apple: `WatchlistView.kronixMoveButtons`): vier knoppen, `null` aan de uiteinden. */
    onMoveToStart: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onMoveToEnd: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val resetProgress: (() -> Unit)? = menu?.onResetProgress
        ?.takeIf { menu.canResetProgress(item) }
        ?.let { callback -> { callback(item) } }
    val toggleWatched: (() -> Unit)? = menu?.onToggleWatched
        ?.takeIf { menu.canToggleWatched(item) }
        ?.let { callback -> { callback(item) } }
    val unhide: (() -> Unit)? = menu?.onUnhide
        ?.takeIf { menu.canUnhide(item) }
        ?.let { callback -> { callback(item) } }
    HomeCardMenu(
        onMoveToStart = onMoveToStart,
        onMoveUp = onMoveUp,
        moveUpLabel = "Een plek naar voren",
        onMoveDown = onMoveDown,
        moveDownLabel = "Een plek naar achteren",
        onMoveToEnd = onMoveToEnd,
        onInterested = menu?.onInterested?.let { callback -> { callback(item) } },
        onDismiss = menu?.onNotInterested?.let { callback -> { callback(item) } },
        onQueue = menu?.onToggleQueue?.let { callback -> { callback(item) } },
        queueLabel = menu?.queueLabel?.invoke(item) ?: "Zet in mijn rij",
        onFollow = menu?.onToggleFollow?.let { callback -> { callback(item) } },
        followLabel = menu?.followLabel?.invoke(item) ?: "Volg deze serie",
        onSimilar = menu?.onOpenSimilar?.let { callback -> { callback(item) } },
        onArtwork = menu?.onOpenArtwork?.let { callback -> { callback(item) } },
        onUnhide = unhide,
        onPrivacy = menu?.onTogglePrivacy?.let { callback -> { callback(item) } },
        privacyLabel = menu?.privacyLabel?.invoke(item) ?: "Maak privé",
        onDelete = onDelete?.let { callback -> { callback() } },
        deleteLabel = deleteLabel,
        deleteFirst = deleteFirst,
        onResetProgress = resetProgress,
        onWatched = toggleWatched,
        watchedLabel = menu?.watchedLabel?.invoke(item) ?: "Markeer als bekeken",
    ) {
        content()
    }
}
