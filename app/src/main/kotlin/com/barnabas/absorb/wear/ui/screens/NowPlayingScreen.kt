package com.barnabas.absorb.wear.ui.screens

import android.media.AudioManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.ExperimentalWearFoundationApi
import androidx.wear.compose.foundation.rememberActiveFocusRequester
import androidx.compose.material.icons.rounded.Bedtime
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import com.barnabas.absorb.wear.auth.Credentials
import com.barnabas.absorb.wear.playback.PlaybackManager
import com.barnabas.absorb.wear.playback.PlaybackManager.PlayTarget
import com.barnabas.absorb.wear.player.AudioOutput
import com.barnabas.absorb.wear.player.PlayerStateStore
import com.barnabas.absorb.wear.sync.PlayerCommandClient
import com.barnabas.absorb.wear.ui.components.BookCover
import com.barnabas.absorb.wear.ui.playerScrim
import com.barnabas.absorb.wear.ui.components.FaceAction
import com.barnabas.absorb.wear.ui.components.FaceActionChip
import com.barnabas.absorb.wear.ui.components.FaceActionStore
import com.barnabas.absorb.wear.ui.components.PlayerActions
import com.barnabas.absorb.wear.ui.components.PlayOnPicker
import com.barnabas.absorb.wear.ui.components.FaceRoom
import com.barnabas.absorb.wear.ui.components.faceRoom
import com.barnabas.absorb.wear.ui.components.rememberOutputName
import com.barnabas.absorb.wear.ui.components.rememberCoverColors
import com.barnabas.absorb.wear.ui.components.PlayerMorePage
import com.barnabas.absorb.wear.ui.components.sleepLabel
import com.barnabas.absorb.wear.api.AbsorbHttpClient
import com.barnabas.absorb.wear.api.BookmarkRepository
import com.barnabas.absorb.wear.api.CompanionPodcasts
import com.barnabas.absorb.wear.playback.SleepTimer
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.foundation.HierarchicalFocusCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import com.barnabas.absorb.wear.ui.components.FaceChip
import com.barnabas.absorb.wear.ui.components.FaceClock
import com.barnabas.absorb.wear.ui.components.FaceTime
import com.barnabas.absorb.wear.ui.components.PlayerFaceContent
import com.barnabas.absorb.wear.ui.components.PlayerRing
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HeadsetOff
import androidx.compose.material.icons.rounded.Smartphone

