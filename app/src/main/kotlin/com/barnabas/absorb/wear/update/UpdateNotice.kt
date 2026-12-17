package com.barnabas.absorb.wear.update

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Text
import com.barnabas.absorb.wear.ui.components.RoundDialog

/** Says once that the phone and the watch are on different builds. */
@Composable
fun UpdateNotice() {
    val notice by WatchUpdate.notice.collectAsState()
    RoundDialog(open = notice != null, onDismiss = { WatchUpdate.dismissNotice() }, title = "Versions don't match") {
        item {
            Text(
                text = notice.orEmpty(),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 6.dp),
            )
        }
        item {
            Chip(
                onClick = { WatchUpdate.dismissNotice() },
                label = { Text("OK", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                colors = ChipDefaults.primaryChipColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
