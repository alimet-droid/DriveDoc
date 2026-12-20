package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.example.R
import com.example.data.cache.VideoScrubPreviewSession
import com.example.data.model.DriveSubtitle
import com.example.data.model.DriveVideo
import com.example.data.model.ThumbnailState
import com.example.ui.player.AttachedExternalSubtitle
import com.example.ui.player.EmbeddedTrackItem
import com.example.ui.player.QueueVideoRow
import com.example.ui.player.ScrubThumbnailPreviewCard
import com.example.ui.player.SubtitleSizeOption
import com.example.ui.player.SubtitleStyleOption
import com.example.ui.player.SubtitlesAndAudioSheetContent
import com.example.ui.player.VideoFilterConfig
import com.example.ui.player.VideoFilterEngine
import com.example.ui.player.VideoFiltersSheetContent
import com.example.ui.player.VideoShareSheetContent
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaAmberContainer
import com.example.ui.theme.CloudCyan
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ObsidianSurfaceHighest
import com.example.ui.util.FormatUtils
import com.example.ui.viewmodel.PlayerSessionState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

private enum class ActiveDragGesture {
    NONE,
    HORIZONTAL_SEEK,
    LEFT_BRIGHTNESS,
    RIGHT_VOLUME
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    session: PlayerSessionState,
    okHttpClient: OkHttpClient,
    thumbnailStates: Map<String, ThumbnailState>,
    savedPositions: Map<String, Long>,
    onCreateScrubSession: (DriveVideo) -> VideoScrubPreviewSession?,
    onLoadDriveSubtitles: suspend (DriveVideo) -> List<DriveSubtitle>,
    onOpenInExternalPlayer: (DriveVideo) -> Unit,
    onShareVideoStream: (DriveVideo) -> Unit,
    onShareDriveLink: (DriveVideo) -> Unit,
    onOpenCastSettings: () -> Unit,
    onRequestThumbnail: (DriveVideo) -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSaveProgress: (videoId: String, positionMs: Long, durationMs: Long) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val configuration = LocalConfiguration.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val currentVideo = session.currentVideo

    var isFullscreen by remember {
        mutableStateOf(configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
    }
    var controlsVisible by remember { mutableStateOf(true) }
    var isScreenLocked by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(currentVideo.durationMillis ?: 0L) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var videoAspectRatio by remember { mutableFloatStateOf(16f / 9f) }
    var playerErrorMessage by remember { mutableStateOf<String?>(null) }

    // Pro Video Filter & Enhancement state
    var filterConfig by remember { mutableStateOf(VideoFilterConfig()) }
    var showFiltersSheet by remember { mutableStateOf(false) }
    var showShareSheet by remember { mutableStateOf(false) }
    var showSubtitlesSheet by remember { mutableStateOf(false) }

    // Subtitle & Audio track state
    var embeddedSubtitles by remember { mutableStateOf<List<EmbeddedTrackItem>>(emptyList()) }
    var embeddedAudioTracks by remember { mutableStateOf<List<EmbeddedTrackItem>>(emptyList()) }
    var driveSubtitles by remember { mutableStateOf<List<DriveSubtitle>>(emptyList()) }
    var isLoadingDriveSubtitles by remember { mutableStateOf(false) }
    var attachedExternalSubtitle by remember(currentVideo.id) {
        mutableStateOf<AttachedExternalSubtitle?>(null)
    }
    var subtitlesDisabled by remember { mutableStateOf(false) }
    var subtitleSize by remember { mutableStateOf(SubtitleSizeOption.NORMAL) }
    var subtitleStyle by remember { mutableStateOf(SubtitleStyleOption.CLEAN_WHITE) }

    // Timeline slider scrubbing state
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    // Horizontal finger swipe-to-seek state
    var isSwipeScrubbing by remember { mutableStateOf(false) }
    var swipeTargetMs by remember { mutableLongStateOf(0L) }
    var swipeDeltaMs by remember { mutableLongStateOf(0L) }

    // Brightness / Volume gesture HUD
    var gestureHudLabel by remember { mutableStateOf<String?>(null) }
    var gestureHudIcon by remember { mutableStateOf<ImageVector?>(null) }

    // Live scrub thumbnail preview state
    var scrubPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isFetchingScrubFrame by remember { mutableStateOf(false) }

    var seekFeedbackText by remember { mutableStateOf<String?>(null) }
    var showSpeedMenu by remember { mutableStateOf(false) }

    val isActivelyScrubbing = isScrubbing || isSwipeScrubbing
    val activeScrubPositionMs = if (isSwipeScrubbing) swipeTargetMs else scrubPositionMs
    val latestScrubPositionMs by rememberUpdatedState(activeScrubPositionMs)

    // Keep view references for TextureView filtering + SubtitleView cues
    val textureViewHolder = remember { arrayOfNulls<TextureView>(1) }
    val subtitleViewHolder = remember { arrayOfNulls<SubtitleView>(1) }
    val aspectLayoutHolder = remember { arrayOfNulls<AspectRatioFrameLayout>(1) }

    // Keep one pre-warmed MediaMetadataRetriever session open per video for live scrub thumbnails
    val scrubPreviewSession = remember(currentVideo.id) {
        onCreateScrubSession(currentVideo)
    }
    DisposableEffect(currentVideo.id, scrubPreviewSession) {
        scrubPreviewBitmap = null
        onDispose {
            scrubPreviewSession?.release()
        }
    }

    // Pre-warm MediaMetadataRetriever once when video opens (no background loop competing with playback)
    LaunchedEffect(currentVideo.id, scrubPreviewSession) {
        scrubPreviewSession?.warmUp()
    }

    // Auto-discover Drive subtitles (.srt, .vtt, .ass) in the same folder
    LaunchedEffect(currentVideo.id) {
        driveSubtitles = emptyList()
        isLoadingDriveSubtitles = true
        driveSubtitles = onLoadDriveSubtitles(currentVideo)
        isLoadingDriveSubtitles = false
    }

    // Immediately show any cached nearby scrub frame in 0ms as finger glides across timeline
    LaunchedEffect(isActivelyScrubbing, activeScrubPositionMs, scrubPreviewSession) {
        if (isActivelyScrubbing) {
            scrubPreviewSession?.getNearestCachedFrame(activeScrubPositionMs)?.let { nearest ->
                scrubPreviewBitmap = nearest
            }
        }
    }

    // Conflated non-cancelling live frame fetcher: decodes 160x90 keyframe for the latest finger position
    LaunchedEffect(isActivelyScrubbing, currentVideo.id, scrubPreviewSession) {
        if (!isActivelyScrubbing) {
            isFetchingScrubFrame = false
            return@LaunchedEffect
        }
        val previewSession = scrubPreviewSession ?: return@LaunchedEffect
        var lastFetchedBucket = Long.MIN_VALUE

        while (isActive) {
            val targetMs = latestScrubPositionMs
            val bucketSpanMs = (durationMs / 44L).coerceIn(1_500L, 5_000L)
            val bucket = targetMs / bucketSpanMs

            if (previewSession.hasCloseCachedFrame(targetMs, bucketSpanMs / 2L)) {
                previewSession.getNearestCachedFrame(targetMs)?.let { cached ->
                    scrubPreviewBitmap = cached
                }
                lastFetchedBucket = bucket
                isFetchingScrubFrame = false
                delay(40L)
                continue
            }

            if (bucket != lastFetchedBucket) {
                isFetchingScrubFrame = true
                val frame = previewSession.getFrameAt(targetMs)
                if (frame != null && !frame.isRecycled) {
                    scrubPreviewBitmap = frame
                }
                lastFetchedBucket = bucket
                isFetchingScrubFrame = false
            } else {
                delay(45L)
            }
        }
    }

    // Build ExoPlayer with DefaultDataSource wrapping authenticated OkHttpDataSource
    // so HTTPS Drive video/subtitles AND local content:// subtitle files both work seamlessly!
    val exoPlayer = remember(context, okHttpClient) {
        val httpFactory = OkHttpDataSource.Factory(okHttpClient)
        val combinedFactory = DefaultDataSource.Factory(context, httpFactory)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(combinedFactory))
            .build()
            .apply {
                playWhenReady = true
            }
    }

