package com.debanshu777.caraml.features.modelhub.presentation.search

import com.debanshu777.caraml.features.modelhub.presentation.details.ModelCardUiState

import com.debanshu777.caraml.core.data.settings.SettingsRepository
import com.debanshu777.caraml.core.data.settings.RecentlyViewedModel
import com.debanshu777.caraml.core.data.settings.RecentViewsVersion
import com.debanshu777.caraml.core.download.DownloadArtifactRequest
import com.debanshu777.caraml.core.download.DownloadArtifactSnapshot
import com.debanshu777.caraml.core.download.DownloadArtifactState
import com.debanshu777.caraml.core.download.DownloadBatchRequest
import com.debanshu777.caraml.core.download.DownloadBatchSnapshot
import com.debanshu777.caraml.core.download.DownloadBatchState
import com.debanshu777.caraml.core.download.DownloadCheckpointCleaner
import com.debanshu777.caraml.core.download.DownloadCoordinator
import com.debanshu777.caraml.core.download.DownloadFailureCode
import com.debanshu777.caraml.core.download.DownloadNotificationPermissionController
import com.debanshu777.caraml.core.download.DownloadTaskStore
import com.debanshu777.caraml.core.download.DownloadUserIntent
import com.debanshu777.caraml.core.download.PlatformDownloadScheduler
import com.debanshu777.caraml.core.download.pendingEvidence
import com.debanshu777.caraml.core.download.toModelFileIdentity
import com.debanshu777.caraml.core.platform.DeviceCapabilities
import com.debanshu777.caraml.core.platform.DeviceSnapshot
import com.debanshu777.caraml.core.platform.HardwareProfile
import com.debanshu777.caraml.core.platform.MemoryTopology
import com.debanshu777.caraml.core.platform.PowerPolicyState
import com.debanshu777.caraml.core.platform.ResourcePoolConfidence
import com.debanshu777.caraml.core.platform.ResourceSnapshot
import com.debanshu777.caraml.core.platform.ThermalState
import com.debanshu777.caraml.core.recommendation.AssessedPlans
import com.debanshu777.caraml.core.recommendation.AssessmentConfidence
import com.debanshu777.caraml.core.recommendation.AssessmentReason
import com.debanshu777.caraml.core.recommendation.Compatibility
import com.debanshu777.caraml.core.recommendation.CalibrationCorrection
import com.debanshu777.caraml.core.recommendation.CalibrationKey
import com.debanshu777.caraml.core.recommendation.CalibrationSource
import com.debanshu777.caraml.core.recommendation.BackendPerformanceProfile
import com.debanshu777.caraml.core.recommendation.Confidence
import com.debanshu777.caraml.core.recommendation.DiffusionComponentDescriptor
import com.debanshu777.caraml.core.recommendation.DiffusionMode
import com.debanshu777.caraml.core.recommendation.DiffusionModelDescriptor
import com.debanshu777.caraml.core.recommendation.FitBand
import com.debanshu777.caraml.core.recommendation.LlmModelDescriptor
import com.debanshu777.caraml.core.recommendation.ModelAssessment
import com.debanshu777.caraml.core.recommendation.ModelDescriptor
import com.debanshu777.caraml.core.recommendation.ModelFileIdentity
import com.debanshu777.caraml.core.recommendation.NoCalibrationSource
import com.debanshu777.caraml.core.recommendation.OptimizationPriority
import com.debanshu777.caraml.core.recommendation.PersonalizedRecommendation
import com.debanshu777.caraml.core.recommendation.QuantizationEvidence
import com.debanshu777.caraml.core.recommendation.RecommendationCategory
import com.debanshu777.caraml.core.recommendation.RecommendationProfile
import com.debanshu777.caraml.core.recommendation.RiskTolerance
import com.debanshu777.caraml.core.recommendation.RecommendationSortKey
import com.debanshu777.caraml.core.recommendation.WorkloadConfig
import com.debanshu777.caraml.core.recommendation.storage.InstalledEvidenceState
import com.debanshu777.caraml.core.recommendation.storage.PersistedModelEvidenceCodec
import com.debanshu777.caraml.core.settings.AppSettings
import com.debanshu777.caraml.core.storage.component.ComponentRepository
import com.debanshu777.caraml.core.storage.component.DownloadedComponentDao
import com.debanshu777.caraml.core.storage.component.DownloadedComponentEntity
import com.debanshu777.caraml.core.storage.localmodel.LocalModelDao
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity
import com.debanshu777.caraml.core.storage.localmodel.LocalModelRepository
import com.debanshu777.caraml.core.storage.localmodel.ModelType
import com.debanshu777.caraml.core.domain.ModelReadinessReconciler
import com.debanshu777.caraml.features.modelhub.domain.ModelMetadataSource
import com.debanshu777.caraml.features.modelhub.domain.ModelRecommendationService
import com.debanshu777.caraml.features.modelhub.domain.DescriptorState
import com.debanshu777.caraml.features.modelhub.domain.RecommendationSnapshotSource
import com.debanshu777.caraml.features.modelhub.domain.RecommendationVariantEvaluator
import com.debanshu777.caraml.features.modelhub.domain.RepositoryVariant
import com.debanshu777.caraml.features.modelhub.domain.RepositoryVariantSet
import com.debanshu777.caraml.sdk.discovery.huggingface.HuggingFaceApi
import com.debanshu777.caraml.sdk.discovery.huggingface.api.RemoteHuggingFaceApiService
import com.debanshu777.caraml.core.download.transfer.DownloadManager
import com.debanshu777.caraml.core.download.transfer.DownloadArtifactIdentity
import com.debanshu777.caraml.core.download.transfer.DownloadMetadataDTO
import com.debanshu777.caraml.core.download.transfer.ArtifactManifest
import com.debanshu777.caraml.core.download.transfer.ArtifactManifestEntry
import com.debanshu777.caraml.core.download.transfer.ArtifactManifestStore
import com.debanshu777.caraml.core.download.transfer.ArtifactBundleManifestStore
import com.debanshu777.caraml.core.download.transfer.artifactBundleId
import com.debanshu777.caraml.core.download.transfer.immutableArtifactStorageLocation
import com.debanshu777.caraml.core.download.transfer.StoragePathProvider
import com.debanshu777.caraml.core.download.diffusion.DIFFUSERS_BUNDLE_DB_FILENAME
import com.debanshu777.caraml.sdk.discovery.huggingface.repository.HuggingFaceRepository
import com.debanshu777.caraml.sdk.discovery.huggingface.usecase.GetModelConfigUseCase
import com.debanshu777.caraml.sdk.discovery.huggingface.model.ModelSort
import com.debanshu777.caraml.sdk.discovery.huggingface.model.ParameterRange
import com.debanshu777.caraml.sdk.discovery.huggingface.usecase.GetModelDetailUseCase
import com.debanshu777.caraml.sdk.discovery.huggingface.usecase.GetModelFileTreeUseCase
import com.debanshu777.caraml.sdk.discovery.huggingface.usecase.GetModelPageUseCase
import com.debanshu777.caraml.sdk.discovery.huggingface.usecase.GetRecommendationModelDetailUseCase
import com.debanshu777.caraml.sdk.discovery.huggingface.usecase.ListModelsUseCase
import com.debanshu777.caraml.sdk.discovery.huggingface.usecase.ListRecommendationModelsUseCase
import com.debanshu777.caraml.sdk.discovery.huggingface.usecase.SearchModelsUseCase
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertSame
import kotlin.test.assertNotSame

