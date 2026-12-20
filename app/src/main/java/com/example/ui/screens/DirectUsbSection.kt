package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.data.auth.BiometricAuthHelper
import com.example.data.model.MediaSourceConfig
import com.example.data.sources.usb.DirectUsbDeviceUi
import com.example.data.sources.usb.EncryptedDiskPasswordStore
import com.example.data.sources.usb.UsbDiskPartition
import com.example.data.sources.usb.UsbPartitionFormat
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaAmberContainer
import com.example.ui.theme.CloudCyan
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ReelCoral
import com.example.ui.util.FormatUtils
import kotlinx.coroutines.launch

@Composable
fun DirectUsbDeviceCard(
    device: DirectUsbDeviceUi,
    savedPasswordKeys: Set<String>,
    onRequestHardwarePermission: () -> Unit,
    onRescanPartitions: () -> Unit,
    onOpenOrUnlockPartition: (UsbDiskPartition) -> Unit,
    onForgetSavedPassword: (UsbDiskPartition) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ObsidianSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (device.hasHardwarePermission) CloudCyan.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("direct_usb_device_${device.vendorId}_${device.productId}")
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
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CloudCyan.copy(alpha = 0.14f),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Usb,
                            contentDescription = null,
                            tint = CloudCyan,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (device.hasHardwarePermission) {
                            stringResource(R.string.sources_direct_usb_hw_granted)
                        } else {
                            "USB Host • APFS (Şifreli) / BitLocker / Ham Disk"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (device.hasHardwarePermission) CloudCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!device.hasHardwarePermission) {
                    Button(
                        onClick = onRequestHardwarePermission,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CinemaAmber,
                            contentColor = ObsidianBase
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("grant_usb_hw_perm_button")
                    ) {
                        Text(
                            text = stringResource(R.string.sources_direct_usb_grant_hw),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onRescanPartitions,
                        enabled = !device.isScanning,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("rescan_usb_partitions_button")
                    ) {
                        if (device.isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = CinemaAmber
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.sources_direct_usb_rescan),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            if (!device.scanError.isNullOrBlank()) {
                Text(
                    text = device.scanError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (device.partitions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    device.partitions.forEach { part ->
                        val isEncrypted = part.requiresPassword
                        val partKey = EncryptedDiskPasswordStore.buildPartitionKey(
                            vendorId = device.vendorId,
                            productId = device.productId,
                            partition = part
                        )
                        val hasSavedPassword = isEncrypted && partKey in savedPasswordKeys
                        val accent = when (part.format) {
                            UsbPartitionFormat.APFS_ENCRYPTED -> CinemaAmber
                            UsbPartitionFormat.BITLOCKER -> ReelCoral
                            UsbPartitionFormat.APFS_UNENCRYPTED -> CloudCyan
                            else -> CloudCyan
                        }
                        Surface(
                            onClick = { onOpenOrUnlockPartition(part) },
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianSurfaceElevated,
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("usb_partition_${part.index}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isEncrypted) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = part.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sizeLabel = FormatUtils.formatFileSize(part.sizeBytes)
                                    Text(
                                        text = "${part.details} • $sizeLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (hasSavedPassword) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(top = 2.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Key,
                                                contentDescription = null,
                                                tint = CloudCyan,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.sources_direct_usb_saved_pw_badge),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = CloudCyan,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (hasSavedPassword) {
                                    IconButton(
                                        onClick = { onForgetSavedPassword(part) },
                                        modifier = Modifier.testTag("forget_usb_pw_${part.index}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyOff,
                                            contentDescription = stringResource(R.string.sources_direct_usb_forget_pw),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = accent.copy(alpha = 0.18f)
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (isEncrypted) R.string.sources_direct_usb_unlock_action
                                            else R.string.sources_direct_usb_open_action
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = accent,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UnlockedDirectUsbCard(
    source: MediaSourceConfig,
    isActive: Boolean,
    onOpen: () -> Unit,
    onLockAndUnmount: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isActive) CinemaAmberContainer.copy(alpha = 0.45f) else ObsidianSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) CinemaAmber else CloudCyan.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen)
            .testTag("unlocked_usb_${source.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = CinemaAmber.copy(alpha = 0.16f),
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.LockOpen,
                        contentDescription = null,
                        tint = CinemaAmber,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = source.subtitleLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = CloudCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = onLockAndUnmount,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.testTag("lock_usb_${source.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.sources_lock_unmount_action),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
fun EncryptedUsbUnlockDialog(
    partition: UsbDiskPartition,
    initialSavedPassword: String? = null,
    onDismiss: () -> Unit,
    onUnlock: suspend (password: String, rememberPassword: Boolean) -> Result<String>
) {
    val context = LocalContext.current
    val fragmentActivity = remember(context) { context.findFragmentActivity() }
    val biometricSupported = remember(context, fragmentActivity) {
        fragmentActivity != null && BiometricAuthHelper.canAuthenticate(context)
    }
    val hasSavedPassword = !initialSavedPassword.isNullOrEmpty()
    val scope = rememberCoroutineScope()
    var password by rememberSaveable {
        mutableStateOf(if (biometricSupported && hasSavedPassword) "" else initialSavedPassword.orEmpty())
    }
    var rememberPassword by rememberSaveable { mutableStateOf(true) }
    var showPassword by remember { mutableStateOf(false) }
    var isUnlocking by remember { mutableStateOf(false) }
    var isAutoUnlocking by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val isBitLocker = partition.format == UsbPartitionFormat.BITLOCKER

    fun unlockWithSavedPassword() {
        val saved = initialSavedPassword ?: return
        scope.launch {
            isUnlocking = true
            isAutoUnlocking = true
            errorText = null
            val result = onUnlock(saved, true)
            isUnlocking = false
            isAutoUnlocking = false
            result.onSuccess {
                onDismiss()
            }.onFailure { err ->
                errorText = err.localizedMessage ?: "Kayıtlı parola ile disk kilidi açılamadı."
            }
        }
    }

    fun triggerBiometricUnlock() {
        val act = fragmentActivity ?: return
        if (!hasSavedPassword || isUnlocking) return
        errorText = null
        BiometricAuthHelper.authenticate(
            activity = act,
            title = context.getString(R.string.biometric_usb_title),
            subtitle = "${partition.name} • ${partition.details}",
            onSuccess = { unlockWithSavedPassword() },
            onCancelledOrError = { err ->
                if (!err.isNullOrBlank()) {
                    errorText = err
                }
            }
        )
    }

    // Automatically offer biometric verification when a remembered password exists for this USB disk
    LaunchedEffect(initialSavedPassword, biometricSupported) {
        if (hasSavedPassword && !isUnlocking) {
            if (biometricSupported) {
                triggerBiometricUnlock()
            } else {
                unlockWithSavedPassword()
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isUnlocking) onDismiss() },
        containerColor = ObsidianSurfaceElevated,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = if (isBitLocker) ReelCoral else CinemaAmber
            )
        },
        title = {
            Text(
                text = stringResource(
                    if (isBitLocker) R.string.usb_unlock_dialog_bitlocker_title
                    else R.string.usb_unlock_dialog_apfs_title
                ),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${partition.name} • ${partition.details}",
                    style = MaterialTheme.typography.labelMedium,
                    color = CloudCyan
                )
                if (hasSavedPassword && biometricSupported) {
                    Button(
                        onClick = { triggerBiometricUnlock() },
                        enabled = !isUnlocking,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CloudCyan,
                            contentColor = ObsidianBase
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("usb_biometric_unlock_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.biometric_unlock_button),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        errorText = null
                    },
                    enabled = !isUnlocking,
                    label = {
                        Text(
                            text = stringResource(
                                if (isBitLocker) R.string.usb_unlock_field_bitlocker_password
                                else R.string.usb_unlock_field_apfs_password
                            )
                        )
                    },
                    placeholder = {
                        Text(
                            if (isBitLocker) "Parola veya 123456-123456-..." else "Disk parolanız"
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("usb_unlock_password_input")
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !isUnlocking) { rememberPassword = !rememberPassword }
                        .testTag("usb_unlock_remember_checkbox")
                ) {
                    Checkbox(
                        checked = rememberPassword,
                        onCheckedChange = { if (!isUnlocking) rememberPassword = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = CinemaAmber,
                            checkmarkColor = ObsidianBase
                        )
                    )
                    Text(
                        text = stringResource(R.string.usb_unlock_remember_password),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Text(
                    text = stringResource(R.string.usb_unlock_security_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (isUnlocking) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = CinemaAmber
                        )
                        Text(
                            text = stringResource(
                                if (isAutoUnlocking) R.string.usb_unlock_auto_progress_text
                                else R.string.usb_unlock_progress_text
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = CinemaAmber
                        )
                    }
                }

                if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    scope.launch {
                        isUnlocking = true
                        isAutoUnlocking = false
                        errorText = null
                        val result = onUnlock(password, rememberPassword)
                        isUnlocking = false
                        result.onSuccess {
                            onDismiss()
                        }.onFailure { err ->
                            errorText = err.localizedMessage ?: "Disk kilidi açılamadı."
                        }
                    }
                },
                enabled = !isUnlocking && password.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CinemaAmber,
                    contentColor = ObsidianBase
                ),
                modifier = Modifier.testTag("usb_unlock_confirm_button")
            ) {
                Text(stringResource(R.string.usb_unlock_confirm), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isUnlocking
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

private tailrec fun Context?.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
