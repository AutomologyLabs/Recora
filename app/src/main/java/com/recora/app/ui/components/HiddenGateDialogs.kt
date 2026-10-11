package com.recora.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import com.recora.app.R

/**
 * PIN dialogs for the Hidden-view gate. Shared by every surface that can
 * display a hidden memory (gallery, detail deep link, post-capture edit)
 * so the gate looks and behaves identically everywhere.
 */

@Composable
internal fun HiddenPinField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = { text -> onValueChange(text.filter { it.isDigit() }.take(6)) },
        label = { Text(label) },
        placeholder = { Text(stringResource(R.string.hidden_pin_field_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
internal fun HiddenPinSetupDialog(
    onDismiss: () -> Unit,
    onSave: (pin: String, confirm: String) -> String?,
    onUseDeviceLock: () -> Unit,
    deviceLockAvailable: Boolean
) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.hidden_pin_setup_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.hidden_pin_setup_body),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(12.dp))
                HiddenPinField(pin, { pin = it }, "PIN")
                Spacer(modifier = Modifier.height(8.dp))
                HiddenPinField(confirm, { confirm = it }, stringResource(R.string.hidden_pin_confirm_label))
                error?.let { message ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val failure = onSave(pin, confirm)
                if (failure != null) error = failure
            }) {
                Text(stringResource(R.string.common_save))
            }
        },
        dismissButton = {
            if (deviceLockAvailable) {
                TextButton(onClick = onUseDeviceLock) {
                    Text(stringResource(R.string.hidden_pin_use_device_lock))
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        }
    )
}

@Composable
internal fun HiddenPinVerifyDialog(
    onDismiss: () -> Unit,
    onVerify: (pin: String) -> String?,
    onUseDeviceLock: () -> Unit,
    deviceLockAvailable: Boolean,
    onForgot: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.hidden_pin_verify_title)) },
        text = {
            Column {
                HiddenPinField(pin, { pin = it }, "PIN")
                error?.let { message ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val failure = onVerify(pin)
                if (failure != null) {
                    error = failure
                    pin = ""
                }
            }) {
                Text(stringResource(R.string.hidden_pin_unlock))
            }
        },
        dismissButton = {
            Row {
                if (deviceLockAvailable) {
                    TextButton(onClick = onUseDeviceLock) {
                        Text(stringResource(R.string.hidden_pin_use_device_lock))
                    }
                }
                TextButton(onClick = onForgot) {
                    Text(
                        stringResource(R.string.hidden_pin_forgot),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    )
}

/**
 * Full-screen locked state for surfaces that landed on a hidden memory
 * without passing the gate (deep links, edit mode). Renders nothing from the
 * memory itself; only the lock message and the PIN/device-lock dialogs.
 */
@Composable
internal fun HiddenGateLockedContent(
    hasPin: Boolean,
    deviceLockAvailable: Boolean,
    onDismiss: () -> Unit,
    onVerify: (pin: String) -> String?,
    onSetup: (pin: String, confirm: String) -> String?,
    onUseDeviceLock: () -> Unit,
    onForgot: () -> Unit = {}
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
            androidx.compose.material3.Icon(
                imageVector = androidx.compose.material.icons.Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                stringResource(R.string.hidden_gate_locked_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    if (hasPin) {
        HiddenPinVerifyDialog(
            onDismiss = onDismiss,
            onVerify = onVerify,
            onUseDeviceLock = onUseDeviceLock,
            deviceLockAvailable = deviceLockAvailable,
            onForgot = onForgot
        )
    } else {
        HiddenPinSetupDialog(
            onDismiss = onDismiss,
            onSave = onSetup,
            onUseDeviceLock = onUseDeviceLock,
            deviceLockAvailable = deviceLockAvailable
        )
    }
}
