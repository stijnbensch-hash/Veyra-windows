package com.veyra.windows.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.TmdbImages
import com.veyra.windows.data.artwork.TextlessArtworkStore

/**
 * De poster van [item], met de tekstloze poster van TMDB zodra die binnen is (Apple:
 * `VeyraPoster` met `VeyraTextlessPoster`). De compositie leest de uitslag uit
 * [TextlessArtworkStore], zodat de kaart meteen bijtekent zodra de keuze er is. Kronix-beeld en
 * een eigen keuze blijven staan (zie `CatalogItem.posterUrl`).
 */
@Composable
fun rememberPosterUrl(item: CatalogItem, width: Int = 500): String? {
    LaunchedEffect(item.kind, item.id) {
        if (item.id > 0) TextlessArtworkStore.loadPoster(item.kind, item.id)
    }
    return item.posterUrl(width)
}

/** De achtergrond van [item], met de tekstloze achtergrond van TMDB zodra die binnen is. */
@Composable
fun rememberBackdropUrl(item: CatalogItem, width: Int = 1280): String? {
    LaunchedEffect(item.kind, item.id) {
        if (item.id > 0) TextlessArtworkStore.loadBackdrop(item.kind, item.id)
    }
    return TmdbImages.hd(item.backdropUrl(width))
}
