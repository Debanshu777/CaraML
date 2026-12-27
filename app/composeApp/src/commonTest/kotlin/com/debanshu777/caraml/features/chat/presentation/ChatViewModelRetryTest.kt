package com.debanshu777.caraml.features.chat.presentation

import com.debanshu777.caraml.core.data.inference.DiffusionInferenceRepository
import com.debanshu777.caraml.core.data.inference.InferenceRepository
import com.debanshu777.caraml.core.data.inference.ModelLoadResult
import com.debanshu777.caraml.core.data.inference.PromptContextFullException
import com.debanshu777.caraml.core.data.settings.SettingsRepository
import com.debanshu777.caraml.core.media.GeneratedMediaStore
import com.debanshu777.caraml.core.platform.BackendKind
import com.debanshu777.caraml.core.platform.DeviceCapabilities
import com.debanshu777.caraml.core.platform.MemoryTopology
import com.debanshu777.caraml.core.performance.ModelLoadDiagnostics
import com.debanshu777.caraml.core.recommendation.AssessedPlans
import com.debanshu777.caraml.core.recommendation.AssessmentConfidence
import com.debanshu777.caraml.core.recommendation.Confidence
import com.debanshu777.caraml.core.recommendation.InferenceObservationPlan
import com.debanshu777.caraml.core.recommendation.InstalledModelLoadResolution
import com.debanshu777.caraml.core.recommendation.InstalledModelLoadPreparation
import com.debanshu777.caraml.core.recommendation.InstalledModelLoadResolver
import com.debanshu777.caraml.core.recommendation.KvCacheType
import com.debanshu777.caraml.core.recommendation.LlmRunPlan
import com.debanshu777.caraml.core.recommendation.LoadAdmission
import com.debanshu777.caraml.core.recommendation.LoadAdmissionReason
import com.debanshu777.caraml.core.recommendation.LoadRequest
import com.debanshu777.caraml.core.recommendation.ObservationModelIdentity
import com.debanshu777.caraml.core.recommendation.PlanAssessment
import com.debanshu777.caraml.core.recommendation.RecommendationProfile
import com.debanshu777.caraml.core.recommendation.RepositoryCommit
import com.debanshu777.caraml.core.recommendation.ResolvedArtifactComponent
import com.debanshu777.caraml.core.recommendation.canonicalDownloadRemoteObjectId
import com.debanshu777.caraml.core.recommendation.ResolvedLocalArtifact
import com.debanshu777.caraml.core.recommendation.RevisionIdentity
import com.debanshu777.caraml.core.recommendation.VerifiedArtifactLoadTarget
import com.debanshu777.caraml.core.recommendation.task6LlmDescriptor
import com.debanshu777.caraml.core.settings.AppSettings
import com.debanshu777.caraml.core.storage.localmodel.LocalModelDao
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity
import com.debanshu777.caraml.core.storage.localmodel.LocalModelRepository
import com.debanshu777.caraml.core.storage.localmodel.ModelType
import com.debanshu777.caraml.features.chat.domain.ChatConfig
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.data.history.ChatHistoryDao
import com.debanshu777.caraml.features.chat.data.history.ChatRecall
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.data.history.StoredMessage
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.chat.domain.usecase.GenerateResponseUseCase
import com.debanshu777.caraml.features.chat.domain.usecase.GetAvailableModelsUseCase
import com.debanshu777.caraml.features.chat.domain.usecase.ManageContextUseCase
import com.debanshu777.caraml.features.chat.domain.usecase.TrackModelUsageUseCase
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.DiffusionRunner
import com.debanshu777.caraml.sdk.plugin.llama.bridge.InferenceChunk
import com.debanshu777.caraml.sdk.plugin.llama.bridge.StopReason
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelRetryTest {
    @Test
    fun stoppingARecalledAnswerKeepsTheSourceWhenReopened() = runTest {
        val rows = RecordingHistory()
        val history = object : ChatHistoryDao by rows {
            override suspend fun recall(query: String, excludeId: String) =
                ChatRecall("source", "Rover notes", "The rover project codename is Juniper.")
        }
        withRecallModel({ history }) { vm, inference ->
            val id = vm.conversations.active.value.id
            inference.response = flow {
                emit(InferenceChunk(reasoningDelta = "", contentDelta = "Juniper"))
                awaitCancellation()
            }
            vm.sendMessage("What is our rover called?")
            vm.streamingState.first { it.streamingText == "Juniper" }
            vm.cancelGeneration()
            advanceUntilIdle()
            assertEquals("source", rows.messages(id).last().sourceChatId)
            vm.newConversation(false)
            vm.openConversation(id)
            advanceUntilIdle()
            val reply = vm.transcript.value.last()
            assertEquals(MessageDelivery.Stopped, reply.delivery)
            assertEquals("Juniper", reply.text)
            assertEquals("source", reply.sourceChatId)
        }
    }

    @Test
    fun recalledFactsReachOnlyTheModelAndTheVisibleAnswerLinksToItsSource() = runTest {
        val rows = RecordingHistory()
        val question = "  What is the rover project codename?  "
        val note = ChatRecall("source", "Rover notes", "The rover project codename is Juniper.")
        val history = object : ChatHistoryDao by rows {
            override suspend fun recall(query: String, excludeId: String): ChatRecall? {
                assertTrue(excludeId != note.id)
                return note.takeIf { query == question }
            }
        }
        withRecallModel({ history }) { vm, inference ->
            val id = vm.conversations.active.value.id
            val answer = vm.sendAndFinish(question)
            runCurrent()
            assertEquals(note.prompt(question), inference.prompts.single())
            assertTrue(inference.prompts.single().contains(note.excerpt))
            assertEquals(note.id, answer.sourceChatId)
            assertEquals(listOf(question, "A complete answer"), rows.messages(id).map { it.text })
            assertEquals(listOf(null, note.id), rows.messages(id).map { it.sourceChatId })
            assertEquals(question.trim(), rows.thread(id)?.title)

            val followUp = "How does a sundial work?"
            assertNull(vm.sendAndFinish(followUp).sourceChatId)
            assertEquals(followUp, inference.prompts.last())
            assertEquals("User: $question\nAssistant: A complete answer", inference.restoredExchanges.single())
            assertFalse(inference.restoredExchanges.single().contains(note.excerpt))
            vm.deleteConversation(note.id)
            runCurrent()
            assertTrue(vm.transcript.value.all { it.sourceChatId == null })
        }
    }

    @Test
    fun directNumberLookupsCannotSaveAnInventedCalculationAsTheAnswer() = runTest {
        val rows = RecordingHistory()
        val fact = ChatRecall("garden", "Willow", "The Willow garden has 18 lavender plants in raised beds.")
        val history = object : ChatHistoryDao by rows {
            override suspend fun recall(query: String, excludeId: String) = fact
        }
        withRecallModel({ history }) { vm, inference ->
            val question = "How many lavender plants are in the Willow garden?"
            inference.response = flow {
                emit(InferenceChunk(reasoningDelta = "", contentDelta = "There are 18 in raised beds. "))
                emit(InferenceChunk(reasoningDelta = "", contentDelta = "Subtract 18 from 72 to get 54."))
            }
            val answer = vm.sendAndFinish(question)
            runCurrent()
            assertEquals("garden", answer.sourceChatId)
            assertEquals("From your saved chat\n\n> ${fact.excerpt}", answer.text)
            assertEquals(answer.text, rows.messages(vm.conversations.active.value.id).last().text)
            assertEquals(MessageDelivery.Complete, answer.delivery)
            assertEquals("There are 18 plants.", fact.checkNumbers("There are 18 plants."))
            assertFalse(fact.isNumberLookup("How many plants would be left if we gave half away?"))
            assertFalse(fact.isNumberLookup("How many more if we buy 6 plants?"))
        }
    }

    @Test
    fun incognitoNeverResolvesStorageOrUsesAPreviousSavedFact() = runTest {
        var accesses = 0
        val dao = object : ChatHistoryDao by RecordingHistory() {
            override suspend fun recall(query: String, excludeId: String) = ChatRecall("other", "Plans", "Rover is Juniper.")
        }
        withRecallModel({ accesses++; dao }) { vm, inference ->
            assertEquals("other", vm.sendAndFinish("What is our rover called?").sourceChatId)
            runCurrent()
            val before = accesses
            vm.newConversation(temporary = true)
            assertTrue(vm.conversations.active.value.temporary)
            assertTrue(vm.transcript.value.isEmpty())
            val privateQuestion = "Repeat the rover codename"
            assertNull(vm.sendAndFinish(privateQuestion).sourceChatId)
            runCurrent()
            assertEquals(before, accesses)
            assertEquals(privateQuestion, inference.prompts.last())
            assertEquals("", inference.restoredExchanges.last())
        }
    }

    @Test
    fun unavailableHistoryAndLimitedContextFallBackToTheOriginalQuestion() = runTest {
        val question = "Which rover project?"
        val note = ChatRecall("other", "Rover", "Our rover project is called Juniper.")
        var attempts = 0
        val dao = object : ChatHistoryDao by RecordingHistory() {
            override suspend fun recall(query: String, excludeId: String): ChatRecall {
                if (++attempts == 1) error("History unavailable")
                return note
            }
        }
        withRecallModel({ dao }) { vm, inference ->
            assertNull(vm.sendAndFinish(question).sourceChatId)
            inference.usedTokens = 3_780
            assertNull(vm.sendAndFinish(question).sourceChatId)
            assertEquals(listOf(question, question), inference.prompts)
            assertEquals(2, attempts)
            inference.usedTokens = 0
            inference.response = flow {
                if (inference.prompts.last() != question) throw PromptContextFullException()
                emit(InferenceChunk(reasoningDelta = "", contentDelta = "Plain reply"))
            }
            val answer = vm.sendAndFinish(question)
            assertEquals(MessageDelivery.Complete, answer.delivery)
            assertNull(answer.sourceChatId)
            assertEquals("Plain reply", answer.text)
            assertEquals(listOf(note.prompt(question), question), inference.prompts.takeLast(2))
            assertEquals(6, vm.transcript.value.size)
        }
    }

    @Test
    fun prefillReportsPreparedContextBeforeAnyOutput() = runTest {
        withRecallModel({ RecordingHistory() }) { vm, inference ->
            inference.usedTokens = 414
            inference.response = flow { awaitCancellation() }
            vm.sendMessage("Which planet?")
            runCurrent()
            val stats = requireNotNull(vm.streamingState.value.liveStats)
            assertEquals(414, stats.contextUsed)
            assertEquals(4096, stats.contextLimit)
            assertEquals(0, stats.outputTokenCount)
            vm.cancelGeneration()
            runCurrent()
            assertNull(vm.streamingState.value.liveStats)
        }
    }

    @Test
    fun rejectedFollowUpCompactsPriorTurnsAndRetriesOnlyOnce() = runTest {
        withRecallModel({ RecordingHistory() }) { vm, inference ->
            vm.sendAndFinish("Tell me about Mars")
            inference.response = flow {
                if (inference.prompts.size == 2) throw PromptContextFullException()
                emit(InferenceChunk(reasoningDelta = "", contentDelta = "It has two moons"))
            }
            val answer = vm.sendAndFinish("How many moons?")
            assertEquals("It has two moons", answer.text)
            assertEquals(listOf("Tell me about Mars", "How many moons?", "How many moons?"), inference.prompts)
            assertEquals("User: Tell me about Mars\nAssistant: A complete answer", inference.restoredExchanges.last())
            assertEquals(4, vm.transcript.value.size)
            inference.response = flow { throw PromptContextFullException() }
            assertEquals(MessageDelivery.Error, vm.sendAndFinish("Still too big").delivery)
            assertEquals(2, inference.prompts.count { it == "Still too big" })
        }
    }

    @Test
    fun cancellingDuringRecallDoesNotStartInferenceOrLeaveTheTurnReserved() = runTest {
        val started = CompletableDeferred<Unit>()
        val history = object : ChatHistoryDao by RecordingHistory() {
            override suspend fun recall(query: String, excludeId: String): ChatRecall? {
                started.complete(Unit)
                awaitCancellation()
            }
        }
        withRecallModel({ history }) { vm, inference ->
            vm.sendMessage("Recall my rover project")
            started.await()
            vm.cancelGeneration()
            runCurrent()
            assertTrue(inference.prompts.isEmpty())
            assertEquals(MessageDelivery.Stopped, vm.transcript.value.last().delivery)
            assertNull(vm.transcript.value.last().sourceChatId)
            assertFalse(assertIs<ChatUiState.Ready>(vm.uiState.value).isGenerating)
        }
    }

    private suspend fun ChatViewModel.sendAndFinish(question: String): ChatMessage {
        val expected = transcript.value.size + 2
        sendMessage(question)
        // A new thread may have the same message count as the previous UI snapshot.
        val replyId = transcript.value.last().id
        val state = uiState.first {
            it is ChatUiState.Ready && !it.isGenerating && it.messages.size == expected &&
                it.messages.last().id == replyId && it.messages.last().delivery != null
        }
        return assertIs<ChatUiState.Ready>(state).messages.last()
    }

    private suspend fun TestScope.withRecallModel(
        provider: () -> ChatHistoryDao,
        block: suspend (ChatViewModel, RecordingInferenceRepository) -> Unit,
    ) {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val model = textModel()
            val request = loadRequest(model, "fresh-cpu", BackendKind.CPU)
            val inference = RecordingInferenceRepository(request)
            val local = LocalModelRepository(StaticLocalModelDao(model))
            val vm = ChatViewModel(
                getAvailableModels = GetAvailableModelsUseCase(local, ChatConfig()),
                generateResponse = GenerateResponseUseCase(inference),
                manageContext = ManageContextUseCase(inference, ChatConfig()),
                trackModelUsage = TrackModelUsageUseCase(local),
                inferenceRepository = inference,
                diffusionRepository = DiffusionInferenceRepository(DiffusionRunner(), DeviceCapabilities(), StaticSettingsRepository()),
                generatedMediaStore = GeneratedMediaStore(baseDirectory = "/tmp", sessionId = "recall"),
                installedModelLoadRequestResolver = RecordingResolver(ArrayDeque(listOf(InstalledModelLoadResolution.Ready(request)))),
                modelLoadDispatcher = dispatcher,
                releaseDiffusionModel = {},
                historyProvider = provider,
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect() }
            advanceUntilIdle()
            block(vm, inference)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun frequentChatModelsDoNotHideImageAndVideoInventory() = runTest {
        val textModels = (1L..4L).map { id -> textModel().copy(id = id, modelType = ModelType.TEXT) }
        val image = textModel().copy(id = 5, modelType = ModelType.IMAGE)
        val video = textModel().copy(id = 6, modelType = ModelType.VIDEO)
        val inventory = MutableStateFlow(textModels + image + video)
        val dao = object : LocalModelDao by StaticLocalModelDao(textModels.first()) {
            override fun getAllDownloadedFiles(): Flow<List<LocalModelEntity>> = inventory
        }
        val available = GetAvailableModelsUseCase(LocalModelRepository(dao), ChatConfig())

        assertEquals(textModels.take(3) + image + video, available().first())
        inventory.value = listOf(image, video) + textModels.reversed()
        assertEquals(listOf(image, video) + textModels.reversed().take(3), available().first())
    }

    @Test
    fun switchingWorkspacesRestoresEachTranscriptAndOnlyTextReachesTheChatContext() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val text = textModel()
            val image = text.copy(id = 8, filename = "image.gguf", modelType = ModelType.IMAGE)
            val video = text.copy(id = 9, filename = "video.gguf", modelType = ModelType.VIDEO)
            val inventory = MutableStateFlow(listOf(text, image, video))
            val localModels = LocalModelRepository(object : LocalModelDao by StaticLocalModelDao(text) {
                override fun getAllDownloadedFiles() = inventory
            })
            val inference = RecordingInferenceRepository(loadRequest(text, "fresh-cpu", BackendKind.CPU))
            val runner = DiffusionRunner()
            val history = RecordingHistory()
            val viewModel = ChatViewModel(
                historyProvider = { history },
                getAvailableModels = GetAvailableModelsUseCase(localModels, ChatConfig()),
                generateResponse = GenerateResponseUseCase(inference),
                manageContext = ManageContextUseCase(inference, ChatConfig()),
                trackModelUsage = TrackModelUsageUseCase(localModels),
                inferenceRepository = inference,
                diffusionRepository = DiffusionInferenceRepository(
                    runner = runner,
                    deviceCapabilities = DeviceCapabilities(),
                    settingsRepository = StaticSettingsRepository(),
                ),
                generatedMediaStore = GeneratedMediaStore(baseDirectory = "/tmp", sessionId = "workspace-isolation"),
                installedModelLoadRequestResolver = object : InstalledModelLoadResolver {
                    override suspend fun prepare(model: LocalModelEntity, expectedMode: GenerationMode) =
                        InstalledModelLoadPreparation.Terminal(
                            InstalledModelLoadResolution.Ready(loadRequest(model, "fresh-cpu", BackendKind.CPU)),
                        )

                    override suspend fun resolve(preparation: InstalledModelLoadPreparation.Ready) =
                        error("The fixture supplies an already resolved request")
                },
                modelLoadDispatcher = dispatcher,
                releaseDiffusionModel = {},
                loadDiffusionModel = { ModelLoadResult.Success(contextSize = 0) },
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
            advanceUntilIdle()
            viewModel.sendMessage("Text question")
            val initial = assertIs<ChatUiState.Ready>(
                viewModel.uiState.first { it is ChatUiState.Ready && !it.isGenerating && it.messages.size == 2 },
            ).messages
            assertEquals(MessageDelivery.Complete, initial.last().delivery)

            fun open(mode: GenerationMode): ChatUiState.Ready {
                viewModel.setGenerationMode(mode)
                advanceUntilIdle()
                return assertIs<ChatUiState.Ready>(viewModel.uiState.value).also {
                    assertEquals(mode, it.generationMode)
                }
            }

            // The prompt is reserved synchronously. Stop without requiring a native model.
            assertTrue(open(GenerationMode.Image).messages.isEmpty())
            val imageId = viewModel.conversations.active.value.id
            viewModel.sendMessage("Image prompt")
            viewModel.cancelGeneration()
            if (runner.supportsVideoGeneration()) {
                assertTrue(open(GenerationMode.Video).messages.isEmpty())
                viewModel.sendMessage("Video prompt")
                viewModel.cancelGeneration()
                assertEquals("Image prompt", open(GenerationMode.Image).messages.first().text)
                assertEquals("Video prompt", open(GenerationMode.Video).messages.first().text)
            }
            assertEquals(initial, open(GenerationMode.Text).messages)
            viewModel.sendMessage("Continue")
            viewModel.uiState.first { it is ChatUiState.Ready && !it.isGenerating && it.messages.size == 4 }
            assertEquals(listOf("Text question", "Continue"), inference.prompts)
            assertEquals(listOf("User: Text question\nAssistant: A complete answer"), inference.restoredExchanges)
            val savedId = viewModel.conversations.active.value.id
            viewModel.newConversation(temporary = true)
            viewModel.sendMessage("Private")
            viewModel.uiState.first { it is ChatUiState.Ready && !it.isGenerating && it.messages.firstOrNull()?.text == "Private" }
            assertEquals("", inference.restoredExchanges.last())
            viewModel.openConversation(savedId)
            advanceUntilIdle()
            assertEquals(4, history.messages(savedId).size)
            assertEquals(GenerationMode.Image, history.thread(imageId)?.mode)
            assertEquals("Image prompt", history.messages(imageId).first().text)
            assertEquals("Stopped", history.messages(imageId).last().delivery)
            assertEquals("Text question", viewModel.transcript.value.first().text)
            viewModel.sendMessage("Reopened")
            viewModel.uiState.first { it is ChatUiState.Ready && !it.isGenerating && it.messages.size == 6 }
            assertTrue("Continue" in inference.restoredExchanges.last())
            assertTrue("Private" !in inference.restoredExchanges.last())
            assertEquals("Image prompt", open(GenerationMode.Image).messages.first().text)

            viewModel.newConversation(temporary = true)
            val privateImage = viewModel.conversations.active.value
            assertEquals(GenerationMode.Image, privateImage.mode)
            viewModel.sendMessage("Private image")
            viewModel.cancelGeneration()
            viewModel.openConversation(savedId, GenerationMode.Text)
            advanceUntilIdle()
            assertEquals(savedId, viewModel.conversations.active.value.id)
            assertEquals(6, viewModel.transcript.value.size)
            assertTrue(history.messages(privateImage.id).isEmpty())
            assertEquals("Private image", open(GenerationMode.Image).messages.first().text)
            assertEquals(privateImage, viewModel.conversations.active.value)

            inventory.value = emptyList()
            advanceUntilIdle()
            assertIs<ChatUiState.NoModels>(viewModel.uiState.value)
            val savedVideo = ChatThread("video-history", "Travel", 1, mode = GenerationMode.Video)
            history.save(savedVideo, listOf(StoredMessage(savedVideo.id, 0, "q", "User", "Moving train")))
            viewModel.openConversation(savedVideo.id, GenerationMode.Video)
            advanceUntilIdle()
            assertEquals(GenerationMode.Video, viewModel.generationMode.value)
            assertEquals(savedVideo.id, viewModel.conversations.active.value.id)
            assertEquals("Moving train", viewModel.transcript.value.single().text)
            // The original single-argument entry point resolves mode from Room too.
            viewModel.openConversation(imageId)
            advanceUntilIdle()
            assertEquals(GenerationMode.Image, viewModel.generationMode.value)
            assertEquals("Image prompt", viewModel.transcript.value.first().text)
            viewModel.setGenerationMode(GenerationMode.Text)
            assertEquals(savedId, viewModel.conversations.active.value.id)
            assertEquals("Reopened", viewModel.transcript.value[4].text)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun emptyInventoryReadinessRequiresPersistedEmissionAndSettledSelection() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val persistedInventory = CompletableDeferred<Unit>()
            val releaseFinished = CompletableDeferred<Unit>()
            val model = textModel()
            val request = loadRequest(model, "first", BackendKind.CPU)
            val inference = RecordingInferenceRepository(request)
            val resolver = RecordingResolver(ArrayDeque(listOf(InstalledModelLoadResolution.Ready(request))))
            val installed = CompletableDeferred<Unit>()
            val dao = object : LocalModelDao by StaticLocalModelDao(model) {
                override fun getAllDownloadedFiles(): Flow<List<LocalModelEntity>> = flow {
                    persistedInventory.await()
                    emit(emptyList())
                    installed.await()
                    emit(listOf(model))
                }
            }
            val localModels = LocalModelRepository(dao)
            val viewModel = ChatViewModel(
                getAvailableModels = GetAvailableModelsUseCase(localModels, ChatConfig()),
                generateResponse = GenerateResponseUseCase(inference),
                manageContext = ManageContextUseCase(inference, ChatConfig()),
                trackModelUsage = TrackModelUsageUseCase(localModels),
                inferenceRepository = inference,
                diffusionRepository = DiffusionInferenceRepository(DiffusionRunner(), DeviceCapabilities(), StaticSettingsRepository()),
                generatedMediaStore = GeneratedMediaStore(baseDirectory = "/tmp", sessionId = "empty-inventory-readiness"),
                installedModelLoadRequestResolver = resolver,
                modelLoadDispatcher = dispatcher,
                releaseDiffusionModel = { releaseFinished.await() },
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
            advanceUntilIdle()
            assertIs<ChatUiState.NoModels>(viewModel.uiState.value)
            assertFalse(viewModel.inventoryInitialized.value, "The placeholder empty UI is not persisted inventory readiness")

            persistedInventory.complete(Unit)
            advanceUntilIdle()
            assertFalse(viewModel.inventoryInitialized.value, "Selection teardown has not settled")

            releaseFinished.complete(Unit)
            advanceUntilIdle()
            assertIs<ChatUiState.NoModels>(viewModel.uiState.value)
            assertTrue(viewModel.inventoryInitialized.value, "A persisted empty inventory is a valid ready state")
            viewModel.onAppBackgrounded()
            advanceUntilIdle()
            installed.complete(Unit)
            advanceUntilIdle()
            assertEquals(0, resolver.calls)
            assertTrue(inference.loadedAssessmentKeys.isEmpty())
            viewModel.onAppForegrounded()
            advanceUntilIdle()
            assertEquals(listOf("first"), inference.loadedAssessmentKeys)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun installedModelOutsidePickerStaysSelectedUntilItIsRemoved() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val first = textModel()
            val otherModels = (1L..3L).map { offset ->
                first.copy(id = first.id + offset, filename = "model-$offset.gguf")
            }
            val outsidePicker = otherModels.last()
            val inventory = MutableStateFlow(listOf(first) + otherModels)
            val dao = object : LocalModelDao by StaticLocalModelDao(first) {
                override fun getAllDownloadedFiles(): Flow<List<LocalModelEntity>> = inventory
            }
            val firstLoad = loadRequest(first, "first", BackendKind.CPU)
            val outsideLoad = loadRequest(outsidePicker, "outside", BackendKind.CPU)
            val resolver = RecordingResolver(ArrayDeque(listOf(firstLoad, outsideLoad, firstLoad).map {
                InstalledModelLoadResolution.Ready(it)
            }))
            val inference = RecordingInferenceRepository(firstLoad)
            val localModels = LocalModelRepository(dao)
            val viewModel = ChatViewModel(
                getAvailableModels = GetAvailableModelsUseCase(localModels, ChatConfig()),
                generateResponse = GenerateResponseUseCase(inference),
                manageContext = ManageContextUseCase(inference, ChatConfig()),
                trackModelUsage = TrackModelUsageUseCase(localModels),
                inferenceRepository = inference,
                diffusionRepository = DiffusionInferenceRepository(DiffusionRunner(), DeviceCapabilities(), StaticSettingsRepository()),
                generatedMediaStore = GeneratedMediaStore(baseDirectory = "/tmp", sessionId = "removed-selection"),
                installedModelLoadRequestResolver = resolver,
                modelLoadDispatcher = dispatcher,
                releaseDiffusionModel = {},
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
            advanceUntilIdle()

            viewModel.selectModel(outsidePicker)
            advanceUntilIdle()
            val ready = assertIs<ChatUiState.Ready>(viewModel.uiState.value)
            assertEquals(outsidePicker.id, ready.selectedModel?.id)
            assertTrue(ready.topModels.none { it.id == outsidePicker.id })

            inventory.value = inventory.value.map { it.copy(usageCount = 1) }
            advanceUntilIdle()
            assertEquals(outsidePicker.id, assertIs<ChatUiState.Ready>(viewModel.uiState.value).selectedModel?.id)

            inventory.value = inventory.value.filter { it.id != outsidePicker.id }
            advanceUntilIdle()
            assertEquals(first.id, assertIs<ChatUiState.Ready>(viewModel.uiState.value).selectedModel?.id)
            assertEquals(listOf("first", "outside", "first"), inference.loadedAssessmentKeys)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun readySameSelectionReusesBeforeTeardownButContextChangeLoadsNormally() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val previousForceFullReload = ModelLoadDiagnostics.forceFullReloadForMeasurement
        Dispatchers.setMain(dispatcher)
        try {
            val model = textModel()
            val request = loadRequest(model, "fresh-cpu", BackendKind.CPU)
            val changed = model.copy(contextLength = 2_048)
            val resolver = RecordingResolver(ArrayDeque(listOf(
                InstalledModelLoadResolution.Ready(request),
                InstalledModelLoadResolution.Ready(request),
                InstalledModelLoadResolution.Ready(request.copy(model = changed)),
            )))
            val inference = RecordingInferenceRepository(request).apply {
                reuse = { candidate, _ ->
                    if (candidate.copy(usageCount = 0) == model) ModelLoadResult.Success(4_096) else null
                }
            }
            val localModels = LocalModelRepository(StaticLocalModelDao(model))
            val viewModel = ChatViewModel(
                getAvailableModels = GetAvailableModelsUseCase(localModels, ChatConfig()),
                generateResponse = GenerateResponseUseCase(inference),
                manageContext = ManageContextUseCase(inference, ChatConfig()),
                trackModelUsage = TrackModelUsageUseCase(localModels),
                inferenceRepository = inference,
                diffusionRepository = DiffusionInferenceRepository(DiffusionRunner(), DeviceCapabilities(), StaticSettingsRepository()),
                generatedMediaStore = GeneratedMediaStore(baseDirectory = "/tmp", sessionId = "resident-selection"),
                installedModelLoadRequestResolver = resolver,
                modelLoadDispatcher = dispatcher,
                releaseDiffusionModel = {},
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
            advanceUntilIdle()
            assertIs<ChatUiState.Ready>(viewModel.uiState.value)
            val priorUnloads = inference.unloadCalls
            val priorCancels = inference.cancelCalls

            viewModel.selectModel(model.copy(usageCount = 1))
            advanceUntilIdle()
            assertIs<ChatUiState.Ready>(viewModel.uiState.value)
            assertEquals(1, inference.reuseCalls)
            assertEquals(1, resolver.calls)
            assertEquals(listOf("fresh-cpu"), inference.loadedAssessmentKeys)
            assertEquals(priorUnloads, inference.unloadCalls)
            assertEquals(priorCancels, inference.cancelCalls)

            ModelLoadDiagnostics.forceFullReloadForMeasurement = true
            viewModel.selectModel(model.copy(usageCount = 1))
            advanceUntilIdle()
            assertIs<ChatUiState.Ready>(viewModel.uiState.value)
            assertEquals(1, inference.reuseCalls, "Measurement control must take the full original path")
            assertEquals(2, resolver.calls)
            assertEquals(priorUnloads + 1, inference.unloadCalls)
            ModelLoadDiagnostics.forceFullReloadForMeasurement = false

            viewModel.selectModel(changed)
            advanceUntilIdle()
            assertIs<ChatUiState.Ready>(viewModel.uiState.value)
            assertEquals(2, inference.reuseCalls)
            assertEquals(3, resolver.calls)
            assertEquals(listOf("fresh-cpu", "fresh-cpu", "fresh-cpu"), inference.loadedAssessmentKeys)
            assertEquals(priorUnloads + 2, inference.unloadCalls)
        } finally {
            ModelLoadDiagnostics.forceFullReloadForMeasurement = previousForceFullReload
            Dispatchers.resetMain()
        }
    }

    @Test
    fun replacementCancelsSuspendedReuseAndCannotPublishItsOldReadyResult() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val model = textModel()
            val request = loadRequest(model, "fresh-cpu", BackendKind.CPU)
            val changed = model.copy(contextLength = 2_048)
            val entered = CompletableDeferred<Unit>()
            var reuseCancelled = false
            val inference = RecordingInferenceRepository(request).apply {
                reuse = { _, _ ->
                    entered.complete(Unit)
                    try { awaitCancellation() } finally { reuseCancelled = true }
                }
            }
            val resolver = RecordingResolver(ArrayDeque(listOf(
                InstalledModelLoadResolution.Ready(request),
                InstalledModelLoadResolution.Ready(request.copy(model = changed)),
            )))
            val localModels = LocalModelRepository(StaticLocalModelDao(model))
            val viewModel = ChatViewModel(
                getAvailableModels = GetAvailableModelsUseCase(localModels, ChatConfig()),
                generateResponse = GenerateResponseUseCase(inference),
                manageContext = ManageContextUseCase(inference, ChatConfig()),
                trackModelUsage = TrackModelUsageUseCase(localModels),
                inferenceRepository = inference,
                diffusionRepository = DiffusionInferenceRepository(DiffusionRunner(), DeviceCapabilities(), StaticSettingsRepository()),
                generatedMediaStore = GeneratedMediaStore(baseDirectory = "/tmp", sessionId = "resident-replacement"),
                installedModelLoadRequestResolver = resolver,
                modelLoadDispatcher = dispatcher,
                releaseDiffusionModel = {},
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
            advanceUntilIdle()
            viewModel.selectModel(model)
            entered.await()
            viewModel.selectModel(changed)
            advanceUntilIdle()
            assertTrue(reuseCancelled)
            assertIs<ChatUiState.Ready>(viewModel.uiState.value)
            assertEquals(1, inference.reuseCalls, "A loading attempt must not enter resident reuse")
            assertEquals(2, resolver.calls)
            assertEquals(listOf("fresh-cpu", "fresh-cpu"), inference.loadedAssessmentKeys)
        } finally { Dispatchers.resetMain() }
    }

    @Test
    fun compactedReplyKeepsOneMessageAcrossParserResyncAndCountsAllSegments() = runTest {
        withRecallModel({ RecordingHistory() }) { vm, inference ->
            inference.response = flow {
                if (inference.prompts.size == 1) {
                    inference.responseStopReason = StopReason.CONTEXT_FULL
                    emit(InferenceChunk("thinking", "The planet is"))
                } else {
                    inference.responseStopReason = StopReason.EOG
                    emit(InferenceChunk("", "Pluto"))
                    emit(InferenceChunk("", "Mars.", contentResync = true, isTokenEvent = false))
                }
            }
            val message = vm.sendAndFinish("Where are we?")
            assertEquals(MessageDelivery.Complete, message.delivery)
            assertEquals("The planet is Mars.", message.text)
            assertEquals("thinking", message.thinking)
            assertEquals(2, message.inferenceMetrics?.tokenCount)
            assertEquals(listOf("Where are we?", "The planet is Mars."), vm.transcript.value.map { it.text })
            assertEquals("User: Where are we?\nAssistant: The planet is", inference.restoredExchanges.last())
            assertEquals(2, inference.prompts.size)
        }
    }

    @Test
    fun stoppingDuringCompactionPreservesThePartialReplyAndNeverResumes() = runTest {
        withRecallModel({ RecordingHistory() }) { vm, inference ->
            inference.aboveThreshold = false
            inference.responseStopReason = StopReason.CONTEXT_FULL
            inference.resetGate = CompletableDeferred()
            vm.sendMessage("Tell a story")
            inference.resetStarted.await()
            assertTrue(vm.streamingState.value.isCompacting)
            assertEquals("A complete answer", vm.streamingState.value.streamingText)
            val reserved = vm.transcript.value.last().id
            vm.cancelGeneration()
            inference.resetGate!!.complete(Unit)
            vm.uiState.first { it is ChatUiState.Ready && !it.isGenerating && it.messages.size == 2 }
            assertEquals(listOf("Tell a story"), inference.prompts)
            val stopped = vm.transcript.value.last()
            assertEquals(reserved, stopped.id)
            assertEquals("A complete answer", stopped.text)
            assertEquals(MessageDelivery.Stopped, stopped.delivery)
        }
    }

    @Test
    fun repeatedFullWindowsAreBoundedAndRejectedContinuationsNeverReplayThePrompt() = runTest {
        withRecallModel({ RecordingHistory() }) { vm, inference ->
            inference.responseStopReason = StopReason.CONTEXT_FULL
            inference.response = flow { emit(InferenceChunk("", "part${inference.prompts.size}")) }
            val limited = vm.sendAndFinish("Write a long story")
            assertEquals(MessageDelivery.ContextLimit, limited.delivery)
            assertEquals("part1 part2 part3", limited.text)
            assertEquals(3, limited.inferenceMetrics?.tokenCount)
            assertEquals(3, inference.prompts.size)
            inference.response = flow {
                if (inference.prompts.last() != "Next") throw PromptContextFullException()
                emit(InferenceChunk("", "Saved text"))
            }
            val rejected = vm.sendAndFinish("Next")
            assertEquals(MessageDelivery.ContextLimit, rejected.delivery)
            assertEquals("Saved text", rejected.text)
            assertEquals(1, inference.prompts.count { it == "Next" })
            assertEquals(4, vm.transcript.value.size)
        }
    }

    @Test
    fun tokenAndContextLimitsPreserveTextAndNeverReportAnEmptyAnswerAsComplete() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val model = textModel()
            val request = loadRequest(model, "fresh-cpu", BackendKind.CPU)
            val inference = RecordingInferenceRepository(request).apply { aboveThreshold = false }
            val localModels = LocalModelRepository(StaticLocalModelDao(model))
            val viewModel = ChatViewModel(
                getAvailableModels = GetAvailableModelsUseCase(localModels, ChatConfig()),
                generateResponse = GenerateResponseUseCase(inference),
                manageContext = ManageContextUseCase(inference, ChatConfig()),
                trackModelUsage = TrackModelUsageUseCase(localModels),
                inferenceRepository = inference,
                diffusionRepository = DiffusionInferenceRepository(DiffusionRunner(), DeviceCapabilities(), StaticSettingsRepository()),
                generatedMediaStore = GeneratedMediaStore(baseDirectory = "/tmp", sessionId = "reply-limit"),
                installedModelLoadRequestResolver = RecordingResolver(ArrayDeque(listOf(InstalledModelLoadResolution.Ready(request)))),
                modelLoadDispatcher = dispatcher,
                releaseDiffusionModel = {},
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
            advanceUntilIdle()
            val cases = listOf(
                Triple(StopReason.MAX_TOKENS, "", "TokenLimit"),
                Triple(StopReason.MAX_TOKENS, "Partial answer", "TokenLimit"),
                Triple(StopReason.CONTEXT_FULL, "Partial answer", "ContextLimit"),
                Triple(StopReason.EOG, "", "NoAnswer"),
                Triple(StopReason.EOG, "  ", "NoAnswer"),
                Triple(StopReason.EOG, "Complete answer", "Complete"),
            )
            var messageCount = 0
            for ((stop, answer, expected) in cases) {
                inference.responseStopReason = stop
                inference.response = flow { emit(InferenceChunk(reasoningDelta = "Model reasoning", contentDelta = answer)) }
                viewModel.sendMessage("Explain dark matter")
                messageCount += 2
                val terminal = assertIs<ChatUiState.Ready>(viewModel.uiState.first { it is ChatUiState.Ready && !it.isGenerating && it.messages.size == messageCount }).messages.last()
                assertEquals(expected, terminal.delivery?.name)
                assertEquals(answer, terminal.text)
                assertEquals("Model reasoning", terminal.thinking)
            }
        } finally { Dispatchers.resetMain() }
    }


    @Test
    fun compressionOwnsTheTurnBeforeSuspendingAndPreservesTheSubmittedPrompt() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val model = textModel()
            val request = loadRequest(model, "fresh-cpu", BackendKind.CPU)
            val inference = RecordingInferenceRepository(request).apply {
                resetGate = CompletableDeferred()
            }
            val localModels = LocalModelRepository(StaticLocalModelDao(model))
            val viewModel = ChatViewModel(
                getAvailableModels = GetAvailableModelsUseCase(localModels, ChatConfig()),
                generateResponse = GenerateResponseUseCase(inference),
                manageContext = ManageContextUseCase(inference, ChatConfig()),
                trackModelUsage = TrackModelUsageUseCase(localModels),
                inferenceRepository = inference,
                diffusionRepository = DiffusionInferenceRepository(
                    runner = DiffusionRunner(),
                    deviceCapabilities = DeviceCapabilities(),
                    settingsRepository = StaticSettingsRepository(),
                ),
                generatedMediaStore = GeneratedMediaStore(baseDirectory = "/tmp", sessionId = "compression-admission"),
                installedModelLoadRequestResolver = RecordingResolver(
                    ArrayDeque(listOf(InstalledModelLoadResolution.Ready(request))),
                ),
                modelLoadDispatcher = dispatcher,
                releaseDiffusionModel = {},
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
            advanceUntilIdle()
            val prompt = "explain ADMX in more details"
            viewModel.sendMessage(prompt)
            inference.resetStarted.await()
            runCurrent()
            val busy = assertIs<ChatUiState.Ready>(viewModel.uiState.value)
            assertTrue(busy.isGenerating, "Compression must reserve the turn before it suspends")
            assertEquals(listOf(prompt), busy.messages.filter { it.role == com.debanshu777.caraml.features.chat.data.MessageRole.User }.map { it.text })
            viewModel.sendMessage("e")
            runCurrent()
            assertEquals(1, inference.resetCalls)
            inference.resetGate!!.complete(Unit)
            val finished = assertIs<ChatUiState.Ready>(
                viewModel.uiState.first { it is ChatUiState.Ready && !it.isGenerating },
            )
            assertEquals(listOf(prompt), inference.prompts)
            assertEquals(false, finished.isGenerating)
            assertEquals(2, finished.messages.size, "Compression status must not become chat history")
            assertEquals(MessageDelivery.Complete, finished.messages.last().delivery)

            // The reservation must also cover compression after a context-full response.
            inference.aboveThreshold = false
            inference.responseStopReason = StopReason.CONTEXT_FULL
            inference.resetGate = CompletableDeferred()
            inference.resetStarted = CompletableDeferred()
            viewModel.sendMessage("follow-up")
            inference.resetStarted.await()
            runCurrent()
            assertTrue(assertIs<ChatUiState.Ready>(viewModel.uiState.value).isGenerating)
            assertTrue(viewModel.streamingState.value.isCompacting)
            viewModel.sendMessage("must not interleave")
            inference.responseStopReason = StopReason.EOG
            inference.response = flow { emit(InferenceChunk("", "continues")) }
            inference.resetGate!!.complete(Unit)
            viewModel.uiState.first { it is ChatUiState.Ready && !it.isGenerating }
            assertEquals(listOf(prompt, "follow-up"), inference.prompts.take(2))
            assertEquals(3, inference.prompts.size)
            assertEquals("A complete answer continues", viewModel.transcript.value.last().text)
            assertEquals(4, viewModel.transcript.value.size)
            assertEquals(2, inference.resetCalls)

            viewModel.sendMessage("cancel before the coroutine starts")
            viewModel.cancelGeneration()
            runCurrent()
            assertEquals(false, assertIs<ChatUiState.Ready>(viewModel.uiState.value).isGenerating)
            assertEquals(
                MessageDelivery.Stopped,
                assertIs<ChatUiState.Ready>(viewModel.uiState.value).messages.last().delivery,
            )
            assertEquals(3, inference.prompts.size)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun interruptionPathsPreservePartialRepliesAndErrorsHaveTheirOwnDeliveryState() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val model = textModel()
            val request = loadRequest(model, "fresh-cpu", BackendKind.CPU)
            val inference = RecordingInferenceRepository(request).apply {
                response = flow {
                    emit(InferenceChunk(reasoningDelta = "Let me think", contentDelta = "A little answer"))
                    awaitCancellation()
                }
            }
            val localModels = LocalModelRepository(StaticLocalModelDao(model))
            val viewModel = ChatViewModel(
                getAvailableModels = GetAvailableModelsUseCase(localModels, ChatConfig()),
                generateResponse = GenerateResponseUseCase(inference),
                manageContext = ManageContextUseCase(inference, ChatConfig()),
                trackModelUsage = TrackModelUsageUseCase(localModels),
                inferenceRepository = inference,
                diffusionRepository = DiffusionInferenceRepository(
                    runner = DiffusionRunner(),
                    deviceCapabilities = DeviceCapabilities(),
                    settingsRepository = StaticSettingsRepository(),
                ),
                generatedMediaStore = GeneratedMediaStore(baseDirectory = "/tmp", sessionId = "message-delivery"),
                installedModelLoadRequestResolver = RecordingResolver(
                    ArrayDeque(List(3) { InstalledModelLoadResolution.Ready(request) }),
                ),
                modelLoadDispatcher = dispatcher,
                releaseDiffusionModel = {},
            )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect() }
            advanceUntilIdle()

            viewModel.sendMessage("Start a reply")
            viewModel.streamingState.first { it.streamingText == "A little answer" }
            viewModel.cancelGeneration()
            val stopped = assertIs<ChatUiState.Ready>(
                viewModel.uiState.first { it is ChatUiState.Ready && !it.isGenerating },
            ).messages.last()
            assertEquals(MessageDelivery.Stopped, stopped.delivery)
            assertEquals("A little answer", stopped.text)
            assertEquals("Let me think", stopped.thinking)
            assertEquals(null, viewModel.streamingState.value.streamingMessageId)

            inference.response = flow { error("Test generation failure") }
            viewModel.sendMessage("Try again")
            val failed = assertIs<ChatUiState.Ready>(
                viewModel.uiState.first { it is ChatUiState.Ready && !it.isGenerating && it.messages.size == 4 },
            )
            assertEquals(MessageDelivery.Error, failed.messages.last().delivery)
            assertEquals("Something went wrong. Please try again.", failed.messages.last().text)
            assertEquals(stopped, failed.messages[1], "A new turn must not replace the stopped reply")

            inference.response = flow {
                emit(InferenceChunk(reasoningDelta = "More thinking", contentDelta = "Another partial reply"))
                awaitCancellation()
            }
            viewModel.sendMessage("Change the loaded model")
            viewModel.streamingState.first { it.streamingText == "Another partial reply" }
            viewModel.selectModel(model)
            val reloaded = assertIs<ChatUiState.Ready>(
                viewModel.uiState.first { it is ChatUiState.Ready && !it.isGenerating && it.messages.size == 6 },
            )
            assertEquals(MessageDelivery.Stopped, reloaded.messages.last().delivery)
            assertEquals("Another partial reply", reloaded.messages.last().text)
            assertEquals("More thinking", reloaded.messages.last().thinking)

            viewModel.sendMessage("Switch the creation mode")
            viewModel.streamingState.first { it.streamingText == "Another partial reply" }
            viewModel.setGenerationMode(GenerationMode.Image)
            viewModel.uiState.first { it is ChatUiState.NoModelsForMode }
            viewModel.setGenerationMode(GenerationMode.Text)
            val restored = assertIs<ChatUiState.Ready>(
                viewModel.uiState.first { it is ChatUiState.Ready && !it.isGenerating && it.messages.size == 8 },
            )
            assertEquals(MessageDelivery.Stopped, restored.messages.last().delivery)
            assertEquals("Another partial reply", restored.messages.last().text)
            assertEquals("More thinking", restored.messages.last().thinking)

            val failAfterPartialOutput = CompletableDeferred<Unit>()
            inference.response = flow {
                emit(InferenceChunk(reasoningDelta = "Useful reasoning", contentDelta = "Keep this partial output"))
                failAfterPartialOutput.await()
                error("Failure after the first output")
            }
            viewModel.sendMessage("Fail after some output")
            viewModel.streamingState.first { it.streamingText == "Keep this partial output" }
            failAfterPartialOutput.complete(Unit)
            val partialFailure = assertIs<ChatUiState.Ready>(
                viewModel.uiState.first { it is ChatUiState.Ready && !it.isGenerating && it.messages.size == 10 },
            ).messages.last()
            assertEquals(MessageDelivery.Error, partialFailure.delivery)
            assertEquals("Keep this partial output", partialFailure.text)
            assertEquals("Useful reasoning", partialFailure.thinking)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun postAssessmentCpuAlternativeLoadsOnceAndNoticeIsBoundToItsAttempt() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val model = textModel()
            val cpuRequest = loadRequest(model, "post-release-cpu", BackendKind.CPU)
            val resolver = RecordingResolver(
                ArrayDeque(
                    listOf(
                        InstalledModelLoadResolution.SafeAlternative(
                            primaryReason = com.debanshu777.caraml.core.recommendation.AssessmentReason.MEMORY_NO_FIT,
                            saferRequest = cpuRequest,
                        ),
                    ),
                ),
            )
            val inference = RecordingInferenceRepository(cpuRequest)
            val localModels = LocalModelRepository(StaticLocalModelDao(model))
            val settings = StaticSettingsRepository()
            val viewModel = ChatViewModel(
                getAvailableModels = GetAvailableModelsUseCase(localModels, ChatConfig()),
                generateResponse = GenerateResponseUseCase(inference),
                manageContext = ManageContextUseCase(inference, ChatConfig()),
                trackModelUsage = TrackModelUsageUseCase(localModels),
                inferenceRepository = inference,
                diffusionRepository = DiffusionInferenceRepository(
                    runner = DiffusionRunner(),
                    deviceCapabilities = DeviceCapabilities(),
                    settingsRepository = settings,
                ),
                generatedMediaStore = GeneratedMediaStore(
                    baseDirectory = "/tmp",
                    sessionId = "post-release-cpu-alternative",
                ),
                installedModelLoadRequestResolver = resolver,
                modelLoadDispatcher = dispatcher,
                releaseDiffusionModel = {},
            )
            val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.uiState.collect()
            }

            advanceUntilIdle()

            val ready = assertIs<ChatUiState.Ready>(viewModel.uiState.value)
            val loadId = requireNotNull(ready.optimizedLoadId)
            viewModel.dismissOptimizationNotice(loadId - 1)
            advanceUntilIdle()
            assertEquals(ready, viewModel.uiState.value)
            viewModel.dismissOptimizationNotice(loadId)
            advanceUntilIdle()
            assertEquals(ready.copy(optimizedLoadId = null), viewModel.uiState.value)
            assertEquals(listOf("post-release-cpu"), inference.loadedAssessmentKeys)
            collection.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun retryCurrentModelResolvesFreshRequestAndNeverReusesTerminalRequest() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val model = textModel()
            val cpuRequest = loadRequest(model, "fresh-cpu", BackendKind.CPU)
            val freshRequest = loadRequest(model, "fresh-gpu", BackendKind.VULKAN).copy(
                backendAlternative = cpuRequest,
            )
            val restoredRequest = loadRequest(model, "restored", BackendKind.VULKAN)
            val resolver = RecordingResolver(
                ArrayDeque(
                    listOf(
                        InstalledModelLoadResolution.Ready(restoredRequest),
                        InstalledModelLoadResolution.Ready(freshRequest),
                    ),
                ),
            )
            val inference = RecordingInferenceRepository(cpuRequest)
            val localModels = LocalModelRepository(StaticLocalModelDao(model))
            val settings = StaticSettingsRepository()
            val viewModel = ChatViewModel(
                getAvailableModels = GetAvailableModelsUseCase(localModels, ChatConfig()),
                generateResponse = GenerateResponseUseCase(inference),
                manageContext = ManageContextUseCase(inference, ChatConfig()),
                trackModelUsage = TrackModelUsageUseCase(localModels),
                inferenceRepository = inference,
                diffusionRepository = DiffusionInferenceRepository(
                    runner = DiffusionRunner(),
                    deviceCapabilities = DeviceCapabilities(),
                    settingsRepository = settings,
                ),
                generatedMediaStore = GeneratedMediaStore(
                    baseDirectory = "/tmp",
                    sessionId = "restored-model-retry",
                ),
                installedModelLoadRequestResolver = resolver,
                modelLoadDispatcher = dispatcher,
                releaseDiffusionModel = {},
            )
            val collection = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.uiState.collect()
            }

            advanceUntilIdle()

            val terminal = assertIs<ChatUiState.ModelError>(viewModel.uiState.value)
            assertTrue(terminal.canRetryCurrentModel)
            assertEquals(listOf("restored"), inference.loadedAssessmentKeys)
            assertEquals(1, resolver.calls)

            viewModel.retryCurrentModel()
            viewModel.retryCurrentModel()
            advanceUntilIdle()

            val ready = assertIs<ChatUiState.Ready>(viewModel.uiState.value)
            assertTrue(ready.optimizedLoadId != null)
            assertEquals(
                listOf("restored", "fresh-gpu", "fresh-cpu"),
                inference.loadedAssessmentKeys,
            )
            assertEquals(1, inference.loadedAssessmentKeys.count { it == "restored" })
            assertEquals(2, resolver.calls)
            collection.cancel()
            assertEquals(0, inference.reuseCalls, "Explicit retries must resolve and load again")
        } finally {
            Dispatchers.resetMain()
        }
    }
}

