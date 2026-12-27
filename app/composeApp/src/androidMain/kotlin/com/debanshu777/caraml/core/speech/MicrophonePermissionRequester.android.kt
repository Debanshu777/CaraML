package com.debanshu777.caraml.core.speech

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException

@Composable
actual fun rememberMicrophonePermissionRequester(): suspend () -> Boolean {
    val context = LocalContext.current
    var pendingPermission by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pendingPermission?.complete(granted)
        pendingPermission = null
    }
    return remember(context, launcher) {
        suspend {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                true
            } else {
                val existingRequest = pendingPermission
                val result = existingRequest ?: CompletableDeferred<Boolean>().also { pendingPermission = it }
                if (existingRequest == null) launcher.launch(Manifest.permission.RECORD_AUDIO)
                try {
                    result.await()
                } catch (cancelled: CancellationException) {
                    result.cancel()
                    throw cancelled
                } finally {
                    if (pendingPermission === result) pendingPermission = null
                }
            }
        }
    }
}
