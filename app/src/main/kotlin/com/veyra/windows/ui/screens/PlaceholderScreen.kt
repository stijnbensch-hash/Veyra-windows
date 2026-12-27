package com.veyra.windows.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.sp
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.ui.ScreenPadding
import com.veyra.windows.ui.VeyraDestination
import com.veyra.windows.ui.VeyraEmptyState
import com.veyra.windows.ui.VeyraScreenHeader
import com.veyra.windows.ui.placeholderMessage

/** Een bestemming die in een latere reeks wordt gebouwd; toont waar hij in de reeks staat. */
@Composable
fun PlaceholderScreen(destination: VeyraDestination) {
    Box(Modifier.fillMaxSize().padding(ScreenPadding)) {
        Column(Modifier.widthIn(max = 640.dp)) {
            VeyraScreenHeader(destination.title)
            Spacer(Modifier.height(18.dp))
            VeyraEmptyState(
                title = destination.title,
                message = destination.placeholderMessage,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Veyra voor Windows · reeks 1",
                color = VeyraColors.faint,
                fontSize = 12.sp,
            )
        }
    }
}
