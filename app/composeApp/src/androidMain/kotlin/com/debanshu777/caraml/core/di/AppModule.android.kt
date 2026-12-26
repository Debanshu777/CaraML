package com.debanshu777.caraml.core.di

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.util.Log
import com.debanshu777.caraml.core.storage.AppDatabase
import com.debanshu777.caraml.core.speech.AndroidOfflineSpeechService
import com.debanshu777.caraml.core.speech.AndroidOnboardingSpeechEngine
import com.debanshu777.caraml.core.speech.SpeechService
import com.debanshu777.caraml.core.speech.UnavailableSpeechService
import com.debanshu777.caraml.core.download.OnboardingRuntimeSupport
import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.download.OnboardingArchivePreparer
import com.debanshu777.caraml.core.download.JavaOnboardingArchivePreparer
import com.debanshu777.caraml.sdk.plugin.speech.KittenVoice
import com.debanshu777.caraml.sdk.plugin.speech.SherpaDictationRecognizer
import com.debanshu777.caraml.core.storage.getDatabaseBuilder
import com.debanshu777.caraml.core.storage.getRoomDatabase
import com.debanshu777.caraml.core.recommendation.storage.RecommendationDatabaseOwner
import com.debanshu777.caraml.core.recommendation.storage.getRecommendationDatabaseBuilder
import com.debanshu777.caraml.core.recommendation.storage.getRecommendationRoomDatabase
import com.debanshu777.caraml.core.download.AndroidDownloadNotificationPermissionController
import com.debanshu777.caraml.core.download.AndroidDownloadScheduler
import com.debanshu777.caraml.core.download.DownloadNotificationPermissionController
import com.debanshu777.caraml.core.download.DownloadTaskStore
import com.debanshu777.caraml.core.download.PlatformDownloadScheduler
import com.debanshu777.caraml.core.download.storage.DownloadDatabase
import com.debanshu777.caraml.core.download.storage.getDownloadDatabaseBuilder
import com.debanshu777.caraml.core.download.storage.getDownloadRoomDatabase
import com.debanshu777.caraml.core.download.transfer.AndroidStoragePathProvider
import com.debanshu777.caraml.core.download.transfer.StoragePathProvider
import com.debanshu777.caraml.features.chat.data.history.ChatHistoryDatabase
import com.debanshu777.caraml.features.chat.data.history.openChatHistoryDatabase
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.mp.KoinPlatform

actual val platformHuggingFaceModule: Module = module {
    single<OnboardingArchivePreparer> { JavaOnboardingArchivePreparer() }
    single<OnboardingRuntimeSupport> {
        OnboardingRuntimeSupport { capability ->
            when (capability) {
                OnboardingCapability.CHAT -> true
                OnboardingCapability.DICTATION -> SherpaDictationRecognizer.isAvailable()
                OnboardingCapability.READ_ALOUD -> KittenVoice.isAvailable()
            }
        }
    }
    single<SpeechService> {
        if (!SherpaDictationRecognizer.isAvailable() || !KittenVoice.isAvailable()) return@single UnavailableSpeechService()
        val context = get<Context>()
        val traceEnabled = context.packageManager.getApplicationInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_META_DATA,
        ).metaData?.getBoolean("com.debanshu777.caraml.ONBOARDING_SPEECH_TRACE") == true
        val trace: (String) -> Unit = if (traceEnabled) {
            { event -> Log.i("CaraMLOnboardingSpeech", "${SystemClock.elapsedRealtime()} $event") }
        } else {
            { _ -> Unit }
        }
        AndroidOfflineSpeechService(
            context = context,
            engine = AndroidOnboardingSpeechEngine(get()),
            onTrace = trace,
        )
    }
    single<StoragePathProvider> { AndroidStoragePathProvider(KoinPlatform.getKoin().get<Context>()) }

    single<AppDatabase> {
        val pathProvider = get<StoragePathProvider>()
        val dbPath = pathProvider.getDatabasePath()
        val builder = getDatabaseBuilder(KoinPlatform.getKoin().get<Context>(), dbPath)
        getRoomDatabase(builder)
    }

    single<ChatHistoryDatabase> { openChatHistoryDatabase(get<Context>()) }

    single<DownloadDatabase> {
        val context = KoinPlatform.getKoin().get<Context>()
        getDownloadRoomDatabase(
            getDownloadDatabaseBuilder(context, get<StoragePathProvider>().getDownloadDatabasePath()),
        )
    }
    single { AndroidDownloadScheduler(get<Context>(), get<DownloadTaskStore>()) }
    single<PlatformDownloadScheduler> { get<AndroidDownloadScheduler>() }
    single { AndroidDownloadNotificationPermissionController() }
    single<DownloadNotificationPermissionController> { get<AndroidDownloadNotificationPermissionController>() }

    single {
        val context = KoinPlatform.getKoin().get<Context>()
        val dbPath = get<StoragePathProvider>().getRecommendationDatabasePath()
        RecommendationDatabaseOwner(dbPath) {
            getRecommendationRoomDatabase(getRecommendationDatabaseBuilder(context, dbPath))
        }
    }
}

internal actual fun platformIsDebugBuild(): Boolean {
    val applicationInfo = KoinPlatform.getKoin().get<Context>().applicationInfo
    return applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
}

internal actual fun platformIsIos(): Boolean = false
