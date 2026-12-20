package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.MountedStorageVolume
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaAmberContainer
import com.example.ui.theme.CloudCyan
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ObsidianSurfaceHighest
import com.example.ui.util.FormatUtils
import com.example.ui.viewmodel.InAppFolderPickerState
import com.example.ui.viewmodel.InAppPickerMode
import java.io.File

/**
 * Pure in-app Folder & Multi-File Picker dialog (never launches Android's system file picker).
 * Supports navigating Internal Storage and all mounted USB drives, creating new folders inline,
 * picking a target folder (for vault decrypt or archive extract), or selecting multiple files
 * (to encrypt & move into a vault, or add into a ZIP archive).
 */
@Composable
fun InAppFolderPickerDialog(
    state: InAppFolderPickerState,
    localRootPath: String,
    mountedVolumes: List<MountedStorageVolume>,
    onNavigateDir: (String) -> Unit,
    onSwitchVolume: (rootPath: String, label: String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onToggleFile: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    var showNewFolderDialog by remember { mutableStateOf(false) }

    val currentDir = remember(state.currentDirPath) { File(state.currentDirPath) }
    val rootDir = remember(state.rootPath) { File(state.rootPath) }
    val canGoUp = remember(state.currentDirPath, state.rootPath) {
        runCatching {
            val curCan = currentDir.canonicalPath
            val rootCan = rootDir.canonicalPath
            curCan != rootCan && curCan.startsWith(rootCan)
        }.getOrDefault(false)
    }
    val relativePath = remember(state.currentDirPath, state.rootPath) {
        val rel = state.currentDirPath.removePrefix(state.rootPath).trimStart('/')
        if (rel.isEmpty()) state.rootLabel else "${state.rootLabel}/$rel"
    }

    val canConfirm = when (state.mode) {
        InAppPickerMode.PICK_FOLDER -> true
        InAppPickerMode.PICK_FILES_MULTI -> state.selectedFilePaths.isNotEmpty()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = state.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (state.mode == InAppPickerMode.PICK_FOLDER) {
                    IconButton(
                        onClick = { showNewFolderDialog = true },
                        modifier = Modifier.testTag("inapp_picker_new_folder_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CreateNewFolder,
                            contentDescription = stringResource(R.string.action_new_folder),
                            tint = CinemaAmber
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Volume switcher chips (Internal Storage + Mounted USB drives)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = state.rootPath == localRootPath,
                            onClick = { onSwitchVolume(localRootPath, "Dahili Depolama") },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.PhoneAndroid,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Dahili Depolama") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CinemaAmberContainer,
                                selectedLabelColor = CinemaAmber
                            ),
                            modifier = Modifier.testTag("inapp_picker_vol_internal")
                        )
                    }
                    items(mountedVolumes, key = { it.id }) { vol ->
                        FilterChip(
                            selected = state.rootPath == vol.rootPath,
                            onClick = { onSwitchVolume(vol.rootPath, vol.name) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.Usb,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(vol.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CinemaAmberContainer,
                                selectedLabelColor = CinemaAmber
                            ),
                            modifier = Modifier.testTag("inapp_picker_vol_${vol.id}")
                        )
                    }
                }

                // Current path banner
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = relativePath,
                        style = MaterialTheme.typography.labelMedium,
                        color = CloudCyan,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }

                // Directory & File listing
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 320.dp)
                        .testTag("inapp_picker_list"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (canGoUp) {
                        item(key = "__parent__") {
                            Surface(
                                onClick = {
                                    currentDir.parentFile?.let { parent ->
                                        onNavigateDir(parent.absolutePath)
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = ObsidianSurface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("inapp_picker_up_row")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = null,
                                        tint = CinemaAmber,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = ".. (Üst Klasör)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    items(state.directories, key = { "dir_${it.absolutePath}" }) { dir ->
                        Surface(
                            onClick = { onNavigateDir(dir.absolutePath) },
                            shape = RoundedCornerShape(10.dp),
                            color = ObsidianSurface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("inapp_picker_dir_${dir.name}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = CloudCyan,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = dir.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    if (state.mode == InAppPickerMode.PICK_FILES_MULTI) {
                        items(state.files, key = { "file_${it.absolutePath}" }) { file ->
                            val isSelected = file.absolutePath in state.selectedFilePaths
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) ObsidianSurfaceHighest else ObsidianSurface,
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) CinemaAmber else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onToggleFile(file.absolutePath) }
                                    .testTag("inapp_picker_file_${file.name}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = CinemaAmber,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = file.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = FormatUtils.formatFileSize(file.length()).ifEmpty { "0 B" },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (isSelected) CinemaAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (state.directories.isEmpty() && (state.mode == InAppPickerMode.PICK_FOLDER || state.files.isEmpty())) {
                        item {
                            Text(
                                text = "Bu klasörde alt öğe yok",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 16.dp, horizontal = 8.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = canConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CinemaAmber,
                    contentColor = ObsidianBase
                ),
                modifier = Modifier.testTag("inapp_picker_confirm_button")
            ) {
                val label = if (state.mode == InAppPickerMode.PICK_FILES_MULTI && state.selectedFilePaths.isNotEmpty()) {
                    "${state.confirmLabel} (${state.selectedFilePaths.size})"
                } else {
                    state.confirmLabel
                }
                Text(label, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )

    if (showNewFolderDialog) {
        var newFolderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            containerColor = ObsidianSurfaceElevated,
            title = { Text(stringResource(R.string.new_folder_dialog_title)) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text(stringResource(R.string.new_folder_name_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newFolderName.trim()
                        if (trimmed.isNotEmpty()) {
                            showNewFolderDialog = false
                            onCreateFolder(trimmed)
                        }
                    },
                    enabled = newFolderName.trim().isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = CinemaAmber, contentColor = ObsidianBase)
                ) {
                    Text("Oluştur", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
