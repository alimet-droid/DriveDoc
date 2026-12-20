package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class DriveFileListResponse(
    @Json(name = "nextPageToken") val nextPageToken: String? = null,
    @Json(name = "files") val files: List<DriveFileDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class DriveFileDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "mimeType") val mimeType: String,
    @Json(name = "size") val size: String? = null,
    @Json(name = "modifiedTime") val modifiedTime: String? = null,
    @Json(name = "thumbnailLink") val thumbnailLink: String? = null,
    @Json(name = "hasThumbnail") val hasThumbnail: Boolean? = null,
    @Json(name = "parents") val parents: List<String>? = null,
    @Json(name = "fileExtension") val fileExtension: String? = null,
    @Json(name = "videoMediaMetadata") val videoMediaMetadata: VideoMediaMetadataDto? = null,
    @Json(name = "imageMediaMetadata") val imageMediaMetadata: ImageMediaMetadataDto? = null
)

@JsonClass(generateAdapter = true)
data class VideoMediaMetadataDto(
    @Json(name = "width") val width: Int? = null,
    @Json(name = "height") val height: Int? = null,
    @Json(name = "durationMillis") val durationMillis: String? = null
)

@JsonClass(generateAdapter = true)
data class ImageMediaMetadataDto(
    @Json(name = "width") val width: Int? = null,
    @Json(name = "height") val height: Int? = null
)

@JsonClass(generateAdapter = true)
data class DriveAboutResponse(
    @Json(name = "user") val user: DriveUserDto? = null
)

@JsonClass(generateAdapter = true)
data class DriveUserDto(
    @Json(name = "displayName") val displayName: String? = null,
    @Json(name = "emailAddress") val emailAddress: String? = null,
    @Json(name = "photoLink") val photoLink: String? = null
)

data class DriveUser(
    val displayName: String,
    val emailAddress: String,
    val photoLink: String?
)

data class DriveFolder(
    val id: String,
    val name: String,
    val modifiedTime: String?,
    val isEncryptedVault: Boolean = false
)

data class DriveVideo(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val modifiedTime: String?,
    val driveThumbnailLink: String?,
    val hasDriveThumbnail: Boolean,
    val width: Int?,
    val height: Int?,
    val durationMillis: Long?,
    val fileExtension: String?,
    val parentFolderId: String? = null,
    val customStreamUrl: String? = null,
    val sourceId: String = MediaSourceConfig.GOOGLE_DRIVE_ID,
    val nativeId: String? = null
) {
    val streamUrl: String
        get() = customStreamUrl
            ?: "https://www.googleapis.com/drive/v3/files/$id?alt=media&supportsAllDrives=true"

    val shareUrl: String
        get() = customStreamUrl
            ?: "https://drive.google.com/file/d/$id/view?usp=sharing"

    val isLocalContentUri: Boolean
        get() = streamUrl.startsWith("content://", ignoreCase = true) ||
            streamUrl.startsWith("file://", ignoreCase = true)

    val effectiveMimeType: String
        get() {
            if (mimeType.startsWith("video/", ignoreCase = true)) return mimeType
            return when (formatLabel.lowercase()) {
                "mp4", "m4v" -> "video/mp4"
                "mkv" -> "video/x-matroska"
                "mov" -> "video/quicktime"
                "webm" -> "video/webm"
                "avi" -> "video/x-msvideo"
                "3gp" -> "video/3gpp"
                "ts", "m2ts" -> "video/mp2t"
                else -> "video/*"
            }
        }

    val resolutionLabel: String?
        get() {
            val h = height ?: return null
            return when {
                h >= 2160 -> "4K"
                h >= 1440 -> "1440p"
                h >= 1080 -> "1080p"
                h >= 720 -> "720p"
                h >= 480 -> "480p"
                h > 0 -> "${h}p"
                else -> null
            }
        }

    val formatLabel: String
        get() {
            val ext = fileExtension?.uppercase()?.takeIf { it.isNotBlank() }
                ?: name.substringAfterLast('.', "").uppercase().takeIf { it.length in 2..5 }
            return ext ?: mimeType.substringAfter('/', "VIDEO").uppercase()
        }
}

