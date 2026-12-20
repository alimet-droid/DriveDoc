package com.example.ui.player

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionOff
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.TrackGroup
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.DriveSubtitle
import com.example.data.model.DriveVideo
import com.example.data.model.ThumbnailState
import com.example.ui.theme.BoneWhite
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaAmberContainer
import com.example.ui.theme.CloudCyan
import com.example.ui.theme.MistGray
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ObsidianSurfaceHighest
import com.example.ui.util.FormatUtils
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

data class EmbeddedTrackItem(
    val id: String,
    val label: String,
    val trackGroup: TrackGroup,
    val trackIndex: Int,
    val isSelected: Boolean
)

data class AttachedExternalSubtitle(
    val label: String,
    val uri: Uri,
    val mimeType: String,
    val isFromDrive: Boolean
)

enum class SubtitleSizeOption(val titleTr: String, val fractionalSize: Float) {
    SMALL("Küçük", 0.042f),
    NORMAL("Normal", 0.054f),
    LARGE("Büyük", 0.068f),
    XLARGE("Çok Büyük", 0.084f)
}

enum class SubtitleStyleOption(val titleTr: String) {
    CLEAN_WHITE("Beyaz Gölgeli"),
    CINEMA_YELLOW("Sinema Sarısı"),
    DARK_BOX("Koyu Kutu")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoFiltersSheetContent(
    config: VideoFilterConfig,
    onUpdateConfig: (VideoFilterConfig) -> Unit,
    onReset: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = CinemaAmber.copy(alpha = 0.16f),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Hd,
                            contentDescription = null,
                            tint = CinemaAmber,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column {
                    Text(
                        text = stringResource(R.string.player_filters_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = BoneWhite
                    )
                    Text(
                        text = stringResource(R.string.player_filters_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MistGray
                    )
                }
            }
            if (!config.isIdentity) {
                TextButton(
                    onClick = onReset,
                    modifier = Modifier.testTag("filter_reset_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = CinemaAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.player_filters_reset), color = CinemaAmber)
                }
            }
        }

        // Preset filter chips
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VideoFilterPreset.entries.forEach { preset ->
                val selected = config.preset == preset
                FilterChip(
                    selected = selected,
                    onClick = { onUpdateConfig(VideoFilterConfig.fromPreset(preset)) },
                    label = {
                        Text(
                            text = preset.titleTr,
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
                    modifier = Modifier.testTag("filter_preset_${preset.name.lowercase()}")
                )
            }
        }

        HorizontalDivider(color = ObsidianOutline)

        // Fine-tune sliders
        FilterTuningSlider(
            label = stringResource(R.string.player_filter_sharpness),
            valueText = "%${(config.sharpness * 100).roundToInt()}",
            value = config.sharpness,
            valueRange = 0f..1f,
            onValueChange = {
                onUpdateConfig(config.copy(sharpness = it))
            }
        )
        FilterTuningSlider(
            label = stringResource(R.string.player_filter_brightness),
            valueText = "${if (config.brightness >= 0f) "+" else ""}${(config.brightness * 100).roundToInt()}%",
            value = config.brightness,
            valueRange = -0.30f..0.30f,
            onValueChange = {
                onUpdateConfig(config.copy(brightness = it))
            }
        )
        FilterTuningSlider(
            label = stringResource(R.string.player_filter_contrast),
            valueText = "%${(config.contrast * 100).roundToInt()}",
            value = config.contrast,
            valueRange = 0.70f..1.45f,
            onValueChange = {
                onUpdateConfig(config.copy(contrast = it))
            }
        )
        FilterTuningSlider(
            label = stringResource(R.string.player_filter_saturation),
            valueText = "%${(config.saturation * 100).roundToInt()}",
            value = config.saturation,
            valueRange = 0f..1.70f,
            onValueChange = {
                onUpdateConfig(config.copy(saturation = it, monochrome = 0f))
            }
        )
    }
}

@Composable
private fun FilterTuningSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = BoneWhite
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = CinemaAmber
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = CinemaAmber,
                activeTrackColor = CinemaAmber,
                inactiveTrackColor = ObsidianSurfaceHighest
            )
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubtitlesAndAudioSheetContent(
    embeddedSubtitles: List<EmbeddedTrackItem>,
    driveSubtitles: List<DriveSubtitle>,
    isLoadingDriveSubtitles: Boolean,
    attachedExternal: AttachedExternalSubtitle?,
    subtitlesDisabled: Boolean,
    subtitleSize: SubtitleSizeOption,
    subtitleStyle: SubtitleStyleOption,
    embeddedAudioTracks: List<EmbeddedTrackItem>,
    onDisableSubtitles: () -> Unit,
    onSelectEmbeddedSubtitle: (EmbeddedTrackItem) -> Unit,
    onSelectDriveSubtitle: (DriveSubtitle) -> Unit,
    onPickLocalSubtitleFile: () -> Unit,
    onUpdateSubtitleSize: (SubtitleSizeOption) -> Unit,
    onUpdateSubtitleStyle: (SubtitleStyleOption) -> Unit,
    onSelectAudioTrack: (EmbeddedTrackItem) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = CinemaAmber.copy(alpha = 0.16f),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Subtitles,
                        contentDescription = null,
                        tint = CinemaAmber,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
            Column {
                Text(
                    text = stringResource(R.string.player_subtitles_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = BoneWhite
                )
                Text(
                    text = stringResource(R.string.player_subtitles_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MistGray
                )
            }
        }

        // Disable subtitles option
        SelectableTrackRow(
            title = stringResource(R.string.player_subtitles_off),
            subtitle = null,
            icon = Icons.Rounded.ClosedCaptionOff,
            selected = subtitlesDisabled && attachedExternal == null,
            onClick = onDisableSubtitles,
            testTag = "subtitle_off_row"
        )

        // Currently attached local/external subtitle
        if (attachedExternal != null) {
            SelectableTrackRow(
                title = attachedExternal.label,
                subtitle = if (attachedExternal.isFromDrive) {
                    stringResource(R.string.player_subtitle_source_drive)
                } else {
                    stringResource(R.string.player_subtitle_source_local)
                },
                icon = Icons.Rounded.ClosedCaption,
                selected = !subtitlesDisabled,
                onClick = {},
                testTag = "subtitle_external_active_row"
            )
        }

        // Embedded subtitle tracks inside MKV/MP4
        if (embeddedSubtitles.isNotEmpty()) {
            Text(
                text = stringResource(R.string.player_subtitles_embedded_section),
                style = MaterialTheme.typography.labelMedium,
                color = MistGray
            )
            embeddedSubtitles.forEach { track ->
                SelectableTrackRow(
                    title = track.label,
                    subtitle = null,
                    icon = Icons.Rounded.ClosedCaption,
                    selected = !subtitlesDisabled && track.isSelected && attachedExternal == null,
                    onClick = { onSelectEmbeddedSubtitle(track) },
                    testTag = "subtitle_embedded_${track.id}"
                )
            }
        }

        // Google Drive subtitles in the same folder
        if (isLoadingDriveSubtitles || driveSubtitles.isNotEmpty()) {
            Text(
                text = stringResource(R.string.player_subtitles_drive_section),
                style = MaterialTheme.typography.labelMedium,
                color = CloudCyan
            )
            if (isLoadingDriveSubtitles) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    CircularProgressIndicator(
                        color = CloudCyan,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.player_subtitles_scanning_drive),
                        style = MaterialTheme.typography.bodySmall,
                        color = MistGray
                    )
                }
            } else {
                driveSubtitles.forEach { sub ->
                    val isSelected = attachedExternal?.isFromDrive == true &&
                        attachedExternal.label == sub.name &&
                        !subtitlesDisabled
                    SelectableTrackRow(
                        title = sub.name,
                        subtitle = sub.extension.uppercase(),
                        icon = Icons.Rounded.Cloud,
                        selected = isSelected,
                        onClick = { onSelectDriveSubtitle(sub) },
                        testTag = "subtitle_drive_${sub.id}"
                    )
                }
            }
        }

        // Add local subtitle file (.srt, .vtt, .ass) via zero-permission SAF picker
        OutlinedButton(
            onClick = onPickLocalSubtitleFile,
            border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.65f)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("subtitle_add_local_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = CinemaAmber,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.player_subtitle_add_local),
                color = CinemaAmber,
                style = MaterialTheme.typography.labelLarge
            )
        }

        HorizontalDivider(color = ObsidianOutline)

        // Subtitle appearance (size & style)
        Text(
            text = stringResource(R.string.player_subtitle_size_label),
            style = MaterialTheme.typography.labelLarge,
            color = BoneWhite
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SubtitleSizeOption.entries.forEach { opt ->
                val selected = subtitleSize == opt
                FilterChip(
                    selected = selected,
                    onClick = { onUpdateSubtitleSize(opt) },
                    label = { Text(opt.titleTr, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CinemaAmber,
                        selectedLabelColor = Color(0xFF14110A),
                        containerColor = ObsidianSurfaceElevated,
                        labelColor = BoneWhite
                    )
                )
            }
        }

        Text(
            text = stringResource(R.string.player_subtitle_style_label),
            style = MaterialTheme.typography.labelLarge,
            color = BoneWhite
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SubtitleStyleOption.entries.forEach { style ->
                val selected = subtitleStyle == style
                FilterChip(
                    selected = selected,
                    onClick = { onUpdateSubtitleStyle(style) },
                    label = { Text(style.titleTr, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CinemaAmber,
                        selectedLabelColor = Color(0xFF14110A),
                        containerColor = ObsidianSurfaceElevated,
                        labelColor = BoneWhite
                    )
                )
            }
        }

        // Audio track switcher if multiple audio streams exist
        if (embeddedAudioTracks.size > 1) {
            HorizontalDivider(color = ObsidianOutline)
            Text(
                text = stringResource(R.string.player_audio_tracks_section),
                style = MaterialTheme.typography.labelLarge,
                color = BoneWhite
            )
            embeddedAudioTracks.forEach { audio ->
                SelectableTrackRow(
                    title = audio.label,
                    subtitle = null,
                    icon = Icons.Rounded.Audiotrack,
                    selected = audio.isSelected,
                    onClick = { onSelectAudioTrack(audio) },
                    testTag = "audio_track_${audio.id}"
                )
            }
        }
    }
}

