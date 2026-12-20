package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import java.util.UUID

enum class ManagedItemKind {
    FOLDER,
    VIDEO,
    IMAGE,
    DOCUMENT
}

/**
 * Unified representation of any browsable file or folder across Internal Storage, SAF,
 * Google Drive, WebDAV, SMB/NAS, and Direct USB sources.
 */
data class FileManagerItem(
    val key: String,
    val itemId: String = key,
    val nativeId: String,
    val name: String,
    val kind: ManagedItemKind,
    val sizeBytes: Long,
    val modifiedTime: String?,
    val mimeType: String,
    val sourceId: String,
    val sourceType: MediaSourceType,
    val parentFolderId: String?,
    val isReadOnly: Boolean = false,
    val customMediaUrl: String? = null,
    val document: DriveDocument? = null,
    val isEncryptedVault: Boolean = false
) {
    val isDirectory: Boolean
        get() = kind == ManagedItemKind.FOLDER

    val isZipArchive: Boolean
        get() = !isDirectory && name.lowercase().endsWith(".zip")

    val isSupportedArchive: Boolean
        get() {
            if (isDirectory) return false
            val lower = name.lowercase()
            return lower.endsWith(".zip") ||
                lower.endsWith(".rar") ||
                lower.endsWith(".tar") ||
                lower.endsWith(".tar.gz") ||
                lower.endsWith(".tgz") ||
                lower.endsWith(".gz")
        }
}

enum class ClipboardMode {
    COPY,
    CUT
}

data class FileClipboardState(
    val mode: ClipboardMode,
    val items: List<FileManagerItem>,
    val sourceId: String = items.firstOrNull()?.sourceId.orEmpty(),
    val sourceType: MediaSourceType = items.firstOrNull()?.sourceType ?: MediaSourceType.LOCAL_DEVICE_STORAGE,
    val sourceFolderId: String = items.firstOrNull()?.parentFolderId.orEmpty()
) {
    val count: Int get() = items.size
    val isEmpty: Boolean get() = items.isEmpty()
}

data class FileTransferProgress(
    val isRunning: Boolean = false,
    val operationLabel: String = "",
    val currentItemName: String = "",
    val completedCount: Int = 0,
    val totalCount: Int = 0
) {
    val fraction: Float
        get() = if (totalCount <= 0) 0f else (completedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
}

/**
 * Represents a single independent browser tab inside the multi-tab File Manager.
 */
data class FileManagerTab(
    val id: String = "tab_${UUID.randomUUID().toString().replace("-", "").take(8)}",
    val sourceId: String = MediaSourceConfig.LOCAL_DEVICE_ID,
    val sourceType: MediaSourceType = MediaSourceType.LOCAL_DEVICE_STORAGE,
    val sourceName: String = "Dahili Depolama",
    val breadcrumbs: List<FolderBreadcrumb> = listOf(
        FolderBreadcrumb("", "Dahili Depolama")
    ),
    val fileFilterMode: FileFilterMode = FileFilterMode.ALL
) {
    val displayTitle: String
        get() = breadcrumbs.lastOrNull()?.name?.ifBlank { sourceName } ?: sourceName

    val currentFolderId: String
        get() = breadcrumbs.lastOrNull()?.id.orEmpty()
}

data class LocalStorageStats(
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val workspacePath: String = "",
    val hasAllFilesAccess: Boolean = false,
    val isShowingDeviceRoot: Boolean = false
) {
    val usedFraction: Float
        get() = if (totalBytes <= 0L) 0f else (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}

/**
 * A mounted storage volume (primary internal storage or removable USB OTG / SD card)
 * directly browsable inside the app when All Files Access is granted.
 */
data class MountedStorageVolume(
    val id: String,
    val name: String,
    val rootPath: String,
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long,
    val isRemovable: Boolean
) {
    val usedFraction: Float
        get() = if (totalBytes <= 0L) 0f else (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}

@JsonClass(generateAdapter = true)
data class FavoriteFolderBookmark(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "sourceId") val sourceId: String,
    @Json(name = "sourceType") val sourceType: MediaSourceType,
    @Json(name = "folderId") val folderId: String,
    @Json(name = "sourceName") val sourceName: String = ""
)

@JsonClass(generateAdapter = true)
data class FavoriteFolderBookmarkList(
    @Json(name = "bookmarks") val bookmarks: List<FavoriteFolderBookmark> = emptyList()
)

data class ItemPropertiesInfo(
    val item: FileManagerItem,
    val locationLabel: String,
    val pathOrId: String,
    val resolvedSizeBytes: Long = item.sizeBytes,
    val folderFileCount: Int? = null,
    val folderSubdirCount: Int? = null,
    val sha256Checksum: String? = null,
    val permissionsLabel: String? = null
)
