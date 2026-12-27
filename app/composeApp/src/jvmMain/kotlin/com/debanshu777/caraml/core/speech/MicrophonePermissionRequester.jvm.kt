package com.debanshu777.caraml.core.speech

import androidx.compose.runtime.Composable

@Composable
actual fun rememberMicrophonePermissionRequester(): suspend () -> Boolean = { false }
