package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.PersonCredit
import com.veyra.windows.data.PersonDetails
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.privacy.PrivacyFilter
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.ui.PosterCard
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.VeyraBackButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraSectionTitle
import com.veyra.windows.ui.WatchedState
import com.veyra.windows.ui.rememberPosterUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** De drie tabbladen van de filmografie (Apple: `PersonDetailView.Filter`). */
private enum class CreditFilter(val label: String) {
    All("Alle"),
    Movies("Films"),
    Series("Series"),
}

/**
 * De persoonspagina van een acteur, regisseur of maker (Apple: `PersonDetailView`), geopend door
 * op iemand in de castrij te klikken: portret, naam met vak/leeftijd/geboorteplaats, "Bekend van",
 * biografie (uitklapbaar) en de volledige filmografie per jaar, te filteren op films of series.
 */
@Composable
fun PersonDetailScreen(
    personId: Int,
    name: String,
    client: TmdbClient,
    onBack: () -> Unit,
    onOpenItem: (CatalogItem) -> Unit,
    privacy: PrivacyGate? = null,
    watchedKeys: Set<String> = emptySet(),
) {
    var details by remember(personId) { mutableStateOf<PersonDetails?>(null) }
    var credits by remember(personId) { mutableStateOf<List<PersonCredit>>(emptyList()) }
    var loading by remember(personId) { mutableStateOf(true) }
    var filter by remember(personId) { mutableStateOf(CreditFilter.All) }
    var biographyExpanded by remember(personId) { mutableStateOf(false) }

    LaunchedEffect(personId, client) {
        loading = true
        try {
            val loadedDetails = withContext(Dispatchers.IO) { runCatching { client.personDetails(personId) }.getOrNull() }
            val loadedCredits = withContext(Dispatchers.IO) { runCatching { client.personCredits(personId) }.getOrDefault(emptyList()) }
            details = loadedDetails
            credits = loadedCredits
        } catch (cancelled: CancellationException) {
            throw cancelled
        } finally {
            loading = false
        }
    }

    val shownName = details?.name?.takeIf { it.isNotBlank() } ?: name
    val acting = credits.filter { it.character != null }
    val knownPool = if (acting.isEmpty()) credits else acting
    val knownFor = remember(credits, privacy?.isLocked, privacy?.store?.state) {
        val sorted = knownPool.sortedWith(
            compareByDescending<PersonCredit> { it.voteCount ?: 0 }.thenByDescending { it.popularity ?: 0.0 },
        )
        PrivacyFilter.visibleCatalog(sorted.map { it.toCatalogItem() }, privacy).take(8)
    }
    val filtered = remember(credits, filter) {
        when (filter) {
            CreditFilter.All -> credits
            CreditFilter.Movies -> credits.filter { it.isMovie }
            CreditFilter.Series -> credits.filter { !it.isMovie }
        }
    }
    val grouped = remember(filtered) {
        val order = ArrayList<String>()
        val buckets = HashMap<String, MutableList<PersonCredit>>()
        for (credit in filtered) {
            val key = credit.year ?: "TBA"
            if (buckets[key] == null) order.add(key)
            buckets.getOrPut(key) { ArrayList() }.add(credit)
        }
        order.map { it to (buckets[it] ?: emptyList()) }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 40.dp, end = 40.dp, top = 72.dp, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            // Kop: portret, naam en de regel met vak · leeftijd · geboorteplaats.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PersonPortrait(details?.profileUrl)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = shownName,
                        color = Color.White,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    val parts = listOfNotNull(
                        details?.knownForDepartment?.takeIf { it.isNotBlank() },
                        details?.age?.let { "$it jaar" },
                        details?.placeOfBirth?.takeIf { it.isNotBlank() },
                    )
                    if (parts.isNotEmpty()) {
                        Text(
                            text = parts.joinToString(" · "),
                            color = VeyraColors.secondary,
                            fontSize = 17.sp,
                        )
                    }
                }
            }

            if (knownFor.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    VeyraSectionTitle("Bekend van")
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        knownFor.forEach { item ->
                            PosterCard(
                                item = item,
                                onClick = { onOpenItem(item) },
                                modifier = Modifier.width(160.dp),
                                watched = if ((if (item.kind == com.veyra.windows.data.MediaKind.Movie) "tmdb:movie:${item.id}" else "tmdb:tv:${item.id}") in watchedKeys) WatchedState.Watched else WatchedState.None,
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                VeyraSectionTitle("Biografie")
                val biography = details?.biography?.trim().orEmpty()
                when {
                    biography.isNotEmpty() -> {
                        Text(
                            text = biography,
                            color = Color.White.copy(alpha = 0.82f),
                            fontSize = 16.sp,
                            lineHeight = 24.sp,
                            maxLines = if (biographyExpanded) Int.MAX_VALUE else 5,
                            overflow = if (biographyExpanded) TextOverflow.Visible else TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(0.78f),
                        )
                        if (biography.length > 350) {
                            Text(
                                text = if (biographyExpanded) "Minder tonen" else "Volledige biografie",
                                color = VeyraColors.cyan,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { biographyExpanded = !biographyExpanded }
                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                            )
                        }
                    }
                    loading -> CircularProgressIndicator(color = VeyraColors.cyan, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                    else -> Text(
                        text = "Geen biografie beschikbaar.",
                        color = VeyraColors.secondary,
                        fontSize = 15.sp,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    VeyraSectionTitle("Filmografie", modifier = Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CreditFilter.entries.forEach { option ->
                            VeyraChip(
                                text = option.label,
                                selected = filter == option,
                                onClick = { filter = option },
                            )
                        }
                    }
                }
                when {
                    loading -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(color = VeyraColors.cyan, strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
                        Text(text = "Filmografie laden…", color = VeyraColors.secondary, fontSize = 15.sp)
                    }
                    grouped.isEmpty() -> Text(
                        text = "Geen filmografie beschikbaar.",
                        color = VeyraColors.secondary,
                        fontSize = 15.sp,
                    )
                    else -> grouped.forEach { (year, list) ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = year,
                                color = VeyraColors.secondary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            list.forEach { credit ->
                                PersonCreditRow(credit) { onOpenItem(credit.toCatalogItem()) }
                            }
                        }
                    }
                }
            }
        }
        VeyraBackButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 24.dp),
        )
    }
}

/** Portret in dezelfde kaderstijl als de castrij (Apple: `VeyraCastPortrait`). */
@Composable
private fun PersonPortrait(url: String?) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .width(160.dp)
            .height(216.dp)
            .clip(shape)
            .background(VeyraColors.surface)
            .border(1.5.dp, VeyraFrame.resting, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            RemoteImage(
                url = url,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                text = "?",
                color = VeyraColors.secondary,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Eén regel uit de filmografie: poster, titel en rol (Apple: `filmographyRow`). */
@Composable
private fun PersonCreditRow(credit: PersonCredit, onClick: () -> Unit) {
    val item = remember(credit) { credit.toCatalogItem() }
    // De poster zonder titel erop, zoals bij zoeken, Vraag Veyra en collecties (Apple:
    // `VeyraTitlePoster`, `ebecfb82`): de naam staat hiernaast, dus niet twee keer.
    val posterUrl = rememberPosterUrl(item, 342)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(54.dp)
                .height(81.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(VeyraColors.surface),
        ) {
            if (posterUrl != null) {
                RemoteImage(
                    url = posterUrl,
                    contentDescription = credit.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = credit.title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            credit.roleLabel?.let { role ->
                Text(
                    text = role,
                    color = VeyraColors.secondary,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
