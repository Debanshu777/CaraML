package com.debanshu777.caraml.core.di

import com.debanshu777.caraml.core.storage.AppDatabase
import com.debanshu777.caraml.core.storage.getDatabaseBuilder
import com.debanshu777.caraml.core.storage.getRoomDatabase
import com.debanshu777.caraml.core.recommendation.storage.RecommendationDatabaseOwner
import com.debanshu777.caraml.core.recommendation.storage.getRecommendationDatabaseBuilder
import com.debanshu777.caraml.core.recommendation.storage.getRecommendationRoomDatabase
import com.debanshu777.caraml.core.download.DesktopDownloadNotificationPermissionController
import com.debanshu777.caraml.core.download.DesktopDownloadScheduler
import com.debanshu777.caraml.core.download.DownloadNotificationPermissionController
import com.debanshu777.caraml.core.download.PlatformDownloadScheduler
import com.debanshu777.caraml.core.download.storage.DownloadDatabase
import com.debanshu777.caraml.core.download.storage.getDownloadDatabaseBuilder
import com.debanshu777.caraml.core.download.storage.getDownloadRoomDatabase
import com.debanshu777.caraml.core.download.transfer.StoragePathProvider
import com.debanshu777.caraml.core.download.transfer.JvmStoragePathProvider
import org.koin.dsl.module
import com.debanshu777.caraml.core.speech.SpeechService
import com.debanshu777.caraml.core.speech.UnavailableSpeechService
import com.debanshu777.caraml.core.download.OnboardingRuntimeSupport
import com.debanshu777.caraml.core.download.OnboardingArchivePreparer
import com.debanshu777.caraml.core.download.JavaOnboardingArchivePreparer
import com.debanshu777.caraml.features.chat.data.history.CHAT_HISTORY_FILE
import com.debanshu777.caraml.features.chat.data.history.ChatHistoryDatabase
import com.debanshu777.caraml.features.chat.data.history.openChatHistoryDatabase
import java.io.File

actual val platformHuggingFaceModule = module {
    single<OnboardingArchivePreparer> { JavaOnboardingArchivePreparer() }
    single<OnboardingRuntimeSupport> { OnboardingRuntimeSupport { false } }
    single<SpeechService> { UnavailableSpeechService() }
    single<StoragePathProvider> { JvmStoragePathProvider() }

    single<AppDatabase> {
        val pathProvider = get<StoragePathProvider>()
        val dbPath = pathProvider.getDatabasePath()
        val builder = getDatabaseBuilder(dbPath)
        getRoomDatabase(builder)
    }

    single<ChatHistoryDatabase> {
        val catalog = File(get<StoragePathProvider>().getDatabasePath())
        openChatHistoryDatabase(catalog.resolveSibling(CHAT_HISTORY_FILE).absolutePath)
    }

    single<DownloadDatabase> {
        getDownloadRoomDatabase(getDownloadDatabaseBuilder(get<StoragePathProvider>().getDownloadDatabasePath()))
    }
    single<PlatformDownloadScheduler> { DesktopDownloadScheduler(get(), get<DownloadRuntimeScope>().scope) }
    single<DownloadNotificationPermissionController> { DesktopDownloadNotificationPermissionController }

    single {
        val dbPath = get<StoragePathProvider>().getRecommendationDatabasePath()
        RecommendationDatabaseOwner(dbPath) {
            getRecommendationRoomDatabase(getRecommendationDatabaseBuilder(dbPath))
        }
    }
}

internal actual fun platformIsDebugBuild(): Boolean =
    System.getProperty(RECOMMENDATION_DEBUG_PROPERTY)?.toBooleanStrictOrNull() == true

internal actual fun platformIsIos(): Boolean = false

private const val RECOMMENDATION_DEBUG_PROPERTY = "caraml.recommendation.debugBuild"
