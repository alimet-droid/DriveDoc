package com.example.data.sources

import android.util.Xml
import com.example.data.model.DriveDocument
import com.example.data.model.DriveFolder
import com.example.data.model.DriveImage
import com.example.data.model.DriveSubtitle
import com.example.data.model.DriveVideo
import com.example.data.model.MediaFileClassifier
import com.example.data.model.MediaSourceConfig
import com.example.data.model.MediaSourceType
import com.example.data.model.SortOrder
import com.example.data.repository.FolderCoverMedia
import com.example.data.repository.FolderListingResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.StringReader
import java.net.URI
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Registry mapping configured HTTP/HTTPS WebDAV and HTTP media server base URLs to their
 * Basic Auth header so OkHttpClient (ExoPlayer, Coil, thumbnails, ContentProvider) authenticates
 * automatically ONLY against matching hosts without leaking credentials elsewhere.
 */
object HttpSourceCredentialRegistry {
    private val authByOrigin = ConcurrentHashMap<String, String>()

    fun syncSources(sources: List<MediaSourceConfig>) {
        authByOrigin.clear()
        sources.forEach { source ->
            if ((source.type == MediaSourceType.WEBDAV || source.type == MediaSourceType.HTTP_SERVER) &&
                source.baseUrl.isNotBlank() &&
                source.username.isNotBlank()
            ) {
                originKey(source.baseUrl)?.let { origin ->
                    authByOrigin[origin] = Credentials.basic(source.username, source.password)
                }
            }
        }
    }

    fun getAuthorizationHeader(url: String): String? {
        val origin = originKey(url) ?: return null
        return authByOrigin[origin]
    }

    private fun originKey(rawUrl: String): String? {
        val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return null
        return "${parsed.scheme.lowercase()}://${parsed.host.lowercase()}:${parsed.port}"
    }
}

/**
 * Full HTTP & HTTPS client supporting:
 * 1. WebDAV (`PROPFIND` with `Depth: 1` XML multistatus parsing)
 * 2. Plain HTTP/HTTPS directory index servers (Apache, Nginx, Caddy, Synology, Python http.server)
 */
