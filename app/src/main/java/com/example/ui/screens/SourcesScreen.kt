package com.example.ui.screens

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PermMedia
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DriveUser
import com.example.data.model.LocalStorageStats
import com.example.data.model.MediaSourceConfig
import com.example.data.model.MediaSourceType
import com.example.data.model.MountedStorageVolume
import com.example.data.sources.UsbStorageClient
import com.example.data.sources.usb.DirectUsbDeviceUi
import com.example.data.sources.usb.UsbDiskPartition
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
import kotlinx.coroutines.launch

private const val ACTION_USB_HOST_PERMISSION = "com.example.drivecine.USB_HOST_PERMISSION"

@Composable
fun SourcesManagerContent(
    user: DriveUser,
    isGoogleDriveConnected: Boolean,
    activeSourceId: String,
    localStorageStats: LocalStorageStats,
    mountedRemovableVolumes: List<MountedStorageVolume>,
    savedSources: List<MediaSourceConfig>,
    directUsbDevices: List<DirectUsbDeviceUi>,
    mountedDirectUsbSources: List<MediaSourceConfig>,
    savedUsbPasswordKeys: Set<String>,
    hasUsbTreePermission: (String) -> Boolean,
    onRequestAllFilesAccess: () -> Unit,
    onOpenMountedVolume: (MountedStorageVolume) -> Unit,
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editingWebDavSource by remember { mutableStateOf<MediaSourceConfig?>(null) }
    var showWebDavDialog by remember { mutableStateOf(false) }
    var editingSmbSource by remember { mutableStateOf<MediaSourceConfig?>(null) }
    var showSmbDialog by remember { mutableStateOf(false) }
    var usbRefreshTick by remember { mutableIntStateOf(0) }
    var unlockTarget by remember { mutableStateOf<Triple<String, Pair<Int, Int>, UsbDiskPartition>?>(null) }

    // Listen dynamically for USB OTG attach/detach, media mount/unmount, and USB Host permission grants
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    ACTION_USB_HOST_PERMISSION -> {
                        val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                        val dev = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                        }
                        onRefreshDirectUsbDevices()
                        if (granted && dev != null) {
                            onScanDirectUsbDevice(dev.deviceName)
                        }
                    }
                    UsbManager.ACTION_USB_DEVICE_ATTACHED,
                    UsbManager.ACTION_USB_DEVICE_DETACHED,
                    Intent.ACTION_MEDIA_MOUNTED,
                    Intent.ACTION_MEDIA_UNMOUNTED,
                    Intent.ACTION_MEDIA_EJECT -> {
                        usbRefreshTick++
                        onRefreshDirectUsbDevices()
                    }
                }
            }
        }
        val usbFilter = IntentFilter().apply {
            addAction(ACTION_USB_HOST_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(context, receiver, usbFilter, ContextCompat.RECEIVER_NOT_EXPORTED)

        val mediaFilter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addDataScheme("file")
        }
        ContextCompat.registerReceiver(context, receiver, mediaFilter, ContextCompat.RECEIVER_EXPORTED)

        onRefreshDirectUsbDevices()
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    // Zero-permission Internal Storage persistent folder picker
    val internalFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        val uri = data?.data
        if (uri != null) {
            onAddInternalStorageTreeUri(uri, data.flags)
            usbRefreshTick++
        }
    }

    // Zero-permission Android Photo Picker for Internal Storage videos & photos
    val internalMediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            onOpenPickedInternalMedia(uris)
        }
    }

    val internalStorageSources = remember(savedSources) {
        savedSources.filter {
            it.type == MediaSourceType.INTERNAL_STORAGE || it.type == MediaSourceType.USB_STORAGE
        }
    }
    val networkSources = remember(savedSources) {
        savedSources.filter {
            it.type != MediaSourceType.INTERNAL_STORAGE &&
                it.type != MediaSourceType.USB_STORAGE &&
                it.type != MediaSourceType.LOCAL_DEVICE_STORAGE
        }
    }

    fun requestUsbHostHardwarePermission(deviceName: String) {
        val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return
        val usbDevice = usbManager.deviceList.values.firstOrNull { it.deviceName == deviceName } ?: return
        if (usbManager.hasPermission(usbDevice)) {
            onScanDirectUsbDevice(deviceName)
            return
        }
        val intent = Intent(ACTION_USB_HOST_PERMISSION).setPackage(context.packageName)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val pendingIntent = PendingIntent.getBroadcast(context, usbDevice.deviceId, intent, flags)
        usbManager.requestPermission(usbDevice, pendingIntent)
    }

    val dimens = LocalDriveCineDimens.current
    LazyColumn(
        contentPadding = PaddingValues(
            horizontal = dimens.screenHorizontalPadding,
            vertical = if (dimens.isCompactPhone) 8.dp else 12.dp
        ),
        verticalArrangement = Arrangement.spacedBy(dimens.itemSpacing),
        modifier = modifier
            .fillMaxSize()
            .testTag("sources_manager_list")
    ) {
        // 1. Google Drive Cloud Card
        item {
            SourcesSectionTitle(
                title = stringResource(R.string.sources_cloud_section),
                accent = CinemaAmber
            )
        }

        item {
            val isActive = isGoogleDriveConnected && activeSourceId == MediaSourceConfig.GOOGLE_DRIVE_ID
            Surface(
                onClick = {
                    if (isGoogleDriveConnected) {
                        onSelectSource(MediaSourceConfig.GOOGLE_DRIVE_ID)
                    } else {
                        onConnectGoogleDrive()
                    }
                },
                shape = RoundedCornerShape(dimens.cardCorner),
                color = if (isActive) CinemaAmberContainer.copy(alpha = 0.45f) else ObsidianSurface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isActive) CinemaAmber else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("source_card_google_drive")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(dimens.cardPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (dimens.isCompactPhone) 10.dp else 12.dp)
                ) {
                    SourceIconBadge(
                        icon = Icons.Rounded.CloudDone,
                        accent = CinemaAmber
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Google Drive",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isGoogleDriveConnected) {
                                user.emailAddress.ifBlank { user.displayName }
                            } else {
                                stringResource(R.string.sources_drive_connect_hint)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isActive) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = CinemaAmber,
                            modifier = Modifier.size(22.dp)
                        )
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

        // Quick-Connect Popular Cloud Presets via WebDAV (Yandex Disk, Nextcloud, pCloud, Koofr)
        item {
            Spacer(modifier = Modifier.height(4.dp))
            SourcesSectionTitle(
                title = stringResource(R.string.sources_cloud_presets_section),
                accent = CloudCyan
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CloudWebDavPresetCard(
                        title = "Yandex Disk",
                        accent = Color(0xFFFFCC00),
                        testTag = "preset_yandex_disk",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            editingWebDavSource = MediaSourceConfig(
                                id = "",
                                type = MediaSourceType.WEBDAV,
                                name = "Yandex Disk",
                                baseUrl = "https://webdav.yandex.com"
                            )
                            showWebDavDialog = true
                        }
                    )
                    CloudWebDavPresetCard(
                        title = "Nextcloud",
                        accent = Color(0xFF0082C9),
                        testTag = "preset_nextcloud",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            editingWebDavSource = MediaSourceConfig(
                                id = "",
                                type = MediaSourceType.WEBDAV,
                                name = "Nextcloud",
                                baseUrl = "https://sunucunuz/remote.php/dav/files/kullanici/"
                            )
                            showWebDavDialog = true
                        }
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CloudWebDavPresetCard(
                        title = "pCloud",
                        accent = Color(0xFF17BEBB),
                        testTag = "preset_pcloud",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            editingWebDavSource = MediaSourceConfig(
                                id = "",
                                type = MediaSourceType.WEBDAV,
                                name = "pCloud",
                                baseUrl = "https://ewebdav.pcloud.com"
                            )
                            showWebDavDialog = true
                        }
                    )
                    CloudWebDavPresetCard(
                        title = "Koofr",
                        accent = Color(0xFF4CAF50),
                        testTag = "preset_koofr",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            editingWebDavSource = MediaSourceConfig(
                                id = "",
                                type = MediaSourceType.WEBDAV,
                                name = "Koofr",
                                baseUrl = "https://app.koofr.net/dav/Koofr"
                            )
                            showWebDavDialog = true
                        }
                    )
                }
            }
        }

        // 2. Add New Connection Options (WebDAV, HTTP/HTTPS, NAS/SMB, Native Android File Manager USB)
        item {
            Spacer(modifier = Modifier.height(4.dp))
            SourcesSectionTitle(
                title = stringResource(R.string.sources_add_section),
                accent = CloudCyan
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AddConnectionTile(
                    icon = Icons.Rounded.Language,
                    accent = CloudCyan,
                    title = stringResource(R.string.source_add_webdav_title),
                    subtitle = stringResource(R.string.source_add_webdav_desc),
                    testTag = "add_webdav_source_button",
                    onClick = {
                        editingWebDavSource = MediaSourceConfig(
                            id = "",
                            type = MediaSourceType.WEBDAV,
                            name = "",
                            baseUrl = "https://"
                        )
                        showWebDavDialog = true
                    }
                )

                AddConnectionTile(
                    icon = Icons.Rounded.Dns,
                    accent = CinemaAmber,
                    title = stringResource(R.string.source_add_http_title),
                    subtitle = stringResource(R.string.source_add_http_desc),
                    testTag = "add_http_source_button",
                    onClick = {
                        editingWebDavSource = MediaSourceConfig(
                            id = "",
                            type = MediaSourceType.HTTP_SERVER,
                            name = "",
                            baseUrl = "http://"
                        )
                        showWebDavDialog = true
                    }
                )

                AddConnectionTile(
                    icon = Icons.Rounded.Storage,
                    accent = ReelCoral,
                    title = stringResource(R.string.source_add_smb_title),
                    subtitle = stringResource(R.string.source_add_smb_desc),
                    testTag = "add_smb_source_button",
                    onClick = {
                        editingSmbSource = MediaSourceConfig(
                            id = "",
                            type = MediaSourceType.SMB_NAS,
                            name = "",
                            port = 445
                        )
                        showSmbDialog = true
                    }
                )
            }
        }

        // Dedicated Internal Storage ("Dahili Depolama") section (zero broad permissions)
        item {
            Spacer(modifier = Modifier.height(4.dp))
            SourcesSectionTitle(
                title = stringResource(R.string.sources_internal_storage_section),
                accent = CloudCyan
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val isLocalActive = activeSourceId == MediaSourceConfig.LOCAL_DEVICE_ID
                Surface(
                    onClick = { onSelectSource(MediaSourceConfig.LOCAL_DEVICE_ID) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (isLocalActive) CinemaAmberContainer.copy(alpha = 0.45f) else ObsidianSurface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isLocalActive) CinemaAmber else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("source_card_local_device_storage")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SourceIconBadge(
                                icon = Icons.Rounded.PhoneAndroid,
                                accent = CinemaAmber
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.fm_internal_storage_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val freeStr = FormatUtils.formatFileSize(localStorageStats.freeBytes).ifEmpty { "-" }
                                val totalStr = FormatUtils.formatFileSize(localStorageStats.totalBytes).ifEmpty { "-" }
                                Text(
                                    text = stringResource(R.string.fm_storage_capacity_summary, freeStr, totalStr),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isLocalActive) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = CinemaAmber,
                                    modifier = Modifier.size(22.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (localStorageStats.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { localStorageStats.usedFraction },
                                color = if (localStorageStats.usedFraction > 0.85f) ReelCoral else CinemaAmber,
                                trackColor = ObsidianSurfaceHighest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }
                        if (!localStorageStats.hasAllFilesAccess) {
                            Button(
                                onClick = onRequestAllFilesAccess,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CinemaAmber,
                                    contentColor = ObsidianBase
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("sources_grant_all_files_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.fm_all_files_grant_btn),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Text(
                                text = stringResource(R.string.fm_all_files_active_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = CloudCyan,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Directly mounted removable USB drives / SD cards (opened in-app without Android file picker)
                mountedRemovableVolumes.forEach { vol ->
                    Surface(
                        onClick = { onOpenMountedVolume(vol) },
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianSurface,
                        border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("source_mounted_usb_${vol.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SourceIconBadge(icon = Icons.Rounded.Usb, accent = CinemaAmber)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = vol.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val freeStr = FormatUtils.formatFileSize(vol.freeBytes).ifEmpty { "-" }
                                val totalStr = FormatUtils.formatFileSize(vol.totalBytes).ifEmpty { "-" }
                                Text(
                                    text = "${vol.rootPath} • $freeStr boş / $totalStr",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = CinemaAmber
                            )
                        }
                    }
                }

                AddConnectionTile(
                    icon = Icons.Rounded.FolderOpen,
                    accent = CloudCyan,
                    title = stringResource(R.string.source_add_internal_folder_title),
                    subtitle = stringResource(R.string.source_add_internal_folder_desc),
                    testTag = "add_internal_folder_button",
                    onClick = {
                        internalFolderLauncher.launch(
                            UsbStorageClient.buildGrantInternalStorageTreeIntent(context)
                        )
                    }
                )

                AddConnectionTile(
                    icon = Icons.Rounded.PermMedia,
                    accent = CinemaAmber,
                    title = stringResource(R.string.source_pick_internal_media_title),
                    subtitle = stringResource(R.string.source_pick_internal_media_desc),
                    testTag = "pick_internal_media_button",
                    onClick = {
                        internalMediaPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                        )
                    }
                )
            }
        }

        if (internalStorageSources.isNotEmpty()) {
            items(internalStorageSources, key = { it.id }) { source ->
                val isActive = activeSourceId == source.id
                val hasGrant = remember(source.treeUri, usbRefreshTick) {
                    hasUsbTreePermission(source.treeUri)
                }
                SavedSourceRowCard(
                    source = source,
                    isActive = isActive,
                    hasPersistedUsbPermission = hasGrant,
                    onClick = {
                        if (!hasGrant) {
                            internalFolderLauncher.launch(
                                UsbStorageClient.buildGrantInternalStorageTreeIntent(
                                    context,
                                    runCatching { Uri.parse(source.treeUri) }.getOrNull()
                                )
                            )
                        } else {
                            onSelectSource(source.id)
                        }
                    },
                    onRenewUsbPermission = if (!hasGrant) {
                        {
                            internalFolderLauncher.launch(
                                UsbStorageClient.buildGrantInternalStorageTreeIntent(
                                    context,
                                    runCatching { Uri.parse(source.treeUri) }.getOrNull()
                                )
                            )
                        }
                    } else null,
                    onEdit = null,
                    onDelete = { onDeleteSource(source.id) }
                )
            }
        }

        // Direct USB Host Mass Storage Disks (APFS Encrypted, APFS, BitLocker / BitLocker To Go, exFAT, NTFS)
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SourcesSectionTitle(
                    title = stringResource(R.string.sources_direct_usb_section),
                    accent = ReelCoral
                )
                OutlinedButton(
                    onClick = {
                        usbRefreshTick++
                        onRefreshDirectUsbDevices()
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.55f)),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scan_direct_usb_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = CinemaAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.sources_direct_usb_scan_btn),
                        color = CinemaAmber,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (directUsbDevices.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.sources_direct_usb_empty_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.sources_direct_usb_empty_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(directUsbDevices, key = { it.deviceName }) { usbDev ->
                DirectUsbDeviceCard(
                    device = usbDev,
                    savedPasswordKeys = savedUsbPasswordKeys,
                    onRequestHardwarePermission = { requestUsbHostHardwarePermission(usbDev.deviceName) },
                    onRescanPartitions = { onScanDirectUsbDevice(usbDev.deviceName) },
                    onOpenOrUnlockPartition = { partition ->
                        if (partition.requiresPassword) {
                            unlockTarget = Triple(usbDev.deviceName, usbDev.vendorId to usbDev.productId, partition)
                        } else {
                            scope.launch {
                                onUnlockAndMountDirectUsb(usbDev.deviceName, partition, null, false)
                            }
                        }
                    },
                    onForgetSavedPassword = { partition ->
                        onForgetSavedUsbPassword(usbDev.vendorId, usbDev.productId, partition)
                    }
                )
            }
        }

        // Unlocked Volatile APFS (Encrypted) / BitLocker Sessions
        if (mountedDirectUsbSources.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                SourcesSectionTitle(
                    title = stringResource(R.string.sources_unlocked_usb_section),
                    accent = CinemaAmber
                )
            }
            items(mountedDirectUsbSources, key = { it.id }) { mounted ->
                UnlockedDirectUsbCard(
                    source = mounted,
                    isActive = activeSourceId == mounted.id,
                    onOpen = { onSelectSource(mounted.id) },
                    onLockAndUnmount = { onUnmountDirectUsbSource(mounted.id) }
                )
            }
        }

        // 3. Saved External Network Connections (WebDAV, HTTP/HTTPS, SMB/NAS)
        if (networkSources.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                SourcesSectionTitle(
                    title = stringResource(R.string.sources_saved_section),
                    accent = CinemaAmber
                )
            }

            items(networkSources, key = { it.id }) { source ->
                val isActive = activeSourceId == source.id
                SavedSourceRowCard(
                    source = source,
                    isActive = isActive,
                    hasPersistedUsbPermission = true,
                    onClick = { onSelectSource(source.id) },
                    onRenewUsbPermission = null,
                    onEdit = if (source.type != MediaSourceType.USB_DIRECT_DISK) {
                        {
                            if (source.type == MediaSourceType.SMB_NAS) {
                                editingSmbSource = source
                                showSmbDialog = true
                            } else {
                                editingWebDavSource = source
                                showWebDavDialog = true
                            }
                        }
                    } else null,
                    onDelete = { onDeleteSource(source.id) }
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(20.dp))
        }
    }

    unlockTarget?.let { (devName, vidPid, partition) ->
        val savedPw = remember(vidPid, partition) {
            onGetSavedUsbPassword(vidPid.first, vidPid.second, partition)
        }
        EncryptedUsbUnlockDialog(
            partition = partition,
            initialSavedPassword = savedPw,
            onDismiss = { unlockTarget = null },
            onUnlock = { pass, rememberPw ->
                onUnlockAndMountDirectUsb(devName, partition, pass, rememberPw)
            }
        )
    }

    if (showWebDavDialog && editingWebDavSource != null) {
        WebDavHttpConnectionDialog(
            initial = editingWebDavSource!!,
            onDismiss = { showWebDavDialog = false },
            onTest = onTestSource,
            onSave = { config ->
                showWebDavDialog = false
                onSaveSource(config)
            }
        )
    }

    if (showSmbDialog && editingSmbSource != null) {
        SmbNasConnectionDialog(
            initial = editingSmbSource!!,
            onDismiss = { showSmbDialog = false },
            onTest = onTestSource,
            onSave = { config ->
                showSmbDialog = false
                onSaveSource(config)
            }
        )
    }
}

@Composable
private fun CloudWebDavPresetCard(
    title: String,
    accent: Color,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun SourcesSectionTitle(
    title: String,
    accent: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(vertical = 2.dp)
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
}

@Composable
private fun SourceIconBadge(
    icon: ImageVector,
    accent: Color
) {
    val dimens = LocalDriveCineDimens.current
    Surface(
        shape = RoundedCornerShape(if (dimens.isCompactPhone) 10.dp else 12.dp),
        color = accent.copy(alpha = 0.14f),
        modifier = Modifier.size(dimens.iconBadgeSize)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(dimens.iconMedium)
            )
        }
    }
}

@Composable
private fun AddConnectionTile(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    val dimens = LocalDriveCineDimens.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(dimens.cardCorner),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = dimens.cardPadding,
                    vertical = if (dimens.isCompactPhone) 9.dp else 12.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (dimens.isCompactPhone) 10.dp else 12.dp)
        ) {
            SourceIconBadge(icon = icon, accent = accent)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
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
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = accent
            )
        }
    }
}

