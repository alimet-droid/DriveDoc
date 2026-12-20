package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.sources.ArchiveCompressionLevel
import com.example.data.sources.ArchiveEntryItem
import com.example.data.sources.ArchiveFormat
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaAmberContainer
import com.example.ui.theme.CloudCyan
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ObsidianSurfaceHighest
import com.example.ui.theme.ReelCoral
import com.example.ui.util.FormatUtils
import com.example.ui.viewmodel.ArchiveViewerSessionState
import com.example.ui.viewmodel.CreateArchiveOptions

private data class ArchiveVisibleNode(
    val fullPath: String,
    val displayName: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val isEncrypted: Boolean,
    val entry: ArchiveEntryItem?
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ArchiveViewerScreen(
    session: ArchiveViewerSessionState,
    onNavigateSubpath: (String) -> Unit,
    onToggleSelectEntry: (String) -> Unit,
    onClearSelection: () -> Unit,
    onSubmitPassword: (String) -> Unit,
    onExtractToDefault: (selectedOnly: Boolean) -> Unit,
    onExtractToChosenFolder: (selectedOnly: Boolean) -> Unit,
    onPreviewEntry: (ArchiveEntryItem) -> Unit,
    onAddFiles: () -> Unit,
    onRemoveSelected: () -> Unit,
    onRepackArchive: (newName: String, password: String?, level: ArchiveCompressionLevel) -> Unit,
    onClose: () -> Unit,
    onConsumeStatus: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showRepackDialog by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }

    LaunchedEffect(session.needsPasswordPrompt) {
        if (session.needsPasswordPrompt) {
            showPasswordDialog = true
        }
    }

    LaunchedEffect(session.statusMessage) {
        val msg = session.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            onConsumeStatus()
        }
    }

    val isSelecting = session.selectedEntryPaths.isNotEmpty()
    val currentPrefix = session.currentSubpath.trim('/')

    BackHandler {
        when {
            isSelecting -> onClearSelection()
            currentPrefix.isNotEmpty() -> {
                val parent = currentPrefix.substringBeforeLast('/', "")
                onNavigateSubpath(parent)
            }
            else -> onClose()
        }
    }

    val visibleNodes = remember(session.inspection, currentPrefix) {
        val entries = session.inspection?.entries.orEmpty()
        val prefixSlash = if (currentPrefix.isEmpty()) "" else "$currentPrefix/"
        val dirNodes = linkedMapOf<String, ArchiveVisibleNode>()
        val fileNodes = mutableListOf<ArchiveVisibleNode>()

        entries.forEach { entry ->
            val normalized = entry.fullPath.replace('\\', '/').trim('/')
            if (normalized.isEmpty()) return@forEach
            if (prefixSlash.isNotEmpty() && !normalized.startsWith(prefixSlash)) return@forEach

            val remainder = if (prefixSlash.isEmpty()) normalized else normalized.removePrefix(prefixSlash)
            if (remainder.isEmpty()) return@forEach

            val slashIdx = remainder.indexOf('/')
            if (slashIdx >= 0) {
                val dirName = remainder.substring(0, slashIdx)
                val dirFullPath = if (prefixSlash.isEmpty()) dirName else "$prefixSlash$dirName"
                if (dirFullPath !in dirNodes) {
                    dirNodes[dirFullPath] = ArchiveVisibleNode(
                        fullPath = dirFullPath,
                        displayName = dirName,
                        isDirectory = true,
                        sizeBytes = 0L,
                        isEncrypted = entry.isEncrypted,
                        entry = null
                    )
                }
            } else if (entry.isDirectory) {
                val dirFullPath = normalized
                if (dirFullPath !in dirNodes) {
                    dirNodes[dirFullPath] = ArchiveVisibleNode(
                        fullPath = dirFullPath,
                        displayName = remainder,
                        isDirectory = true,
                        sizeBytes = 0L,
                        isEncrypted = entry.isEncrypted,
                        entry = entry
                    )
                }
            } else {
                fileNodes.add(
                    ArchiveVisibleNode(
                        fullPath = entry.fullPath,
                        displayName = remainder,
                        isDirectory = false,
                        sizeBytes = entry.sizeBytes,
                        isEncrypted = entry.isEncrypted,
                        entry = entry
                    )
                )
            }
        }
        dirNodes.values.sortedBy { it.displayName.lowercase() } +
            fileNodes.sortedBy { it.displayName.lowercase() }
    }

    Scaffold(
        containerColor = ObsidianBase,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ObsidianSurface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            when {
                                isSelecting -> onClearSelection()
                                currentPrefix.isNotEmpty() -> onNavigateSubpath(currentPrefix.substringBeforeLast('/', ""))
                                else -> onClose()
                            }
                        },
                        modifier = Modifier.testTag("archive_back_button")
                    ) {
                        Icon(
                            imageVector = if (isSelecting) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                title = {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (isSelecting) {
                                    stringResource(R.string.fm_selected_count, session.selectedEntryPaths.size)
                                } else {
                                    session.archiveItem.name
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            session.inspection?.let { insp ->
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFFAB47BC).copy(alpha = 0.2f)
                                ) {
                                    Text(
                                        text = insp.format.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFCE93D8),
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        session.inspection?.let { insp ->
                            Text(
                                text = "${insp.fileCount} dosya • ${FormatUtils.formatFileSize(insp.totalUncompressedBytes).ifEmpty { "0 B" }}" +
                                    if (insp.isEncrypted) " • Şifreli" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    if (session.inspection?.isEncrypted == true) {
                        IconButton(
                            onClick = { showPasswordDialog = true },
                            modifier = Modifier.testTag("archive_password_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Arşiv şifresi",
                                tint = if (session.password.isNullOrEmpty()) ReelCoral else CinemaAmber
                            )
                        }
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("archive_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Kapat"
                        )
                    }
                }
            )
        },
        bottomBar = {
            if (session.inspection != null) {
                Surface(
                    color = ObsidianSurfaceElevated,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("archive_bottom_bar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onExtractToDefault(isSelecting) },
                            enabled = !session.isWorking,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CinemaAmber,
                                contentColor = ObsidianBase
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("archive_extract_default_button")
                        ) {
                            Icon(Icons.Rounded.Unarchive, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isSelecting) {
                                    stringResource(R.string.archive_extract_selected)
                                } else {
                                    stringResource(R.string.archive_extract_all)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { onExtractToChosenFolder(isSelecting) },
                            enabled = !session.isWorking,
                            border = BorderStroke(1.dp, CloudCyan),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("archive_extract_choose_folder_button")
                        ) {
                            Icon(
                                Icons.Rounded.DriveFileMove,
                                contentDescription = null,
                                tint = CloudCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.archive_extract_to_folder),
                                style = MaterialTheme.typography.labelMedium,
                                color = CloudCyan,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isSelecting && session.canModifyArchive) {
                            IconButton(
                                onClick = onRemoveSelected,
                                enabled = !session.isWorking,
                                modifier = Modifier.testTag("archive_remove_selected_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.archive_remove_entries),
                                    tint = ReelCoral
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (session.isWorking) {
                LinearProgressIndicator(
                    color = CinemaAmber,
                    trackColor = ObsidianSurfaceElevated,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (session.inspection != null) {
                // Quick archive actions: Add Files (ZIP) + Repack / Re-close
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (session.canModifyArchive) {
                        item {
                            OutlinedButton(
                                onClick = onAddFiles,
                                enabled = !session.isWorking,
                                border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.65f)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("archive_add_files_button")
                            ) {
                                Icon(
                                    Icons.Rounded.Add,
                                    contentDescription = null,
                                    tint = CinemaAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.archive_add_files_btn),
                                    color = CinemaAmber,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = { showRepackDialog = true },
                            enabled = !session.isWorking,
                            border = BorderStroke(1.dp, CloudCyan.copy(alpha = 0.65f)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("archive_repack_button")
                        ) {
                            Icon(
                                Icons.Rounded.Archive,
                                contentDescription = null,
                                tint = CloudCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.archive_repack_btn),
                                color = CloudCyan,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }

                // Breadcrumbs inside archive
                if (currentPrefix.isNotEmpty()) {
                    val segments = listOf("") + currentPrefix.split('/').filter { it.isNotBlank() }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        itemsIndexed(segments) { idx, seg ->
                            val isLast = idx == segments.lastIndex
                            val targetPath = if (idx == 0) "" else segments.subList(1, idx + 1).joinToString("/")
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isLast) CinemaAmberContainer else ObsidianSurface,
                                border = BorderStroke(1.dp, if (isLast) CinemaAmber else MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = !isLast) { onNavigateSubpath(targetPath) }
                            ) {
                                Text(
                                    text = if (idx == 0) "Kök" else seg,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isLast) CinemaAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                            if (!isLast) {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.outline,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            when {
                session.isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(color = CinemaAmber)
                            Text(
                                text = stringResource(R.string.archive_loading),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                !session.errorMessage.isNullOrBlank() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderZip,
                                contentDescription = null,
                                tint = ReelCoral,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = session.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                visibleNodes.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.empty_folder_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("archive_entries_list")
                    ) {
                        items(visibleNodes, key = { "${it.isDirectory}_${it.fullPath}" }) { node ->
                            val isSelected = node.fullPath in session.selectedEntryPaths
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) ObsidianSurfaceHighest else ObsidianSurface,
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) CinemaAmber else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .combinedClickable(
                                        onClick = {
                                            when {
                                                node.isDirectory -> onNavigateSubpath(node.fullPath)
                                                isSelecting -> onToggleSelectEntry(node.fullPath)
                                                node.entry != null -> onPreviewEntry(node.entry)
                                            }
                                        },
                                        onLongClick = {
                                            if (!node.isDirectory) {
                                                onToggleSelectEntry(node.fullPath)
                                            }
                                        }
                                    )
                                    .testTag("archive_node_${node.displayName}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = if (node.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = if (node.isDirectory) CloudCyan else CinemaAmber,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = node.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!node.isDirectory) {
                                            Text(
                                                text = FormatUtils.formatFileSize(node.sizeBytes).ifEmpty { "0 B" } +
                                                    if (node.isEncrypted) " • Şifreli" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (!node.isDirectory) {
                                        IconButton(
                                            onClick = { onToggleSelectEntry(node.fullPath) }
                                        ) {
                                            Icon(
                                                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                                contentDescription = "Seç",
                                                tint = if (isSelected) CinemaAmber else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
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

    if (showPasswordDialog) {
        var pw by remember { mutableStateOf(session.password.orEmpty()) }
        var showPw by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showPasswordDialog = false },
            containerColor = ObsidianSurfaceElevated,
            icon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = CinemaAmber) },
            title = { Text(stringResource(R.string.archive_password_dialog_title)) },
            text = {
                OutlinedTextField(
                    value = pw,
                    onValueChange = { pw = it },
                    label = { Text(stringResource(R.string.vault_password_label)) },
                    singleLine = true,
                    visualTransformation = if (showPw) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPw = !showPw }) {
                            Icon(
                                imageVector = if (showPw) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Şifreyi göster/gizle"
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("archive_password_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPasswordDialog = false
                        onSubmitPassword(pw)
                    },
                    enabled = pw.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = CinemaAmber, contentColor = ObsidianBase)
                ) {
                    Text("Onayla", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasswordDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showRepackDialog) {
        val defaultRepackName = session.archiveItem.name.substringBeforeLast('.') + "_yeniden"
        RepackArchiveDialog(
            defaultName = defaultRepackName,
            onDismiss = { showRepackDialog = false },
            onConfirm = { newName, pw, level ->
                showRepackDialog = false
                onRepackArchive(newName, pw, level)
            }
        )
    }
}

@Composable
private fun RepackArchiveDialog(
    defaultName: String,
    onDismiss: () -> Unit,
    onConfirm: (newName: String, password: String?, level: ArchiveCompressionLevel) -> Unit
) {
    var name by rememberSaveable(defaultName) { mutableStateOf(defaultName) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var level by remember { mutableStateOf(ArchiveCompressionLevel.NORMAL) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated,
        icon = { Icon(Icons.Rounded.Archive, contentDescription = null, tint = CloudCyan) },
        title = { Text(stringResource(R.string.archive_repack_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.archive_repack_dialog_desc),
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
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ArchiveCompressionLevel.entries.forEach { lvl ->
                        FilterChip(
                            selected = level == lvl,
                            onClick = { level = lvl },
                            label = { Text(lvl.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CinemaAmberContainer,
                                selectedLabelColor = CinemaAmber
                            )
                        )
                    }
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.archive_optional_password_label)) },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Şifreyi göster/gizle"
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        name.trim().ifBlank { "Arsiv_Yeniden" },
                        password.ifBlank { null },
                        level
                    )
                },
                enabled = name.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = CinemaAmber, contentColor = ObsidianBase)
            ) {
                Text(stringResource(R.string.archive_repack_confirm), fontWeight = FontWeight.Bold)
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
fun CreateArchiveDialog(
    defaultName: String,
    itemCount: Int,
    onDismiss: () -> Unit,
    onConfirm: (CreateArchiveOptions) -> Unit
) {
    var name by rememberSaveable(defaultName) { mutableStateOf(defaultName) }
    var format by remember { mutableStateOf(ArchiveFormat.ZIP) }
    var level by remember { mutableStateOf(ArchiveCompressionLevel.NORMAL) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    val suffixText = if (format == ArchiveFormat.TAR_GZ) ".tar.gz" else ".zip"

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated,
        icon = { Icon(Icons.Rounded.FolderZip, contentDescription = null, tint = CinemaAmber) },
        title = { Text(stringResource(R.string.archive_create_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.archive_create_dialog_desc, itemCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.fm_zip_name_label)) },
                    suffix = { Text(suffixText) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("zip_name_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(ArchiveFormat.ZIP, ArchiveFormat.TAR_GZ).forEach { fmt ->
                        FilterChip(
                            selected = format == fmt,
                            onClick = { format = fmt },
                            label = { Text(fmt.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CinemaAmberContainer,
                                selectedLabelColor = CinemaAmber
                            ),
                            modifier = Modifier.testTag("archive_fmt_${fmt.name}")
                        )
                    }
                }
                if (format == ArchiveFormat.ZIP) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ArchiveCompressionLevel.entries.forEach { lvl ->
                            FilterChip(
                                selected = level == lvl,
                                onClick = { level = lvl },
                                label = { Text(lvl.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CinemaAmberContainer,
                                    selectedLabelColor = CinemaAmber
                                )
                            )
                        }
                    }
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(R.string.archive_optional_password_label)) },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Şifreyi göster/gizle"
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_archive_password_input")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        CreateArchiveOptions(
                            archiveName = name.trim().ifBlank { "Arsiv" },
                            format = format,
                            password = if (format == ArchiveFormat.ZIP) password.ifBlank { null } else null,
                            compressionLevel = level
                        )
                    )
                },
                enabled = name.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = CinemaAmber, contentColor = ObsidianBase),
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