private class RecordingResolver(
    private val resolutions: ArrayDeque<InstalledModelLoadResolution>,
) : InstalledModelLoadResolver {
    var calls: Int = 0
        private set

    override suspend fun prepare(
        model: LocalModelEntity,
        expectedMode: GenerationMode,
    ): InstalledModelLoadPreparation {
        assertEquals("owner/model", model.modelId)
        assertEquals(GenerationMode.Text, expectedMode)
        val request = when (val next = resolutions.first()) {
            is InstalledModelLoadResolution.Ready -> next.request
            is InstalledModelLoadResolution.SafeAlternative -> next.saferRequest
            else -> error("This fixture requires exact prepared evidence")
        }
        return InstalledModelLoadPreparation.Ready(
            model = model,
            expectedMode = expectedMode,
            descriptor = task6LlmDescriptor(),
            artifact = requireNotNull(request.artifact),
        )
    }

    override suspend fun resolve(
        preparation: InstalledModelLoadPreparation.Ready,
    ): InstalledModelLoadResolution {
        calls += 1
        return resolutions.removeFirst()
    }
}

private class RecordingInferenceRepository(
    private val saferRequest: LoadRequest,
) : InferenceRepository {
    val loadedAssessmentKeys = mutableListOf<String>()
    var reuse: suspend (LocalModelEntity, ResolvedLocalArtifact) -> ModelLoadResult.Success? = { _, _ -> null }
    var reuseCalls = 0
    var unloadCalls = 0
    var cancelCalls = 0
    var resetGate: CompletableDeferred<Unit>? = null
    var resetCalls = 0
    var usedTokens = 0
    var aboveThreshold = true
    var responseStopReason = 0
    var resetStarted = CompletableDeferred<Unit>()
    var response: Flow<InferenceChunk> = flow { emit(InferenceChunk(reasoningDelta = "", contentDelta = "A complete answer")) }
    val prompts = mutableListOf<String>()
    val restoredExchanges = mutableListOf<String>()

    override suspend fun loadModel(request: LoadRequest): ModelLoadResult {
        loadedAssessmentKeys += request.assessmentKey
        return when (request.assessmentKey) {
            "restored" -> ModelLoadResult.AdmissionRequired(
                LoadAdmission.Blocked(request, LoadAdmissionReason.NATIVE_PREFLIGHT_INVALID),
            )
            "fresh-gpu" -> ModelLoadResult.AdmissionRequired(
                LoadAdmission.AlternativeAvailable(
                    original = request,
                    saferPlan = saferRequest.plan,
                    reason = LoadAdmissionReason.NATIVE_BACKEND_INCOMPATIBLE,
                    saferRequest = saferRequest,
                ),
            )
            "first", "outside", "fresh-cpu" -> ModelLoadResult.Success(contextSize = 4_096)
            "post-release-cpu" -> ModelLoadResult.Success(contextSize = 4_096)
            else -> error("Unexpected request")
        }
    }

    override suspend fun tryReuseInstalledModel(model: LocalModelEntity, artifact: ResolvedLocalArtifact): ModelLoadResult.Success? {
        reuseCalls++
        return reuse(model, artifact)
    }
    override suspend fun unloadModel() { unloadCalls++ }
    override fun generateResponse(userPrompt: String): Flow<InferenceChunk> {
        prompts += userPrompt
        return response
    }
    override fun cancelGeneration() { cancelCalls++ }
    override fun getContextUsed(): Int = usedTokens
    override fun getContextLimit(): Int = 4_096
    override fun getStopReason(): Int = responseStopReason
    override fun isContextAboveThreshold(): Boolean = aboveThreshold && resetGate != null
    override fun summarizeConversation(transcript: String): Flow<String> = emptyFlow()
    override suspend fun resetContextWithSummary(summary: String, lastExchange: String): Boolean {
        resetCalls++
        restoredExchanges += lastExchange
        resetStarted.complete(Unit)
        resetGate?.await()
        return true
    }
    override suspend fun resetContext() = Unit
    override fun getRuntimeConfigString(): String = ""
    override fun currentGenerationObservation(): InferenceObservationPlan? = null
}