@Composable
private fun SavedSourceRowCard(
    source: MediaSourceConfig,
    isActive: Boolean,
    hasPersistedUsbPermission: Boolean = true,
    onClick: () -> Unit,
    onRenewUsbPermission: (() -> Unit)? = null,
    onEdit: (() -> Unit)?,
    onDelete: () -> Unit
) {
    val (icon, accent, typeTag) = when (source.type) {
        MediaSourceType.LOCAL_DEVICE_STORAGE -> Triple(Icons.Rounded.PhoneAndroid, CinemaAmber, "Dahili")
        MediaSourceType.WEBDAV -> Triple(Icons.Rounded.Language, CloudCyan, "WebDAV")
        MediaSourceType.HTTP_SERVER -> Triple(Icons.Rounded.Dns, CinemaAmber, "HTTP/S")
        MediaSourceType.SMB_NAS -> Triple(Icons.Rounded.Storage, ReelCoral, "NAS / SMB")
        MediaSourceType.INTERNAL_STORAGE, MediaSourceType.USB_STORAGE -> Triple(Icons.Rounded.FolderOpen, CloudCyan, "Dahili")
        MediaSourceType.USB_DIRECT_DISK -> Triple(Icons.Rounded.Usb, CinemaAmber, "USB Disk")
        MediaSourceType.GOOGLE_DRIVE -> Triple(Icons.Rounded.CloudDone, CinemaAmber, "Drive")
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isActive) CinemaAmberContainer.copy(alpha = 0.4f) else ObsidianSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) CinemaAmber else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("saved_source_${source.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SourceIconBadge(icon = icon, accent = accent)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = source.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = accent.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = typeTag,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                if (source.type == MediaSourceType.INTERNAL_STORAGE || source.type == MediaSourceType.USB_STORAGE) {
                    Text(
                        text = stringResource(
                            if (hasPersistedUsbPermission) R.string.usb_perm_active_badge
                            else R.string.usb_perm_renew_badge
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hasPersistedUsbPermission) CloudCyan else MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        text = source.subtitleLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (onRenewUsbPermission != null) {
                TextButton(
                    onClick = onRenewUsbPermission,
                    modifier = Modifier.testTag("renew_usb_perm_${source.id}")
                ) {
                    Text(
                        text = stringResource(R.string.usb_perm_renew_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = CinemaAmber
                    )
                }
            }

            if (onEdit != null) {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("edit_source_${source.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.action_edit),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_source_${source.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.action_delete),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun WebDavHttpConnectionDialog(
    initial: MediaSourceConfig,
    onDismiss: () -> Unit,
    onTest: suspend (MediaSourceConfig) -> Result<String>,
    onSave: (MediaSourceConfig) -> Unit
) {
    val scope = rememberCoroutineScope()
    var type by rememberSaveable { mutableStateOf(initial.type) }
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var baseUrl by rememberSaveable { mutableStateOf(initial.baseUrl) }
    var username by rememberSaveable { mutableStateOf(initial.username) }
    var password by rememberSaveable { mutableStateOf(initial.password) }
    var isTesting by remember { mutableStateOf(false) }
    var testResultText by remember { mutableStateOf<String?>(null) }
    var testIsError by remember { mutableStateOf(false) }

    fun buildCandidate(): MediaSourceConfig {
        val rawUrl = baseUrl.trim()
        val finalUrl = if (rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true)) {
            rawUrl
        } else {
            "http://$rawUrl"
        }
        return initial.copy(
            type = type,
            name = name.trim().ifBlank {
                if (type == MediaSourceType.WEBDAV) "WebDAV Sunucu" else "HTTP Medya Sunucusu"
            },
            baseUrl = finalUrl,
            username = username.trim(),
            password = password
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated,
        title = {
            Text(
                text = if (type == MediaSourceType.WEBDAV) {
                    stringResource(R.string.source_dialog_webdav_title)
                } else {
                    stringResource(R.string.source_dialog_http_title)
                },
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilterChip(
                        selected = type == MediaSourceType.WEBDAV,
                        onClick = { type = MediaSourceType.WEBDAV },
                        label = { Text("WebDAV") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CinemaAmberContainer,
                            selectedLabelColor = CinemaAmber
                        )
                    )
                    FilterChip(
                        selected = type == MediaSourceType.HTTP_SERVER,
                        onClick = { type = MediaSourceType.HTTP_SERVER },
                        label = { Text("HTTP / HTTPS") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CinemaAmberContainer,
                            selectedLabelColor = CinemaAmber
                        )
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.source_field_name)) },
                    placeholder = { Text("Örn: Ev Nextcloud / NAS WebDAV") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("webdav_name_input")
                )

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text(stringResource(R.string.source_field_url)) },
                    placeholder = { Text("http://192.168.1.10:5005/ veya https://...") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("webdav_url_input")
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.source_field_username_opt)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("webdav_user_input")
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.source_field_password_opt)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("webdav_pass_input")
                )

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            isTesting = true
                            testResultText = null
                            val res = onTest(buildCandidate())
                            isTesting = false
                            res.onSuccess { msg ->
                                testIsError = false
                                testResultText = msg
                            }.onFailure { err ->
                                testIsError = true
                                testResultText = err.localizedMessage ?: "Bağlantı kurulamadı."
                            }
                        }
                    },
                    enabled = !isTesting && baseUrl.trim().length >= 8,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("webdav_test_button")
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = CinemaAmber
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(stringResource(R.string.source_action_test))
                }

                if (!testResultText.isNullOrBlank()) {
                    Text(
                        text = testResultText.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (testIsError) MaterialTheme.colorScheme.error else CloudCyan
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(buildCandidate()) },
                enabled = baseUrl.trim().length >= 8,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CinemaAmber,
                    contentColor = ObsidianBase
                ),
                modifier = Modifier.testTag("webdav_save_button")
            ) {
                Text(stringResource(R.string.source_action_save), fontWeight = FontWeight.Bold)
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
private fun SmbNasConnectionDialog(
    initial: MediaSourceConfig,
    onDismiss: () -> Unit,
    onTest: suspend (MediaSourceConfig) -> Result<String>,
    onSave: (MediaSourceConfig) -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var host by rememberSaveable { mutableStateOf(initial.host) }
    var portText by rememberSaveable { mutableStateOf(if (initial.port > 0) initial.port.toString() else "445") }
    var shareName by rememberSaveable { mutableStateOf(initial.shareName) }
    var domain by rememberSaveable { mutableStateOf(initial.domain) }
    var username by rememberSaveable { mutableStateOf(initial.username) }
    var password by rememberSaveable { mutableStateOf(initial.password) }
    var isTesting by remember { mutableStateOf(false) }
    var testResultText by remember { mutableStateOf<String?>(null) }
    var testIsError by remember { mutableStateOf(false) }

    fun buildCandidate(): MediaSourceConfig {
        val cleanHost = host.trim()
            .removePrefix("smb://")
            .removePrefix("\\\\")
            .substringBefore('/')
        return initial.copy(
            type = MediaSourceType.SMB_NAS,
            name = name.trim().ifBlank { "$cleanHost / ${shareName.trim()}" },
            host = cleanHost,
            port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: 445,
            shareName = shareName.trim().trim('/', '\\'),
            domain = domain.trim(),
            username = username.trim(),
            password = password
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated,
        title = {
            Text(
                text = stringResource(R.string.source_dialog_smb_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.source_field_name)) },
                    placeholder = { Text("Örn: Ev NAS / Synology") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smb_name_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text(stringResource(R.string.source_field_host)) },
                        placeholder = { Text("192.168.1.20") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("smb_host_input")
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.width(88.dp)
                    )
                }

                OutlinedTextField(
                    value = shareName,
                    onValueChange = { shareName = it },
                    label = { Text(stringResource(R.string.source_field_share)) },
                    placeholder = { Text("Örn: Media, Filmler, public") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smb_share_input")
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.source_field_smb_user)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smb_user_input")
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.source_field_password_opt)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smb_pass_input")
                )

                OutlinedTextField(
                    value = domain,
                    onValueChange = { domain = it },
                    label = { Text(stringResource(R.string.source_field_domain_opt)) },
                    placeholder = { Text("WORKGROUP") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            isTesting = true
                            testResultText = null
                            val res = onTest(buildCandidate())
                            isTesting = false
                            res.onSuccess { msg ->
                                testIsError = false
                                testResultText = msg
                            }.onFailure { err ->
                                testIsError = true
                                testResultText = err.localizedMessage ?: "SMB bağlantısı kurulamadı."
                            }
                        }
                    },
                    enabled = !isTesting && host.isNotBlank() && shareName.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smb_test_button")
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = CinemaAmber
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(stringResource(R.string.source_action_test))
                }

                if (!testResultText.isNullOrBlank()) {
                    Text(
                        text = testResultText.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (testIsError) MaterialTheme.colorScheme.error else CloudCyan
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(buildCandidate()) },
                enabled = host.isNotBlank() && shareName.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CinemaAmber,
                    contentColor = ObsidianBase
                ),
                modifier = Modifier.testTag("smb_save_button")
            ) {
                Text(stringResource(R.string.source_action_save), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