data class DriveImage(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val modifiedTime: String?,
    val driveThumbnailLink: String?,
    val hasDriveThumbnail: Boolean,
    val width: Int?,
    val height: Int?,
    val fileExtension: String?,
    val customMediaUrl: String? = null,
    val sourceId: String = MediaSourceConfig.GOOGLE_DRIVE_ID,
    val nativeId: String? = null,
    val parentFolderId: String? = null
) {
    val mediaUrl: String
        get() = customMediaUrl
            ?: "https://www.googleapis.com/drive/v3/files/$id?alt=media&supportsAllDrives=true"

    val isLocalContentUri: Boolean
        get() = mediaUrl.startsWith("content://", ignoreCase = true) ||
            mediaUrl.startsWith("file://", ignoreCase = true)

    val formatLabel: String
        get() {
            val ext = fileExtension?.uppercase()?.takeIf { it.isNotBlank() }
                ?: name.substringAfterLast('.', "").uppercase().takeIf { it.length in 2..5 }
            return ext ?: mimeType.substringAfter('/', "IMG").uppercase()
        }

    val dimensionsLabel: String?
        get() {
            val w = width ?: return null
            val h = height ?: return null
            return if (w > 0 && h > 0) "${w}×${h}" else null
        }
}

data class DriveDocument(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val modifiedTime: String?,
    val fileExtension: String?,
    val kind: DocumentKind,
    val parentFolderId: String? = null,
    val sourceId: String = MediaSourceConfig.GOOGLE_DRIVE_ID,
    val remotePathOrUrl: String? = null,
    val isReadOnlySource: Boolean = false
) {
    val isEditableInApp: Boolean
        get() = MediaFileClassifier.isEditableDocumentKind(kind)

    val canSaveBackToSource: Boolean
        get() = isEditableInApp && !isReadOnlySource && !MediaFileClassifier.isGoogleWorkspaceNativeMime(mimeType)

    val badgeLabel: String
        get() {
            val ext = fileExtension?.uppercase()?.takeIf { it.length in 1..5 }
                ?: MediaFileClassifier.extensionOf(name).uppercase().takeIf { it.length in 1..5 }
            if (ext != null) return ext
            return when (kind) {
                DocumentKind.PDF -> "PDF"
                DocumentKind.DOCX -> "DOCX"
                DocumentKind.XLSX -> "XLSX"
                DocumentKind.PPTX -> "PPTX"
                DocumentKind.MARKDOWN -> "MD"
                DocumentKind.CSV -> "CSV"
                DocumentKind.CODE -> "KOD"
                DocumentKind.TEXT -> "TXT"
                DocumentKind.AUDIO -> "SES"
                DocumentKind.ARCHIVE -> "ZIP"
                DocumentKind.OTHER -> "DOSYA"
            }
        }
}

enum class FileFilterMode {
    ALL,
    DOCUMENTS,
    VIDEOS,
    IMAGES
}

data class DriveSubtitle(
    val id: String,
    val name: String,
    val extension: String,
    val customMediaUrl: String? = null
) {
    val mediaUrl: String
        get() = customMediaUrl
            ?: "https://www.googleapis.com/drive/v3/files/$id?alt=media&supportsAllDrives=true"

    val subtitleMimeType: String
        get() = when (extension.lowercase()) {
            "vtt" -> "text/vtt"
            "ass", "ssa" -> "text/x-ssa"
            "ttml", "xml", "dfxp" -> "application/ttml+xml"
            else -> "application/x-subrip"
        }
}

data class FolderBreadcrumb(
    val id: String,
    val name: String
)

enum class BrowserTab {
    FOLDERS,
    ALL_VIDEOS,
    SHARED,
    SOURCES
}

enum class SortOrder(val driveOrderBy: String) {
    MODIFIED_DESC("folder,modifiedTime desc"),
    NAME_ASC("folder,name"),
    SIZE_DESC("folder,quotaBytesUsed desc"),
    TYPE_ASC("folder,name")
}

enum class ThumbnailSource {
    DRIVE,
    EXTRACTED_FRAME
}

sealed interface ThumbnailState {
    data object Idle : ThumbnailState
    data object Loading : ThumbnailState
    data class Ready(
        val localFilePath: String,
        val source: ThumbnailSource,
        val extractedDurationMillis: Long? = null,
        val extractedWidth: Int? = null,
        val extractedHeight: Int? = null
    ) : ThumbnailState

    data object Failed : ThumbnailState
}

sealed interface FolderCoverState {
    data object Idle : FolderCoverState
    data object Loading : FolderCoverState
    data class Ready(
        val localFilePath: String,
        val isFromVideo: Boolean
    ) : FolderCoverState

    data object Empty : FolderCoverState
}