@Composable
private fun SelectableTrackRow(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) CinemaAmberContainer else ObsidianSurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (selected) CinemaAmber else ObsidianOutline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) CinemaAmber else MistGray,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = if (selected) CinemaAmber else BoneWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MistGray
                    )
                }
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = CinemaAmber,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun VideoShareSheetContent(
    video: DriveVideo,
    onShareDriveLink: () -> Unit,
    onShareStreamToApp: () -> Unit,
    onOpenExternalCastPlayer: () -> Unit,
    onOpenDeviceCastSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = CloudCyan.copy(alpha = 0.16f),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        tint = CloudCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.player_share_sheet_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = BoneWhite
                )
                Text(
                    text = video.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MistGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        ShareActionCard(
            title = stringResource(R.string.player_share_cast_player_title),
            subtitle = stringResource(R.string.player_share_cast_player_desc),
            icon = Icons.AutoMirrored.Rounded.OpenInNew,
            accent = CinemaAmber,
            onClick = onOpenExternalCastPlayer,
            testTag = "share_external_cast_player"
        )

        ShareActionCard(
            title = stringResource(R.string.player_share_stream_file_title),
            subtitle = stringResource(R.string.player_share_stream_file_desc),
            icon = Icons.Rounded.Share,
            accent = CloudCyan,
            onClick = onShareStreamToApp,
            testTag = "share_video_stream"
        )

        ShareActionCard(
            title = stringResource(R.string.player_share_drive_link_title),
            subtitle = stringResource(R.string.player_share_drive_link_desc),
            icon = Icons.Rounded.Link,
            accent = BoneWhite,
            onClick = onShareDriveLink,
            testTag = "share_drive_link"
        )

        ShareActionCard(
            title = stringResource(R.string.player_share_screen_cast_title),
            subtitle = stringResource(R.string.player_share_screen_cast_desc),
            icon = Icons.Rounded.Cast,
            accent = CloudCyan,
            onClick = onOpenDeviceCastSettings,
            testTag = "share_device_cast_settings"
        )
    }
}

