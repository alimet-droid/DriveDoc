package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.model.DriveFolder
import com.example.data.model.DriveImage
import com.example.data.model.DriveVideo
import com.example.data.model.FolderCoverState
import com.example.data.model.ThumbnailSource
import com.example.data.model.ThumbnailState
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CloudCyan
import com.example.ui.theme.LocalIsCompactPhone
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ObsidianSurfaceHighest
import com.example.ui.util.FormatUtils
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DriveFolderCard(
    folder: DriveFolder,
    coverState: FolderCoverState,
    onRequestCover: (DriveFolder) -> Unit,
    onClick: () -> Unit,
    compact: Boolean = true,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    isReadOnly: Boolean = false,
    onLongClick: () -> Unit = {},
    onOpenInNewTab: (() -> Unit)? = null,
    onMoveToVault: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    onCut: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onProperties: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cornerRadius = if (compact) 12.dp else 16.dp
    var showMenu by remember { mutableStateOf(false) }

    LaunchedEffect(folder.id, folder.isEncryptedVault) {
        if (!folder.isEncryptedVault) {
            onRequestCover(folder)
        }
    }

    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = if (isSelected) ObsidianSurfaceHighest else ObsidianSurface,
        border = BorderStroke(
            width = if (isSelected) 2.dp else if (folder.isEncryptedVault) 1.5.dp else 1.dp,
            color = when {
                isSelected -> CinemaAmber
                folder.isEncryptedVault -> CinemaAmber.copy(alpha = 0.65f)
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadius))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("folder_card_${folder.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (compact) 4f / 3f else 16f / 9.5f)
                    .background(ObsidianSurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                if (folder.isEncryptedVault) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        CinemaAmber.copy(alpha = 0.24f),
                                        ObsidianSurfaceElevated,
                                        ObsidianBase
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EnhancedEncryption,
                            contentDescription = stringResource(R.string.vault_badge_label),
                            tint = CinemaAmber,
                            modifier = Modifier.size(if (compact) 30.dp else 40.dp)
                        )
                    }
                } else when (coverState) {
                    is FolderCoverState.Ready -> {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(File(coverState.localFilePath))
                                .crossfade(true)
                                .build(),
                            contentDescription = folder.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    FolderCoverState.Loading -> {
                        ThumbnailShimmerPlaceholder(isLoading = false, compact = true)
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = CloudCyan.copy(alpha = 0.55f),
                            modifier = Modifier.size(if (compact) 26.dp else 34.dp)
                        )
                    }
                    FolderCoverState.Idle, FolderCoverState.Empty -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            CloudCyan.copy(alpha = 0.16f),
                                            ObsidianSurfaceElevated,
                                            ObsidianBase
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = CloudCyan,
                                modifier = Modifier.size(if (compact) 28.dp else 38.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0x55000000),
                                    Color.Transparent,
                                    Color(0x88000000)
                                )
                            )
                        )
                )

                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = if (folder.isEncryptedVault) Color(0xDD241907) else Color(0xCC091822),
                    border = BorderStroke(
                        0.75.dp,
                        if (folder.isEncryptedVault) CinemaAmber.copy(alpha = 0.85f) else CloudCyan.copy(alpha = 0.65f)
                    ),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(if (compact) 4.dp else 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = if (folder.isEncryptedVault) Icons.Rounded.EnhancedEncryption else Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = if (folder.isEncryptedVault) CinemaAmber else CloudCyan,
                            modifier = Modifier.size(if (compact) 10.dp else 11.dp)
                        )
                        if (folder.isEncryptedVault) {
                            Text(
                                text = stringResource(R.string.vault_badge_label),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, lineHeight = 10.sp),
                                color = CinemaAmber
                            )
                        } else if (coverState is FolderCoverState.Ready) {
                            Icon(
                                imageVector = if (coverState.isFromVideo) {
                                    Icons.Rounded.Videocam
                                } else {
                                    Icons.Rounded.Image
                                },
                                contentDescription = null,
                                tint = if (coverState.isFromVideo) CinemaAmber else CloudCyan,
                                modifier = Modifier.size(9.dp)
                            )
                        }
                    }
                }

                if (isSelectionMode) {
                    SelectionCheckBadge(
                        selected = isSelected,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                    )
                } else if (onCopy != null || onOpenInNewTab != null) {
                    Box(modifier = Modifier.align(Alignment.TopEnd)) {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.testTag("folder_menu_${folder.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Klasör seçenekleri",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        GenericItemContextMenu(
                            expanded = showMenu,
                            isReadOnly = isReadOnly,
                            onDismiss = { showMenu = false },
                            onOpenInNewTab = if (!folder.isEncryptedVault) onOpenInNewTab else null,
                            onMoveToVault = if (!folder.isEncryptedVault) onMoveToVault else null,
                            onCopy = onCopy,
                            onCut = onCut,
                            onRename = onRename,
                            onProperties = onProperties,
                            onDelete = onDelete
                        )
                    }
                }
            }

            val isPhone = LocalIsCompactPhone.current
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isPhone) (if (compact) 6.dp else 9.dp) else (if (compact) 7.dp else 12.dp),
                        vertical = if (isPhone) (if (compact) 4.dp else 7.dp) else (if (compact) 6.dp else 9.dp)
                    ),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = folder.name,
                    style = if (compact) {
                        MaterialTheme.typography.labelMedium.copy(
                            fontSize = if (isPhone) 10.sp else 11.5.sp,
                            lineHeight = if (isPhone) 12.5.sp else 14.sp
                        )
                    } else {
                        MaterialTheme.typography.titleSmall
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!compact) {
                    val dateLabel = FormatUtils.formatShortDate(folder.modifiedTime)
                    if (dateLabel.isNotEmpty()) {
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = if (isPhone) 9.sp else 10.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DriveVideoGridCard(
    video: DriveVideo,
    thumbnailState: ThumbnailState,
    resumePositionMs: Long,
    onRequestThumbnail: (DriveVideo) -> Unit,
    onClick: () -> Unit,
    compact: Boolean = true,
    ultraCompact: Boolean = false,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    isReadOnly: Boolean = false,
    onLongClick: () -> Unit = {},
    onMoveToVault: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    onCut: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onProperties: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cornerRadius = if (compact) 12.dp else 16.dp
    var showMenu by remember { mutableStateOf(false) }

    LaunchedEffect(video.id) {
        onRequestThumbnail(video)
    }

    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = if (isSelected) ObsidianSurfaceHighest else ObsidianSurface,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) CinemaAmber else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadius))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("video_card_${video.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth()) {
                VideoThumbnailArtwork(
                    video = video,
                    thumbnailState = thumbnailState,
                    resumePositionMs = resumePositionMs,
                    compactBadges = compact,
                    ultraCompact = ultraCompact,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(if (compact) 4f / 3f else 16f / 9.5f)
                )
                if (isSelectionMode) {
                    SelectionCheckBadge(
                        selected = isSelected,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                    )
                } else if (onCopy != null) {
                    Box(modifier = Modifier.align(Alignment.TopEnd)) {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.testTag("video_menu_${video.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Video seçenekleri",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        GenericItemContextMenu(
                            expanded = showMenu,
                            isReadOnly = isReadOnly,
                            onDismiss = { showMenu = false },
                            onMoveToVault = onMoveToVault,
                            onCopy = onCopy,
                            onCut = onCut,
                            onRename = onRename,
                            onProperties = onProperties,
                            onDelete = onDelete
                        )
                    }
                }
            }

            val isPhone = LocalIsCompactPhone.current
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isPhone) (if (compact) 6.dp else 9.dp) else (if (compact) 7.dp else 12.dp),
                        vertical = if (isPhone) (if (compact) 4.dp else 7.dp) else (if (compact) 6.dp else 9.dp)
                    ),
                verticalArrangement = Arrangement.spacedBy(if (compact || isPhone) 2.dp else 5.dp)
            ) {
                Text(
                    text = video.name,
                    style = when {
                        ultraCompact -> MaterialTheme.typography.labelSmall.copy(
                            fontSize = if (isPhone) 9.5.sp else 10.5.sp,
                            lineHeight = if (isPhone) 12.sp else 13.sp
                        )
                        compact -> MaterialTheme.typography.labelMedium.copy(
                            fontSize = if (isPhone) 10.sp else 11.5.sp,
                            lineHeight = if (isPhone) 12.5.sp else 14.sp
                        )
                        else -> MaterialTheme.typography.titleSmall
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!ultraCompact) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (isPhone) 4.dp else 5.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = ObsidianSurfaceHighest
                        ) {
                            Text(
                                text = video.formatLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = if (isPhone) (if (compact) 7.5.sp else 8.5.sp) else (if (compact) 8.5.sp else 10.sp),
                                    lineHeight = if (compact || isPhone) 10.sp else 12.sp
                                ),
                                color = CloudCyan,
                                maxLines = 1,
                                modifier = Modifier.padding(
                                    horizontal = if (compact || isPhone) 4.dp else 6.dp,
                                    vertical = 1.5.dp
                                )
                            )
                        }
                        val sizeText = FormatUtils.formatFileSize(video.sizeBytes)
                        if (sizeText.isNotEmpty()) {
                            Text(
                                text = sizeText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = if (isPhone) (if (compact) 8.sp else 9.sp) else (if (compact) 9.sp else 10.5.sp)
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DriveVideoListRow(
    video: DriveVideo,
    thumbnailState: ThumbnailState,
    resumePositionMs: Long,
    onRequestThumbnail: (DriveVideo) -> Unit,
    onClick: () -> Unit,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    isReadOnly: Boolean = false,
    onLongClick: () -> Unit = {},
    onMoveToVault: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    onCut: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onProperties: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }

    LaunchedEffect(video.id) {
        onRequestThumbnail(video)
    }

    val isPhone = LocalIsCompactPhone.current
    val rowCorner = if (isPhone) 11.dp else 14.dp
    Surface(
        shape = RoundedCornerShape(rowCorner),
        color = if (isSelected) ObsidianSurfaceHighest else ObsidianSurface,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) CinemaAmber else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(rowCorner))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("video_list_row_${video.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (isPhone) 8.dp else 10.dp,
                    top = if (isPhone) 7.dp else 10.dp,
                    bottom = if (isPhone) 7.dp else 10.dp,
                    end = 4.dp
                ),
            horizontalArrangement = Arrangement.spacedBy(if (isPhone) 9.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VideoThumbnailArtwork(
                video = video,
                thumbnailState = thumbnailState,
                resumePositionMs = resumePositionMs,
                compactBadges = true,
                modifier = Modifier
                    .width(if (isPhone) 102.dp else 128.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(if (isPhone) 8.dp else 10.dp))
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(if (isPhone) 3.dp else 5.dp)
            ) {
                Text(
                    text = video.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = ObsidianSurfaceHighest
                    ) {
                        Text(
                            text = video.formatLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = CloudCyan,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    video.resolutionLabel?.let { res ->
                        Text(
                            text = res,
                            style = MaterialTheme.typography.labelSmall,
                            color = CinemaAmber
                        )
                    }
                    val sizeText = FormatUtils.formatFileSize(video.sizeBytes)
                    if (sizeText.isNotEmpty()) {
                        Text(
                            text = sizeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }

                val dateText = FormatUtils.formatShortDate(video.modifiedTime)
                if (dateText.isNotEmpty()) {
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            if (isSelectionMode) {
                SelectionCheckBadge(
                    selected = isSelected,
                    modifier = Modifier.padding(end = 8.dp)
                )
            } else if (onCopy != null) {
                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier.testTag("video_row_menu_${video.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Video seçenekleri",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    GenericItemContextMenu(
                        expanded = showMenu,
                        isReadOnly = isReadOnly,
                        onDismiss = { showMenu = false },
                        onMoveToVault = onMoveToVault,
                        onCopy = onCopy,
                        onCut = onCut,
                        onRename = onRename,
                        onProperties = onProperties,
                        onDelete = onDelete
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DriveImageGridCard(
    image: DriveImage,
    thumbnailState: ThumbnailState,
    onRequestThumbnail: (DriveImage) -> Unit,
    onClick: () -> Unit,
    compact: Boolean = true,
    ultraCompact: Boolean = false,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    isReadOnly: Boolean = false,
    onLongClick: () -> Unit = {},
    onMoveToVault: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    onCut: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onProperties: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cornerRadius = if (compact) 12.dp else 16.dp
    var showMenu by remember { mutableStateOf(false) }

    LaunchedEffect(image.id) {
        onRequestThumbnail(image)
    }

    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = if (isSelected) ObsidianSurfaceHighest else ObsidianSurface,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) CinemaAmber else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadius))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("image_card_${image.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (compact) 1f else 4f / 3f)
                    .background(ObsidianSurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                when (thumbnailState) {
                    is ThumbnailState.Ready -> {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(File(thumbnailState.localFilePath))
                                .crossfade(true)
                                .build(),
                            contentDescription = image.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    ThumbnailState.Loading, ThumbnailState.Idle -> {
                        ThumbnailShimmerPlaceholder(isLoading = false, compact = true)
                    }
                    ThumbnailState.Failed -> {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(if (compact) 24.dp else 32.dp)
                        )
                    }
                }

                if (!ultraCompact) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color(0xBB0B0D12),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(if (compact) 4.dp else 6.dp)
                    ) {
                        Text(
                            text = image.formatLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = if (compact) 8.sp else 9.sp,
                                lineHeight = 10.sp
                            ),
                            color = CloudCyan,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }

                if (isSelectionMode) {
                    SelectionCheckBadge(
                        selected = isSelected,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                    )
                } else if (onCopy != null) {
                    Box(modifier = Modifier.align(Alignment.TopEnd)) {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.testTag("image_menu_${image.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Resim seçenekleri",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        GenericItemContextMenu(
                            expanded = showMenu,
                            isReadOnly = isReadOnly,
                            onDismiss = { showMenu = false },
                            onMoveToVault = onMoveToVault,
                            onCopy = onCopy,
                            onCut = onCut,
                            onRename = onRename,
                            onProperties = onProperties,
                            onDelete = onDelete
                        )
                    }
                }
            }

            val isPhone = LocalIsCompactPhone.current
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (isPhone) (if (compact) 6.dp else 8.dp) else (if (compact) 7.dp else 10.dp),
                        vertical = if (isPhone) (if (compact) 4.dp else 6.dp) else (if (compact) 5.dp else 8.dp)
                    ),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = image.name,
                    style = when {
                        ultraCompact -> MaterialTheme.typography.labelSmall.copy(
                            fontSize = if (isPhone) 9.sp else 10.sp,
                            lineHeight = if (isPhone) 11.5.sp else 13.sp
                        )
                        compact -> MaterialTheme.typography.labelMedium.copy(
                            fontSize = if (isPhone) 10.sp else 11.5.sp,
                            lineHeight = if (isPhone) 12.5.sp else 14.sp
                        )
                        else -> MaterialTheme.typography.titleSmall
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!compact) {
                    val sizeText = FormatUtils.formatFileSize(image.sizeBytes)
                    if (sizeText.isNotEmpty()) {
                        Text(
                            text = sizeText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = if (isPhone) 9.sp else 10.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DriveImageListRow(
    image: DriveImage,
    thumbnailState: ThumbnailState,
    onRequestThumbnail: (DriveImage) -> Unit,
    onClick: () -> Unit,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    isReadOnly: Boolean = false,
    onLongClick: () -> Unit = {},
    onMoveToVault: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    onCut: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onProperties: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }

    LaunchedEffect(image.id) {
        onRequestThumbnail(image)
    }

    val isPhone = LocalIsCompactPhone.current
    val rowCorner = if (isPhone) 11.dp else 14.dp
    Surface(
        shape = RoundedCornerShape(rowCorner),
        color = if (isSelected) ObsidianSurfaceHighest else ObsidianSurface,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) CinemaAmber else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(rowCorner))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("image_list_row_${image.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (isPhone) 8.dp else 10.dp,
                    top = if (isPhone) 7.dp else 10.dp,
                    bottom = if (isPhone) 7.dp else 10.dp,
                    end = 4.dp
                ),
            horizontalArrangement = Arrangement.spacedBy(if (isPhone) 9.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(if (isPhone) 70.dp else 88.dp)
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(if (isPhone) 8.dp else 10.dp))
                    .background(ObsidianSurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                when (thumbnailState) {
                    is ThumbnailState.Ready -> {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(File(thumbnailState.localFilePath))
                                .crossfade(true)
                                .build(),
                            contentDescription = image.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    else -> {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = null,
                            tint = CloudCyan.copy(alpha = 0.6f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = image.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = ObsidianSurfaceHighest
                    ) {
                        Text(
                            text = image.formatLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = CloudCyan,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    image.dimensionsLabel?.let { dim ->
                        Text(
                            text = dim,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val sizeText = FormatUtils.formatFileSize(image.sizeBytes)
                    if (sizeText.isNotEmpty()) {
                        Text(
                            text = sizeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (isSelectionMode) {
                SelectionCheckBadge(
                    selected = isSelected,
                    modifier = Modifier.padding(end = 8.dp)
                )
            } else if (onCopy != null) {
                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier.testTag("image_row_menu_${image.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Resim seçenekleri",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    GenericItemContextMenu(
                        expanded = showMenu,
                        isReadOnly = isReadOnly,
                        onDismiss = { showMenu = false },
                        onMoveToVault = onMoveToVault,
                        onCopy = onCopy,
                        onCut = onCut,
                        onRename = onRename,
                        onProperties = onProperties,
                        onDelete = onDelete
                    )
                }
            }
        }
    }
}

@Composable
fun SelectionCheckBadge(
    selected: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = if (selected) CinemaAmber else Color(0xBB0B0D12),
        border = BorderStroke(1.5.dp, if (selected) CinemaAmber else Color.White.copy(alpha = 0.8f)),
        modifier = modifier.size(24.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (selected) "Seçildi" else "Seçilmedi",
                tint = if (selected) ObsidianBase else Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun GenericItemContextMenu(
    expanded: Boolean,
    isReadOnly: Boolean,
    onDismiss: () -> Unit,
    onOpenInNewTab: (() -> Unit)? = null,
    onMoveToVault: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    onCut: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onProperties: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated
    ) {
        if (onOpenInNewTab != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.fm_open_in_new_tab)) },
                leadingIcon = { Icon(Icons.Rounded.OpenInNew, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onOpenInNewTab()
                }
            )
        }
        if (onMoveToVault != null && !isReadOnly) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.vault_move_to_action), color = CinemaAmber) },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.EnhancedEncryption,
                        contentDescription = null,
                        tint = CinemaAmber
                    )
                },
                onClick = {
                    onDismiss()
                    onMoveToVault()
                }
            )
        }
        if (onCopy != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.fm_action_copy)) },
                leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onCopy()
                }
            )
        }
        if (onCut != null && !isReadOnly) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.fm_action_cut)) },
                leadingIcon = { Icon(Icons.Rounded.ContentCut, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onCut()
                }
            )
        }
        if (onRename != null && !isReadOnly) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_rename)) },
                leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onRename()
                }
            )
        }
        if (onProperties != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.fm_action_properties)) },
                leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onProperties()
                }
            )
        }
        if (onDelete != null && !isReadOnly) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                onClick = {
                    onDismiss()
                    onDelete()
                }
            )
        }
    }
}

