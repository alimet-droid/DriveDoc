package com.example.data.network

import com.example.data.sources.HttpSourceCredentialRegistry
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

class DriveNetworkModule(
    private val tokenProvider: () -> String?,
    private val tokenRefresher: (() -> String?)? = null
) {
    private fun isGoogleHost(host: String): Boolean {
        val h = host.lowercase()
        return h == "www.googleapis.com" ||
            h.endsWith(".googleapis.com") ||
            h.endsWith(".googleusercontent.com") ||
            h.endsWith(".google.com")
    }

    /**
     * Host-scoped authentication interceptor:
     * - Preserves any explicit Authorization header already on the request.
     * - Attaches Google OAuth Bearer token ONLY for Google Drive hosts.
     * - Attaches Basic Auth ONLY for matching user-configured WebDAV / HTTP(S) origins.
     */
    private val authInterceptor = Interceptor { chain ->
        val original = chain.request()
        if (original.header("Authorization") != null) {
            return@Interceptor chain.proceed(original)
        }

        val request = when {
            isGoogleHost(original.url.host) -> {
                val token = tokenProvider()
                if (!token.isNullOrBlank()) {
                    original.newBuilder()
                        .header("Authorization", "Bearer $token")
                        .build()
                } else {
                    original
                }
            }
            else -> {
                val basicHeader = HttpSourceCredentialRegistry.getAuthorizationHeader(
                    original.url.toString()
                )
                if (!basicHeader.isNullOrBlank()) {
                    original.newBuilder()
                        .header("Authorization", basicHeader)
                        .build()
                } else {
                    original
                }
            }
        }
        chain.proceed(request)
    }

    /**
     * Automatically refreshes expired Google OAuth access tokens on HTTP 401 for Google hosts
     * (at most once per request) so Drive stays persistently connected during long sessions.
     */
    private val googleTokenAuthenticator = Authenticator { _: Route?, response: Response ->
        if (!isGoogleHost(response.request.url.host)) return@Authenticator null
        if (response.request.header(RETRY_HEADER) != null || responseCount(response) >= 2) {
            return@Authenticator null
        }
        val refresher = tokenRefresher ?: return@Authenticator null
        val freshToken = runCatching { refresher() }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            ?: return@Authenticator null
        response.request.newBuilder()
            .header("Authorization", "Bearer $freshToken")
            .header(RETRY_HEADER, "1")
            .build()
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }

    private val dispatcher = okhttp3.Dispatcher().apply {
        maxRequests = 64
        maxRequestsPerHost = 20
    }

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(dispatcher)
        .addInterceptor(authInterceptor)
        .authenticator(googleTokenAuthenticator)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    val driveApiService: DriveApiService = Retrofit.Builder()
        .baseUrl(DriveApiService.BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(DriveApiService::class.java)

    companion object {
        private const val RETRY_HEADER = "X-Drive-Auth-Retry"
    }
}
