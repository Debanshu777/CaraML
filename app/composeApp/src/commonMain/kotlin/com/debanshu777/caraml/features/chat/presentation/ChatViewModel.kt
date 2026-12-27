package com.debanshu777.caraml.features.chat.presentation

import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.download.OnboardingModelCatalog
import com.debanshu777.caraml.core.performance.ModelLoadDiagnostics
import com.debanshu777.caraml.core.performance.ModelLoadMeasurement
import kotlin.time.TimeSource
import com.debanshu777.caraml.core.performance.tracePerformanceOperation
import com.debanshu777.caraml.core.performance.tracePerformanceStage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.debanshu777.caraml.core.data.inference.DiffusionInferenceRepository
import com.debanshu777.caraml.core.data.inference.DiffusionMemoryException
import com.debanshu777.caraml.core.data.inference.InferenceRepository
import com.debanshu777.caraml.core.data.inference.ModelLoadResult
import com.debanshu777.caraml.core.data.inference.PromptContextFullException
import com.debanshu777.caraml.core.data.inference.isPromptLengthSupported
import com.debanshu777.caraml.core.media.GeneratedMediaStore
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity
import com.debanshu777.caraml.core.platform.AppLogger
import com.debanshu777.caraml.core.recommendation.InstalledModelLoadResolver
import com.debanshu777.caraml.core.recommendation.LoadAdmission
import com.debanshu777.caraml.core.recommendation.LoadAdmissionReason
import com.debanshu777.caraml.core.recommendation.LoadRequest
import com.debanshu777.caraml.core.recommendation.RiskAcknowledgement
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.history.ChatHistoryDao
import com.debanshu777.caraml.features.chat.data.history.ChatRecall
import com.debanshu777.caraml.features.chat.data.LiveGenerationStats
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.chat.domain.filterForMode
import com.debanshu777.caraml.features.chat.domain.matchesGenerationMode
import com.debanshu777.caraml.features.chat.domain.usecase.GenerateMediaUseCase
import com.debanshu777.caraml.features.chat.domain.usecase.GenerateResponseUseCase
import com.debanshu777.caraml.features.chat.domain.usecase.GenerationResult
import com.debanshu777.caraml.features.chat.domain.usecase.GetAvailableModelsUseCase
import com.debanshu777.caraml.features.chat.domain.usecase.ContextResetResult
import com.debanshu777.caraml.features.chat.domain.usecase.ManageContextUseCase
import com.debanshu777.caraml.features.chat.domain.usecase.TrackModelUsageUseCase
import com.debanshu777.caraml.sdk.plugin.llama.bridge.StopReason
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Clock

private sealed class InternalChatState {
    data object NoModels : InternalChatState()

    data class NoModelsForMode(
        val mode: GenerationMode,
    ) : InternalChatState()

    data object ModelLoading : InternalChatState()
    data object Parked : InternalChatState()

    data class ModelError(
        val message: String,
        val canRetryCurrentModel: Boolean = false,
    ) : InternalChatState()

    data class MissingComponents(
        val missingComponentLabels: List<String>,
        val modelName: String,
        val modelId: String,
    ) : InternalChatState()

    data class LoadActionRequired(val action: PendingLoadAction) : InternalChatState()

    data class ReadyCore(
        val contextLimit: Int,
        val isGenerating: Boolean,
        val optimizedLoadId: Long?,
    ) : InternalChatState()
}

@ConsistentCopyVisibility
data class PendingLoadBinding internal constructor(
    val generation: Long,
    val model: LocalModelEntity,
    val mode: GenerationMode,
)

sealed interface PendingLoadAction {
    val binding: PendingLoadBinding

    data class ConfirmRisk(
        val request: LoadRequest,
        override val binding: PendingLoadBinding,
    ) : PendingLoadAction
    data class RetryQuarantined(
        val request: LoadRequest,
        override val binding: PendingLoadBinding,
    ) : PendingLoadAction
}

private data class ModelLoadAttempt(
    val model: LocalModelEntity,
    val mode: GenerationMode,
    val generation: Long,
) {
    var reusedTextRunner = false
}

private data class RunnerTeardownAttempt(
    val generation: Long,
)

private data class InitialModelInventory(
    val models: ImmutableList<LocalModelEntity> = persistentListOf(),
    val installedModelIds: Set<Long> = emptySet(),
    val initialized: Boolean = false,
)

private sealed interface RunnerTeardownKey {
    data object BackgroundIdle : RunnerTeardownKey
    data object NoModels : RunnerTeardownKey
    data class NoModelsForMode(val mode: GenerationMode) : RunnerTeardownKey
    data object UnsupportedVideo : RunnerTeardownKey
    data object Cleared : RunnerTeardownKey
}

