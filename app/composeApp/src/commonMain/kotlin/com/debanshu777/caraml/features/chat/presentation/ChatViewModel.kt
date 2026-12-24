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
import com.debanshu777.caraml.core.media.GeneratedMediaStore
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity
import com.debanshu777.caraml.core.platform.AppLogger
import com.debanshu777.caraml.core.recommendation.InstalledModelLoadResolver
import com.debanshu777.caraml.core.recommendation.LoadAdmission
import com.debanshu777.caraml.core.recommendation.LoadAdmissionReason
import com.debanshu777.caraml.core.recommendation.LoadRequest
import com.debanshu777.caraml.core.recommendation.RiskAcknowledgement
import com.debanshu777.caraml.core.recommendation.RunPlan
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.LiveGenerationStats
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.chat.domain.filterForMode
import com.debanshu777.caraml.features.chat.domain.matchesGenerationMode
import com.debanshu777.caraml.features.chat.domain.usecase.GenerateResponseUseCase
import com.debanshu777.caraml.features.chat.domain.usecase.GenerationResult
import com.debanshu777.caraml.features.chat.domain.usecase.GetAvailableModelsUseCase
import com.debanshu777.caraml.features.chat.domain.usecase.ContextResetResult
import com.debanshu777.caraml.features.chat.domain.usecase.ManageContextUseCase
import com.debanshu777.caraml.features.chat.domain.usecase.TrackModelUsageUseCase
import com.debanshu777.caraml.core.rating.DiffusionStepPolicy
import com.debanshu777.caraml.core.rating.DistilledHint
import com.debanshu777.caraml.core.rating.SdArchitecture
import com.debanshu777.caraml.core.rating.SdArchitectureClassifier
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.ImageGenParams
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.SampleMethod
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.VideoGenParams
import com.debanshu777.caraml.sdk.plugin.llama.bridge.StopReason
import com.debanshu777.caraml.core.download.diffusion.SdCppRecommendedParams
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    data class AcceptAlternative(
        val original: LoadRequest,
        val saferPlan: RunPlan,
        override val binding: PendingLoadBinding,
        val saferRequest: LoadRequest = original.copy(
            plan = saferPlan,
            riskAcknowledgement = null,
            backendAlternative = null,
        ),
    ) : PendingLoadAction
    data class AcceptSafeAlternative(
        val saferRequest: LoadRequest,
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
)

private data class RunnerTeardownAttempt(
    val generation: Long,
)

private data class InitialModelInventory(
    val models: ImmutableList<LocalModelEntity> = persistentListOf(),
    val installedModelIds: Set<Long> = emptySet(),
    val initialized: Boolean = false,
)

