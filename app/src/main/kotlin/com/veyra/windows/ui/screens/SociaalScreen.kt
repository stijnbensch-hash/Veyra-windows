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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.CatalogItem
import com.veyra.windows.data.kronix.KronixActivity
import com.veyra.windows.data.kronix.KronixMatchTitle
import com.veyra.windows.data.kronix.KronixPerson
import com.veyra.windows.data.kronix.KronixSharedContent
import com.veyra.windows.data.kronix.KronixShare
import com.veyra.windows.data.kronix.KronixSocialController
import com.veyra.windows.data.kronix.KronixSocialRule
import com.veyra.windows.data.kronix.KronixTasteConsent
import com.veyra.windows.data.kronix.KronixTasteMatch
import com.veyra.windows.data.privacy.PrivacyGate
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.VeyraFrame
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.RemoteImage
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraBackButton
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraChip
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraScreenHeader
import com.veyra.windows.ui.VeyraTextField
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class SocialTab(val title: String) {
    Inbox("Aanbevelingen"),
    Activity("Activiteit van vrienden"),
    Shares("Gedeelde lijsten"),
    Taste("Taste Match"),
}

private val socialDate = DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("nl-NL"))
    .withZone(ZoneId.systemDefault())

/**
 * Sociaal (Apple: `KronixSocialViews.swift`, Google TV: `KronixSocialScreens.kt`): aanbevelingen van
 * vrienden, hun activiteit, lijsten die jullie delen en Taste Match. Alles komt uit Kronix; de
 * koppeling en het sociale profiel zet je in Kronix zelf.
 */
@Composable
fun SociaalScreen(
    controller: KronixSocialController,
    kronixLinked: Boolean,
    onOpenItem: (CatalogItem) -> Unit,
    onOpenSettings: () -> Unit,
    privacy: PrivacyGate? = null,
) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(SocialTab.Inbox) }
    var message by remember { mutableStateOf<String?>(null) }
    var blocking by remember { mutableStateOf<KronixPerson?>(null) }

    LaunchedEffect(kronixLinked) {
        if (kronixLinked) controller.refresh() else controller.reset()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        VeyraScreenHeader(
            title = "Sociaal",
            subtitle = "Aanbevelingen, gedeelde lijsten en smaak van je Kronix-vrienden.",
        )
        if (!kronixLinked) {
            VeyraEmptyState(
                title = "Niet gekoppeld met Kronix",
                message = "Delen met vrienden werkt via Kronix. Koppel Kronix in de instellingen om aanbevelingen " +
                    "en gedeelde lijsten te zien.",
                action = { VeyraButton("Naar Kronix-instellingen", onClick = onOpenSettings) },
            )
            return@Column
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SocialTab.entries.forEach { entry ->
                val label = if (entry == SocialTab.Inbox && controller.unreadCount > 0) {
                    "${entry.title} (${controller.unreadCount})"
                } else {
                    entry.title
                }
                VeyraChip(text = label, selected = tab == entry, onClick = {
                    tab = entry
                    message = null
                })
            }
        }
        socialNotice(controller)
        message?.let { StatusLine(it) }
        when (tab) {
            SocialTab.Inbox -> InboxTab(controller, onOpenItem, onMessage = { message = it }, onBlock = { blocking = it }, scope)
            SocialTab.Activity -> ActivityTab(controller, privacy, onOpenItem, onMessage = { message = it }, onBlock = { blocking = it })
            SocialTab.Shares -> SharesTab(controller, onOpenItem, onMessage = { message = it }, onBlock = { blocking = it })
            SocialTab.Taste -> TasteTab(controller, privacy, onOpenItem)
        }
    }

    blocking?.let { person ->
        Dialog(onDismissRequest = { blocking = null }) {
            Column(
                modifier = Modifier
                    .width(420.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(VeyraFrame.panelFill)
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                    .padding(22.dp),
            ) {
                Text("${person.displayName} blokkeren?", style = MaterialTheme.typography.h4, color = Color.White)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Je bent daarna geen vrienden meer en je krijgt niets meer van deze persoon.",
                    color = VeyraColors.secondary,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    VeyraButton("Annuleren", onClick = { blocking = null })
                    VeyraButton("Blokkeren", onClick = {
                        val target = person
                        blocking = null
                        scope.launch { message = controller.block(target) ?: "Geblokkeerd." }
                    })
                }
            }
        }
    }
}

