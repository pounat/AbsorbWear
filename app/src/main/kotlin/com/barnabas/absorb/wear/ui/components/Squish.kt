package com.barnabas.absorb.wear.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** How far a button is pressed in: 0 at rest, 1 held, a little under 0 as it springs back. */
@Stable
class Squish(val source: MutableInteractionSource) {
    internal val press = Animatable(0f)
    val amount: Float get() = press.value
}

@Composable
fun rememberSquish(): Squish {
    val squish = remember { Squish(MutableInteractionSource()) }
    LaunchedEffect(squish) {
        var motion: Job? = null
        squish.source.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    motion?.cancel()
                    motion = launch { squish.press.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 1_800f)) }
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    // A quick tap still squishes all the way in before it springs back.
                    val pressing = motion
                    motion = launch {
                        pressing?.join()
                        squish.press.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 480f))
                    }
                }
            }
        }
    }
    return squish
}

/** Presses a chip flat: a touch wider, a touch shorter. */
fun Modifier.squished(squish: Squish): Modifier = graphicsLayer {
    scaleX = 1f + 0.07f * squish.amount
    scaleY = 1f - 0.1f * squish.amount
}

/**
 * A soft-cornered square that gives under the finger. [spread] is how much
 * wider it is than [size], so a row can push its neighbors aside, and
 * [roundness] runs from 0, the soft square, to 1, a circle.
 */
@Composable
fun SquircleButton(
    squish: Squish,
    size: Dp,
    fill: Color,
    edge: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glow: Color? = null,
    spread: () -> Float = { 0.14f * squish.amount },
    roundness: () -> Float = { 0f },
    content: @Composable BoxScope.() -> Unit,
) {
    val path = remember { Path() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .layout { measurable, _ ->
                val width = (size.toPx() * (1f + spread())).roundToInt()
                val height = (size.toPx() * (1f - 0.08f * squish.amount)).roundToInt()
                val placeable = measurable.measure(Constraints.fixed(width, height))
                layout(width, height) { placeable.place(0, 0) }
            }
            .drawBehind {
                if (glow != null) {
                    val radius = this.size.maxDimension * 0.68f
                    drawCircle(
                        Brush.radialGradient(0.6f to glow, 1f to Color.Transparent, center = center, radius = radius),
                        radius = radius,
                    )
                }
                val line = 1.dp.toPx()
                val bend = SQUARE_BEND + (CIRCLE_BEND - SQUARE_BEND) * roundness().coerceIn(0f, 1f)
                path.squircle(Offset(line / 2, line / 2), Size(this.size.width - line, this.size.height - line), bend)
                drawPath(path, fill)
                drawPath(path, edge, style = Stroke(line))
            }
            .clickable(
                interactionSource = squish.source,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        content = content,
    )
}

private const val SQUARE_BEND = 0.88f
private const val CIRCLE_BEND = 0.5523f

/** One curve per side; [bend] is how long its handles are. */
private fun Path.squircle(at: Offset, size: Size, bend: Float) {
    val rx = size.width / 2
    val ry = size.height / 2
    val cx = at.x + rx
    val cy = at.y + ry
    reset()
    moveTo(cx, cy - ry)
    cubicTo(cx + rx * bend, cy - ry, cx + rx, cy - ry * bend, cx + rx, cy)
    cubicTo(cx + rx, cy + ry * bend, cx + rx * bend, cy + ry, cx, cy + ry)
    cubicTo(cx - rx * bend, cy + ry, cx - rx, cy + ry * bend, cx - rx, cy)
    cubicTo(cx - rx, cy - ry * bend, cx - rx * bend, cy - ry, cx, cy - ry)
    close()
}
