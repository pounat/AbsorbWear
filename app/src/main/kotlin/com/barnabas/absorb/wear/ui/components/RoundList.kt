package com.barnabas.absorb.wear.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyColumnDefaults
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.dialog.Dialog

/**
 * The list every screen uses. Rows shrink toward the top and bottom to stay
 * inside the circle and are gone before the edge would cut them, the first
 * and last rows can scroll to the middle, and a scroll bar shows while it
 * moves. On a page of the home pager, [pageDots] keeps the rows out from
 * under its dots.
 */
@Composable
fun RoundList(
    state: ScalingLazyListState,
    modifier: Modifier = Modifier,
    pageDots: Boolean = false,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(4.dp, Alignment.Top),
    content: ScalingLazyListScope.() -> Unit,
) {
    val side = (LocalConfiguration.current.screenWidthDp * 0.052f).dp
    Box(modifier.fillMaxSize()) {
        ScalingLazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = side),
            verticalArrangement = verticalArrangement,
            scalingParams = ScalingLazyColumnDefaults.scalingParams(
                edgeScale = 0.3f,
                edgeAlpha = 0f,
                maxElementHeight = 0.5f,
                minTransitionArea = 0.45f,
                maxTransitionArea = 0.72f,
                scaleInterpolator = { (it * 1.2f).coerceAtMost(1f) },
            ),
            content = content,
        )
        if (pageDots) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(Brush.verticalGradient(0f to Color.Transparent, 0.5f to MaterialTheme.colors.background)),
            )
        }
        PositionIndicator(scalingLazyListState = state)
    }
}

/** A choice or a question over the screen, as a [RoundList] under its title. */
@Composable
fun RoundDialog(
    open: Boolean,
    onDismiss: () -> Unit,
    title: String,
    content: ScalingLazyListScope.() -> Unit,
) {
    Dialog(showDialog = open, onDismissRequest = onDismiss) {
        RoundList(
            state = rememberScalingLazyListState(),
            modifier = Modifier.background(MaterialTheme.colors.background),
        ) {
            item {
                Text(
                    text = title,
                    style = MaterialTheme.typography.title3,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
            content()
        }
    }
}