private class StaticSettingsRepository : SettingsRepository {
    private val settings = MutableStateFlow(AppSettings())

    override fun getSettings(): Flow<AppSettings> = settings
    override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        this.settings.value = transform(this.settings.value)
    }
    override suspend fun updateRecommendationProfile(profile: RecommendationProfile) = Unit
    override suspend fun completeModelProfileOnboarding(profile: RecommendationProfile) = Unit
}

private class StaticLocalModelDao(
    private val model: LocalModelEntity,
) : LocalModelDao {
    private val models = MutableStateFlow(listOf(model))

    override suspend fun insert(entity: LocalModelEntity) = Unit
    override fun getAllDownloadedFiles(): Flow<List<LocalModelEntity>> = models
    override fun getDownloadedFilesByType(modelType: String): Flow<List<LocalModelEntity>> = models
    override suspend fun incrementUsageCount(modelId: String, filename: String) = Unit
    override fun getTotalDownloadedSizeBytes(): Flow<Long> = MutableStateFlow(model.sizeBytes ?: 0L)
    override suspend fun updateComponentStatus(modelId: String, status: String) = Unit
    override suspend fun getMainModels(): List<LocalModelEntity> = listOf(model)
    override suspend fun demoteMmprojFilesFromMain() = Unit
}

private fun textModel() = LocalModelEntity(
    id = 7,
    modelId = "owner/model",
    filename = "model.gguf",
    localPath = "/private/model.gguf",
    sizeBytes = 4,
    downloadedAt = 1,
    author = "owner",
    libraryName = "gguf",
    pipelineTag = "text-generation",
    componentStatus = LocalModelEntity.STATUS_READY,
)

