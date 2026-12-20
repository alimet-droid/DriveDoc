package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ClipboardMode
import com.example.data.model.FavoriteFolderBookmark
import com.example.data.model.FileClipboardState
import com.example.data.model.FileManagerItem
import com.example.data.model.FileManagerTab
import com.example.data.model.FileTransferProgress
import com.example.data.model.ItemPropertiesInfo
import com.example.data.model.LocalStorageStats
import com.example.data.model.MediaSourceConfig
import com.example.data.model.MediaSourceType
import com.example.data.model.MountedStorageVolume
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaAmberContainer
import com.example.ui.theme.CloudCyan
import com.example.ui.theme.LocalDriveCineDimens
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ObsidianSurfaceHighest
import com.example.ui.theme.ReelCoral
import com.example.ui.util.FormatUtils

fun sourceTypeIcon(type: MediaSourceType): ImageVector = when (type) {
    MediaSourceType.LOCAL_DEVICE_STORAGE -> Icons.Rounded.PhoneAndroid
    MediaSourceType.INTERNAL_STORAGE -> Icons.Rounded.Folder
    MediaSourceType.USB_STORAGE -> Icons.Rounded.Usb
    MediaSourceType.USB_DIRECT_DISK -> Icons.Rounded.Usb
    MediaSourceType.GOOGLE_DRIVE -> Icons.Rounded.Cloud
    MediaSourceType.SMB_NAS -> Icons.Rounded.Dns
    MediaSourceType.WEBDAV, MediaSourceType.HTTP_SERVER -> Icons.Rounded.Language
}

fun sourceTypeAccent(type: MediaSourceType): Color = when (type) {
    MediaSourceType.LOCAL_DEVICE_STORAGE -> CinemaAmber
    MediaSourceType.INTERNAL_STORAGE, MediaSourceType.USB_STORAGE -> CloudCyan
    MediaSourceType.USB_DIRECT_DISK -> CinemaAmber
    MediaSourceType.GOOGLE_DRIVE -> CinemaAmber
    MediaSourceType.SMB_NAS -> Color(0xFF66BB6A)
    MediaSourceType.WEBDAV, MediaSourceType.HTTP_SERVER -> CloudCyan
}