@OptIn(ExperimentalAtomicApi::class)
class ChatViewModel(
    getAvailableModels: GetAvailableModelsUseCase,
    private val generateResponse: GenerateResponseUseCase,
    private val manageContext: ManageContextUseCase,
    private val trackModelUsage: TrackModelUsageUseCase,
    private val inferenceRepository: InferenceRepository,
    private val diffusionRepository: DiffusionInferenceRepository,
    private val generatedMediaStore: GeneratedMediaStore,
    private val installedModelLoadRequestResolver: InstalledModelLoadResolver,
    private val modelLoadDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val releaseDiffusionModel: suspend () -> Unit = diffusionRepository::release,
    private val loadDiffusionModel: suspend (LoadRequest) -> ModelLoadResult = diffusionRepository::loadModel,
    private val lowMemory: suspend () -> Boolean? = { null },
    historyProvider: (() -> ChatHistoryDao)? = null,
) : ViewModel() {

    private val generateMedia = GenerateMediaUseCase(diffusionRepository, generatedMediaStore)
    private val _inventoryInitialized = MutableStateFlow(false)
    val inventoryInitialized = _inventoryInitialized.asStateFlow()

    private val _modelInventory: StateFlow<InitialModelInventory> =
        getAvailableModels.installedModels()
            .map { models ->
                InitialModelInventory(
                    models = getAvailableModels.topModels(models),
                    installedModelIds = models.mapTo(mutableSetOf()) { it.id },
                    initialized = true,
                )
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = InitialModelInventory(),
            )

    private val _generationMode = MutableStateFlow(GenerationMode.Text)
    val generationMode: StateFlow<GenerationMode> = _generationMode.asStateFlow()

    private val _selectedModel = MutableStateFlow<LocalModelEntity?>(null)

    private val rememberedModels = mutableMapOf<GenerationMode, Long>()
    private val _messages = MutableStateFlow(persistentListOf<ChatMessage>())
    private var restoreTextContext = false
    internal val transcript = _messages.asStateFlow()
    internal val conversations = ConversationHistory(
        viewModelScope, modelLoadDispatcher, historyProvider, generatedMediaStore,
    ) { rows ->
        _messages.value = rows
        // A resident runner may still hold the previous chat, including when the new chat is empty.
        restoreTextContext = true
    }

    private val _internal = MutableStateFlow<InternalChatState>(InternalChatState.NoModels)

    val uiState: StateFlow<ChatUiState> = combine(
        _internal,
        _messages,
        _selectedModel,
        _modelInventory,
        _generationMode,
    ) { internal, messages, selected, inventory, mode ->
        val topImm = inventory.models
        when (internal) {
            is InternalChatState.NoModels -> ChatUiState.NoModels
            is InternalChatState.NoModelsForMode ->
                ChatUiState.NoModelsForMode(mode = mode)
            InternalChatState.Parked, InternalChatState.ModelLoading -> ChatUiState.ModelLoading
            is InternalChatState.ModelError -> ChatUiState.ModelError(
                message = internal.message,
                canRetryCurrentModel = internal.canRetryCurrentModel,
            )
            is InternalChatState.MissingComponents -> ChatUiState.MissingComponents(
                missingComponentLabels = internal.missingComponentLabels,
                modelName = internal.modelName,
                modelId = internal.modelId,
            )
            is InternalChatState.LoadActionRequired -> ChatUiState.LoadActionRequired(internal.action)
            is InternalChatState.ReadyCore -> ChatUiState.Ready(
                messages = messages,
                contextLimit = internal.contextLimit,
                selectedModel = selected,
                topModels = topImm,
                generationMode = mode,
                isGenerating = internal.isGenerating,
                optimizedLoadId = internal.optimizedLoadId,
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ChatUiState.NoModels,
    )

    private val _streamingState = MutableStateFlow(StreamingState())
    val streamingState: StateFlow<StreamingState> = _streamingState.asStateFlow()

    private var modelLoadJob: Job? = null
    private val modelLoadGeneration = AtomicLong(0L)
    private val modelLoadOwnership = Mutex()
    private var modelLoadOwnerGeneration = 0L
    private var runnersRequireTeardown = true
    private var lastRunnerTeardownKey: RunnerTeardownKey? = null
    private var lastRunnerTeardownJob: Job? = null
    private var generationJob: Job? = null
    private var backgroundRelease: Job? = null
    private val pendingLoadActionGate = PendingLoadActionGate()

    private val teardownScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        viewModelScope.launch {
            try {
                generatedMediaStore.prepare()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The first media operation retries preparation and reports a bounded generic failure.
            }
        }

        combine(_modelInventory, _generationMode) { inventory, mode -> inventory to mode }
            .onEach { (inventory, mode) ->
                ensureSelectionForInventory(inventory, mode)
                if (inventory.initialized) _inventoryInitialized.value = true
            }
            .launchIn(viewModelScope)

        // Forward native denoising-step progress into StreamingState so the UI can show "3/20"
        // (or "Preparing…" while pre-sampling work runs).
        diffusionRepository.imageGenProgress
            .onEach { progress ->
                if (progress != null) {
                    _streamingState.update {
                        if (!it.pendingMediaGeneration ||
                            (progress.messageId != null && progress.messageId != it.streamingMessageId)
                        ) return@update it
                        it.copy(
                            imagePreviewPng = progress.previewPng,
                            mediaAspectRatio = progress.aspectRatio,
                            imageGenStep = progress.step,
                            imageGenTotalSteps = progress.totalSteps,
                            imageGenRequestedSteps = progress.requestedSteps,
                            imageGenElapsedSeconds = progress.elapsedSeconds,
                        )
                    }
                }
            }
            .launchIn(viewModelScope)
    }

    // Owned by the app lifecycle. Switching destinations must not start this timer.
    internal fun onAppBackgrounded() {
        if (backgroundRelease?.isActive == true || _internal.value is InternalChatState.Parked) return
        backgroundRelease = viewModelScope.launch {
            val underPressure = try {
                lowMemory() == true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            if (!underPressure) delay(60_000L)
            modelLoadJob?.join()
            generationJob?.join()
            if (generationJob?.isActive == true || modelLoadJob?.isActive == true) return@launch
            when (val state = _internal.value) {
                // A download can finish long after the app went into the background.
                InternalChatState.NoModels, is InternalChatState.NoModelsForMode ->
                    _internal.value = InternalChatState.Parked
                is InternalChatState.ReadyCore -> if (!state.isGenerating) {
                    _internal.value = InternalChatState.Parked
                    startRunnerTeardown(RunnerTeardownKey.BackgroundIdle)
                }
                else -> Unit // Preserve pending load decisions and errors.
            }
        }
    }

    internal fun onAppForegrounded() {
        backgroundRelease?.cancel()
        backgroundRelease = null
        if (_internal.value !is InternalChatState.Parked) return
        viewModelScope.launch {
            if (_internal.value is InternalChatState.Parked) {
                ensureSelectionForInventory(_modelInventory.value, _generationMode.value, resume = true)
            }
        }
    }

    private suspend fun ensureSelectionForInventory(
        inventory: InitialModelInventory,
        mode: GenerationMode,
        resume: Boolean = false,
    ) {
        if (_internal.value is InternalChatState.Parked && !resume) return
        val models = inventory.models
        if (mode == GenerationMode.Video && !diffusionRepository.supportsVideoGeneration()) {
            transitionWithoutModel(
                state = InternalChatState.ModelError(
                    "Video generation is not available on this platform yet."
                ),
                teardownKey = RunnerTeardownKey.UnsupportedVideo,
            ).join()
            return
        }
        if (models.isEmpty()) {
            transitionWithoutModel(
                state = InternalChatState.NoModels,
                teardownKey = RunnerTeardownKey.NoModels,
            ).join()
            return
        }
        val picker = models.filterForMode(mode)
        if (picker.isEmpty()) {
            transitionWithoutModel(
                state = InternalChatState.NoModelsForMode(mode),
                teardownKey = RunnerTeardownKey.NoModelsForMode(mode),
            ).join()
            return
        }
        val sel = _selectedModel.value
        if (sel == null || !sel.matchesGenerationMode(mode) || sel.id !in inventory.installedModelIds) {
            val next = pickRememberedModel(picker, mode)
                ?: picker.firstOrNull { model ->
                    mode == GenerationMode.Text &&
                        model.modelId == OnboardingModelCatalog.entry(OnboardingCapability.CHAT).storageModelId
                }
                ?: picker.first()
            selectAndLoadModel(next)
        } else if (
            resume || _internal.value is InternalChatState.NoModels ||
            _internal.value is InternalChatState.NoModelsForMode
        ) {
            loadSelectedModel(sel)
        }
    }

    private fun pickRememberedModel(
        picker: List<LocalModelEntity>,
        mode: GenerationMode,
    ): LocalModelEntity? {
        val id = rememberedModels[mode] ?: return null
        return picker.find { it.id == id }
    }

    override fun onCleared() {
        super.onCleared()
        signalGenerationCancellation()
        startRunnerTeardown(
            key = RunnerTeardownKey.Cleared,
            scope = teardownScope,
            clearGeneratedMedia = true,
        )
    }

    fun setGenerationMode(mode: GenerationMode) = changeGenerationMode(mode)

    private fun changeGenerationMode(mode: GenerationMode, selectFallback: Boolean = true) {
        if (_generationMode.value == mode) return
        _streamingState.value.streamingMessageId?.let(::recordStoppedMessage)
        invalidatePendingLoadAction()
        modelLoadJob?.cancel()
        signalGenerationCancellation()
        generationJob?.cancel()
        _streamingState.value = StreamingState()
        _internal.value = InternalChatState.ModelLoading
        conversations.switchMode(mode, _messages.value)
        _generationMode.value = mode

        if (mode == GenerationMode.Video && !diffusionRepository.supportsVideoGeneration()) {
            transitionWithoutModel(
                state = InternalChatState.ModelError(
                    "Video generation is not available on this platform yet."
                ),
                teardownKey = RunnerTeardownKey.UnsupportedVideo,
            )
            return
        }

        if (!selectFallback) return
        val models = _modelInventory.value.models
        val picker = models.filterForMode(mode)
        if (models.isEmpty()) {
            transitionWithoutModel(
                state = InternalChatState.NoModels,
                teardownKey = RunnerTeardownKey.NoModels,
            )
            return
        }
        if (picker.isEmpty()) {
            transitionWithoutModel(
                state = InternalChatState.NoModelsForMode(mode),
                teardownKey = RunnerTeardownKey.NoModelsForMode(mode),
            )
            return
        }
        val next = pickRememberedModel(picker, mode) ?: picker.first()
        selectAndLoadModel(next)
    }

    fun selectModel(model: LocalModelEntity) = selectModel(model, _generationMode.value)

    internal fun selectModel(model: LocalModelEntity, mode: GenerationMode) {
        if (!model.matchesGenerationMode(mode)) return
        val selectionUnchanged = _generationMode.value == mode && _selectedModel.value?.id == model.id
        changeGenerationMode(mode, selectFallback = false)
        if (mode == GenerationMode.Video && !diffusionRepository.supportsVideoGeneration()) return

        invalidatePendingLoadAction()
        val ready = _internal.value as? InternalChatState.ReadyCore
        val tryResidentReuse = selectionUnchanged && _generationMode.value == GenerationMode.Text &&
            ready != null && !ready.isGenerating && generationJob?.isActive != true &&
            !ModelLoadDiagnostics.forceFullReloadForMeasurement
        selectAndLoadModel(model, tryResidentReuse)
        rememberedModels[mode] = model.id
        viewModelScope.launch { trackModelUsage(model) }
    }

    private fun selectAndLoadModel(model: LocalModelEntity, tryResidentReuse: Boolean = false) {
        _internal.value = InternalChatState.ModelLoading
        _selectedModel.value = model
        loadSelectedModel(model, tryResidentReuse)
    }

    private fun loadSelectedModel(model: LocalModelEntity, tryResidentReuse: Boolean = false) {
        startModelLoad(model, cancelGeneration = !tryResidentReuse) { attempt ->
            loadInstalledModel(
                model = model,
                mode = attempt.mode,
                prepare = installedModelLoadRequestResolver::prepare,
                tryReuse = { preparation ->
                    if (!tryResidentReuse) null else withCurrentModelLoad(attempt) {
                        inferenceRepository.tryReuseInstalledModel(preparation.model, preparation.artifact)
                            .also { attempt.reusedTextRunner = it is ModelLoadResult.Success }
                    }
                },
                releaseRunners = { releaseRunnersForAssessment(attempt) },
                assess = { preparation ->
                    withCurrentModelLoad(attempt) {
                        installedModelLoadRequestResolver.resolve(preparation)
                    }
                },
                loadText = { request ->
                    loadTextRunner(attempt, request)
                },
                loadDiffusion = { request ->
                    loadDiffusionRunner(attempt, request)
                },
            )
        }
    }

    private fun startModelLoad(
        model: LocalModelEntity,
        cancelGeneration: Boolean = true,
        load: suspend (ModelLoadAttempt) -> ModelLoadResult,
    ) {
        val mode = _generationMode.value
        if (!model.matchesGenerationMode(mode) || _selectedModel.value != model) return

        _streamingState.value.streamingMessageId?.let(::recordStoppedMessage)
        invalidatePendingLoadAction()
        val previousJob = modelLoadJob
        modelLoadJob?.cancel()
        if (cancelGeneration) signalGenerationCancellation()
        generationJob?.cancel()
        _streamingState.value = StreamingState()

        val loadGeneration = modelLoadGeneration.fetchAndAdd(1L) + 1L
        val attempt = ModelLoadAttempt(model, mode, loadGeneration)
        lastRunnerTeardownKey = null
        lastRunnerTeardownJob = null

        modelLoadJob = viewModelScope.launch(modelLoadDispatcher) {
            val diagnosticObserver = ModelLoadDiagnostics.observer
            val diagnosticStarted = diagnosticObserver?.let { TimeSource.Monotonic.markNow() }
            var diagnosticResult: ModelLoadResult? = null
            try {
                // Claim first, then release the ownership lock before joining. A successor is therefore
                // current while it waits for its predecessor, without deadlocking that predecessor's exit.
                claimModelLoad(attempt)
                // Wait for the previous job to fully complete (including any in-progress JNI call)
                // before we start new native operations. Without this, a cancelled job that is still
                // inside a blocking JNI call races with our unloadModel() → double-free crash.
                var optimizedLoadId: Long? = null
                val result = tracePerformanceOperation("modelLoad") {
                    tracePerformanceStage("load.previousAttemptWait") { awaitPreviousModelLoad(previousJob) }
                    val initial = load(attempt)
                    val fallback = (initial as? ModelLoadResult.AdmissionRequired)?.admission?.fallbackFor(model)
                    if (fallback == null) initial else {
                        // Stay in the same cancellable attempt. Never chase a chain of alternatives.
                        optimizedLoadId = attempt.generation
                        loadExactModelForAttempt(attempt, mode, fallback)
                    }
                }
                withContext(Dispatchers.Main.immediate) {
                    withCurrentModelLoad(attempt) {
                        when (result) {
                            is ModelLoadResult.Success -> {
                                if (mode == GenerationMode.Text && !attempt.reusedTextRunner) {
                                    restoreTextContext = _messages.value.isNotEmpty()
                                }
                                _internal.value = InternalChatState.ReadyCore(
                                    contextLimit = result.contextSize,
                                    optimizedLoadId = optimizedLoadId,
                                    isGenerating = false,
                                )
                            }
                            is ModelLoadResult.Error -> {
                                _internal.value = InternalChatState.ModelError(result.message)
                            }
                            is ModelLoadResult.AdmissionRequired -> handleAdmission(attempt, result.admission)
                        }
                    }
                }
                diagnosticResult = result
            } finally {
                if (diagnosticStarted != null) {
                    ModelLoadDiagnostics.report(diagnosticObserver, ModelLoadMeasurement(
                        attemptId = loadGeneration,
                        modelRowId = model.id,
                        elapsedMs = diagnosticStarted.elapsedNow().inWholeNanoseconds / 1_000_000.0,
                        outcome = when (diagnosticResult) {
                            is ModelLoadResult.Success -> "SUCCESS"
                            is ModelLoadResult.Error -> "ERROR"
                            is ModelLoadResult.AdmissionRequired -> "ADMISSION_REQUIRED"
                            null -> "CANCELLED_OR_STALE"
                        },
                        contextLimit = (diagnosticResult as? ModelLoadResult.Success)?.contextSize,
                    ))
                }
            }
        }
    }

    private suspend fun claimModelLoad(attempt: ModelLoadAttempt) {
        withContext(Dispatchers.Main.immediate) {
            modelLoadOwnership.withLock {
                currentCoroutineContext().ensureActive()
                if (!isCurrentModelLoadRequest(attempt)) {
                    throw CancellationException("Stale model load attempt")
                }
                modelLoadOwnerGeneration = attempt.generation
                _internal.value = InternalChatState.ModelLoading
            }
        }
    }

    private fun transitionWithoutModel(
        state: InternalChatState,
        teardownKey: RunnerTeardownKey,
    ): Job {
        invalidatePendingLoadAction()
        if (_selectedModel.value != null) {
            _streamingState.value.streamingMessageId?.let(::recordStoppedMessage)
            signalGenerationCancellation()
            generationJob?.cancel()
            _streamingState.value = StreamingState()
        }
        val teardownJob = startRunnerTeardown(teardownKey)
        _internal.value = state
        _selectedModel.value = null
        return teardownJob
    }

    private fun startRunnerTeardown(
        key: RunnerTeardownKey,
        scope: CoroutineScope = viewModelScope,
        clearGeneratedMedia: Boolean = false,
    ): Job {
        if (lastRunnerTeardownKey == key) {
            lastRunnerTeardownJob?.takeUnless { it.isCancelled }?.let { return it }
        }

        val previousJob = modelLoadJob
        previousJob?.cancel()
        val generation = modelLoadGeneration.fetchAndAdd(1L) + 1L
        val attempt = RunnerTeardownAttempt(generation)
        val teardownJob = scope.launch(modelLoadDispatcher) {
            try {
                claimRunnerTeardown(attempt)
                awaitPreviousModelLoad(previousJob)
                teardownRunners(attempt)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AppLogger.w("Chat", "Could not release the native runners", failure)
                throw CancellationException("Runner teardown failed", failure)
            } finally {
                if (clearGeneratedMedia) {
                    withContext(kotlinx.coroutines.NonCancellable) {
                        generatedMediaStore.clear()
                    }
                }
            }
        }
        modelLoadJob = teardownJob
        lastRunnerTeardownKey = key
        lastRunnerTeardownJob = teardownJob
        return teardownJob
    }

    private suspend fun claimRunnerTeardown(attempt: RunnerTeardownAttempt) {
        modelLoadOwnership.withLock {
            currentCoroutineContext().ensureActive()
            if (modelLoadGeneration.load() != attempt.generation) {
                throw CancellationException("Stale runner teardown attempt")
            }
            modelLoadOwnerGeneration = attempt.generation
        }
    }

    private suspend fun <T> withCurrentModelLoad(
        attempt: ModelLoadAttempt,
        action: suspend () -> T,
    ): T {
        // The current-owner check and the protected action share one critical section. A newer
        // attempt cannot claim ownership between validation and JNI entry or a terminal state write.
        modelLoadOwnership.lock()
        try {
            currentCoroutineContext().ensureActive()
            if (modelLoadOwnerGeneration != attempt.generation ||
                !isCurrentModelLoadRequest(attempt)
            ) {
                throw CancellationException("Stale model load attempt")
            }
            return action()
        } finally {
            modelLoadOwnership.unlock()
        }
    }

    private suspend fun teardownRunners(attempt: RunnerTeardownAttempt) {
        modelLoadOwnership.lock()
        try {
            currentCoroutineContext().ensureActive()
            if (modelLoadOwnerGeneration != attempt.generation ||
                modelLoadGeneration.load() != attempt.generation
            ) {
                throw CancellationException("Stale runner teardown attempt")
            }
            releaseAllRunnersLocked()
        } finally {
            modelLoadOwnership.unlock()
        }
    }

    private suspend fun releaseRunnersForAssessment(attempt: ModelLoadAttempt) {
        modelLoadOwnership.lock()
        try {
            currentCoroutineContext().ensureActive()
            if (modelLoadOwnerGeneration != attempt.generation || !isCurrentModelLoadRequest(attempt)) {
                throw CancellationException("Stale model load attempt")
            }
            releaseAllRunnersLocked()
            currentCoroutineContext().ensureActive()
            if (modelLoadOwnerGeneration != attempt.generation || !isCurrentModelLoadRequest(attempt)) {
                throw CancellationException("Stale model load attempt")
            }
        } finally {
            modelLoadOwnership.unlock()
        }
    }

    private suspend fun releaseAllRunnersLocked() {
        if (!runnersRequireTeardown) return
        withContext(kotlinx.coroutines.NonCancellable) {
            try {
                inferenceRepository.unloadModel()
            } finally {
                releaseDiffusionModel()
            }
            runnersRequireTeardown = false
        }
    }

    private suspend fun loadTextRunner(
        attempt: ModelLoadAttempt,
        request: LoadRequest,
    ): ModelLoadResult = withCurrentModelLoad(attempt) {
        runnersRequireTeardown = true
        inferenceRepository.loadModel(request)
    }

    private suspend fun loadDiffusionRunner(
        attempt: ModelLoadAttempt,
        request: LoadRequest,
    ): ModelLoadResult = withCurrentModelLoad(attempt) {
        runnersRequireTeardown = true
        loadDiffusionModel(request)
    }

    private fun isCurrentModelLoadRequest(attempt: ModelLoadAttempt): Boolean =
        modelLoadGeneration.load() == attempt.generation &&
            _selectedModel.value == attempt.model &&
            _generationMode.value == attempt.mode

    private fun ModelLoadAttempt.toPendingLoadBinding() = PendingLoadBinding(
        generation = generation,
        model = model,
        mode = mode,
    )

    private fun currentPendingLoadAction(): PendingLoadAction? =
        (_internal.value as? InternalChatState.LoadActionRequired)?.action

    private fun invalidatePendingLoadAction() {
        pendingLoadActionGate.close()
        if (_internal.value is InternalChatState.LoadActionRequired) {
            _internal.value = InternalChatState.ModelLoading
        }
    }

    private fun tryConsumePendingLoadAction(expected: PendingLoadAction): Boolean {
        val binding = expected.binding
        if (currentPendingLoadAction() != expected ||
            modelLoadGeneration.load() != binding.generation ||
            _selectedModel.value != binding.model ||
            _generationMode.value != binding.mode ||
            !expected.requestsMatch(binding.model)
        ) {
            return false
        }
        return pendingLoadActionGate.tryConsume()
    }

    private fun PendingLoadAction.requestsMatch(model: LocalModelEntity): Boolean = when (this) {
        is PendingLoadAction.ConfirmRisk -> request.model == model
        is PendingLoadAction.RetryQuarantined -> request.model == model
    }

    private suspend fun loadExactModelForAttempt(
        attempt: ModelLoadAttempt,
        mode: GenerationMode,
        request: LoadRequest,
    ): ModelLoadResult {
        releaseRunnersForAssessment(attempt)
        return loadExactModelForMode(
            mode = mode,
            request = request,
            loadText = { exact -> loadTextRunner(attempt, exact) },
            loadDiffusion = { exact -> loadDiffusionRunner(attempt, exact) },
        )
    }

    private fun handleAdmission(attempt: ModelLoadAttempt, admission: LoadAdmission) {
        pendingLoadActionGate.close()
        val binding = attempt.toPendingLoadBinding()
        when (admission) {
            is LoadAdmission.ConfirmationRequired -> {
                val action = if (admission.explicitRetryRequired) {
                    PendingLoadAction.RetryQuarantined(admission.request, binding)
                } else {
                    PendingLoadAction.ConfirmRisk(admission.request, binding)
                }
                pendingLoadActionGate.open()
                _internal.value = InternalChatState.LoadActionRequired(action)
            }
            // The one automatic attempt was exhausted or the proposed request did not match.
            is LoadAdmission.AlternativeAvailable, is LoadAdmission.SafeAlternativeAvailable -> {
                _internal.value = InternalChatState.ModelError(
                    "Couldn’t find stable settings for this model. Try a smaller model.",
                )
            }
            is LoadAdmission.TemporarilyUnavailable -> {
                _internal.value = InternalChatState.ModelError(
                    admission.reason.safeBlockedLoadMessage(),
                )
            }
            is LoadAdmission.Blocked -> {
                _internal.value = InternalChatState.ModelError(
                    admission.reason.safeBlockedLoadMessage(),
                    canRetryCurrentModel =
                        admission.reason == LoadAdmissionReason.NATIVE_PREFLIGHT_INVALID,
                )
            }
            is LoadAdmission.Ready -> resumeExactLoad(admission.request)
        }
    }

    fun confirmPendingLoad() {
        val action = currentPendingLoadAction() as? PendingLoadAction.ConfirmRisk ?: return
        confirmPendingLoad(action)
    }

    fun confirmPendingLoad(action: PendingLoadAction.ConfirmRisk) {
        if (!tryConsumePendingLoadAction(action)) return
        val now = Clock.System.now().toEpochMilliseconds()
        resumeExactLoad(
            action.request.copy(
                riskAcknowledgement = RiskAcknowledgement(
                    action.request.assessmentKey,
                    action.request.plan.stableKey,
                    now,
                ),
            ),
        )
    }

    fun dismissOptimizationNotice(loadId: Long) {
        updateReadyCore { if (it.optimizedLoadId == loadId) it.copy(optimizedLoadId = null) else it }
    }

    fun retryPendingLoad() {
        val action = currentPendingLoadAction() as? PendingLoadAction.RetryQuarantined ?: return
        retryPendingLoad(action)
    }

    fun retryPendingLoad(action: PendingLoadAction.RetryQuarantined) {
        if (!tryConsumePendingLoadAction(action)) return
        startModelLoad(action.request.model) { attempt ->
            retryQuarantinedLoad(action.request, attempt)
        }
    }

    private suspend fun retryQuarantinedLoad(
        request: LoadRequest,
        attempt: ModelLoadAttempt,
    ): ModelLoadResult {
        try {
            when (request.plan) {
                is com.debanshu777.caraml.core.recommendation.LlmRunPlan ->
                    inferenceRepository.allowExplicitRetry(request)
                is com.debanshu777.caraml.core.recommendation.DiffusionRunPlan ->
                    diffusionRepository.allowExplicitRetry(request)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            return ModelLoadResult.Error("The model cannot be retried right now.")
        }
        return loadExactModelForAttempt(
            attempt = attempt,
            mode = attempt.mode,
            request = request.copy(riskAcknowledgement = null),
        )
    }

    fun cancelPendingLoad() {
        val action = currentPendingLoadAction() ?: return
        cancelPendingLoad(action)
    }

    fun cancelPendingLoad(action: PendingLoadAction) {
        if (!tryConsumePendingLoadAction(action)) return
        _internal.value = InternalChatState.ModelError("Model loading was cancelled.")
    }

    fun retryCurrentModel() {
        val failure = _internal.value as? InternalChatState.ModelError ?: return
        if (!failure.canRetryCurrentModel) return
        val model = _selectedModel.value ?: return
        loadSelectedModel(model)
    }

    private fun resumeExactLoad(request: LoadRequest) {
        startModelLoad(request.model) { attempt ->
            loadExactModelForAttempt(attempt, attempt.mode, request)
        }
    }

    private fun canChangeChat() =
        !conversations.busy.value && (_internal.value as? InternalChatState.ReadyCore)?.isGenerating != true

    fun newConversation(temporary: Boolean) {
        if (canChangeChat()) conversations.new(temporary)
    }

    fun openConversation(id: String, mode: GenerationMode) {
        if (!canChangeChat()) return
        changeGenerationMode(mode)
        openConversation(id)
    }

    fun openConversation(id: String) {
        if (canChangeChat() && id != conversations.active.value.id) {
            conversations.open(id, ::setGenerationMode)
        }
    }

    internal fun deleteConversation(id: String) {
        if (canChangeChat()) conversations.delete(id) { _messages.update { it.withoutSource(id) } }
    }

    internal fun branchConversation(messageId: String) {
        if (canChangeChat()) conversations.branch(_messages.value, messageId)
    }

    fun sendMessage(text: String) {
        if (conversations.busy.value || text.isBlank()) return
        val core = _internal.value
        if (core !is InternalChatState.ReadyCore || core.isGenerating) return
        if (!_internal.compareAndSet(core, core.copy(isGenerating = true))) return
        conversations.submitted()

        when (val mode = _generationMode.value) {
            GenerationMode.Text -> sendTextMessage(text)
            GenerationMode.Image, GenerationMode.Video -> sendMediaMessage(text.trim(), mode)
        }
    }

    private fun sendTextMessage(content: String) {
        val userMessage = ChatMessage(role = MessageRole.User, text = content)
        val assistantMessage = ChatMessage(role = MessageRole.Assistant, text = "")

        // Reserve and display the accepted turn before compression can suspend.
        val loadGeneration = modelLoadGeneration.load()
        val currentMessages = _messages.value
        appendMessages(userMessage, assistantMessage)
        val job = viewModelScope.launch {
            try {
                val prepared = when {
                    restoreTextContext -> manageContext.restore(currentMessages)
                    manageContext.needsReset() -> handleContextReset(currentMessages)
                    else -> null
                }
                currentCoroutineContext().ensureActive()
                if (prepared == ContextResetResult.Failure) {
                    finalizeWithError(assistantMessage.id, "Could not prepare chat context. Please try again.")
                    return@launch
                }
                restoreTextContext = false
                // Mount the ring from the prepared context while the model processes the prompt.
                val initial = LiveGenerationStats(
                    contextUsed = inferenceRepository.getContextUsed(),
                    contextLimit = inferenceRepository.getContextLimit(),
                    outputTokenCount = 0,
                    tokensPerSecond = 0.0,
                )
                updateStreamingState(assistantMessage.id, "", "", initial)
                val recalled = recallPrompt(content)
                currentCoroutineContext().ensureActive()
                var source = recalled?.source
                var numbers = source?.takeIf { it.isNumberLookup(content) }
                var pendingAnswer = ""
                suspend fun compact(partial: String): Boolean {
                    // Never put an unchecked lookup result into the next context.
                    if (numbers != null) return false
                    val visible = currentMessages.add(userMessage).add(assistantMessage.copy(text = partial))
                    val ready = handleContextReset(visible, continuing = true) == ContextResetResult.Success
                    if (ready) restoreTextContext = false
                    return ready
                }
                suspend fun generate(prompt: String) = generateResponse(prompt, ::compact) { thinking, output, stats ->
                    if (numbers == null) {
                        updateStreamingState(assistantMessage.id, thinking, output, stats, source?.id)
                    } else {
                        // Never flash an unchecked number or expose it to read-aloud during decoding.
                        pendingAnswer = output
                        updateStreamingState(assistantMessage.id, "", "", stats)
                    }
                }
                // A resident runner retains its full input. Rebuild from visible exchanges before
                // the next turn, even if this one stops or is cancelled during generation.
                restoreTextContext = recalled != null
                val result = try {
                    generate(recalled?.prompt ?: content)
                } catch (full: PromptContextFullException) {
                    // Native chat templates have the final say on space. Retry plain text only
                    // after a prefill rejection, never after a partially generated answer.
                    val retry = when {
                        recalled != null -> manageContext.restore(currentMessages)
                        prepared == null && currentMessages.isNotEmpty() && isPromptLengthSupported(content) ->
                            handleContextReset(currentMessages)
                        else -> throw full
                    }
                    if (retry != ContextResetResult.Success) throw full
                    currentCoroutineContext().ensureActive()
                    restoreTextContext = false
                    source = null
                    numbers = null
                    generate(content)
                }
                val checked = if (pendingAnswer.isNotBlank() && result.stopReason != StopReason.ERROR &&
                    result.stopReason != StopReason.CANCELLED
                ) numbers?.checkNumbers(pendingAnswer) else null
                finalizeMessage(assistantMessage.id, result, source?.id, checked)
            } catch (_: CancellationException) {
            } catch (error: PromptContextFullException) {
                finalizeWithError(assistantMessage.id, error.message.orEmpty())
            } catch (_: Exception) {
                finalizeWithError(assistantMessage.id)
            }
        }
        generationJob = job
        // Completion also runs when cancellation happens before the body starts.
        job.invokeOnCompletion {
            if (generationJob === job && modelLoadGeneration.load() == loadGeneration) {
                recordStoppedMessage(assistantMessage.id)
                updateReadyCore { it.copy(isGenerating = false) }
                _streamingState.value = StreamingState()
            }
        }
    }

    private data class RecalledPrompt(val prompt: String, val source: ChatRecall)

    private suspend fun recallPrompt(question: String): RecalledPrompt? {
        if (conversations.active.value.temporary || !isPromptLengthSupported(question)) return null
        // There is no shared tokenizer across runners. Budget one token per UTF-8 byte and
        // leave space for the chat template and the beginning of the response.
        val available = inferenceRepository.getContextLimit() - inferenceRepository.getContextUsed() - 256
        if (question.length >= available) return null
        val source = conversations.recall(question) ?: return null
        val prompt = source.prompt(question)
        if (prompt == question || !isPromptLengthSupported(prompt) || prompt.encodeToByteArray().size > available) return null
        return RecalledPrompt(prompt, source)
    }

    private fun sendMediaMessage(content: String, mode: GenerationMode) {
        val userMessage = ChatMessage(role = MessageRole.User, text = content)
        val assistantMessage = ChatMessage(role = MessageRole.Assistant, text = "")
        val modelId = _selectedModel.value?.modelId
        appendMessages(userMessage, assistantMessage, pendingMedia = true)

        generationJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                generateMedia(mode, content, assistantMessage.id, modelId) { image, frames ->
                    finalizeMediaMessage(assistantMessage.id, image, frames)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: DiffusionMemoryException) {
                finalizeWithError(assistantMessage.id, error.message.orEmpty())
            } catch (_: Exception) {
                finalizeWithError(assistantMessage.id)
            }
        }
    }

    private fun appendMessages(
        userMessage: ChatMessage,
        assistantMessage: ChatMessage,
        pendingMedia: Boolean = false,
    ) {
        _streamingState.value = StreamingState(
            streamingMessageId = assistantMessage.id,
            pendingMediaGeneration = pendingMedia,
        )
        _messages.update { it.add(userMessage).add(assistantMessage) }
        updateReadyCore { it.copy(isGenerating = true) }
    }

    private fun updateReadyCore(
        block: (InternalChatState.ReadyCore) -> InternalChatState.ReadyCore,
    ) {
        val v = _internal.value
        if (v is InternalChatState.ReadyCore) {
            _internal.value = block(v)
        }
    }

    private fun updateStreamingState(
        assistantMessageId: String,
        thinkingText: String,
        outputText: String,
        liveStats: LiveGenerationStats,
        sourceChatId: String? = null,
    ) {
        _streamingState.update { current ->
            if (current.streamingMessageId != assistantMessageId) current else current.copy(
                streamingText = outputText,
                streamingThinkingText = thinkingText,
                sourceChatId = sourceChatId,
                liveStats = liveStats,
            )
        }
    }

    // A turn reserves the last row before generation. Late callbacks cannot edit a newer turn.
    private inline fun finishReply(id: String, transform: (ChatMessage) -> ChatMessage): Boolean {
        val messages = _messages.value
        val last = messages.lastOrNull() ?: return false
        if (last.id != id || last.delivery != null || last.role != MessageRole.Assistant) return false
        val completed = messages.set(messages.lastIndex, transform(last))
        if (!_messages.compareAndSet(messages, completed)) return false
        conversations.record(completed)
        return true
    }

    private fun finalizeMessage(
        assistantMessageId: String,
        result: GenerationResult,
        sourceChatId: String?,
        checkedAnswer: String?,
    ) {
        val state = _streamingState.value
        if (state.streamingMessageId != assistantMessageId) return
        val finalText = checkedAnswer ?: state.streamingText
        val delivery = when (result.stopReason) {
            StopReason.CANCELLED -> MessageDelivery.Stopped
            StopReason.ERROR -> MessageDelivery.Error
            StopReason.MAX_TOKENS -> MessageDelivery.TokenLimit
            StopReason.CONTEXT_FULL -> MessageDelivery.ContextLimit
            else -> if (finalText.isBlank()) MessageDelivery.NoAnswer else MessageDelivery.Complete
        }
        val finalThinking = state.streamingThinkingText.takeIf { it.isNotBlank() }
        finishReply(assistantMessageId) {
            it.copy(
                text = finalText, thinking = finalThinking, inferenceMetrics = result.metrics, delivery = delivery,
                sourceChatId = sourceChatId.takeIf { finalText.isNotBlank() && delivery != MessageDelivery.Error },
            )
        }
        _streamingState.value = StreamingState()
    }

    private fun finalizeMediaMessage(
        assistantMessageId: String,
        imagePath: String?,
        videoFramePaths: List<String>?,
    ): Boolean {
        if (_streamingState.value.streamingMessageId != assistantMessageId) return false
        if (!finishReply(assistantMessageId) {
                it.copy(imagePath = imagePath, videoFramePaths = videoFramePaths, delivery = MessageDelivery.Complete)
            }) return false
        updateReadyCore { it.copy(isGenerating = false) }
        _streamingState.value = StreamingState()
        return true
    }

    private suspend fun finalizeWithError(
        assistantMessageId: String,
        message: String = "Something went wrong. Please try again.",
    ) = withContext(Dispatchers.Main.immediate) {
        val stream = _streamingState.value
        if (stream.streamingMessageId != assistantMessageId) return@withContext
        finishReply(assistantMessageId) {
            it.copy(
                text = stream.streamingText.takeIf(String::isNotBlank) ?: message,
                thinking = stream.streamingThinkingText.takeIf(String::isNotBlank),
                delivery = MessageDelivery.Error,
            )
        }
        updateReadyCore { it.copy(isGenerating = false) }
        _streamingState.value = StreamingState()
    }

    private fun recordStoppedMessage(assistantMessageId: String) {
        val stream = _streamingState.value
        if (stream.streamingMessageId != assistantMessageId) return
        finishReply(assistantMessageId) {
            it.copy(
                text = stream.streamingText,
                thinking = stream.streamingThinkingText.takeIf(String::isNotBlank),
                delivery = MessageDelivery.Stopped,
                sourceChatId = stream.sourceChatId.takeIf { stream.streamingText.isNotBlank() },
            )
        }
        _streamingState.compareAndSet(stream, StreamingState())
    }

    private suspend fun handleContextReset(messages: List<ChatMessage>, continuing: Boolean = false): ContextResetResult {
        _streamingState.update { it.copy(isCompacting = true) }
        return try {
            manageContext.resetContext(messages, continuing)
        } finally {
            _streamingState.update { it.copy(isCompacting = false) }
        }
    }

    fun cancelGeneration() {
        _streamingState.value.streamingMessageId?.let(::recordStoppedMessage)
        signalGenerationCancellation()
        generationJob?.cancel()
        // Text releases its reservation only after its cancellation cleanup finishes.
        if (_generationMode.value != GenerationMode.Text) {
            updateReadyCore { it.copy(isGenerating = false) }
            _streamingState.value = StreamingState()
        }
    }

    suspend fun loadGeneratedMedia(path: String): ByteArray? = generatedMediaStore.read(path)

    private fun signalGenerationCancellation() {
        when (_generationMode.value) {
            GenerationMode.Text -> inferenceRepository.cancelGeneration()
            GenerationMode.Image,
            GenerationMode.Video,
            -> diffusionRepository.cancelGeneration()
        }
    }
}
