package com.debanshu777.caraml.core.speech

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import org.koin.compose.koinInject

@Composable
actual fun rememberMicrophonePermissionRequester(): suspend () -> Boolean {
    val speechService: SpeechService = koinInject()
    return remember(speechService) { suspend { speechService.ensureRecordingPermission() } }
}