@Composable
fun MultiTabBar(
    tabs: List<FileManagerTab>,
    activeTabId: String,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTabClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dimens = LocalDriveCineDimens.current
    val tabCorner = if (dimens.isCompactPhone) 10.dp else 12.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(ObsidianBase)
            .padding(
                start = if (dimens.isCompactPhone) 6.dp else 8.dp,
                end = 4.dp,
                top = if (dimens.isCompactPhone) 1.dp else 2.dp,
                bottom = if (dimens.isCompactPhone) 2.dp else 4.dp
            )
            .testTag("multi_tab_bar"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(if (dimens.isCompactPhone) 5.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            contentPadding = PaddingValues(horizontal = if (dimens.isCompactPhone) 2.dp else 4.dp)
        ) {
            items(tabs, key = { it.id }) { tab ->
                val isActive = tab.id == activeTabId
                val accent = sourceTypeAccent(tab.sourceType)
                Surface(
                    shape = RoundedCornerShape(tabCorner),
                    color = if (isActive) ObsidianSurfaceHighest else ObsidianSurface,
                    border = BorderStroke(
                        width = if (isActive) 1.5.dp else 1.dp,
                        color = if (isActive) CinemaAmber else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(tabCorner))
                        .clickable { onSelectTab(tab.id) }
                        .testTag("fm_tab_${tab.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(
                            start = if (dimens.isCompactPhone) 8.dp else 10.dp,
                            end = if (tabs.size > 1) 2.dp else if (dimens.isCompactPhone) 9.dp else 12.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (dimens.isCompactPhone) 5.dp else 6.dp)
                    ) {
                        Icon(
                            imageVector = sourceTypeIcon(tab.sourceType),
                            contentDescription = null,
                            tint = if (isActive) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(if (dimens.isCompactPhone) 14.dp else 16.dp)
                        )
                        Column(modifier = Modifier.widthIn(max = if (dimens.isCompactPhone) 104.dp else 128.dp)) {
                            Text(
                                text = tab.displayTitle,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                color = if (isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (tab.breadcrumbs.size > 1) {
                                Text(
                                    text = tab.sourceName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (tabs.size > 1) {
                            IconButton(
                                onClick = { onCloseTab(tab.id) },
                                modifier = Modifier.testTag("fm_tab_close_${tab.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.fm_close_tab),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(if (dimens.isCompactPhone) 14.dp else 16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        IconButton(
            onClick = onNewTabClick,
            modifier = Modifier.testTag("fm_new_tab_button")
        ) {
            Surface(
                shape = CircleShape,
                color = CinemaAmberContainer,
                border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.5f)),
                modifier = Modifier.size(if (dimens.isCompactPhone) 28.dp else 34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.fm_new_tab),
                        tint = CinemaAmber,
                        modifier = Modifier.size(if (dimens.isCompactPhone) 16.dp else 20.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectionTopAppBar(
    selectedCount: Int,
    selectedTotalBytes: Long,
    onCloseSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onInvertSelection: () -> Unit
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = ObsidianSurfaceElevated,
            titleContentColor = MaterialTheme.colorScheme.onSurface
        ),
        navigationIcon = {
            IconButton(
                onClick = onCloseSelection,
                modifier = Modifier.testTag("selection_close_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.fm_exit_selection)
                )
            }
        },
        title = {
            Column {
                Text(
                    text = stringResource(R.string.fm_selected_count, selectedCount),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = CinemaAmber
                )
                val sizeStr = FormatUtils.formatFileSize(selectedTotalBytes)
                if (sizeStr.isNotEmpty()) {
                    Text(
                        text = sizeStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        actions = {
            IconButton(
                onClick = onSelectAll,
                modifier = Modifier.testTag("selection_select_all_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.SelectAll,
                    contentDescription = stringResource(R.string.fm_select_all),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(
                onClick = onInvertSelection,
                modifier = Modifier.testTag("selection_invert_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = stringResource(R.string.fm_invert_selection),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    )
}

@Composable
fun SelectionBottomActionBar(
    selectedItems: List<FileManagerItem>,
    canWriteHere: Boolean,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onRename: (FileManagerItem) -> Unit,
    onDelete: () -> Unit,
    onCompressZip: () -> Unit,
    onExtractZip: (FileManagerItem) -> Unit,
    onOpenArchive: (FileManagerItem) -> Unit,
    onMoveToVault: () -> Unit,
    onDuplicate: (FileManagerItem) -> Unit,
    onShare: () -> Unit,
    onProperties: (FileManagerItem) -> Unit
) {
    var showMoreMenu by remember { mutableStateOf(false) }
    val singleItem = selectedItems.singleOrNull()
    val hasSelection = selectedItems.isNotEmpty()
    val allWritable = hasSelection && selectedItems.none { it.isReadOnly }
    val hasShareableFiles = selectedItems.any { !it.isDirectory }
    val isSingleArchive = singleItem != null && !singleItem.isDirectory && singleItem.isSupportedArchive
    val hasNonVaultWritableItems = allWritable && selectedItems.none { it.isEncryptedVault }

    Surface(
        color = ObsidianSurfaceElevated,
        tonalElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("selection_bottom_action_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SelectionActionTile(
                icon = Icons.Rounded.ContentCopy,
                label = stringResource(R.string.fm_action_copy),
                enabled = hasSelection,
                tint = CloudCyan,
                testTag = "sel_action_copy",
                onClick = onCopy
            )
            SelectionActionTile(
                icon = Icons.Rounded.ContentCut,
                label = stringResource(R.string.fm_action_cut),
                enabled = allWritable,
                tint = CinemaAmber,
                testTag = "sel_action_cut",
                onClick = onCut
            )
            SelectionActionTile(
                icon = Icons.Rounded.DriveFileRenameOutline,
                label = stringResource(R.string.fm_action_rename_short),
                enabled = singleItem != null && !singleItem.isReadOnly,
                tint = MaterialTheme.colorScheme.onSurface,
                testTag = "sel_action_rename",
                onClick = { singleItem?.let(onRename) }
            )
            SelectionActionTile(
                icon = Icons.Rounded.DeleteOutline,
                label = stringResource(R.string.action_delete),
                enabled = allWritable,
                tint = ReelCoral,
                testTag = "sel_action_delete",
                onClick = onDelete
            )
            Box {
                SelectionActionTile(
                    icon = Icons.Rounded.MoreVert,
                    label = stringResource(R.string.fm_action_more),
                    enabled = hasSelection,
                    tint = MaterialTheme.colorScheme.onSurface,
                    testTag = "sel_action_more",
                    onClick = { showMoreMenu = true }
                )
                DropdownMenu(
                    expanded = showMoreMenu,
                    onDismissRequest = { showMoreMenu = false },
                    containerColor = ObsidianSurfaceHighest
                ) {
                    if (hasNonVaultWritableItems) {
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
                                showMoreMenu = false
                                onMoveToVault()
                            }
                        )
                    }
                    if (canWriteHere) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.archive_create_action)) },
                            leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                onCompressZip()
                            }
                        )
                    }
                    if (isSingleArchive) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.archive_open_action)) },
                            leadingIcon = { Icon(Icons.Rounded.FolderZip, contentDescription = null, tint = CloudCyan) },
                            onClick = {
                                showMoreMenu = false
                                singleItem?.let(onOpenArchive)
                            }
                        )
                        if (canWriteHere) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.archive_extract_here_action)) },
                                leadingIcon = { Icon(Icons.Rounded.Unarchive, contentDescription = null) },
                                onClick = {
                                    showMoreMenu = false
                                    singleItem?.let(onExtractZip)
                                }
                            )
                        }
                    }
                    if (singleItem != null && !singleItem.isReadOnly) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.fm_action_duplicate)) },
                            leadingIcon = { Icon(Icons.Rounded.FileCopy, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                onDuplicate(singleItem)
                            }
                        )
                    }
                    if (hasShareableFiles) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_share)) },
                            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                onShare()
                            }
                        )
                    }
                    if (singleItem != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.fm_action_properties)) },
                            leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                onProperties(singleItem)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionActionTile(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val dimens = LocalDriveCineDimens.current
    val effectiveTint = if (enabled) tint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(if (dimens.isCompactPhone) 8.dp else 10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(
                horizontal = if (dimens.isCompactPhone) 6.dp else 8.dp,
                vertical = if (dimens.isCompactPhone) 4.dp else 6.dp
            )
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = effectiveTint,
            modifier = Modifier.size(dimens.iconMedium)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = effectiveTint,
            maxLines = 1
        )
    }
}

