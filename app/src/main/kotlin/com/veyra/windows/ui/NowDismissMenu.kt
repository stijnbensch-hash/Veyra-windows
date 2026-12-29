package com.veyra.windows.ui

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.runtime.Composable

/**
 * Rechtsklikmenu op een aanbevelingskaart (Apple: lang indrukken op de kaart in de rail of het
 * Veyra Now-scherm): "Niet interessant" haalt de titel blijvend weg, "Vandaag niet" brengt hem
 * morgenochtend terug. Zonder beide acties doet het menu niets.
 */
@Composable
fun NowDismissMenu(
    onDismiss: (() -> Unit)?,
    onSnooze: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    ContextMenuArea(
        items = {
            buildList {
                onDismiss?.let { add(ContextMenuItem("Niet interessant", it)) }
                onSnooze?.let { add(ContextMenuItem("Vandaag niet", it)) }
            }
        },
        enabled = onDismiss != null || onSnooze != null,
    ) {
        content()
    }
}