class WebDavHttpClient(
    private val okHttpClient: OkHttpClient
) {
    private data class RawEntry(
        val fullUrl: String,
        val name: String,
        val isDirectory: Boolean,
        val sizeBytes: Long,
        val mimeType: String?,
        val modifiedTime: String?
    )

    suspend fun testConnection(source: MediaSourceConfig): Result<String> = withContext(Dispatchers.IO) {
        try {
            val normalized = normalizeDirectoryUrl(source.baseUrl)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Geçerli bir http:// veya https:// adresi girin.")
                )
            val result = listDirectory(source.copy(baseUrl = normalized), normalized, SortOrder.NAME_ASC)
            val total = result.folders.size + result.videos.size + result.images.size + result.documents.size
            Result.success("Bağlantı başarılı ($total öğe bulundu)")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun listDirectory(
        source: MediaSourceConfig,
        directoryUrl: String,
        sortOrder: SortOrder
    ): FolderListingResult = withContext(Dispatchers.IO) {
        val targetUrl = normalizeDirectoryUrl(directoryUrl.ifBlank { source.baseUrl })
            ?: throw IOException("Geçersiz sunucu adresi: $directoryUrl")

        val entries = if (source.type == MediaSourceType.WEBDAV) {
            fetchWebDavOrFallbackHtml(source, targetUrl)
        } else {
            fetchHtmlOrFallbackWebDav(source, targetUrl)
        }

        val folders = mutableListOf<DriveFolder>()
        val videos = mutableListOf<DriveVideo>()
        val images = mutableListOf<DriveImage>()
        val documents = mutableListOf<DriveDocument>()

        entries.forEach { entry ->
            if (entry.isDirectory) {
                folders.add(
                    DriveFolder(
                        id = entry.fullUrl,
                        name = entry.name,
                        modifiedTime = entry.modifiedTime
                    )
                )
            } else if (MediaFileClassifier.isVideo(entry.name, entry.mimeType)) {
                val ext = MediaFileClassifier.extensionOf(entry.name).ifBlank { null }
                videos.add(
                    DriveVideo(
                        id = MediaFileClassifier.safeStableId("dav", "${source.id}|${entry.fullUrl}"),
                        name = entry.name,
                        mimeType = entry.mimeType?.takeIf { it.startsWith("video/", true) }
                            ?: MediaFileClassifier.guessMimeType(entry.name, "video/mp4"),
                        sizeBytes = entry.sizeBytes,
                        modifiedTime = entry.modifiedTime,
                        driveThumbnailLink = null,
                        hasDriveThumbnail = false,
                        width = null,
                        height = null,
                        durationMillis = null,
                        fileExtension = ext,
                        parentFolderId = targetUrl,
                        customStreamUrl = entry.fullUrl,
                        sourceId = source.id,
                        nativeId = entry.fullUrl
                    )
                )
            } else if (MediaFileClassifier.isImage(entry.name, entry.mimeType)) {
                val ext = MediaFileClassifier.extensionOf(entry.name).ifBlank { null }
                images.add(
                    DriveImage(
                        id = MediaFileClassifier.safeStableId("dav", "${source.id}|${entry.fullUrl}"),
                        name = entry.name,
                        mimeType = entry.mimeType?.takeIf { it.startsWith("image/", true) }
                            ?: MediaFileClassifier.guessMimeType(entry.name, "image/jpeg"),
                        sizeBytes = entry.sizeBytes,
                        modifiedTime = entry.modifiedTime,
                        driveThumbnailLink = null,
                        hasDriveThumbnail = false,
                        width = null,
                        height = null,
                        fileExtension = ext,
                        customMediaUrl = entry.fullUrl,
                        sourceId = source.id,
                        parentFolderId = targetUrl,
                        nativeId = entry.fullUrl
                    )
                )
            } else {
                val ext = MediaFileClassifier.extensionOf(entry.name).ifBlank { null }
                val resolvedMime = entry.mimeType?.takeIf { it.isNotBlank() }
                    ?: MediaFileClassifier.guessMimeType(entry.name, "application/octet-stream")
                documents.add(
                    DriveDocument(
                        id = entry.fullUrl,
                        name = entry.name,
                        mimeType = resolvedMime,
                        sizeBytes = entry.sizeBytes,
                        modifiedTime = entry.modifiedTime,
                        fileExtension = ext,
                        kind = MediaFileClassifier.classifyDocumentKind(entry.name, resolvedMime),
                        parentFolderId = targetUrl,
                        sourceId = source.id,
                        remotePathOrUrl = entry.fullUrl,
                        isReadOnlySource = source.type == MediaSourceType.HTTP_SERVER
                    )
                )
            }
        }

        FolderListingResult(
            folders = sortFolders(folders, sortOrder),
            videos = sortVideos(videos, sortOrder),
            images = sortImages(images, sortOrder),
            documents = sortDocuments(documents, sortOrder),
            nextPageToken = null
        )
    }

    suspend fun downloadDocumentBytes(
        source: MediaSourceConfig,
        fileUrl: String
    ): ByteArray = withContext(Dispatchers.IO) {
        val reqBuilder = Request.Builder().url(fileUrl).get()
        applyAuth(reqBuilder, source)
        okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("Dosya indirilemedi (HTTP ${resp.code}).")
            }
            resp.body?.bytes() ?: ByteArray(0)
        }
    }

    suspend fun uploadDocumentBytes(
        source: MediaSourceConfig,
        fileUrl: String,
        bytes: ByteArray,
        mimeType: String
    ): Unit = withContext(Dispatchers.IO) {
        val mediaType = runCatching { mimeType.toMediaType() }.getOrDefault("application/octet-stream".toMediaType())
        val reqBuilder = Request.Builder()
            .url(fileUrl)
            .put(bytes.toRequestBody(mediaType))
        applyAuth(reqBuilder, source)
        okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("WebDAV dosyası kaydedilemedi (HTTP ${resp.code}).")
            }
        }
    }

    suspend fun createDocument(
        source: MediaSourceConfig,
        directoryUrl: String,
        fileName: String,
        bytes: ByteArray,
        mimeType: String
    ): DriveDocument = withContext(Dispatchers.IO) {
        val dir = normalizeDirectoryUrl(directoryUrl.ifBlank { source.baseUrl })
            ?: throw IOException("Geçersiz klasör adresi.")
        val encoded = java.net.URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
        val targetUrl = "$dir$encoded"
        uploadDocumentBytes(source, targetUrl, bytes, mimeType)
        DriveDocument(
            id = targetUrl,
            name = fileName,
            mimeType = mimeType,
            sizeBytes = bytes.size.toLong(),
            modifiedTime = null,
            fileExtension = MediaFileClassifier.extensionOf(fileName).ifBlank { null },
            kind = MediaFileClassifier.classifyDocumentKind(fileName, mimeType),
            parentFolderId = dir,
            sourceId = source.id,
            remotePathOrUrl = targetUrl,
            isReadOnlySource = false
        )
    }

    suspend fun createFolder(
        source: MediaSourceConfig,
        directoryUrl: String,
        folderName: String
    ) {
        createFolderReturningUrl(source, directoryUrl, folderName)
    }

    suspend fun createFolderReturningUrl(
        source: MediaSourceConfig,
        directoryUrl: String,
        folderName: String
    ): String = withContext(Dispatchers.IO) {
        val dir = normalizeDirectoryUrl(directoryUrl.ifBlank { source.baseUrl })
            ?: throw IOException("Geçersiz klasör adresi.")
        val encoded = java.net.URLEncoder.encode(folderName, "UTF-8").replace("+", "%20")
        val targetUrl = "$dir$encoded/"
        val reqBuilder = Request.Builder()
            .url(targetUrl)
            .method("MKCOL", ByteArray(0).toRequestBody(null))
        applyAuth(reqBuilder, source)
        okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 405) {
                throw IOException("WebDAV klasörü oluşturulamadı (HTTP ${resp.code}).")
            }
        }
        targetUrl
    }

    suspend fun moveItem(
        source: MediaSourceConfig,
        itemUrl: String,
        destDirUrl: String,
        newName: String,
        isDirectory: Boolean
    ): Unit = withContext(Dispatchers.IO) {
        val dir = normalizeDirectoryUrl(destDirUrl.ifBlank { source.baseUrl })
            ?: throw IOException("Geçersiz hedef klasör adresi.")
        val encoded = java.net.URLEncoder.encode(newName, "UTF-8").replace("+", "%20")
        val destUrl = if (isDirectory || itemUrl.endsWith("/")) "$dir$encoded/" else "$dir$encoded"
        val reqBuilder = Request.Builder()
            .url(itemUrl)
            .method("MOVE", ByteArray(0).toRequestBody(null))
            .header("Destination", destUrl)
            .header("Overwrite", "F")
        applyAuth(reqBuilder, source)
        okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("WebDAV taşıma başarısız (HTTP ${resp.code}).")
            }
        }
    }

    suspend fun copyItem(
        source: MediaSourceConfig,
        itemUrl: String,
        destDirUrl: String,
        newName: String,
        isDirectory: Boolean
    ): Unit = withContext(Dispatchers.IO) {
        val dir = normalizeDirectoryUrl(destDirUrl.ifBlank { source.baseUrl })
            ?: throw IOException("Geçersiz hedef klasör adresi.")
        val encoded = java.net.URLEncoder.encode(newName, "UTF-8").replace("+", "%20")
        val destUrl = if (isDirectory || itemUrl.endsWith("/")) "$dir$encoded/" else "$dir$encoded"
        val reqBuilder = Request.Builder()
            .url(itemUrl)
            .method("COPY", ByteArray(0).toRequestBody(null))
            .header("Destination", destUrl)
            .header("Overwrite", "F")
            .header("Depth", "infinity")
        applyAuth(reqBuilder, source)
        okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("WebDAV kopyalama başarısız (HTTP ${resp.code}).")
            }
        }
    }

    suspend fun renameItem(
        source: MediaSourceConfig,
        itemUrl: String,
        newName: String
    ): Unit = withContext(Dispatchers.IO) {
        val trimmed = itemUrl.trimEnd('/')
        val parent = trimmed.substringBeforeLast('/') + "/"
        val encoded = java.net.URLEncoder.encode(newName, "UTF-8").replace("+", "%20")
        val destUrl = if (itemUrl.endsWith("/")) "$parent$encoded/" else "$parent$encoded"
        val reqBuilder = Request.Builder()
            .url(itemUrl)
            .method("MOVE", ByteArray(0).toRequestBody(null))
            .header("Destination", destUrl)
            .header("Overwrite", "F")
        applyAuth(reqBuilder, source)
        okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("WebDAV yeniden adlandırma başarısız (HTTP ${resp.code}).")
            }
        }
    }

    suspend fun deleteItem(
        source: MediaSourceConfig,
        itemUrl: String
    ): Unit = withContext(Dispatchers.IO) {
        val reqBuilder = Request.Builder().url(itemUrl).delete()
        applyAuth(reqBuilder, source)
        okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("WebDAV silme başarısız (HTTP ${resp.code}).")
            }
        }
    }

    suspend fun peekFirstMedia(
        source: MediaSourceConfig,
        directoryUrl: String
    ): FolderCoverMedia? = withContext(Dispatchers.IO) {
        try {
            val listing = listDirectory(source, directoryUrl, SortOrder.MODIFIED_DESC)
            listing.videos.firstOrNull()?.let { return@withContext FolderCoverMedia.Video(it) }
            listing.images.firstOrNull()?.let { return@withContext FolderCoverMedia.Image(it) }
            null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun listSubtitlesForVideo(
        source: MediaSourceConfig,
        video: DriveVideo
    ): List<DriveSubtitle> = withContext(Dispatchers.IO) {
        val parentUrl = video.parentFolderId ?: return@withContext emptyList()
        val baseVideoName = video.name.substringBeforeLast('.').lowercase()
        try {
            val entries = if (source.type == MediaSourceType.WEBDAV) {
                fetchWebDavOrFallbackHtml(source, parentUrl)
            } else {
                fetchHtmlOrFallbackWebDav(source, parentUrl)
            }
            entries
                .filter { !it.isDirectory && MediaFileClassifier.isSubtitle(it.name) }
                .map { entry ->
                    DriveSubtitle(
                        id = MediaFileClassifier.safeStableId("sub", "${source.id}|${entry.fullUrl}"),
                        name = entry.name,
                        extension = MediaFileClassifier.extensionOf(entry.name),
                        customMediaUrl = entry.fullUrl
                    )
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

    private fun fetchWebDavOrFallbackHtml(source: MediaSourceConfig, url: String): List<RawEntry> {
        val reqBuilder = Request.Builder()
            .url(url)
            .method("PROPFIND", PROPFIND_BODY.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .header("Depth", "1")
        applyAuth(reqBuilder, source)

        okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            when {
                response.code == 401 || response.code == 403 -> {
                    throw IOException("Kimlik doğrulama hatası (HTTP ${response.code}). Kullanıcı adı ve şifreyi kontrol edin.")
                }
                response.code == 207 || (response.isSuccessful && response.header("Content-Type")?.contains("xml", true) == true) -> {
                    val xml = response.body?.string().orEmpty()
                    return parseWebDavMultiStatus(xml, url)
                }
                response.code == 405 || response.code == 501 || response.isSuccessful -> {
                    // Server does not implement WebDAV PROPFIND; fall back to HTTP directory listing
                    return fetchHtmlDirectory(source, url)
                }
                else -> {
                    throw IOException("WebDAV sunucusu yanıt vermedi (HTTP ${response.code}).")
                }
            }
        }
    }

    private fun fetchHtmlOrFallbackWebDav(source: MediaSourceConfig, url: String): List<RawEntry> {
        return try {
            fetchHtmlDirectory(source, url)
        } catch (htmlError: Exception) {
            // Try WebDAV PROPFIND if plain GET didn't return an HTML directory listing
            try {
                fetchWebDavOrFallbackHtml(source, url)
            } catch (_: Exception) {
                throw htmlError
            }
        }
    }

    private fun fetchHtmlDirectory(source: MediaSourceConfig, url: String): List<RawEntry> {
        val reqBuilder = Request.Builder()
            .url(url)
            .get()
        applyAuth(reqBuilder, source)

        okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (response.code == 401 || response.code == 403) {
                throw IOException("Kimlik doğrulama hatası (HTTP ${response.code}).")
            }
            if (!response.isSuccessful) {
                throw IOException("HTTP sunucusu yanıt vermedi (HTTP ${response.code}).")
            }
            val body = response.body?.string().orEmpty()
            return parseHtmlDirectoryIndex(body, url)
        }
    }

    private fun parseWebDavMultiStatus(xml: String, requestUrl: String): List<RawEntry> {
        val results = mutableListOf<RawEntry>()
        val baseUri = URI(requestUrl)
        val normalizedSelfPath = normalizePathForCompare(baseUri.rawPath)

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(xml))

        var insideResponse = false
        var insideResourceType = false
        var href: String? = null
        var displayName: String? = null
        var isCollection = false
        var contentLength = 0L
        var contentType: String? = null
        var lastModified: String? = null

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val localName = parser.name.lowercase()
                    when (localName) {
                        "response" -> {
                            insideResponse = true
                            href = null
                            displayName = null
                            isCollection = false
                            contentLength = 0L
                            contentType = null
                            lastModified = null
                        }
                        "resourcetype" -> if (insideResponse) insideResourceType = true
                        "collection" -> if (insideResponse && insideResourceType) isCollection = true
                        "href" -> if (insideResponse) href = parser.nextText().trim()
                        "displayname" -> if (insideResponse) displayName = parser.nextText().trim()
                        "getcontentlength" -> if (insideResponse) {
                            contentLength = parser.nextText().trim().toLongOrNull() ?: 0L
                        }
                        "getcontenttype" -> if (insideResponse) contentType = parser.nextText().trim()
                        "getlastmodified" -> if (insideResponse) lastModified = parser.nextText().trim()
                    }
                }
                XmlPullParser.END_TAG -> {
                    val localName = parser.name.lowercase()
                    if (localName == "resourcetype") {
                        insideResourceType = false
                    } else if (localName == "response" && insideResponse) {
                        insideResponse = false
                        val rawHref = href
                        if (!rawHref.isNullOrBlank()) {
                            val resolved = resolveUri(baseUri, rawHref)
                            if (resolved != null) {
                                val entryPath = normalizePathForCompare(resolved.rawPath)
                                if (entryPath != normalizedSelfPath) {
                                    val isDir = isCollection || resolved.rawPath.endsWith("/")
                                    val fullUrl = if (isDir && !resolved.toString().endsWith("/")) {
                                        "${resolved}/"
                                    } else {
                                        resolved.toString()
                                    }
                                    val decodedName = displayName?.takeIf { it.isNotBlank() }
                                        ?: extractNameFromPath(resolved.rawPath)
                                    if (decodedName.isNotBlank() && decodedName != "." && decodedName != "..") {
                                        results.add(
                                            RawEntry(
                                                fullUrl = fullUrl,
                                                name = decodedName,
                                                isDirectory = isDir,
                                                sizeBytes = contentLength,
                                                mimeType = contentType,
                                                modifiedTime = lastModified
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            eventType = parser.next()
        }
        return results
    }

    private fun parseHtmlDirectoryIndex(html: String, requestUrl: String): List<RawEntry> {
        val results = mutableListOf<RawEntry>()
        val seenUrls = hashSetOf<String>()
        val baseUri = URI(requestUrl)
        val selfPath = normalizePathForCompare(baseUri.rawPath)

        HREF_REGEX.findAll(html).forEach { match ->
            val rawHref = match.groupValues[1].trim()
            if (rawHref.isEmpty() ||
                rawHref.startsWith("?") ||
                rawHref.startsWith("#") ||
                rawHref.startsWith("javascript:", true) ||
                rawHref.startsWith("mailto:", true) ||
                rawHref == "/" ||
                rawHref == "../" ||
                rawHref == ".." ||
                rawHref == "./"
            ) {
                return@forEach
            }

            val resolved = resolveUri(baseUri, rawHref) ?: return@forEach
            if (!resolved.host.equals(baseUri.host, ignoreCase = true)) return@forEach
            val entryPath = normalizePathForCompare(resolved.rawPath)
            // Skip parent links or self link
            if (entryPath == selfPath || selfPath.startsWith("$entryPath/")) return@forEach

            val isDir = rawHref.endsWith("/") || resolved.rawPath.endsWith("/")
            val fullUrl = if (isDir && !resolved.toString().endsWith("/")) {
                "${resolved}/"
            } else {
                resolved.toString()
            }
            if (!seenUrls.add(fullUrl)) return@forEach

            val name = extractNameFromPath(resolved.rawPath)
            if (name.isBlank() || name == "." || name == "..") return@forEach

            results.add(
                RawEntry(
                    fullUrl = fullUrl,
                    name = name,
                    isDirectory = isDir,
                    sizeBytes = 0L,
                    mimeType = null,
                    modifiedTime = null
                )
            )
        }
        return results
    }

    private fun applyAuth(builder: Request.Builder, source: MediaSourceConfig) {
        if (source.username.isNotBlank()) {
            builder.header("Authorization", Credentials.basic(source.username, source.password))
        }
    }

    private fun resolveUri(base: URI, rawHref: String): URI? {
        return try {
            base.resolve(rawHref.replace(" ", "%20"))
        } catch (_: Exception) {
            null
        }
    }

    private fun normalizeDirectoryUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        val parsed = trimmed.toHttpUrlOrNull() ?: return null
        val str = parsed.toString()
        return if (str.endsWith("/")) str else "$str/"
    }

    private fun normalizePathForCompare(rawPath: String?): String {
        val decoded = try {
            URLDecoder.decode(rawPath.orEmpty(), Charsets.UTF_8.name())
        } catch (_: Exception) {
            rawPath.orEmpty()
        }
        return decoded.trimEnd('/')
    }

    private fun extractNameFromPath(rawPath: String?): String {
        val trimmed = rawPath.orEmpty().trimEnd('/')
        val segment = trimmed.substringAfterLast('/')
        return try {
            URLDecoder.decode(segment, Charsets.UTF_8.name())
        } catch (_: Exception) {
            segment
        }
    }

    companion object {
        private const val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8" ?>
<D:propfind xmlns:D="DAV:">
  <D:prop>
    <D:displayname/>
    <D:resourcetype/>
    <D:getcontentlength/>
    <D:getcontenttype/>
    <D:getlastmodified/>
  </D:prop>
</D:propfind>"""

        private val HREF_REGEX = Regex(
            pattern = """href\s*=\s*["']([^"']+)["']""",
            option = RegexOption.IGNORE_CASE
        )

        internal fun sortFolders(items: List<DriveFolder>, order: SortOrder): List<DriveFolder> =
            when (order) {
                SortOrder.NAME_ASC, SortOrder.TYPE_ASC -> items.sortedBy { it.name.lowercase() }
                SortOrder.MODIFIED_DESC -> items.sortedByDescending { it.modifiedTime.orEmpty() }
                SortOrder.SIZE_DESC -> items.sortedBy { it.name.lowercase() }
            }

        internal fun sortVideos(items: List<DriveVideo>, order: SortOrder): List<DriveVideo> =
            when (order) {
                SortOrder.NAME_ASC -> items.sortedBy { it.name.lowercase() }
                SortOrder.MODIFIED_DESC -> items.sortedByDescending { it.modifiedTime.orEmpty() }
                SortOrder.SIZE_DESC -> items.sortedByDescending { it.sizeBytes }
                SortOrder.TYPE_ASC -> items.sortedWith(
                    compareBy({ (it.fileExtension ?: "").lowercase() }, { it.name.lowercase() })
                )
            }

        internal fun sortImages(items: List<DriveImage>, order: SortOrder): List<DriveImage> =
            when (order) {
                SortOrder.NAME_ASC -> items.sortedBy { it.name.lowercase() }
                SortOrder.MODIFIED_DESC -> items.sortedByDescending { it.modifiedTime.orEmpty() }
                SortOrder.SIZE_DESC -> items.sortedByDescending { it.sizeBytes }
                SortOrder.TYPE_ASC -> items.sortedWith(
                    compareBy({ (it.fileExtension ?: "").lowercase() }, { it.name.lowercase() })
                )
            }

        internal fun sortDocuments(items: List<DriveDocument>, order: SortOrder): List<DriveDocument> =
            when (order) {
                SortOrder.NAME_ASC -> items.sortedBy { it.name.lowercase() }
                SortOrder.MODIFIED_DESC -> items.sortedByDescending { it.modifiedTime.orEmpty() }
                SortOrder.SIZE_DESC -> items.sortedByDescending { it.sizeBytes }
                SortOrder.TYPE_ASC -> items.sortedWith(
                    compareBy({ (it.fileExtension ?: "").lowercase() }, { it.name.lowercase() })
                )
            }
    }
}
