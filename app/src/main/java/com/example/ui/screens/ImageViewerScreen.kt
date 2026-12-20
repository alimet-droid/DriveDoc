package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.cache.SlideshowPlan
import com.example.data.model.DriveImage
import com.example.data.model.ThumbnailState
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.MistGray
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.util.FormatUtils
import com.example.ui.viewmodel.ImageViewerSessionState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageViewerScreen(
    session: ImageViewerSessionState,
    okHttpClient: OkHttpClient,
    thumbnailStates: Map<String, ThumbnailState>,
    slideshowPlan: SlideshowPlan,
    onUpdateSlideshowPlan: (SlideshowPlan) -> Unit,
    onSelectIndex: (Int) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val images = session.images

    val authImageLoader = remember(context, okHttpClient) {
        ImageLoader.Builder(context)
            .okHttpClient(okHttpClient)
            .crossfade(true)
            .build()
    }

    val pagerState = rememberPagerState(
        initialPage = session.currentIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0)),
        pageCount = { images.size }
    )

    var hudVisible by remember { mutableStateOf(true) }
    var currentPageZoomed by remember { mutableStateOf(false) }
    var isSlideshowRunning by remember { mutableStateOf(false) }
    var showSlideshowPlanSheet by remember { mutableStateOf(false) }
    val slideProgress = remember { Animatable(0f) }
    val visitedShuffleIndices = remember { mutableStateListOf<Int>() }

    BackHandler {
        when {
            showSlideshowPlanSheet -> showSlideshowPlanSheet = false
            isSlideshowRunning -> {
                isSlideshowRunning = false
                hudVisible = true
            }
            else -> onClose()
        }
    }

    val view = LocalView.current

    // Keep screen awake & hide system status/navigation bars during active slideshow
    DisposableEffect(isSlideshowRunning, showSlideshowPlanSheet) {
        val window = context.findHostActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val hideSystemBars = isSlideshowRunning && !showSlideshowPlanSheet
        if (isSlideshowRunning) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        if (hideSystemBars) {
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Sync settled pager swipes back to ViewModel session index (never interrupts mid-scroll)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                currentPageZoomed = false
                if (page in images.indices) {
                    onSelectIndex(page)
                }
            }
    }

    // Ensure pager never remains half-scrolled if slideshow is paused mid-transition
    LaunchedEffect(isSlideshowRunning, showSlideshowPlanSheet) {
        if ((!isSlideshowRunning || showSlideshowPlanSheet) &&
            !pagerState.isScrollInProgress &&
            abs(pagerState.currentPageOffsetFraction) > 0.001f
        ) {
            pagerState.animateScrollToPage(
                page = pagerState.currentPage,
                pageOffsetFraction = 0f
            )
        }
    }

    // Auto-hide HUD shortly after slideshow starts
    LaunchedEffect(isSlideshowRunning, hudVisible, showSlideshowPlanSheet) {
        if (isSlideshowRunning && hudVisible && !showSlideshowPlanSheet) {
            delay(1_800L)
            hudVisible = false
        }
    }

    // Slideshow timer + smooth page progression.
    // Intentionally NOT keyed on currentPage/settledPage so animateScrollToPage can never cancel itself mid-flight.
    LaunchedEffect(
        isSlideshowRunning,
        slideshowPlan,
        showSlideshowPlanSheet,
        currentPageZoomed,
        images.size
    ) {
        if (!isSlideshowRunning || images.size <= 1 || showSlideshowPlanSheet || currentPageZoomed) {
            slideProgress.snapTo(0f)
            return@LaunchedEffect
        }

        while (isActive) {
            // Wait for any active swipe/animation to settle cleanly
            if (pagerState.isScrollInProgress) {
                snapshotFlow { pagerState.isScrollInProgress }.first { !it }
            }

            // Snap cleanly if pager was somehow left with a fractional offset
            if (abs(pagerState.currentPageOffsetFraction) > 0.001f) {
                pagerState.animateScrollToPage(
                    page = pagerState.currentPage,
                    pageOffsetFraction = 0f
                )
            }

            val current = pagerState.settledPage
            if (current !in visitedShuffleIndices) {
                visitedShuffleIndices.add(current)
            }

            slideProgress.snapTo(0f)
            val totalMs = slideshowPlan.intervalSeconds * 1000L
            val stepMs = 50L
            var elapsed = 0L
            var interruptedByUserSwipe = false

            while (isActive && elapsed < totalMs) {
                delay(stepMs)
                if (pagerState.isScrollInProgress || pagerState.settledPage != current) {
                    interruptedByUserSwipe = true
                    break
                }
                elapsed += stepMs
                slideProgress.snapTo((elapsed.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f))
            }

            if (interruptedByUserSwipe) {
                slideProgress.snapTo(0f)
                continue
            }

            val nextPage = if (slideshowPlan.shuffle) {
                val remaining = images.indices.filter { it !in visitedShuffleIndices }
                if (remaining.isNotEmpty()) {
                    remaining.random()
                } else if (slideshowPlan.loop) {
                    visitedShuffleIndices.clear()
                    visitedShuffleIndices.add(current)
                    images.indices.filter { it != current }.randomOrNull() ?: current
                } else {
                    null
                }
            } else {
                val candidate = current + 1
                when {
                    candidate < images.size -> candidate
                    slideshowPlan.loop -> 0
                    else -> null
                }
            }

            if (nextPage == null) {
                isSlideshowRunning = false
                hudVisible = true
                slideProgress.snapTo(0f)
                break
            } else {
                slideProgress.snapTo(0f)
                pagerState.animateScrollToPage(
                    page = nextPage,
                    pageOffsetFraction = 0f,
                    animationSpec = tween(durationMillis = 480)
                )
            }
        }
    }

    val activeIndex = pagerState.currentPage.coerceIn(0, (images.size - 1).coerceAtLeast(0))
    val currentImage = images[activeIndex]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            userScrollEnabled = !currentPageZoomed,
            key = { page -> images[page].id },
            modifier = Modifier
                .fillMaxSize()
                .testTag("photo_pager")
        ) { page ->
            val pageImage = images[page]
            val isCurrentPage = page == pagerState.settledPage
            val kenBurnsScale = if (
                isSlideshowRunning &&
                slideshowPlan.smoothMotion &&
                isCurrentPage &&
                !pagerState.isScrollInProgress
            ) {
                1f + (slideProgress.value * 0.08f)
            } else {
                1f
            }

            ZoomablePhotoPage(
                image = pageImage,
                authImageLoader = authImageLoader,
                cachedThumbnail = thumbnailStates[pageImage.id] as? ThumbnailState.Ready,
                isCurrentPage = isCurrentPage,
                kenBurnsScale = kenBurnsScale,
                onTap = { hudVisible = !hudVisible },
                onZoomChanged = { zoomed ->
                    if (isCurrentPage) {
                        currentPageZoomed = zoomed
                    }
                }
            )
        }

        // Top HUD
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xDD0B0D12), Color.Transparent)
                        )
                    )
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        isSlideshowRunning = false
                        onClose()
                    },
                    modifier = Modifier.testTag("photo_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = Color.White
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentImage.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildList {
                        add("${activeIndex + 1} / ${images.size}")
                        currentImage.dimensionsLabel?.let { add(it) }
                        val sz = FormatUtils.formatFileSize(currentImage.sizeBytes)
                        if (sz.isNotEmpty()) add(sz)
                    }.joinToString(" • ")
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                }

                if (images.size > 1) {
                    IconButton(
                        onClick = {
                            if (isSlideshowRunning) {
                                isSlideshowRunning = false
                                hudVisible = true
                            } else {
                                visitedShuffleIndices.clear()
                                isSlideshowRunning = true
                                hudVisible = false
                            }
                        },
                        modifier = Modifier.testTag("photo_slideshow_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (isSlideshowRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(
                                if (isSlideshowRunning) R.string.slideshow_stop else R.string.slideshow_start
                            ),
                            tint = if (isSlideshowRunning) CinemaAmber else Color.White
                        )
                    }

                    IconButton(
                        onClick = { showSlideshowPlanSheet = true },
                        modifier = Modifier.testTag("photo_slideshow_plan_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Slideshow,
                            contentDescription = stringResource(R.string.slideshow_plan_action),
                            tint = if (isSlideshowRunning) CinemaAmber else Color.White
                        )
                    }
                }
            }
        }

        // Bottom controls (hidden during active slideshow)
        AnimatedVisibility(
            visible = hudVisible && !isSlideshowRunning && images.size > 1,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xDD0B0D12))
                        )
                    )
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xAA121620)
                ) {
                    IconButton(
                        onClick = {
                            if (activeIndex > 0) {
                                scope.launch { pagerState.animateScrollToPage(activeIndex - 1) }
                            }
                        },
                        enabled = activeIndex > 0,
                        modifier = Modifier.testTag("photo_prev_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = stringResource(R.string.photo_previous),
                            tint = if (activeIndex > 0) Color.White else Color.White.copy(alpha = 0.3f),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                // Center pill: Slideshow quick status / plan trigger
                Surface(
                    onClick = { showSlideshowPlanSheet = true },
                    shape = RoundedCornerShape(999.dp),
                    color = if (isSlideshowRunning) CinemaAmber.copy(alpha = 0.22f) else Color(0xAA121620),
                    border = BorderStroke(
                        1.dp,
                        if (isSlideshowRunning) CinemaAmber.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.14f)
                    ),
                    modifier = Modifier.testTag("photo_slideshow_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isSlideshowRunning) Icons.Rounded.Slideshow else Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = if (isSlideshowRunning) CinemaAmber else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isSlideshowRunning) {
                                stringResource(R.string.slideshow_active_fmt, slideshowPlan.intervalSeconds)
                            } else {
                                stringResource(R.string.slideshow_plan_action)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSlideshowRunning) CinemaAmber else Color.White
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = Color(0xAA121620)
                ) {
                    IconButton(
                        onClick = {
                            if (activeIndex < images.lastIndex) {
                                scope.launch { pagerState.animateScrollToPage(activeIndex + 1) }
                            }
                        },
                        enabled = activeIndex < images.lastIndex,
                        modifier = Modifier.testTag("photo_next_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = stringResource(R.string.photo_next),
                            tint = if (activeIndex < images.lastIndex) Color.White else Color.White.copy(alpha = 0.3f),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
        }

    }

    if (showSlideshowPlanSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSlideshowPlanSheet = false },
            sheetState = sheetState,
            containerColor = ObsidianSurface,
            contentColor = BoneWhite
        ) {
            SlideshowPlanSheetContent(
                plan = slideshowPlan,
                isRunning = isSlideshowRunning,
                totalImages = images.size,
                onUpdatePlan = onUpdateSlideshowPlan,
                onToggleSlideshow = {
                    if (isSlideshowRunning) {
                        isSlideshowRunning = false
                        hudVisible = true
                    } else {
                        visitedShuffleIndices.clear()
                        isSlideshowRunning = true
                        hudVisible = false
                    }
                    showSlideshowPlanSheet = false
                }
            )
        }
    }
}

