package com.veyra.windows.ui

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.veyra.windows.data.personal.TitleJudgement
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard

/** "Waarom zie ik dit?" (Apple: de melding achter een lange druk op een kaart of op de hero). */
@Composable
private fun WhyDialog(text: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).veyraCard(radius = 20.dp).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Waarom zie ik dit?", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(text, color = VeyraColors.secondary, fontSize = 14.sp)
            VeyraButton(text = "OK", onClick = onDismiss)
        }
    }
}

/**
 * Rechtsklikmenu op een aanbevelingskaart (Apple: lang indrukken op de kaart in de rail of het
 * Veyra Now-scherm): "Interessant" haalt de titel uit de weggetik-lijst, "Niet interessant" haalt
 * hem blijvend weg en "Vandaag niet tonen" brengt hem morgenochtend terug. Zonder acties doet het
 * menu niets.
 */
@Composable
fun NowDismissMenu(
    onDismiss: (() -> Unit)?,
    onSnooze: (() -> Unit)?,
    onInterested: (() -> Unit)? = null,
    /** "Waarom zie ik dit?": de reden, of `null` als er niets te vertellen is. */
    why: String? = null,
    /** "Meer zoals dit" en "Minder zoals dit" (Apple: `VeyraNowBrain.giveFeedback`). */
    onFeedback: ((TitleJudgement) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var showsWhy by remember { mutableStateOf(false) }
    if (showsWhy && !why.isNullOrBlank()) WhyDialog(why) { showsWhy = false }
    ContextMenuArea(
        items = {
            buildList {
                if (!why.isNullOrBlank()) add(ContextMenuItem("Waarom zie ik dit?") { showsWhy = true })
                onInterested?.let { add(ContextMenuItem("Interessant", it)) }
                onFeedback?.let {
                    add(ContextMenuItem("Meer zoals dit") { it(TitleJudgement.More) })
                    add(ContextMenuItem("Minder zoals dit") { it(TitleJudgement.Less) })
                }
                onDismiss?.let { add(ContextMenuItem("Niet interessant", it)) }
                onSnooze?.let { add(ContextMenuItem("Vandaag niet tonen", it)) }
            }
        },
        enabled = !why.isNullOrBlank() || onFeedback != null ||
            onInterested != null || onDismiss != null || onSnooze != null,
    ) {
        content()
    }
}

/**
 * Rechtsklikmenu op een Home-kaart (Apple: `VeyraHomeGroups.swift` + `VeyraTitleMenuItems`):
 * "Herinner mij · <titel>" op Binnenkort, "Verwijder uit Verder kijken" (verbergt de titel in
 * `VeyraHiddenTitles`), "Interessant" / "Niet interessant" en "Vandaag niet tonen", en de
 * titelacties in de volgorde van Apple's `VeyraTitleMenuItems` ("Vergelijkbaar", "Ander beeld",
 * "Zet in mijn rij" / "Haal uit mijn rij", "Volg deze film/serie" / "Niet meer volgen", "Weer
 * tonen in Verder kijken" (alleen voor een verborgen titel) en "Maak privé" / "Niet meer privé").
 * Met [deleteFirst] staat de verwijderknop vóór de titelacties, zoals Apple's kijklijstmenu
 * (`traktMarkWatchedMenu(item) { Verwijderen van kijklijst }`); anders staat hij erachter, zoals
 * "Verwijder uit favorieten" na `VeyraTitleMenuItems`. Zonder acties doet het menu niets.
 */
@Composable
fun HomeCardMenu(
    onRemind: (() -> Unit)? = null,
    remindLabel: String = "Herinner mij",
    onHideContinue: (() -> Unit)? = null,
    onInterested: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    onSnooze: (() -> Unit)? = null,
    onQueue: (() -> Unit)? = null,
    queueLabel: String = "Zet in mijn rij",
    onFollow: (() -> Unit)? = null,
    followLabel: String = "Volg deze serie",
    /** "Vergelijkbaar" (Apple: `VeyraTitleMenuItems`): opent de pagina met soortgelijke titels. */
    onSimilar: (() -> Unit)? = null,
    /** "Ander beeld" (Apple: `VeyraTitleMenuItems`): kies een andere achtergrond of poster. */
    onArtwork: (() -> Unit)? = null,
    /** "Weer tonen in Verder kijken" (Apple: `VeyraTitleMenuItems`), alleen als de titel verborgen is. */
    onUnhide: (() -> Unit)? = null,
    /** "Maak privé" / "Niet meer privé" (Apple: `VeyraTitleMenuItems`, alleen met pincode). */
    onPrivacy: (() -> Unit)? = null,
    privacyLabel: String = "Maak privé",
    /** "Zet in kijklijst" / "Haal van kijklijst" (Apple: `VeyraWatchlistMenuButton`). */
    onWatchlist: (() -> Unit)? = null,
    watchlistLabel: String = "Zet in kijklijst",
    /** "Verwijder" (Apple: de verwijderknop in het menu van een gedeelde titel). */
    onDelete: (() -> Unit)? = null,
    deleteLabel: String = "Verwijder",
    /** Zet [onDelete] vóór de titelacties (Apple's kijklijstmenu) in plaats van erachter. */
    deleteFirst: Boolean = false,
    /** "Voortgang resetten" (Apple: `traktMarkWatchedMenu` in `VeyraWatchedBadge.swift`). */
    onResetProgress: (() -> Unit)? = null,
    /** "Markeer als bekeken" / "Markeer als niet bekeken" (Apple: `traktMarkWatchedMenu`). */
    onWatched: (() -> Unit)? = null,
    watchedLabel: String = "Markeer als bekeken",
    /** "Alles van <dienst> tonen" (Apple: het menu van een streamingkaart op de Now-pagina). */
    onShowAll: (() -> Unit)? = null,
    showAllLabel: String = "Alles tonen",
    /** "Mijn rij"-kaarten (Apple: het `contextMenu` van `queueContent`): Omhoog, Omlaag, Haal uit mijn rij. */
    onMoveToStart: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    canMoveUp: Boolean = true,
    moveUpLabel: String = "Omhoog",
    onMoveDown: (() -> Unit)? = null,
    canMoveDown: Boolean = true,
    moveDownLabel: String = "Omlaag",
    onMoveToEnd: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    removeLabel: String = "Haal uit mijn rij",
    /** "Rij bewerken…" (Apple: `VeyraRowEditButton` in `VeyraRowEditor.swift`), op de kaarten van Home. */
    onEditRow: (() -> Unit)? = null,
    /** "Waarom zie ik dit?": de reden, of `null` als er niets te vertellen is. */
    why: String? = null,
    /** "Meer zoals dit" en "Minder zoals dit" (Apple: `VeyraNowBrain.giveFeedback`). */
    onFeedback: ((TitleJudgement) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var showsWhy by remember { mutableStateOf(false) }
    if (showsWhy && !why.isNullOrBlank()) WhyDialog(why) { showsWhy = false }
    ContextMenuArea(
        items = {
            buildList {
                // Compose' ContextMenuItem kent geen uitgegrijsde stand; aan de uiteinden valt de knop weg.
                onMoveToStart?.let { add(ContextMenuItem("Naar het begin", it)) }
                onMoveUp?.takeIf { canMoveUp }?.let { add(ContextMenuItem(moveUpLabel, it)) }
                onMoveDown?.takeIf { canMoveDown }?.let { add(ContextMenuItem(moveDownLabel, it)) }
                onMoveToEnd?.let { add(ContextMenuItem("Naar het einde", it)) }
                onRemove?.let { add(ContextMenuItem(removeLabel, it)) }
                onRemind?.let { add(ContextMenuItem(remindLabel, it)) }
                onHideContinue?.let { add(ContextMenuItem("Verwijder uit Verder kijken", it)) }
                if (deleteFirst) onDelete?.let { add(ContextMenuItem(deleteLabel, it)) }
                // Apple's `VeyraTitleMenuItems`: eerst de oordelen, dan Vergelijkbaar en Ander beeld,
                // daarna de rij- en volgacties, "Weer tonen" en pas dan de privékiezer.
                if (!why.isNullOrBlank()) add(ContextMenuItem("Waarom zie ik dit?") { showsWhy = true })
                onInterested?.let { add(ContextMenuItem("Interessant", it)) }
                onFeedback?.let {
                    add(ContextMenuItem("Meer zoals dit") { it(TitleJudgement.More) })
                    add(ContextMenuItem("Minder zoals dit") { it(TitleJudgement.Less) })
                }
                onDismiss?.let { add(ContextMenuItem("Niet interessant", it)) }
                onSnooze?.let { add(ContextMenuItem("Vandaag niet tonen", it)) }
                onSimilar?.let { add(ContextMenuItem("Vergelijkbaar", it)) }
                onArtwork?.let { add(ContextMenuItem("Ander beeld", it)) }
                onQueue?.let { add(ContextMenuItem(queueLabel, it)) }
                onFollow?.let { add(ContextMenuItem(followLabel, it)) }
                onUnhide?.let { add(ContextMenuItem("Weer tonen in Verder kijken", it)) }
                onPrivacy?.let { add(ContextMenuItem(privacyLabel, it)) }
                onWatchlist?.let { add(ContextMenuItem(watchlistLabel, it)) }
                if (!deleteFirst) onDelete?.let { add(ContextMenuItem(deleteLabel, it)) }
                // Apple's `traktMarkWatchedMenu`: na de titelacties en de verwijderknop volgen
                // "Voortgang resetten" en het bekeken-vinkje.
                onResetProgress?.let { add(ContextMenuItem("Voortgang resetten", it)) }
                onWatched?.let { add(ContextMenuItem(watchedLabel, it)) }
                onShowAll?.let { add(ContextMenuItem(showAllLabel, it)) }
                // Apple: `VeyraRowEditButton(edit: editRow)` staat achteraan, na het kaartmenu.
                onEditRow?.let { add(ContextMenuItem("Rij bewerken\u2026", it)) }
            }
        },
        enabled = onMoveUp != null || onMoveDown != null || onRemove != null ||
            onRemind != null || onHideContinue != null || onInterested != null ||
            onDismiss != null || onSnooze != null || onQueue != null || onFollow != null ||
            onSimilar != null || onArtwork != null || onUnhide != null || onPrivacy != null ||
            onWatchlist != null || onDelete != null || onResetProgress != null || onWatched != null ||
            onShowAll != null || onEditRow != null || !why.isNullOrBlank() || onFeedback != null,
    ) {
        content()
    }
}