@Composable
fun VideoThumbnailArtwork(
    video: DriveVideo,
    thumbnailState: ThumbnailState,
    resumePositionMs: Long,
    compactBadges: Boolean,
    ultraCompact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Box(
        modifier = modifier.background(ObsidianSurfaceElevated),
        contentAlignment = Alignment.Center
    ) {
        when (thumbnailState) {
            is ThumbnailState.Ready -> {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(File(thumbnailState.localFilePath))
                        .crossfade(true)
                        .build(),
                    contentDescription = video.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            ThumbnailState.Loading, ThumbnailState.Idle -> {
                ThumbnailShimmerPlaceholder(
                    isLoading = thumbnailState is ThumbnailState.Loading,
                    compact = compactBadges
                )
            }
            ThumbnailState.Failed -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    ObsidianSurfaceElevated,
                                    ObsidianBase
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Movie,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(if (compactBadges) 22.dp else 36.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x44000000),
                            Color.Transparent,
                            Color(0x99000000)
                        )
                    )
                )
        )

        if (thumbnailState is ThumbnailState.Ready || thumbnailState is ThumbnailState.Failed) {
            val playCircleSize = when {
                ultraCompact -> 24.dp
                compactBadges -> 28.dp
                else -> 40.dp
            }
            val playIconSize = when {
                ultraCompact -> 14.dp
                compactBadges -> 17.dp
                else -> 23.dp
            }
            Surface(
                shape = CircleShape,
                color = Color(0xB80B0D12),
                border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.7f)),
                modifier = Modifier.size(playCircleSize)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.player_play),
                        tint = CinemaAmber,
                        modifier = Modifier.size(playIconSize)
                    )
                }
            }
        }

        if (!ultraCompact &&
            thumbnailState is ThumbnailState.Ready &&
            thumbnailState.source == ThumbnailSource.EXTRACTED_FRAME
        ) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color(0xBF1A1305),
                border = BorderStroke(0.5.dp, CinemaAmber.copy(alpha = 0.55f)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 3.5.dp, vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = CinemaAmber,
                        modifier = Modifier.size(8.5.dp)
                    )
                    if (!compactBadges) {
                        Text(
                            text = stringResource(R.string.thumb_badge_extracted),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.5.sp,
                                lineHeight = 10.sp
                            ),
                            color = CinemaAmber
                        )
                    }
                }
            }
        }

        if (!compactBadges) {
            video.resolutionLabel?.let { resolution ->
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = Color(0xBF0B0D12),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                ) {
                    Text(
                        text = resolution,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            lineHeight = 11.sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                    )
                }
            }
        }

        val effectiveDuration = video.durationMillis
            ?: (thumbnailState as? ThumbnailState.Ready)?.extractedDurationMillis
        val durationText = FormatUtils.formatDuration(effectiveDuration)
        if (durationText.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color(0xCC0B0D12),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(if (compactBadges) 4.dp else 5.dp)
            ) {
                Text(
                    text = durationText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = if (compactBadges) 8.5.sp else 9.5.sp,
                        lineHeight = 10.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }

        if (resumePositionMs > 0L && effectiveDuration != null && effectiveDuration > 0L) {
            val fraction = (resumePositionMs.toFloat() / effectiveDuration.toFloat()).coerceIn(0.02f, 1f)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(Color(0x66FFFFFF))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .background(CinemaAmber)
                )
            }
        }
    }
}

@Composable
private fun ThumbnailShimmerPlaceholder(
    isLoading: Boolean,
    compact: Boolean
) {
    val transition = rememberInfiniteTransition(label = "thumb_shimmer")
    val shift by transition.animateFloat(
        initialValue = -300f,
        targetValue = 700f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "thumb_shift"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        ObsidianSurfaceElevated,
                        ObsidianSurfaceHighest,
                        ObsidianSurfaceElevated
                    ),
                    start = Offset(shift, 0f),
                    end = Offset(shift + 280f, 180f)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(if (compact) 15.dp else 20.dp),
                    strokeWidth = 2.dp,
                    color = CinemaAmber
                )
                if (!compact) {
                    Text(
                        text = stringResource(R.string.thumb_badge_extracting),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
