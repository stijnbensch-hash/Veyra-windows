package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.TmdbImages
import com.veyra.windows.data.TitleArtworkOptions
import com.veyra.windows.data.artwork.ArtworkOverrideStore
import com.veyra.windows.data.artwork.ArtworkOverrides
import com.veyra.windows.data.artwork.ArtworkType
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraTextField

/**
 * Het venster "Beeld kiezen" (Apple: `VeyraArtworkPickerView`): per titel een clearlogo, poster,
 * achtergrond en kaartbeeld uit de TMDB-kandidaten (hoogste score eerst), of een eigen webadres.
 * Tikken past meteen toe en laat het venster open, zodat je achtergrond en logo in één keer kunt
 * aanpassen; "Gebruik automatisch" per soort haalt alleen die keuze weg. Een eigen keuze gaat overal
 * door (Home, hero, titelpagina, kaarten en Kronix, zie `ArtworkOverrides`).
 */
@Composable
fun ArtworkPickerDialog(
    item: CatalogItem,
    options: TitleArtworkOptions?,
    artwork: ArtworkOverrideStore?,
    onPersonalChange: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        val dialogShape = RoundedCornerShape(24.dp)
        Column(
            modifier = Modifier
                .width(900.dp)
                .height(640.dp)
                .clip(dialogShape)
                .background(VeyraColors.surface)
                .border(1.dp, VeyraFrame.resting, dialogShape)
                .padding(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Beeld kiezen · ${item.title}",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                VeyraButton(
                    text = "Sluiten",
                    onClick = onDismiss,
                    prominent = false,
                )
            }
            Spacer(Modifier.height(14.dp))
            if (options == null) {
                Text(
                    text = "Beelden laden…",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 15.sp,
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 170.dp),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    for (type in ArtworkType.pickerOrder) {
                        val chosen = artwork?.path(item.kind, item.id, type)
                        val candidates = candidatesFor(type, options)
                        item(key = "header-${type.key}", span = { GridItemSpan(maxLineSpan) }) {
                            ArtworkSectionHeader(
                                title = type.title,
                                hasChoice = chosen != null,
                                onAutomatic = {
                                    artwork?.set(item.kind, item.id, type, null)
                                    onPersonalChange()
                                },
                            )
                        }
                        item(key = "own-${type.key}", span = { GridItemSpan(maxLineSpan) }) {
                            OwnArtworkAddressRow(
                                item = item,
                                type = type,
                                current = chosen,
                                onApply = { address ->
                                    artwork?.set(item.kind, item.id, type, address)
                                    onPersonalChange()
                                },
                            )
                        }
                        if (candidates.isEmpty()) {
                            item(key = "empty-${type.key}", span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    text = "Geen alternatieven gevonden.",
                                    color = Color.White.copy(alpha = 0.6f),
                                    fontSize = 14.sp,
                                )
                            }
                        } else {
                            items(candidates, key = { "${type.key}:$it" }) { path ->
                                ArtworkThumbnail(
                                    type = type,
                                    path = path,
                                    selected = chosen == path,
                                    onClick = {
                                        artwork?.set(item.kind, item.id, type, path)
                                        onPersonalChange()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun candidatesFor(type: ArtworkType, options: TitleArtworkOptions): List<String> = when (type) {
    ArtworkType.ClearLogo -> options.logos
    ArtworkType.Poster -> options.posters
    ArtworkType.Backdrop -> options.backdrops
    ArtworkType.Card -> options.backdrops
}

@Composable
private fun ArtworkSectionHeader(
    title: String,
    hasChoice: Boolean,
    onAutomatic: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Gebruik automatisch",
            color = if (hasChoice) VeyraColors.cyan else Color.White.copy(alpha = 0.3f),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = hasChoice, onClick = onAutomatic)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
    }
}

/**
 * Een eigen afbeelding voor deze titel als volledig webadres, naast de TMDB-kandidaten. Apple kent
 * dit voor het clearlogo ("Zoek op web", `VeyraArtworkOverride.source == .address`); op Windows kan
 * het ook voor de achtergrond, poster en het kaartbeeld.
 */
@Composable
private fun OwnArtworkAddressRow(
    item: CatalogItem,
    type: ArtworkType,
    current: String?,
    onApply: (String) -> Unit,
) {
    val existing = current?.takeIf { ArtworkOverrides.isAddress(it) }.orEmpty()
    var value by remember(item.key, type, existing) { mutableStateOf(existing) }
    val trimmed = value.trim()
    val valid = isValidArtworkAddress(trimmed)
    val showHint = value.isNotEmpty() && !valid
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VeyraTextField(
                value = value,
                onValueChange = { value = it },
                placeholder = when (type) {
                    ArtworkType.ClearLogo -> "Eigen logo-adres (https://…)"
                    ArtworkType.Poster -> "Eigen posteradres (https://…)"
                    ArtworkType.Backdrop -> "Eigen achtergrondadres (https://…)"
                    ArtworkType.Card -> "Eigen kaartadres (https://…)"
                },
                modifier = Modifier.weight(1f),
                onSubmit = { if (valid) onApply(trimmed) },
            )
            VeyraButton(
                text = "Gebruik adres",
                onClick = { onApply(trimmed) },
                enabled = valid,
                prominent = false,
            )
        }
        if (showHint) {
            Text(
                text = "Vul een volledig http(s)-adres in, zonder spaties.",
                color = VeyraColors.red,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            )
        }
    }
}

private fun isValidArtworkAddress(clean: String): Boolean =
    ArtworkOverrides.isAddress(clean) && clean.length > 8 && clean.none { it.isWhitespace() }

@Composable
private fun ArtworkThumbnail(
    type: ArtworkType,
    path: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    val logo = type == ArtworkType.ClearLogo
    val ratio = if (type == ArtworkType.Poster) 2f / 3f else 16f / 9f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.055f))
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) VeyraColors.cyan else Color.White.copy(alpha = 0.12f),
                shape = shape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        RemoteImage(
            url = TmdbImages.url(path, if (type == ArtworkType.Poster) 342 else 500),
            contentDescription = type.title,
            modifier = if (logo) Modifier.fillMaxSize().padding(12.dp) else Modifier.fillMaxSize(),
            contentScale = if (logo) ContentScale.Fit else ContentScale.Crop,
        )
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(VeyraColors.surface.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Gekozen",
                    tint = VeyraColors.cyan,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