@OptIn(ExperimentalCoroutinesApi::class)
class ModelViewModelRecommendationTest {
    @Test
    fun modelVisitBelongsToTheHistoryVersionAtOpeningEvenWhenMetadataArrivesAfterClear() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val client = retainedInstallationClient(dispatcher)
        val recorded = mutableListOf<RecentViewsVersion?>()
        val settings = object : SettingsRepository by FakeSettingsRepository() {
            override var recentViewsVersion = RecentViewsVersion()
            override suspend fun recordRecentlyViewedModel(model: RecentlyViewedModel, version: RecentViewsVersion?) {
                recorded += version
            }
        }
        try {
            val vm = viewModel(client, dispatcher, settingsRepository = settings)
            val original = settings.recentViewsVersion
            vm.loadDetail("org/before")
            settings.recentViewsVersion = RecentViewsVersion()
            awaitDetailCompletion(vm)
            vm.loadDetail("org/after")
            awaitDetailCompletion(vm)
            assertEquals(listOf<RecentViewsVersion?>(original, settings.recentViewsVersion), recorded)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun blockedFirstHistoryWritePreservesVisitOrderWithoutBlockingSecondDetail() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val firstWriteStarted = CompletableDeferred<Unit>()
        val releaseFirstWrite = CompletableDeferred<Unit>()
        val started = mutableListOf<String>()
        val committed = mutableListOf<String>()
        val settings = object : SettingsRepository by FakeSettingsRepository() {
            override suspend fun recordRecentlyViewedModel(model: RecentlyViewedModel, version: RecentViewsVersion?) {
                started += model.modelId
                if (model.modelId == "org/first") {
                    firstWriteStarted.complete(Unit)
                    releaseFirstWrite.await()
                }
                committed += model.modelId
            }
        }
        val client = HttpClient(object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                val name = if (request.url.encodedPath.contains("org/first")) "first" else "second"
                when {
                    request.url.encodedPath.contains("/raw/") -> respond("# $name")
                    request.url.encodedPath.contains("/tree/") -> respondJson("""[{"type":"file","path":"$name.gguf","size":100}]""")
                    else -> respondJson("""{"id":"org/$name","sha":"${"a".repeat(40)}"}""")
                }
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher })
        try {
            val vm = viewModel(client, dispatcher, settingsRepository = settings)
            vm.loadDetail("org/first")
            firstWriteStarted.await()
            awaitDetailCompletion(vm)
            assertEquals(listOf("first.gguf"), vm.ggufFiles.value.map { it.path })
            vm.loadDetail("org/second")
            awaitDetailCompletion(vm)
            assertEquals(listOf("second.gguf"), vm.ggufFiles.value.map { it.path })
            assertEquals(listOf("org/first"), started)
            assertTrue(committed.isEmpty())
            releaseFirstWrite.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf("org/first", "org/second"), committed)
        } finally {
            releaseFirstWrite.complete(Unit)
            runCurrent()
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun blockedHistoryWriteDoesNotDelayModelFilesOrDetailCompletion() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val historyStarted = CompletableDeferred<RecentlyViewedModel>()
        val releaseHistory = CompletableDeferred<Unit>()
        val settings = object : SettingsRepository by FakeSettingsRepository() {
            override suspend fun recordRecentlyViewedModel(model: RecentlyViewedModel, version: RecentViewsVersion?) {
                historyStarted.complete(model)
                releaseHistory.await()
            }
        }
        val client = HttpClient(object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                when {
                    request.url.encodedPath.contains("/raw/") -> respond("# Model card")
                    request.url.encodedPath.contains("/tree/") -> respondJson("""[{"type":"file","path":"model.gguf","size":100}]""")
                    else -> respondJson("""{"id":"org/model","sha":"${"a".repeat(40)}"}""")
                }
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher })
        try {
            val viewModel = viewModel(client, dispatcher, settingsRepository = settings)
            viewModel.loadDetail("org/model")
            assertEquals("org/model", historyStarted.await().modelId)
            awaitDetailCompletion(viewModel)
            assertEquals(listOf("model.gguf"), viewModel.ggufFiles.value.map { it.path })
            assertFalse(releaseHistory.isCompleted)
        } finally {
            releaseHistory.complete(Unit)
            runCurrent()
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun retainedDetailsResumeAssessmentWhileBrowseIsPendingOrFails() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        var browseGate = CompletableDeferred<Unit>()
        var failBrowse = true
        var detailRequests = 0
        var browseRequests = 0
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                if (request.url.encodedPath.endsWith("/models-json")) {
                    browseRequests++
                    browseGate.await()
                    if (failBrowse) respond("offline", HttpStatusCode.InternalServerError)
                    else respondPage(pageResponse("org/browse"))
                } else {
                    detailRequests++
                    when {
                        request.url.encodedPath.contains("/raw/") -> respond("# Retained model card")
                        request.url.encodedPath.contains("/tree/") -> respondJson("[]")
                        else -> respondJson("""{"id":"org/model","modelId":"org/model","sha":"${"a".repeat(40)}"}""")
                    }
                }
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val viewModel = viewModel(client, dispatcher)
            viewModel.ensureDetail("org/model")
            awaitDetailCompletion(viewModel)
            val ready = viewModel.modelCardState.value
            assertEquals(3, detailRequests)
            for (failure in listOf(true, false)) {
                failBrowse = failure
                browseGate = CompletableDeferred()
                viewModel.loadModels()
                runCurrent()
                assertEquals(if (failure) 1 else 2, browseRequests)
                assertTrue(viewModel.recommendedModels.value.isEmpty())
                viewModel.ensureDetail("org/model")
                runCurrent()
                assertEquals(listOf("org/model"), viewModel.recommendedModels.value.map { it.repositoryId },
                    "Returning to retained details resumes assessment even with no live browse session")
                browseGate.complete(Unit)
                advanceUntilIdle()
                assertEquals(listOf("org/model"), viewModel.recommendedModels.value.map { it.repositoryId },
                    "A late browse response must not replace the active details assessment")
                viewModel.ensureDetail("org/model")
                awaitDetailCompletion(viewModel)
                assertSame(ready, viewModel.modelCardState.value)
                assertEquals(3, detailRequests)
            }
            viewModel.ensureDiscoverLoaded()
            advanceUntilIdle()
            assertEquals(listOf("org/browse"), viewModel.recommendedModels.value.map { it.repositoryId },
                "Returning to search resumes assessment of its cached rows")
        } finally {
            browseGate.complete(Unit)
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun screenEntryReusesPendingAndCompletedRequestsUntilExplicitRefresh() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val metadataGate = CompletableDeferred<Unit>()
        val cardGate = CompletableDeferred<Unit>()
        var metadataRequests = 0
        var fileRequests = 0
        var cardRequests = 0
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                when {
                    request.url.encodedPath.contains("/raw/") -> {
                        cardRequests++
                        cardGate.await()
                        respond("# Model card\n\nA retained publisher description.\n\n| Format | Size |\n| --- | --- |\n| GGUF | 1 GB |")
                    }
                    request.url.encodedPath.contains("/tree/") -> {
                        fileRequests++
                        respondJson("""[{"type":"file","path":"model-Q4_K_M.gguf","size":100}]""")
                    }
                    else -> {
                        metadataRequests++
                        metadataGate.await()
                        respondJson("""{"id":"org/model","modelId":"org/model","sha":"${"a".repeat(40)}"}""")
                    }
                }
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val viewModel = viewModel(client, dispatcher)
            viewModel.ensureDetail("org/model")
            runCurrent()
            repeat(3) { viewModel.ensureDetail("org/model") }
            runCurrent()
            assertEquals(1, metadataRequests, "Recreation must not replace an unfinished request")
            metadataGate.complete(Unit)
            awaitDetailCompletion(viewModel)
            assertFalse(viewModel.isDetailLoading.value)
            assertEquals(ModelCardUiState.Loading, viewModel.modelCardState.value)
            viewModel.ensureDetail("org/model")
            runCurrent()
            assertEquals(1, cardRequests, "An unfinished README survives screen re-entry too")
            cardGate.complete(Unit)
            advanceUntilIdle()
            val metadata = viewModel.modelDetail.value
            val files = viewModel.ggufFiles.value
            val ready = viewModel.modelCardState.value as ModelCardUiState.Ready
            assertTrue(ready.rendered is com.mikepenz.markdown.model.State.Success)
            backgroundScope.launch(dispatcher) { viewModel.installBundleState.collect {} }
            runCurrent()
            viewModel.selectVariant("model-Q4_K_M.gguf")
            repeat(3) { viewModel.ensureDetail("org/model") }
            advanceUntilIdle()
            assertSame(metadata, viewModel.modelDetail.value)
            assertSame(files, viewModel.ggufFiles.value)
            assertSame(ready, viewModel.modelCardState.value)
            assertSame(ready.rendered, (viewModel.modelCardState.value as ModelCardUiState.Ready).rendered)
            runCurrent()
            assertEquals("model-Q4_K_M.gguf", viewModel.installBundleState.value.selectedVariantPath)
            assertEquals(listOf(1, 1, 1), listOf(metadataRequests, fileRequests, cardRequests))

            viewModel.loadDetail("org/model")
            awaitDetailCompletion(viewModel)
            assertEquals(listOf(2, 2, 2), listOf(metadataRequests, fileRequests, cardRequests))
            assertNotSame(ready.rendered, (viewModel.modelCardState.value as ModelCardUiState.Ready).rendered,
                "Explicit refresh prepares the newly fetched document")
            viewModel.ensureDetail("org/model", ModelHubBrowseMode.DiffusionImage)
            awaitDetailCompletion(viewModel)
            assertEquals(listOf(3, 3, 3), listOf(metadataRequests, fileRequests, cardRequests),
                "A different browse mode starts its own details request")
        } finally {
            metadataGate.complete(Unit)
            cardGate.complete(Unit)
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun retainedDetailsRefreshRemovedInstallationWithoutRefetchingRemoteContent() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        var networkRequests = 0
        val client = retainedInstallationClient(dispatcher) { networkRequests++ }
        val artifact = requireNotNull(DownloadArtifactIdentity.create(
            "org/model", "a".repeat(40), "model-Q4_K_M.gguf", "sha256:${"b".repeat(64)}", 100L,
        ))
        try {
            for (withCompletedTask in listOf(false, true)) {
                var manifest: ArtifactManifest? = installedVariantManifest(artifact)
                var reads = 0
                val store = ObservingDownloadTaskStore().apply {
                    if (withCompletedTask) snapshots.value = listOf(durableSnapshot(
                        "completed", artifact, DownloadArtifactState.COMPLETED, DownloadBatchState.COMPLETED, 100L,
                    ))
                }
                val vm = viewModel(client, dispatcher,
                    downloadCoordinator = observingDownloadCoordinator(store),
                    readInstalledVariants = { reads++; manifest },
                )
                vm.ensureDetail("org/model")
                awaitDetailCompletion(vm)
                assertTrue(vm.ggufFiles.value.single().isDownloaded)
                val detail = vm.modelDetail.value
                val card = vm.modelCardState.value
                assertTrue(card is ModelCardUiState.Ready)
                val requestsBeforeReentry = networkRequests
                val readsBeforeReentry = reads

                vm.stopObservingDetail("org/other", ModelHubBrowseMode.LanguageModels)
                runCurrent()
                assertEquals(1, store.snapshots.subscriptionCount.value, "A departing route cannot stop its successor")
                vm.stopObservingDetail("org/model", ModelHubBrowseMode.LanguageModels)
                runCurrent()
                assertEquals(0, store.snapshots.subscriptionCount.value)
                manifest = null // Downloads removed the installed artifact while details was away.
                vm.ensureDetail("org/model")
                advanceUntilIdle()

                assertEquals(1, store.snapshots.subscriptionCount.value)
                assertFalse(vm.ggufFiles.value.single().isDownloaded)
                assertNull(vm.ggufFiles.value.single().durableControl,
                    "A historical completed task must not keep the download action disabled")
                assertEquals(readsBeforeReentry + 1, reads)
                assertEquals(requestsBeforeReentry, networkRequests)
                assertSame(detail, vm.modelDetail.value)
                assertSame(card, vm.modelCardState.value)

                if (withCompletedTask) {
                    // Reinstall preserves the immutable task ID; a second completion must refresh again.
                    store.snapshots.value = listOf(durableSnapshot(
                        "completed", artifact, DownloadArtifactState.QUEUED, DownloadBatchState.QUEUED, 0L,
                    ))
                    advanceUntilIdle()
                    manifest = installedVariantManifest(artifact)
                    store.snapshots.value = listOf(durableSnapshot(
                        "completed", artifact, DownloadArtifactState.COMPLETED, DownloadBatchState.COMPLETED, 100L,
                    ))
                    advanceUntilIdle()
                    assertTrue(vm.ggufFiles.value.single().isDownloaded)
                    assertEquals(DownloadArtifactState.COMPLETED, vm.ggufFiles.value.single().durableControl?.artifactState)
                    assertEquals(requestsBeforeReentry, networkRequests)
                }
            }
        } finally { client.close(); Dispatchers.resetMain() }
    }

    @Test
    fun reentryDuringHydrationRefreshesInstallationAfterTheInitialRead() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        var networkRequests = 0
        val client = retainedInstallationClient(dispatcher) { networkRequests++ }
        var reads = 0
        var pending: Continuation<ArtifactManifest?>? = null
        val artifact = requireNotNull(DownloadArtifactIdentity.create(
            "org/model", "a".repeat(40), "model-Q4_K_M.gguf", "sha256:${"b".repeat(64)}", 100L,
        ))
        try {
            val vm = viewModel(client, dispatcher, readInstalledVariants = {
                if (++reads == 1) suspendCoroutine { pending = it } else null
            })
            vm.ensureDetail("org/model")
            runCurrent()
            assertNotNull(pending)
            assertTrue(vm.isDetailLoading.value)
            val requestsBeforeReentry = networkRequests
            // A removal and return to the same route happen after the first read took its snapshot.
            vm.ensureDetail("org/model")
            runCurrent()
            pending.resume(installedVariantManifest(artifact))
            pending = null
            awaitDetailCompletion(vm)
            assertEquals(2, reads)
            assertFalse(vm.ggufFiles.value.single().isDownloaded)
            assertEquals(requestsBeforeReentry, networkRequests)
        } finally { pending?.resume(null); client.close(); Dispatchers.resetMain() }
    }

    @Test
    fun lateRetainedInstallationReadCannotOverwriteAnotherDetailRoute() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val client = retainedInstallationClient(dispatcher)
        var firstReads = 0
        var pending: Continuation<ArtifactManifest?>? = null
        val first = requireNotNull(DownloadArtifactIdentity.create(
            "org/first", "a".repeat(40), "model-Q4_K_M.gguf", "sha256:${"b".repeat(64)}", 100L,
        ))
        val second = requireNotNull(DownloadArtifactIdentity.create(
            "org/second", "a".repeat(40), "model-Q4_K_M.gguf", "sha256:${"b".repeat(64)}", 100L,
        ))
        try {
            val vm = viewModel(client, dispatcher, readInstalledVariants = { id ->
                if (id == "org/first" && ++firstReads == 2) suspendCoroutine { pending = it }
                else installedVariantManifest(if (id == "org/first") first else second)
            })
            vm.ensureDetail("org/first")
            awaitDetailCompletion(vm)
            vm.ensureDetail("org/first")
            runCurrent()
            assertNotNull(pending)
            vm.ensureDetail("org/second")
            awaitDetailCompletion(vm)
            assertTrue(vm.ggufFiles.value.single().isDownloaded)
            pending.resume(null)
            pending = null
            advanceUntilIdle()
            assertEquals("org/second", vm.modelDetail.value?.id)
            assertEquals(second, vm.ggufFiles.value.single().artifact)
            assertTrue(vm.ggufFiles.value.single().isDownloaded,
                "A non-cooperative read from the old route must not clear the new route's installation")
        } finally { pending?.resume(null); client.close(); Dispatchers.resetMain() }
    }

    @Test
    fun newerRemovalRefreshWinsOverPendingCompletionEvidence() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val client = retainedInstallationClient(dispatcher)
        var reads = 0
        var pending: Continuation<ArtifactManifest?>? = null
        val artifact = requireNotNull(DownloadArtifactIdentity.create(
            "org/model", "a".repeat(40), "model-Q4_K_M.gguf", "sha256:${"b".repeat(64)}", 100L,
        ))
        val store = ObservingDownloadTaskStore()
        try {
            val vm = viewModel(client, dispatcher,
                downloadCoordinator = observingDownloadCoordinator(store),
                readInstalledVariants = {
                    if (++reads == 2) suspendCoroutine { pending = it } else null
                },
            )
            vm.ensureDetail("org/model")
            awaitDetailCompletion(vm)
            store.snapshots.value = listOf(durableSnapshot(
                "completed", artifact, DownloadArtifactState.COMPLETED, DownloadBatchState.COMPLETED, 100L,
            ))
            runCurrent()
            assertNotNull(pending)
            // Removal has completed by the time the user re-enters, while the older completion
            // projection still holds a pre-removal snapshot.
            vm.ensureDetail("org/model")
            advanceUntilIdle()
            assertEquals(3, reads)
            assertFalse(vm.ggufFiles.value.single().isDownloaded)
            pending.resume(installedVariantManifest(artifact))
            pending = null
            advanceUntilIdle()
            assertFalse(vm.ggufFiles.value.single().isDownloaded)
            assertNull(vm.ggufFiles.value.single().durableControl)
        } finally { pending?.resume(null); client.close(); Dispatchers.resetMain() }
    }

    @Test
    fun screenReentryKeepsFailureUntilUserRetries() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        var requests = 0
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler {
                requests++
                respond("offline", HttpStatusCode.InternalServerError)
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val viewModel = viewModel(client, dispatcher)
            viewModel.ensureDetail("org/model")
            awaitDetailCompletion(viewModel)
            assertNotNull(viewModel.detailError.value)
            val afterFailure = requests
            viewModel.ensureDetail("org/model")
            awaitDetailCompletion(viewModel)
            assertEquals(afterFailure, requests)
            viewModel.loadDetail("org/model")
            awaitDetailCompletion(viewModel)
            assertTrue(requests > afterFailure)
        } finally { client.close(); Dispatchers.resetMain() }
    }

    @Test
    fun modelCardCanRetryWithoutReloadingModelFiles() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        var cardRequests = 0
        var fileRequests = 0
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                when {
                    request.url.encodedPath.contains("/raw/") -> {
                        cardRequests++
                        if (cardRequests == 1) respond("offline", HttpStatusCode.InternalServerError)
                        else respond("# Full model card\n\nPublisher content after retry.")
                    }
                    request.url.encodedPath.contains("/tree/") -> { fileRequests++; respondJson("[]") }
                    else -> respondJson("""{"id":"org/model","modelId":"org/model","sha":"${"a".repeat(40)}"}""")
                }
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val viewModel = viewModel(client, dispatcher)
            viewModel.loadDetail("org/model")
            awaitDetailCompletion(viewModel)
            assertTrue(viewModel.modelCardState.value is ModelCardUiState.Failed)
            val initialFileRequests = fileRequests
            viewModel.retryModelCard()
            advanceUntilIdle()
            assertTrue(viewModel.modelCardState.value is ModelCardUiState.Ready)
            assertEquals(2, cardRequests)
            assertEquals(initialFileRequests, fileRequests)
            assertNull(viewModel.detailError.value)
        } finally { client.close(); Dispatchers.resetMain() }
    }

    @Test
    fun optionalCardDoesNotBlockFilesOrLeakAcrossNavigation() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val revision = "a".repeat(40)
        val oldCard = kotlinx.coroutines.CompletableDeferred<Unit>()
        val excerpt = "A compact model for local text generation, with instruction following and multilingual conversations."
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                val model = if (request.url.encodedPath.contains("org/older")) "org/older" else "org/newer"
                when {
                    request.url.encodedPath.contains("/raw/") -> {
                        if (model == "org/older") {
                            oldCard.await()
                            respond("# Old model\n\n$excerpt")
                        } else respond("missing", HttpStatusCode.NotFound)
                    }
                    request.url.encodedPath.contains("/tree/") -> respondJson("[]")
                    else -> respondJson("""{"id":"$model","modelId":"$model","sha":"$revision"}""")
                }
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val viewModel = viewModel(client, dispatcher)
            viewModel.loadDetail("org/older")
            awaitDetailCompletion(viewModel)
            assertFalse(viewModel.isDetailLoading.value, "An unfinished model card must not hold the file list")
            assertNull((viewModel.modelCardState.value as? ModelCardUiState.Ready)?.document?.excerpt)
            viewModel.loadDetail("org/newer")
            awaitDetailCompletion(viewModel)
            oldCard.complete(Unit)
            advanceUntilIdle()
            assertEquals("org/newer", viewModel.modelDetail.value?.id)
            assertNull((viewModel.modelCardState.value as? ModelCardUiState.Ready)?.document?.excerpt)
            assertEquals(ModelCardUiState.Missing, viewModel.modelCardState.value)
            assertNull(viewModel.detailError.value, "A missing README is not a detail-page error")
            assertFalse(viewModel.isDetailLoading.value)
            viewModel.loadDetail("org/older")
            awaitDetailCompletion(viewModel)
            assertEquals(excerpt, (viewModel.modelCardState.value as? ModelCardUiState.Ready)?.document?.excerpt)
            assertTrue((viewModel.modelCardState.value as ModelCardUiState.Ready).document.markdown.startsWith("# Old model"))
            viewModel.loadDetail("org/newer")
            assertNull((viewModel.modelCardState.value as? ModelCardUiState.Ready)?.document?.excerpt, "Navigation clears previously displayed publisher text immediately")
            awaitDetailCompletion(viewModel)
        } finally {
            oldCard.complete(Unit)
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun delayedLocalFileLookupCannotOverwriteTheNewDetailsRoute() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val older = "org/older"
        val newer = "org/newer"
        val revision = "a".repeat(40)
        val objectId = "b".repeat(64)
        var oldLookup: Continuation<ArtifactManifest?>? = null
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                val model = if (request.url.encodedPath.contains(older)) older else newer
                if (request.url.encodedPath.contains("/tree/")) {
                    val path = "${model.substringAfter('/')}.gguf"
                    respondJson("""[{"path":"$path","type":"file","size":100,"lfs":{"oid":"$objectId","size":100}}]""")
                } else {
                    respondJson("""{"id":"$model","modelId":"$model","sha":"$revision","private":false}""")
                }
            }
        }) {
            override val dispatcher: CoroutineDispatcher = dispatcher
        }
        val client = HttpClient(engine)
        try {
            val viewModel = viewModel(client, dispatcher, readInstalledVariants = { modelId ->
                if (modelId == older) suspendCoroutine { oldLookup = it } else null
            })
            viewModel.loadDetail(older)
            runCurrent()
            assertNotNull(oldLookup)

            viewModel.loadDetail(newer)
            awaitDetailCompletion(viewModel)
            assertEquals(newer, viewModel.modelDetail.value?.id)
            assertEquals(listOf("newer.gguf"), viewModel.ggufFiles.value.map { it.path })

            requireNotNull(oldLookup).resume(null)
            oldLookup = null
            advanceUntilIdle()
            assertEquals(newer, viewModel.modelDetail.value?.id)
            assertEquals(listOf("newer.gguf"), viewModel.ggufFiles.value.map { it.path })
            assertFalse(viewModel.isDetailLoading.value)
        } finally {
            oldLookup?.resume(null)
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun assessedLanguageDownloadEnqueuesCompleteDescriptorEvidence() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repositoryId = "org/evidenced-language"
        val revision = "a".repeat(40)
        val path = "weights/model-Q4_K_M.gguf"
        val objectId = "b".repeat(64)
        val descriptorFile = modelFileIdentity(repositoryId, revision, path, objectId)
        val client = exactDetailClient(dispatcher, repositoryId, revision, path, objectId)
        val store = ObservingDownloadTaskStore()
        try {
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                storagePathProvider = FakeStoragePathProvider(availableStorageBytes = 4L * 1024 * 1024 * 1024),
                recommendationService = recommendationService(
                    dispatcher = dispatcher,
                    descriptorFiles = listOf(descriptorFile),
                    recommendationCategory = RecommendationCategory.NEEDS_INFORMATION,
                ),
                downloadCoordinator = observingDownloadCoordinator(store),
            )

            viewModel.loadDetail(repositoryId, ModelHubBrowseMode.LanguageModels)
            awaitDetailCompletion(viewModel)
            val file = viewModel.ggufFiles.value.single()
            val artifact = requireNotNull(file.artifact)
            viewModel.startDownload(repositoryId, path, metadata(artifact))
            advanceUntilIdle()

            assertTrue(
                store.createdRequests.isNotEmpty(),
                "error=${viewModel.downloadError.value} recommendation=${viewModel.recommendedModels.value}",
            )
            val decoded = PersistedModelEvidenceCodec().decode(store.createdRequests.single().evidence)
            assertEquals(InstalledEvidenceState.COMPLETE, decoded.state)
            assertEquals(viewModel.recommendedModels.value.single().selectedDescriptor, decoded.descriptor)
            assertEquals(listOf(descriptorFile), decoded.artifactIdentities)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun needsInformationLanguageDownloadStillEnqueuesEnrichmentEvidence() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repositoryId = "org/unknown-language"
        val revision = "a".repeat(40)
        val path = "weights/model-Q4_K_M.gguf"
        val objectId = "b".repeat(64)
        val client = exactDetailClient(dispatcher, repositoryId, revision, path, objectId)
        val store = ObservingDownloadTaskStore()
        try {
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                storagePathProvider = FakeStoragePathProvider(availableStorageBytes = 4L * 1024 * 1024 * 1024),
                recommendationService = recommendationService(
                    dispatcher = dispatcher,
                    variantSet = { id -> RepositoryVariantSet.NeedsInformation(id) },
                ),
                downloadCoordinator = observingDownloadCoordinator(store),
            )

            viewModel.loadDetail(repositoryId, ModelHubBrowseMode.LanguageModels)
            awaitDetailCompletion(viewModel)
            assertEquals(DescriptorState.NEEDS_INFORMATION, viewModel.recommendedModels.value.single().descriptorState)
            val artifact = requireNotNull(viewModel.ggufFiles.value.single().artifact)
            viewModel.startDownload(repositoryId, path, metadata(artifact))
            advanceUntilIdle()

            val decoded = PersistedModelEvidenceCodec().decode(store.createdRequests.single().evidence)
            assertEquals(InstalledEvidenceState.REQUIRES_ENRICHMENT, decoded.state)
            assertNull(decoded.descriptor)
            assertEquals(artifact.toModelFileIdentity(), decoded.artifactIdentities.single())
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun languageDescriptorWithAnExtraIdentityEnqueuesEnrichmentInsteadOfStaleEvidence() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repositoryId = "org/stale-language"
        val revision = "a".repeat(40)
        val path = "weights/model-Q4_K_M.gguf"
        val objectId = "b".repeat(64)
        val selected = modelFileIdentity(repositoryId, revision, path, objectId)
        val staleExtra = modelFileIdentity(
            repositoryId,
            revision,
            "weights/model-Q8_0.gguf",
            "c".repeat(64),
        )
        val client = exactDetailClient(dispatcher, repositoryId, revision, path, objectId)
        val store = ObservingDownloadTaskStore()
        try {
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                storagePathProvider = FakeStoragePathProvider(availableStorageBytes = 4L * 1024 * 1024 * 1024),
                recommendationService = recommendationService(
                    dispatcher = dispatcher,
                    descriptorFiles = listOf(selected, staleExtra),
                    recommendationCategory = RecommendationCategory.NEEDS_INFORMATION,
                ),
                downloadCoordinator = observingDownloadCoordinator(store),
            )

            viewModel.loadDetail(repositoryId, ModelHubBrowseMode.LanguageModels)
            awaitDetailCompletion(viewModel)
            val artifact = requireNotNull(viewModel.ggufFiles.value.single().artifact)
            viewModel.startDownload(repositoryId, path, metadata(artifact))
            advanceUntilIdle()

            val decoded = PersistedModelEvidenceCodec().decode(store.createdRequests.single().evidence)
            assertEquals(InstalledEvidenceState.REQUIRES_ENRICHMENT, decoded.state)
            assertNull(decoded.descriptor)
            assertEquals(artifact.toModelFileIdentity(), decoded.artifactIdentities.single())
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun selectVariantWithoutDescriptorEnqueuesExactArtifactWithEnrichmentEvidence() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repositoryId = "org/select-variant"
        val revision = "a".repeat(40)
        val path = "weights/model-Q4_K_M.gguf"
        val objectId = "b".repeat(64)
        val client = exactDetailClient(dispatcher, repositoryId, revision, path, objectId)
        val store = ObservingDownloadTaskStore()
        try {
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                recommendationService = recommendationService(
                    dispatcher = dispatcher,
                    variantSet = { id -> RepositoryVariantSet.SelectVariant(id) },
                ),
                downloadCoordinator = observingDownloadCoordinator(store),
            )

            viewModel.loadDetail(repositoryId, ModelHubBrowseMode.LanguageModels)
            awaitDetailCompletion(viewModel)
            assertEquals(DescriptorState.SELECT_VARIANT, viewModel.recommendedModels.value.single().descriptorState)
            assertNull(viewModel.recommendedModels.value.single().selectedDescriptor)
            val artifact = requireNotNull(viewModel.ggufFiles.value.single().artifact)
            viewModel.startDownload(repositoryId, path, metadata(artifact))
            advanceUntilIdle()

            val decoded = PersistedModelEvidenceCodec().decode(store.createdRequests.single().evidence)
            assertEquals(InstalledEvidenceState.REQUIRES_ENRICHMENT, decoded.state)
            assertNull(decoded.descriptor)
            assertEquals(artifact.toModelFileIdentity(), decoded.artifactIdentities.single())
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun descriptorMissingRequestedIdentityEnqueuesExactArtifactWithEnrichmentEvidence() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repositoryId = "org/missing-requested-identity"
        val revision = "a".repeat(40)
        val path = "weights/model-Q4_K_M.gguf"
        val objectId = "b".repeat(64)
        val staleDescriptorFile = modelFileIdentity(
            repositoryId,
            revision,
            "weights/model-Q8_0.gguf",
            "c".repeat(64),
        )
        val client = exactDetailClient(dispatcher, repositoryId, revision, path, objectId)
        val store = ObservingDownloadTaskStore()
        try {
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                storagePathProvider = FakeStoragePathProvider(availableStorageBytes = 4L * 1024 * 1024 * 1024),
                recommendationService = recommendationService(
                    dispatcher = dispatcher,
                    descriptorFiles = listOf(staleDescriptorFile),
                    recommendationCategory = RecommendationCategory.NEEDS_INFORMATION,
                ),
                downloadCoordinator = observingDownloadCoordinator(store),
            )

            viewModel.loadDetail(repositoryId, ModelHubBrowseMode.LanguageModels)
            awaitDetailCompletion(viewModel)
            val artifact = requireNotNull(viewModel.ggufFiles.value.single().artifact)
            viewModel.startDownload(repositoryId, path, metadata(artifact))
            advanceUntilIdle()

            val decoded = PersistedModelEvidenceCodec().decode(store.createdRequests.single().evidence)
            assertEquals(InstalledEvidenceState.REQUIRES_ENRICHMENT, decoded.state)
            assertNull(decoded.descriptor)
            assertEquals(artifact.toModelFileIdentity(), decoded.artifactIdentities.single())
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun descriptorRemoteIdentityMismatchEnqueuesExactArtifactWithEnrichmentEvidence() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repositoryId = "org/remote-id-mismatch"
        val revision = "a".repeat(40)
        val path = "weights/model-Q4_K_M.gguf"
        val exactObjectId = "b".repeat(64)
        val staleDescriptorFile = modelFileIdentity(repositoryId, revision, path, "c".repeat(64))
        val client = exactDetailClient(dispatcher, repositoryId, revision, path, exactObjectId)
        val store = ObservingDownloadTaskStore()
        try {
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                storagePathProvider = FakeStoragePathProvider(availableStorageBytes = 4L * 1024 * 1024 * 1024),
                recommendationService = recommendationService(
                    dispatcher = dispatcher,
                    descriptorFiles = listOf(staleDescriptorFile),
                    recommendationCategory = RecommendationCategory.NEEDS_INFORMATION,
                ),
                downloadCoordinator = observingDownloadCoordinator(store),
            )

            viewModel.loadDetail(repositoryId, ModelHubBrowseMode.LanguageModels)
            awaitDetailCompletion(viewModel)
            val artifact = requireNotNull(viewModel.ggufFiles.value.single().artifact)
            viewModel.startDownload(repositoryId, path, metadata(artifact))
            advanceUntilIdle()

            val decoded = PersistedModelEvidenceCodec().decode(store.createdRequests.single().evidence)
            assertEquals(InstalledEvidenceState.REQUIRES_ENRICHMENT, decoded.state)
            assertNull(decoded.descriptor)
            assertEquals(artifact.toModelFileIdentity(), decoded.artifactIdentities.single())
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun nonExactCurrentDetailArtifactIsRejectedBeforeInformationalFallback() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repositoryId = "org/reject-forged-artifact"
        val revision = "a".repeat(40)
        val path = "weights/model-Q4_K_M.gguf"
        val objectId = "b".repeat(64)
        val client = exactDetailClient(dispatcher, repositoryId, revision, path, objectId)
        val store = ObservingDownloadTaskStore()
        try {
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                recommendationService = recommendationService(
                    dispatcher = dispatcher,
                    variantSet = { id -> RepositoryVariantSet.SelectVariant(id) },
                ),
                downloadCoordinator = observingDownloadCoordinator(store),
            )

            viewModel.loadDetail(repositoryId, ModelHubBrowseMode.LanguageModels)
            awaitDetailCompletion(viewModel)
            val exact = requireNotNull(viewModel.ggufFiles.value.single().artifact)
            val forged = requireNotNull(
                DownloadArtifactIdentity.create(
                    repositoryId = exact.repositoryId,
                    immutableRevision = exact.immutableRevision,
                    relativePath = exact.relativePath,
                    remoteObjectId = "sha256:${"f".repeat(64)}",
                    expectedBytes = exact.expectedBytes,
                ),
            )
            viewModel.startDownload(repositoryId, path, metadata(forged))
            advanceUntilIdle()

            assertTrue(store.createdRequests.isEmpty())
            assertTrue(viewModel.downloadError.value != null)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun diffusionDownloadEnqueuesCompletePrimaryAndComponentEvidence() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repositoryId = "stabilityai/sdxl-turbo"
        val revision = "a".repeat(40)
        val primaryPath = "model.safetensors"
        val componentPath = "text_encoder_2/model.safetensors"
        val primaryObjectId = "b".repeat(64)
        val componentObjectId = "c".repeat(64)
        val primary = modelFileIdentity(repositoryId, revision, primaryPath, primaryObjectId)
        val component = modelFileIdentity(repositoryId, revision, componentPath, componentObjectId)
        val descriptor = DiffusionModelDescriptor(
            repositoryId = repositoryId,
            revision = revision,
            components = listOf(
                DiffusionComponentDescriptor(
                    file = primary,
                    role = null,
                    required = true,
                    isPrimary = true,
                    quantization = QuantizationEvidence.Known("F16"),
                ),
                DiffusionComponentDescriptor(
                    file = component,
                    role = com.debanshu777.caraml.core.download.diffusion.ComponentRole.CLIP_G,
                    required = true,
                    isPrimary = false,
                    quantization = QuantizationEvidence.Known("F16"),
                ),
            ),
            mode = DiffusionMode.IMAGE,
            family = "SDXL",
            architecture = null,
            width = 512,
            height = 512,
            quantizationDistribution = listOf("F16"),
            requiredComponentsPresent = true,
            requiredEngineFeatures = emptyList(),
            evidence = emptyList(),
        )
        val requestDispatcher = dispatcher
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                when {
                    request.url.encodedPath.contains("/tree/") -> respondJson(
                        """[{"path":"$primaryPath","type":"file","size":100,"lfs":{"oid":"$primaryObjectId","size":100}},{"path":"$componentPath","type":"file","size":100,"lfs":{"oid":"$componentObjectId","size":100}}]""",
                    )
                    request.url.encodedPath.endsWith("/$repositoryId") -> respondJson(
                        """{"id":"$repositoryId","modelId":"$repositoryId","sha":"$revision","private":false}""",
                    )
                    else -> error("Unexpected request ${request.url}")
                }
            }
        }) {
            override val dispatcher: CoroutineDispatcher = requestDispatcher
        }
        val client = HttpClient(engine)
        val store = ObservingDownloadTaskStore()
        try {
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                storagePathProvider = FakeStoragePathProvider(availableStorageBytes = 4L * 1024 * 1024 * 1024),
                recommendationService = recommendationService(
                    dispatcher = dispatcher,
                    descriptor = descriptor,
                    recommendationCategory = RecommendationCategory.NEEDS_INFORMATION,
                ),
                downloadCoordinator = observingDownloadCoordinator(store),
            )

            viewModel.loadDetail(repositoryId, ModelHubBrowseMode.DiffusionImage)
            awaitDetailCompletion(viewModel)
            val artifact = requireNotNull(viewModel.ggufFiles.value.single { it.path == primaryPath }.artifact)
            viewModel.startDownload(repositoryId, primaryPath, metadata(artifact))
            advanceUntilIdle()

            assertTrue(
                store.createdRequests.isNotEmpty(),
                "error=${viewModel.downloadError.value} recommendation=${viewModel.recommendedModels.value}",
            )
            val request = store.createdRequests.single()
            val decoded = PersistedModelEvidenceCodec().decode(request.evidence)
            assertEquals(setOf(primaryPath, componentPath), request.artifacts.map { it.metadata.artifact.relativePath }.toSet())
            assertEquals(InstalledEvidenceState.COMPLETE, decoded.state)
            assertEquals(descriptor, decoded.descriptor)
            assertEquals(setOf(primary, component), decoded.artifactIdentities.toSet())
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun freshDetailLoadAssessesExactFilesForDownloadAdmission() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repositoryId = "org/detail-download"
        val revision = "a".repeat(40)
        val path = "weights/model-Q4_K_M.gguf"
        val objectId = "b".repeat(64)
        val sizeBytes = 100L
        val descriptorFile = ModelFileIdentity(
            repositoryId = repositoryId,
            revision = revision,
            path = path,
            sizeBytes = sizeBytes,
            gitOid = null,
            lfsOid = objectId,
            xetHash = null,
            evidence = emptyList(),
        )
        val requestDispatcher = dispatcher
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                when {
                    request.url.encodedPath.contains("/tree/") -> respondJson(
                        """[{"path":"$path","type":"file","size":$sizeBytes,"lfs":{"oid":"$objectId","size":$sizeBytes}}]""",
                    )
                    request.url.encodedPath.endsWith("/$repositoryId") -> respondJson(
                        """{"id":"$repositoryId","modelId":"$repositoryId","sha":"$revision","private":false} """,
                    )
                    else -> error("Unexpected request ${request.url}")
                }
            }
        }) {
            override val dispatcher: CoroutineDispatcher = requestDispatcher
        }
        val client = HttpClient(engine)
        try {
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                recommendationService = recommendationService(
                    dispatcher = dispatcher,
                    descriptorFiles = listOf(descriptorFile),
                    recommendationStorageFit = FitBand.COMFORTABLE,
                ),
            )

            viewModel.loadDetail(repositoryId, ModelHubBrowseMode.LanguageModels)
            awaitDetailCompletion(viewModel)

            val recommendation = viewModel.recommendedModels.value.single()
            val descriptor = recommendation.selectedDescriptor as LlmModelDescriptor
            assertEquals(repositoryId, recommendation.repositoryId)
            assertEquals(listOf(descriptorFile), descriptor.files)
            assertEquals(path, viewModel.ggufFiles.value.single().artifact?.relativePath)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun durableProjectionUsesExactSelectedTaskAcrossMultipleBatches() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repositoryId = "org/multi-batch-diffusion"
        val revision = "a".repeat(40)
        val selectedPath = "unet/model-q4.safetensors"
        val otherPath = "unet/model-q8.safetensors"
        val selectedObjectId = "b".repeat(64)
        val otherObjectId = "c".repeat(64)
        val selectedArtifact = requireNotNull(
            DownloadArtifactIdentity.create(
                repositoryId = repositoryId,
                immutableRevision = revision,
                relativePath = selectedPath,
                remoteObjectId = "sha256:$selectedObjectId",
                expectedBytes = 100L,
            ),
        )
        val otherArtifact = requireNotNull(
            DownloadArtifactIdentity.create(
                repositoryId = repositoryId,
                immutableRevision = revision,
                relativePath = otherPath,
                remoteObjectId = "sha256:$otherObjectId",
                expectedBytes = 200L,
            ),
        )
        val selectedPaused = durableSnapshot(
            batchId = "selected-paused",
            artifact = selectedArtifact,
            artifactState = DownloadArtifactState.PAUSED,
            batchState = DownloadBatchState.PAUSED,
            bytesReceived = 40L,
        )
        val otherRunning = durableSnapshot(
            batchId = "other-running",
            artifact = otherArtifact,
            artifactState = DownloadArtifactState.RUNNING,
            batchState = DownloadBatchState.RUNNING,
            bytesReceived = 100L,
        )
        val requestDispatcher = dispatcher
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                when {
                    request.url.encodedPath.contains("/tree/") -> respondJson(
                        """[{"path":"$selectedPath","type":"file","size":100,"lfs":{"oid":"$selectedObjectId","size":100}},{"path":"$otherPath","type":"file","size":200,"lfs":{"oid":"$otherObjectId","size":200}}]""",
                    )
                    request.url.encodedPath.endsWith("/$repositoryId") -> respondJson(
                        """{"id":"$repositoryId","modelId":"$repositoryId","sha":"$revision","private":false}""",
                    )
                    else -> error("Unexpected request ${request.url}")
                }
            }
        }) {
            override val dispatcher: CoroutineDispatcher = requestDispatcher
        }
        val client = HttpClient(engine)
        val store = ObservingDownloadTaskStore().apply {
            snapshots.value = listOf(selectedPaused, otherRunning)
        }
        val scheduler = RecordingPlatformDownloadScheduler()
        try {
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                downloadCoordinator = observingDownloadCoordinator(store, scheduler),
            )
            backgroundScope.launch { viewModel.installBundleState.collect {} }
            viewModel.loadDetail(repositoryId, ModelHubBrowseMode.DiffusionImage)
            awaitDetailCompletion(viewModel)

            assertTrue(viewModel.isDownloading.value)
            assertEquals(otherArtifact, viewModel.activeDownloadArtifact.value)
            assertEquals(
                selectedArtifact,
                viewModel.ggufFiles.value.single { it.path == selectedPath }.artifact,
            )
            assertEquals(
                otherArtifact,
                viewModel.ggufFiles.value.single { it.path == otherPath }.artifact,
            )
            assertEquals(
                null,
                viewModel.ggufFiles.value.single { it.path == selectedPath }.progress,
            )
            assertEquals(
                50f,
                viewModel.ggufFiles.value.single { it.path == otherPath }.progress,
            )
            assertEquals(40L, viewModel.installBundleState.value.overallBytesReceived)
            assertEquals(100L, viewModel.installBundleState.value.overallBytesTotal)
            assertEquals(0.4f, viewModel.installBundleState.value.overallProgress)
            val selectedControl = assertNotNull(viewModel.installBundleState.value.durableControl)
            assertEquals(selectedPaused.batchId, selectedControl.batchId)
            assertEquals(selectedPaused.artifacts.single().artifactId, selectedControl.artifactId)

            viewModel.resumeDownload(selectedControl.batchId, selectedControl.artifactId)
            advanceUntilIdle()
            assertEquals(listOf(selectedPaused.batchId), scheduler.enqueuedBatchIds)

            val selectedRetryable = durableSnapshot(
                batchId = "selected-retryable",
                artifact = selectedArtifact,
                artifactState = DownloadArtifactState.FAILED_RETRYABLE,
                batchState = DownloadBatchState.FAILED_RETRYABLE,
                bytesReceived = 40L,
            )
            store.snapshots.value = listOf(otherRunning, selectedRetryable)
            advanceUntilIdle()

            assertTrue(viewModel.isDownloading.value)
            assertEquals(otherArtifact, viewModel.activeDownloadArtifact.value)
            assertEquals(40L, viewModel.installBundleState.value.overallBytesReceived)
            assertEquals(100L, viewModel.installBundleState.value.overallBytesTotal)
            assertEquals(0.4f, viewModel.installBundleState.value.overallProgress)
            assertEquals(
                "Download paused after a problem. Retry when ready.",
                viewModel.downloadError.value,
            )
            val retryControl = assertNotNull(viewModel.installBundleState.value.durableControl)
            viewModel.retryDownload(retryControl.batchId, retryControl.artifactId)
            advanceUntilIdle()
            assertEquals(listOf(selectedPaused.batchId, selectedRetryable.batchId), scheduler.enqueuedBatchIds)

            viewModel.selectVariant(otherPath)
            advanceUntilIdle()

            assertEquals(100L, viewModel.installBundleState.value.overallBytesReceived)
            assertEquals(200L, viewModel.installBundleState.value.overallBytesTotal)
            assertEquals(0.5f, viewModel.installBundleState.value.overallProgress)
            assertEquals(null, viewModel.downloadError.value)
            val otherControl = assertNotNull(viewModel.installBundleState.value.durableControl)
            viewModel.pauseDownload(otherControl.batchId, otherControl.artifactId)
            advanceUntilIdle()
            assertEquals(listOf(otherRunning.batchId), scheduler.pausedBatchIds)

            viewModel.selectVariant(selectedPath)
            advanceUntilIdle()

            assertEquals(40L, viewModel.installBundleState.value.overallBytesReceived)
            assertEquals(100L, viewModel.installBundleState.value.overallBytesTotal)
            assertEquals(
                "Download paused after a problem. Retry when ready.",
                viewModel.downloadError.value,
            )

            store.snapshots.value = listOf(selectedRetryable)
            advanceUntilIdle()
            val commandCounts = scheduler.commandCounts()
            viewModel.pauseDownload(otherControl.batchId, otherControl.artifactId)
            viewModel.resumeDownload(otherControl.batchId, otherControl.artifactId)
            viewModel.cancelDownload(otherControl.batchId, otherControl.artifactId)
            viewModel.retryDownload(otherControl.batchId, otherControl.artifactId)
            advanceUntilIdle()
            assertEquals(commandCounts, scheduler.commandCounts())

            val currentControl = assertNotNull(viewModel.installBundleState.value.durableControl)
            viewModel.cancelDownload(currentControl.batchId, currentControl.artifactId)
            advanceUntilIdle()
            assertEquals(listOf(selectedRetryable.batchId), scheduler.cancelledBatchIds)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun durableCompletionRefreshesRepositoryStateOutsideSelectedBatch() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repositoryId = "org/multi-batch-completion"
        val revision = "d".repeat(40)
        val selectedPath = "weights/model-q4.gguf"
        val completedPath = "weights/model-q8.gguf"
        val selectedObjectId = "e".repeat(64)
        val completedObjectId = "f".repeat(64)
        val requestDispatcher = dispatcher
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                when {
                    request.url.encodedPath.contains("/tree/") -> respondJson(
                        """[{"path":"$selectedPath","type":"file","size":100,"lfs":{"oid":"$selectedObjectId","size":100}},{"path":"$completedPath","type":"file","size":200,"lfs":{"oid":"$completedObjectId","size":200}}]""",
                    )
                    request.url.encodedPath.endsWith("/$repositoryId") -> respondJson(
                        """{"id":"$repositoryId","modelId":"$repositoryId","sha":"$revision","private":false}""",
                    )
                    else -> error("Unexpected request ${request.url}")
                }
            }
        }) {
            override val dispatcher: CoroutineDispatcher = requestDispatcher
        }
        val client = HttpClient(engine)
        val store = ObservingDownloadTaskStore()
        var manifestReads = 0
        try {
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                downloadCoordinator = observingDownloadCoordinator(store),
                readInstalledVariants = {
                    manifestReads++
                    null
                },
            )
            viewModel.loadDetail(repositoryId, ModelHubBrowseMode.LanguageModels)
            awaitDetailCompletion(viewModel)
            viewModel.selectVariant(selectedPath)
            advanceUntilIdle()
            val initialQueries = manifestReads
            val selectedArtifact = requireNotNull(
                viewModel.ggufFiles.value.single { it.path == selectedPath }.artifact,
            )
            val completedArtifact = requireNotNull(
                viewModel.ggufFiles.value.single { it.path == completedPath }.artifact,
            )

            store.snapshots.value = listOf(
                durableSnapshot(
                    batchId = "selected-paused",
                    artifact = selectedArtifact,
                    artifactState = DownloadArtifactState.PAUSED,
                    batchState = DownloadBatchState.PAUSED,
                    bytesReceived = 40L,
                ),
                durableSnapshot(
                    batchId = "other-completed",
                    artifact = completedArtifact,
                    artifactState = DownloadArtifactState.COMPLETED,
                    batchState = DownloadBatchState.COMPLETED,
                    bytesReceived = completedArtifact.expectedBytes,
                ),
            )
            advanceUntilIdle()

            assertEquals(initialQueries + 1, manifestReads)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun restoredCompletedDiffusionBatchRefreshesAfterDetailHydration() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repositoryId = "org/restored-diffusion"
        val revision = "1".repeat(40)
        val path = "checkpoint.safetensors"
        val bytes = "verified diffusion checkpoint".encodeToByteArray()
        val objectId = bytes.sha256()
        val artifact = requireNotNull(
            DownloadArtifactIdentity.create(
                repositoryId = repositoryId,
                immutableRevision = revision,
                relativePath = path,
                remoteObjectId = "sha256:$objectId",
                expectedBytes = bytes.size.toLong(),
            ),
        )
        val requestDispatcher = dispatcher
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                when {
                    request.url.encodedPath.contains("/tree/") -> respondJson(
                        """[{"path":"$path","type":"file","size":${bytes.size},"lfs":{"oid":"$objectId","size":${bytes.size}}}]""",
                    )
                    request.url.encodedPath.endsWith("/$repositoryId") -> respondJson(
                        """{"id":"$repositoryId","modelId":"$repositoryId","sha":"$revision","private":false}""",
                    )
                    else -> error("Unexpected request ${request.url}")
                }
            }
        }) {
            override val dispatcher: CoroutineDispatcher = requestDispatcher
        }
        val client = HttpClient(engine)
        val trusted = Files.createTempDirectory("caraml-restored-complete-").toRealPath().toFile()
        val storage = FakeStoragePathProvider(trusted, realFileAccess = true)
        val store = ObservingDownloadTaskStore().apply {
            snapshots.value = listOf(
                durableSnapshot(
                    batchId = "restored-completed",
                    artifact = artifact,
                    artifactState = DownloadArtifactState.COMPLETED,
                    batchState = DownloadBatchState.COMPLETED,
                    bytesReceived = artifact.expectedBytes,
                ),
            )
        }
        try {
            writeVerifiedBundle(
                storage = storage,
                repositoryId = repositoryId,
                revision = revision,
                files = listOf(Triple(path, "model", bytes)),
            )
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                storagePathProvider = storage,
                downloadManager = DownloadManager(storage),
                downloadCoordinator = observingDownloadCoordinator(store),
            )
            backgroundScope.launch { viewModel.installBundleState.collect {} }

            viewModel.loadDetail(repositoryId, ModelHubBrowseMode.DiffusionImage)
            awaitDetailCompletion(viewModel)

            assertTrue(viewModel.ggufFiles.value.single().isDownloaded)
            assertTrue(viewModel.installBundleState.value.isReady)
        } finally {
            client.close()
            trusted.deleteRecursively()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun completedDiffusionTaskWithoutCommittedManifestStaysNotDownloadedAfterRefresh() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repositoryId = "org/unpublished-diffusion"
        val revision = "2".repeat(40)
        val path = "checkpoint.safetensors"
        val bytes = "not committed".encodeToByteArray()
        val objectId = bytes.sha256()
        val artifact = requireNotNull(
            DownloadArtifactIdentity.create(
                repositoryId = repositoryId,
                immutableRevision = revision,
                relativePath = path,
                remoteObjectId = "sha256:$objectId",
                expectedBytes = bytes.size.toLong(),
            ),
        )
        val requestDispatcher = dispatcher
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                when {
                    request.url.encodedPath.contains("/tree/") -> respondJson(
                        """[{"path":"$path","type":"file","size":${bytes.size},"lfs":{"oid":"$objectId","size":${bytes.size}}}]""",
                    )
                    request.url.encodedPath.endsWith("/$repositoryId") -> respondJson(
                        """{"id":"$repositoryId","modelId":"$repositoryId","sha":"$revision","private":false}""",
                    )
                    else -> error("Unexpected request ${request.url}")
                }
            }
        }) {
            override val dispatcher: CoroutineDispatcher = requestDispatcher
        }
        val client = HttpClient(engine)
        val trusted = Files.createTempDirectory("caraml-unpublished-complete-").toRealPath().toFile()
        val storage = FakeStoragePathProvider(trusted, realFileAccess = true)
        val store = ObservingDownloadTaskStore().apply {
            snapshots.value = listOf(
                durableSnapshot(
                    batchId = "completed-without-manifest",
                    artifact = artifact,
                    artifactState = DownloadArtifactState.COMPLETED,
                    batchState = DownloadBatchState.COMPLETED,
                    bytesReceived = artifact.expectedBytes,
                ),
            )
        }
        try {
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                storagePathProvider = storage,
                downloadManager = DownloadManager(storage),
                downloadCoordinator = observingDownloadCoordinator(store),
            )
            backgroundScope.launch { viewModel.installBundleState.collect {} }

            viewModel.loadDetail(repositoryId, ModelHubBrowseMode.DiffusionImage)
            awaitDetailCompletion(viewModel)

            assertFalse(viewModel.ggufFiles.value.single().isDownloaded)
            assertFalse(viewModel.installBundleState.value.isReady)
        } finally {
            client.close()
            trusted.deleteRecursively()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun needsInformationAllowsDownloadOnlyForAnExactCurrentDetailArtifact() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repositoryId = "org/detail-needs-information"
        val revision = "a".repeat(40)
        val path = "weights/model-Q4_K_M.gguf"
        val body = "exact model bytes".encodeToByteArray()
        val objectId = body.sha256()
        val requestDispatcher = dispatcher
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                when {
                    request.url.encodedPath.contains("/tree/") -> respondJson(
                        """[{"path":"$path","type":"file","size":${body.size},"lfs":{"oid":"$objectId","size":${body.size}}}]""",
                    )
                    request.url.encodedPath.endsWith("/$repositoryId") -> respondJson(
                        """{"id":"$repositoryId","modelId":"$repositoryId","sha":"$revision","private":false}""",
                    )
                    else -> error("Unexpected request ${request.url}")
                }
            }
        }) {
            override val dispatcher: CoroutineDispatcher = requestDispatcher
        }
        val client = HttpClient(engine)
        val store = ObservingDownloadTaskStore()
        try {
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                recommendationService = recommendationService(
                    dispatcher = dispatcher,
                    variantSet = { id -> RepositoryVariantSet.NeedsInformation(id) },
                ),
                downloadCoordinator = observingDownloadCoordinator(store),
            )

            viewModel.loadDetail(repositoryId, ModelHubBrowseMode.LanguageModels)
            awaitDetailCompletion(viewModel)

            val file = viewModel.ggufFiles.value.single()
            val artifact = requireNotNull(file.artifact)
            assertEquals(DescriptorState.NEEDS_INFORMATION, viewModel.recommendedModels.value.single().descriptorState)

            val forgedArtifact = requireNotNull(
                DownloadArtifactIdentity.create(
                    repositoryId = repositoryId,
                    immutableRevision = revision,
                    relativePath = path,
                    remoteObjectId = "sha256:${"f".repeat(64)}",
                    expectedBytes = body.size.toLong(),
                ),
            )
            viewModel.startDownload(
                repositoryId,
                path,
                DownloadMetadataDTO(
                    artifact = forgedArtifact,
                    logicalRole = "model",
                    sizeBytes = forgedArtifact.expectedBytes,
                    author = null,
                    libraryName = null,
                    pipelineTag = null,
                ),
            )
            advanceUntilIdle()

            assertFalse(viewModel.isDownloading.value)
            assertTrue(viewModel.downloadError.value != null)

            viewModel.startDownload(
                repositoryId,
                path,
                DownloadMetadataDTO(
                    artifact = artifact,
                    logicalRole = "model",
                    sizeBytes = artifact.expectedBytes,
                    author = null,
                    libraryName = null,
                    pipelineTag = null,
                ),
            )
            advanceUntilIdle()

            assertTrue(
                viewModel.isDownloading.value,
                "A validated detail artifact should download while recommendation info is incomplete: ${viewModel.downloadError.value}",
            )
            val request = store.createdRequests.single()
            assertEquals(artifact, request.artifacts.single().metadata.artifact)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun confirmedLanguageDownloadEnqueuesExactDurableRequest() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val repositoryId = "org/download-state"
        val path = "weights/model-00001-of-00002.gguf"
        val revision = "a".repeat(40)
        val objectId = "b".repeat(40)
        val expectedBytes = 100L
        val descriptorFile = ModelFileIdentity(
            repositoryId = repositoryId,
            revision = revision,
            path = path,
            sizeBytes = expectedBytes,
            gitOid = objectId,
            lfsOid = null,
            xetHash = null,
            evidence = emptyList(),
        )
        val artifact = requireNotNull(
            DownloadArtifactIdentity.create(
                repositoryId = repositoryId,
                immutableRevision = revision,
                relativePath = path,
                remoteObjectId = objectId,
                expectedBytes = expectedBytes,
            ),
        )
        val metadata = DownloadMetadataDTO(
            artifact = artifact,
            logicalRole = "model",
            sizeBytes = artifact.expectedBytes,
            author = null,
            libraryName = null,
            pipelineTag = null,
        )
        val requestDispatcher = dispatcher
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                when {
                    request.url.encodedPath.contains("/tree/") -> respondJson(
                        """[{"path":"$path","type":"file","size":100,"oid":"$objectId"}]""",
                    )
                    request.url.encodedPath.endsWith("/$repositoryId") -> respondJson(
                        """{"id":"$repositoryId","modelId":"$repositoryId","sha":"$revision","private":false}""",
                    )
                    else -> error("Unexpected request ${request.url}")
                }
            }
        }) {
            override val dispatcher: CoroutineDispatcher = requestDispatcher
        }
        val client = HttpClient(engine)
        val store = ObservingDownloadTaskStore()
        try {
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                storagePathProvider = FakeStoragePathProvider(
                    availableStorageBytes = 1024L * 1024 * 1024,
                ),
                recommendationService = recommendationService(
                    dispatcher = dispatcher,
                    descriptorFiles = listOf(descriptorFile),
                    recommendationCategory = RecommendationCategory.NOT_SUITABLE,
                    recommendationStorageFit = FitBand.COMFORTABLE,
                ),
                downloadCoordinator = observingDownloadCoordinator(store),
            )
            viewModel.loadDetail(repositoryId, ModelHubBrowseMode.LanguageModels)
            awaitDetailCompletion(viewModel)

            viewModel.startDownload(repositoryId, path, metadata)
            advanceUntilIdle()

            assertTrue(
                viewModel.showDownloadForLaterConfirmation.value,
                "recommendations=${viewModel.recommendedModels.value}, error=${viewModel.downloadError.value}",
            )
            assertFalse(viewModel.isDownloading.value)
            assertEquals(null, viewModel.activeDownloadArtifact.value)

            viewModel.confirmDownloadForLater()
            advanceUntilIdle()

            assertTrue(viewModel.isDownloading.value)
            assertEquals(null, viewModel.activeDownloadArtifact.value)
            assertFalse(viewModel.showDownloadForLaterConfirmation.value)
            val request = store.createdRequests.single()
            assertTrue(request.downloadForLaterConfirmed)
            assertEquals(artifact, request.artifacts.single().metadata.artifact)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun detailsCanRetryAFailedFileTreeRequest() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val revision = "a".repeat(40)
        var failTree = true
        val requestDispatcher = dispatcher
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                when {
                    request.url.encodedPath.endsWith("/tree/$revision") -> {
                        if (failTree) respond("unavailable", HttpStatusCode.InternalServerError)
                        else respondJson("[]")
                    }
                    request.url.encodedPath.endsWith("/owner/model") ->
                        respondJson("""{"id":"owner/model","modelId":"owner/model","sha":"$revision"}""")
                    else -> error("Unexpected request ${request.url}")
                }
            }
        }) {
            override val dispatcher: CoroutineDispatcher = requestDispatcher
        }
        val client = HttpClient(engine)
        try {
            val viewModel = viewModel(client, dispatcher)
            viewModel.loadDetail("owner/model")
            awaitDetailCompletion(viewModel)
            assertEquals("Could not load the model files. Please try again.", viewModel.detailError.value)

            failTree = false
            viewModel.loadDetail("owner/model")
            awaitDetailCompletion(viewModel)
            assertEquals(null, viewModel.detailError.value)
            assertTrue(viewModel.ggufFiles.value.isEmpty())
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun diffusionDetailIgnoresStaleRoomBundleSentinelWithoutValidatedManifestEvidence() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val revision = "a".repeat(40)
        val requestDispatcher = dispatcher
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                when {
                    request.url.encodedPath.endsWith("/tree/$revision") -> respondJson(
                        """[{"path":"model.fp16.safetensors","type":"file","size":4,"lfs":{"oid":"${"b".repeat(64)}","size":4}},{"path":"model.safetensors","type":"file","size":4,"lfs":{"oid":"${"c".repeat(64)}","size":4}}]""",
                    )
                    request.url.encodedPath.endsWith("/segmind/tiny-sd") -> respondJson(
                        """{"id":"segmind/tiny-sd","modelId":"segmind/tiny-sd","sha":"$revision","private":false}""",
                    )
                    else -> error("Unexpected request ${request.url}")
                }
            }
        }) {
            override val dispatcher: CoroutineDispatcher = requestDispatcher
        }
        val client = HttpClient(engine)
        try {
            val viewModel = viewModel(
                client,
                dispatcher,
                localModelDao = FakeLocalModelDao(mainModels = listOf(LocalModelEntity(
                    modelId = "segmind/tiny-sd",
                    filename = "__diffusers_bundle__",
                    localPath = "/models/segmind/tiny-sd",
                    sizeBytes = 4L,
                    downloadedAt = 0L,
                    author = null,
                    libraryName = null,
                    pipelineTag = "text-to-image",
                    modelType = ModelType.IMAGE,
                    componentStatus = LocalModelEntity.STATUS_READY,
                ))),
            )

            viewModel.loadDetail("segmind/tiny-sd", ModelHubBrowseMode.DiffusionImage)
            awaitDetailCompletion(viewModel)

            assertTrue(
                viewModel.ggufFiles.value.isNotEmpty(),
                "detail=${viewModel.modelDetail.value?.modelId} error=${viewModel.detailError.value}",
            )
            assertTrue(viewModel.ggufFiles.value.none { it.isDownloaded })
            assertFalse(viewModel.installBundleState.value.isReady)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun diffusionDetailRequiresValidatedAggregateAndEveryExactComponent() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val revision = "a".repeat(40)
        val primaryPath = "model.safetensors"
        val componentPath = "text_encoder_2/model.safetensors"
        val primaryBytes = "main".encodeToByteArray()
        val componentBytes = "clip".encodeToByteArray()
        val primarySha = primaryBytes.sha256()
        val componentSha = componentBytes.sha256()
        val requestDispatcher = dispatcher
        var detailRequests = 0
        var treeRequests = 0
        var networkRequests = 0
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                networkRequests++
                when {
                    request.url.encodedPath.contains("/raw/") -> respond("# Retained diffusion card")
                    request.url.encodedPath.contains("/tree/") -> {
                        treeRequests += 1
                        respondJson(
                            """[{"path":"$componentPath","type":"file","size":4,"lfs":{"oid":"$componentSha","size":4}},{"path":"$primaryPath","type":"file","size":4,"lfs":{"oid":"$primarySha","size":4}}]""",
                        )
                    }
                    request.url.encodedPath.endsWith("/stabilityai/sdxl-turbo") -> {
                        detailRequests += 1
                        respondJson(
                            """{"id":"stabilityai/sdxl-turbo","modelId":"stabilityai/sdxl-turbo","sha":"$revision","private":false}""",
                        )
                    }
                    else -> error("Unexpected request")
                }
            }
        }) {
            override val dispatcher: CoroutineDispatcher = requestDispatcher
        }
        val client = HttpClient(engine)
        val trusted = Files.createTempDirectory("caraml-vm-manifest-").toRealPath().toFile()
        val storage = FakeStoragePathProvider(trusted, realFileAccess = true)
        try {
            val corruptBundleId = writeVerifiedBundle(
                storage = storage,
                repositoryId = "stabilityai/sdxl-turbo",
                revision = revision,
                files = listOf(
                    Triple(primaryPath, "model", primaryBytes),
                    Triple(componentPath, "clip_g", componentBytes),
                ),
            )
            val installed = viewModel(client, dispatcher, storagePathProvider = storage)
            backgroundScope.launch { installed.installBundleState.collect {} }
            installed.loadDetail("stabilityai/sdxl-turbo", ModelHubBrowseMode.DiffusionImage)
            awaitDetailCompletion(installed)

            assertTrue(
                installed.installBundleState.value.isReady,
                "files=${installed.ggufFiles.value} components=${installed.setupComponents.value}",
            )
            assertTrue(installed.ggufFiles.value.single { it.path == primaryPath }.isDownloaded)
            assertTrue(installed.setupComponents.value.single { it.filePath == componentPath }.isDownloaded)
            assertEquals(1, detailRequests) // Tree uses the already-resolved immutable revision.
            assertEquals(1, treeRequests)

            File(
                storage.getModelsStorageDirectory("stabilityai/sdxl-turbo"),
                ArtifactBundleManifestStore.MANIFEST_FILE_NAME,
            ).delete()
            val interrupted = viewModel(client, dispatcher, storagePathProvider = storage)
            backgroundScope.launch { interrupted.installBundleState.collect {} }
            interrupted.loadDetail("stabilityai/sdxl-turbo", ModelHubBrowseMode.DiffusionImage)
            awaitDetailCompletion(interrupted)
            assertFalse(interrupted.installBundleState.value.isReady)
            assertTrue(interrupted.ggufFiles.value.single { it.path == primaryPath }.isDownloaded)
            assertTrue(interrupted.setupComponents.value.single { it.filePath == componentPath }.isDownloaded)
            assertEquals(2, detailRequests, "restart must not refetch metadata for a valid component")
            assertEquals(2, treeRequests, "restart must not refetch the valid component tree")

            writeVerifiedBundle(
                storage = storage,
                repositoryId = "stabilityai/sdxl-turbo",
                revision = revision,
                files = listOf(
                    Triple(primaryPath, "model", primaryBytes),
                    Triple(componentPath, "clip_g", componentBytes),
                ),
            )
            val corruptComponentIdentity = requireNotNull(
                DownloadArtifactIdentity.create(
                    repositoryId = "stabilityai/sdxl-turbo",
                    immutableRevision = revision,
                    relativePath = componentPath,
                    remoteObjectId = "sha256:$componentSha",
                    expectedBytes = componentBytes.size.toLong(),
                ),
            )
            File(
                storage.getModelsStorageDirectory("stabilityai/sdxl-turbo"),
                immutableArtifactStorageLocation(corruptComponentIdentity, corruptBundleId).localRelativePath,
            )
                .writeBytes("evil".encodeToByteArray())
            val corrupted = viewModel(client, dispatcher, storagePathProvider = storage)
            backgroundScope.launch { corrupted.installBundleState.collect {} }
            corrupted.loadDetail("stabilityai/sdxl-turbo", ModelHubBrowseMode.DiffusionImage)
            awaitDetailCompletion(corrupted)

            assertFalse(corrupted.installBundleState.value.isReady)
            assertTrue(corrupted.ggufFiles.value.none { it.isDownloaded })
            assertTrue(corrupted.setupComponents.value.none { it.isDownloaded })
            assertEquals(4, detailRequests, "corrupt component metadata must be refreshed")
            assertEquals(4, treeRequests, "corrupt component metadata must be refreshed")

            // Re-enter the original retained screen after Downloads removes its files/manifests.
            val retainedDetail = installed.modelDetail.value
            val retainedCard = installed.modelCardState.value
            val retainedSelection = installed.installBundleState.value.selectedVariantPath
            val requestsBeforeReentry = networkRequests
            assertTrue(File(storage.getModelsStorageDirectory("stabilityai/sdxl-turbo")).deleteRecursively())
            installed.ensureDetail("stabilityai/sdxl-turbo", ModelHubBrowseMode.DiffusionImage)
            withContext(Dispatchers.Default) {
                withTimeout(5_000) { installed.ggufFiles.first { files -> files.none { it.isDownloaded } } }
            }
            advanceUntilIdle()
            assertFalse(installed.installBundleState.value.isReady)
            assertTrue(installed.ggufFiles.value.none { it.isDownloaded })
            assertTrue(installed.setupComponents.value.none { it.isDownloaded })
            assertEquals(retainedSelection, installed.installBundleState.value.selectedVariantPath)
            assertEquals(requestsBeforeReentry, networkRequests)
            assertSame(retainedDetail, installed.modelDetail.value)
            assertSame(retainedCard, installed.modelCardState.value)
        } finally {
            client.close()
            trusted.deleteRecursively()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun readinessReconciliationDemotesAStaleReadyRoomRowWithoutAggregateEvidence() = runTest {
        val trusted = Files.createTempDirectory("caraml-ready-reconcile-").toRealPath().toFile()
        val storage = FakeStoragePathProvider(trusted, realFileAccess = true)
        val model = LocalModelEntity(
            modelId = "segmind/tiny-sd",
            filename = "__diffusers_bundle__",
            localPath = storage.getModelsStorageDirectory("segmind/tiny-sd"),
            sizeBytes = Long.MAX_VALUE,
            downloadedAt = 0L,
            author = null,
            libraryName = null,
            pipelineTag = "text-to-image",
            modelType = "image",
            componentStatus = LocalModelEntity.STATUS_READY,
        )
        val dao = FakeLocalModelDao(mainModels = listOf(model))
        try {
            ModelReadinessReconciler(LocalModelRepository(dao), DownloadManager(storage)).reconcile()

            assertEquals(LocalModelEntity.STATUS_PARTIAL, dao.updatedStatuses[model.modelId])
        } finally {
            trusted.deleteRecursively()
        }
    }

    @Test
    fun unknownDiffusionSetupWithoutAggregateIsPartial() = runTest {
        val trusted = Files.createTempDirectory("caraml-unknown-ready-missing-").toRealPath().toFile()
        val storage = FakeStoragePathProvider(trusted, realFileAccess = true)
        val model = unknownDiffusionModel(storage, ModelType.IMAGE)
        val dao = FakeLocalModelDao(mainModels = listOf(model))
        try {
            ModelReadinessReconciler(LocalModelRepository(dao), DownloadManager(storage)).reconcile()

            assertEquals(LocalModelEntity.STATUS_PARTIAL, dao.updatedStatuses[model.modelId])
        } finally {
            trusted.deleteRecursively()
        }
    }

    @Test
    fun unknownDiffusionSetupWithCorruptAggregateIsPartial() = runTest {
        val trusted = Files.createTempDirectory("caraml-unknown-ready-corrupt-").toRealPath().toFile()
        val storage = FakeStoragePathProvider(trusted, realFileAccess = true)
        val model = unknownDiffusionModel(storage, ModelType.VIDEO)
        val bytes = "valid".encodeToByteArray()
        try {
            val bundleId = writeVerifiedBundle(
                storage = storage,
                repositoryId = model.modelId,
                revision = "a".repeat(40),
                files = listOf(Triple("checkpoint.safetensors", "model", bytes)),
            )
            val identity = requireNotNull(
                DownloadArtifactIdentity.create(
                    repositoryId = model.modelId,
                    immutableRevision = "a".repeat(40),
                    relativePath = "checkpoint.safetensors",
                    remoteObjectId = "sha256:${bytes.sha256()}",
                    expectedBytes = bytes.size.toLong(),
                ),
            )
            File(
                storage.getModelsStorageDirectory(model.modelId),
                immutableArtifactStorageLocation(identity, bundleId).localRelativePath,
            )
                .writeBytes("evil!".encodeToByteArray())
            val dao = FakeLocalModelDao(mainModels = listOf(model))

            ModelReadinessReconciler(LocalModelRepository(dao), DownloadManager(storage)).reconcile()

            assertEquals(LocalModelEntity.STATUS_PARTIAL, dao.updatedStatuses[model.modelId])
        } finally {
            trusted.deleteRecursively()
        }
    }

    @Test
    fun unknownDiffusionSetupWithOneValidatedOwnerPrimaryIsReady() = runTest {
        val trusted = Files.createTempDirectory("caraml-unknown-ready-valid-").toRealPath().toFile()
        val storage = FakeStoragePathProvider(trusted, realFileAccess = true)
        val model = unknownDiffusionModel(storage, ModelType.IMAGE).copy(
            componentStatus = LocalModelEntity.STATUS_PARTIAL,
        )
        try {
            writeVerifiedBundle(
                storage = storage,
                repositoryId = model.modelId,
                revision = "a".repeat(40),
                files = listOf(
                    Triple("checkpoint.safetensors", "model", "valid".encodeToByteArray()),
                ),
            )
            val dao = FakeLocalModelDao(mainModels = listOf(model))

            ModelReadinessReconciler(LocalModelRepository(dao), DownloadManager(storage)).reconcile()

            assertEquals(LocalModelEntity.STATUS_READY, dao.updatedStatuses[model.modelId])
        } finally {
            trusted.deleteRecursively()
        }
    }

    @Test
    fun onlyExplicitStoredLanguageTypeUsesLegacyReadinessBypass() = runTest {
        val trusted = Files.createTempDirectory("caraml-language-ready-").toRealPath().toFile()
        val storage = FakeStoragePathProvider(trusted, realFileAccess = true)
        val model = unknownDiffusionModel(storage, ModelType.TEXT).copy(
            componentStatus = LocalModelEntity.STATUS_PARTIAL,
        )
        val dao = FakeLocalModelDao(mainModels = listOf(model))
        try {
            ModelReadinessReconciler(LocalModelRepository(dao), DownloadManager(storage)).reconcile()

            assertEquals(LocalModelEntity.STATUS_READY, dao.updatedStatuses[model.modelId])
        } finally {
            trusted.deleteRecursively()
        }
    }

    @Test
    fun searchDebouncesLatestDraftAndImeDoesNotDuplicateRequest() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val searches = mutableListOf<String?>()
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                assertEquals("0", request.url.parameters["p"])
                val query = request.url.parameters["search"]
                searches += query
                respondPage(pageResponse("org/${query ?: "browse"}"))
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val vm = viewModel(client, dispatcher)
            vm.updateSearchQuery("fir")
            advanceTimeBy(200)
            vm.updateSearchQuery("first")
            advanceTimeBy(499)
            runCurrent()
            assertTrue(searches.isEmpty())
            advanceTimeBy(1)
            advanceUntilIdle()
            assertEquals(listOf<String?>("first"), searches)

            vm.performSearch()
            advanceUntilIdle()
            assertEquals(listOf<String?>("first"), searches)

            vm.updateSearchQuery("")
            advanceUntilIdle()
            assertEquals(listOf("first", null), searches)

            vm.updateSearchQuery("pending")
            advanceTimeBy(200)
            vm.setBrowseMode(ModelHubBrowseMode.DiffusionImage)
            advanceUntilIdle()
            assertEquals(listOf("first", null), searches)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun laterSearchIntentWinsWhenEarlierResponseCompletesLast() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val requestDispatcher = dispatcher
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                val query = request.url.parameters["search"]
                if (query == "first") {
                    firstStarted.complete(Unit)
                    releaseFirst.await()
                }
                respondJson(pageResponse("org/$query"))
            }
        }) {
            override val dispatcher: CoroutineDispatcher = requestDispatcher
        }
        val client = HttpClient(engine)
        try {
            val viewModel = viewModel(client, dispatcher)
            viewModel.updateSearchQuery("first")
            viewModel.performSearch()
            firstStarted.await()

            viewModel.updateSearchQuery("second")
            viewModel.performSearch()
            advanceUntilIdle()
            assertEquals("second", viewModel.results.value.key?.committedSearch)
            assertEquals(listOf("org/second"), viewModel.results.value.models.map { it.id })
            assertEquals(listOf("org/second"), viewModel.recommendedModels.value.map { it.repositoryId })

            releaseFirst.complete(Unit)
            advanceUntilIdle()

            assertEquals("second", viewModel.results.value.key?.committedSearch)
            assertEquals(listOf("org/second"), viewModel.results.value.models.map { it.id })
            assertEquals(listOf("org/second"), viewModel.recommendedModels.value.map { it.repositoryId })
        } finally {
            releaseFirst.complete(Unit)
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun lateOldSearchErrorCannotReplaceCurrentSuccess() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                if (request.url.parameters["search"] == "first") {
                    firstStarted.complete(Unit)
                    releaseFirst.await()
                    respond("unavailable", HttpStatusCode.InternalServerError)
                } else respondPage(pageResponse("org/current"))
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val vm = viewModel(client, dispatcher)
            vm.updateSearchQuery("first")
            vm.performSearch()
            firstStarted.await()
            vm.updateSearchQuery("second")
            vm.performSearch()
            advanceUntilIdle()
            releaseFirst.complete(Unit)
            advanceUntilIdle()

            assertEquals("second", vm.results.value.key?.committedSearch)
            assertEquals(listOf("org/current"), vm.results.value.models.map { it.id })
            assertNull(vm.results.value.initialError)
            assertFalse(vm.results.value.initialLoading)
        } finally {
            releaseFirst.complete(Unit)
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun switchingToOnnxDropsGgufPagingAndUsesTextGenerationDiscovery() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val appendStarted = CompletableDeferred<Unit>()
        val releaseAppend = CompletableDeferred<Unit>()
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                if (request.url.parameters["library"] == "onnx") {
                    assertEquals("text-generation", request.url.parameters["pipeline_tag"])
                    assertNull(request.url.parameters["apps"])
                    assertNull(request.url.parameters["num_parameters"])
                    assertEquals("0", request.url.parameters["p"])
                    respondPage(pageResponse("org/onnx"))
                } else if (request.url.parameters["p"] != "0") {
                    appendStarted.complete(Unit)
                    releaseAppend.await()
                    respondPage(pageResponse("org/stale-gguf", pageIndex = 1, totalCount = 31))
                } else {
                    assertEquals("llama.cpp", request.url.parameters["apps"])
                    respondPage(pageResponse("org/gguf", totalCount = 31))
                }
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val vm = viewModel(client, dispatcher)
            vm.loadModels()
            advanceUntilIdle()
            assertTrue(vm.results.value.canLoadMore)
            vm.loadNextPage()
            appendStarted.await()
            vm.applyDiscoverFilters(
                ModelHubBrowseMode.LanguageModels, ModelOrdering.Server(ModelSort.TRENDING),
                ParameterRange.ZERO, ParameterRange.SIX_B, "onnx",
            )
            advanceUntilIdle()
            releaseAppend.complete(Unit)
            advanceUntilIdle()
            assertEquals("onnx", vm.results.value.key?.format)
            assertEquals(listOf("org/onnx"), vm.results.value.models.map { it.id })
            assertFalse(vm.results.value.hasMore)
            assertNull(vm.results.value.initialError)
        } finally {
            releaseAppend.complete(Unit)
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun nextPageDeduplicatesAndRetryKeepsLoadedRows() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        var secondAttempts = 0
        var assessments = 0
        val requestedPages = mutableListOf<String?>()
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                requestedPages += request.url.parameters["p"]
                assertEquals("true", request.url.parameters["withCount"])
                assertNull(request.url.parameters["limit"])
                if (request.url.parameters["p"] == "0") {
                    respondPage(pageResponse("org/first", "org/second", totalCount = 60))
                } else {
                    secondAttempts++
                    if (secondAttempts == 1) respond("oops", HttpStatusCode.InternalServerError)
                    else respondPage(pageResponse("org/second", "org/third", pageIndex = 1, totalCount = 32))
                }
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val vm = viewModel(client, dispatcher,
                recommendationService = recommendationService(dispatcher, onAssess = { assessments++ }))
            vm.loadModels()
            advanceUntilIdle()
            assertEquals(listOf("org/first", "org/second"), vm.results.value.models.map { it.id })
            assertTrue(vm.results.value.canLoadMore)
            assertEquals(2, assessments)
            assertEquals(60, vm.results.value.totalCount)

            vm.autoLoadNextPage()
            vm.autoLoadNextPage()
            advanceUntilIdle()
            assertEquals(listOf("org/first", "org/second"), vm.results.value.models.map { it.id })
            assertNotNull(vm.results.value.moreError)
            assertTrue(vm.results.value.canLoadMore)
            assertEquals(2, assessments)
            assertEquals(1, secondAttempts)

            vm.autoLoadNextPage()
            advanceUntilIdle()
            assertEquals(1, secondAttempts, "Automatic paging must not retry a failed append")

            vm.loadNextPage()
            advanceUntilIdle()
            assertEquals(listOf("org/first", "org/second", "org/third"), vm.results.value.models.map { it.id })
            assertNull(vm.results.value.moreError)
            assertFalse(vm.results.value.hasMore)
            assertEquals(2, secondAttempts)
            assertEquals(3, assessments)
            assertEquals(32, vm.results.value.totalCount)
            assertEquals(listOf<String?>("0", "1", "1"), requestedPages)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun sparseSearchRowsWithZeroParametersStillReachRecommendationEnrichment() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        var assessments = 0
        var requests = 0
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                requests++
                assertEquals("/models-json", request.url.encodedPath)
                respondJson("""{"models":[{"id":"org/unknown-size","numParameters":0,"gated":false}],"numItemsPerPage":30,"numTotalItems":1,"pageIndex":0}""")
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val vm = viewModel(client, dispatcher,
                recommendationService = recommendationService(dispatcher, onAssess = { assessments++ }))
            vm.loadModels()
            advanceUntilIdle()
            val row = vm.results.value.models.single()
            assertEquals("org/unknown-size", row.id)
            assertNull(row.numParameters)
            assertEquals(1, assessments, "Missing list metadata must not reject a repository before enrichment")
            assertNotNull(vm.recommendedModels.value.single().selectedDescriptor)
            assertEquals(1, requests, "Rendering a sparse search row must not add metadata requests")
            assertEquals(1, vm.results.value.totalCount)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun localOrderingDoesNotRefetchButRemoteSortResetsQuery() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val sorts = mutableListOf<String?>()
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                sorts += request.url.parameters["sort"]
                respondPage(pageResponse("org/first"))
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val vm = viewModel(client, dispatcher)
            vm.loadModels()
            advanceUntilIdle()
            vm.applyDiscoverFilters(
                ModelHubBrowseMode.LanguageModels, ModelOrdering.Personalized,
                ParameterRange.ZERO, ParameterRange.SIX_B, "gguf",
            )
            advanceUntilIdle()
            assertEquals(listOf<String?>("trending"), sorts)

            vm.applyDiscoverFilters(
                ModelHubBrowseMode.LanguageModels, ModelOrdering.Server(ModelSort.DOWNLOADS),
                ParameterRange.ZERO, ParameterRange.SIX_B, "gguf",
            )
            advanceUntilIdle()
            assertEquals(listOf<String?>("trending", "downloads"), sorts)
            assertEquals(1, vm.results.value.models.size)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun visibleDiscoverStartsFirstPageExactlyOnceWithoutSearchSubmit() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        var requests = 0
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                assertEquals("/models-json", request.url.encodedPath)
                requests++
                respondPage(pageResponse("org/startup-result"))
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val vm = viewModel(client, dispatcher)
            assertEquals(0, requests)
            vm.ensureDiscoverLoaded()
            vm.ensureDiscoverLoaded()
            advanceUntilIdle()

            assertEquals(1, requests)
            assertEquals(listOf("org/startup-result"), vm.results.value.models.map { it.id })
            assertNull(vm.results.value.initialError)
            vm.ensureDiscoverLoaded()
            advanceUntilIdle()
            assertEquals(1, requests)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun pausedVerificationResumeUsesCurrentIntentAndKeepsVerificationCheckpoint() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val store = ObservingDownloadTaskStore()
        val intents = mutableListOf<DownloadUserIntent>()
        val transitions = mutableListOf<DownloadArtifactState>()
        val observedStore = object : DownloadTaskStore by store {
            override suspend fun setUserIntent(batchId: String, intent: DownloadUserIntent, nowEpochMs: Long): Boolean {
                intents += intent
                return store.setUserIntent(batchId, intent, nowEpochMs)
            }
            override suspend fun transitionArtifact(artifactId: String, state: DownloadArtifactState,
                failureCode: DownloadFailureCode?, nowEpochMs: Long): Boolean {
                transitions += state
                return store.transitionArtifact(artifactId, state, failureCode, nowEpochMs)
            }
        }
        val scheduler = RecordingPlatformDownloadScheduler()
        val artifact = requireNotNull(DownloadArtifactIdentity.create(
            repositoryId = "org/verification",
            immutableRevision = "a".repeat(40),
            relativePath = "model.gguf",
            remoteObjectId = "sha256:${"b".repeat(64)}",
            expectedBytes = 100L,
        ))
        val verifying = durableSnapshot("verification-batch", artifact, DownloadArtifactState.VERIFYING,
            DownloadBatchState.VERIFYING, 100L)
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { error("Resuming verification must not fetch model metadata") }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val vm = viewModel(client, dispatcher,
                downloadCoordinator = observingDownloadCoordinator(observedStore, scheduler))
            for (intent in listOf(DownloadUserIntent.RUN, DownloadUserIntent.CANCEL)) {
                store.snapshots.value = listOf(verifying.copy(userIntent = intent,
                    artifacts = verifying.artifacts.map { it.copy(userIntent = intent) }))
                advanceUntilIdle()
                vm.resumeDownload(verifying.batchId, verifying.artifacts.single().artifactId)
                advanceUntilIdle()
                assertEquals(emptyList(), scheduler.enqueuedBatchIds)
                assertEquals(emptyList(), intents)
            }
            store.snapshots.value = listOf(verifying.copy(userIntent = DownloadUserIntent.PAUSE,
                artifacts = verifying.artifacts.map { it.copy(userIntent = DownloadUserIntent.PAUSE) }))
            advanceUntilIdle()
            assertEquals(emptyList(), scheduler.enqueuedBatchIds)
            vm.resumeDownload(verifying.batchId, verifying.artifacts.single().artifactId)
            advanceUntilIdle()
            assertEquals(listOf(verifying.batchId), scheduler.enqueuedBatchIds)
            assertEquals(listOf(DownloadUserIntent.RUN), intents)
            assertEquals(emptyList(), transitions)
            assertEquals(DownloadArtifactState.VERIFYING, store.getBatch(verifying.batchId)!!.artifacts.single().state)
            assertEquals(100L, store.getBatch(verifying.batchId)!!.bytesReceived)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun exactBatchControlsWorkOutsideVisibleQueueAndPendingCancellationCannotResume() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val store = ObservingDownloadTaskStore()
        val limitedQueueStore = object : DownloadTaskStore by store {
            override fun observeQueue(): Flow<List<DownloadBatchSnapshot>> = MutableStateFlow(emptyList())
        }
        val scheduler = RecordingPlatformDownloadScheduler()
        val identity = requireNotNull(DownloadArtifactIdentity.create(
            repositoryId = "org/older-download", immutableRevision = "a".repeat(40),
            relativePath = "model.gguf", remoteObjectId = "sha256:${"b".repeat(64)}", expectedBytes = 100L,
        ))
        val batch = durableSnapshot("outside-visible-queue", identity,
            DownloadArtifactState.RUNNING, DownloadBatchState.RUNNING, 25L)
        store.snapshots.value = listOf(batch)
        val client = HttpClient(MockEngine { error("This control does not need the network") })
        try {
            val vm = viewModel(client, dispatcher,
                downloadCoordinator = observingDownloadCoordinator(limitedQueueStore, scheduler))
            advanceUntilIdle()
            assertTrue(vm.downloadQueue.value.isEmpty())
            vm.pauseDownload(batch.batchId, "wrong-artifact")
            vm.pauseDownload("missing-batch", batch.artifacts.single().artifactId)
            advanceUntilIdle()
            assertTrue(scheduler.pausedBatchIds.isEmpty())
            vm.pauseDownload(batch.batchId, batch.artifacts.single().artifactId)
            advanceUntilIdle()
            assertEquals(listOf(batch.batchId), scheduler.pausedBatchIds)

            store.snapshots.value = listOf(batch.copy(state = DownloadBatchState.CANCELLED,
                userIntent = DownloadUserIntent.CANCEL, cancellationCleanupPending = true,
                artifacts = batch.artifacts.map { it.copy(state = DownloadArtifactState.CANCELLED) }))
            vm.resumeDownload(batch.batchId, batch.artifacts.single().artifactId)
            vm.retryDownload(batch.batchId, batch.artifacts.single().artifactId)
            vm.cancelDownload(batch.batchId, batch.artifacts.single().artifactId)
            advanceUntilIdle()
            assertTrue(scheduler.enqueuedBatchIds.isEmpty())
            assertEquals(listOf(batch.batchId), scheduler.cancelledBatchIds)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun downloadQueueSharesOneSubscriptionAndReleasesRowsAfterLastObserverLeaves() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val store = ObservingDownloadTaskStore()
        val client = HttpClient(MockEngine { error("Queue observation must stay local") })
        try {
            val vm = viewModel(client, dispatcher,
                downloadCoordinator = observingDownloadCoordinator(store, RecordingPlatformDownloadScheduler()))
            runCurrent()
            assertEquals(0, store.snapshots.subscriptionCount.value)
            val search = backgroundScope.launch(dispatcher) { vm.downloadQueue.collect {} }
            val downloads = backgroundScope.launch(dispatcher) { vm.downloadQueue.collect {} }
            runCurrent()
            assertEquals(1, store.snapshots.subscriptionCount.value)
            search.cancel()
            advanceTimeBy(5_001)
            assertEquals(1, store.snapshots.subscriptionCount.value)
            downloads.cancel()
            advanceTimeBy(4_999)
            assertEquals(1, store.snapshots.subscriptionCount.value)
            advanceTimeBy(1)
            runCurrent()
            assertEquals(0, store.snapshots.subscriptionCount.value)
            assertTrue(vm.downloadQueue.value.isEmpty())
            val returned = backgroundScope.launch(dispatcher) { vm.downloadQueue.collect {} }
            runCurrent()
            assertEquals(1, store.snapshots.subscriptionCount.value)
            returned.cancel()
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun globalDownloadQueueSurvivesSearchChangesAndControlsExactBatch() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val store = ObservingDownloadTaskStore()
        val scheduler = RecordingPlatformDownloadScheduler()
        val artifact = requireNotNull(DownloadArtifactIdentity.create(
            repositoryId = "org/downloaded",
            immutableRevision = "a".repeat(40),
            relativePath = "model.gguf",
            remoteObjectId = "sha256:${"b".repeat(64)}",
            expectedBytes = 100L,
        ))
        val snapshot = durableSnapshot(
            batchId = "persistent-batch",
            artifact = artifact,
            artifactState = DownloadArtifactState.RUNNING,
            batchState = DownloadBatchState.RUNNING,
            bytesReceived = 25L,
        )
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { respondPage(pageResponse("org/search-result")) }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val vm = viewModel(client, dispatcher,
                downloadCoordinator = observingDownloadCoordinator(store, scheduler))
            store.snapshots.value = listOf(snapshot)
            val observer = backgroundScope.launch(dispatcher) { vm.downloadQueue.collect {} }
            vm.updateSearchQuery("one")
            vm.performSearch()
            advanceUntilIdle()
            vm.updateSearchQuery("two")
            vm.performSearch()
            advanceUntilIdle()
            assertEquals(listOf("persistent-batch"), vm.downloadQueue.value.map { it.batchId })
            observer.cancel()
            advanceTimeBy(5_001)
            assertTrue(vm.downloadQueue.value.isEmpty())
            assertEquals(listOf(snapshot), store.snapshots.value)
            assertEquals(listOf(snapshot), vm.downloadQueue.first { it.isNotEmpty() })

            vm.pauseDownload(snapshot.batchId, snapshot.artifacts.single().artifactId)
            advanceUntilIdle()
            assertEquals(listOf(snapshot.batchId), scheduler.pausedBatchIds)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun duplicateOnlyPagesStopWithRestartStateInsteadOfDeadRetry() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                val index = requireNotNull(request.url.parameters["p"]).toInt()
                respondPage(pageResponse("org/duplicate", pageIndex = index, totalCount = 300))
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val vm = viewModel(client, dispatcher)
            vm.loadModels()
            advanceUntilIdle()
            vm.loadNextPage()
            advanceUntilIdle()
            repeat(2) {
                if (vm.results.value.canLoadMore) {
                    vm.loadNextPage()
                    advanceUntilIdle()
                }
            }
            assertEquals(listOf("org/duplicate"), vm.results.value.models.map { it.id })
            assertTrue(vm.results.value.paginationStopped)
            assertFalse(vm.results.value.canLoadMore)
            vm.loadModels()
            advanceUntilIdle()
            assertNull(vm.results.value.moreError)
            assertTrue(vm.results.value.hasMore)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun loadedSessionStopsAt256WithoutInvalidatingEarlierAssessments() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        var requests = 0
        var assessments = 0
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                requests++
                val index = requireNotNull(request.url.parameters["p"]).toInt()
                val ids = (index * 30 until index * 30 + 30).map { "org/model-$it" }.toTypedArray()
                respondPage(pageResponse(*ids, pageIndex = index, totalCount = 600))
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val vm = viewModel(client, dispatcher,
                recommendationService = recommendationService(dispatcher, onAssess = { assessments++ }))
            vm.loadModels()
            advanceUntilIdle()
            val firstAssessment = vm.recommendedModels.value.first { it.repositoryId == "org/model-0" }
            assertNotNull(firstAssessment.selectedDescriptor)

            repeat(14) {
                if (vm.results.value.canLoadMore) {
                    vm.loadNextPage()
                    advanceUntilIdle()
                }
            }
            assertEquals(256, vm.results.value.models.size)
            assertEquals(600, vm.results.value.totalCount, "The local loading cap must not replace the server match count")
            assertEquals(256, vm.results.value.recommendations.size)
            assertTrue(vm.results.value.sessionLimitReached)
            assertFalse(vm.results.value.hasMore)
            assertFalse(vm.results.value.canLoadMore)
            assertEquals(firstAssessment, vm.recommendedModels.value.first { it.repositoryId == "org/model-0" })
            assertEquals(96, assessments)
            assertEquals(9, requests)

            vm.loadNextPage()
            advanceUntilIdle()
            assertEquals(9, requests)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun browseModeSwitchRejectsLateLanguageModelListResponse() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val listStarted = CompletableDeferred<Unit>()
        val releaseList = CompletableDeferred<Unit>()
        val requestDispatcher = dispatcher
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                if (request.url.encodedPath == "/models-json") {
                    listStarted.complete(Unit)
                    releaseList.await()
                    respondJson(pageResponse("org/stale-language-model"))
                } else {
                    respondJson(searchResponse("unused", "org/unused"))
                }
            }
        }) {
            override val dispatcher: CoroutineDispatcher = requestDispatcher
        }
        val client = HttpClient(engine)
        try {
            val viewModel = viewModel(client, dispatcher)
            viewModel.loadModels()
            listStarted.await()

            viewModel.setBrowseMode(ModelHubBrowseMode.DiffusionImage)
            runCurrent()
            val curatedIds = viewModel.results.value.models.mapNotNull { it.id }
            assertTrue(curatedIds.isNotEmpty())
            assertFalse("org/stale-language-model" in curatedIds)

            releaseList.complete(Unit)
            runCurrent()

            assertEquals(ModelHubBrowseMode.DiffusionImage, viewModel.browseMode.value)
            assertFalse(
                viewModel.results.value.models
                    .mapNotNull { it.id }
                    .contains("org/stale-language-model"),
            )
        } finally {
            releaseList.complete(Unit)
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun firstAssessmentUsesSavedProfileAndOnlyProfileEditsRerank() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val client = retainedInstallationClient(dispatcher)
        try {
            val settings = FakeSettingsRepository()
            settings.updateSettings { it.copy(riskTolerance = RiskTolerance.CONSERVATIVE) }
            val profiles = mutableListOf<RecommendationProfile>()
            val vm = viewModel(
                client, dispatcher,
                settingsRepository = settings,
                recommendationService = recommendationService(dispatcher, onPersonalize = { profiles += it }),
            )
            vm.ensureDetail("org/model")
            awaitDetailCompletion(vm)
            advanceUntilIdle()
            assertTrue(profiles.isNotEmpty())
            assertTrue(profiles.all { it.riskTolerance == RiskTolerance.CONSERVATIVE })
            profiles.clear()
            vm.setBrowsePriority(OptimizationPriority.SPEED_EFFICIENCY)
            vm.refreshBrowseFit()
            settings.updateSettings { it.copy(temperature = 0.7f) }
            advanceUntilIdle()
            assertTrue(profiles.isEmpty(), "Browse controls must not change details or admission")
            settings.updateSettings { it.copy(riskTolerance = RiskTolerance.EXPERIMENTAL) }
            advanceUntilIdle()
            assertEquals(RiskTolerance.EXPERIMENTAL, profiles.last().riskTolerance)
            assertEquals(OptimizationPriority.BALANCED, profiles.last().optimizationPriority)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun browsePriorityAndResourceRefreshReuseCachedCandidatesAndPreserveTheSavedProfile() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        var requests = 0
        var assessments = 0
        var refreshes = 0
        var failRefresh = false
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler {
                requests++
                respondPage(pageResponse("org/local"))
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val settings = FakeSettingsRepository()
            settings.updateSettings { it.copy(riskTolerance = RiskTolerance.CONSERVATIVE) }
            val calibration = MutableCalibrationSource()
            val profiles = mutableListOf<RecommendationProfile>()
            val vm = viewModel(
                client, dispatcher, settingsRepository = settings, calibrationSource = calibration,
                recommendationService = recommendationService(
                    dispatcher, onAssess = { assessments++ },
                    onRefresh = {
                        refreshes++
                        if (failRefresh) error("Resource reading unavailable")
                    },
                    onPersonalize = { profiles += it },
                ),
            )
            assertNull(vm.browsePriority.value)
            vm.refreshBrowseFit()
            vm.ensureDiscoverLoaded()
            advanceUntilIdle()
            assertEquals(OptimizationPriority.BALANCED, profiles.single().optimizationPriority)
            vm.setBrowsePriority(OptimizationPriority.SPEED_EFFICIENCY)
            advanceUntilIdle()
            val effective = RecommendationProfile(RiskTolerance.CONSERVATIVE, OptimizationPriority.SPEED_EFFICIENCY)
            assertEquals(effective, profiles.last())
            assertEquals(OptimizationPriority.BALANCED, settings.getSettings().first().optimizationPriority)

            settings.updateSettings { it.copy(optimizationPriority = OptimizationPriority.QUALITY_CONTEXT) }
            advanceUntilIdle()
            assertEquals(2, profiles.size, "A masked settings edit should not trigger a duplicate rerank")
            calibration.revisions.value++
            advanceUntilIdle()
            assertEquals(effective, profiles.last())
            assertEquals(3, profiles.size)
            repeat(3) { vm.refreshBrowseFit() }
            advanceUntilIdle()
            assertEquals(1, refreshes)
            assertEquals(effective, profiles.last())
            vm.setBrowsePriority(null)
            advanceUntilIdle()
            assertEquals(OptimizationPriority.QUALITY_CONTEXT, profiles.last().optimizationPriority)
            failRefresh = true
            vm.refreshBrowseFit()
            advanceUntilIdle()
            assertTrue(vm.recommendedModels.value.isEmpty())
            assertEquals("org/local", vm.results.value.models.single().id)
            vm.setBrowsePriority(OptimizationPriority.BALANCED)
            calibration.revisions.value++
            advanceUntilIdle()
            assertTrue(vm.recommendedModels.value.isEmpty(), "Cached scores must stay hidden until a device read succeeds")
            // This fixture's resource reading is from epoch millisecond 1,000 and is stale on re-entry.
            failRefresh = false
            vm.ensureDiscoverLoaded()
            advanceUntilIdle()
            assertEquals(3, refreshes)
            assertEquals("org/local", vm.recommendedModels.value.single().repositoryId)
            assertEquals(1, assessments)
            assertEquals(1, requests)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun stalePriorityRefreshFailureKeepsTheCatalogAndProfileCollectorAlive() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        var requests = 0
        var refreshes = 0
        var now = 1_000L
        val engine = object : MockEngine(MockEngineConfig().apply {
            addHandler {
                requests++
                respondPage(pageResponse("org/local"))
            }
        }) { override val dispatcher: CoroutineDispatcher = dispatcher }
        val client = HttpClient(engine)
        try {
            val vm = viewModel(
                client, dispatcher,
                recommendationService = recommendationService(
                    dispatcher, clock = { now },
                    onRefresh = {
                        refreshes++
                        if (refreshes == 1) error("Resource reading unavailable")
                    },
                ),
            )
            fun currentPriority() = vm.recommendedModels.value.single().personalizedResult?.profile?.optimizationPriority
            vm.ensureDiscoverLoaded()
            advanceUntilIdle()
            assertEquals("org/local", vm.recommendedModels.value.single().repositoryId)
            now += 60_000L
            vm.setBrowsePriority(OptimizationPriority.SPEED_EFFICIENCY)
            advanceUntilIdle()
            assertEquals(1, refreshes)
            assertTrue(vm.recommendedModels.value.isEmpty())
            assertEquals("org/local", vm.results.value.models.single().id)

            vm.refreshBrowseFit()
            advanceUntilIdle()
            assertEquals(2, refreshes)
            assertEquals(OptimizationPriority.SPEED_EFFICIENCY, currentPriority())
            vm.setBrowsePriority(OptimizationPriority.QUALITY_CONTEXT)
            advanceUntilIdle()
            assertEquals(OptimizationPriority.QUALITY_CONTEXT, currentPriority())
            assertEquals(2, refreshes)
            assertEquals(1, requests)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun calibrationRevisionReassessesActiveDescriptorsWithoutAnotherNetworkRequest() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        var requests = 0
        var assessments = 0
        var reassessments = 0
        val requestDispatcher = dispatcher
        val engine = object : MockEngine(MockEngineConfig().apply {
            reuseHandlers = true
            addHandler { request ->
                requests++
                respondJson(pageResponse("org/calibrated"))
            }
        }) {
            override val dispatcher: CoroutineDispatcher = requestDispatcher
        }
        val calibration = MutableCalibrationSource()
        val client = HttpClient(engine)
        try {
            val viewModel = viewModel(
                client = client,
                dispatcher = dispatcher,
                recommendationService = recommendationService(
                    dispatcher = dispatcher,
                    onAssess = { assessments++ },
                    onReassess = { reassessments++ },
                ),
                calibrationSource = calibration,
            )
            runCurrent()
            assertEquals(0, calibration.revisions.subscriptionCount.value)
            viewModel.updateSearchQuery("calibration")
            viewModel.performSearch()
            advanceUntilIdle()
            assertEquals(1, calibration.revisions.subscriptionCount.value)
            assertEquals(1, assessments)
            val requestsAfterInitial = requests

            calibration.revisions.value = 1L
            advanceUntilIdle()

            assertEquals(1, assessments)
            assertEquals(1, reassessments)
            assertEquals(requestsAfterInitial, requests)
        } finally {
            client.close()
            Dispatchers.resetMain()
        }
    }

    private suspend fun TestScope.awaitDetailCompletion(viewModel: ModelViewModel) {
        // Real filesystem validation runs on IO, outside the virtual-time scheduler. Await its
        // published completion without releasing any independent README gate or replacing storage.
        withContext(Dispatchers.Default) {
            withTimeout(5_000) { viewModel.isDetailLoading.first { !it } }
        }
        advanceUntilIdle() // Preserve scheduled recommendation/card work and publish derived install state.
    }

    private fun viewModel(
        client: HttpClient,
        dispatcher: CoroutineDispatcher,
        localModelDao: LocalModelDao = FakeLocalModelDao(),
        storagePathProvider: StoragePathProvider = FakeStoragePathProvider(),
        downloadManager: DownloadManager = DownloadManager(storagePathProvider),
        recommendationService: ModelRecommendationService = recommendationService(dispatcher),
        calibrationSource: CalibrationSource = NoCalibrationSource,
        downloadCoordinator: DownloadCoordinator = observingDownloadCoordinator(ObservingDownloadTaskStore()),
        readInstalledVariants: suspend (String) -> ArtifactManifest? = downloadManager::validatedArtifacts,
        settingsRepository: SettingsRepository = FakeSettingsRepository(),
    ): ModelViewModel {
        return ModelViewModel(
            api = huggingFaceApi(client),
            localModelRepository = LocalModelRepository(localModelDao),
            componentRepository = ComponentRepository(FakeDownloadedComponentDao()),
            downloadManager = downloadManager,
            storagePathProvider = storagePathProvider,
            deviceCapabilities = DeviceCapabilities(),
            recommendationService = recommendationService,
            settingsRepository = settingsRepository,
            calibrationSource = calibrationSource,
            downloadCoordinator = downloadCoordinator,
            readInstalledVariants = readInstalledVariants,
            modelCardPreparationDispatcher = dispatcher,
        )
    }
}

private class ObservingDownloadTaskStore : DownloadTaskStore {
    val snapshots = MutableStateFlow<List<DownloadBatchSnapshot>>(emptyList())
    val createdRequests = mutableListOf<DownloadBatchRequest>()

    override suspend fun create(request: DownloadBatchRequest, nowEpochMs: Long): String {
        createdRequests += request
        return "created-${createdRequests.size}"
    }
    override fun observeForModel(modelId: String): Flow<List<DownloadBatchSnapshot>> = snapshots
    override fun observeQueue(): Flow<List<DownloadBatchSnapshot>> = snapshots
    override suspend fun getBatch(batchId: String): DownloadBatchSnapshot? =
        snapshots.value.singleOrNull { it.batchId == batchId }
    override suspend fun recoverableBatches(): List<DownloadBatchSnapshot> = snapshots.value
    override suspend fun claim(
        artifactId: String,
        owner: String,
        nowEpochMs: Long,
        expiresAtEpochMs: Long,
    ): Boolean = false
    override suspend fun updateProgress(
        artifactId: String,
        bytesReceived: Long,
        entityTag: String?,
        lastModified: String?,
        nowEpochMs: Long,
    ): Boolean = false
    override suspend fun transitionArtifact(
        artifactId: String,
        state: DownloadArtifactState,
        failureCode: DownloadFailureCode?,
        nowEpochMs: Long,
    ): Boolean = snapshots.value.any { batch -> batch.artifacts.any { it.artifactId == artifactId } }
    override suspend fun setUserIntent(
        batchId: String,
        intent: DownloadUserIntent,
        nowEpochMs: Long,
    ): Boolean {
        if (snapshots.value.none { it.batchId == batchId }) return false
        snapshots.value = snapshots.value.map { batch ->
            if (batch.batchId != batchId) batch else batch.copy(
                userIntent = intent,
                artifacts = batch.artifacts.map { it.copy(userIntent = intent) },
            )
        }
        return true
    }
    override suspend fun setPlatformTaskId(
        artifactId: String,
        platformTaskId: String?,
        nowEpochMs: Long,
    ): Boolean = false
    override suspend fun releaseLease(
        artifactId: String,
        owner: String,
        nowEpochMs: Long,
    ): Boolean = false
    override suspend fun clearAll() = Unit
}

private fun observingDownloadCoordinator(
    store: DownloadTaskStore,
    scheduler: PlatformDownloadScheduler = object : PlatformDownloadScheduler {
        override suspend fun enqueue(batchId: String) = Unit
        override suspend fun pause(batchId: String) = Unit
        override suspend fun cancel(batchId: String) = Unit
        override suspend fun reconcile(liveBatchIds: Set<String>) = Unit
    },
): DownloadCoordinator =
    DownloadCoordinator(
        store = store,
        scheduler = scheduler,
        notifications = DownloadNotificationPermissionController {},
        checkpointCleaner = DownloadCheckpointCleaner {},
        nowEpochMs = { 0L },
    )

private class RecordingPlatformDownloadScheduler : PlatformDownloadScheduler {
    val enqueuedBatchIds = mutableListOf<String>()
    val pausedBatchIds = mutableListOf<String>()
    val cancelledBatchIds = mutableListOf<String>()

    override suspend fun enqueue(batchId: String) {
        enqueuedBatchIds += batchId
    }

    override suspend fun pause(batchId: String) {
        pausedBatchIds += batchId
    }

    override suspend fun cancel(batchId: String) {
        cancelledBatchIds += batchId
    }

    override suspend fun reconcile(liveBatchIds: Set<String>) = Unit

    fun commandCounts(): List<Int> = listOf(
        enqueuedBatchIds.size,
        pausedBatchIds.size,
        cancelledBatchIds.size,
    )
}

private fun durableSnapshot(
    batchId: String,
    artifact: DownloadArtifactIdentity,
    artifactState: DownloadArtifactState,
    batchState: DownloadBatchState,
    bytesReceived: Long,
): DownloadBatchSnapshot {
    val request = DownloadArtifactRequest(
        metadata = DownloadMetadataDTO(
            artifact = artifact,
            logicalRole = "model",
            sizeBytes = artifact.expectedBytes,
            author = null,
            libraryName = null,
            pipelineTag = null,
        ),
        primary = true,
    )
    return DownloadBatchSnapshot(
        batchId = batchId,
        ownerModelId = artifact.repositoryId,
        modelType = "image",
        displayName = artifact.relativePath.substringAfterLast('/'),
        state = batchState,
        userIntent = DownloadUserIntent.RUN,
        artifacts = listOf(
            DownloadArtifactSnapshot(
                artifactId = "$batchId-artifact",
                batchId = batchId,
                request = request,
                state = artifactState,
                userIntent = DownloadUserIntent.RUN,
                bytesReceived = bytesReceived,
                expectedBytes = artifact.expectedBytes,
            ),
        ),
        evidence = pendingEvidence(artifact),
    )
}

private fun unknownDiffusionModel(
    storage: StoragePathProvider,
    modelType: String,
): LocalModelEntity = LocalModelEntity(
    modelId = "org/unknown-diffusion",
    filename = DIFFUSERS_BUNDLE_DB_FILENAME,
    localPath = storage.getModelsStorageDirectory("org/unknown-diffusion"),
    sizeBytes = 5L,
    downloadedAt = 0L,
    author = null,
    libraryName = null,
    pipelineTag = "text-to-image",
    modelType = modelType,
    componentStatus = LocalModelEntity.STATUS_READY,
)

private fun MockRequestHandleScope.respondJson(value: String) = respond(
    content = value,
    status = HttpStatusCode.OK,
    headers = headersOf(HttpHeaders.ContentType, "application/json"),
)

private fun MockRequestHandleScope.respondPage(value: String) = respondJson(value)

private fun searchResponse(query: String, repositoryId: String): String =
    """{"models":[{"_id":"$repositoryId","id":"$repositoryId","private":false}],"modelsCount":1,"q":"$query"}"""

private fun pageResponse(
    vararg repositoryIds: String,
    pageIndex: Int = 0,
    totalCount: Int = repositoryIds.size,
): String {
    val rows = repositoryIds.joinToString(prefix = "[", postfix = "]") { id -> """{"id":"$id","private":false}""" }
    return """{"models":$rows,"pageIndex":$pageIndex,"numItemsPerPage":30,"numTotalItems":$totalCount}"""
}

private fun writeVerifiedBundle(
    storage: StoragePathProvider,
    repositoryId: String,
    revision: String,
    files: List<Triple<String, String, ByteArray>>,
): String {
    val identities = files.map { (path, _, bytes) ->
        requireNotNull(
            DownloadArtifactIdentity.create(
                repositoryId = repositoryId,
                immutableRevision = revision,
                relativePath = path,
                remoteObjectId = "sha256:${bytes.sha256()}",
                expectedBytes = bytes.size.toLong(),
            ),
        )
    }
    val bundleId = requireNotNull(artifactBundleId(identities))
    val root = File(storage.getModelsStorageDirectory(repositoryId)).apply { mkdirs() }
    val entries = files.zip(identities).map { (fixture, identity) ->
        val (_, role, bytes) = fixture
        val location = immutableArtifactStorageLocation(identity, bundleId)
        File(root, location.localRelativePath).apply {
            parentFile?.mkdirs()
            writeBytes(bytes)
        }
        requireNotNull(
            ArtifactManifestEntry.create(
                logicalRole = role,
                identity = identity,
                byteCount = bytes.size.toLong(),
                contentSha256 = bytes.sha256(),
                bundleId = bundleId,
                localRelativePath = location.localRelativePath,
                layoutRelativePath = location.layoutRelativePath,
            ),
        )
    }
    val encoded = Json { encodeDefaults = true }.encodeToString(requireNotNull(ArtifactManifest.create(entries)))
    File(root, ArtifactManifestStore.MANIFEST_FILE_NAME).writeText(encoded)
    File(root, ArtifactBundleManifestStore.MANIFEST_FILE_NAME).writeText(encoded)
    return bundleId
}

private fun ByteArray.sha256(): String =
    MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }

private fun huggingFaceApi(client: HttpClient): HuggingFaceApi {
    val repository = HuggingFaceRepository(
        RemoteHuggingFaceApiService(client, Json { ignoreUnknownKeys = true }, "https://huggingface.co"),
    )
    return object : HuggingFaceApi {
        override val listModels = ListModelsUseCase(repository)
        override val getModelPage = GetModelPageUseCase(repository)
        override val listRecommendationModels = ListRecommendationModelsUseCase(repository)
        override val searchModels = SearchModelsUseCase(repository)
        override val getModelDetail = GetModelDetailUseCase(repository)
        override val getModelCard = com.debanshu777.caraml.sdk.discovery.huggingface.usecase.GetModelCardUseCase(repository)
        override val getRecommendationModelDetail = GetRecommendationModelDetailUseCase(repository)
        override val getModelFileTree = GetModelFileTreeUseCase(repository)
        override val getModelConfig = GetModelConfigUseCase(repository)
    }
}

private fun retainedInstallationClient(
    dispatcher: CoroutineDispatcher,
    onRequest: () -> Unit = {},
): HttpClient {
    val engine = object : MockEngine(MockEngineConfig().apply {
        reuseHandlers = true
        addHandler { request ->
            onRequest()
            when {
                request.url.encodedPath.contains("/raw/") -> respond("# Retained model card")
                request.url.encodedPath.contains("/tree/") -> respondJson(
                    """[{"type":"file","path":"model-Q4_K_M.gguf","size":100,"lfs":{"oid":"${"b".repeat(64)}","size":100}}]""",
                )
                else -> {
                    val id = request.url.encodedPath.substringAfter("/api/models/")
                    respondJson("""{"id":"$id","modelId":"$id","sha":"${"a".repeat(40)}"}""")
                }
            }
        }
    }) { override val dispatcher: CoroutineDispatcher = dispatcher }
    return HttpClient(engine)
}

private fun installedVariantManifest(artifact: DownloadArtifactIdentity): ArtifactManifest {
    val bundleId = requireNotNull(artifactBundleId(listOf(artifact)))
    val location = immutableArtifactStorageLocation(artifact, bundleId)
    return requireNotNull(ArtifactManifest.create(listOf(requireNotNull(ArtifactManifestEntry.create(
        logicalRole = "model", identity = artifact, byteCount = artifact.expectedBytes,
        contentSha256 = requireNotNull(artifact.remoteObjectId).removePrefix("sha256:"),
        bundleId = bundleId, localRelativePath = location.localRelativePath,
        layoutRelativePath = location.layoutRelativePath,
    )))))
}

private fun exactDetailClient(
    dispatcher: CoroutineDispatcher,
    repositoryId: String,
    revision: String,
    path: String,
    objectId: String,
): HttpClient {
    val engine = object : MockEngine(MockEngineConfig().apply {
        reuseHandlers = true
        addHandler { request ->
            when {
                request.url.encodedPath.contains("/tree/") -> respondJson(
                    """[{"path":"$path","type":"file","size":100,"lfs":{"oid":"$objectId","size":100}}]""",
                )
                request.url.encodedPath.endsWith("/$repositoryId") -> respondJson(
                    """{"id":"$repositoryId","modelId":"$repositoryId","sha":"$revision","private":false}""",
                )
                else -> error("Unexpected request ${request.url}")
            }
        }
    }) {
        override val dispatcher: CoroutineDispatcher = dispatcher
    }
    return HttpClient(engine)
}

private fun metadata(artifact: DownloadArtifactIdentity) = DownloadMetadataDTO(
    artifact = artifact,
    logicalRole = "model",
    sizeBytes = artifact.expectedBytes,
    author = null,
    libraryName = null,
    pipelineTag = null,
)

private fun modelFileIdentity(
    repositoryId: String,
    revision: String,
    path: String,
    objectId: String,
) = ModelFileIdentity(
    repositoryId = repositoryId,
    revision = revision,
    path = path,
    sizeBytes = 100L,
    gitOid = null,
    lfsOid = objectId,
    xetHash = null,
    evidence = emptyList(),
)

private fun recommendationService(
    dispatcher: CoroutineDispatcher,
    onAssess: () -> Unit = {},
    onReassess: () -> Unit = {},
    descriptorFiles: List<ModelFileIdentity>? = null,
    descriptor: ModelDescriptor? = null,
    recommendationCategory: RecommendationCategory = RecommendationCategory.RECOMMENDED,
    recommendationStorageFit: FitBand? = null,
    onPersonalize: (RecommendationProfile) -> Unit = {},
    onRefresh: () -> Unit = {},
    clock: () -> Long = { 1_000L },
    variantSet: ((String) -> RepositoryVariantSet)? = null,
) = ModelRecommendationService(
    metadataSource = ModelMetadataSource { repositoryId, _ ->
        variantSet?.invoke(repositoryId)?.let { return@ModelMetadataSource it }
        val identities = descriptorFiles ?: listOf(
            ModelFileIdentity(
                repositoryId = repositoryId,
                revision = "a".repeat(40),
                path = "model-Q4_K_M.gguf",
                sizeBytes = 100L,
                gitOid = "oid-$repositoryId",
                lfsOid = null,
                xetHash = null,
                evidence = emptyList(),
            ),
        )
        val identity = identities.first()
        RepositoryVariantSet.Ready(
            listOf(
                RepositoryVariant(
                    descriptor = descriptor ?: LlmModelDescriptor(
                        repositoryId = repositoryId,
                        revision = identity.revision,
                        files = identities,
                        architecture = "llama",
                        quantization = QuantizationEvidence.Known("Q4_K_M"),
                        parameterCount = 1_000_000L,
                        contextLimit = 4_096,
                        transformerShape = null,
                        ggufVersion = 3,
                        requiredEngineFeatures = emptySet(),
                        evidence = emptyList(),
                    ),
                    displayName = identity.path,
                ),
            ),
        )
    },
    snapshotSource = object : RecommendationSnapshotSource {
        override suspend fun captureInitial(): DeviceSnapshot = recommendationSnapshot(clock())
        override suspend fun refreshResources(previous: DeviceSnapshot): DeviceSnapshot {
            onRefresh()
            return recommendationSnapshot(clock())
        }
    },
    variantEvaluator = object : RecommendationVariantEvaluator {
        override suspend fun assess(
            descriptor: ModelDescriptor,
            snapshot: DeviceSnapshot,
            workload: WorkloadConfig,
        ): ModelAssessment = recommendationAssessment(descriptor.repositoryId)
            .also { onAssess() }

        override fun rebuild(assessment: ModelAssessment, snapshot: DeviceSnapshot): ModelAssessment = assessment

        override suspend fun reassess(
            descriptor: ModelDescriptor,
            previous: ModelAssessment,
            snapshot: DeviceSnapshot,
            workload: WorkloadConfig,
        ): ModelAssessment = previous.also { onReassess() }

        override fun personalize(
            descriptor: ModelDescriptor,
            assessment: ModelAssessment,
            snapshot: DeviceSnapshot,
            profile: RecommendationProfile,
        ) = PersonalizedRecommendation(
            assessmentKey = assessment.assessmentKey,
            category = recommendationCategory,
            selectedPlan = null,
            reasons = listOf(AssessmentReason.METADATA_VALIDATED),
            profile = profile,
            storageFit = recommendationStorageFit,
        ).also { onPersonalize(profile) }

        override fun sortKey(
            descriptor: ModelDescriptor,
            assessment: ModelAssessment,
            snapshot: DeviceSnapshot,
            profile: RecommendationProfile,
        ) = RecommendationSortKey.create(
            category = RecommendationCategory.RECOMMENDED,
            confidence = assessment.confidence,
            utility = 1.0,
            worstNormalizedHeadroom = 1.0,
            stableId = descriptor.repositoryId,
        )
    },
    evaluationDispatcher = dispatcher,
    clock = clock,
)

private class MutableCalibrationSource : CalibrationSource {
    val revisions = MutableStateFlow(0L)

    override fun engineVersion(): String? = null
    override fun backendProfileFor(backend: com.debanshu777.caraml.core.platform.BackendKind): BackendPerformanceProfile? = null
    override fun correctionFor(key: CalibrationKey): CalibrationCorrection? = null
    override fun revision(): Long = revisions.value
    override fun revisionUpdates(): Flow<Long> = revisions
}

private fun recommendationAssessment(key: String) = ModelAssessment(
    assessmentKey = key,
    compatibility = Compatibility.Compatible,
    planAssessments = AssessedPlans(emptyList(), assessmentKey = key),
    baseHostBudgetBytes = 1_000_000L,
    baseGpuBudgetBytes = null,
    baseSharedBudgetBytes = null,
    baseStorageBudgetBytes = 1_000_000L,
    confidence = AssessmentConfidence(
        compatibility = Confidence.HIGH,
        memory = Confidence.HIGH,
        storage = Confidence.HIGH,
        performance = Confidence.HIGH,
    ),
    evidence = emptyList(),
)

private fun recommendationSnapshot(capturedAt: Long): DeviceSnapshot {
    val hardware = HardwareProfile(
        cpuArchitecture = "arm64",
        logicalCoreCount = 8,
        performanceCoreCount = 4,
        instructionSets = emptySet(),
        backends = emptyList(),
        memoryTopology = MemoryTopology.UNKNOWN,
        evidence = emptyList(),
    )
    val resources = ResourceSnapshot(
        additionalAllocatableHostBytes = 2_000_000L,
        additionalAllocatableGpuBytes = null,
        currentProcessBytes = 100_000L,
        freeStorageBytes = 2_000_000L,
        osPressureReserveHostBytes = 0L,
        observedAppFootprintNoiseP95Bytes = 0L,
        platformMinimumReserveHostBytes = 1L,
        lowMemory = false,
        thermalState = ThermalState.NOMINAL,
        powerPolicyState = PowerPolicyState.NORMAL,
        capturedAtEpochMs = capturedAt,
        evidence = emptyList(),
        confidence = ResourcePoolConfidence(host = Confidence.HIGH, storage = Confidence.HIGH),
    )
    return DeviceSnapshot(
        hardwareProfile = hardware,
        resources = resources,
        baseHostBudgetBytes = 1_000_000L,
        baseGpuBudgetBytes = null,
        baseSharedBudgetBytes = null,
        baseStorageBudgetBytes = 1_000_000L,
        isFresh = true,
        evidence = emptyList(),
        budgetConfidence = ResourcePoolConfidence(host = Confidence.HIGH, storage = Confidence.HIGH),
    )
}

private class FakeSettingsRepository : SettingsRepository {
    private val settings = MutableStateFlow(AppSettings())

    override fun getSettings(): Flow<AppSettings> = settings
    override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        this.settings.value = transform(this.settings.value)
    }

    override suspend fun updateRecommendationProfile(profile: RecommendationProfile) = Unit
    override suspend fun completeModelProfileOnboarding(profile: RecommendationProfile) = Unit
}

