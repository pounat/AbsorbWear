package com.barnabas.absorb.wear.update

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.dialog.Alert
import androidx.wear.compose.material.dialog.Dialog

/** Says once that the phone and the watch are on different builds. */
@Composable
fun UpdateNotice() {
    val notice by WatchUpdate.notice.collectAsState()
    Dialog(showDialog = notice != null, onDismissRequest = { WatchUpdate.dismissNotice() }) {
        Alert(
            title = {
                Text("Versions don't match", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            },
            message = {
                Text(notice.orEmpty(), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            },
        ) {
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
}
