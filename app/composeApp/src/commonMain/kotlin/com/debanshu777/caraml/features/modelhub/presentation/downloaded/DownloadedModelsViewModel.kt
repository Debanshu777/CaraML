package com.debanshu777.caraml.features.modelhub.presentation.downloaded

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.debanshu777.caraml.core.storage.catalog.InstalledModelRemovalResult
import com.debanshu777.caraml.core.storage.catalog.InstalledModelRemovalService
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity
import com.debanshu777.caraml.core.storage.localmodel.LocalModelRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DownloadedModelsViewModel(
    localModelRepository: LocalModelRepository,
    private val removalService: InstalledModelRemovalService? = null,
) : ViewModel() {

    val downloadedModels = localModelRepository.getAllDownloadedFiles()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0),
            initialValue = emptyList()
        )

    // null means browsing. An empty set keeps selection controls visible after deselecting the last row.
    private val _selectedIds = MutableStateFlow<Set<Long>?>(null)
    val selectedIds = _selectedIds.asStateFlow()

    private val _isDeleting = MutableStateFlow(false)
    val isDeleting: StateFlow<Boolean> = _isDeleting.asStateFlow()

    private val _deleteResultMessage = MutableStateFlow<String?>(null)
    val deleteResultMessage: StateFlow<String?> = _deleteResultMessage.asStateFlow()

    fun beginSelection(model: LocalModelEntity? = null) {
        _selectedIds.update { if (model == null) it.orEmpty() else it.orEmpty() + model.id }
    }

    fun toggleSelection(model: LocalModelEntity) {
        _selectedIds.update { ids ->
            when {
                ids == null -> null
                model.id in ids -> ids - model.id
                else -> ids + model.id
            }
        }
    }

    fun clearSelection() {
        _selectedIds.value = null
    }

    fun acknowledgeDeleteResult() {
        _deleteResultMessage.value = null
    }

    fun deleteSelected() {
        if (_isDeleting.value) return
        val ids = _selectedIds.value.orEmpty()
        if (ids.isEmpty()) return
        val snapshot = downloadedModels.value.filter { it.id in ids }
        _isDeleting.value = true
        viewModelScope.launch {
            try {
                _deleteResultMessage.value = null
                var anyFailed = false
                val removedIds = mutableSetOf<Long>()
                withContext(Dispatchers.IO) {
                    for (entity in snapshot) {
                        try {
                            when (removalService?.remove(entity) ?: InstalledModelRemovalResult.Rejected) {
                                InstalledModelRemovalResult.Removed -> removedIds.add(entity.id)
                                InstalledModelRemovalResult.RemovedWithCleanupFailure -> {
                                    removedIds.add(entity.id)
                                    anyFailed = true
                                }
                                InstalledModelRemovalResult.Rejected -> anyFailed = true
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            anyFailed = true
                        }
                    }
                }
                _selectedIds.update { ids -> ids?.minus(removedIds)?.takeIf { it.isNotEmpty() } }
                if (anyFailed) {
                    _deleteResultMessage.value = "Could not remove some items. Try again."
                }
            } finally {
                _isDeleting.value = false
            }
        }
    }
}
