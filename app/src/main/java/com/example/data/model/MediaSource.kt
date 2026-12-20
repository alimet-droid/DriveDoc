package com.example.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import java.security.MessageDigest

enum class MediaSourceType {
    LOCAL_DEVICE_STORAGE,
    GOOGLE_DRIVE,
    WEBDAV,
    HTTP_SERVER,
    SMB_NAS,
    INTERNAL_STORAGE,
    USB_STORAGE,
    USB_DIRECT_DISK
}

@JsonClass(generateAdapter = true)
data class MediaSourceConfig(
    @Json(name = "id") val id: String,
    @Json(name = "type") val type: MediaSourceType,
    @Json(name = "name") val name: String,
    @Json(name = "baseUrl") val baseUrl: String = "",
    @Json(name = "host") val host: String = "",
    @Json(name = "port") val port: Int = 445,
    @Json(name = "shareName") val shareName: String = "",
    @Json(name = "domain") val domain: String = "",
    @Json(name = "username") val username: String = "",
    @Json(name = "password") val password: String = "",
    @Json(name = "treeUri") val treeUri: String = ""
) {
    val subtitleLabel: String
        get() = when (type) {
            MediaSourceType.LOCAL_DEVICE_STORAGE -> "Cihaz Dahili Depolama Alanı"
            MediaSourceType.GOOGLE_DRIVE -> "Google Drive"
            MediaSourceType.WEBDAV -> baseUrl.ifBlank { "WebDAV" }
            MediaSourceType.HTTP_SERVER -> baseUrl.ifBlank { "HTTP / HTTPS" }
            MediaSourceType.SMB_NAS -> {
                val portSuffix = if (port != 445 && port > 0) ":$port" else ""
                val sharePart = if (shareName.isNotBlank()) "/$shareName" else ""
                "smb://$host$portSuffix$sharePart"
            }
            MediaSourceType.INTERNAL_STORAGE -> "Dahili Depolama Klasörü"
            MediaSourceType.USB_STORAGE -> "Dahili Depolama / Klasör"
            MediaSourceType.USB_DIRECT_DISK -> shareName.ifBlank { "Şifreli USB Disk" }
        }

    val isWritableSource: Boolean
        get() = when (type) {
            MediaSourceType.LOCAL_DEVICE_STORAGE,
            MediaSourceType.GOOGLE_DRIVE,
            MediaSourceType.WEBDAV,
            MediaSourceType.SMB_NAS,
            MediaSourceType.INTERNAL_STORAGE,
            MediaSourceType.USB_STORAGE -> true
            MediaSourceType.HTTP_SERVER,
            MediaSourceType.USB_DIRECT_DISK -> false
        }

    companion object {
        const val LOCAL_DEVICE_ID = "local_device_storage"
        const val GOOGLE_DRIVE_ID = "google_drive"
    }
}

@JsonClass(generateAdapter = true)
data class MediaSourceConfigList(
    @Json(name = "sources") val sources: List<MediaSourceConfig> = emptyList()
)

enum class DocumentKind {
    TEXT,
    MARKDOWN,
    CODE,
    CSV,
    PDF,
    DOCX,
    XLSX,
    PPTX,
    AUDIO,
    ARCHIVE,
    OTHER
}

/**
 * Shared file classification and deterministic cache-safe ID generation across
 * Google Drive, WebDAV, HTTP/HTTPS, SMB/NAS, Internal Storage, and USB sources.
 */