private sealed interface RunnerTeardownKey {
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
) : ViewModel() {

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

    private var lastTextModelId: Long? = null
    private var lastDiffusionModelId: Long? = null

    private val _messages = MutableStateFlow<ImmutableList<ChatMessage>>(persistentListOf())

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
            is InternalChatState.ModelLoading -> ChatUiState.ModelLoading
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
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ChatUiState.NoModels,
    )

    private val _streamingState = MutableStateFlow(StreamingState())
    val streamingState: StateFlow<StreamingState> = _streamingState.asStateFlow()

    /** Recommended params from the registry for the currently-loaded diffusion model. */
    private val _currentDiffusionParams = MutableStateFlow<SdCppRecommendedParams?>(null)
    val currentDiffusionParams: StateFlow<SdCppRecommendedParams?> = _currentDiffusionParams.asStateFlow()

    private var modelLoadJob: Job? = null
    private val modelLoadGeneration = AtomicLong(0L)
    private val modelLoadOwnership = Mutex()
    private var modelLoadOwnerGeneration = 0L
    private var runnersRequireTeardown = true
    private var lastRunnerTeardownKey: RunnerTeardownKey? = null
    private var lastRunnerTeardownJob: Job? = null
    private var generationJob: Job? = null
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
                        it.copy(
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

    private suspend fun ensureSelectionForInventory(
        inventory: InitialModelInventory,
        mode: GenerationMode,
    ) {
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
            _internal.value is InternalChatState.NoModels ||
            _internal.value is InternalChatState.NoModelsForMode
        ) {
            loadSelectedModel(sel)
        }
    }

    private fun pickRememberedModel(
        picker: List<LocalModelEntity>,
        mode: GenerationMode,
    ): LocalModelEntity? {
        val id = when (mode) {
            GenerationMode.Text -> lastTextModelId
            GenerationMode.Image,
            GenerationMode.Video,
            -> lastDiffusionModelId
        } ?: return null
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
        when (_generationMode.value) {
            GenerationMode.Text -> lastTextModelId = model.id
            GenerationMode.Image,
            GenerationMode.Video,
            -> lastDiffusionModelId = model.id
        }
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
                val result = tracePerformanceOperation("modelLoad") {
                    tracePerformanceStage("load.previousAttemptWait") { awaitPreviousModelLoad(previousJob) }
                    load(attempt)
                }
                withContext(Dispatchers.Main.immediate) {
                    withCurrentModelLoad(attempt) {
                        when (result) {
                            is ModelLoadResult.Success -> {
                                if (mode == GenerationMode.Image || mode == GenerationMode.Video) {
                                    _currentDiffusionParams.value = diffusionRepository.getRecommendedParams(model)
                                }
                                _internal.value = InternalChatState.ReadyCore(
                                    contextLimit = result.contextSize,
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
        is PendingLoadAction.AcceptAlternative ->
            original.model == model && saferRequest.model == model
        is PendingLoadAction.AcceptSafeAlternative -> saferRequest.model == model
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
            is LoadAdmission.AlternativeAvailable -> {
                pendingLoadActionGate.open()
                _internal.value = InternalChatState.LoadActionRequired(
                    PendingLoadAction.AcceptAlternative(
                        admission.original,
                        admission.saferPlan,
                        binding,
                        admission.saferRequest,
                    ),
                )
            }
            is LoadAdmission.SafeAlternativeAvailable -> {
                pendingLoadActionGate.open()
                _internal.value = InternalChatState.LoadActionRequired(
                    PendingLoadAction.AcceptSafeAlternative(admission.saferRequest, binding),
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

    fun acceptSaferPlan() {
        val action = currentPendingLoadAction() ?: return
        acceptSaferPlan(action)
    }

    fun acceptSaferPlan(action: PendingLoadAction) {
        val request = when (action) {
            is PendingLoadAction.AcceptAlternative -> action.saferRequest
            is PendingLoadAction.AcceptSafeAlternative -> action.saferRequest
            else -> return
        }
        if (!tryConsumePendingLoadAction(action)) return
        resumeExactLoad(request.copy(riskAcknowledgement = null, backendAlternative = null))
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

    fun sendMessage(text: String) {
        val content = text.trim()
        if (content.isEmpty()) return
        val core = _internal.value
        if (core !is InternalChatState.ReadyCore || core.isGenerating) return
        if (!_internal.compareAndSet(core, core.copy(isGenerating = true))) return

        when (_generationMode.value) {
            GenerationMode.Text -> sendTextMessage(content)
            GenerationMode.Image -> sendImageMessage(content)
            GenerationMode.Video -> sendVideoMessage(content)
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
                if (manageContext.needsReset() &&
                    handleContextReset(currentMessages) == ContextResetResult.Failure
                ) {
                    finalizeWithError(assistantMessage.id, "Could not prepare chat context. Please try again.")
                    return@launch
                }
                val result = generateResponse(userMessage.text) { thinking, output, stats ->
                    updateStreamingState(assistantMessage.id, thinking, output, stats)
                }
                finalizeMessage(assistantMessage.id, result)
                if (result.stopReason == StopReason.CONTEXT_FULL) {
                    val m = _messages.value
                    handleContextReset(m)
                }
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

    private fun sendImageMessage(content: String) {
        val (prompt, negative) = splitPromptAndNegative(content)
        val userMessage = ChatMessage(role = MessageRole.User, text = content)
        val assistantMessage = ChatMessage(role = MessageRole.Assistant, text = "")
        appendMessagesForMedia(userMessage, assistantMessage, pendingMedia = true)

        generationJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                val rp = _currentDiffusionParams.value
                val sampler = SampleMethod.fromName(rp?.samplingMethod)
                val params = ImageGenParams(
                    prompt = prompt,
                    negativePrompt = negative,
                    width = rp?.width ?: 512,
                    height = rp?.height ?: 512,
                    steps = rp?.steps ?: resolveDefaultSteps(sampler),
                    cfgScale = rp?.cfgScale ?: 7f,
                    // Use registry-pinned seed when available; otherwise roll a new random seed.
                    seed = rp?.seed ?: Clock.System.now().toEpochMilliseconds(),
                    sampleMethod = sampler,
                )
                val result = diffusionRepository.generateImage(params)
                val bytes = result.getOrElse { throw it }
                if (bytes.isEmpty()) {
                    finalizeWithError(assistantMessage.id)
                } else {
                    generatedMediaStore.saveImage(assistantMessage.id, bytes) { imagePath ->
                        finalizeMediaMessage(assistantMessage.id, imagePath = imagePath)
                    }
                }
            } catch (_: CancellationException) {
            } catch (error: DiffusionMemoryException) {
                finalizeWithError(assistantMessage.id, error.message.orEmpty())
            } catch (_: Exception) {
                finalizeWithError(assistantMessage.id)
            }
        }
    }

    private fun sendVideoMessage(content: String) {
        val (prompt, negative) = splitPromptAndNegative(content)
        val userMessage = ChatMessage(role = MessageRole.User, text = content)
        val assistantMessage = ChatMessage(role = MessageRole.Assistant, text = "")
        appendMessagesForMedia(userMessage, assistantMessage, pendingMedia = true)

        generationJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                val rp = _currentDiffusionParams.value
                val sampler = SampleMethod.fromName(rp?.samplingMethod)
                val params = VideoGenParams(
                    prompt = prompt,
                    negativePrompt = negative,
                    width = rp?.width ?: 512,
                    height = rp?.height ?: 512,
                    videoFrames = 16,
                    steps = rp?.steps ?: resolveDefaultSteps(sampler),
                    cfgScale = rp?.cfgScale ?: 7f,
                    // Use registry-pinned seed when available; otherwise roll a new random seed.
                    seed = rp?.seed ?: Clock.System.now().toEpochMilliseconds(),
                    sampleMethod = sampler,
                )
                val result = diffusionRepository.generateVideo(params)
                val frames = result.getOrElse { throw it }
                if (frames.isEmpty()) {
                    finalizeWithError(assistantMessage.id)
                } else {
                    generatedMediaStore.saveVideo(assistantMessage.id, frames) { framePaths ->
                        finalizeMediaMessage(assistantMessage.id, videoFramePaths = framePaths)
                    }
                }
            } catch (_: CancellationException) {
            } catch (error: DiffusionMemoryException) {
                finalizeWithError(assistantMessage.id, error.message.orEmpty())
            } catch (_: Exception) {
                finalizeWithError(assistantMessage.id)
            }
        }
    }

    private fun splitPromptAndNegative(query: String): Pair<String, String> {
        if (!query.contains('|')) return query to ""
        val parts = query.split('|', limit = 2)
        return parts[0].trim() to parts.getOrElse(1) { "" }.trim()
    }

    private fun resolveDefaultSteps(sampler: SampleMethod): Int {
        val model = _selectedModel.value ?: return 20
        val arch = diffusionRepository.getLastLoadedArchitecture()
            ?.let { SdArchitecture.fromNativeString(it) }
            ?: SdArchitectureClassifier.classify(emptyList(), model.modelId)
        val distilled = if (SdArchitectureClassifier.isDistilled(model.modelId))
            DistilledHint.YES else DistilledHint.UNKNOWN
        return DiffusionStepPolicy.recommend(arch, sampler, distilled).steps
    }

    private fun appendMessages(userMessage: ChatMessage, assistantMessage: ChatMessage) {
        _streamingState.value = StreamingState(streamingMessageId = assistantMessage.id)
        _messages.update { (it + userMessage + assistantMessage).toImmutableList() }
        updateReadyCore { it.copy(isGenerating = true) }
    }

    private fun appendMessagesForMedia(
        userMessage: ChatMessage,
        assistantMessage: ChatMessage,
        pendingMedia: Boolean,
    ) {
        _streamingState.value = StreamingState(
            streamingMessageId = assistantMessage.id,
            pendingMediaGeneration = pendingMedia,
        )
        _messages.update { (it + userMessage + assistantMessage).toImmutableList() }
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
    ) {
        _streamingState.update { current ->
            if (current.streamingMessageId != assistantMessageId) current else current.copy(
                streamingText = outputText,
                streamingThinkingText = thinkingText,
                liveStats = liveStats,
            )
        }
    }

    private fun finalizeMessage(assistantMessageId: String, result: GenerationResult) {
        val state = _streamingState.value
        if (state.streamingMessageId != assistantMessageId) return
        val delivery = when (result.stopReason) {
            StopReason.CANCELLED -> MessageDelivery.Stopped
            StopReason.ERROR -> MessageDelivery.Error
            StopReason.MAX_TOKENS -> MessageDelivery.TokenLimit
            StopReason.CONTEXT_FULL -> MessageDelivery.ContextLimit
            else -> if (state.streamingText.isBlank()) MessageDelivery.NoAnswer else MessageDelivery.Complete
        }
        val finalText = state.streamingText
        val finalThinking = state.streamingThinkingText.takeIf { it.isNotBlank() }
        _messages.update { list ->
            val messages = list.toMutableList()
            val idx = messages.indexOfLast { it.id == assistantMessageId }
            if (idx >= 0) {
                messages[idx] = messages[idx].copy(
                    text = finalText,
                    thinking = finalThinking,
                    inferenceMetrics = result.metrics,
                    delivery = delivery,
                )
            }
            messages.toImmutableList()
        }
        _streamingState.value = StreamingState()
    }

    private fun finalizeMediaMessage(
        assistantMessageId: String,
        imagePath: String? = null,
        videoFramePaths: List<String>? = null,
    ): Boolean {
        if (_streamingState.value.streamingMessageId != assistantMessageId) return false
        val messages = _messages.value.toMutableList()
        val index = messages.indexOfLast { it.id == assistantMessageId }
        if (index < 0) return false
        messages[index] = messages[index].copy(
            text = "",
            imagePath = imagePath,
            videoFramePaths = videoFramePaths,
            delivery = MessageDelivery.Complete,
        )
        _messages.value = messages.toImmutableList()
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
        _messages.update { list ->
            val messages = list.toMutableList()
            val idx = messages.indexOfLast { it.id == assistantMessageId }
            if (idx >= 0) {
                messages[idx] = messages[idx].copy(
                    text = stream.streamingText.takeIf(String::isNotBlank) ?: message,
                    thinking = stream.streamingThinkingText.takeIf(String::isNotBlank),
                    delivery = MessageDelivery.Error,
                )
            }
            messages.toImmutableList()
        }
        updateReadyCore { it.copy(isGenerating = false) }
        _streamingState.value = StreamingState()
    }

    private fun recordStoppedMessage(assistantMessageId: String) {
        val stream = _streamingState.value
        if (stream.streamingMessageId != assistantMessageId) return
        _messages.update { messages ->
            messages.map { message ->
                if (message.id == assistantMessageId && message.delivery == null) {
                    message.copy(
                        text = stream.streamingText,
                        thinking = stream.streamingThinkingText.takeIf(String::isNotBlank),
                        delivery = MessageDelivery.Stopped,
                    )
                } else {
                    message
                }
            }.toImmutableList()
        }
        _streamingState.compareAndSet(stream, StreamingState())
    }

    private suspend fun handleContextReset(messages: List<ChatMessage>): ContextResetResult {
        _streamingState.update { it.copy(isCompacting = true) }
        return try {
            manageContext.resetContext(messages)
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
