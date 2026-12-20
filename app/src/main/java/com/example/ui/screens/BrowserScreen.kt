package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.R
import com.example.data.cache.ThumbnailBatchProgress
import com.example.data.model.BrowserTab
import com.example.data.model.DriveDocument
import com.example.data.model.DriveFolder
import com.example.data.model.DriveImage
import com.example.data.model.DriveUser
import com.example.data.model.DriveVideo
import com.example.data.model.FavoriteFolderBookmark
import com.example.data.model.FileClipboardState
import com.example.data.model.FileFilterMode
import com.example.data.model.FileManagerItem
import com.example.data.model.FileManagerTab
import com.example.data.model.FileTransferProgress
import com.example.data.model.FolderBreadcrumb
import com.example.data.model.FolderCoverState
import com.example.data.model.ItemPropertiesInfo
import com.example.data.model.LocalStorageStats
import com.example.data.model.MediaSourceConfig
import com.example.data.model.MediaSourceType
import com.example.data.model.MountedStorageVolume
import com.example.data.model.SortOrder
import com.example.data.model.ThumbnailState
import com.example.data.sources.usb.DirectUsbDeviceUi
import com.example.data.sources.usb.UsbDiskPartition
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaAmberContainer
import com.example.ui.theme.CloudCyan
import com.example.ui.theme.LocalDriveCineDimens
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ReelCoral
import com.example.ui.util.FormatUtils
import com.example.ui.viewmodel.BrowserUiState
import com.example.ui.viewmodel.CreateArchiveOptions
import com.example.ui.viewmodel.DriveCineViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    user: DriveUser,
    isGoogleDriveConnected: Boolean,
    browserState: BrowserUiState,
    thumbnailStates: Map<String, ThumbnailState>,
    folderCoverStates: Map<String, FolderCoverState>,
    batchThumbProgress: ThumbnailBatchProgress,
    savedPositions: Map<String, Long>,
    savedSources: List<MediaSourceConfig>,
    directUsbDevices: List<DirectUsbDeviceUi>,
    mountedDirectUsbSources: List<MediaSourceConfig>,
    savedUsbPasswordKeys: Set<String>,
    hasUsbTreePermission: (String) -> Boolean,
    isGridView: Boolean,
    gridColumns: Int,
    useExternalPlayer: Boolean,
    sortOrder: SortOrder,
    onSelectTab: (BrowserTab) -> Unit,
    onOpenFolder: (DriveFolder) -> Unit,
    onRequestFolderCover: (DriveFolder) -> Unit,
    onNavigateBreadcrumb: (Int) -> Unit,
    onNavigateUp: () -> Unit,
    onOpenVideo: (DriveVideo) -> Unit,
    onOpenImage: (DriveImage) -> Unit,
    onOpenDocument: (DriveDocument) -> Unit,
    onShareDocument: (DriveDocument) -> Unit,
    onSelectFileFilter: (FileFilterMode) -> Unit,
    onCreateNewDocument: (String, String) -> Unit,
    onCreateNewFolder: (String) -> Unit,
    onRenameDocument: (DriveDocument, String) -> Unit,
    onDeleteDocument: (DriveDocument) -> Unit,
    onRequestThumbnail: (DriveVideo) -> Unit,
    onRequestImageThumbnail: (DriveImage) -> Unit,
    onStartGenerateAllThumbnails: () -> Unit,
    onStopGenerateAllThumbnails: () -> Unit,
    onToggleSearch: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectSortOrder: (SortOrder) -> Unit,
    onSetGridView: (Boolean) -> Unit,
    onSetGridColumns: (Int) -> Unit,
    onSetUseExternalPlayer: (Boolean) -> Unit,
    onConnectGoogleDrive: () -> Unit,
    onSelectSource: (String) -> Unit,
    onSaveSource: (MediaSourceConfig) -> Unit,
    onDeleteSource: (String) -> Unit,
    onTestSource: suspend (MediaSourceConfig) -> Result<String>,
    onAddInternalStorageTreeUri: (Uri, Int) -> Unit,
    onOpenPickedInternalMedia: (List<Uri>) -> Unit,
    onRefreshDirectUsbDevices: () -> Unit,
    onScanDirectUsbDevice: (String) -> Unit,
    onGetSavedUsbPassword: (Int, Int, UsbDiskPartition) -> String?,
    onForgetSavedUsbPassword: (Int, Int, UsbDiskPartition) -> Unit,
    onUnlockAndMountDirectUsb: suspend (String, UsbDiskPartition, String?, Boolean) -> Result<String>,
    onUnmountDirectUsbSource: (String) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onClearThumbnailCache: () -> Unit,
    onSignOut: () -> Unit,
    onConsumeSnackbar: () -> Unit,
    tabs: List<FileManagerTab>,
    activeTabId: String,
    selectedItemKeys: Set<String>,
    selectedItems: List<FileManagerItem>,
    isSelectionMode: Boolean,
    clipboard: FileClipboardState?,
    transferProgress: FileTransferProgress,
    localStorageStats: LocalStorageStats,
    itemProperties: ItemPropertiesInfo?,
    showHiddenFiles: Boolean,
    onSwitchFileTab: (String) -> Unit,
    onOpenNewFileTab: (String) -> Unit,
    onDuplicateCurrentTab: () -> Unit,
    onOpenFolderInNewTab: (DriveFolder) -> Unit,
    onCloseFileTab: (String) -> Unit,
    onToggleSelectionMode: () -> Unit,
    onToggleItemSelection: (String) -> Unit,
    onClearSelection: () -> Unit,
    onSelectAllVisible: () -> Unit,
    onInvertSelection: () -> Unit,
    onBuildFolderItem: (DriveFolder) -> FileManagerItem,
    onBuildVideoItem: (DriveVideo) -> FileManagerItem,
    onBuildImageItem: (DriveImage) -> FileManagerItem,
    onBuildDocumentItem: (DriveDocument) -> FileManagerItem,
    onCopySelected: () -> Unit,
    onCutSelected: () -> Unit,
    onCopySingleItem: (FileManagerItem) -> Unit,
    onCutSingleItem: (FileManagerItem) -> Unit,
    onClearClipboard: () -> Unit,
    onCancelTransfer: () -> Unit,
    onPasteClipboardHere: () -> Unit,
    onRenameManagedItem: (FileManagerItem, String) -> Unit,
    onDeleteSelectedItems: () -> Unit,
    onDeleteSingleItem: (FileManagerItem) -> Unit,
    onDuplicateManagedItem: (FileManagerItem) -> Unit,
    onCompressSelectedToZip: (String) -> Unit,
    onExtractZipItem: (FileManagerItem) -> Unit,
    onImportFilesClick: () -> Unit,
    onQuickLinkSafFolder: (String) -> Unit,
    onPickCustomSafFolder: () -> Unit,
    onOpenProperties: (FileManagerItem) -> Unit,
    onDismissProperties: () -> Unit,
    onShareSelectedItems: () -> Unit,
    onToggleShowHiddenFiles: () -> Unit,
    mountedRemovableVolumes: List<MountedStorageVolume>,
    favoriteBookmarks: List<FavoriteFolderBookmark>,
    isCurrentFolderBookmarked: Boolean,
    canCreateEncryptedFolderHere: Boolean,
    onRequestAllFilesAccess: () -> Unit,
    onOpenLocalQuickFolder: (subfolder: String, label: String) -> Unit,
    onOpenMountedVolume: (MountedStorageVolume, Boolean) -> Unit,
    onToggleBookmarkCurrentFolder: () -> Unit,
    onOpenBookmark: (FavoriteFolderBookmark) -> Unit,
    onRemoveBookmark: (String) -> Unit,
    onCreateEncryptedFolder: (name: String, password: String, rememberPassword: Boolean) -> Unit,
    onMoveItemsToVault: (List<FileManagerItem>) -> Unit,
    onOpenArchiveItem: (FileManagerItem) -> Unit,
    onCreateArchive: (CreateArchiveOptions) -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showSortMenu by remember { mutableStateOf(false) }
    var showAccountSheet by remember { mutableStateOf(false) }
    var showGridSizeSheet by remember { mutableStateOf(false) }
    var showCreateNewSheet by remember { mutableStateOf(false) }
    var showNewTabSheet by remember { mutableStateOf(false) }
    var showCreateDocDialog by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showCreateVaultDialog by remember { mutableStateOf(false) }
    var showCompressZipDialog by remember { mutableStateOf(false) }
    var showDeleteMultiConfirm by remember { mutableStateOf(false) }
    var renamingDoc by remember { mutableStateOf<DriveDocument?>(null) }
    var deletingDoc by remember { mutableStateOf<DriveDocument?>(null) }
    var detailsDoc by remember { mutableStateOf<DriveDocument?>(null) }
    var renamingItem by remember { mutableStateOf<FileManagerItem?>(null) }
    var deletingSingleItem by remember { mutableStateOf<FileManagerItem?>(null) }
    val isSourceReadOnly = !browserState.canCreateInCurrentFolder

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        onStartGenerateAllThumbnails()
    }

    val triggerGenerateAllThumbnails: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onStartGenerateAllThumbnails()
        }
    }

    LaunchedEffect(browserState.snackbarMessage) {
        val msg = browserState.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            onConsumeSnackbar()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val dimens = LocalDriveCineDimens.current
        val useNavigationRail = maxWidth >= 720.dp
        val userColumns = gridColumns.coerceIn(2, 5)
        val adaptiveColumns = when {
            maxWidth >= 900.dp -> (userColumns + 2).coerceAtMost(7)
            maxWidth >= 600.dp -> (userColumns + 1).coerceAtMost(6)
            else -> userColumns
        }
        val mediaColumns = if (isGridView) adaptiveColumns else 1
        val folderColumns = adaptiveColumns.coerceAtLeast(2)
        val isCompactCards = adaptiveColumns >= 3
        val isUltraCompactCards = adaptiveColumns >= 4
        val gridSpacing = if (dimens.isCompactPhone) 6.dp else if (isCompactCards) 8.dp else 12.dp
        val horizontalGridPadding = if (dimens.isCompactPhone) 10.dp else if (isCompactCards) 12.dp else 16.dp

        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBase)
        ) {
            if (useNavigationRail) {
                DriveNavigationRail(
                    activeTab = browserState.activeTab,
                    onSelectTab = onSelectTab
                )
            }

            Scaffold(
                containerColor = ObsidianBase,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                floatingActionButton = {
                    if (browserState.canCreateInCurrentFolder && !isSelectionMode) {
                        if (dimens.isCompactPhone) {
                            SmallFloatingActionButton(
                                onClick = { showCreateNewSheet = true },
                                containerColor = CinemaAmber,
                                contentColor = ObsidianBase,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("create_new_fab")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(R.string.action_create_new),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            FloatingActionButton(
                                onClick = { showCreateNewSheet = true },
                                containerColor = CinemaAmber,
                                contentColor = ObsidianBase,
                                modifier = Modifier.testTag("create_new_fab")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(R.string.action_create_new)
                                )
                            }
                        }
                    }
                },
                topBar = {
                    if (isSelectionMode && browserState.activeTab != BrowserTab.SOURCES) {
                        val totalBytes = remember(selectedItems) {
                            selectedItems.sumOf { it.sizeBytes.coerceAtLeast(0L) }
                        }
                        SelectionTopAppBar(
                            selectedCount = selectedItemKeys.size,
                            selectedTotalBytes = totalBytes,
                            onCloseSelection = onClearSelection,
                            onSelectAll = onSelectAllVisible,
                            onInvertSelection = onInvertSelection
                        )
                    } else {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = ObsidianBase,
                                titleContentColor = MaterialTheme.colorScheme.onBackground
                            ),
                            navigationIcon = {
                                if (browserState.activeTab != BrowserTab.SOURCES &&
                                    (browserState.isSearchActive || browserState.breadcrumbs.size > 1)
                                ) {
                                    IconButton(
                                        onClick = onNavigateUp,
                                        modifier = Modifier.testTag("top_back_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = stringResource(R.string.action_up_folder)
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier.padding(
                                            start = if (dimens.isCompactPhone) 8.dp else 12.dp,
                                            end = 4.dp
                                        ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Image(
                                            painter = painterResource(id = R.drawable.ic_file_manager_launcher_1797649111720),
                                            contentDescription = stringResource(R.string.app_name),
                                            modifier = Modifier
                                                .size(dimens.brandLogoSize)
                                                .clip(RoundedCornerShape(if (dimens.isCompactPhone) 6.dp else 8.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                    }
                                }
                            },
                        title = {
                            if (browserState.activeTab == BrowserTab.SOURCES) {
                                Column {
                                    Text(
                                        text = stringResource(R.string.nav_sources),
                                        style = MaterialTheme.typography.titleLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Google Drive • WebDAV • NAS • Dahili • USB",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else if (browserState.isSearchActive) {
                                OutlinedTextField(
                                    value = browserState.searchQuery,
                                    onValueChange = onSearchQueryChange,
                                    placeholder = {
                                        Text(
                                            text = stringResource(R.string.search_placeholder),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = CinemaAmber,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                        focusedContainerColor = ObsidianSurface,
                                        unfocusedContainerColor = ObsidianSurface
                                    ),
                                    trailingIcon = {
                                        if (browserState.searchQuery.isNotEmpty()) {
                                            IconButton(
                                                onClick = { onSearchQueryChange("") },
                                                modifier = Modifier.testTag("clear_search_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = stringResource(R.string.search_clear)
                                                )
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("search_input")
                                )
                            } else {
                                Column {
                                    Text(
                                        text = browserState.breadcrumbs.lastOrNull()?.name
                                            ?: stringResource(R.string.app_name),
                                        style = MaterialTheme.typography.titleLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!browserState.isLoading && browserState.errorMessage == null) {
                                        val parts = buildList {
                                            if (browserState.folders.isNotEmpty()) {
                                                add(stringResource(R.string.folders_count_fmt, browserState.folders.size))
                                            }
                                            if (browserState.documents.isNotEmpty()) {
                                                add(stringResource(R.string.documents_count_fmt, browserState.documents.size))
                                            }
                                            if (browserState.videos.isNotEmpty()) {
                                                add(stringResource(R.string.videos_count_fmt, browserState.videos.size))
                                            }
                                            if (browserState.images.isNotEmpty()) {
                                                add(stringResource(R.string.images_count_fmt, browserState.images.size))
                                            }
                                        }
                                        if (parts.isNotEmpty()) {
                                            Text(
                                                text = parts.joinToString(" • "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        actions = {
                            if (browserState.activeTab != BrowserTab.SOURCES) {
                                if (!browserState.isSearchActive) {
                                    if (browserState.activeTab == BrowserTab.FOLDERS) {
                                        IconButton(
                                            onClick = onToggleBookmarkCurrentFolder,
                                            modifier = Modifier.testTag("toggle_bookmark_button")
                                        ) {
                                            Icon(
                                                imageVector = if (isCurrentFolderBookmarked) {
                                                    Icons.Rounded.Bookmark
                                                } else {
                                                    Icons.Rounded.BookmarkBorder
                                                },
                                                contentDescription = stringResource(
                                                    if (isCurrentFolderBookmarked) R.string.fm_bookmark_remove
                                                    else R.string.fm_bookmark_add
                                                ),
                                                tint = if (isCurrentFolderBookmarked) CinemaAmber else MaterialTheme.colorScheme.onBackground
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = onToggleSelectionMode,
                                        modifier = Modifier.testTag("toggle_select_mode_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Checklist,
                                            contentDescription = stringResource(R.string.fm_toggle_select_mode),
                                            tint = MaterialTheme.colorScheme.onBackground
                                        )
                                    }

                                    IconButton(
                                        onClick = { onToggleSearch(true) },
                                        modifier = Modifier.testTag("open_search_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = stringResource(R.string.search_placeholder)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { showGridSizeSheet = true },
                                    modifier = Modifier.testTag("grid_size_button")
                                ) {
                                    Icon(
                                        imageVector = if (isGridView) {
                                            Icons.Rounded.GridView
                                        } else {
                                            Icons.AutoMirrored.Rounded.ViewList
                                        },
                                        contentDescription = stringResource(R.string.action_grid_size)
                                    )
                                }

                                Box {
                                    IconButton(
                                        onClick = { showSortMenu = true },
                                        modifier = Modifier.testTag("sort_menu_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Sort,
                                            contentDescription = stringResource(R.string.action_sort)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showSortMenu,
                                        onDismissRequest = { showSortMenu = false },
                                        containerColor = ObsidianSurfaceElevated
                                    ) {
                                        SortMenuOption(
                                            label = stringResource(R.string.sort_modified_desc),
                                            selected = sortOrder == SortOrder.MODIFIED_DESC,
                                            onClick = {
                                                showSortMenu = false
                                                onSelectSortOrder(SortOrder.MODIFIED_DESC)
                                            }
                                        )
                                        SortMenuOption(
                                            label = stringResource(R.string.sort_name_asc),
                                            selected = sortOrder == SortOrder.NAME_ASC,
                                            onClick = {
                                                showSortMenu = false
                                                onSelectSortOrder(SortOrder.NAME_ASC)
                                            }
                                        )
                                        SortMenuOption(
                                            label = stringResource(R.string.sort_size_desc),
                                            selected = sortOrder == SortOrder.SIZE_DESC,
                                            onClick = {
                                                showSortMenu = false
                                                onSelectSortOrder(SortOrder.SIZE_DESC)
                                            }
                                        )
                                        SortMenuOption(
                                            label = stringResource(R.string.sort_type_asc),
                                            selected = sortOrder == SortOrder.TYPE_ASC,
                                            onClick = {
                                                showSortMenu = false
                                                onSelectSortOrder(SortOrder.TYPE_ASC)
                                            }
                                        )
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(R.string.fm_show_hidden_files),
                                                    color = if (showHiddenFiles) CinemaAmber else MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = if (showHiddenFiles) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                                    contentDescription = null,
                                                    tint = if (showHiddenFiles) CinemaAmber else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            },
                                            onClick = {
                                                showSortMenu = false
                                                onToggleShowHiddenFiles()
                                            }
                                        )
                                    }
                                }
                            }

                            IconButton(
                                onClick = { showAccountSheet = true },
                                modifier = Modifier.testTag("account_button")
                            ) {
                                if (!user.photoLink.isNullOrBlank()) {
                                    AsyncImage(
                                        model = user.photoLink,
                                        contentDescription = stringResource(R.string.action_account),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                    )
                                } else {
                                    Surface(
                                        shape = CircleShape,
                                        color = CinemaAmberContainer,
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Person,
                                                contentDescription = stringResource(R.string.action_account),
                                                tint = CinemaAmber,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    )
                    }
                },
                bottomBar = {
                    if (isSelectionMode && browserState.activeTab != BrowserTab.SOURCES) {
                        SelectionBottomActionBar(
                            selectedItems = selectedItems,
                            canWriteHere = browserState.canCreateInCurrentFolder,
                            onCopy = onCopySelected,
                            onCut = onCutSelected,
                            onRename = { item -> renamingItem = item },
                            onDelete = {
                                if (selectedItems.size == 1) {
                                    deletingSingleItem = selectedItems.first()
                                } else if (selectedItems.isNotEmpty()) {
                                    showDeleteMultiConfirm = true
                                }
                            },
                            onCompressZip = { showCompressZipDialog = true },
                            onExtractZip = onExtractZipItem,
                            onOpenArchive = onOpenArchiveItem,
                            onMoveToVault = { onMoveItemsToVault(selectedItems) },
                            onDuplicate = onDuplicateManagedItem,
                            onShare = onShareSelectedItems,
                            onProperties = onOpenProperties
                        )
                    } else if (!useNavigationRail) {
                        DriveNavigationBar(
                            activeTab = browserState.activeTab,
                            onSelectTab = onSelectTab
                        )
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (browserState.activeTab == BrowserTab.SOURCES) {
                        SourcesManagerContent(
                            user = user,
                            isGoogleDriveConnected = isGoogleDriveConnected,
                            activeSourceId = browserState.activeSourceId,
                            localStorageStats = localStorageStats,
                            mountedRemovableVolumes = mountedRemovableVolumes,
                            savedSources = savedSources,
                            directUsbDevices = directUsbDevices,
                            mountedDirectUsbSources = mountedDirectUsbSources,
                            savedUsbPasswordKeys = savedUsbPasswordKeys,
                            hasUsbTreePermission = hasUsbTreePermission,
                            onRequestAllFilesAccess = onRequestAllFilesAccess,
                            onOpenMountedVolume = { vol -> onOpenMountedVolume(vol, false) },
                            onConnectGoogleDrive = onConnectGoogleDrive,
                            onSelectSource = onSelectSource,
                            onSaveSource = onSaveSource,
                            onDeleteSource = onDeleteSource,
                            onTestSource = onTestSource,
                            onAddInternalStorageTreeUri = onAddInternalStorageTreeUri,
                            onOpenPickedInternalMedia = onOpenPickedInternalMedia,
                            onRefreshDirectUsbDevices = onRefreshDirectUsbDevices,
                            onScanDirectUsbDevice = onScanDirectUsbDevice,
                            onGetSavedUsbPassword = onGetSavedUsbPassword,
                            onForgetSavedUsbPassword = onForgetSavedUsbPassword,
                            onUnlockAndMountDirectUsb = onUnlockAndMountDirectUsb,
                            onUnmountDirectUsbSource = onUnmountDirectUsbSource
                        )
                    } else {
                        if (browserState.activeTab == BrowserTab.FOLDERS) {
                            MultiTabBar(
                                tabs = tabs,
                                activeTabId = activeTabId,
                                onSelectTab = onSwitchFileTab,
                                onCloseTab = onCloseFileTab,
                                onNewTabClick = { showNewTabSheet = true }
                            )
                        }

                        TransferProgressBanner(
                            progress = transferProgress,
                            onCancel = onCancelTransfer
                        )

                        clipboard?.let { clip ->
                            ClipboardBanner(
                                clipboard = clip,
                                canPasteHere = browserState.canCreateInCurrentFolder,
                                onPasteHere = onPasteClipboardHere,
                                onClear = onClearClipboard
                            )
                        }

                        AnimatedVisibility(
                            visible = !browserState.isSearchActive &&
                                browserState.activeTab == BrowserTab.FOLDERS &&
                                browserState.activeSourceType == MediaSourceType.LOCAL_DEVICE_STORAGE &&
                                browserState.breadcrumbs.size <= 1
                        ) {
                            InternalStorageHeaderCard(
                                stats = localStorageStats,
                                mountedVolumes = mountedRemovableVolumes,
                                favoriteBookmarks = favoriteBookmarks,
                                onRequestAllFilesAccess = onRequestAllFilesAccess,
                                onOpenLocalQuickFolder = onOpenLocalQuickFolder,
                                onOpenMountedVolume = { vol -> onOpenMountedVolume(vol, false) },
                                onOpenBookmark = onOpenBookmark,
                                onRemoveBookmark = onRemoveBookmark,
                                onImportFiles = onImportFilesClick
                            )
                        }

                        AnimatedVisibility(
                            visible = !browserState.isSearchActive &&
                                browserState.activeTab != BrowserTab.ALL_VIDEOS &&
                                browserState.breadcrumbs.size > 1
                        ) {
                            BreadcrumbStrip(
                                breadcrumbs = browserState.breadcrumbs,
                                onSelect = onNavigateBreadcrumb
                            )
                        }

                        val hasAnyContent = browserState.folders.isNotEmpty() ||
                            browserState.documents.isNotEmpty() ||
                            browserState.videos.isNotEmpty() ||
                            browserState.images.isNotEmpty()

                        val hasVisualMediaOrFolders = browserState.folders.isNotEmpty() ||
                            browserState.videos.isNotEmpty() ||
                            browserState.images.isNotEmpty()

                        val showFilterStrip = !browserState.isLoading &&
                            browserState.errorMessage == null &&
                            browserState.activeTab != BrowserTab.ALL_VIDEOS &&
                            (browserState.documents.isNotEmpty() ||
                                browserState.videos.isNotEmpty() ||
                                browserState.images.isNotEmpty())

                        val showThumbBatchBar = batchThumbProgress.isRunning ||
                            (!browserState.isLoading &&
                                browserState.errorMessage == null &&
                                hasVisualMediaOrFolders)

                        AnimatedVisibility(visible = showFilterStrip || showThumbBatchBar) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        end = if (dimens.isCompactPhone) dimens.screenHorizontalPadding else 14.dp
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.End
                            ) {
                                if (showFilterStrip) {
                                    FileFilterStrip(
                                        selectedMode = browserState.fileFilterMode,
                                        documentsCount = browserState.documents.size,
                                        videosCount = browserState.videos.size,
                                        imagesCount = browserState.images.size,
                                        onSelectMode = onSelectFileFilter,
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    Spacer(modifier = Modifier.weight(1f))
                                }

                                if (showThumbBatchBar) {
                                    FolderThumbnailBatchBar(
                                        progress = batchThumbProgress,
                                        onStart = triggerGenerateAllThumbnails,
                                        onStop = onStopGenerateAllThumbnails
                                    )
                                }
                            }
                        }

                        val showFoldersSection = browserState.folders.isNotEmpty() &&
                            browserState.fileFilterMode == FileFilterMode.ALL
                        val showDocumentsSection = browserState.documents.isNotEmpty() &&
                            (browserState.fileFilterMode == FileFilterMode.ALL ||
                                browserState.fileFilterMode == FileFilterMode.DOCUMENTS)
                        val showVideosSection = browserState.videos.isNotEmpty() &&
                            (browserState.fileFilterMode == FileFilterMode.ALL ||
                                browserState.fileFilterMode == FileFilterMode.VIDEOS)
                        val showImagesSection = browserState.images.isNotEmpty() &&
                            (browserState.fileFilterMode == FileFilterMode.ALL ||
                                browserState.fileFilterMode == FileFilterMode.IMAGES)
                        val hasVisibleFilteredContent = showFoldersSection ||
                            showDocumentsSection ||
                            showVideosSection ||
                            showImagesSection

                        when {
                            browserState.isLoading -> {
                                BrowserLoadingState()
                            }
                            browserState.errorMessage != null -> {
                                BrowserErrorState(
                                    message = browserState.errorMessage,
                                    onRetry = onRefresh
                                )
                            }
                            !hasAnyContent -> {
                                BrowserEmptyState(
                                    isSearch = browserState.isSearchActive,
                                    onRefresh = onRefresh
                                )
                            }
                            !hasVisibleFilteredContent -> {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.padding(24.dp)
                                    ) {
                                        Text(
                                            text = "Bu filtrede dosya yok",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        OutlinedButton(onClick = { onSelectFileFilter(FileFilterMode.ALL) }) {
                                            Text(stringResource(R.string.filter_all))
                                        }
                                    }
                                }
                            }
                            else -> {
                                val gridColumnCount = maxOf(mediaColumns, folderColumns)
                                val gridState = rememberLazyGridState()
                                val currentLocationKey = remember(
                                    browserState.activeSourceId,
                                    browserState.activeTab,
                                    browserState.breadcrumbs,
                                    browserState.isSearchActive,
                                    browserState.searchQuery,
                                    browserState.fileFilterMode,
                                    sortOrder
                                ) {
                                    "${browserState.activeSourceId}_${browserState.activeTab}_${browserState.breadcrumbs.lastOrNull()?.id}_${browserState.isSearchActive}_${browserState.searchQuery}_${browserState.fileFilterMode}_$sortOrder"
                                }

                                LaunchedEffect(currentLocationKey) {
                                    gridState.scrollToItem(0)
                                }

                                LaunchedEffect(
                                    gridState,
                                    browserState.nextPageToken,
                                    browserState.isLoading,
                                    browserState.isLoadingMore,
                                    browserState.folders.size,
                                    browserState.documents.size,
                                    browserState.videos.size,
                                    browserState.images.size
                                ) {
                                    if (browserState.nextPageToken.isNullOrBlank() ||
                                        browserState.isLoading ||
                                        browserState.isLoadingMore
                                    ) {
                                        return@LaunchedEffect
                                    }
                                    snapshotFlow {
                                        val layoutInfo = gridState.layoutInfo
                                        val totalItems = layoutInfo.totalItemsCount
                                        val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                                        totalItems > 0 && lastVisible >= (totalItems - 8).coerceAtLeast(0)
                                    }
                                        .distinctUntilChanged()
                                        .collect { shouldLoadMore ->
                                            if (shouldLoadMore) {
                                                onLoadMore()
                                            }
                                        }
                                }

                                LazyVerticalGrid(
                                    state = gridState,
                                    columns = GridCells.Fixed(gridColumnCount),
                                    contentPadding = PaddingValues(
                                        start = horizontalGridPadding,
                                        end = horizontalGridPadding,
                                        top = 8.dp,
                                        bottom = if (browserState.canCreateInCurrentFolder) 88.dp else 28.dp
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                                    verticalArrangement = Arrangement.spacedBy(gridSpacing),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("drive_content_grid")
                                ) {
                                    if (showFoldersSection) {
                                        item(span = { GridItemSpan(maxLineSpan) }) {
                                            SectionHeaderRow(
                                                title = stringResource(R.string.section_folders),
                                                countLabel = stringResource(
                                                    R.string.folders_count_fmt,
                                                    browserState.folders.size
                                                ),
                                                accent = CloudCyan
                                            )
                                        }

                                        val folderSpan = (gridColumnCount / folderColumns).coerceAtLeast(1)
                                        items(
                                            items = browserState.folders,
                                            key = { "folder_${it.id}" },
                                            span = { GridItemSpan(folderSpan) }
                                        ) { folder ->
                                            val selKey = DriveCineViewModel.folderSelectionKey(folder.id)
                                            val isSelected = selKey in selectedItemKeys
                                            DriveFolderCard(
                                                folder = folder,
                                                coverState = folderCoverStates[folder.id]
                                                    ?: FolderCoverState.Idle,
                                                onRequestCover = onRequestFolderCover,
                                                onClick = {
                                                    if (isSelectionMode) {
                                                        onToggleItemSelection(selKey)
                                                    } else {
                                                        onOpenFolder(folder)
                                                    }
                                                },
                                                compact = isCompactCards,
                                                isSelected = isSelected,
                                                isSelectionMode = isSelectionMode,
                                                isReadOnly = isSourceReadOnly,
                                                onLongClick = { onToggleItemSelection(selKey) },
                                                onOpenInNewTab = { onOpenFolderInNewTab(folder) },
                                                onMoveToVault = if (!isSourceReadOnly && !folder.isEncryptedVault) {
                                                    { onMoveItemsToVault(listOf(onBuildFolderItem(folder))) }
                                                } else null,
                                                onCopy = { onCopySingleItem(onBuildFolderItem(folder)) },
                                                onCut = { onCutSingleItem(onBuildFolderItem(folder)) },
                                                onRename = { renamingItem = onBuildFolderItem(folder) },
                                                onDelete = { deletingSingleItem = onBuildFolderItem(folder) },
                                                onProperties = { onOpenProperties(onBuildFolderItem(folder)) }
                                            )
                                        }
                                    }

                                    if (showDocumentsSection) {
                                        item(span = { GridItemSpan(maxLineSpan) }) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            SectionHeaderRow(
                                                title = stringResource(R.string.section_documents),
                                                countLabel = stringResource(
                                                    R.string.documents_count_fmt,
                                                    browserState.documents.size
                                                ),
                                                accent = CinemaAmber
                                            )
                                        }

                                        if (isGridView) {
                                            val docSpan = (gridColumnCount / mediaColumns).coerceAtLeast(1)
                                            items(
                                                items = browserState.documents,
                                                key = { "doc_${it.id}" },
                                                span = { GridItemSpan(docSpan) }
                                            ) { doc ->
                                                val selKey = DriveCineViewModel.documentSelectionKey(doc.id)
                                                val isSelected = selKey in selectedItemKeys
                                                val managedDoc = onBuildDocumentItem(doc)
                                                DriveDocumentGridCard(
                                                    doc = doc,
                                                    compact = isCompactCards,
                                                    ultraCompact = isUltraCompactCards,
                                                    onClick = {
                                                        if (isSelectionMode) {
                                                            onToggleItemSelection(selKey)
                                                        } else {
                                                            onOpenDocument(doc)
                                                        }
                                                    },
                                                    onRename = { renamingDoc = doc },
                                                    onDelete = { deletingDoc = doc },
                                                    onShare = { onShareDocument(doc) },
                                                    onShowDetails = { onOpenProperties(managedDoc) },
                                                    isSelected = isSelected,
                                                    isSelectionMode = isSelectionMode,
                                                    onLongClick = { onToggleItemSelection(selKey) },
                                                    onCopy = { onCopySingleItem(managedDoc) },
                                                    onCut = { onCutSingleItem(managedDoc) },
                                                    onExtractZip = if (browserState.canCreateInCurrentFolder &&
                                                        managedDoc.isSupportedArchive
                                                    ) {
                                                        { onExtractZipItem(managedDoc) }
                                                    } else null,
                                                    onMoveToVault = if (!doc.isReadOnlySource) {
                                                        { onMoveItemsToVault(listOf(managedDoc)) }
                                                    } else null
                                                )
                                            }
                                        } else {
                                            items(
                                                items = browserState.documents,
                                                key = { "doc_row_${it.id}" },
                                                span = { GridItemSpan(maxLineSpan) }
                                            ) { doc ->
                                                val selKey = DriveCineViewModel.documentSelectionKey(doc.id)
                                                val isSelected = selKey in selectedItemKeys
                                                val managedDoc = onBuildDocumentItem(doc)
                                                DriveDocumentListRow(
                                                    doc = doc,
                                                    onClick = {
                                                        if (isSelectionMode) {
                                                            onToggleItemSelection(selKey)
                                                        } else {
                                                            onOpenDocument(doc)
                                                        }
                                                    },
                                                    onRename = { renamingDoc = doc },
                                                    onDelete = { deletingDoc = doc },
                                                    onShare = { onShareDocument(doc) },
                                                    onShowDetails = { onOpenProperties(managedDoc) },
                                                    isSelected = isSelected,
                                                    isSelectionMode = isSelectionMode,
                                                    onLongClick = { onToggleItemSelection(selKey) },
                                                    onCopy = { onCopySingleItem(managedDoc) },
                                                    onCut = { onCutSingleItem(managedDoc) },
                                                    onExtractZip = if (browserState.canCreateInCurrentFolder &&
                                                        managedDoc.isSupportedArchive
                                                    ) {
                                                        { onExtractZipItem(managedDoc) }
                                                    } else null,
                                                    onMoveToVault = if (!doc.isReadOnlySource) {
                                                        { onMoveItemsToVault(listOf(managedDoc)) }
                                                    } else null
                                                )
                                            }
                                        }
                                    }

                                    if (showVideosSection) {
                                        item(span = { GridItemSpan(maxLineSpan) }) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            SectionHeaderRow(
                                                title = stringResource(R.string.section_videos),
                                                countLabel = stringResource(
                                                    R.string.videos_count_fmt,
                                                    browserState.videos.size
                                                ),
                                                accent = CinemaAmber
                                            )
                                        }

                                        if (isGridView) {
                                            val videoSpan = (gridColumnCount / mediaColumns).coerceAtLeast(1)
                                            items(
                                                items = browserState.videos,
                                                key = { "video_${it.id}" },
                                                span = { GridItemSpan(videoSpan) }
                                            ) { video ->
                                                val selKey = DriveCineViewModel.videoSelectionKey(video.id)
                                                val isSelected = selKey in selectedItemKeys
                                                DriveVideoGridCard(
                                                    video = video,
                                                    thumbnailState = thumbnailStates[video.id]
                                                        ?: ThumbnailState.Idle,
                                                    resumePositionMs = savedPositions[video.id] ?: 0L,
                                                    onRequestThumbnail = onRequestThumbnail,
                                                    onClick = {
                                                        if (isSelectionMode) {
                                                            onToggleItemSelection(selKey)
                                                        } else {
                                                            onOpenVideo(video)
                                                        }
                                                    },
                                                    compact = isCompactCards,
                                                    ultraCompact = isUltraCompactCards,
                                                    isSelected = isSelected,
                                                    isSelectionMode = isSelectionMode,
                                                    isReadOnly = isSourceReadOnly,
                                                    onLongClick = { onToggleItemSelection(selKey) },
                                                    onMoveToVault = if (!isSourceReadOnly) {
                                                        { onMoveItemsToVault(listOf(onBuildVideoItem(video))) }
                                                    } else null,
                                                    onCopy = { onCopySingleItem(onBuildVideoItem(video)) },
                                                    onCut = { onCutSingleItem(onBuildVideoItem(video)) },
                                                    onRename = { renamingItem = onBuildVideoItem(video) },
                                                    onDelete = { deletingSingleItem = onBuildVideoItem(video) },
                                                    onProperties = { onOpenProperties(onBuildVideoItem(video)) }
                                                )
                                            }
                                        } else {
                                            items(
                                                items = browserState.videos,
                                                key = { "video_row_${it.id}" },
                                                span = { GridItemSpan(maxLineSpan) }
                                            ) { video ->
                                                val selKey = DriveCineViewModel.videoSelectionKey(video.id)
                                                val isSelected = selKey in selectedItemKeys
                                                DriveVideoListRow(
                                                    video = video,
                                                    thumbnailState = thumbnailStates[video.id]
                                                        ?: ThumbnailState.Idle,
                                                    resumePositionMs = savedPositions[video.id] ?: 0L,
                                                    onRequestThumbnail = onRequestThumbnail,
                                                    onClick = {
                                                        if (isSelectionMode) {
                                                            onToggleItemSelection(selKey)
                                                        } else {
                                                            onOpenVideo(video)
                                                        }
                                                    },
                                                    isSelected = isSelected,
                                                    isSelectionMode = isSelectionMode,
                                                    isReadOnly = isSourceReadOnly,
                                                    onLongClick = { onToggleItemSelection(selKey) },
                                                    onMoveToVault = if (!isSourceReadOnly) {
                                                        { onMoveItemsToVault(listOf(onBuildVideoItem(video))) }
                                                    } else null,
                                                    onCopy = { onCopySingleItem(onBuildVideoItem(video)) },
                                                    onCut = { onCutSingleItem(onBuildVideoItem(video)) },
                                                    onRename = { renamingItem = onBuildVideoItem(video) },
                                                    onDelete = { deletingSingleItem = onBuildVideoItem(video) },
                                                    onProperties = { onOpenProperties(onBuildVideoItem(video)) }
                                                )
                                            }
                                        }
                                    }

                                    if (showImagesSection) {
                                        item(span = { GridItemSpan(maxLineSpan) }) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            SectionHeaderRow(
                                                title = stringResource(R.string.section_images),
                                                countLabel = stringResource(
                                                    R.string.images_count_fmt,
                                                    browserState.images.size
                                                ),
                                                accent = ReelCoral
                                            )
                                        }

                                        if (isGridView) {
                                            val imageSpan = (gridColumnCount / mediaColumns).coerceAtLeast(1)
                                            items(
                                                items = browserState.images,
                                                key = { "image_${it.id}" },
                                                span = { GridItemSpan(imageSpan) }
                                            ) { image ->
                                                val selKey = DriveCineViewModel.imageSelectionKey(image.id)
                                                val isSelected = selKey in selectedItemKeys
                                                DriveImageGridCard(
                                                    image = image,
                                                    thumbnailState = thumbnailStates[image.id]
                                                        ?: ThumbnailState.Idle,
                                                    onRequestThumbnail = onRequestImageThumbnail,
                                                    onClick = {
                                                        if (isSelectionMode) {
                                                            onToggleItemSelection(selKey)
                                                        } else {
                                                            onOpenImage(image)
                                                        }
                                                    },
                                                    compact = isCompactCards,
                                                    ultraCompact = isUltraCompactCards,
                                                    isSelected = isSelected,
                                                    isSelectionMode = isSelectionMode,
                                                    isReadOnly = isSourceReadOnly,
                                                    onLongClick = { onToggleItemSelection(selKey) },
                                                    onMoveToVault = if (!isSourceReadOnly) {
                                                        { onMoveItemsToVault(listOf(onBuildImageItem(image))) }
                                                    } else null,
                                                    onCopy = { onCopySingleItem(onBuildImageItem(image)) },
                                                    onCut = { onCutSingleItem(onBuildImageItem(image)) },
                                                    onRename = { renamingItem = onBuildImageItem(image) },
                                                    onDelete = { deletingSingleItem = onBuildImageItem(image) },
                                                    onProperties = { onOpenProperties(onBuildImageItem(image)) }
                                                )
                                            }
                                        } else {
                                            items(
                                                items = browserState.images,
                                                key = { "image_row_${it.id}" },
                                                span = { GridItemSpan(maxLineSpan) }
                                            ) { image ->
                                                val selKey = DriveCineViewModel.imageSelectionKey(image.id)
                                                val isSelected = selKey in selectedItemKeys
                                                DriveImageListRow(
                                                    image = image,
                                                    thumbnailState = thumbnailStates[image.id]
                                                        ?: ThumbnailState.Idle,
                                                    onRequestThumbnail = onRequestImageThumbnail,
                                                    onClick = {
                                                        if (isSelectionMode) {
                                                            onToggleItemSelection(selKey)
                                                        } else {
                                                            onOpenImage(image)
                                                        }
                                                    },
                                                    isSelected = isSelected,
                                                    isSelectionMode = isSelectionMode,
                                                    isReadOnly = isSourceReadOnly,
                                                    onLongClick = { onToggleItemSelection(selKey) },
                                                    onMoveToVault = if (!isSourceReadOnly) {
                                                        { onMoveItemsToVault(listOf(onBuildImageItem(image))) }
                                                    } else null,
                                                    onCopy = { onCopySingleItem(onBuildImageItem(image)) },
                                                    onCut = { onCutSingleItem(onBuildImageItem(image)) },
                                                    onRename = { renamingItem = onBuildImageItem(image) },
                                                    onDelete = { deletingSingleItem = onBuildImageItem(image) },
                                                    onProperties = { onOpenProperties(onBuildImageItem(image)) }
                                                )
                                            }
                                        }
                                    }

                                    if (!browserState.nextPageToken.isNullOrBlank()) {
                                        item(
                                            key = "auto_pagination_footer",
                                            span = { GridItemSpan(maxLineSpan) }
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 16.dp)
                                                    .testTag("auto_loading_more_indicator"),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(20.dp),
                                                    strokeWidth = 2.2.dp,
                                                    color = CinemaAmber
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(
                                                    text = stringResource(R.string.loading_more_files),
                                                    style = MaterialTheme.typography.labelMedium,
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
            }
        }
    }

    if (showGridSizeSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showGridSizeSheet = false },
            sheetState = sheetState,
            containerColor = ObsidianSurfaceElevated
        ) {
            GridSizeSheetContent(
                isGridView = isGridView,
                gridColumns = gridColumns,
                onSetGridView = onSetGridView,
                onSetGridColumns = onSetGridColumns
            )
        }
    }

    if (showAccountSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAccountSheet = false },
            sheetState = sheetState,
            containerColor = ObsidianSurfaceElevated
        ) {
            AccountSheetContent(
                user = user,
                cacheSizeBytes = browserState.thumbCacheSizeBytes,
                useExternalPlayer = useExternalPlayer,
                onSetUseExternalPlayer = onSetUseExternalPlayer,
                onRefresh = {
                    showAccountSheet = false
                    onRefresh()
                },
                onClearCache = {
                    showAccountSheet = false
                    onClearThumbnailCache()
                },
                onSignOut = {
                    showAccountSheet = false
                    onSignOut()
                }
            )
        }
    }

    if (showCreateNewSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCreateNewSheet = false },
            sheetState = sheetState,
            containerColor = ObsidianSurfaceElevated
        ) {
            CreateNewActionSheetContent(
                onCreateDocument = {
                    showCreateNewSheet = false
                    showCreateDocDialog = true
                },
                onCreateFolder = {
                    showCreateNewSheet = false
                    showCreateFolderDialog = true
                },
                onCreateEncryptedFolder = if (canCreateEncryptedFolderHere) {
                    {
                        showCreateNewSheet = false
                        showCreateVaultDialog = true
                    }
                } else null,
                onImportFiles = {
                    showCreateNewSheet = false
                    onImportFilesClick()
                }
            )
        }
    }

    if (showNewTabSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showNewTabSheet = false },
            sheetState = sheetState,
            containerColor = ObsidianSurfaceElevated
        ) {
            NewTabPickerSheetContent(
                isGoogleDriveConnected = isGoogleDriveConnected,
                savedSources = savedSources,
                mountedVolumes = mountedRemovableVolumes,
                mountedDirectUsbSources = mountedDirectUsbSources,
                favoriteBookmarks = favoriteBookmarks,
                onOpenSourceTab = { srcId ->
                    showNewTabSheet = false
                    onOpenNewFileTab(srcId)
                },
                onOpenMountedVolumeTab = { vol ->
                    showNewTabSheet = false
                    onOpenMountedVolume(vol, true)
                },
                onOpenBookmark = { bm ->
                    showNewTabSheet = false
                    onOpenBookmark(bm)
                },
                onDuplicateCurrentTab = {
                    showNewTabSheet = false
                    onDuplicateCurrentTab()
                },
                onLinkSafFolder = {
                    showNewTabSheet = false
                    onPickCustomSafFolder()
                },
                onOpenSourcesManager = {
                    showNewTabSheet = false
                    onSelectTab(BrowserTab.SOURCES)
                }
            )
        }
    }

    if (showCreateDocDialog) {
        CreateNewDocumentDialog(
            onDismiss = { showCreateDocDialog = false },
            onConfirm = { fileName, ext ->
                showCreateDocDialog = false
                onCreateNewDocument(fileName, ext)
            }
        )
    }

    if (showCreateFolderDialog) {
        CreateNewFolderDialog(
            onDismiss = { showCreateFolderDialog = false },
            onConfirm = { folderName ->
                showCreateFolderDialog = false
                onCreateNewFolder(folderName)
            }
        )
    }

    if (showCreateVaultDialog) {
        CreateEncryptedFolderDialog(
            onDismiss = { showCreateVaultDialog = false },
            onConfirm = { name, pass, rememberPw ->
                showCreateVaultDialog = false
                onCreateEncryptedFolder(name, pass, rememberPw)
            }
        )
    }

    if (showCompressZipDialog) {
        val defaultZipName = selectedItems.singleOrNull()?.name?.substringBeforeLast('.')?.ifBlank { "Arsiv" }
            ?: "Arsiv"
        CreateArchiveDialog(
            defaultName = defaultZipName,
            itemCount = selectedItems.size,
            onDismiss = { showCompressZipDialog = false },
            onConfirm = { options ->
                showCompressZipDialog = false
                onCreateArchive(options)
            }
        )
    }

    renamingDoc?.let { targetDoc ->
        RenameItemDialog(
            currentName = targetDoc.name,
            onDismiss = { renamingDoc = null },
            onConfirm = { newName ->
                renamingDoc = null
                onRenameDocument(targetDoc, newName)
            }
        )
    }

    renamingItem?.let { targetItem ->
        RenameItemDialog(
            currentName = targetItem.name,
            onDismiss = { renamingItem = null },
            onConfirm = { newName ->
                renamingItem = null
                onRenameManagedItem(targetItem, newName)
            }
        )
    }

    deletingDoc?.let { targetDoc ->
        DeleteConfirmDialog(
            itemName = targetDoc.name,
            onDismiss = { deletingDoc = null },
            onConfirm = {
                deletingDoc = null
                onDeleteDocument(targetDoc)
            }
        )
    }

    deletingSingleItem?.let { targetItem ->
        DeleteConfirmDialog(
            itemName = targetItem.name,
            onDismiss = { deletingSingleItem = null },
            onConfirm = {
                deletingSingleItem = null
                onDeleteSingleItem(targetItem)
            }
        )
    }

    if (showDeleteMultiConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteMultiConfirm = false },
            containerColor = ObsidianSurfaceElevated,
            title = { Text(stringResource(R.string.delete_confirm_title)) },
            text = {
                Text(stringResource(R.string.fm_delete_multi_confirm_desc, selectedItemKeys.size))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteMultiConfirm = false
                        onDeleteSelectedItems()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_multi_delete_button")
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteMultiConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    detailsDoc?.let { targetDoc ->
        FileDetailsDialog(
            doc = targetDoc,
            onDismiss = { detailsDoc = null }
        )
    }

    itemProperties?.let { props ->
        ItemPropertiesDialog(
            info = props,
            onDismiss = onDismissProperties
        )
    }
}

@Composable
private fun BreadcrumbStrip(
    breadcrumbs: List<FolderBreadcrumb>,
    onSelect: (Int) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        itemsIndexed(breadcrumbs) { index, crumb ->
            val isLast = index == breadcrumbs.lastIndex
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isLast) CinemaAmberContainer else ObsidianSurface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isLast) CinemaAmber.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !isLast) { onSelect(index) }
            ) {
                Text(
                    text = crumb.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isLast) CinemaAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            if (!isLast) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun FolderThumbnailBatchBar(
    progress: ThumbnailBatchProgress,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    val dimens = LocalDriveCineDimens.current
    if (progress.isRunning) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onStop)
                .testTag("stop_batch_thumbs_button"),
            contentAlignment = Alignment.CenterEnd
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ObsidianSurfaceElevated,
                border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.55f)),
                modifier = Modifier
                    .widthIn(max = if (dimens.isCompactPhone) 156.dp else 190.dp)
                    .testTag("batch_thumb_progress_card")
            ) {
                Column(modifier = Modifier.width(IntrinsicSize.Max)) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = if (dimens.isCompactPhone) 7.dp else 9.dp,
                            vertical = if (dimens.isCompactPhone) 4.dp else 5.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 1.8.dp,
                            color = CinemaAmber,
                            modifier = Modifier.size(if (dimens.isCompactPhone) 11.dp else 13.dp)
                        )
                        val compactStatus = if (progress.isScanningPages) {
                            if (progress.totalCount > 0) {
                                "${progress.totalCount}…"
                            } else {
                                stringResource(R.string.thumb_batch_scanning_short)
                            }
                        } else {
                            "${progress.completedCount}/${progress.totalCount}"
                        }
                        Text(
                            text = compactStatus,
                            style = MaterialTheme.typography.labelSmall,
                            color = CinemaAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Rounded.StopCircle,
                            contentDescription = stringResource(R.string.thumb_batch_stop_action),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(if (dimens.isCompactPhone) 14.dp else 16.dp)
                        )
                    }
                    if (progress.isScanningPages || progress.totalCount <= 0) {
                        LinearProgressIndicator(
                            color = CinemaAmber,
                            trackColor = ObsidianSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.5.dp)
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { progress.fraction },
                            color = CinemaAmber,
                            trackColor = ObsidianSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.5.dp)
                        )
                    }
                }
            }
        }
    } else {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onStart)
                .testTag("generate_all_thumbs_button"),
            contentAlignment = Alignment.CenterEnd
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = ObsidianSurfaceElevated,
                border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = if (dimens.isCompactPhone) 8.dp else 10.dp,
                        vertical = if (dimens.isCompactPhone) 5.dp else 6.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesomeMotion,
                        contentDescription = stringResource(R.string.action_generate_all_thumbs),
                        tint = CinemaAmber,
                        modifier = Modifier.size(if (dimens.isCompactPhone) 13.dp else 15.dp)
                    )
                    Text(
                        text = stringResource(R.string.action_generate_thumbs_compact),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    countLabel: String,
    accent: androidx.compose.ui.graphics.Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 4.dp, height = 16.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        Text(
            text = countLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SortMenuOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                color = if (selected) CinemaAmber else MaterialTheme.colorScheme.onSurface
            )
        },
        onClick = onClick
    )
}

@Composable
private fun DriveNavigationBar(
    activeTab: BrowserTab,
    onSelectTab: (BrowserTab) -> Unit
) {
    val dimens = LocalDriveCineDimens.current
    NavigationBar(
        containerColor = ObsidianSurface,
        windowInsets = WindowInsets.navigationBars
    ) {
        NavigationBarItem(
            selected = activeTab == BrowserTab.FOLDERS,
            onClick = { onSelectTab(BrowserTab.FOLDERS) },
            icon = {
                Icon(
                    imageVector = if (activeTab == BrowserTab.FOLDERS) {
                        Icons.Rounded.Folder
                    } else {
                        Icons.Outlined.Folder
                    },
                    contentDescription = stringResource(R.string.nav_folders),
                    modifier = Modifier.size(dimens.navIconSize)
                )
            },
            label = {
                Text(
                    text = stringResource(R.string.nav_folders),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = CinemaAmber,
                selectedTextColor = CinemaAmber,
                indicatorColor = CinemaAmberContainer,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            modifier = Modifier.testTag("nav_tab_folders")
        )
        NavigationBarItem(
            selected = activeTab == BrowserTab.ALL_VIDEOS,
            onClick = { onSelectTab(BrowserTab.ALL_VIDEOS) },
            icon = {
                Icon(
                    imageVector = if (activeTab == BrowserTab.ALL_VIDEOS) {
                        Icons.Rounded.VideoLibrary
                    } else {
                        Icons.Outlined.VideoLibrary
                    },
                    contentDescription = stringResource(R.string.nav_all_videos),
                    modifier = Modifier.size(dimens.navIconSize)
                )
            },
            label = {
                Text(
                    text = stringResource(R.string.nav_all_videos),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = CinemaAmber,
                selectedTextColor = CinemaAmber,
                indicatorColor = CinemaAmberContainer,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            modifier = Modifier.testTag("nav_tab_all_videos")
        )
        NavigationBarItem(
            selected = activeTab == BrowserTab.SHARED,
            onClick = { onSelectTab(BrowserTab.SHARED) },
            icon = {
                Icon(
                    imageVector = if (activeTab == BrowserTab.SHARED) {
                        Icons.Rounded.People
                    } else {
                        Icons.Outlined.PeopleOutline
                    },
                    contentDescription = stringResource(R.string.nav_shared),
                    modifier = Modifier.size(dimens.navIconSize)
                )
            },
            label = {
                Text(
                    text = stringResource(R.string.nav_shared),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = CinemaAmber,
                selectedTextColor = CinemaAmber,
                indicatorColor = CinemaAmberContainer,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            modifier = Modifier.testTag("nav_tab_shared")
        )
        NavigationBarItem(
            selected = activeTab == BrowserTab.SOURCES,
            onClick = { onSelectTab(BrowserTab.SOURCES) },
            icon = {
                Icon(
                    imageVector = if (activeTab == BrowserTab.SOURCES) {
                        Icons.Rounded.Dns
                    } else {
                        Icons.Outlined.Dns
                    },
                    contentDescription = stringResource(R.string.nav_sources),
                    modifier = Modifier.size(dimens.navIconSize)
                )
            },
            label = {
                Text(
                    text = stringResource(R.string.nav_sources),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = CinemaAmber,
                selectedTextColor = CinemaAmber,
                indicatorColor = CinemaAmberContainer,
                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            modifier = Modifier.testTag("nav_tab_sources")
        )
    }
}

@Composable
private fun DriveNavigationRail(
    activeTab: BrowserTab,
    onSelectTab: (BrowserTab) -> Unit
) {
    NavigationRail(
        containerColor = ObsidianSurface,
        modifier = Modifier.fillMaxHeight()
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        NavigationRailItem(
            selected = activeTab == BrowserTab.FOLDERS,
            onClick = { onSelectTab(BrowserTab.FOLDERS) },
            icon = {
                Icon(
                    imageVector = if (activeTab == BrowserTab.FOLDERS) {
                        Icons.Rounded.Folder
                    } else {
                        Icons.Outlined.Folder
                    },
                    contentDescription = stringResource(R.string.nav_folders)
                )
            },
            label = { Text(stringResource(R.string.nav_folders)) },
            colors = NavigationRailItemDefaults.colors(
                selectedIconColor = CinemaAmber,
                selectedTextColor = CinemaAmber,
                indicatorColor = CinemaAmberContainer
            )
        )
        NavigationRailItem(
            selected = activeTab == BrowserTab.ALL_VIDEOS,
            onClick = { onSelectTab(BrowserTab.ALL_VIDEOS) },
            icon = {
                Icon(
                    imageVector = if (activeTab == BrowserTab.ALL_VIDEOS) {
                        Icons.Rounded.VideoLibrary
                    } else {
                        Icons.Outlined.VideoLibrary
                    },
                    contentDescription = stringResource(R.string.nav_all_videos)
                )
            },
            label = { Text(stringResource(R.string.nav_all_videos)) },
            colors = NavigationRailItemDefaults.colors(
                selectedIconColor = CinemaAmber,
                selectedTextColor = CinemaAmber,
                indicatorColor = CinemaAmberContainer
            )
        )
        NavigationRailItem(
            selected = activeTab == BrowserTab.SHARED,
            onClick = { onSelectTab(BrowserTab.SHARED) },
            icon = {
                Icon(
                    imageVector = if (activeTab == BrowserTab.SHARED) {
                        Icons.Rounded.People
                    } else {
                        Icons.Outlined.PeopleOutline
                    },
                    contentDescription = stringResource(R.string.nav_shared)
                )
            },
            label = { Text(stringResource(R.string.nav_shared)) },
            colors = NavigationRailItemDefaults.colors(
                selectedIconColor = CinemaAmber,
                selectedTextColor = CinemaAmber,
                indicatorColor = CinemaAmberContainer
            )
        )
        NavigationRailItem(
            selected = activeTab == BrowserTab.SOURCES,
            onClick = { onSelectTab(BrowserTab.SOURCES) },
            icon = {
                Icon(
                    imageVector = if (activeTab == BrowserTab.SOURCES) {
                        Icons.Rounded.Dns
                    } else {
                        Icons.Outlined.Dns
                    },
                    contentDescription = stringResource(R.string.nav_sources)
                )
            },
            label = {
                Text(
                    text = stringResource(R.string.nav_sources),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            colors = NavigationRailItemDefaults.colors(
                selectedIconColor = CinemaAmber,
                selectedTextColor = CinemaAmber,
                indicatorColor = CinemaAmberContainer
            ),
            modifier = Modifier.testTag("nav_rail_sources")
        )
    }
}

@Composable
private fun GridSizeSheetContent(
    isGridView: Boolean,
    gridColumns: Int,
    onSetGridView: (Boolean) -> Unit,
    onSetGridColumns: (Int) -> Unit
) {
    val clampedColumns = gridColumns.coerceIn(2, 5)
    val presets = listOf(
        2 to R.string.grid_size_preset_2,
        3 to R.string.grid_size_preset_3,
        4 to R.string.grid_size_preset_4,
        5 to R.string.grid_size_preset_5
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 12.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = stringResource(R.string.grid_size_sheet_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilterChip(
                selected = isGridView,
                onClick = { onSetGridView(true) },
                label = {
                    Text(
                        text = stringResource(R.string.grid_size_mode_grid),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.GridView,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = CinemaAmberContainer,
                    selectedLabelColor = CinemaAmber,
                    selectedLeadingIconColor = CinemaAmber
                ),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("grid_mode_chip")
            )
            FilterChip(
                selected = !isGridView,
                onClick = { onSetGridView(false) },
                label = {
                    Text(
                        text = stringResource(R.string.grid_size_mode_list),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ViewList,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = CinemaAmberContainer,
                    selectedLabelColor = CinemaAmber,
                    selectedLeadingIconColor = CinemaAmber
                ),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("list_mode_chip")
            )
        }

        if (isGridView) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.action_grid_size),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = CinemaAmberContainer
                ) {
                    Text(
                        text = stringResource(R.string.grid_size_columns_fmt, clampedColumns),
                        style = MaterialTheme.typography.labelMedium,
                        color = CinemaAmber,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Slider(
                value = clampedColumns.toFloat(),
                onValueChange = { value ->
                    val target = value.toInt().coerceIn(2, 5)
                    if (target != clampedColumns) {
                        onSetGridColumns(target)
                    }
                },
                valueRange = 2f..5f,
                steps = 2,
                colors = SliderDefaults.colors(
                    thumbColor = CinemaAmber,
                    activeTrackColor = CinemaAmber,
                    inactiveTrackColor = ObsidianSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("grid_columns_slider")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { (cols, labelRes) ->
                    val selected = clampedColumns == cols
                    FilterChip(
                        selected = selected,
                        onClick = { onSetGridColumns(cols) },
                        label = {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CinemaAmberContainer,
                            selectedLabelColor = CinemaAmber
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("grid_preset_$cols")
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowserLoadingState() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CircularProgressIndicator(
                color = CinemaAmber,
                strokeWidth = 3.dp
            )
            Text(
                text = "Medya klasörleri yükleniyor…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BrowserEmptyState(
    isSearch: Boolean,
    onRefresh: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = ObsidianSurfaceElevated,
                modifier = Modifier.size(72.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.VideocamOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
            Text(
                text = stringResource(
                    if (isSearch) R.string.empty_search_title else R.string.empty_folder_media_title
                ),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(
                    if (isSearch) R.string.empty_search_desc else R.string.empty_folder_desc
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedButton(
                onClick = onRefresh,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("empty_refresh_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.action_refresh))
            }
        }
    }
}

@Composable
private fun BrowserErrorState(
    message: String,
    onRetry: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = stringResource(R.string.error_generic_title),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onRetry,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("error_retry_button")
            ) {
                Text(stringResource(R.string.action_retry))
            }
        }
    }
}

@Composable
private fun AccountSheetContent(
    user: DriveUser,
    cacheSizeBytes: Long,
    useExternalPlayer: Boolean,
    onSetUseExternalPlayer: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onClearCache: () -> Unit,
    onSignOut: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 12.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!user.photoLink.isNullOrBlank()) {
                AsyncImage(
                    model = user.photoLink,
                    contentDescription = user.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                )
            } else {
                Surface(
                    shape = CircleShape,
                    color = CinemaAmberContainer,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = CinemaAmber,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = user.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (user.emailAddress.isNotBlank()) {
                    Text(
                        text = user.emailAddress,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Built-in / External Device Media Player Preference Toggle
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.player_mode_external),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.player_mode_external_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = useExternalPlayer,
                    onCheckedChange = onSetUseExternalPlayer,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianBase,
                        checkedTrackColor = CinemaAmber
                    ),
                    modifier = Modifier.testTag("external_player_switch")
                )
            }
        }

        // Local Thumbnail Cache Control
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Yerel Küçük Resim Önbelleği",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = if (cacheSizeBytes > 0L) {
                            FormatUtils.formatFileSize(cacheSizeBytes)
                        } else {
                            "0 KB"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = CloudCyan
                    )
                }
                OutlinedButton(
                    onClick = onClearCache,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("clear_cache_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Temizle")
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onRefresh,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("sheet_refresh_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_refresh))
            }

            Button(
                onClick = onSignOut,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("sign_out_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_sign_out))
            }
        }
    }
}