@Composable
private fun socialNotice(controller: KronixSocialController) {
    when {
        controller.needsRelink -> StatusLine(
            "Koppel Kronix opnieuw om te kunnen delen: ontkoppel in de Kronix-instellingen en koppel opnieuw.",
        )
        controller.loaded && !controller.isEnabled -> StatusLine(
            "Zet in Kronix eerst je sociale profiel aan (onder Sociaal) om te delen met vrienden.",
        )
        controller.errorMessage != null -> StatusLine(controller.errorMessage!!)
    }
}

@Composable
private fun StatusLine(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .veyraCard(radius = 14.dp)
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Text(text, color = VeyraColors.secondary, fontSize = 13.sp)
    }
}

@Composable
private fun SocialThumb(poster: String?, width: Dp = 44.dp, height: Dp = 66.dp) {
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(7.dp))
            .background(Color.White.copy(alpha = 0.06f)),
    ) {
        RemoteImage(
            url = KronixSocialRule.posterUrl(poster),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    }
}

@Composable
private fun SocialCard(
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .veyraCard(radius = 16.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        content()
    }
}

@Composable
private fun InboxTab(
    controller: KronixSocialController,
    onOpenItem: (CatalogItem) -> Unit,
    onMessage: (String?) -> Unit,
    onBlock: (KronixPerson) -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val inbox = controller.inbox
    if (inbox.isEmpty() && controller.isEnabled) {
        VeyraEmptyState(
            title = "Nog geen aanbevelingen",
            message = "Vrienden kunnen je een titel aanbevelen in Kronix of in Veyra.",
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        inbox.forEach { recommendation ->
            SocialCard(onClick = {
                scope.launch { controller.markRead(recommendation) }
                KronixSocialRule.mediaItem(recommendation.contentID, recommendation.title, recommendation.poster)
                    ?.let(onOpenItem)
            }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (!recommendation.read) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(VeyraColors.cyan))
                        }
                        SocialThumb(recommendation.poster)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = KronixSocialRule.displayTitle(recommendation.title, recommendation.contentID),
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Van ${recommendation.from.displayName}",
                                color = VeyraColors.secondary,
                                fontSize = 12.sp,
                            )
                            if (recommendation.note.isNotBlank()) {
                                Text(
                                    text = recommendation.note,
                                    color = VeyraColors.secondary,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VeyraChip("Verwijder", onClick = { scope.launch { controller.removeRecommendation(recommendation) } })
                        VeyraChip("Melden", onClick = {
                            scope.launch { onMessage(controller.report("recommendation", recommendation.id)) }
                        })
                        VeyraChip("Blokkeer ${recommendation.from.displayName}", onClick = { onBlock(recommendation.from) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityTab(
    controller: KronixSocialController,
    privacy: PrivacyGate?,
    onOpenItem: (CatalogItem) -> Unit,
    onMessage: (String?) -> Unit,
    onBlock: (KronixPerson) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<KronixActivity>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var openShare by remember { mutableStateOf<KronixShare?>(null) }

    LaunchedEffect(controller.isEnabled, controller.loaded) {
        try {
            items = controller.activityNow()
            failed = false
        } catch (error: Exception) {
            failed = items.isEmpty()
        }
        loaded = true
    }

    openShare?.let { share ->
        SharedListDetail(controller, share, onOpenItem, onBack = { openShare = null })
        return
    }

    val shown = if (privacy != null) items.filterNot { privacy.isTitleMarked(it.title) } else items
    if (failed) {
        StatusLine("De activiteit kon niet worden geladen.")
        return
    }
    if (loaded && shown.isEmpty()) {
        StatusLine("Nog geen activiteit van vrienden.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        KronixSocialRule.groupByFriend(shown).forEach { group ->
            Text(
                text = group.friend.displayName,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp),
            )
            val all = group.friend.handle in expanded
            val rows = if (all) group.rows else group.rows.take(KronixSocialRule.ACTIVITY_PREVIEW_ROWS)
            rows.forEach { row ->
                val activity = row.activity
                val isShare = activity.type == "share"
                val line = KronixSocialRule.activityLine(activity, row.episodes.size)
                SocialCard(onClick = {
                    if (isShare) {
                        openShare = controller.sharedWithMe.firstOrNull { it.id == activity.shareID }
                    } else {
                        KronixSocialRule.mediaItem(activity.contentID, activity.title, activity.poster)?.let(onOpenItem)
                    }
                }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (!isShare) SocialThumb(activity.poster)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isShare) activity.shareName.ifEmpty { "Gedeelde lijst" }
                                    else KronixSocialRule.displayTitle(activity.title, activity.contentID),
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "$line · ${socialDate.format(Instant.ofEpochMilli(activity.at))}",
                                    color = VeyraColors.secondary,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VeyraChip("Melden", onClick = {
                                val kind = if (activity.reviewID.isEmpty()) "user" else "review"
                                val ref = if (activity.reviewID.isEmpty()) activity.friend.handle else activity.reviewID
                                scope.launch { onMessage(controller.report(kind, ref)) }
                            })
                            VeyraChip("Blokkeer ${activity.friend.displayName}", onClick = { onBlock(activity.friend) })
                        }
                    }
                }
            }
            if (!all && group.rows.size > KronixSocialRule.ACTIVITY_PREVIEW_ROWS) {
                VeyraButton(
                    text = "Toon alles (${group.rows.size})",
                    onClick = { expanded = expanded + group.friend.handle },
                )
            }
        }
    }
}

@Composable
private fun SharesTab(
    controller: KronixSocialController,
    onOpenItem: (CatalogItem) -> Unit,
    onMessage: (String?) -> Unit,
    onBlock: (KronixPerson) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var openShare by remember { mutableStateOf<KronixShare?>(null) }
    openShare?.let { share ->
        SharedListDetail(controller, share, onOpenItem, onBack = { openShare = null })
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Met mij gedeeld", color = Color.White.copy(alpha = 0.78f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        if (controller.sharedWithMe.isEmpty()) {
            StatusLine("Er wordt nog niets met je gedeeld.")
        } else {
            controller.sharedWithMe.forEach { share ->
                ShareRow(
                    controller = controller,
                    share = share,
                    prefix = "Van",
                    onClick = { openShare = share },
                    onMessage = onMessage,
                    onBlock = { onBlock(share.owner) },
                    scope = scope,
                )
            }
        }
        Text(
            "Door mij gedeeld",
            color = Color.White.copy(alpha = 0.78f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (controller.sharedByMe.isEmpty()) {
            StatusLine("Je deelt nog niets.")
        } else {
            controller.sharedByMe.forEach { share ->
                SocialCard(onClick = { openShare = share }) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = KronixSocialRule.displayTitle(share.name, share.key),
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = KronixSocialRule.shareMeta("Met", share),
                                color = VeyraColors.secondary,
                                fontSize = 12.sp,
                            )
                        }
                        VeyraChip("Niet meer delen", onClick = { scope.launch { controller.unshare(share) } })
                    }
                }
            }
        }
        Text(
            "Een lijst of collectie delen die je met dit toestel aanmaakte kan nog niet: je lijsten en " +
                "collecties staan hier lokaal. Wat vrienden met je delen, kun je wel bekijken en aanvullen.",
            color = VeyraColors.faint,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun ShareRow(
    controller: KronixSocialController,
    share: KronixShare,
    prefix: String,
    onClick: () -> Unit,
    onMessage: (String?) -> Unit,
    onBlock: () -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    SocialCard(onClick = onClick) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = KronixSocialRule.displayTitle(share.name, share.key),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = KronixSocialRule.shareMeta(prefix, share),
                        color = VeyraColors.secondary,
                        fontSize = 12.sp,
                    )
                }
                Text("›", color = VeyraColors.secondary, fontSize = 18.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraChip("Melden", onClick = {
                    scope.launch { onMessage(controller.report("user", share.owner.handle)) }
                })
                if (prefix == "Van") {
                    VeyraChip("Blokkeer ${share.owner.displayName}", onClick = onBlock)
                }
            }
        }
    }
}