    fun applyMediaItemWithOptionalSubtitle(
        video: DriveVideo,
        externalSub: AttachedExternalSubtitle?,
        seekToMs: Long,
        keepPlaying: Boolean
    ) {
        val itemBuilder = MediaItem.Builder()
            .setUri(video.streamUrl)
        if (externalSub != null) {
            val subConfig = MediaItem.SubtitleConfiguration.Builder(externalSub.uri)
                .setMimeType(externalSub.mimeType)
                .setLabel(externalSub.label)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            itemBuilder.setSubtitleConfigurations(listOf(subConfig))
        }
        exoPlayer.setMediaItem(itemBuilder.build(), seekToMs.coerceAtLeast(0L))
        exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = keepPlaying
    }

    // Zero-permission SAF picker for adding local .srt / .vtt / .ass subtitles
    val localSubtitlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { pickedUri: Uri? ->
        if (pickedUri != null) {
            val fileName = resolveDocumentDisplayName(context, pickedUri) ?: "Harici Altyazı.srt"
            val mimeType = inferSubtitleMimeType(fileName)
            val extSub = AttachedExternalSubtitle(
                label = fileName,
                uri = pickedUri,
                mimeType = mimeType,
                isFromDrive = false
            )
            val resumeAt = exoPlayer.currentPosition.coerceAtLeast(0L)
            val wasPlaying = exoPlayer.isPlaying || exoPlayer.playWhenReady
            attachedExternalSubtitle = extSub
            subtitlesDisabled = false
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .build()
            applyMediaItemWithOptionalSubtitle(currentVideo, extSub, resumeAt, wasPlaying)
            showSubtitlesSheet = false
        }
    }

