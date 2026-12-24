package com.debanshu777.caraml.core.speech

import androidx.compose.runtime.Composable

/** Requests microphone access only after the user chooses Dictate. */
@Composable
expect fun rememberMicrophonePermissionRequester(): suspend () -> Boolean
