package com.example.data.repository

import com.example.data.model.DriveDocument
import com.example.data.model.DriveFileDto
import com.example.data.model.DriveFolder
import com.example.data.model.DriveImage
import com.example.data.model.DriveSubtitle
import com.example.data.model.DriveUser
import com.example.data.model.DriveVideo
import com.example.data.model.MediaFileClassifier
import com.example.data.model.MediaSourceConfig
import com.example.data.model.SortOrder
import com.example.data.network.DriveApiService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.HttpException
import java.io.IOException
import java.net.URLEncoder

data class FolderListingResult(
    val folders: List<DriveFolder>,
    val videos: List<DriveVideo>,
    val images: List<DriveImage>,
    val documents: List<DriveDocument> = emptyList(),
    val nextPageToken: String?
)

sealed interface FolderCoverMedia {
    data class Video(val video: DriveVideo) : FolderCoverMedia
    data class Image(val image: DriveImage) : FolderCoverMedia
}

class SessionExpiredException : Exception("Oturum süresi doldu.")

class DriveApiException(
    message: String,
    val httpCode: Int,
    val actionUrl: String? = null
) : IOException(message)

class DriveRepository(
    private val apiService: DriveApiService,
    private val okHttpClient: OkHttpClient
) {
    suspend fun fetchCurrentUser(): DriveUser {
        return try {
            val response = apiService.getAbout()
            val user = response.user
            DriveUser(
                displayName = user?.displayName?.takeIf { it.isNotBlank() } ?: "Google Drive Kullanıcısı",
                emailAddress = user?.emailAddress.orEmpty(),
                photoLink = user?.photoLink?.takeIf { it.startsWith("https://") }
            )
        } catch (e: HttpException) {
            if (e.code() == 401) throw SessionExpiredException()
            throw parseDriveHttpException(e, "Kullanıcı bilgileri alınamadı")
        }
    }

    suspend fun listFolderContents(
        folderId: String,
        sortOrder: SortOrder,
        pageToken: String? = null
    ): FolderListingResult {
        val safeParent = escapeDriveQueryValue(folderId)
        val query = "'$safeParent' in parents and trashed = false"
        return executeListing(query, sortOrder.driveOrderBy, pageToken)
    }

    suspend fun listAllVideos(
        sortOrder: SortOrder,
        pageToken: String? = null
    ): FolderListingResult {
        val query = "trashed = false and ($VIDEO_ONLY_FILTER)"
        val orderBy = when (sortOrder) {
            SortOrder.MODIFIED_DESC -> "modifiedTime desc"
            SortOrder.NAME_ASC, SortOrder.TYPE_ASC -> "name"
            SortOrder.SIZE_DESC -> "quotaBytesUsed desc"
        }
        return executeListing(query, orderBy, pageToken)
    }

    suspend fun listSharedItems(
        sortOrder: SortOrder,
        pageToken: String? = null
    ): FolderListingResult {
        val query = "sharedWithMe = true and trashed = false"
        return executeListing(query, sortOrder.driveOrderBy, pageToken)
    }

    suspend fun searchDrive(
        rawTerm: String,
        sortOrder: SortOrder,
        pageToken: String? = null
    ): FolderListingResult {
        val safeTerm = escapeDriveQueryValue(rawTerm.trim())
        val query = "name contains '$safeTerm' and trashed = false"
        return executeListing(query, sortOrder.driveOrderBy, pageToken)
    }

    suspend fun downloadDocumentBytes(doc: DriveDocument): ByteArray = withContext(Dispatchers.IO) {
        val exportPair = MediaFileClassifier.googleExportMimeFor(doc.mimeType)
        val url = if (exportPair != null) {
            val encodedMime = URLEncoder.encode(exportPair.first, "UTF-8")
            "https://www.googleapis.com/drive/v3/files/${doc.id}/export?mimeType=$encodedMime"
        } else {
            "https://www.googleapis.com/drive/v3/files/${doc.id}?alt=media&supportsAllDrives=true"
        }
        val req = Request.Builder().url(url).get().build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw SessionExpiredException()
            if (!resp.isSuccessful) {
                throw IOException("Google Drive dosyası indirilemedi (HTTP ${resp.code}).")
            }
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    suspend fun downloadFileBytes(fileId: String): ByteArray = withContext(Dispatchers.IO) {
        val url = "https://www.googleapis.com/drive/v3/files/$fileId?alt=media&supportsAllDrives=true"
        val req = Request.Builder().url(url).get().build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw SessionExpiredException()
            if (!resp.isSuccessful) {
                throw IOException("Google Drive dosyası indirilemedi (HTTP ${resp.code}).")
            }
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    suspend fun uploadDocumentBytes(
        fileId: String,
        bytes: ByteArray,
        mimeType: String
    ): Unit = withContext(Dispatchers.IO) {
        val mediaType = runCatching { mimeType.toMediaType() }.getOrDefault("application/octet-stream".toMediaType())
        val url = "https://www.googleapis.com/upload/drive/v3/files/$fileId?uploadType=media&supportsAllDrives=true"
        val req = Request.Builder()
            .url(url)
            .patch(bytes.toRequestBody(mediaType))
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw SessionExpiredException()
            if (resp.code == 403) {
                throw IOException("Google Drive yazma izni yok (HTTP 403). Çıkış yapıp tam Drive izniyle tekrar bağlanabilir veya 'Farklı Kaydet' ile cihaza kaydedebilirsiniz.")
            }
            if (!resp.isSuccessful) {
                throw IOException("Google Drive dosyası kaydedilemedi (HTTP ${resp.code}).")
            }
        }
    }

    suspend fun createDocument(
        parentFolderId: String,
        fileName: String,
        bytes: ByteArray,
        mimeType: String
    ): DriveDocument = withContext(Dispatchers.IO) {
        val metaJson = JSONObject().apply {
            put("name", fileName)
            put("mimeType", mimeType)
            if (parentFolderId.isNotBlank() && parentFolderId != "all_videos" && parentFolderId != "shared") {
                put("parents", JSONArray().put(parentFolderId))
            }
        }.toString()

        val createReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?supportsAllDrives=true&fields=id,name,mimeType,modifiedTime")
            .post(metaJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        val createdObj = okHttpClient.newCall(createReq).execute().use { resp ->
            if (resp.code == 401) throw SessionExpiredException()
            if (resp.code == 403) {
                throw IOException("Google Drive oluşturma izni yok (HTTP 403). Tam Drive izniyle yeniden oturum açın.")
            }
            if (!resp.isSuccessful) {
                throw IOException("Google Drive dosyası oluşturulamadı (HTTP ${resp.code}).")
            }
            JSONObject(resp.body?.string().orEmpty())
        }
        val newId = createdObj.getString("id")
        if (bytes.isNotEmpty()) {
            uploadDocumentBytes(newId, bytes, mimeType)
        }
        val ext = MediaFileClassifier.extensionOf(fileName).ifBlank { null }
        DriveDocument(
            id = newId,
            name = createdObj.optString("name", fileName),
            mimeType = mimeType,
            sizeBytes = bytes.size.toLong(),
            modifiedTime = createdObj.optString("modifiedTime").takeIf { it.isNotBlank() },
            fileExtension = ext,
            kind = MediaFileClassifier.classifyDocumentKind(fileName, mimeType),
            parentFolderId = parentFolderId,
            sourceId = MediaSourceConfig.GOOGLE_DRIVE_ID,
            remotePathOrUrl = newId,
            isReadOnlySource = false
        )
    }

    suspend fun createFolder(parentFolderId: String, folderName: String) {
        createFolderReturningId(parentFolderId, folderName)
    }

    suspend fun createFolderReturningId(parentFolderId: String, folderName: String): String =
        withContext(Dispatchers.IO) {
            val metaJson = JSONObject().apply {
                put("name", folderName)
                put("mimeType", FOLDER_MIME_TYPE)
                if (parentFolderId.isNotBlank() && parentFolderId != "all_videos" && parentFolderId != "shared") {
                    put("parents", JSONArray().put(parentFolderId))
                }
            }.toString()
            val req = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files?supportsAllDrives=true&fields=id")
                .post(metaJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401) throw SessionExpiredException()
                if (resp.code == 403) {
                    throw IOException("Google Drive klasör oluşturma izni yok (HTTP 403).")
                }
                if (!resp.isSuccessful) {
                    throw IOException("Google Drive klasörü oluşturulamadı (HTTP ${resp.code}).")
                }
                JSONObject(resp.body?.string().orEmpty()).getString("id")
            }
        }

    suspend fun moveItem(
        fileId: String,
        oldParentId: String?,
        newParentId: String,
        newName: String? = null
    ): Unit = withContext(Dispatchers.IO) {
        val targetParent = newParentId.ifBlank { ROOT_FOLDER_ID }
        val removeParam = oldParentId?.takeIf { it.isNotBlank() && it != targetParent && it != "all_videos" && it != "shared" }
        val urlBuilder = StringBuilder("https://www.googleapis.com/drive/v3/files/$fileId?supportsAllDrives=true&addParents=")
            .append(URLEncoder.encode(targetParent, "UTF-8"))
        if (removeParam != null) {
            urlBuilder.append("&removeParents=").append(URLEncoder.encode(removeParam, "UTF-8"))
        }
        val payload = JSONObject().apply {
            if (!newName.isNullOrBlank()) put("name", newName)
        }.toString()
        val req = Request.Builder()
            .url(urlBuilder.toString())
            .patch(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw SessionExpiredException()
            if (resp.code == 403) {
                throw IOException("Google Drive taşıma izni yok (HTTP 403).")
            }
            if (!resp.isSuccessful) {
                throw IOException("Google Drive dosyası taşınamadı (HTTP ${resp.code}).")
            }
        }
    }

    suspend fun copyItem(
        fileId: String,
        targetParentId: String,
        newName: String? = null
    ): String = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            if (!newName.isNullOrBlank()) put("name", newName)
            if (targetParentId.isNotBlank() && targetParentId != "all_videos" && targetParentId != "shared") {
                put("parents", JSONArray().put(targetParentId))
            }
        }.toString()
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId/copy?supportsAllDrives=true&fields=id")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw SessionExpiredException()
            if (resp.code == 403) {
                throw IOException("Google Drive kopyalama izni yok (HTTP 403).")
            }
            if (!resp.isSuccessful) {
                throw IOException("Google Drive dosyası kopyalanamadı (HTTP ${resp.code}).")
            }
            JSONObject(resp.body?.string().orEmpty()).optString("id")
        }
    }

    suspend fun renameItem(fileId: String, newName: String): Unit = withContext(Dispatchers.IO) {
        val payload = JSONObject().put("name", newName).toString()
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId?supportsAllDrives=true")
            .patch(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw SessionExpiredException()
            if (resp.code == 403) {
                throw IOException("Google Drive yeniden adlandırma izni yok (HTTP 403).")
            }
            if (!resp.isSuccessful) {
                throw IOException("Yeniden adlandırılamadı (HTTP ${resp.code}).")
            }
        }
    }

    suspend fun deleteItem(fileId: String): Unit = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId?supportsAllDrives=true")
            .delete()
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw SessionExpiredException()
            if (resp.code == 403) {
                throw IOException("Google Drive silme izni yok (HTTP 403).")
            }
            if (!resp.isSuccessful) {
                throw IOException("Dosya silinemedi (HTTP ${resp.code}).")
            }
        }
    }

    /**
     * Peeks at the first media file inside a folder to render its visual cover thumbnail.
     * Prefers the first video; falls back to the first image for photo folders.
     */
    suspend fun peekFirstMediaInFolder(folderId: String): FolderCoverMedia? {
        if (!SAFE_ID_REGEX.matches(folderId)) return null
        val safeParent = escapeDriveQueryValue(folderId)
        return try {
            val response = apiService.listFiles(
                query = "'$safeParent' in parents and trashed = false and ($MEDIA_ONLY_FILTER)",
                orderBy = "modifiedTime desc",
                pageSize = 6
            )
            val validFiles = response.files.filter { SAFE_ID_REGEX.matches(it.id) }
            val firstVideo = validFiles.firstOrNull { isVideoFile(it) }
            if (firstVideo != null) {
                return FolderCoverMedia.Video(firstVideo.toDriveVideo())
            }
            val firstImage = validFiles.firstOrNull { isImageFile(it) }
            if (firstImage != null) {
                return FolderCoverMedia.Image(firstImage.toDriveImage())
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Discovers external subtitle files (.srt, .vtt, .ass, .ssa, .ttml) in the same Google Drive
     * folder as the active video, prioritizing files whose names match the video's base name.
     */
    suspend fun listSubtitlesForVideo(video: DriveVideo): List<DriveSubtitle> {
        val parentId = video.parentFolderId ?: return emptyList()
        if (!SAFE_ID_REGEX.matches(parentId)) return emptyList()
        val safeParent = escapeDriveQueryValue(parentId)
        val baseVideoName = video.name.substringBeforeLast('.').lowercase()
        return try {
            val response = apiService.listFiles(
                query = "'$safeParent' in parents and trashed = false and ($SUBTITLE_ONLY_FILTER)",
                orderBy = "name",
                pageSize = 30
            )
            response.files
                .filter { SAFE_ID_REGEX.matches(it.id) }
                .mapNotNull { dto ->
                    val ext = dto.fileExtension?.lowercase()
                        ?: dto.name.substringAfterLast('.', "").lowercase()
                    if (ext in SUBTITLE_EXTENSIONS) {
                        DriveSubtitle(id = dto.id, name = dto.name, extension = ext)
                    } else {
                        null
                    }
                }
                .sortedByDescending { sub ->
                    val subBase = sub.name.substringBeforeLast('.').lowercase()
                    when {
                        subBase == baseVideoName -> 2
                        subBase.startsWith(baseVideoName) || baseVideoName.startsWith(subBase) -> 1
                        else -> 0
                    }
                }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun executeListing(
        query: String,
        orderBy: String,
        pageToken: String?
    ): FolderListingResult {
        return try {
            val response = apiService.listFiles(
                query = query,
                orderBy = orderBy,
                pageToken = pageToken
            )
            val folders = mutableListOf<DriveFolder>()
            val videos = mutableListOf<DriveVideo>()
            val images = mutableListOf<DriveImage>()
            val documents = mutableListOf<DriveDocument>()

            response.files.forEach { dto ->
                if (!SAFE_ID_REGEX.matches(dto.id)) return@forEach
                when {
                    dto.mimeType == FOLDER_MIME_TYPE -> {
                        folders.add(
                            DriveFolder(
                                id = dto.id,
                                name = dto.name,
                                modifiedTime = dto.modifiedTime
                            )
                        )
                    }
                    isVideoFile(dto) -> {
                        videos.add(dto.toDriveVideo())
                    }
                    isImageFile(dto) -> {
                        images.add(dto.toDriveImage())
                    }
                    else -> {
                        documents.add(dto.toDriveDocument())
                    }
                }
            }

            FolderListingResult(
                folders = folders,
                videos = videos,
                images = images,
                documents = documents,
                nextPageToken = response.nextPageToken
            )
        } catch (e: HttpException) {
            if (e.code() == 401) throw SessionExpiredException()
            throw parseDriveHttpException(e, "Google Drive dosyaları yüklenemedi")
        }
    }

    private fun parseDriveHttpException(e: HttpException, prefix: String): DriveApiException {
        val code = e.code()
        val rawBody = try {
            e.response()?.errorBody()?.string()
        } catch (_: Exception) {
            null
        }

        var reason = ""
        var googleMessage = ""
        if (!rawBody.isNullOrBlank()) {
            try {
                val errObj = JSONObject(rawBody).optJSONObject("error")
                googleMessage = errObj?.optString("message").orEmpty()
                val errorsArr = errObj?.optJSONArray("errors")
                if (errorsArr != null && errorsArr.length() > 0) {
                    reason = errorsArr.optJSONObject(0)?.optString("reason").orEmpty()
                }
            } catch (_: Exception) {
                // Non-JSON error body
            }
        }

        val isApiDisabled = reason.equals("accessNotConfigured", ignoreCase = true) ||
            googleMessage.contains("has not been used in project", ignoreCase = true) ||
            (googleMessage.contains("Drive API", ignoreCase = true) &&
                googleMessage.contains("disabled", ignoreCase = true))

        val isInsufficientPermissions = reason.equals("insufficientPermissions", ignoreCase = true) ||
            reason.equals("insufficientFilePermissions", ignoreCase = true) ||
            googleMessage.contains("insufficient authentication scopes", ignoreCase = true)

        return when {
            code == 403 && isApiDisabled -> {
                DriveApiException(
                    message = "Google Drive API, Google Cloud projenizde henüz etkinleştirilmemiş (HTTP 403). Aşağıdaki düğmeye dokunup Google Drive API'yi etkinleştirdikten sonra birkaç saniye bekleyip tekrar bağlanın.",
                    httpCode = code,
                    actionUrl = ENABLE_DRIVE_API_URL
                )
            }
            code == 403 && isInsufficientPermissions -> {
                DriveApiException(
                    message = "Google Drive erişim izni verilmedi (HTTP 403). Lütfen tekrar bağlanıp Google onay ekranındaki Google Drive erişim kutucuğunu işaretleyin.",
                    httpCode = code
                )
            }
            googleMessage.isNotBlank() -> {
                DriveApiException(
                    message = "$prefix (HTTP $code): $googleMessage",
                    httpCode = code
                )
            }
            else -> {
                DriveApiException(
                    message = "$prefix (HTTP $code).",
                    httpCode = code
                )
            }
        }
    }

    private fun isVideoFile(dto: DriveFileDto): Boolean {
        if (dto.mimeType.startsWith("video/", ignoreCase = true)) return true
        val ext = (dto.fileExtension ?: dto.name.substringAfterLast('.', "")).lowercase()
        return ext in VIDEO_EXTENSIONS
    }

    private fun isImageFile(dto: DriveFileDto): Boolean {
        if (dto.mimeType.startsWith("image/", ignoreCase = true)) return true
        val ext = (dto.fileExtension ?: dto.name.substringAfterLast('.', "")).lowercase()
        return ext in IMAGE_EXTENSIONS
    }

    private fun DriveFileDto.toDriveVideo(): DriveVideo {
        return DriveVideo(
            id = id,
            name = name,
            mimeType = mimeType,
            sizeBytes = size?.toLongOrNull() ?: 0L,
            modifiedTime = modifiedTime,
            driveThumbnailLink = thumbnailLink?.takeIf { it.startsWith("https://") },
            hasDriveThumbnail = hasThumbnail == true,
            width = videoMediaMetadata?.width,
            height = videoMediaMetadata?.height,
            durationMillis = videoMediaMetadata?.durationMillis?.toLongOrNull(),
            fileExtension = fileExtension,
            parentFolderId = parents?.firstOrNull(),
            nativeId = id
        )
    }

    private fun DriveFileDto.toDriveImage(): DriveImage {
        return DriveImage(
            id = id,
            name = name,
            mimeType = mimeType,
            sizeBytes = size?.toLongOrNull() ?: 0L,
            modifiedTime = modifiedTime,
            driveThumbnailLink = thumbnailLink?.takeIf { it.startsWith("https://") },
            hasDriveThumbnail = hasThumbnail == true,
            width = imageMediaMetadata?.width,
            height = imageMediaMetadata?.height,
            fileExtension = fileExtension,
            parentFolderId = parents?.firstOrNull(),
            nativeId = id
        )
    }

    private fun DriveFileDto.toDriveDocument(): DriveDocument {
        val exportExt = MediaFileClassifier.googleExportMimeFor(mimeType)?.second
        val resolvedExt = fileExtension?.takeIf { it.isNotBlank() }
            ?: MediaFileClassifier.extensionOf(name).ifBlank { exportExt }
        return DriveDocument(
            id = id,
            name = name,
            mimeType = mimeType,
            sizeBytes = size?.toLongOrNull() ?: 0L,
            modifiedTime = modifiedTime,
            fileExtension = resolvedExt,
            kind = MediaFileClassifier.classifyDocumentKind(name, mimeType),
            parentFolderId = parents?.firstOrNull(),
            sourceId = MediaSourceConfig.GOOGLE_DRIVE_ID,
            remotePathOrUrl = id,
            isReadOnlySource = false
        )
    }

    private fun escapeDriveQueryValue(input: String): String {
        return input
            .replace("\\", "\\\\")
            .replace("'", "\\'")
    }

    companion object {
        const val ROOT_FOLDER_ID = "root"
        private const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
        private const val ENABLE_DRIVE_API_URL =
            "https://console.cloud.google.com/apis/library/drive.googleapis.com?project=gen-lang-client-0358477036"
        private val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_-]{4,128}$")

        private val VIDEO_EXTENSIONS = setOf(
            "mp4", "mkv", "mov", "avi", "webm", "m4v", "3gp", "ts", "wmv", "flv", "mpg", "mpeg"
        )

        private val IMAGE_EXTENSIONS = setOf(
            "jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp"
        )

        private val SUBTITLE_EXTENSIONS = setOf(
            "srt", "vtt", "ass", "ssa", "ttml"
        )

        private const val SUBTITLE_ONLY_FILTER =
            "name contains '.srt' or name contains '.vtt' or name contains '.ass' or " +
                "name contains '.ssa' or name contains '.ttml'"

        private const val VIDEO_ONLY_FILTER =
            "mimeType contains 'video/' or name contains '.mp4' or name contains '.mkv' or " +
                "name contains '.mov' or name contains '.avi' or name contains '.webm' or " +
                "name contains '.m4v' or name contains '.3gp' or name contains '.ts'"

        private const val IMAGE_ONLY_FILTER =
            "mimeType contains 'image/' or name contains '.jpg' or name contains '.jpeg' or " +
                "name contains '.png' or name contains '.webp' or name contains '.heic'"

        private const val MEDIA_ONLY_FILTER = "$VIDEO_ONLY_FILTER or $IMAGE_ONLY_FILTER"
    }
}
