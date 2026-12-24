package com.jrs8205.appletvremote.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.remote.Readiness

/** Asked before anything turns the TV on as a side effect of opening a title. */
@Composable
fun WakeDialog(readiness: Readiness, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.wake_title)) },
        text = { Text(stringResource(if (readiness == Readiness.ASLEEP) R.string.wake_asleep else R.string.wake_unreachable)) },
        confirmButton = { Button(onClick = onConfirm) { Text(stringResource(R.string.wake_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.wake_cancel)) } },
    )
}
