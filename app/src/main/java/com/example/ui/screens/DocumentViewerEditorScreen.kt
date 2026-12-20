package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.documents.PresentationSlide
import com.example.data.documents.SpreadsheetSheet
import com.example.data.model.DocumentKind
import com.example.data.model.DriveDocument
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaAmberContainer
import com.example.ui.theme.CloudCyan
import com.example.ui.theme.LocalIsCompactPhone
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ReelCoral
import com.example.ui.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class DocumentEditorSessionState(
    val document: DriveDocument,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val initialText: String = "",
    val localCacheFilePath: String? = null,
    val originalDocxBytes: ByteArray? = null,
    val spreadsheetSheets: List<SpreadsheetSheet> = emptyList(),
    val presentationSlides: List<PresentationSlide> = emptyList(),
    val rawBytesSize: Long = 0L
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentViewerEditorScreen(
    session: DocumentEditorSessionState,
    onSaveText: suspend (String) -> Result<String>,
    onExportToUri: suspend (Uri, String?) -> Result<String>,
    onOpenExternally: (DriveDocument, String?) -> Unit,
    onShareDocument: (DriveDocument, String?) -> Unit,
    onRetryLoad: () -> Unit,
    onConsumeStatus: () -> Unit,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val doc = session.document

    var editorText by remember(session.document.id, session.initialText) {
        mutableStateOf(session.initialText)
    }
    var lastSavedText by remember(session.document.id, session.initialText) {
        mutableStateOf(session.initialText)
    }
    val undoStack = remember(session.document.id) { mutableStateListOf<String>() }
    val redoStack = remember(session.document.id) { mutableStateListOf<String>() }

    var isMonospace by remember(session.document.id) {
        mutableStateOf(doc.kind == DocumentKind.CODE || doc.kind == DocumentKind.CSV)
    }
    var isMarkdownPreview by remember(session.document.id) { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showUnsavedDialog by remember { mutableStateOf(false) }

    val isEditableKind = doc.isEditableInApp && !session.isLoading && session.errorMessage == null
    val hasUnsavedChanges = isEditableKind && editorText != lastSavedText

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(doc.mimeType.ifBlank { "*/*" })
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = onExportToUri(uri, if (isEditableKind) editorText else null)
                res.onSuccess { msg ->
                    snackbarHostState.showSnackbar(msg)
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(err.localizedMessage ?: "Dışa aktarılamadı.")
                }
            }
        }
    }

    LaunchedEffect(session.statusMessage) {
        val msg = session.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            onConsumeStatus()
        }
    }

    fun requestExit() {
        if (hasUnsavedChanges) {
            showUnsavedDialog = true
        } else {
            onClose()
        }
    }

    fun performSave(closeAfterSave: Boolean = false) {
        if (!doc.canSaveBackToSource) {
            exportLauncher.launch(doc.name)
            return
        }
        scope.launch {
            val res = onSaveText(editorText)
            res.onSuccess { msg ->
                lastSavedText = editorText
                snackbarHostState.showSnackbar(msg)
                if (closeAfterSave) onClose()
            }.onFailure { err ->
                snackbarHostState.showSnackbar(err.localizedMessage ?: "Kaydedilemedi.")
            }
        }
    }

    BackHandler(enabled = true) {
        requestExit()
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
                        onClick = { requestExit() },
                        modifier = Modifier.testTag("doc_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = doc.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = doc.badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = documentAccentColor(doc.kind),
                                fontWeight = FontWeight.Bold
                            )
                            val statusText = when {
                                session.isSaving -> stringResource(R.string.doc_saving)
                                !doc.canSaveBackToSource && doc.isEditableInApp -> stringResource(R.string.doc_readonly_badge)
                                hasUnsavedChanges -> stringResource(R.string.doc_unsaved_badge)
                                isEditableKind -> stringResource(R.string.doc_saved_badge)
                                else -> FormatUtils.formatFileSize(doc.sizeBytes.coerceAtLeast(session.rawBytesSize))
                            }
                            Text(
                                text = "• $statusText",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hasUnsavedChanges) CinemaAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    if (isEditableKind) {
                        IconButton(
                            onClick = { showSearchBar = !showSearchBar },
                            modifier = Modifier.testTag("doc_search_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.doc_search_hint),
                                tint = if (showSearchBar) CinemaAmber else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(
                            onClick = { performSave(closeAfterSave = false) },
                            enabled = !session.isSaving && (hasUnsavedChanges || !doc.canSaveBackToSource),
                            modifier = Modifier.testTag("doc_save_button")
                        ) {
                            if (session.isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = CinemaAmber
                                )
                            } else {
                                Icon(
                                    imageVector = if (doc.canSaveBackToSource) Icons.Rounded.Save else Icons.Rounded.Download,
                                    contentDescription = stringResource(
                                        if (doc.canSaveBackToSource) R.string.action_save else R.string.action_save_as
                                    ),
                                    tint = if (hasUnsavedChanges) CinemaAmber else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.testTag("doc_more_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Seçenekler"
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                            containerColor = ObsidianSurfaceElevated
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_save_as)) },
                                leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    exportLauncher.launch(doc.name)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_open_external)) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenExternally(doc, if (isEditableKind) editorText else null)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_share)) },
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onShareDocument(doc, if (isEditableKind) editorText else null)
                                }
                            )
                            if (isEditableKind) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.doc_monospace_toggle)) },
                                    leadingIcon = { Icon(Icons.Rounded.Code, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        isMonospace = !isMonospace
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            when {
                session.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = CinemaAmber)
                            Text(
                                text = stringResource(R.string.doc_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                session.errorMessage != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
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
                                text = session.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = onRetryLoad,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CinemaAmber,
                                        contentColor = ObsidianBase
                                    )
                                ) {
                                    Text(stringResource(R.string.action_retry))
                                }
                                OutlinedButton(onClick = { onOpenExternally(doc, null) }) {
                                    Text(stringResource(R.string.action_open_external))
                                }
                            }
                        }
                    }
                }

                doc.kind == DocumentKind.PDF -> {
                    PdfDocumentViewer(
                        filePath = session.localCacheFilePath,
                        onOpenExternally = { onOpenExternally(doc, null) },
                        onExport = { exportLauncher.launch(doc.name) }
                    )
                }

                doc.kind == DocumentKind.XLSX -> {
                    SpreadsheetDocumentViewer(
                        sheets = session.spreadsheetSheets,
                        onOpenExternally = { onOpenExternally(doc, null) }
                    )
                }

                doc.kind == DocumentKind.PPTX -> {
                    PresentationDocumentViewer(
                        slides = session.presentationSlides,
                        onOpenExternally = { onOpenExternally(doc, null) }
                    )
                }

                doc.isEditableInApp -> {
                    // Editor toolbar: Undo, Redo, Markdown Preview, Monospace, Stats
                    Surface(
                        color = ObsidianSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        if (undoStack.isNotEmpty()) {
                                            redoStack.add(editorText)
                                            editorText = undoStack.removeAt(undoStack.lastIndex)
                                        }
                                    },
                                    enabled = undoStack.isNotEmpty(),
                                    modifier = Modifier.testTag("doc_undo_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                                        contentDescription = stringResource(R.string.doc_undo),
                                        tint = if (undoStack.isNotEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (redoStack.isNotEmpty()) {
                                            undoStack.add(editorText)
                                            editorText = redoStack.removeAt(redoStack.lastIndex)
                                        }
                                    },
                                    enabled = redoStack.isNotEmpty(),
                                    modifier = Modifier.testTag("doc_redo_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Redo,
                                        contentDescription = stringResource(R.string.doc_redo),
                                        tint = if (redoStack.isNotEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline
                                    )
                                }
                                if (doc.kind == DocumentKind.MARKDOWN) {
                                    IconButton(
                                        onClick = { isMarkdownPreview = !isMarkdownPreview },
                                        modifier = Modifier.testTag("doc_markdown_preview_toggle")
                                    ) {
                                        Icon(
                                            imageVector = if (isMarkdownPreview) Icons.Rounded.Edit else Icons.Rounded.Visibility,
                                            contentDescription = stringResource(
                                                if (isMarkdownPreview) R.string.doc_edit_mode else R.string.doc_preview_mode
                                            ),
                                            tint = if (isMarkdownPreview) CinemaAmber else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                            val lineCount = remember(editorText) {
                                if (editorText.isEmpty()) 0 else editorText.count { it == '\n' } + 1
                            }
                            val wordCount = remember(editorText) {
                                editorText.trim().takeIf { it.isNotEmpty() }?.split(Regex("\\s+"))?.size ?: 0
                            }
                            Text(
                                text = stringResource(
                                    R.string.doc_stats_fmt,
                                    lineCount,
                                    wordCount,
                                    editorText.length
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                        }
                    }

                    if (doc.kind == DocumentKind.DOCX) {
                        Surface(
                            color = CloudCyan.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.doc_docx_edit_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = CloudCyan,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }

                    AnimatedVisibility(visible = showSearchBar) {
                        val matchCount = remember(editorText, searchQuery) {
                            val q = searchQuery
                            if (q.isEmpty()) 0
                            else Regex(Regex.escape(q), RegexOption.IGNORE_CASE).findAll(editorText).count()
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ObsidianSurfaceElevated)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text(stringResource(R.string.doc_search_hint)) },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = CinemaAmber,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("doc_search_input")
                            )
                            if (searchQuery.isNotEmpty()) {
                                Text(
                                    text = "$matchCount eşleşme",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CinemaAmber
                                )
                            }
                            IconButton(onClick = {
                                searchQuery = ""
                                showSearchBar = false
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.search_clear))
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    if (isMarkdownPreview && doc.kind == DocumentKind.MARKDOWN) {
                        MarkdownSimplePreview(
                            markdown = editorText,
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f)
                        )
                    } else {
                        val isCompactPhone = LocalIsCompactPhone.current
                        val scrollState = rememberScrollState()
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f)
                                .verticalScroll(scrollState)
                                .padding(if (isCompactPhone) 12.dp else 16.dp)
                        ) {
                            BasicTextField(
                                value = editorText,
                                onValueChange = { updated ->
                                    if (updated != editorText) {
                                        if (undoStack.size >= 40) undoStack.removeAt(0)
                                        undoStack.add(editorText)
                                        redoStack.clear()
                                        editorText = updated
                                    }
                                },
                                textStyle = TextStyle(
                                    color = MaterialTheme.colorScheme.onBackground,
                                    fontSize = if (isCompactPhone) 13.sp else 15.sp,
                                    lineHeight = if (isCompactPhone) 19.sp else 23.sp,
                                    fontFamily = if (isMonospace) FontFamily.Monospace else FontFamily.SansSerif
                                ),
                                cursorBrush = SolidColor(CinemaAmber),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("doc_text_editor_field")
                            )
                        }
                    }
                }

                else -> {
                    BinaryFilePreviewCard(
                        doc = doc,
                        onOpenExternally = { onOpenExternally(doc, null) },
                        onExport = { exportLauncher.launch(doc.name) },
                        onShare = { onShareDocument(doc, null) }
                    )
                }
            }
        }
    }

    if (showUnsavedDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedDialog = false },
            containerColor = ObsidianSurfaceElevated,
            title = { Text(stringResource(R.string.doc_unsaved_dialog_title)) },
            text = { Text(stringResource(R.string.doc_unsaved_dialog_desc)) },
            confirmButton = {
                Button(
                    onClick = {
                        showUnsavedDialog = false
                        performSave(closeAfterSave = true)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CinemaAmber,
                        contentColor = ObsidianBase
                    )
                ) {
                    Text(
                        stringResource(
                            if (doc.canSaveBackToSource) R.string.action_save else R.string.action_save_as
                        ),
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        showUnsavedDialog = false
                        onClose()
                    }) {
                        Text(
                            stringResource(R.string.doc_discard_changes),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    TextButton(onClick = { showUnsavedDialog = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            }
        )
    }
}

@Composable
private fun PdfDocumentViewer(
    filePath: String?,
    onOpenExternally: () -> Unit,
    onExport: () -> Unit
) {
    var pageCount by remember(filePath) { mutableIntStateOf(0) }
    var currentPage by remember(filePath) { mutableIntStateOf(0) }
    var renderedBitmap by remember(filePath) { mutableStateOf<Bitmap?>(null) }
    var pdfError by remember(filePath) { mutableStateOf<String?>(null) }
    var zoomScale by remember(filePath, currentPage) { mutableFloatStateOf(1f) }

    val rendererHolder = remember(filePath) {
        runCatching {
            val file = filePath?.let { File(it) }
            if (file != null && file.exists()) {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                pfd to renderer
            } else null
        }.getOrElse { err ->
            pdfError = err.localizedMessage ?: "PDF dosyası açılamadı."
            null
        }
    }

    DisposableEffect(rendererHolder) {
        pageCount = rendererHolder?.second?.pageCount ?: 0
        onDispose {
            runCatching { rendererHolder?.second?.close() }
            runCatching { rendererHolder?.first?.close() }
        }
    }

    LaunchedEffect(rendererHolder, currentPage) {
        val renderer = rendererHolder?.second ?: return@LaunchedEffect
        if (currentPage !in 0 until renderer.pageCount) return@LaunchedEffect
        val bmp = withContext(Dispatchers.IO) {
            runCatching {
                renderer.openPage(currentPage).use { page ->
                    val targetWidth = 1440
                    val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                    val targetHeight = (page.height * scale).toInt().coerceIn(200, 3200)
                    val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }.getOrNull()
        }
        renderedBitmap = bmp
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (pdfError != null || pageCount == 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = pdfError ?: "PDF sayfası bulunamadı.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onOpenExternally) {
                        Text(stringResource(R.string.action_open_external))
                    }
                }
            }
            return
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFF1A1D24))
                .pointerInput(currentPage) {
                    detectTransformGestures { _, _, zoom, _ ->
                        zoomScale = (zoomScale * zoom).coerceIn(1f, 3.5f)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val bmp = renderedBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = stringResource(R.string.doc_pdf_page_fmt, currentPage + 1, pageCount),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                        }
                )
            } else {
                CircularProgressIndicator(color = CinemaAmber)
            }
        }

        Surface(
            color = ObsidianSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = { if (currentPage > 0) currentPage-- },
                    enabled = currentPage > 0,
                    modifier = Modifier.testTag("pdf_prev_page")
                ) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "Önceki sayfa")
                }
                Text(
                    text = stringResource(R.string.doc_pdf_page_fmt, currentPage + 1, pageCount),
                    style = MaterialTheme.typography.titleSmall,
                    color = CinemaAmber
                )
                Row {
                    IconButton(
                        onClick = { if (currentPage < pageCount - 1) currentPage++ },
                        enabled = currentPage < pageCount - 1,
                        modifier = Modifier.testTag("pdf_next_page")
                    ) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "Sonraki sayfa")
                    }
                    IconButton(onClick = onExport) {
                        Icon(Icons.Rounded.Download, contentDescription = stringResource(R.string.action_save_as))
                    }
                }
            }
        }
    }
}