    fun applyFullscreenMode(enableFullscreen: Boolean) {
        isFullscreen = enableFullscreen
        activity?.let { act ->
            val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
            if (enableFullscreen) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    BackHandler {
        when {
            showFiltersSheet -> showFiltersSheet = false
            showSubtitlesSheet -> showSubtitlesSheet = false
            showShareSheet -> showShareSheet = false
            isScreenLocked -> isScreenLocked = false
            isFullscreen -> applyFullscreenMode(false)
            else -> {
                onSaveProgress(currentVideo.id, exoPlayer.currentPosition, exoPlayer.duration)
                onClose()
            }
        }
    }

    // Load video whenever currentVideo changes
    LaunchedEffect(currentVideo.id) {
        playerErrorMessage = null
        isBuffering = true
        embeddedSubtitles = emptyList()
        embeddedAudioTracks = emptyList()
        val resumeMs = savedPositions[currentVideo.id] ?: 0L
        applyMediaItemWithOptionalSubtitle(
            video = currentVideo,
            externalSub = null,
            seekToMs = if (resumeMs > 3_000L) resumeMs else 0L,
            keepPlaying = true
        )
    }

    // Apply live GPU HD / color filter immediately to TextureView
    LaunchedEffect(filterConfig) {
        textureViewHolder[0]?.let { tv ->
            VideoFilterEngine.applyToView(tv, filterConfig)
        }
    }

    // Apply live subtitle size & style immediately to SubtitleView
    LaunchedEffect(subtitleSize, subtitleStyle) {
        subtitleViewHolder[0]?.let { sv ->
            applySubtitleAppearance(sv, subtitleSize, subtitleStyle)
        }
    }

    DisposableEffect(exoPlayer, currentVideo.id, session.hasNext) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    val d = exoPlayer.duration
                    if (d > 0L) durationMs = d
                    playerErrorMessage = null
                } else if (playbackState == Player.STATE_ENDED) {
                    onSaveProgress(currentVideo.id, exoPlayer.duration, exoPlayer.duration)
                    if (session.hasNext) {
                        onNext()
                    } else {
                        controlsVisible = true
                    }
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    val ratio = (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height
                    if (ratio.isFinite() && ratio > 0.1f) {
                        videoAspectRatio = ratio
                        aspectLayoutHolder[0]?.setAspectRatio(ratio)
                    }
                }
            }

            override fun onCues(cueGroup: CueGroup) {
                subtitleViewHolder[0]?.setCues(cueGroup.cues)
            }

            override fun onTracksChanged(tracks: Tracks) {
                embeddedSubtitles = extractTracks(tracks, C.TRACK_TYPE_TEXT, "Altyazı")
                embeddedAudioTracks = extractTracks(tracks, C.TRACK_TYPE_AUDIO, "Ses")
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playerErrorMessage = error.localizedMessage
                    ?: "Video akışı başlatılamadı. Bağlantınızı veya video biçimini kontrol edin."
                controlsVisible = true
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            onSaveProgress(currentVideo.id, exoPlayer.currentPosition, exoPlayer.duration)
            exoPlayer.removeListener(listener)
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                exoPlayer.pause()
                onSaveProgress(currentVideo.id, exoPlayer.currentPosition, exoPlayer.duration)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.release()
            activity?.let { act ->
                val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    LaunchedEffect(exoPlayer, currentVideo.id) {
        var tick = 0
        while (true) {
            if (!isActivelyScrubbing) {
                currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            }
            val d = exoPlayer.duration
            if (d > 0L) durationMs = d
            if (tick % 10 == 0 && exoPlayer.isPlaying && currentPositionMs > 3_000L) {
                onSaveProgress(currentVideo.id, currentPositionMs, durationMs)
            }
            tick++
            delay(500L)
        }
    }

    val anyOverlaySheetOpen = showFiltersSheet || showSubtitlesSheet || showShareSheet || showSpeedMenu
    LaunchedEffect(controlsVisible, isPlaying, isActivelyScrubbing, anyOverlaySheetOpen) {
        if (controlsVisible && isPlaying && !isActivelyScrubbing && !anyOverlaySheetOpen && playerErrorMessage == null) {
            delay(3_500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(seekFeedbackText) {
        if (seekFeedbackText != null) {
            delay(900L)
            seekFeedbackText = null
        }
    }

    LaunchedEffect(gestureHudLabel) {
        if (gestureHudLabel != null) {
            delay(950L)
            gestureHudLabel = null
            gestureHudIcon = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBase)
    ) {
        // Pro Cinema Viewport: TextureView (for live GPU HD filters) + SubtitleView + Multi-Gesture Handler
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isFullscreen) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .background(Color.Black)
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .aspectRatio(16f / 9f)
                    }
                )
                .background(Color.Black)
                .pointerInput(exoPlayer, durationMs, isScreenLocked) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            if (isScreenLocked) return@detectTapGestures
                            val third = size.width / 3f
                            when {
                                offset.x < third -> {
                                    val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                    exoPlayer.seekTo(target)
                                    currentPositionMs = target
                                    seekFeedbackText = "-10 sn"
                                }
                                offset.x > third * 2f -> {
                                    val maxPos = if (durationMs > 0L) durationMs else Long.MAX_VALUE
                                    val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxPos)
                                    exoPlayer.seekTo(target)
                                    currentPositionMs = target
                                    seekFeedbackText = "+10 sn"
                                }
                                else -> {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                }
                            }
                        }
                    )
                }
                .pointerInput(exoPlayer, durationMs, isScreenLocked) {
                    var activeGesture = ActiveDragGesture.NONE
                    var startX = 0f
                    var cumulativeX = 0f
                    var cumulativeY = 0f
                    var dragStartPosMs = 0L
                    var startBrightness = 0.5f
                    var startVolume = 0
                    val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

                    detectDragGestures(
                        onDragStart = { offset ->
                            if (isScreenLocked) {
                                activeGesture = ActiveDragGesture.NONE
                                return@detectDragGestures
                            }
                            activeGesture = ActiveDragGesture.NONE
                            startX = offset.x
                            cumulativeX = 0f
                            cumulativeY = 0f
                            dragStartPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                            startBrightness = activity?.window?.attributes?.screenBrightness
                                ?.takeIf { it in 0.01f..1f } ?: 0.5f
                            startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        },
                        onDrag = { change, dragAmount ->
                            if (isScreenLocked) return@detectDragGestures
                            cumulativeX += dragAmount.x
                            cumulativeY += dragAmount.y

                            if (activeGesture == ActiveDragGesture.NONE) {
                                val absX = abs(cumulativeX)
                                val absY = abs(cumulativeY)
                                if (absX > 18f || absY > 18f) {
                                    activeGesture = if (absX >= absY) {
                                        swipeTargetMs = dragStartPosMs
                                        swipeDeltaMs = 0L
                                        isSwipeScrubbing = true
                                        ActiveDragGesture.HORIZONTAL_SEEK
                                    } else if (startX < size.width * 0.45f) {
                                        ActiveDragGesture.LEFT_BRIGHTNESS
                                    } else {
                                        ActiveDragGesture.RIGHT_VOLUME
                                    }
                                }
                            }

                            when (activeGesture) {
                                ActiveDragGesture.HORIZONTAL_SEEK -> {
                                    change.consume()
                                    val widthPx = size.width.coerceAtLeast(1)
                                    val maxDuration = if (durationMs > 0L) durationMs else exoPlayer.duration.coerceAtLeast(60_000L)
                                    val fullSwipeSpanMs = (maxDuration * 0.35).toLong().coerceIn(30_000L, 120_000L)
                                    val delta = ((cumulativeX / widthPx) * fullSwipeSpanMs).toLong()
                                    val nextTarget = (dragStartPosMs + delta).coerceIn(0L, maxDuration)
                                    swipeTargetMs = nextTarget
                                    swipeDeltaMs = nextTarget - dragStartPosMs
                                }
                                ActiveDragGesture.LEFT_BRIGHTNESS -> {
                                    change.consume()
                                    val heightPx = size.height.coerceAtLeast(1)
                                    val deltaNorm = -cumulativeY / (heightPx * 0.85f)
                                    val newBrightness = (startBrightness + deltaNorm).coerceIn(0.05f, 1.0f)
                                    activity?.window?.let { win ->
                                        val lp = win.attributes
                                        lp.screenBrightness = newBrightness
                                        win.attributes = lp
                                    }
                                    gestureHudIcon = Icons.Rounded.Brightness6
                                    gestureHudLabel = context.getString(
                                        R.string.player_brightness_hud_fmt,
                                        (newBrightness * 100f).roundToInt()
                                    )
                                }
                                ActiveDragGesture.RIGHT_VOLUME -> {
                                    change.consume()
                                    val heightPx = size.height.coerceAtLeast(1)
                                    val deltaSteps = (-cumulativeY / (heightPx * 0.75f)) * maxVolume
                                    val newVol = (startVolume + deltaSteps).roundToInt().coerceIn(0, maxVolume)
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
                                    gestureHudIcon = Icons.Rounded.VolumeUp
                                    gestureHudLabel = context.getString(
                                        R.string.player_volume_hud_fmt,
                                        ((newVol.toFloat() / maxVolume.toFloat()) * 100f).roundToInt()
                                    )
                                }
                                ActiveDragGesture.NONE -> Unit
                            }
                        },
                        onDragEnd = {
                            if (activeGesture == ActiveDragGesture.HORIZONTAL_SEEK && isSwipeScrubbing) {
                                exoPlayer.seekTo(swipeTargetMs)
                                currentPositionMs = swipeTargetMs
                            }
                            isSwipeScrubbing = false
                            activeGesture = ActiveDragGesture.NONE
                        },
                        onDragCancel = {
                            isSwipeScrubbing = false
                            activeGesture = ActiveDragGesture.NONE
                        }
                    )
                }
        ) {
            // Pure Kotlin GPU-filterable TextureView + AspectRatioFrameLayout + SubtitleView
            AndroidView(
                factory = { ctx ->
                    val root = FrameLayout(ctx).apply {
                        keepScreenOn = true
                        setBackgroundColor(AndroidColor.BLACK)
                    }
                    val aspectFrame = AspectRatioFrameLayout(ctx).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            Gravity.CENTER
                        )
                        this.resizeMode = resizeMode
                        setAspectRatio(videoAspectRatio)
                    }
                    val textureView = TextureView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                    aspectFrame.addView(textureView)
                    exoPlayer.setVideoTextureView(textureView)
                    VideoFilterEngine.applyToView(textureView, filterConfig)

                    val subView = SubtitleView(ctx).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        applySubtitleAppearance(this, subtitleSize, subtitleStyle)
                    }

                    root.addView(aspectFrame)
                    root.addView(subView)

                    aspectLayoutHolder[0] = aspectFrame
                    textureViewHolder[0] = textureView
                    subtitleViewHolder[0] = subView
                    root
                },
                update = {
                    aspectLayoutHolder[0]?.let { frame ->
                        frame.resizeMode = resizeMode
                        frame.setAspectRatio(videoAspectRatio)
                    }
                    textureViewHolder[0]?.let { tv ->
                        VideoFilterEngine.applyToView(tv, filterConfig)
                    }
                    subtitleViewHolder[0]?.let { sv ->
                        applySubtitleAppearance(sv, subtitleSize, subtitleStyle)
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("exo_player_surface")
            )

            // Brightness / Volume vertical gesture pill
            androidx.compose.animation.AnimatedVisibility(
                visible = gestureHudLabel != null && !isActivelyScrubbing,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xCC0B0D12),
                    border = BorderStroke(1.dp, CloudCyan.copy(alpha = 0.7f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        gestureHudIcon?.let { ic ->
                            Icon(
                                imageVector = ic,
                                contentDescription = null,
                                tint = CloudCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = gestureHudLabel.orEmpty(),
                            style = MaterialTheme.typography.titleSmall,
                            color = BoneWhite
                        )
                    }
                }
            }

            // Double-tap seek indicator
            androidx.compose.animation.AnimatedVisibility(
                visible = seekFeedbackText != null && !isActivelyScrubbing && gestureHudLabel == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xCC0B0D12),
                    border = BorderStroke(1.dp, CinemaAmber)
                ) {
                    Text(
                        text = seekFeedbackText.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        color = CinemaAmber,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                    )
                }
            }

            // Buffering indicator
            if (isBuffering && playerErrorMessage == null && !isActivelyScrubbing) {
                CircularProgressIndicator(
                    color = CinemaAmber,
                    strokeWidth = 3.dp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Error overlay inside viewport
            if (playerErrorMessage != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xDD0B0D12))
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = stringResource(R.string.player_error_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = playerErrorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    playerErrorMessage = null
                                    isBuffering = true
                                    exoPlayer.prepare()
                                    exoPlayer.play()
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("player_retry_button")
                            ) {
                                Text(stringResource(R.string.action_retry))
                            }
                            Button(
                                onClick = {
                                    exoPlayer.pause()
                                    onOpenInExternalPlayer(currentVideo)
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("player_error_external_button")
                            ) {
                                Text("Yerleşik Oynatıcı")
                            }
                        }
                    }
                }
            }

            // Screen Lock unlock pill
            androidx.compose.animation.AnimatedVisibility(
                visible = isScreenLocked && controlsVisible && playerErrorMessage == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 24.dp)
            ) {
                Surface(
                    onClick = { isScreenLocked = false },
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xDD0B0D12),
                    border = BorderStroke(1.dp, CinemaAmber),
                    modifier = Modifier.testTag("player_unlock_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = stringResource(R.string.player_unlock_screen),
                            tint = CinemaAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.player_locked_hint),
                            style = MaterialTheme.typography.labelMedium,
                            color = BoneWhite
                        )
                    }
                }
            }

            // Midnight Cinema Pro Controls HUD
            androidx.compose.animation.AnimatedVisibility(
                visible = !isScreenLocked && (controlsVisible || isSwipeScrubbing) && playerErrorMessage == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    if (isSwipeScrubbing && !controlsVisible) Color.Transparent else Color(0xCC0B0D12),
                                    Color(0x220B0D12),
                                    Color(0xDD0B0D12)
                                )
                            )
                        )
                ) {
                    // Top HUD bar
                    if (controlsVisible && !isSwipeScrubbing) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    if (isFullscreen) {
                                        applyFullscreenMode(false)
                                    } else {
                                        onSaveProgress(
                                            currentVideo.id,
                                            exoPlayer.currentPosition,
                                            exoPlayer.duration
                                        )
                                        onClose()
                                    }
                                },
                                modifier = Modifier.testTag("player_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.action_back),
                                    tint = Color.White
                                )
                            }

                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = currentVideo.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                filterConfig.activeBadge?.let { badge ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = CinemaAmber.copy(alpha = 0.24f),
                                        border = BorderStroke(0.75.dp, CinemaAmber)
                                    ) {
                                        Text(
                                            text = badge,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                            color = CinemaAmber,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }

                            // HD & Video Filters
                            IconButton(
                                onClick = { showFiltersSheet = true },
                                modifier = Modifier.testTag("player_filters_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Hd,
                                    contentDescription = stringResource(R.string.player_filters_action),
                                    tint = if (!filterConfig.isIdentity) CinemaAmber else Color.White
                                )
                            }

                            // Subtitles & Audio Tracks
                            val hasActiveSub = !subtitlesDisabled && (
                                attachedExternalSubtitle != null || embeddedSubtitles.any { it.isSelected }
                            )
                            IconButton(
                                onClick = { showSubtitlesSheet = true },
                                modifier = Modifier.testTag("player_subtitles_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Subtitles,
                                    contentDescription = stringResource(R.string.player_subtitles_action),
                                    tint = if (hasActiveSub) CinemaAmber else Color.White
                                )
                            }

                            // Share / Cast / Broadcast button
                            IconButton(
                                onClick = { showShareSheet = true },
                                modifier = Modifier.testTag("player_share_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = stringResource(R.string.player_share_action),
                                    tint = CloudCyan
                                )
                            }

                            // Speed Selector
                            Box {
                                IconButton(
                                    onClick = { showSpeedMenu = true },
                                    modifier = Modifier.testTag("player_speed_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Speed,
                                        contentDescription = stringResource(R.string.player_speed),
                                        tint = if (playbackSpeed != 1.0f) CinemaAmber else Color.White
                                    )
                                }
                                DropdownMenu(
                                    expanded = showSpeedMenu,
                                    onDismissRequest = { showSpeedMenu = false },
                                    containerColor = ObsidianSurfaceElevated
                                ) {
                                    PLAYBACK_SPEEDS.forEach { speed ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "${speed}x",
                                                    color = if (speed == playbackSpeed) CinemaAmber else Color.White
                                                )
                                            },
                                            onClick = {
                                                playbackSpeed = speed
                                                exoPlayer.playbackParameters = PlaybackParameters(speed)
                                                showSpeedMenu = false
                                            }
                                        )
                                    }
                                }
                            }

                            // Fullscreen Toggle
                            IconButton(
                                onClick = { applyFullscreenMode(!isFullscreen) },
                                modifier = Modifier.testTag("player_fullscreen_button")
                            ) {
                                Icon(
                                    imageVector = if (isFullscreen) {
                                        Icons.Rounded.FullscreenExit
                                    } else {
                                        Icons.Rounded.Fullscreen
                                    },
                                    contentDescription = stringResource(
                                        if (isFullscreen) R.string.player_exit_fullscreen else R.string.player_fullscreen
                                    ),
                                    tint = Color.White
                                )
                            }
                        }

                        // Center Transport Controls
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    onSaveProgress(currentVideo.id, exoPlayer.currentPosition, exoPlayer.duration)
                                    onPrevious()
                                },
                                enabled = session.hasPrevious,
                                modifier = Modifier.testTag("player_prev_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipPrevious,
                                    contentDescription = stringResource(R.string.player_previous),
                                    tint = if (session.hasPrevious) Color.White else Color.White.copy(alpha = 0.3f),
                                    modifier = Modifier.size(30.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                    exoPlayer.seekTo(target)
                                    currentPositionMs = target
                                },
                                modifier = Modifier.testTag("player_rewind_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Replay10,
                                    contentDescription = stringResource(R.string.player_rewind_10),
                                    tint = Color.White,
                                    modifier = Modifier.size(32.dp)
                                )
                            }

                            Surface(
                                shape = CircleShape,
                                color = CinemaAmber,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        if (exoPlayer.isPlaying) {
                                            exoPlayer.pause()
                                        } else {
                                            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                                exoPlayer.seekTo(0L)
                                            }
                                            exoPlayer.play()
                                        }
                                    }
                                    .testTag("player_play_pause_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = stringResource(
                                            if (isPlaying) R.string.player_pause else R.string.player_play
                                        ),
                                        tint = ObsidianBase,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    val maxPos = if (durationMs > 0L) durationMs else Long.MAX_VALUE
                                    val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxPos)
                                    exoPlayer.seekTo(target)
                                    currentPositionMs = target
                                },
                                modifier = Modifier.testTag("player_forward_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Forward10,
                                    contentDescription = stringResource(R.string.player_forward_10),
                                    tint = Color.White,
                                    modifier = Modifier.size(32.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    onSaveProgress(currentVideo.id, exoPlayer.currentPosition, exoPlayer.duration)
                                    onNext()
                                },
                                enabled = session.hasNext,
                                modifier = Modifier.testTag("player_next_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipNext,
                                    contentDescription = stringResource(R.string.player_next),
                                    tint = if (session.hasNext) Color.White else Color.White.copy(alpha = 0.3f),
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                    }

                    // Bottom Scrubber Bar + Quick Utility Controls (Lock, Aspect Ratio, External Player)
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        val sliderMax = durationMs.coerceAtLeast(1L).toFloat()
                        val displayPos = if (isActivelyScrubbing) activeScrubPositionMs else currentPositionMs
                        val clampedSliderVal = displayPos.coerceIn(0L, durationMs.coerceAtLeast(1L)).toFloat()
                        val progressFraction = (clampedSliderVal / sliderMax).coerceIn(0f, 1f)
                        Slider(
                            value = clampedSliderVal,
                            onValueChange = { newVal ->
                                isScrubbing = true
                                scrubPositionMs = newVal.toLong()
                            },
                            onValueChangeFinished = {
                                exoPlayer.seekTo(scrubPositionMs)
                                currentPositionMs = scrubPositionMs
                                isScrubbing = false
                            },
                            valueRange = 0f..sliderMax,
                            thumb = {
                                val thumbSize = if (isActivelyScrubbing) 14.dp else 11.dp
                                Box(
                                    modifier = Modifier
                                        .size(thumbSize)
                                        .clip(CircleShape)
                                        .background(CinemaAmber)
                                )
                            },
                            track = {
                                val trackHeight = if (isActivelyScrubbing) 4.dp else 2.5.dp
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(trackHeight)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Color.White.copy(alpha = 0.28f))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(progressFraction)
                                            .height(trackHeight)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(CinemaAmber)
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("player_seek_slider")
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${FormatUtils.formatDuration(displayPos).ifEmpty { "00:00" }} / ${FormatUtils.formatDuration(durationMs).ifEmpty { "--:--" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isActivelyScrubbing) CinemaAmber else Color.White.copy(alpha = 0.88f)
                                )
                            }

                            if (!isSwipeScrubbing) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { isScreenLocked = true },
                                        modifier = Modifier.testTag("player_lock_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = stringResource(R.string.player_lock_screen),
                                            tint = Color.White.copy(alpha = 0.88f),
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            resizeMode = when (resizeMode) {
                                                AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                            }
                                        },
                                        modifier = Modifier.testTag("player_resize_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AspectRatio,
                                            contentDescription = stringResource(R.string.player_resize_mode),
                                            tint = Color.White.copy(alpha = 0.88f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            exoPlayer.pause()
                                            onSaveProgress(
                                                currentVideo.id,
                                                exoPlayer.currentPosition,
                                                exoPlayer.duration
                                            )
                                            onOpenInExternalPlayer(currentVideo)
                                        },
                                        modifier = Modifier.testTag("player_external_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = stringResource(R.string.player_open_external),
                                            tint = CloudCyan,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Live Updating Bottom Thumbnail Scrub Preview (horizontal swipe OR timeline slider drag)
            androidx.compose.animation.AnimatedVisibility(
                visible = isActivelyScrubbing && playerErrorMessage == null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 72.dp)
            ) {
                val cachedFallbackPath = (thumbnailStates[currentVideo.id] as? ThumbnailState.Ready)
                    ?.localFilePath
                ScrubThumbnailPreviewCard(
                    previewBitmap = scrubPreviewBitmap,
                    fallbackThumbPath = cachedFallbackPath,
                    isLoadingFrame = isFetchingScrubFrame,
                    targetPositionMs = activeScrubPositionMs,
                    durationMs = durationMs,
                    deltaMs = if (isSwipeScrubbing) swipeDeltaMs else null
                )
            }
        }

        // Portrait Mode Details, Pro Action Strip & Folder Video Queue
        if (!isFullscreen) {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 14.dp,
                    bottom = 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = currentVideo.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = ObsidianSurfaceHighest
                            ) {
                                Text(
                                    text = currentVideo.formatLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CloudCyan,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            currentVideo.resolutionLabel?.let { res ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = CinemaAmberContainer
                                ) {
                                    Text(
                                        text = res,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CinemaAmber,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            val sizeText = FormatUtils.formatFileSize(currentVideo.sizeBytes)
                            if (sizeText.isNotEmpty()) {
                                Text(
                                    text = sizeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val dateText = FormatUtils.formatShortDate(currentVideo.modifiedTime)
                            if (dateText.isNotEmpty()) {
                                Text(
                                    text = "• $dateText",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Pro quick action strip (HD Filters, Subtitles, Share/Cast, External Player)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ProActionPill(
                                label = filterConfig.activeBadge?.let { "Filtre: $it" } ?: "HD Filtre",
                                icon = Icons.Rounded.Tune,
                                active = !filterConfig.isIdentity,
                                onClick = { showFiltersSheet = true },
                                testTag = "portrait_filters_pill"
                            )
                            ProActionPill(
                                label = "Altyazı",
                                icon = Icons.Rounded.Subtitles,
                                active = !subtitlesDisabled && (
                                    attachedExternalSubtitle != null || embeddedSubtitles.any { it.isSelected }
                                ),
                                onClick = { showSubtitlesSheet = true },
                                testTag = "portrait_subtitles_pill"
                            )
                            ProActionPill(
                                label = "Paylaş / Yayınla",
                                icon = Icons.Rounded.Share,
                                active = false,
                                onClick = { showShareSheet = true },
                                testTag = "portrait_share_pill"
                            )
                            ProActionPill(
                                label = "Harici Oynatıcı",
                                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                                active = false,
                                onClick = {
                                    exoPlayer.pause()
                                    onSaveProgress(
                                        currentVideo.id,
                                        exoPlayer.currentPosition,
                                        exoPlayer.duration
                                    )
                                    onOpenInExternalPlayer(currentVideo)
                                },
                                testTag = "portrait_external_pill"
                            )
                        }
                    }
                }

                if (session.queue.size > 1) {
                    item {
                        Spacer(modifier = Modifier.height(2.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.player_up_next),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    itemsIndexed(
                        items = session.queue,
                        key = { _, item -> "queue_${item.id}" }
                    ) { index, item ->
                        val isSelected = index == session.currentIndex
                        QueueVideoRow(
                            video = item,
                            isCurrent = isSelected,
                            thumbnailState = thumbnailStates[item.id] ?: ThumbnailState.Idle,
                            resumePositionMs = savedPositions[item.id] ?: 0L,
                            onRequestThumbnail = onRequestThumbnail,
                            onClick = {
                                if (!isSelected) {
                                    onSaveProgress(
                                        currentVideo.id,
                                        exoPlayer.currentPosition,
                                        exoPlayer.duration
                                    )
                                    onSelectQueueIndex(index)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    // HD & Video Filters Bottom Sheet
    if (showFiltersSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showFiltersSheet = false },
            sheetState = sheetState,
            containerColor = ObsidianSurface,
            contentColor = BoneWhite
        ) {
            VideoFiltersSheetContent(
                config = filterConfig,
                onUpdateConfig = { filterConfig = it },
                onReset = { filterConfig = VideoFilterConfig() }
            )
        }
    }

    // Subtitles & Audio Tracks Bottom Sheet
    if (showSubtitlesSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSubtitlesSheet = false },
            sheetState = sheetState,
            containerColor = ObsidianSurface,
            contentColor = BoneWhite
        ) {
            SubtitlesAndAudioSheetContent(
                embeddedSubtitles = embeddedSubtitles,
                driveSubtitles = driveSubtitles,
                isLoadingDriveSubtitles = isLoadingDriveSubtitles,
                attachedExternal = attachedExternalSubtitle,
                subtitlesDisabled = subtitlesDisabled,
                subtitleSize = subtitleSize,
                subtitleStyle = subtitleStyle,
                embeddedAudioTracks = embeddedAudioTracks,
                onDisableSubtitles = {
                    subtitlesDisabled = true
                    attachedExternalSubtitle = null
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                    subtitleViewHolder[0]?.setCues(emptyList())
                },
                onSelectEmbeddedSubtitle = { track ->
                    subtitlesDisabled = false
                    if (attachedExternalSubtitle != null) {
                        val resumeAt = exoPlayer.currentPosition.coerceAtLeast(0L)
                        val wasPlaying = exoPlayer.isPlaying || exoPlayer.playWhenReady
                        attachedExternalSubtitle = null
                        applyMediaItemWithOptionalSubtitle(currentVideo, null, resumeAt, wasPlaying)
                    }
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setOverrideForType(
                            TrackSelectionOverride(track.trackGroup, listOf(track.trackIndex))
                        )
                        .build()
                    showSubtitlesSheet = false
                },
                onSelectDriveSubtitle = { driveSub ->
                    val extSub = AttachedExternalSubtitle(
                        label = driveSub.name,
                        uri = Uri.parse(driveSub.mediaUrl),
                        mimeType = driveSub.subtitleMimeType,
                        isFromDrive = true
                    )
                    val resumeAt = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val wasPlaying = exoPlayer.isPlaying || exoPlayer.playWhenReady
                    attachedExternalSubtitle = extSub
                    subtitlesDisabled = false
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .build()
                    applyMediaItemWithOptionalSubtitle(currentVideo, extSub, resumeAt, wasPlaying)
                    showSubtitlesSheet = false
                },
                onPickLocalSubtitleFile = {
                    localSubtitlePicker.launch(arrayOf("*/*"))
                },
                onUpdateSubtitleSize = { subtitleSize = it },
                onUpdateSubtitleStyle = { subtitleStyle = it },
                onSelectAudioTrack = { audioTrack ->
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setOverrideForType(
                            TrackSelectionOverride(audioTrack.trackGroup, listOf(audioTrack.trackIndex))
                        )
                        .build()
                    showSubtitlesSheet = false
                }
            )
        }
    }

    // Share / Broadcast / Cast Bottom Sheet
    if (showShareSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showShareSheet = false },
            sheetState = sheetState,
            containerColor = ObsidianSurface,
            contentColor = BoneWhite
        ) {
            VideoShareSheetContent(
                video = currentVideo,
                onShareDriveLink = {
                    showShareSheet = false
                    onShareDriveLink(currentVideo)
                },
                onShareStreamToApp = {
                    showShareSheet = false
                    exoPlayer.pause()
                    onSaveProgress(currentVideo.id, exoPlayer.currentPosition, exoPlayer.duration)
                    onShareVideoStream(currentVideo)
                },
                onOpenExternalCastPlayer = {
                    showShareSheet = false
                    exoPlayer.pause()
                    onSaveProgress(currentVideo.id, exoPlayer.currentPosition, exoPlayer.duration)
                    onOpenInExternalPlayer(currentVideo)
                },
                onOpenDeviceCastSettings = {
                    showShareSheet = false
                    onOpenCastSettings()
                }
            )
        }
    }
}

@Composable
private fun ProActionPill(
    label: String,
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (active) CinemaAmberContainer else ObsidianSurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (active) CinemaAmber else ObsidianOutline
        ),
        modifier = Modifier
            .height(48.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) CinemaAmber else BoneWhite,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) CinemaAmber else BoneWhite
            )
        }
    }
}

@OptIn(UnstableApi::class)
private fun applySubtitleAppearance(
    subtitleView: SubtitleView,
    size: SubtitleSizeOption,
    style: SubtitleStyleOption
) {
    subtitleView.setFractionalTextSize(size.fractionalSize)
    val captionStyle = when (style) {
        SubtitleStyleOption.CLEAN_WHITE -> CaptionStyleCompat(
            AndroidColor.WHITE,
            AndroidColor.TRANSPARENT,
            AndroidColor.TRANSPARENT,
            CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
            AndroidColor.BLACK,
            null
        )
        SubtitleStyleOption.CINEMA_YELLOW -> CaptionStyleCompat(
            AndroidColor.parseColor("#FFD166"),
            AndroidColor.TRANSPARENT,
            AndroidColor.TRANSPARENT,
            CaptionStyleCompat.EDGE_TYPE_OUTLINE,
            AndroidColor.BLACK,
            null
        )
        SubtitleStyleOption.DARK_BOX -> CaptionStyleCompat(
            AndroidColor.WHITE,
            AndroidColor.parseColor("#B80B0D12"),
            AndroidColor.TRANSPARENT,
            CaptionStyleCompat.EDGE_TYPE_NONE,
            AndroidColor.BLACK,
            null
        )
    }
    subtitleView.setStyle(captionStyle)
}

@OptIn(UnstableApi::class)
private fun extractTracks(
    tracks: Tracks,
    trackType: Int,
    fallbackPrefix: String
): List<EmbeddedTrackItem> {
    val result = mutableListOf<EmbeddedTrackItem>()
    var counter = 1
    tracks.groups.forEachIndexed { groupIdx, group ->
        if (group.type == trackType) {
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val format = group.getTrackFormat(i)
                val langDisplay = format.language
                    ?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED }
                    ?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale("tr")).replaceFirstChar { c -> c.uppercase() } }
                val label = when {
                    !format.label.isNullOrBlank() && !langDisplay.isNullOrBlank() ->
                        "${format.label} ($langDisplay)"
                    !format.label.isNullOrBlank() -> format.label!!
                    !langDisplay.isNullOrBlank() -> "$langDisplay #$counter"
                    else -> "$fallbackPrefix #$counter"
                }
                result.add(
                    EmbeddedTrackItem(
                        id = "${groupIdx}_$i",
                        label = label,
                        trackGroup = group.mediaTrackGroup,
                        trackIndex = i,
                        isSelected = group.isTrackSelected(i)
                    )
                )
                counter++
            }
        }
    }
    return result
}

private fun resolveDocumentDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
}

private fun inferSubtitleMimeType(fileName: String): String {
    return when (fileName.substringAfterLast('.', "").lowercase()) {
        "vtt" -> "text/vtt"
        "ass", "ssa" -> "text/x-ssa"
        "ttml", "xml", "dfxp" -> "application/ttml+xml"
        else -> "application/x-subrip"
    }
}
