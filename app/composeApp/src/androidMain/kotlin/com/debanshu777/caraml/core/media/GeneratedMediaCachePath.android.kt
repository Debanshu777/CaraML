package com.debanshu777.caraml.core.media

import android.content.Context
import org.koin.mp.KoinPlatform

actual fun generatedMediaCacheDirectory(): String =
    KoinPlatform.getKoin().get<Context>().cacheDir.resolve("caraml").absolutePath

internal actual fun generatedMediaHistoryDirectory(): String =
    KoinPlatform.getKoin().get<Context>().noBackupFilesDir.resolve("chat-media").absolutePath
