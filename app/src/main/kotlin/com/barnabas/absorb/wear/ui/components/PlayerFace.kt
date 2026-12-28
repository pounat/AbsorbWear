package com.barnabas.absorb.wear.ui.components

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Icon
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import kotlin.math.cos
import kotlin.math.sin

/**
 * The player's frame: the book's progress as a ring around the screen's
 * edge, open at the bottom, with a bead at the spot it has reached, and
 * the chapter's as a thinner ring just inside it when there are chapters.
 * [content] sits inside the rings.
 */
@Composable
fun PlayerRing(
    progress: Float,
    colors: PlayerColors,
    modifier: Modifier = Modifier,
    chapterProgress: Float? = null,
    moreHint: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.fillMaxSize()) {
        content()
        if (moreHint) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowUp,
                contentDescription = "More",
                tint = colors.accentSoft.copy(alpha = 0.8f),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).size(15.dp),
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            val inset = 4.dp.toPx()
            val line = Stroke(4.5.dp.toPx(), cap = StrokeCap.Round)
            val at = Offset(inset, inset)
            val arc = Size(size.width - inset * 2, size.height - inset * 2)
            if (chapterProgress != null) {
                val inner = 10.dp.toPx()
                val thin = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                val innerAt = Offset(inner, inner)
                val innerArc = Size(size.width - inner * 2, size.height - inner * 2)
                val chapterReached = 270f * chapterProgress.coerceIn(0f, 1f)
                drawArc(colors.accentSoft.copy(alpha = 0.2f), 135f, 270f, false, innerAt, innerArc, style = thin)
                if (chapterReached > 0f) drawArc(colors.accentSoft, 135f, chapterReached, false, innerAt, innerArc, style = thin)
            }
            val reached = 270f * progress.coerceIn(0f, 1f)
            drawArc(colors.accent.copy(alpha = 0.3f), 135f, 270f, false, at, arc, style = line)
            if (reached > 0f) {
                drawArc(colors.accent, 135f, reached, false, at, arc, style = line)
                val angle = Math.toRadians(135.0 + reached)
                val bead = Offset(
                    center.x + arc.width / 2 * cos(angle).toFloat(),
                    center.y + arc.height / 2 * sin(angle).toFloat(),
                )
                val glow = 9.dp.toPx()
                drawCircle(
                    Brush.radialGradient(listOf(colors.accent.copy(alpha = 0.6f), Color.Transparent), center = bead, radius = glow),
                    radius = glow,
                    center = bead,
                )
                drawCircle(lerp(colors.accent, Color.White, 0.35f), radius = 3.6.dp.toPx(), center = bead)
            }
        }
    }
}

/** How much of the player fits: everything, only what matters, or the least. */
enum class FaceRoom { FULL, TIGHT, LEAST }

/** Goes by the screen's size and the size of the watch's text. */
@Composable
fun faceRoom(): FaceRoom {
    val config = LocalConfiguration.current
    val room = config.screenWidthDp / config.fontScale
    return when {
        room >= 205f -> FaceRoom.FULL
        room >= 170f -> FaceRoom.TIGHT
        else -> FaceRoom.LEAST
    }
}

/** A title too long for its line slides by, fading out at both ends. */
fun Modifier.slidingTitle(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val edge = 10.dp.toPx() / size.width
        drawRect(
            Brush.horizontalGradient(0f to Color.Transparent, edge to Color.Black, 1f - edge to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }
    .basicMarquee()

private enum class PlayFace { PLAY, PAUSE, WAIT }

/** The big play/pause button in the book's color: a soft square while
 *  paused, a circle while playing; while [spinning] it shows the loading
 *  shape instead and cannot be pressed. */
@Composable
fun PlayPauseButton(
    isPlaying: Boolean,
    colors: PlayerColors,
    onClick: () -> Unit,
    spinning: Boolean = false,
    size: Dp = 58.dp,
    squish: Squish = rememberSquish(),
    spread: () -> Float = { 0.14f * squish.amount },
) {
    val round by animateFloatAsState(
        targetValue = if (isPlaying || spinning) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 380f),
        label = "play shape",
    )
    SquircleButton(
        squish = squish,
        size = size,
        fill = colors.accent.copy(alpha = if (spinning) 0.7f else 1f),
        edge = lerp(colors.accent, Color.White, 0.25f),
        glow = colors.accent.copy(alpha = 0.35f),
        spread = spread,
        roundness = { round },
        enabled = !spinning,
        onClick = onClick,
    ) {
        AnimatedContent(
            targetState = when {
                spinning -> PlayFace.WAIT
                isPlaying -> PlayFace.PAUSE
                else -> PlayFace.PLAY
            },
            transitionSpec = {
                (fadeIn(tween(160)) + scaleIn(tween(220), initialScale = 0.5f)) togetherWith
                    (fadeOut(tween(120)) + scaleOut(tween(160), targetScale = 0.5f))
            },
            contentAlignment = Alignment.Center,
            label = "play icon",
        ) { face ->
            if (face == PlayFace.WAIT) {
                ExpressiveSpinner(modifier = Modifier.size(size * 0.46f), color = colors.onAccent)
            } else {
                Icon(
                    imageVector = if (face == PlayFace.PAUSE) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (face == PlayFace.PAUSE) "Pause" else "Play",
                    modifier = Modifier.size(size * 0.56f),
                    tint = colors.onAccent,
                )
            }
        }
    }
}
