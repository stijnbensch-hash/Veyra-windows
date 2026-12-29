package com.veyra.windows.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.MediaKind
import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.personal.PairwiseCard
import com.veyra.windows.data.personal.PairwiseQuestion
import com.veyra.windows.data.personal.PairwiseQuestions
import com.veyra.windows.data.personal.PairwiseTasteStore
import com.veyra.windows.data.personal.TasteChoices
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.VeyraButton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * De koude start in drie schermen van twee: "Welke spreekt je meer aan?" Zes keuzes leren Veyra waar
 * het moet beginnen, zonder dat je iets hoeft in te vullen (Apple: `VeyraPairwisePanel`). De posters
 * komen van TMDB (alleen titel, genre en jaar worden gebruikt); lukt dat niet, dan gaan dezelfde
 * vragen over genres. De keuzes blijven op deze pc (`pairwise-taste.json`).
 */
@Composable
fun PairwisePanel(
    client: TmdbClient,
    store: PairwiseTasteStore,
    onRecorded: () -> Unit,
    onClose: () -> Unit,
) {
    var questions by remember { mutableStateOf(emptyList<PairwiseQuestion>()) }
    var loading by remember { mutableStateOf(true) }
    var index by remember { mutableIntStateOf(0) }
    var summary by remember { mutableStateOf(emptyList<String>()) }
    var justPicked by remember { mutableStateOf<String?>(null) }
    val finished = !loading && index >= questions.size

    LaunchedEffect(Unit) {
        // De vraag is nu getoond: een week rust voordat hij terugkomt, ook als je halverwege stopt.
        store.markAsked()
        val candidates = if (client.hasToken) loadCandidates(client) else emptyList()
        questions = PairwiseQuestions.withFallback(candidates)
        index = 0
        loading = false
        if (questions.isEmpty()) onClose()
    }

    Dialog(onDismissRequest = onClose) {
        Column(
            modifier = Modifier
                .width(820.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(VeyraColors.background)
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState())
                .padding(26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Kop
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = VeyraColors.cyan,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "Leer Veyra kennen",
                    color = Color.White,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Sluiten",
                    tint = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onClose),
                )
            }
            Text(
                text = if (finished) {
                    "Klaar. Veyra begint met een voorsprong en leert verder uit wat je kijkt."
                } else {
                    "Welke spreekt je meer aan? Zes keuzes, dan weet Veyra waar het moet beginnen."
                },
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 14.sp,
            )
            if (!finished && questions.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    questions.indices.forEach { step ->
                        val active = step == index
                        val done = step < index
                        Box(
                            modifier = Modifier
                                .width(if (active) 22.dp else 10.dp)
                                .height(5.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    when {
                                        done -> VeyraColors.cyan
                                        active -> Color.White.copy(alpha = 0.55f)
                                        else -> Color.White.copy(alpha = 0.18f)
                                    },
                                ),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    justPicked?.let { text ->
                        Text(
                            text = text,
                            color = VeyraColors.cyan,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            when {
                loading -> Row(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(color = VeyraColors.cyan, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Veyra zoekt een paar titels…",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 14.sp,
                    )
                }
                finished -> FinishView(summary = summary, onClose = onClose)
                index in questions.indices -> QuestionView(
                    question = questions[index],
                    onPick = { picked, other ->
                        store.record(picked.candidate, other.candidate)
                        val genre = picked.candidate.genres.firstOrNull()
                        justPicked = if (genre != null) {
                            TasteChoices.label(genre).replaceFirstChar { it.titlecase() } + " · genoteerd"
                        } else {
                            "Genoteerd"
                        }
                        onRecorded()
                        if (index + 1 >= questions.size) {
                            summary = store.preferredGenres()
                            index = questions.size
                        } else {
                            index += 1
                        }
                    },
                )
                else -> Text(
                    text = "Geen vragen beschikbaar. Probeer het later opnieuw.",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 14.sp,
                )
            }

            // Voettekst
            if (!finished) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!loading) {
                        VeyraButton(
                            text = if (index == 0) "Niet nu" else "Overslaan",
                            prominent = false,
                            onClick = {
                                store.skip()
                                onRecorded()
                                onClose()
                            },
                        )
                        if (index > 0) {
                            VeyraButton(
                                text = "Vorige",
                                prominent = false,
                                onClick = { if (index > 0) index -= 1 },
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (!loading) {
                        VeyraButton(text = "Sluiten", prominent = false, onClick = onClose)
                    }
                }
            }
        }
    }
}

@Composable
private fun FinishView(summary: List<String>, onClose: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (summary.isEmpty()) {
            Text(
                text = "Genoteerd. Veyra leert verder uit wat je kijkt.",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 15.sp,
            )
        } else {
            Text(
                text = "Veyra begint bij " + summary.joinToString(" en ") { TasteChoices.label(it) } + ".",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 15.sp,
            )
            Text(
                text = "Je kunt dit altijd terugvinden in Instellingen > Wat Veyra onthoudt.",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 13.sp,
            )
        }
        VeyraButton(text = "Klaar", onClick = onClose)
    }
}

@Composable
private fun QuestionView(question: PairwiseQuestion, onPick: (PairwiseCard, PairwiseCard) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        PairCard(question.first, Modifier.weight(1f)) { onPick(question.first, question.second) }
        Text(
            text = "of",
            color = Color.White.copy(alpha = 0.5f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 108.dp),
        )
        PairCard(question.second, Modifier.weight(1f)) { onPick(question.second, question.first) }
    }
}

@Composable
private fun PairCard(card: PairwiseCard, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(18.dp)
    val background = if (hovered) {
        Brush.linearGradient(listOf(VeyraColors.cyan.copy(alpha = 0.32f), VeyraColors.red.copy(alpha = 0.18f)))
    } else {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.07f), Color.White.copy(alpha = 0.03f)))
    }
    Column(
        modifier = modifier
            .hoverable(interaction)
            .clip(shape)
            .background(background, shape)
            .border(if (hovered) 2.dp else 1.dp, if (hovered) VeyraColors.cyan else Color.White.copy(alpha = 0.10f), shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val poster = card.posterUrl
        if (poster != null) {
            RemoteImage(
                url = poster,
                contentDescription = card.candidate.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(VeyraColors.cyan.copy(alpha = 0.28f), VeyraColors.red.copy(alpha = 0.18f)),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = symbolIcon(card.symbol),
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(74.dp),
                )
            }
        }
        Text(
            text = card.candidate.title,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        card.meta?.let { meta ->
            Text(
                text = meta,
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Apple's SF Symbol per genrepunt, met bestaande Material-iconen als terugval. */
private fun symbolIcon(symbol: String?): ImageVector = when (symbol) {
    "theatermasks" -> Icons.Filled.Category
    "flame" -> Icons.Filled.Favorite
    "book" -> Icons.Filled.Book
    "bolt" -> Icons.Filled.Shuffle
    "person.3" -> Icons.Filled.Group
    else -> Icons.Filled.AutoAwesome
}

/**
 * Twee pagina's populaire films en één pagina series (Apple: `VeyraPairwiseQuestions.fetchTitles`):
 * genoeg om zes gevarieerde paren uit te kiezen, en goedkoop genoeg (drie verzoeken, alleen bij het
 * openen van de koude start).
 */
private suspend fun loadCandidates(client: TmdbClient): List<CatalogItem> = coroutineScope {
    val movieParams = mapOf(
        "include_adult" to "false",
        "sort_by" to "popularity.desc",
        "vote_count.gte" to "400",
    )
    val seriesParams = movieParams + ("vote_count.gte" to "150")
    listOf(
        async { runCatching { client.discover(MediaKind.Movie, movieParams, 1) }.getOrDefault(emptyList()) },
        async { runCatching { client.discover(MediaKind.Movie, movieParams, 2) }.getOrDefault(emptyList()) },
        async { runCatching { client.discover(MediaKind.Series, seriesParams, 1) }.getOrDefault(emptyList()) },
    ).awaitAll().flatten()
}