@Composable
private fun ShareActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = ObsidianSurfaceElevated,
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = accent.copy(alpha = 0.14f),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = BoneWhite
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MistGray
                )
            }
        }
    }
}

@Composable
fun ScrubThumbnailPreviewCard(
    previewBitmap: Bitmap?,
    fallbackThumbPath: String?,
    isLoadingFrame: Boolean,
    targetPositionMs: Long,
    durationMs: Long,
    deltaMs: Long?
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.testTag("scrub_thumbnail_preview")
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xEE0B0D12),
            border = BorderStroke(1.5.dp, CinemaAmber.copy(alpha = 0.9f)),
            shadowElevation = 10.dp,
            modifier = Modifier
                .width(172.dp)
                .aspectRatio(16f / 9f)
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                when {
                    previewBitmap != null && !previewBitmap.isRecycled -> {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    fallbackThumbPath != null -> {
                        AsyncImage(
                            model = File(fallbackThumbPath),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(ObsidianSurfaceElevated)
                        )
                    }
                }

                if (isLoadingFrame) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xAA0B0D12),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(20.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                color = CinemaAmber,
                                strokeWidth = 1.8.dp,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }

                // Target timestamp pill
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xDD0B0D12),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 5.dp)
                ) {
                    val timeLabel = FormatUtils.formatDuration(targetPositionMs).ifEmpty { "00:00" }
                    val totalLabel = FormatUtils.formatDuration(durationMs)
                    val text = if (totalLabel.isNotEmpty()) "$timeLabel / $totalLabel" else timeLabel
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = CinemaAmber,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }

        if (deltaMs != null && abs(deltaMs) >= 1_000L) {
            val seconds = deltaMs / 1000L
            val sign = if (seconds >= 0) "+" else ""
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xCC0B0D12),
                border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.5f))
            ) {
                Text(
                    text = "${sign}${seconds} sn",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
fun QueueVideoRow(
    video: DriveVideo,
    isCurrent: Boolean,
    thumbnailState: ThumbnailState,
    resumePositionMs: Long,
    onRequestThumbnail: (DriveVideo) -> Unit,
    onClick: () -> Unit
) {
    LaunchedEffect(video.id) {
        if (thumbnailState is ThumbnailState.Idle) {
            onRequestThumbnail(video)
        }
    }

    val effectiveDuration = video.durationMillis
        ?: (thumbnailState as? ThumbnailState.Ready)?.extractedDurationMillis

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isCurrent) CinemaAmberContainer.copy(alpha = 0.45f) else ObsidianSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isCurrent) CinemaAmber else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("queue_video_${video.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(104.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(ObsidianSurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                when (thumbnailState) {
                    is ThumbnailState.Ready -> {
                        AsyncImage(
                            model = File(thumbnailState.localFilePath),
                            contentDescription = video.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    else -> {
                        Icon(
                            imageVector = Icons.Rounded.VideoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0x660B0D12)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = CinemaAmber,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = video.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isCurrent) CinemaAmber else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    val dur = FormatUtils.formatDuration(effectiveDuration)
                    if (dur.isNotEmpty()) add(dur)
                    val size = FormatUtils.formatFileSize(video.sizeBytes)
                    if (size.isNotEmpty()) add(size)
                    if (resumePositionMs > 3_000L && !isCurrent) {
                        add("Kaldı: ${FormatUtils.formatDuration(resumePositionMs)}")
                    }
                }.joinToString(" • ")
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