object MediaFileClassifier {
    val VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "mov", "avi", "webm", "m4v", "3gp", "ts", "wmv", "flv", "mpg", "mpeg", "m2ts"
    )
    val IMAGE_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp"
    )
    val SUBTITLE_EXTENSIONS = setOf(
        "srt", "vtt", "ass", "ssa", "ttml"
    )
    val MARKDOWN_EXTENSIONS = setOf("md", "markdown", "mdown")
    val CSV_EXTENSIONS = setOf("csv", "tsv")
    val PLAIN_TEXT_EXTENSIONS = setOf(
        "txt", "log", "rtf", "ini", "cfg", "conf", "env", "properties", "gitignore", "srt", "vtt", "ass", "ssa"
    )
    val CODE_EXTENSIONS = setOf(
        "json", "xml", "yaml", "yml", "toml", "html", "htm", "css", "scss", "js", "jsx", "ts", "tsx",
        "kt", "kts", "java", "py", "rb", "go", "rs", "c", "h", "cpp", "hpp", "cs", "swift", "php",
        "sh", "bash", "zsh", "sql", "gradle", "dart", "lua", "r", "tex"
    )
    val AUDIO_EXTENSIONS = setOf(
        "mp3", "wav", "flac", "m4a", "aac", "ogg", "opus", "wma", "amr", "mid", "midi"
    )
    val ARCHIVE_EXTENSIONS = setOf(
        "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "apk", "iso", "dmg"
    )

    fun extensionOf(name: String): String {
        val lastDot = name.lastIndexOf('.')
        if (lastDot <= 0 || lastDot == name.lastIndex) return ""
        return name.substring(lastDot + 1).lowercase()
    }

    fun isVideo(name: String, mimeType: String? = null): Boolean {
        if (!mimeType.isNullOrBlank() && mimeType.startsWith("video/", ignoreCase = true)) return true
        return extensionOf(name) in VIDEO_EXTENSIONS
    }

    fun isImage(name: String, mimeType: String? = null): Boolean {
        if (!mimeType.isNullOrBlank() && mimeType.startsWith("image/", ignoreCase = true)) return true
        return extensionOf(name) in IMAGE_EXTENSIONS
    }

    fun isSubtitle(name: String): Boolean {
        return extensionOf(name) in SUBTITLE_EXTENSIONS
    }

    fun classifyDocumentKind(name: String, mimeType: String? = null): DocumentKind {
        val ext = extensionOf(name)
        val mime = mimeType.orEmpty().lowercase()
        return when {
            ext == "pdf" || mime == "application/pdf" -> DocumentKind.PDF
            ext == "docx" || mime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" ||
                mime == "application/vnd.google-apps.document" -> DocumentKind.DOCX
            ext == "xlsx" || mime == "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" ||
                mime == "application/vnd.google-apps.spreadsheet" -> DocumentKind.XLSX
            ext == "pptx" || mime == "application/vnd.openxmlformats-officedocument.presentationml.presentation" ||
                mime == "application/vnd.google-apps.presentation" -> DocumentKind.PPTX
            ext in MARKDOWN_EXTENSIONS || mime == "text/markdown" -> DocumentKind.MARKDOWN
            ext in CSV_EXTENSIONS || mime == "text/csv" -> DocumentKind.CSV
            ext in CODE_EXTENSIONS || mime == "application/json" || mime == "application/xml" ||
                mime == "text/xml" || mime == "text/html" -> DocumentKind.CODE
            ext in PLAIN_TEXT_EXTENSIONS || mime.startsWith("text/") -> DocumentKind.TEXT
            ext in AUDIO_EXTENSIONS || mime.startsWith("audio/") -> DocumentKind.AUDIO
            ext in ARCHIVE_EXTENSIONS || mime.contains("zip") || mime.contains("compressed") -> DocumentKind.ARCHIVE
            else -> DocumentKind.OTHER
        }
    }

    fun isEditableDocumentKind(kind: DocumentKind): Boolean {
        return kind == DocumentKind.TEXT ||
            kind == DocumentKind.MARKDOWN ||
            kind == DocumentKind.CODE ||
            kind == DocumentKind.CSV ||
            kind == DocumentKind.DOCX
    }

    fun isGoogleWorkspaceNativeMime(mimeType: String?): Boolean {
        val m = mimeType.orEmpty().lowercase()
        return m == "application/vnd.google-apps.document" ||
            m == "application/vnd.google-apps.spreadsheet" ||
            m == "application/vnd.google-apps.presentation"
    }

    fun googleExportMimeFor(mimeType: String?): Pair<String, String>? {
        return when (mimeType.orEmpty().lowercase()) {
            "application/vnd.google-apps.document" ->
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx"
            "application/vnd.google-apps.spreadsheet" ->
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx"
            "application/vnd.google-apps.presentation" ->
                "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx"
            else -> null
        }
    }

    fun guessMimeType(name: String, fallback: String): String {
        return when (extensionOf(name)) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "3gp" -> "video/3gpp"
            "ts", "m2ts" -> "video/mp2t"
            "wmv" -> "video/x-ms-wmv"
            "flv" -> "video/x-flv"
            "mpg", "mpeg" -> "video/mpeg"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "bmp" -> "image/bmp"
            "heic" -> "image/heic"
            "heif" -> "image/heif"
            "pdf" -> "application/pdf"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "doc" -> "application/msword"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "xls" -> "application/vnd.ms-excel"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "ppt" -> "application/vnd.ms-powerpoint"
            "txt", "log", "ini", "cfg", "conf" -> "text/plain"
            "md", "markdown" -> "text/markdown"
            "csv" -> "text/csv"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "html", "htm" -> "text/html"
            "zip" -> "application/zip"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "m4a", "aac" -> "audio/mp4"
            "ogg", "opus" -> "audio/ogg"
            else -> fallback
        }
    }

    /**
     * Produces a safe, deterministic [a-zA-Z0-9_-] cache key for any remote URL, SMB path, or USB URI.
     */
    fun safeStableId(prefix: String, rawKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(rawKey.toByteArray(Charsets.UTF_8))
        val hex = digest.take(16).joinToString("") { "%02x".format(it) }
        return "${prefix}_$hex"
    }
}
