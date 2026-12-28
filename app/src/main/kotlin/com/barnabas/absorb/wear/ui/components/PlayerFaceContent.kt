package com.barnabas.absorb.wear.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeTextDefaults

/** White with a breath of the book's color, for text and icons on the face. */
private val PlayerColors.ink: Color get() = lerp(Color.White, accentSoft, 0.18f)

private val PlayerColors.glass: Color get() = accentSoft.copy(alpha = 0.18f)
private val PlayerColors.glassEdge: Color get() = accentSoft.copy(alpha = 0.32f)

/** One of the face's time lines and how far along it is. */
class FaceTime(val label: String, val fraction: Float)

/** The time of day at the top of the face, with where the book plays beside it. */
@Composable
fun FaceClock(icon: ImageVector, description: String, colors: PlayerColors) {
    val time = TimeTextDefaults.timeSource(TimeTextDefaults.timeFormat()).currentTime
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        modifier = Modifier.fillMaxWidth().padding(top = 13.dp),
    ) {
        Text(time, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, color = colors.ink)
        Icon(icon, contentDescription = description, tint = colors.ink.copy(alpha = 0.85f), modifier = Modifier.size(12.dp))
    }
}

/** The author, or an episode's podcast. */
@Composable
fun AuthorPill(name: String, colors: PlayerColors) {
    Text(
        text = name,
        fontSize = 11.sp,
        lineHeight = 13.sp,
        color = colors.ink.copy(alpha = 0.85f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .clip(CircleShape)
            .background(colors.glass)
            .padding(horizontal = 9.dp, vertical = 2.dp),
    )
}

/** A time line with its own small ring. */
@Composable
fun TimePill(time: FaceTime, colors: PlayerColors) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(CircleShape)
            .background(colors.glass)
            .padding(start = 4.dp, end = 7.dp, top = 1.dp, bottom = 1.dp),
    ) {
        Canvas(Modifier.size(8.dp)) {
            val line = 1.5.dp.toPx()
            val at = Offset(line / 2, line / 2)
            val arc = Size(size.width - line, size.height - line)
            drawArc(colors.accentSoft.copy(alpha = 0.3f), 0f, 360f, false, at, arc, style = Stroke(line))
            drawArc(
                colors.accentSoft, -90f, 360f * time.fraction.coerceIn(0f, 1f), false, at, arc,
                style = Stroke(line, cap = StrokeCap.Round),
            )
        }
        Text(
            text = time.label,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            color = colors.ink.copy(alpha = 0.85f),
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * What sits inside the player's ring, for the watch's own player and the
 * phone remote alike. The pill shows the book's time, and a tap on the
 * words turns it to the chapter's when the book has chapters. A [status]
 * takes the times' place while there is something to say.
 */
@Composable
fun PlayerFaceContent(
    itemId: String?,
    author: String?,
    title: String?,
    chapter: String?,
    bookTime: FaceTime,
    chapterTime: FaceTime?,
    status: String?,
    statusIsError: Boolean,
    colors: PlayerColors,
    isPlaying: Boolean,
    spinning: Boolean,
    skipBackSec: Int,
    skipForwardSec: Int,
    skipEnabled: Boolean,
    onSkipBack: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipForward: () -> Unit,
    chips: @Composable RowScope.() -> Unit,
) {
    val room = faceRoom()
    val scale = (LocalConfiguration.current.screenWidthDp / 225f).coerceIn(0.9f, 1.1f)
    var showChapterTime by remember(itemId) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 24.dp, end = 24.dp, top = 30.dp, bottom = if (room == FaceRoom.FULL) 26.dp else 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = chapterTime != null && status == null,
                onClickLabel = if (showChapterTime) "Show book time" else "Show chapter time",
            ) { showChapterTime = !showChapterTime },
        ) {
            if (room == FaceRoom.FULL && !author.isNullOrBlank()) {
                AuthorPill(author, colors)
            }
            Text(
                text = title.orEmpty(),
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.ink,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().slidingTitle(),
            )
            // An error can run to two lines, so the chapter makes room for it.
            if (!statusIsError && !chapter.isNullOrBlank() && room != FaceRoom.LEAST) {
                Text(
                    text = chapter,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    color = colors.accentSoft,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().slidingTitle(),
                )
            }
            Spacer(Modifier.height(2.dp))
            if (status == null) {
                TimePill(if (showChapterTime && chapterTime != null) chapterTime else bookTime, colors)
            } else {
                Text(
                    text = status,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    color = if (statusIsError) MaterialTheme.colors.error else colors.ink.copy(alpha = 0.8f),
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.heightIn(min = 14.dp),
                )
            }
        }

        Spacer(Modifier.height(5.dp))

        val back = rememberSquish()
        val play = rememberSquish()
        val forward = rememberSquish()
        val playSize = 51.dp * scale
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (room == FaceRoom.FULL) 11.dp * scale else 7.dp),
            modifier = Modifier.height(playSize).wrapContentWidth(unbounded = true),
        ) {
            SkipButton(
                seconds = skipBackSec,
                forward = false,
                colors = colors,
                squish = back,
                size = 45.dp * scale,
                spread = { 0.15f * back.amount - 0.08f * play.amount },
                enabled = skipEnabled,
                onClick = onSkipBack,
            )
            PlayPauseButton(
                isPlaying = isPlaying,
                colors = colors,
                spinning = spinning,
                size = playSize,
                squish = play,
                spread = { 0.15f * play.amount - 0.1f * (back.amount + forward.amount) },
                onClick = onPlayPause,
            )
            SkipButton(
                seconds = skipForwardSec,
                forward = true,
                colors = colors,
                squish = forward,
                size = 45.dp * scale,
                spread = { 0.15f * forward.amount - 0.08f * play.amount },
                enabled = skipEnabled,
                onClick = onSkipForward,
            )
        }

        Spacer(Modifier.height(6.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            content = chips,
        )
    }
}