private class FakeStoragePathProvider(
    private val baseDirectory: File = File("/tmp/caraml-test"),
    private val realFileAccess: Boolean = false,
    private val availableStorageBytes: Long = 1_000_000L,
) : StoragePathProvider {
    override fun getModelsStorageDirectory(modelId: String): String = File(baseDirectory, modelId).path
    override fun getDatabasePath(): String = "/tmp/caraml-test.db"
    override fun fileExists(path: String): Boolean = realFileAccess && File(path).isFile
    override fun getAvailableStorageBytes(): Long = availableStorageBytes
    override fun getTotalStorageBytes(): Long = maxOf(availableStorageBytes, 2_000_000L)
    override fun isModelFileReadable(path: String): Boolean = realFileAccess && File(path).isFile && File(path).canRead()
    override fun isDirectoryReadable(path: String): Boolean = realFileAccess && File(path).isDirectory && File(path).canRead()
    override fun getFileSize(path: String): Long = if (realFileAccess) File(path).length() else 0L
    override fun deleteDownloadedModelContent(modelId: String, localPath: String): Boolean = false
}

private class FakeLocalModelDao(
    private val mainModels: List<LocalModelEntity> = emptyList(),
) : LocalModelDao {
    val updatedStatuses = mutableMapOf<String, String>()
    override suspend fun insert(entity: LocalModelEntity) = Unit
    override fun getAllDownloadedFiles(): Flow<List<LocalModelEntity>> = flowOf(emptyList())
    override fun getDownloadedFilesByType(modelType: String): Flow<List<LocalModelEntity>> = flowOf(emptyList())
    override suspend fun incrementUsageCount(modelId: String, filename: String) = Unit
    override fun getTotalDownloadedSizeBytes(): Flow<Long> = flowOf(0L)
    override suspend fun updateComponentStatus(modelId: String, status: String) {
        updatedStatuses[modelId] = status
    }
    override suspend fun getMainModels(): List<LocalModelEntity> = mainModels
    override suspend fun demoteMmprojFilesFromMain() = Unit
}

private class FakeDownloadedComponentDao : DownloadedComponentDao {
    override fun getAllComponents(): Flow<List<DownloadedComponentEntity>> = flowOf(emptyList())
    override suspend fun getComponentsForModel(modelId: String): List<DownloadedComponentEntity> = emptyList()
}