private fun loadRequest(
    model: LocalModelEntity,
    assessmentKey: String,
    backend: BackendKind,
): LoadRequest {
    val descriptor = task6LlmDescriptor()
    val identity = descriptor.file
    val plan = LlmRunPlan(
        contextTokens = 4_096,
        batchSize = 128,
        microBatchSize = 64,
        sequenceCount = 1,
        keyCacheType = KvCacheType.F16,
        valueCacheType = KvCacheType.F16,
        backend = backend,
        memoryTopology = MemoryTopology.UNIFIED,
        gpuLayerCount = if (backend == BackendKind.CPU) 0 else 24,
        compromises = emptyList(),
    )
    return LoadRequest(
        model = model,
        identity = identity,
        observationIdentity = requireNotNull(ObservationModelIdentity.fromDescriptor(descriptor)),
        plan = plan,
        assessmentKey = assessmentKey,
        artifact = ResolvedLocalArtifact(
            identity = identity,
            revisionIdentity = RevisionIdentity.HubCommit(
                listOf(RepositoryCommit(model.modelId, identity.revision)),
            ),
            components = listOf(
                ResolvedArtifactComponent(
                    logicalRole = "model",
                    repositoryId = model.modelId,
                    repositoryRelativePath = identity.path,
                    localPath = model.localPath,
                    byteCount = identity.sizeBytes,
                    contentSha256 = "c".repeat(64),
                    identity = identity,
                    remoteObjectId = requireNotNull(identity.canonicalDownloadRemoteObjectId()),
                    storageRoot = model.localPath.substringBeforeLast('/'),
                ),
            ),
            loadTarget = VerifiedArtifactLoadTarget.File(
                path = model.localPath,
                componentRole = "model",
                repositoryId = model.modelId,
                localRelativePath = identity.path,
            ),
        ),
        assessedPlans = AssessedPlans(
            values = listOf(
                PlanAssessment(
                    plan = plan,
                    hostMemoryBytes = null,
                    gpuMemoryBytes = null,
                    sharedMemoryBytes = null,
                    storageBytes = null,
                    confidence = AssessmentConfidence(
                        Confidence.LOW,
                        Confidence.LOW,
                        Confidence.LOW,
                        Confidence.LOW,
                    ),
                    evidence = emptyList(),
                ),
            ),
            assessmentKey = assessmentKey,
        ),
    )
}
