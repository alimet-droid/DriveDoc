package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.example.data.model.DocumentKind
import com.example.data.model.DriveDocument
import com.example.data.model.FileFilterMode
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaAmberContainer
import com.example.ui.theme.CloudCyan
import com.example.ui.theme.LocalDriveCineDimens
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ReelCoral
import com.example.ui.util.FormatUtils

fun documentAccentColor(kind: DocumentKind): Color = when (kind) {
    DocumentKind.PDF -> Color(0xFFEF5350)
    DocumentKind.DOCX -> Color(0xFF42A5F5)
    DocumentKind.XLSX -> Color(0xFF66BB6A)
    DocumentKind.PPTX -> Color(0xFFFF7043)
    DocumentKind.MARKDOWN -> CloudCyan
    DocumentKind.CODE -> CinemaAmber
    DocumentKind.CSV -> Color(0xFF26A69A)
    DocumentKind.TEXT -> Color(0xFF90CAF9)
    DocumentKind.AUDIO -> Color(0xFFEC407A)
    DocumentKind.ARCHIVE -> Color(0xFFAB47BC)
    DocumentKind.OTHER -> Color(0xFF9E9E9E)
}

fun documentIcon(kind: DocumentKind): ImageVector = when (kind) {
    DocumentKind.PDF -> Icons.Rounded.PictureAsPdf
    DocumentKind.DOCX -> Icons.Rounded.Description
    DocumentKind.XLSX -> Icons.Rounded.TableChart
    DocumentKind.PPTX -> Icons.Rounded.Slideshow
    DocumentKind.CODE -> Icons.Rounded.Code
    DocumentKind.AUDIO -> Icons.Rounded.AudioFile
    DocumentKind.ARCHIVE -> Icons.Rounded.FolderZip
    DocumentKind.MARKDOWN, DocumentKind.TEXT, DocumentKind.CSV -> Icons.Rounded.Description
    DocumentKind.OTHER -> Icons.Rounded.InsertDriveFile
}

