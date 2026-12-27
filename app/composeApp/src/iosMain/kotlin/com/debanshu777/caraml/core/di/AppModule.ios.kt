package com.debanshu777.caraml.core.di

import com.debanshu777.caraml.core.storage.AppDatabase
import com.debanshu777.caraml.core.speech.SpeechService
import com.debanshu777.caraml.core.speech.IosOfflineSpeechService
import com.debanshu777.caraml.core.download.OnboardingRuntimeSupport
import com.debanshu777.caraml.core.download.OnboardingArchivePreparer
import com.debanshu777.caraml.core.download.IosOnboardingArchivePreparer
import com.debanshu777.caraml.core.storage.getDatabaseBuilder
import com.debanshu777.caraml.core.storage.getRoomDatabase
import com.debanshu777.caraml.core.recommendation.storage.RecommendationDatabaseOwner
import com.debanshu777.caraml.core.recommendation.storage.getRecommendationDatabaseBuilder
import com.debanshu777.caraml.core.recommendation.storage.getRecommendationRoomDatabase
import com.debanshu777.caraml.core.download.DownloadNotificationPermissionController
import com.debanshu777.caraml.core.download.IosDownloadNotificationPermissionController
import com.debanshu777.caraml.core.download.IosDownloadScheduler
import com.debanshu777.caraml.core.download.IosResumeDataStore
import com.debanshu777.caraml.core.download.IosCompletedFileStore
import com.debanshu777.caraml.core.download.PlatformDownloadScheduler
import com.debanshu777.caraml.core.download.storage.DownloadDatabase
import com.debanshu777.caraml.core.download.storage.getDownloadDatabaseBuilder
import com.debanshu777.caraml.core.download.storage.getDownloadRoomDatabase
import com.debanshu777.caraml.core.download.transfer.StoragePathProvider
import com.debanshu777.caraml.core.download.transfer.IosStoragePathProvider
import com.debanshu777.caraml.core.download.transfer.IosCompletedDownloadImporter
import com.debanshu777.caraml.features.chat.data.history.ChatHistoryDatabase
import com.debanshu777.caraml.features.chat.data.history.openChatHistoryDatabase
import org.koin.dsl.module
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform

actual val platformHuggingFaceModule = module {
    single<OnboardingArchivePreparer> { IosOnboardingArchivePreparer() }
    single<OnboardingRuntimeSupport> { OnboardingRuntimeSupport { true } }
    single<SpeechService> { IosOfflineSpeechService(get()) }
    single<StoragePathProvider> { IosStoragePathProvider() }

    single<AppDatabase> {
        val pathProvider = get<StoragePathProvider>()
        val dbPath = pathProvider.getDatabasePath()
        val builder = getDatabaseBuilder(dbPath)
        getRoomDatabase(builder)
    }

    single<ChatHistoryDatabase> { openChatHistoryDatabase() }

    single<DownloadDatabase> {
        getDownloadRoomDatabase(getDownloadDatabaseBuilder(get<StoragePathProvider>().getDownloadDatabasePath()))
    }
    single { IosCompletedDownloadImporter(get()) }
    single {
        val databasePath = get<StoragePathProvider>().getDownloadDatabasePath()
        IosResumeDataStore("${databasePath.substringBeforeLast('/')}/download-resume")
    }
    single {
        val databasePath = get<StoragePathProvider>().getDownloadDatabasePath()
        IosCompletedFileStore("${databasePath.substringBeforeLast('/')}/download-native-completed")
    }
    single<PlatformDownloadScheduler> {
        IosDownloadScheduler(get(), get(), get(), get(), get(), get<DownloadRuntimeScope>().scope)
    }
    single<DownloadNotificationPermissionController> { IosDownloadNotificationPermissionController }

    single {
        val dbPath = get<StoragePathProvider>().getRecommendationDatabasePath()
        RecommendationDatabaseOwner(dbPath) {
            getRecommendationRoomDatabase(getRecommendationDatabaseBuilder(dbPath))
        }
    }
}

@OptIn(ExperimentalNativeApi::class)
internal actual fun platformIsDebugBuild(): Boolean = Platform.isDebugBinary
internal actual fun platformIsIos(): Boolean = true