@Composable
fun ClipboardBanner(
    clipboard: FileClipboardState,
    canPasteHere: Boolean,
    onPasteHere: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isCut = clipboard.mode == ClipboardMode.CUT
    val accent = if (isCut) CinemaAmber else CloudCyan
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianSurfaceElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("clipboard_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (isCut) Icons.Rounded.ContentCut else Icons.Rounded.ContentCopy,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isCut) {
                        stringResource(R.string.fm_clipboard_cut_count, clipboard.count)
                    } else {
                        stringResource(R.string.fm_clipboard_copy_count, clipboard.count)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val preview = clipboard.items.firstOrNull()?.name.orEmpty()
                if (preview.isNotBlank()) {
                    Text(
                        text = if (clipboard.count > 1) "$preview ve +${clipboard.count - 1} öğe" else preview,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Button(
                onClick = onPasteHere,
                enabled = canPasteHere,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = ObsidianBase
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag("clipboard_paste_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentPaste,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.fm_action_paste),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            IconButton(
                onClick = onClear,
                modifier = Modifier.testTag("clipboard_clear_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.fm_clear_clipboard),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun TransferProgressBanner(
    progress: FileTransferProgress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!progress.isRunning) return
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianSurfaceElevated,
        border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.5f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("transfer_progress_banner")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${progress.operationLabel} (${progress.completedCount}/${progress.totalCount.coerceAtLeast(1)})",
                        style = MaterialTheme.typography.labelLarge,
                        color = CinemaAmber,
                        fontWeight = FontWeight.Bold
                    )
                    if (progress.currentItemName.isNotBlank()) {
                        Text(
                            text = progress.currentItemName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("transfer_cancel_button")
                ) {
                    Text(stringResource(R.string.action_cancel), color = ReelCoral)
                }
            }
            LinearProgressIndicator(
                progress = { progress.fraction },
                color = CinemaAmber,
                trackColor = ObsidianSurfaceHighest,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }
    }
}

@Composable
fun InternalStorageHeaderCard(
    stats: LocalStorageStats,
    mountedVolumes: List<MountedStorageVolume>,
    favoriteBookmarks: List<FavoriteFolderBookmark>,
    onRequestAllFilesAccess: () -> Unit,
    onOpenLocalQuickFolder: (subfolder: String, label: String) -> Unit,
    onOpenMountedVolume: (MountedStorageVolume) -> Unit,
    onOpenBookmark: (FavoriteFolderBookmark) -> Unit,
    onRemoveBookmark: (String) -> Unit,
    onImportFiles: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dimens = LocalDriveCineDimens.current
    Surface(
        shape = RoundedCornerShape(dimens.cardCorner),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (dimens.isCompactPhone) 10.dp else 12.dp,
                vertical = if (dimens.isCompactPhone) 3.dp else 4.dp
            )
            .testTag("internal_storage_header_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dimens.cardPadding),
            verticalArrangement = Arrangement.spacedBy(if (dimens.isCompactPhone) 7.dp else 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (dimens.isCompactPhone) 8.dp else 10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(if (dimens.isCompactPhone) 9.dp else 12.dp),
                    color = CinemaAmberContainer,
                    modifier = Modifier.size(if (dimens.isCompactPhone) 32.dp else 40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                            tint = CinemaAmber,
                            modifier = Modifier.size(dimens.iconMedium)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.fm_internal_storage_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (stats.hasAllFilesAccess) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = CloudCyan.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "Tam Erişim",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CloudCyan,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    val freeLabel = FormatUtils.formatFileSize(stats.freeBytes).ifEmpty { "-" }
                    val totalLabel = FormatUtils.formatFileSize(stats.totalBytes).ifEmpty { "-" }
                    Text(
                        text = stringResource(R.string.fm_storage_capacity_summary, freeLabel, totalLabel),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onImportFiles,
                    contentPadding = PaddingValues(
                        horizontal = if (dimens.isCompactPhone) 8.dp else 10.dp,
                        vertical = if (dimens.isCompactPhone) 4.dp else 6.dp
                    ),
                    modifier = Modifier.testTag("internal_import_files_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(dimens.iconSmall)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.fm_action_import_short),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            if (stats.totalBytes > 0L) {
                LinearProgressIndicator(
                    progress = { stats.usedFraction },
                    color = if (stats.usedFraction > 0.85f) ReelCoral else CinemaAmber,
                    trackColor = ObsidianSurfaceHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(dimens.storageBarHeight)
                        .clip(RoundedCornerShape(3.dp))
                )
            }

            if (!stats.hasAllFilesAccess) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CinemaAmberContainer.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("all_files_access_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Security,
                                contentDescription = null,
                                tint = CinemaAmber,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.fm_all_files_banner_title),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = CinemaAmber
                            )
                        }
                        Text(
                            text = stringResource(R.string.fm_all_files_banner_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Button(
                            onClick = onRequestAllFilesAccess,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CinemaAmber,
                                contentColor = ObsidianBase
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("grant_all_files_access_button")
                        ) {
                            Text(
                                text = stringResource(R.string.fm_all_files_grant_btn),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.fm_quick_folders_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(if (dimens.isCompactPhone) 6.dp else 8.dp)
                ) {
                    val shortcuts = listOf(
                        Triple("Download", "İndirilenler", Icons.Rounded.Download),
                        Triple("Documents", "Belgeler", Icons.Rounded.Description),
                        Triple("Movies", "Filmler", Icons.Rounded.Movie),
                        Triple("DCIM", "Kamera (DCIM)", Icons.Rounded.PhotoCamera),
                        Triple("Pictures", "Resimler", Icons.Rounded.Image),
                        Triple("Music", "Müzik", Icons.Rounded.MusicNote)
                    )
                    items(shortcuts) { (folder, label, icon) ->
                        Surface(
                            onClick = { onOpenLocalQuickFolder(folder, label) },
                            shape = RoundedCornerShape(if (dimens.isCompactPhone) 8.dp else 10.dp),
                            color = ObsidianSurfaceElevated,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("local_quick_folder_$folder")
                        ) {
                            Row(
                                modifier = Modifier.padding(
                                    horizontal = if (dimens.isCompactPhone) 8.dp else 10.dp,
                                    vertical = if (dimens.isCompactPhone) 6.dp else 8.dp
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(if (dimens.isCompactPhone) 5.dp else 6.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = CloudCyan,
                                    modifier = Modifier.size(if (dimens.isCompactPhone) 14.dp else 16.dp)
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            if (mountedVolumes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.fm_mounted_usb_section),
                        style = MaterialTheme.typography.labelSmall,
                        color = CinemaAmber
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(mountedVolumes, key = { it.id }) { vol ->
                            Surface(
                                onClick = { onOpenMountedVolume(vol) },
                                shape = RoundedCornerShape(10.dp),
                                color = CinemaAmberContainer.copy(alpha = 0.4f),
                                border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("mounted_usb_chip_${vol.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Usb,
                                        contentDescription = null,
                                        tint = CinemaAmber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Column {
                                        Text(
                                            text = vol.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = CinemaAmber,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (vol.totalBytes > 0L) {
                                            Text(
                                                text = "${FormatUtils.formatFileSize(vol.freeBytes)} boş",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (favoriteBookmarks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.fm_favorites_section),
                        style = MaterialTheme.typography.labelSmall,
                        color = CloudCyan
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(favoriteBookmarks, key = { it.id }) { bm ->
                            Surface(
                                onClick = { onOpenBookmark(bm) },
                                shape = RoundedCornerShape(10.dp),
                                color = ObsidianSurfaceElevated,
                                border = BorderStroke(1.dp, CloudCyan.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("favorite_bookmark_${bm.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 10.dp, end = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bookmark,
                                        contentDescription = null,
                                        tint = CloudCyan,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = bm.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 120.dp)
                                    )
                                    IconButton(
                                        onClick = { onRemoveBookmark(bm.id) },
                                        modifier = Modifier.testTag("remove_bookmark_${bm.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.fm_bookmark_remove),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NewTabPickerSheetContent(
    isGoogleDriveConnected: Boolean,
    savedSources: List<MediaSourceConfig>,
    mountedVolumes: List<MountedStorageVolume>,
    mountedDirectUsbSources: List<MediaSourceConfig>,
    favoriteBookmarks: List<FavoriteFolderBookmark>,
    onOpenSourceTab: (String) -> Unit,
    onOpenMountedVolumeTab: (MountedStorageVolume) -> Unit,
    onOpenBookmark: (FavoriteFolderBookmark) -> Unit,
    onDuplicateCurrentTab: () -> Unit,
    onLinkSafFolder: () -> Unit,
    onOpenSourcesManager: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .testTag("new_tab_picker_sheet"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.fm_new_tab_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
        }

        item {
            NewTabOptionRow(
                icon = Icons.Rounded.PhoneAndroid,
                accent = CinemaAmber,
                title = stringResource(R.string.fm_internal_storage_title),
                subtitle = stringResource(R.string.fm_internal_storage_subtitle),
                testTag = "new_tab_local_storage",
                onClick = { onOpenSourceTab(MediaSourceConfig.LOCAL_DEVICE_ID) }
            )
        }

        item {
            NewTabOptionRow(
                icon = Icons.Rounded.Tab,
                accent = CloudCyan,
                title = stringResource(R.string.fm_duplicate_current_tab),
                subtitle = stringResource(R.string.fm_duplicate_current_tab_desc),
                testTag = "new_tab_duplicate",
                onClick = onDuplicateCurrentTab
            )
        }

        item {
            NewTabOptionRow(
                icon = Icons.Rounded.FolderOpen,
                accent = CloudCyan,
                title = stringResource(R.string.fm_link_device_folder),
                subtitle = "Download, Documents, DCIM veya SD Kart bağla",
                testTag = "new_tab_link_saf",
                onClick = onLinkSafFolder
            )
        }

        if (isGoogleDriveConnected) {
            item {
                NewTabOptionRow(
                    icon = Icons.Rounded.Cloud,
                    accent = CinemaAmber,
                    title = "Google Drive",
                    subtitle = "Drive'ım dosyalarını yeni sekmede aç",
                    testTag = "new_tab_google_drive",
                    onClick = { onOpenSourceTab(MediaSourceConfig.GOOGLE_DRIVE_ID) }
                )
            }
        }

        if (mountedVolumes.isNotEmpty()) {
            item {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                Text(
                    text = stringResource(R.string.fm_mounted_usb_section),
                    style = MaterialTheme.typography.labelMedium,
                    color = CinemaAmber
                )
            }
            items(mountedVolumes, key = { it.id }) { vol ->
                NewTabOptionRow(
                    icon = Icons.Rounded.Usb,
                    accent = CinemaAmber,
                    title = vol.name,
                    subtitle = vol.rootPath,
                    testTag = "new_tab_mounted_usb_${vol.id}",
                    onClick = { onOpenMountedVolumeTab(vol) }
                )
            }
        }

        if (favoriteBookmarks.isNotEmpty()) {
            item {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                Text(
                    text = stringResource(R.string.fm_favorites_section),
                    style = MaterialTheme.typography.labelMedium,
                    color = CloudCyan
                )
            }
            items(favoriteBookmarks, key = { it.id }) { bm ->
                NewTabOptionRow(
                    icon = Icons.Rounded.Bookmark,
                    accent = CloudCyan,
                    title = bm.name,
                    subtitle = bm.sourceName,
                    testTag = "new_tab_bookmark_${bm.id}",
                    onClick = { onOpenBookmark(bm) }
                )
            }
        }

        val extraSources = savedSources + mountedDirectUsbSources
        if (extraSources.isNotEmpty()) {
            item {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                Text(
                    text = stringResource(R.string.fm_linked_sources_section),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(extraSources, key = { it.id }) { src ->
                NewTabOptionRow(
                    icon = sourceTypeIcon(src.type),
                    accent = sourceTypeAccent(src.type),
                    title = src.name,
                    subtitle = src.subtitleLabel,
                    testTag = "new_tab_src_${src.id}",
                    onClick = { onOpenSourceTab(src.id) }
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedButton(
                onClick = onOpenSourcesManager,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_tab_open_sources_button")
            ) {
                Text(stringResource(R.string.fm_manage_all_sources))
            }
        }
    }
}

@Composable
private fun NewTabOptionRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accent.copy(alpha = 0.14f),
                modifier = Modifier.size(38.dp)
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
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun CompressZipDialog(
    defaultName: String,
    itemCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by rememberSaveable(defaultName) { mutableStateOf(defaultName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated,
        icon = { Icon(Icons.Rounded.FolderZip, contentDescription = null, tint = CinemaAmber) },
        title = { Text(stringResource(R.string.fm_zip_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.fm_zip_dialog_desc, itemCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.fm_zip_name_label)) },
                    suffix = { Text(".zip") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("zip_name_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim().ifBlank { "Arsiv" }) },
                enabled = name.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CinemaAmber,
                    contentColor = ObsidianBase
                ),
                modifier = Modifier.testTag("zip_confirm_button")
            ) {
                Text(stringResource(R.string.fm_action_compress_short), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun ItemPropertiesDialog(
    info: ItemPropertiesInfo,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated,
        icon = {
            Icon(
                imageVector = if (info.item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Info,
                contentDescription = null,
                tint = CinemaAmber
            )
        },
        title = { Text(stringResource(R.string.fm_action_properties)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PropertyLine("Ad", info.item.name)
                PropertyLine("Konum", info.locationLabel)
                PropertyLine("Tür", if (info.item.isDirectory) "Klasör" else info.item.mimeType)
                PropertyLine(
                    "Boyut",
                    FormatUtils.formatFileSize(info.resolvedSizeBytes).ifEmpty { "0 B" }
                )
                if (info.item.isDirectory && (info.folderFileCount != null || info.folderSubdirCount != null)) {
                    PropertyLine(
                        "İçerik",
                        "${info.folderFileCount ?: 0} dosya, ${info.folderSubdirCount ?: 0} alt klasör"
                    )
                }
                if (!info.item.modifiedTime.isNullOrBlank()) {
                    PropertyLine("Değiştirilme", FormatUtils.formatShortDate(info.item.modifiedTime))
                }
                if (!info.permissionsLabel.isNullOrBlank()) {
                    PropertyLine("İzinler", info.permissionsLabel)
                }
                if (!info.sha256Checksum.isNullOrBlank()) {
                    PropertyLine("SHA-256 Özeti", info.sha256Checksum)
                }
                PropertyLine("Yol / Kimlik", info.pathOrId)
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("properties_close_button")
            ) {
                Text("Tamam")
            }
        }
    )
}

@Composable
private fun PropertyLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = CinemaAmber
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}