@Composable
fun FileFilterStrip(
    selectedMode: FileFilterMode,
    documentsCount: Int,
    videosCount: Int,
    imagesCount: Int,
    onSelectMode: (FileFilterMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val dimens = LocalDriveCineDimens.current
    LazyRow(
        contentPadding = PaddingValues(
            start = if (dimens.isCompactPhone) dimens.screenHorizontalPadding else 14.dp,
            end = 6.dp,
            top = if (dimens.isCompactPhone) 2.dp else 4.dp,
            bottom = if (dimens.isCompactPhone) 2.dp else 4.dp
        ),
        horizontalArrangement = Arrangement.spacedBy(if (dimens.isCompactPhone) dimens.gridSpacing else 8.dp),
        modifier = modifier
            .testTag("file_filter_strip")
    ) {
        item {
            FilterChip(
                selected = selectedMode == FileFilterMode.ALL,
                onClick = { onSelectMode(FileFilterMode.ALL) },
                label = { Text(stringResource(R.string.filter_all)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = CinemaAmberContainer,
                    selectedLabelColor = CinemaAmber
                ),
                modifier = Modifier.testTag("filter_chip_all")
            )
        }
        item {
            FilterChip(
                selected = selectedMode == FileFilterMode.DOCUMENTS,
                onClick = { onSelectMode(FileFilterMode.DOCUMENTS) },
                label = {
                    val suffix = if (documentsCount > 0) " ($documentsCount)" else ""
                    Text("${stringResource(R.string.filter_documents)}$suffix")
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = CinemaAmberContainer,
                    selectedLabelColor = CinemaAmber
                ),
                modifier = Modifier.testTag("filter_chip_documents")
            )
        }
        item {
            FilterChip(
                selected = selectedMode == FileFilterMode.VIDEOS,
                onClick = { onSelectMode(FileFilterMode.VIDEOS) },
                label = {
                    val suffix = if (videosCount > 0) " ($videosCount)" else ""
                    Text("${stringResource(R.string.filter_videos)}$suffix")
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = CinemaAmberContainer,
                    selectedLabelColor = CinemaAmber
                ),
                modifier = Modifier.testTag("filter_chip_videos")
            )
        }
        item {
            FilterChip(
                selected = selectedMode == FileFilterMode.IMAGES,
                onClick = { onSelectMode(FileFilterMode.IMAGES) },
                label = {
                    val suffix = if (imagesCount > 0) " ($imagesCount)" else ""
                    Text("${stringResource(R.string.filter_images)}$suffix")
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = CinemaAmberContainer,
                    selectedLabelColor = CinemaAmber
                ),
                modifier = Modifier.testTag("filter_chip_images")
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DriveDocumentGridCard(
    doc: DriveDocument,
    compact: Boolean,
    ultraCompact: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onShowDetails: () -> Unit,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    onLongClick: () -> Unit = {},
    onCopy: (() -> Unit)? = null,
    onCut: (() -> Unit)? = null,
    onExtractZip: (() -> Unit)? = null,
    onMoveToVault: (() -> Unit)? = null
) {
    val dimens = LocalDriveCineDimens.current
    val accent = documentAccentColor(doc.kind)
    var showMenu by remember { mutableStateOf(false) }
    val cardCorner = if (dimens.isCompactPhone) 10.dp else if (compact) 12.dp else 14.dp
    val previewHeight = if (dimens.isCompactPhone) {
        if (ultraCompact) 54.dp else if (compact) 64.dp else 78.dp
    } else {
        if (ultraCompact) 66.dp else if (compact) 82.dp else 104.dp
    }
    val previewIconSize = if (dimens.isCompactPhone) {
        if (ultraCompact) 22.dp else 28.dp
    } else {
        if (ultraCompact) 28.dp else 36.dp
    }

    Surface(
        shape = RoundedCornerShape(cardCorner),
        color = if (isSelected) ObsidianSurfaceElevated else ObsidianSurface,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) CinemaAmber else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardCorner))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("document_card_${doc.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(previewHeight)
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = documentIcon(doc.kind),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(previewIconSize)
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = accent.copy(alpha = 0.9f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                ) {
                    Text(
                        text = doc.badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianBase,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
                if (isSelectionMode) {
                    SelectionCheckBadge(
                        selected = isSelected,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                    )
                } else {
                    Box(modifier = Modifier.align(Alignment.TopEnd)) {
                        IconButton(
                            onClick = { showMenu = true },
                            modifier = Modifier.testTag("doc_menu_${doc.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Dosya seçenekleri",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DocumentActionDropdownMenu(
                            expanded = showMenu,
                            doc = doc,
                            onDismiss = { showMenu = false },
                            onOpen = onClick,
                            onCopy = onCopy,
                            onCut = onCut,
                            onExtractZip = onExtractZip,
                            onMoveToVault = onMoveToVault,
                            onRename = onRename,
                            onShare = onShare,
                            onDetails = onShowDetails,
                            onDelete = onDelete
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = doc.name,
                    style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!ultraCompact) {
                    Text(
                        text = FormatUtils.formatFileSize(doc.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DriveDocumentListRow(
    doc: DriveDocument,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onShowDetails: () -> Unit,
    isSelected: Boolean = false,
    isSelectionMode: Boolean = false,
    onLongClick: () -> Unit = {},
    onCopy: (() -> Unit)? = null,
    onCut: (() -> Unit)? = null,
    onExtractZip: (() -> Unit)? = null,
    onMoveToVault: (() -> Unit)? = null
) {
    val accent = documentAccentColor(doc.kind)
    var showMenu by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) ObsidianSurfaceElevated else ObsidianSurface,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) CinemaAmber else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("document_row_${doc.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accent.copy(alpha = 0.14f),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = documentIcon(doc.kind),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = doc.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = accent.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = doc.badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    Text(
                        text = FormatUtils.formatFileSize(doc.sizeBytes),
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
            } else {
                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier.testTag("doc_row_menu_${doc.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Dosya seçenekleri",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DocumentActionDropdownMenu(
                        expanded = showMenu,
                        doc = doc,
                        onDismiss = { showMenu = false },
                        onOpen = onClick,
                        onCopy = onCopy,
                        onCut = onCut,
                        onExtractZip = onExtractZip,
                        onMoveToVault = onMoveToVault,
                        onRename = onRename,
                        onShare = onShare,
                        onDetails = onShowDetails,
                        onDelete = onDelete
                    )
                }
            }
        }
    }
}

@Composable
private fun DocumentActionDropdownMenu(
    expanded: Boolean,
    doc: DriveDocument,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onCopy: (() -> Unit)? = null,
    onCut: (() -> Unit)? = null,
    onExtractZip: (() -> Unit)? = null,
    onMoveToVault: (() -> Unit)? = null,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit
) {
    val isArchiveFile = remember(doc.name) {
        val lower = doc.name.lowercase()
        lower.endsWith(".zip") || lower.endsWith(".rar") || lower.endsWith(".tar") ||
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") || lower.endsWith(".gz")
    }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated
    ) {
        DropdownMenuItem(
            text = {
                Text(
                    when {
                        isArchiveFile -> stringResource(R.string.archive_open_action)
                        doc.isEditableInApp -> "Aç / Düzenle"
                        else -> "Aç"
                    }
                )
            },
            leadingIcon = {
                Icon(
                    if (isArchiveFile) Icons.Rounded.FolderZip else Icons.Rounded.Description,
                    contentDescription = null
                )
            },
            onClick = {
                onDismiss()
                onOpen()
            }
        )
        if (onExtractZip != null && isArchiveFile) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.archive_extract_here_action)) },
                leadingIcon = { Icon(Icons.Rounded.Unarchive, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onExtractZip()
                }
            )
        }
        if (onMoveToVault != null && !doc.isReadOnlySource) {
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
        if (onCut != null && !doc.isReadOnlySource) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.fm_action_cut)) },
                leadingIcon = { Icon(Icons.Rounded.ContentCut, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onCut()
                }
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_share)) },
            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
            onClick = {
                onDismiss()
                onShare()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_file_details)) },
            leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
            onClick = {
                onDismiss()
                onDetails()
            }
        )
        if (!doc.isReadOnlySource) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_rename)) },
                leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onRename()
                }
            )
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
fun CreateNewActionSheetContent(
    onCreateDocument: () -> Unit,
    onCreateFolder: () -> Unit,
    onCreateEncryptedFolder: (() -> Unit)? = null,
    onImportFiles: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = stringResource(R.string.action_create_new),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (onCreateEncryptedFolder != null) {
            Surface(
                onClick = onCreateEncryptedFolder,
                shape = RoundedCornerShape(14.dp),
                color = CinemaAmberContainer.copy(alpha = 0.3f),
                border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sheet_new_encrypted_folder_button")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Rounded.EnhancedEncryption,
                        contentDescription = null,
                        tint = CinemaAmber,
                        modifier = Modifier.size(26.dp)
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.vault_create_action),
                            style = MaterialTheme.typography.titleSmall,
                            color = CinemaAmber,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.vault_create_action_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        Surface(
            onClick = onCreateDocument,
            shape = RoundedCornerShape(14.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sheet_new_document_button")
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Rounded.NoteAdd, contentDescription = null, tint = CinemaAmber, modifier = Modifier.size(26.dp))
                Column {
                    Text(stringResource(R.string.action_new_document), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = ".txt, .md, .docx veya .csv dökümanı oluştur ve düzenle",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Surface(
            onClick = onCreateFolder,
            shape = RoundedCornerShape(14.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sheet_new_folder_button")
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = CloudCyan, modifier = Modifier.size(26.dp))
                Column {
                    Text(stringResource(R.string.action_new_folder), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Bu dizinde yeni alt klasör oluştur",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (onImportFiles != null) {
            Surface(
                onClick = onImportFiles,
                shape = RoundedCornerShape(14.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sheet_import_files_button")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, tint = Color(0xFF66BB6A), modifier = Modifier.size(26.dp))
                    Column {
                        Text(stringResource(R.string.fm_import_from_device), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Cihazdaki fotoğraf, video veya belgeleri bu klasöre kopyala",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
    }
}

@Composable
fun CreateNewDocumentDialog(
    onDismiss: () -> Unit,
    onConfirm: (fileName: String, extension: String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var selectedExt by rememberSaveable { mutableStateOf("txt") }
    val formats = listOf("txt", "md", "docx", "csv")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated,
        title = { Text(stringResource(R.string.new_doc_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.new_doc_name_label)) },
                    placeholder = { Text("Notlar") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_doc_name_input")
                )
                Text(
                    text = stringResource(R.string.new_doc_format_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    formats.forEach { ext ->
                        FilterChip(
                            selected = selectedExt == ext,
                            onClick = { selectedExt = ext },
                            label = { Text(".$ext") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CinemaAmberContainer,
                                selectedLabelColor = CinemaAmber
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = name.trim().ifBlank { "Yeni_Dokuman" }
                    val finalName = if (trimmed.lowercase().endsWith(".$selectedExt")) trimmed else "$trimmed.$selectedExt"
                    onConfirm(finalName, selectedExt)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CinemaAmber,
                    contentColor = ObsidianBase
                ),
                modifier = Modifier.testTag("new_doc_confirm_button")
            ) {
                Text("Oluştur ve Aç", fontWeight = FontWeight.Bold)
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
fun CreateNewFolderDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated,
        title = { Text(stringResource(R.string.new_folder_dialog_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.new_folder_name_label)) },
                placeholder = { Text("Belgeler") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_folder_name_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim()) },
                enabled = name.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CinemaAmber,
                    contentColor = ObsidianBase
                ),
                modifier = Modifier.testTag("new_folder_confirm_button")
            ) {
                Text("Oluştur", fontWeight = FontWeight.Bold)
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
fun RenameItemDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by rememberSaveable(currentName) { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated,
        title = { Text(stringResource(R.string.rename_dialog_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rename_item_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim()) },
                enabled = name.trim().isNotEmpty() && name.trim() != currentName,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CinemaAmber,
                    contentColor = ObsidianBase
                )
            ) {
                Text("Kaydet", fontWeight = FontWeight.Bold)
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
fun DeleteConfirmDialog(
    itemName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated,
        title = { Text(stringResource(R.string.delete_confirm_title)) },
        text = { Text(stringResource(R.string.delete_confirm_desc, itemName)) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ReelCoral,
                    contentColor = ObsidianBase
                )
            ) {
                Text(stringResource(R.string.action_delete), fontWeight = FontWeight.Bold)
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
fun FileDetailsDialog(
    doc: DriveDocument,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated,
        title = { Text(stringResource(R.string.action_file_details)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Ad: ${doc.name}", style = MaterialTheme.typography.bodyMedium)
                Text("Tür: ${doc.badgeLabel} (${doc.mimeType})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Boyut: ${FormatUtils.formatFileSize(doc.sizeBytes)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!doc.modifiedTime.isNullOrBlank()) {
                    Text("Değiştirilme: ${doc.modifiedTime}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    text = if (doc.canSaveBackToSource) "Durum: Doğrudan düzenlenip kaydedilebilir"
                    else if (doc.isEditableInApp) "Durum: Düzenlenebilir (Farklı Kaydet ile)"
                    else "Durum: Görüntüleme / Harici uygulama",
                    style = MaterialTheme.typography.bodySmall,
                    color = CinemaAmber
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tamam")
            }
        }
    )
}
