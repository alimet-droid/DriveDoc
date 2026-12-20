package com.example.data.network

import com.example.data.model.DriveVideo
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Loopback-only HTTP streaming proxy allowing Android's built-in / external video players
 * (Samsung Video, VLC, MX Player, Google Photos, etc.) to stream and seek private Google Drive
 * videos without exposing the OAuth Bearer token to third-party apps.
 *
 * Security invariants:
 * - Binds strictly to 127.0.0.1 (loopback) on an OS-assigned ephemeral port.
 * - Requires a cryptographically random 128-bit nonce per registered DriveVideo.
 * - Only proxies validated Google Drive stream URLs already registered in memory.
 */
class LocalVideoProxyServer(
    private val okHttpClient: OkHttpClient
) {
    private val secureRandom = SecureRandom()
    private val registeredStreams = ConcurrentHashMap<String, DriveVideo>()
    private val clientExecutor: ExecutorService = Executors.newCachedThreadPool()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    @Synchronized
    fun registerVideo(video: DriveVideo): String? {
        val socket = ensureStarted() ?: return null
        val nonce = generateNonce()
        // Keep registry bounded so old tokens expire cleanly
        if (registeredStreams.size > 24) {
            registeredStreams.clear()
        }
        registeredStreams[nonce] = video
        val safeFileName = URLEncoder.encode(
            video.name.replace(Regex("[^a-zA-Z0-9._-]"), "_"),
            Charsets.UTF_8.name()
        )
        return "http://127.0.0.1:${socket.localPort}/$nonce/$safeFileName"
    }

    @Synchronized
    private fun ensureStarted(): ServerSocket? {
        val existing = serverSocket
        if (existing != null && !existing.isClosed) return existing
        return try {
            val created = ServerSocket(0, 16, InetAddress.getLoopbackAddress())
            serverSocket = created
            val thread = Thread({ acceptLoop(created) }, "DriveCine-LocalProxy").apply {
                isDaemon = true
                start()
            }
            acceptThread = thread
            created
        } catch (_: Exception) {
            null
        }
    }

    private fun acceptLoop(server: ServerSocket) {
        while (!server.isClosed) {
            val client = try {
                server.accept()
            } catch (_: Exception) {
                break
            }
            clientExecutor.execute {
                handleClient(client)
            }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                client.soTimeout = 30_000
                val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) {
                    writeSimpleResponse(client, "400 Bad Request")
                    return
                }
                val method = parts[0].uppercase()
                if (method != "GET" && method != "HEAD") {
                    writeSimpleResponse(client, "405 Method Not Allowed")
                    return
                }

                var rangeHeader: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(':').trim()
                    }
                }

                val pathSegments = parts[1].trimStart('/').split('/')
                val nonce = pathSegments.firstOrNull().orEmpty()
                val video = registeredStreams[nonce]
                if (video == null) {
                    writeSimpleResponse(client, "403 Forbidden")
                    return
                }

                val upstreamBuilder = Request.Builder()
                    .url(video.streamUrl)
                    .header("Accept-Encoding", "identity")
                    .method(method, null)
                if (!rangeHeader.isNullOrBlank()) {
                    upstreamBuilder.header("Range", rangeHeader)
                }

                okHttpClient.newCall(upstreamBuilder.build()).execute().use { upstream ->
                    val statusLine = when (upstream.code) {
                        206 -> "HTTP/1.1 206 Partial Content"
                        200 -> "HTTP/1.1 200 OK"
                        else -> "HTTP/1.1 ${upstream.code} ${upstream.message}"
                    }

                    val contentType = (upstream.header("Content-Type") ?: video.effectiveMimeType)
                        .replace("\r", "").replace("\n", "")
                    val contentLength = upstream.header("Content-Length")
                        ?: if (upstream.code == 200 && video.sizeBytes > 0L) video.sizeBytes.toString() else null
                    val contentRange = upstream.header("Content-Range")
                        ?.replace("\r", "")?.replace("\n", "")

                    val out = client.getOutputStream()
                    val headers = buildString {
                        append("$statusLine\r\n")
                        append("Content-Type: $contentType\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        if (!contentLength.isNullOrBlank()) {
                            append("Content-Length: $contentLength\r\n")
                        }
                        if (!contentRange.isNullOrBlank()) {
                            append("Content-Range: $contentRange\r\n")
                        }
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(headers.toByteArray(Charsets.US_ASCII))
                    out.flush()

                    if (method == "GET") {
                        val bodyStream = upstream.body?.byteStream()
                        if (bodyStream != null) {
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = bodyStream.read(buffer)
                                if (read == -1) break
                                out.write(buffer, 0, read)
                            }
                            out.flush()
                        }
                    }
                }
            } catch (_: Exception) {
                // External player frequently closes sockets early during seeking; ignore cleanly
            }
        }
    }

    private fun writeSimpleResponse(socket: Socket, status: String) {
        runCatching {
            val out = socket.getOutputStream()
            out.write("HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
            out.flush()
        }
    }

    private fun generateNonce(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    @Synchronized
    fun clearStreams() {
        registeredStreams.clear()
    }

    @Synchronized
    fun stop() {
        registeredStreams.clear()
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread = null
    }
}