@Composable
private fun SpreadsheetDocumentViewer(
    sheets: List<SpreadsheetSheet>,
    onOpenExternally: () -> Unit
) {
    var selectedSheetIdx by remember(sheets) { mutableIntStateOf(0) }
    val activeSheet = sheets.getOrNull(selectedSheetIdx)

    Column(modifier = Modifier.fillMaxSize()) {
        if (sheets.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(sheets) { index, sheet ->
                    FilterChip(
                        selected = index == selectedSheetIdx,
                        onClick = { selectedSheetIdx = index },
                        label = { Text(sheet.name) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CinemaAmberContainer,
                            selectedLabelColor = CinemaAmber
                        )
                    )
                }
            }
        }

        if (activeSheet == null || activeSheet.rows.isEmpty()) {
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
                    Text("Tablo verisi bulunamadı.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = onOpenExternally) {
                        Text(stringResource(R.string.action_open_external))
                    }
                }
            }
            return
        }

        val hScroll = rememberScrollState()
        val maxCols = remember(activeSheet) {
            activeSheet.rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
        }
        LazyColumn(
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(hScroll)
        ) {
            itemsIndexed(activeSheet.rows) { rowIdx, row ->
                val isHeader = rowIdx == 0
                Row(
                    modifier = Modifier
                        .background(
                            if (isHeader) CinemaAmberContainer.copy(alpha = 0.35f)
                            else if (rowIdx % 2 == 0) ObsidianSurface
                            else ObsidianSurfaceElevated
                        )
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (c in 0 until maxCols) {
                        Text(
                            text = row.getOrElse(c) { "" },
                            style = if (isHeader) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
                            fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal,
                            color = if (isHeader) CinemaAmber else MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(140.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PresentationDocumentViewer(
    slides: List<PresentationSlide>,
    onOpenExternally: () -> Unit
) {
    if (slides.isEmpty()) {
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
                Text("Sunum slaytı bulunamadı.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = onOpenExternally) {
                    Text(stringResource(R.string.action_open_external))
                }
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(slides) { _, slide ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = ReelCoral.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "Slayt ${slide.number}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ReelCoral,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (slide.paragraphs.isEmpty()) {
                        Text(
                            text = "(Metin içermeyen görsel slayt)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        slide.paragraphs.forEachIndexed { idx, para ->
                            Text(
                                text = para,
                                style = if (idx == 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownSimplePreview(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val lines = remember(markdown) { markdown.split("\n") }
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        lines.forEach { raw ->
            val trimmed = raw.trimStart()
            when {
                trimmed.startsWith("### ") -> Text(
                    text = trimmed.removePrefix("### "),
                    style = MaterialTheme.typography.titleMedium,
                    color = CloudCyan,
                    fontWeight = FontWeight.Bold
                )
                trimmed.startsWith("## ") -> Text(
                    text = trimmed.removePrefix("## "),
                    style = MaterialTheme.typography.titleLarge,
                    color = CinemaAmber,
                    fontWeight = FontWeight.Bold
                )
                trimmed.startsWith("# ") -> Text(
                    text = trimmed.removePrefix("# "),
                    style = MaterialTheme.typography.headlineSmall,
                    color = CinemaAmber,
                    fontWeight = FontWeight.Bold
                )
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> Text(
                    text = "• ${trimmed.drop(2)}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 10.dp)
                )
                trimmed.isEmpty() -> Spacer(modifier = Modifier.height(6.dp))
                else -> Text(
                    text = raw,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }
}

@Composable
private fun BinaryFilePreviewCard(
    doc: DriveDocument,
    onOpenExternally: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val accent = documentAccentColor(doc.kind)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = accent.copy(alpha = 0.16f),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
                Text(
                    text = doc.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${doc.badgeLabel} • ${FormatUtils.formatFileSize(doc.sizeBytes)} • ${doc.mimeType}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.doc_binary_preview_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onOpenExternally,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CinemaAmber,
                        contentColor = ObsidianBase
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("doc_open_external_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.action_open_external), fontWeight = FontWeight.Bold)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onExport,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_save_as), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onShare,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_share), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