/**
 * The player, which is also where a tapped book waits to be played: it
 * loads here, paused, with the play button turning until it is ready, and
 * a chip says where play will send it, this watch (with its Bluetooth
 * audio) or the phone. The choice is remembered. Choosing the other device
 * while a book plays hands it over at its current spot. The book's
 * progress rings the screen, the chapter's rings it just inside, both in
 * the cover's colours.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalWearFoundationApi::class)
@Composable
fun NowPlayingScreen(
    creds: Credentials?,
    onOpenPhonePlayer: () -> Unit,
    onOpenChapters: () -> Unit = {},
    onOpenBookmarks: () -> Unit = {},
    onOpenDetails: () -> Unit = {},
    onOpenSleep: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val commands = remember { PlayerCommandClient(context) }
    val state by PlaybackManager.uiState.collectAsState()
    val selection by PlaybackManager.selection.collectAsState()
    val target by PlaybackManager.target.collectAsState()
    val phone by PlayerStateStore.state.collectAsState()

    val sel = selection
    // Loaded means the watch's player holds the selected book.
    val loaded = state.hasItem && (sel == null || (state.itemId == sel.itemId && state.episodeId == sel.episodeId))
    val itemId = sel?.itemId ?: state.itemId
    // What this book (or podcast episode) is kept under, if it is.
    val keptKey = itemId?.let { com.barnabas.absorb.wear.download.keepKey(it, sel?.episodeId ?: state.episodeId) }
    val title = if (loaded) state.title ?: sel?.title else sel?.title
    val author = if (loaded) state.author ?: sel?.author else sel?.author
    val progress = if (loaded && state.durationMs > 0)
        (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
    else 0f
    val chapterProgress = if (loaded && state.chapterEndMs > state.chapterStartMs) {
        ((state.positionMs - state.chapterStartMs).toFloat() / (state.chapterEndMs - state.chapterStartMs)).coerceIn(0f, 1f)
    } else {
        null
    }
    val colors = rememberCoverColors(creds, itemId)
    val downloadsOnly by PlaybackManager.downloadsOnly.collectAsState()
    val settings by PlaybackManager.settingsFlow.collectAsState()
    // Times at the speed they play at, when the phone shows them that way.
    val timeScale = if (settings.speedAdjustedTime && state.speed > 0f) state.speed else 1f
    val downloads by com.barnabas.absorb.wear.download.BookDownloads.progress.collectAsState()
    // Downloads only, and this book is not kept: it cannot stream here.
    val blocked = target == PlayTarget.WATCH && !loaded && downloadsOnly && keptKey != null &&
        downloads[keptKey]?.complete != true
    val keeping = keptKey?.let { downloads[it] }?.takeIf { !it.complete && !it.failed }

    val outputName = rememberOutputName()
    var pickerOpen by remember { mutableStateOf(false) }

    fun playOnPhone() {
        if (sel == null) return
        onOpenPhonePlayer()
        PlaybackManager.handOffToPhone(context)
    }

    fun loadHere() {
        val s = sel ?: return
        val c = creds ?: return
        val p = phone
        // The phone playing this very book hands it over at its spot.
        val fromPhone = p != null && p.hasBook && p.itemId == s.itemId && p.isPlaying
        scope.launch {
            var resumeAt: Double? = null
            if (fromPhone && p != null) {
                commands.playPause()
                val elapsedMs = (System.currentTimeMillis() - p.issuedAt).coerceAtLeast(0) * p.speed
                resumeAt = (p.positionMs + elapsedMs.toLong()) / 1000.0
                delay(400)
            }
            PlaybackManager.load(context, c, s.itemId, s.episodeId, s.title, s.author, resumeAt)
        }
    }

    // A book kept while waiting on this screen loads by itself.
    LaunchedEffect(downloads[keptKey]?.complete, blocked) {
        if (!loaded && downloadsOnly && target == PlayTarget.WATCH && keptKey != null && downloads[keptKey]?.complete == true) loadHere()
    }

    // Rotary crown/bezel = volume, like every other Wear media app. Events
    // arrive in small pixel deltas, so accumulate until a step's worth.
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }
    var rotaryAccum by remember { mutableFloatStateOf(0f) }

    // The system shows no volume panel for an app's own changes on Wear OS,
    // so the level is drawn along the edge while the crown turns.
    val maxVolume = remember { audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 1 }
    var volume by remember { mutableIntStateOf(audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0) }
    var volumeShownAt by remember { mutableLongStateOf(0L) }
    var volumeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(volumeShownAt) {
        if (volumeShownAt == 0L) return@LaunchedEffect
        volumeVisible = true
        delay(1_500)
        volumeVisible = false
    }
    fun adjustVolume(direction: Int) {
        val audio = audioManager ?: return
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        volumeShownAt = System.currentTimeMillis()
    }

    // The face, and under it the page of further actions.
    val pagerState = rememberPagerState { 2 }
    val sleep by SleepTimer.state.collectAsState()
    val faceAction by FaceActionStore.action.collectAsState()
    val actions = PlayerActions(
        speedLabel = formatSpeed(state.speed),
        onSpeed = { PlaybackManager.cycleSpeed() },
        sleepLabel = sleepLabel(sleep),
        sleepChip = sleep?.let { if (it.isChapter) "Chapter" else formatDuration(it.remainingMs) },
        onSleep = onOpenSleep,
        // More time on a running timer, or the choices when it is set to
        // the chapter's end.
        onSleepTap = {
            val t = sleep
            if (t == null || t.isChapter) onOpenSleep() else SleepTimer.addMinutes(settings.sleepAddMinutes)
        },
        playTarget = target,
        watchHasOutput = outputName != null,
        onPlayOn = { pickerOpen = true },
        onPrevChapter = { PlaybackManager.previousChapter() },
        onNextChapter = { PlaybackManager.nextChapter() },
        onBookmark = {
            val id = state.itemId
            val c = creds
            if (id == null || c == null) {
                false
            } else {
                withContext(Dispatchers.IO) {
                    BookmarkRepository(c).add(CompanionPodcasts.bookmarkKey(c, id, state.episodeId), state.positionMs / 1000.0, state.chapterTitle?.takeIf { it.isNotBlank() } ?: "Bookmark")
                } is AbsorbHttpClient.Result.Ok
            }
        },
        onChapters = onOpenChapters,
        onBookmarks = onOpenBookmarks,
        onDetails = onOpenDetails,
        onStop = { PlaybackManager.stop() },
    )
    Scaffold(
        timeText = {
            if (pagerState.currentPage == 0) {
                FaceClock(
                    icon = when {
                        target == PlayTarget.PHONE -> Icons.Rounded.Smartphone
                        outputName == null -> Icons.Rounded.HeadsetOff
                        else -> Icons.Rounded.Headphones
                    },
                    description = when {
                        target == PlayTarget.PHONE -> "Plays on the phone"
                        outputName == null -> "No headphones connected"
                        else -> "Plays on $outputName"
                    },
                    colors = colors,
                )
            }
        },
        positionIndicator = {
            if (volumeVisible && pagerState.currentPage == 0) {
                PositionIndicator(
                    value = { volume.toFloat() / maxVolume },
                    range = 0f..1f,
                    color = colors.accentSoft,
                )
            }
        },
    ) {
        VerticalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            if (page == 0) {
                HierarchicalFocusCoordinator(requiresFocus = { pagerState.currentPage == 0 }) {
                // Made here, inside the page that carries it, so the request
                // only fires once this page is on screen and attached.
                val focusRequester = rememberActiveFocusRequester()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onRotaryScrollEvent { event ->
                            rotaryAccum += event.verticalScrollPixels
                            val step = 48f
                            while (rotaryAccum >= step) {
                                adjustVolume(AudioManager.ADJUST_RAISE)
                                rotaryAccum -= step
                            }
                            while (rotaryAccum <= -step) {
                                adjustVolume(AudioManager.ADJUST_LOWER)
                                rotaryAccum += step
                            }
                            true
                        }
                        .focusRequester(focusRequester)
                        .focusable(),
                ) {
                    // Cover art as a dimmed full-bleed backdrop: the book's identity
                    // without taking space from the controls.
                    if (itemId != null && creds != null) {
                        BookCover(
                            itemId = itemId,
                            creds = creds,
                            modifier = Modifier.fillMaxSize().blur(10.dp),
                            cornerRadius = 0.dp,
                        )
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(playerScrim(colors.accent)),
                        )
                    }

                    PlayerRing(progress = progress, chapterProgress = chapterProgress, colors = colors, moreHint = faceRoom() == FaceRoom.FULL) {
                        val lines = timeLines(
                            positionMs = state.positionMs,
                            durationMs = state.durationMs,
                            chapterStartMs = state.chapterStartMs,
                            chapterEndMs = state.chapterEndMs,
                            timeScale = timeScale,
                        )
                        val status = when {
                            loaded && state.error != null -> state.error
                            blocked && keeping != null -> "Keeping ${(keeping.fraction * 100).roundToInt()}%"
                            blocked -> "Downloads only: keep this book to play it here"
                            target == PlayTarget.PHONE && !loaded -> "Plays on your phone"
                            loaded && state.needsAudioOutput -> "Connect Bluetooth headphones to listen"
                            loaded && !state.isReady -> "Loading…"
                            loaded && state.isBuffering -> "Buffering…"
                            loaded -> null
                            else -> "Loading…"
                        }
                        PlayerFaceContent(
                            itemId = itemId,
                            author = author,
                            title = title,
                            chapter = state.chapterTitle.takeIf { loaded },
                            bookTime = FaceTime(lines.first, progress),
                            chapterTime = lines.second?.let { FaceTime(it, chapterProgress ?: 0f) },
                            status = status,
                            statusIsError = loaded && (state.error != null || state.needsAudioOutput),
                            colors = colors,
                            isPlaying = loaded && state.isPlaying,
                            spinning = !blocked && target == PlayTarget.WATCH && (!loaded || (!state.isReady && !state.isPlaying)) &&
                                !(loaded && state.error != null),
                            skipBackSec = state.skipBackSec,
                            skipForwardSec = state.skipForwardSec,
                            skipEnabled = loaded,
                            onSkipBack = { PlaybackManager.seekBack() },
                            onSkipForward = { PlaybackManager.seekForward() },
                            onPlayPause = {
                                when {
                                    target == PlayTarget.PHONE -> playOnPhone()
                                    loaded -> PlaybackManager.playPause()
                                    // Play on a book that must be kept first starts keeping it.
                                    blocked -> sel?.let { s ->
                                        val c = creds ?: return@let
                                        if (keeping == null) scope.launch {
                                            com.barnabas.absorb.wear.download.BookDownloads.start(
                                                c,
                                                com.barnabas.absorb.wear.api.InProgressItem(
                                                    id = s.itemId,
                                                    media = com.barnabas.absorb.wear.api.InProgressItem.Media(
                                                        // An episode's "author" is its podcast.
                                                        metadata = if (s.episodeId != null) {
                                                            com.barnabas.absorb.wear.api.InProgressItem.Metadata(title = s.author)
                                                        } else {
                                                            com.barnabas.absorb.wear.api.InProgressItem.Metadata(title = s.title, authorName = s.author)
                                                        },
                                                    ),
                                                    recentEpisode = s.episodeId?.let {
                                                        com.barnabas.absorb.wear.api.InProgressItem.RecentEpisode(id = it, title = s.title)
                                                    },
                                                ),
                                            )
                                        }
                                    }
                                    else -> loadHere()
                                }
                            },
                        ) {
                            val timer = sleep
                            // The running timer, unless it is the face's own chip.
                            val timerChip = timer != null && faceAction != FaceAction.SLEEP
                            if (loaded && state.error != null) {
                                FaceChip(label = "Retry", icon = null, description = null, colors = colors, onClick = { PlaybackManager.retry(context) })
                            } else if (loaded && state.needsAudioOutput) {
                                FaceChip(label = "Output", icon = null, description = null, colors = colors, onClick = { AudioOutput.launchOutputSwitcher(context) })
                            } else {
                                FaceActionChip(
                                    action = faceAction,
                                    actions = actions,
                                    colors = colors,
                                    enabled = loaded,
                                    hasChapters = state.chapters.isNotEmpty(),
                                    iconOnly = timerChip,
                                )
                            }
                            if (timer != null && timerChip) {
                                FaceChip(
                                    label = if (timer.isChapter) "Chapter" else formatDuration(timer.remainingMs),
                                    icon = Icons.Rounded.Bedtime,
                                    description = "Sleep timer",
                                    colors = colors,
                                    onClick = actions.onSleepTap,
                                )
                            }
                        }
                    }
                }
                }
            } else {
                HierarchicalFocusCoordinator(requiresFocus = { pagerState.currentPage == 1 }) {
                    val chapterIndex = state.chapters.indexOfLast { state.positionMs / 1000.0 >= it.start }
                    PlayerMorePage(
                        colors = colors,
                        enabled = loaded,
                        chapterTitle = state.chapterTitle,
                        chapterIndex = chapterIndex,
                        chapterCount = state.chapters.size,
                        actions = actions,
                        faceAction = faceAction,
                        onSwapFace = { FaceActionStore.set(it) },
                    )
                }
            }
        }
    }

    PlayOnPicker(
        open = pickerOpen,
        onDismiss = { pickerOpen = false },
        target = target,
        outputName = outputName,
        onWatch = { if (!loaded) loadHere() },
        // Already listening here: the phone picks it up now.
        onPhone = { if (loaded && state.isPlaying) playOnPhone() },
    )
}

internal fun formatSpeed(speed: Float): String =
    if (speed % 1f == 0f) "${speed.toInt()}×" else "$speed×"

/**
 * The player's time lines, as the phone's cards show them: the book's
 * percent and how far in over its length, then the same for the chapter
 * when the chapter is known.
 */
internal fun timeLines(
    positionMs: Long,
    durationMs: Long,
    chapterStartMs: Long,
    chapterEndMs: Long,
    timeScale: Float,
): Pair<String, String?> {
    fun at(ms: Long) = formatDuration((ms.coerceAtLeast(0L) / timeScale).toLong())
    val percent = if (durationMs > 0) (positionMs * 100.0 / durationMs).roundToInt() else 0
    val book = "$percent% · ${at(positionMs)} / ${at(durationMs)}"
    val chapter = if (chapterEndMs > chapterStartMs) {
        "Chapter ${at(positionMs - chapterStartMs)} / ${at(chapterEndMs - chapterStartMs)}"
    } else {
        null
    }
    return book to chapter
}

internal fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
