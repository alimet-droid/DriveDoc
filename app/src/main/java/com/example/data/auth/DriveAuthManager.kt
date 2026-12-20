package com.example.data.auth

import android.accounts.Account
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.example.data.model.DriveUser
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

sealed interface DriveAuthOutcome {
    data class Authorized(val accessToken: String) : DriveAuthOutcome
    data class NeedsUserConsent(val authorizationResult: AuthorizationResult) : DriveAuthOutcome
    data object Cancelled : DriveAuthOutcome
    data class Failed(val message: String, val statusCode: Int? = null) : DriveAuthOutcome
}

class DriveAuthManager(
    private val appContext: Context
) {
    private val credentialManager = CredentialManager.create(appContext)
    private val securePrefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val refreshMutex = Mutex()

    @Volatile
    private var currentAccessToken: String? = readDecryptedToken()

    @Volatile
    private var lastRefreshAttemptMs: Long = 0L

    fun getAccessToken(): String? = currentAccessToken

    fun setAccessToken(token: String?) {
        val cleaned = token?.trim()?.takeIf { it.isNotEmpty() }
        currentAccessToken = cleaned
        if (cleaned != null) {
            persistEncryptedToken(cleaned)
        } else {
            securePrefs.edit().remove(KEY_ENC_ACCESS_TOKEN).apply()
        }
    }

    fun hasPersistedDriveSession(): Boolean {
        val markedConnected = securePrefs.getBoolean(KEY_IS_CONNECTED, false)
        if (!markedConnected) return false
        val hasEmail = !securePrefs.getString(KEY_EMAIL, null).isNullOrBlank()
        val hasToken = !currentAccessToken.isNullOrBlank()
        return hasEmail || hasToken
    }

    fun getPersistedDriveUser(): DriveUser? {
        if (!hasPersistedDriveSession()) return null
        val email = securePrefs.getString(KEY_EMAIL, null).orEmpty()
        val name = securePrefs.getString(KEY_DISPLAY_NAME, null).orEmpty()
            .ifBlank { email.substringBefore('@').ifBlank { "Google Drive" } }
        val photo = securePrefs.getString(KEY_PHOTO_LINK, null)?.takeIf { it.isNotBlank() }
        return DriveUser(
            displayName = name,
            emailAddress = email.ifBlank { "Google Drive Bağlı" },
            photoLink = photo
        )
    }

    fun saveAuthorizedUser(user: DriveUser, accessToken: String? = currentAccessToken) {
        val cleanedToken = accessToken?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanedToken != null) {
            currentAccessToken = cleanedToken
            persistEncryptedToken(cleanedToken)
        }
        securePrefs.edit()
            .putBoolean(KEY_IS_CONNECTED, true)
            .putString(KEY_DISPLAY_NAME, user.displayName)
            .putString(KEY_EMAIL, user.emailAddress)
            .putString(KEY_PHOTO_LINK, user.photoLink.orEmpty())
            .apply()
    }

    private fun savePendingAccountEmail(email: String) {
        if (email.isBlank()) return
        securePrefs.edit().putString(KEY_EMAIL, email).apply()
    }

    fun clearTransientTokenOnly() {
        currentAccessToken = null
        securePrefs.edit().remove(KEY_ENC_ACCESS_TOKEN).apply()
    }

    fun clearSession() {
        currentAccessToken = null
        securePrefs.edit().clear().apply()
    }

    suspend fun clearSessionAndCredentials() {
        withContext(NonCancellable) {
            currentAccessToken = null
            securePrefs.edit().clear().apply()
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear Credential Manager state: ${e.message}")
            }
        }
    }

    /**
     * Silently refreshes the Google Drive OAuth access token using Play Services AuthorizationClient
     * for the previously consented Google account (without showing any interactive consent UI).
     * Returns the fresh access token, or null if user consent/re-login is required or offline.
     */
    suspend fun refreshAccessTokenSilently(force: Boolean = false): String? {
        if (!hasPersistedDriveSession()) return null
        return refreshMutex.withLock {
            val now = System.currentTimeMillis()
            if (!force && !currentAccessToken.isNullOrBlank() && (now - lastRefreshAttemptMs) < 15_000L) {
                return@withLock currentAccessToken
            }
            lastRefreshAttemptMs = now
            val savedEmail = securePrefs.getString(KEY_EMAIL, null)
                ?.trim()
                ?.takeIf { it.contains('@') }

            try {
                val requestBuilder = AuthorizationRequest.builder()
                    .setRequestedScopes(listOf(Scope(DRIVE_FULL_SCOPE)))
                if (savedEmail != null) {
                    requestBuilder.setAccount(Account(savedEmail, "com.google"))
                }

                val result = Identity.getAuthorizationClient(appContext)
                    .authorize(requestBuilder.build())
                    .await()

                if (!result.hasResolution()) {
                    val freshToken = result.accessToken?.trim()?.takeIf { it.isNotEmpty() }
                    val hasDriveScope = result.grantedScopes.isEmpty() ||
                        result.grantedScopes.contains(DRIVE_FULL_SCOPE) ||
                        result.grantedScopes.contains(DRIVE_READONLY_SCOPE)
                    if (hasDriveScope && freshToken != null) {
                        currentAccessToken = freshToken
                        persistEncryptedToken(freshToken)
                        return@withLock freshToken
                    }
                }
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Silent Drive token refresh failed: ${e.message}")
                null
            }
        }
    }

    /**
     * Two-step Google Drive authorization recommended by Android Identity Services:
     * 1. Sign in with Google via Jetpack Credential Manager (GetSignInWithGoogleOption)
     *    to select the user's Google account and set it as the app's default account.
     * 2. Request the Google Drive OAuth access token via AuthorizationClient.
     */
    suspend fun requestDriveAuthorization(activity: Activity): DriveAuthOutcome {
        val selectedAccount: Account? = try {
            val webClientIdResId = activity.resources.getIdentifier(
                "default_web_client_id",
                "string",
                activity.packageName
            )
            val webClientId = if (webClientIdResId != 0) {
                activity.getString(webClientIdResId).trim()
            } else {
                ""
            }
            if (webClientId.isEmpty()) {
                null
            } else {
                val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = webClientId).build()
                val credentialRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(signInOption)
                    .build()

                val response = credentialManager.getCredential(activity, credentialRequest)
                val cred = response.credential
                if (cred is CustomCredential &&
                    cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val googleId = GoogleIdTokenCredential.createFrom(cred.data)
                    googleId.id.takeIf { it.isNotBlank() }?.let { email ->
                        savePendingAccountEmail(email)
                        Account(email, "com.google")
                    }
                } else {
                    null
                }
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            return DriveAuthOutcome.Cancelled
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Credential Manager sign-in skipped, continuing to AuthorizationClient: ${e.message}")
            null
        }

        return try {
            val requestBuilder = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(DRIVE_FULL_SCOPE)))
            if (selectedAccount != null) {
                requestBuilder.setAccount(selectedAccount)
            }

            val result = Identity.getAuthorizationClient(activity)
                .authorize(requestBuilder.build())
                .await()

            if (result.hasResolution()) {
                DriveAuthOutcome.NeedsUserConsent(result)
            } else {
                val token = result.accessToken
                val hasDriveScope = result.grantedScopes.isEmpty() ||
                    result.grantedScopes.contains(DRIVE_FULL_SCOPE) ||
                    result.grantedScopes.contains(DRIVE_READONLY_SCOPE)
                if (!hasDriveScope) {
                    DriveAuthOutcome.Failed(
                        "Google onay ekranında Google Drive erişim kutucuğunu işaretlemeniz gerekiyor. Lütfen tekrar bağlanıp kutucuğu işaretleyin."
                    )
                } else if (!token.isNullOrBlank()) {
                    setAccessToken(token)
                    DriveAuthOutcome.Authorized(token)
                } else {
                    DriveAuthOutcome.Failed("Erişim anahtarı alınamadı. Lütfen tekrar deneyin.")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            val friendlyMessage = when (e.statusCode) {
                8 -> "Google Play Hizmetleri dahili hata döndürdü (Kod: 8). Emülatörde veya cihazda Google hesabıyla oturum açıldığından emin olun; dilerseniz aşağıdaki erişim anahtarı seçeneğini kullanabilirsiniz."
                10 -> "Google OAuth istemcisi bu imza için doğrulanamadı (Kod: 10). Uygulamayı yeniden yükleyin veya aşağıdaki erişim anahtarı seçeneğiyle bağlanın."
                16 -> "Google Drive yetkilendirmesi iptal edildi."
                7 -> "İnternet bağlantısı kurulamadı. Bağlantınızı kontrol edin."
                else -> "Google yetkilendirmesi başarısız oldu (Kod: ${e.statusCode}). Cihazda Google hesabı oturumu olduğundan emin olun veya erişim anahtarı ile bağlanın."
            }
            DriveAuthOutcome.Failed(friendlyMessage, e.statusCode)
        } catch (e: Exception) {
            DriveAuthOutcome.Failed(
                e.localizedMessage ?: "Google Drive bağlantısı başlatılamadı."
            )
        }
    }

    fun handleAuthorizationResultIntent(data: Intent?): DriveAuthOutcome {
        if (data == null) {
            return DriveAuthOutcome.Cancelled
        }
        return try {
            val result = Identity.getAuthorizationClient(appContext)
                .getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            val hasDriveScope = result.grantedScopes.isEmpty() ||
                result.grantedScopes.contains(DRIVE_FULL_SCOPE) ||
                result.grantedScopes.contains(DRIVE_READONLY_SCOPE)
            if (!hasDriveScope) {
                DriveAuthOutcome.Failed(
                    "Google onay ekranında Google Drive erişim kutucuğunu işaretlemeniz gerekiyor. Lütfen tekrar bağlanıp kutucuğu işaretleyin."
                )
            } else if (!token.isNullOrBlank()) {
                setAccessToken(token)
                DriveAuthOutcome.Authorized(token)
            } else {
                DriveAuthOutcome.Failed("Google Drive erişim anahtarı döndürülmedi.")
            }
        } catch (e: ApiException) {
            val friendlyMessage = when (e.statusCode) {
                8 -> "Yetkilendirme tamamlanamadı (Kod: 8). APK imza anahtarı (SHA-1) veya google-services.json OAuth yapılandırması eşleşmiyor olabilir; GitHub Secrets ayarlarını kontrol edin veya erişim anahtarı ile bağlanın."
                10 -> "Google OAuth istemcisi bu APK imzası (SHA-1) için doğrulanamadı (Kod: 10)."
                16 -> "Google Drive yetkilendirmesi iptal edildi."
                else -> "Yetkilendirme tamamlanamadı (Kod: ${e.statusCode})."
            }
            DriveAuthOutcome.Failed(
                friendlyMessage,
                e.statusCode
            )
        } catch (e: Exception) {
            DriveAuthOutcome.Failed(
                e.localizedMessage ?: "Yetkilendirme sonucu işlenemedi."
            )
        }
    }

    private fun persistEncryptedToken(token: String) {
        runCatching {
            val secretKey = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(token.toByteArray(StandardCharsets.UTF_8))
            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
            val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
            securePrefs.edit().putString(KEY_ENC_ACCESS_TOKEN, encoded).apply()
        }.onFailure {
            Log.w(TAG, "Failed to encrypt Drive token in Keystore: ${it.message}")
        }
    }

    private fun readDecryptedToken(): String? {
        val encoded = securePrefs.getString(KEY_ENC_ACCESS_TOKEN, null) ?: return null
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 14) return null
            val ivLen = combined[0].toInt() and 0xFF
            if (ivLen < 12 || combined.size <= 1 + ivLen) return null
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
            val secretKey = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val TAG = "DriveAuth"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "drivecine_google_drive_token_aes256_gcm"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val PREFS_NAME = "drivecine_drive_session_secure"
        private const val KEY_IS_CONNECTED = "is_connected"
        private const val KEY_EMAIL = "account_email"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_PHOTO_LINK = "photo_link"
        private const val KEY_ENC_ACCESS_TOKEN = "enc_access_token"
        const val DRIVE_FULL_SCOPE = "https://www.googleapis.com/auth/drive"
        const val DRIVE_READONLY_SCOPE = "https://www.googleapis.com/auth/drive.readonly"
    }
}