/**
 * A skip button: the circling arrow, mirrored for forward, around the
 * number of seconds, so any amount the phone app is set to reads right.
 * The arrow winds the way it skips while pressed.
 */
@Composable
private fun SkipButton(
    seconds: Int,
    forward: Boolean,
    colors: PlayerColors,
    squish: Squish,
    size: Dp,
    spread: () -> Float,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val ink = colors.ink.copy(alpha = if (enabled) 1f else 0.35f)
    SquircleButton(
        squish = squish,
        size = size,
        fill = colors.accentSoft.copy(alpha = if (enabled) 0.24f else 0.1f),
        edge = colors.glassEdge,
        spread = spread,
        enabled = enabled,
        onClick = onClick,
    ) {
        Icon(
            imageVector = Icons.Rounded.Replay,
            contentDescription = if (forward) "Forward $seconds seconds" else "Back $seconds seconds",
            tint = ink,
            modifier = Modifier
                .size(size * 0.72f)
                .graphicsLayer {
                    scaleX = if (forward) -1f else 1f
                    rotationZ = (if (forward) 40f else -40f) * squish.amount
                },
        )
        Text(
            text = seconds.toString(),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = ink,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

/** A chip under the transport, in the book's color. */
@Composable
fun FaceChip(
    label: String?,
    icon: ImageVector?,
    description: String?,
    colors: PlayerColors,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val squish = rememberSquish()
    val content = colors.accentSoft.copy(alpha = if (enabled) 1f else 0.4f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .squished(squish)
            .clip(CircleShape)
            .background(colors.glass)
            .border(1.dp, colors.glassEdge, CircleShape)
            .clickable(
                interactionSource = squish.source,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .heightIn(min = 28.dp)
            .padding(horizontal = 10.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = description, tint = content, modifier = Modifier.size(14.dp))
        }
        if (label != null) {
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = content, maxLines = 1, softWrap = false)
        }
    }
}