@Composable
private fun SharedListDetail(
    controller: KronixSocialController,
    share: KronixShare,
    onOpenItem: (CatalogItem) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var content by remember(share.id) { mutableStateOf<KronixSharedContent?>(null) }
    var failed by remember(share.id) { mutableStateOf(false) }
    var message by remember(share.id) { mutableStateOf<String?>(null) }
    var rename by remember(share.id) { mutableStateOf("") }
    var round by remember(share.id) { mutableIntStateOf(0) }

    LaunchedEffect(share.id, round) {
        try {
            val loaded = controller.content(share)
            content = loaded
            failed = false
            if (rename.isEmpty()) rename = loaded.share.name
        } catch (error: Exception) {
            failed = content == null
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            VeyraBackButton(onClick = onBack)
            Text(
                text = KronixSocialRule.displayTitle(content?.share?.name ?: share.name, share.key),
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val logo = KronixSocialRule.posterUrl(share.logo ?: content?.share?.logo)
        if (logo != null) {
            Box(
                modifier = Modifier
                    .height(54.dp)
                    .widthIn(max = 220.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.04f)),
            ) {
                RemoteImage(logo, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
        message?.let { StatusLine(it) }
        when {
            failed -> StatusLine("De lijst kon niet worden geladen.")
            content == null -> StatusLine("Laden…")
            content!!.entries.isEmpty() -> StatusLine("Deze lijst is nog leeg.")
            else -> content!!.entries.forEach { entry ->
                val item = KronixSocialRule.mediaItem(entry.contentID, entry.title, entry.poster)
                val canRemove = content!!.canEdit && entry.mine
                val isClip = KronixSocialRule.isMusicVideo(entry.contentID)
                SocialCard(onClick = { item?.let(onOpenItem) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Een clip toont zijn hoes breed (72×40) en zijn clearlogo in de regel, net als Apple
                        // (`KronixClipThumb`); een film of serie een gewone posterduim (44×66).
                        SocialThumb(
                            entry.poster,
                            width = if (isClip) 72.dp else 44.dp,
                            height = if (isClip) 40.dp else 66.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            val clipLogo = if (isClip) KronixSocialRule.posterUrl(entry.logo) else null
                            if (clipLogo != null) {
                                Box(modifier = Modifier.height(26.dp)) {
                                    RemoteImage(
                                        url = clipLogo,
                                        contentDescription = KronixSocialRule.displayTitle(entry.title, entry.contentID),
                                        modifier = Modifier.height(26.dp),
                                        contentScale = ContentScale.Fit,
                                    )
                                }
                            } else {
                                Text(
                                    text = KronixSocialRule.displayTitle(entry.title, entry.contentID),
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            val credits = entry.credits
                            if (credits.isNotEmpty()) {
                                Text(credits, color = VeyraColors.secondary, fontSize = 12.sp)
                            }
                            if (entry.addedBy.isNotEmpty()) {
                                Text("Toegevoegd door ${entry.addedBy}", color = VeyraColors.secondary, fontSize = 12.sp)
                            }
                        }
                        if (canRemove) {
                            VeyraChip("Weghalen", onClick = {
                                scope.launch {
                                    message = controller.removeEntry(share, entry.contentID)
                                    round += 1
                                }
                            })
                        }
                    }
                }
            }
        }
        if (content?.canEdit == true) {
            Text(
                "Je mag meewerken: voeg titels toe via de deel-knop op een film of serie.",
                color = VeyraColors.faint,
                fontSize = 12.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                VeyraTextField(
                    value = rename,
                    onValueChange = { rename = it.take(60) },
                    placeholder = "Naam van de lijst",
                    modifier = Modifier.weight(1f),
                )
                VeyraButton(
                    text = "Naam opslaan",
                    enabled = rename.trim().isNotEmpty(),
                    onClick = {
                        scope.launch {
                            message = controller.editList(share, JSONObject().put("name", rename.trim().take(60)))
                            round += 1
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun TasteTab(
    controller: KronixSocialController,
    privacy: PrivacyGate?,
    onOpenItem: (CatalogItem) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var consents by remember { mutableStateOf<List<KronixTasteConsent>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<String?>(null) }
    var match by remember { mutableStateOf<KronixTasteMatch?>(null) }
    var round by remember { mutableIntStateOf(0) }

    LaunchedEffect(controller.isEnabled, chosen, round) {
        try {
            consents = controller.tasteConsents()
            failed = false
            val current = consents.firstOrNull { it.friend.handle == chosen }
            match = if (current != null && current.mine && current.theirs) {
                controller.tasteMatch(current.friend.handle)
            } else {
                null
            }
        } catch (error: Exception) {
            failed = true
            match = null
        }
        loaded = true
    }

    val current = consents.firstOrNull { it.friend.handle == chosen }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Smaak vergelijken werkt alleen als jullie het allebei aanzetten. Je ziet een overeenkomst en " +
                "titels die jullie delen, nooit elkaars kijkgeschiedenis.",
            color = VeyraColors.secondary,
            fontSize = 12.sp,
        )
        if (chosen != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraChip("← Terug", onClick = {
                    chosen = null
                    match = null
                })
                current?.let { consent ->
                    VeyraChip(
                        text = if (consent.mine) "Vergelijken uitzetten" else "Vergelijken aanzetten",
                        onClick = {
                            scope.launch {
                                runCatching { controller.setTasteConsent(consent.friend.handle, !consent.mine) }
                                round += 1
                            }
                        },
                    )
                }
            }
        }
        if (failed) StatusLine("Taste Match kon niet worden geladen.")
        if (current == null) {
            if (loaded && consents.isEmpty() && controller.isEnabled && !failed) {
                StatusLine("Je hebt nog geen vrienden in Kronix.")
            }
            consents.forEach { consent ->
                SocialCard(onClick = { chosen = consent.friend.handle }) {
                    Column {
                        Text(consent.friend.displayName, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            KronixSocialRule.tasteStatus(consent.mine, consent.theirs),
                            color = VeyraColors.secondary,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        } else {
            if (current.mine && !current.theirs) StatusLine("Wacht tot je vriend het ook aanzet.")
            if (!current.mine && current.theirs) StatusLine("Je vriend heeft het al aangezet.")
            match?.let { result ->
                Text(
                    text = result.score?.let { "$it% dezelfde smaak" } ?: "Nog te weinig bekend voor een percentage.",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (result.genres.isNotEmpty()) {
                    Text("Samen favoriet: ${result.genres.joinToString(", ")}", color = VeyraColors.secondary, fontSize = 13.sp)
                }
                MatchTitles("Op beide kijklijsten", result.watchlist, privacy, onOpenItem)
                MatchTitles("Allebei goed beoordeeld", result.liked, privacy, onOpenItem)
            }
        }
    }
}

@Composable
private fun MatchTitles(
    header: String,
    titles: List<KronixMatchTitle>,
    privacy: PrivacyGate?,
    onOpenItem: (CatalogItem) -> Unit,
) {
    val shown = if (privacy != null) titles.filterNot { privacy.isTitleMarked(it.title) } else titles
    if (shown.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(header, color = Color.White.copy(alpha = 0.78f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        shown.forEach { entry ->
            SocialCard(onClick = {
                KronixSocialRule.mediaItem(entry.contentID, entry.title, entry.poster)?.let(onOpenItem)
            }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SocialThumb(entry.poster)
                    Text(
                        text = KronixSocialRule.displayTitle(entry.title, entry.contentID),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