@Composable
private fun ZoomablePhotoPage(
    image: DriveImage,
    authImageLoader: ImageLoader,
    cachedThumbnail: ThumbnailState.Ready?,
    isCurrentPage: Boolean,
    kenBurnsScale: Float,
    onTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit
) {
    var scale by remember(image.id) { mutableFloatStateOf(1f) }
    var offset by remember(image.id) { mutableStateOf(Offset.Zero) }

    // Reset zoom when user swipes away from this page
    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage && scale != 1f) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    LaunchedEffect(scale) {
        onZoomChanged(scale > 1.02f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(image.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (scale > 1.1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    }
                )
            }
            .pointerInput(image.id) {
                // Only consume pointer events for multi-touch pinch or zoomed panning so
                // single-finger horizontal swipes pass straight through to HorizontalPager.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        val isMultiTouch = pressedCount > 1
                        if (isMultiTouch || scale > 1.02f) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
                            scale = nextScale
                            if (nextScale > 1.02f) {
                                val maxX = (size.width * (nextScale - 1f)) / 2f
                                val maxY = (size.height * (nextScale - 1f)) / 2f
                                offset = Offset(
                                    x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
                                    y = (offset.y + panChange.y).coerceIn(-maxY, maxY)
                                )
                            } else {
                                offset = Offset.Zero
                            }
                            if (isMultiTouch || abs(panChange.x) > 0.5f || abs(panChange.y) > 0.5f) {
                                event.changes.forEach { change ->
                                    if (change.positionChanged()) change.consume()
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val context = LocalContext.current
        val effectiveScale = if (scale > 1.02f) scale else kenBurnsScale

        if (image.mediaUrl.isBlank()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                if (cachedThumbnail != null) {
                    AsyncImage(
                        model = File(cachedThumbnail.localFilePath),
                        contentDescription = image.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                CircularProgressIndicator(
                    color = CinemaAmber,
                    strokeWidth = 2.5.dp
                )
            }
        } else {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(context)
                    .data(image.mediaUrl)
                    .crossfade(true)
                    .build(),
                imageLoader = authImageLoader,
                contentDescription = image.name,
                contentScale = ContentScale.Fit,
                loading = {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (cachedThumbnail != null) {
                            AsyncImage(
                                model = File(cachedThumbnail.localFilePath),
                                contentDescription = image.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        CircularProgressIndicator(
                            color = CinemaAmber,
                            strokeWidth = 2.5.dp
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = effectiveScale,
                        scaleY = effectiveScale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
                    .testTag("photo_viewer_image")
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlideshowPlanSheetContent(
    plan: SlideshowPlan,
    isRunning: Boolean,
    totalImages: Int,
    onUpdatePlan: (SlideshowPlan) -> Unit,
    onToggleSlideshow: () -> Unit
) {
    val intervalOptions = listOf(2, 3, 5, 8, 12, 20)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = CinemaAmber.copy(alpha = 0.16f),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Slideshow,
                        contentDescription = null,
                        tint = CinemaAmber,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column {
                Text(
                    text = stringResource(R.string.slideshow_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = BoneWhite
                )
                Text(
                    text = stringResource(R.string.images_count_fmt, totalImages),
                    style = MaterialTheme.typography.bodySmall,
                    color = MistGray
                )
            }
        }

        // Interval selection chips
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.slideshow_interval_label),
                style = MaterialTheme.typography.labelLarge,
                color = BoneWhite
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                intervalOptions.forEach { sec ->
                    val selected = plan.intervalSeconds == sec
                    FilterChip(
                        selected = selected,
                        onClick = { onUpdatePlan(plan.copy(intervalSeconds = sec)) },
                        label = {
                            Text(
                                text = stringResource(R.string.slideshow_interval_sec_fmt, sec),
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CinemaAmber,
                            selectedLabelColor = Color(0xFF14110A),
                            containerColor = ObsidianSurfaceElevated,
                            labelColor = BoneWhite
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = ObsidianOutline,
                            selectedBorderColor = CinemaAmber
                        ),
                        modifier = Modifier.testTag("slideshow_interval_$sec")
                    )
                }
            }
        }

        // Playback order selection
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.slideshow_order_label),
                style = MaterialTheme.typography.labelLarge,
                color = BoneWhite
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = !plan.shuffle,
                    onClick = { onUpdatePlan(plan.copy(shuffle = false)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Repeat,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(stringResource(R.string.slideshow_order_sequential)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CinemaAmber,
                        selectedLabelColor = Color(0xFF14110A),
                        selectedLeadingIconColor = Color(0xFF14110A),
                        containerColor = ObsidianSurfaceElevated,
                        labelColor = BoneWhite
                    ),
                    modifier = Modifier.testTag("slideshow_order_sequential")
                )
                FilterChip(
                    selected = plan.shuffle,
                    onClick = { onUpdatePlan(plan.copy(shuffle = true)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(stringResource(R.string.slideshow_order_shuffle)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CinemaAmber,
                        selectedLabelColor = Color(0xFF14110A),
                        selectedLeadingIconColor = Color(0xFF14110A),
                        containerColor = ObsidianSurfaceElevated,
                        labelColor = BoneWhite
                    ),
                    modifier = Modifier.testTag("slideshow_order_shuffle")
                )
            }
        }

        HorizontalDivider(color = ObsidianOutline)

        // Loop toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = stringResource(R.string.slideshow_loop_title),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = BoneWhite
                )
                Text(
                    text = stringResource(R.string.slideshow_loop_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MistGray
                )
            }
            Switch(
                checked = plan.loop,
                onCheckedChange = { onUpdatePlan(plan.copy(loop = it)) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF14110A),
                    checkedTrackColor = CinemaAmber
                ),
                modifier = Modifier.testTag("slideshow_loop_switch")
            )
        }

        // Smooth Ken Burns motion toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = stringResource(R.string.slideshow_motion_title),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = BoneWhite
                )
                Text(
                    text = stringResource(R.string.slideshow_motion_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MistGray
                )
            }
            Switch(
                checked = plan.smoothMotion,
                onCheckedChange = { onUpdatePlan(plan.copy(smoothMotion = it)) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF14110A),
                    checkedTrackColor = CinemaAmber
                ),
                modifier = Modifier.testTag("slideshow_motion_switch")
            )
        }

        Button(
            onClick = onToggleSlideshow,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRunning) ObsidianSurfaceElevated else CinemaAmber,
                contentColor = if (isRunning) BoneWhite else Color(0xFF14110A)
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("slideshow_start_stop_button")
        ) {
            Icon(
                imageVector = if (isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(
                    if (isRunning) R.string.slideshow_stop else R.string.slideshow_start
                ),
                style = MaterialTheme.typography.titleSmall
            )
        }
    }
}

private tailrec fun Context?.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
