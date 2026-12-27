@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.features.modelhub.presentation.search

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import com.debanshu777.caraml.core.download.DownloadArtifactRequest
import com.debanshu777.caraml.core.download.DownloadArtifactSnapshot
import com.debanshu777.caraml.core.download.DownloadArtifactState
import com.debanshu777.caraml.core.download.DownloadBatchSnapshot
import com.debanshu777.caraml.core.download.DownloadBatchState
import com.debanshu777.caraml.core.download.DownloadUserIntent
import com.debanshu777.caraml.core.recommendation.storage.EncodedModelEvidence
import com.debanshu777.caraml.core.recommendation.storage.InstalledEvidenceState
import com.debanshu777.caraml.features.modelhub.presentation.search.components.ModelDownloadQueueRow
import com.debanshu777.caraml.features.modelhub.presentation.search.components.ModelDownloadBatchControls
import com.debanshu777.caraml.features.modelhub.presentation.search.components.ModelDownloadQueueEntry
import com.debanshu777.caraml.core.download.transfer.ArtifactFileAccessException
import com.debanshu777.caraml.core.download.transfer.DownloadArtifactIdentity
import com.debanshu777.caraml.core.download.transfer.DownloadMetadataDTO
import com.debanshu777.caraml.core.download.transfer.IncompleteDownloadException
import com.debanshu777.caraml.core.download.transfer.InsufficientStorageException
import com.debanshu777.caraml.core.rating.ui.formatStorageBytes
import kotlin.test.Test
import kotlin.test.assertEquals

class ModelDownloadQueueUiTest {
    @Test
    fun storageLabelsKeepTenthsWhileInstallMessagesStayCompact() {
        val bytes = 120L * 1024 + 512
        assertEquals("120.5 KB", formatStorageBytes(bytes))
        assertEquals(
            "Not enough storage space. Need 120 KB but only 1.5 KB is available.",
            downloadFailureMessage(InsufficientStorageException(bytes, 1536L)),
        )
    }

    @Test
    fun downloadFailuresKeepTheirSpecificRecoveryMessage() {
        assertEquals(
            "Model storage is unavailable. Please check storage access and try again.",
            downloadFailureMessage(ArtifactFileAccessException()),
        )
        assertEquals(
            "Download was interrupted and the file is incomplete. Please try again.",
            downloadFailureMessage(IncompleteDownloadException(1L, 2L)),
        )
        assertEquals("Install failed", downloadFailureMessage(Exception("internal detail"), "Install failed"))
    }

    @Test
    fun cancelledArtifactsWithPendingCleanupRemainVisibleAndOfferOnlyCancellationRetry() = runComposeUiTest {
        val (original, artifact) = queueSnapshot(DownloadBatchState.CANCELLED, DownloadArtifactState.CANCELLED)
        val batch = original.copy(userIntent = DownloadUserIntent.CANCEL, cancellationCleanupPending = true)
        val cancellations = mutableListOf<Pair<String, String>>()
        setContent {
            MaterialTheme {
                ModelDownloadQueueEntry(listOf(batch), onClick = {}, onPause = { _, _ -> },
                    onResume = { _, _ -> }, onRetry = { _, _ -> },
                    onCancel = { batchId, artifactId -> cancellations += batchId to artifactId })
            }
        }
        onNodeWithTag("model-download-queue-entry").assertIsDisplayed()
        onNodeWithText("Cancellation cleanup pending").assertIsDisplayed()
        listOf("Pause download", "Resume download", "Retry download").forEach {
            onNodeWithText(it).assertDoesNotExist()
        }
        onNodeWithText("Retry cancellation").performClick()
        runOnIdle { assertEquals(listOf(batch.batchId to artifact.artifactId), cancellations) }
    }

    @Test
    fun activeQueueAppearsInlineBelowFiltersAndOpensQueue() = runComposeUiTest {
        val (batch, _) = queueSnapshot(DownloadBatchState.RUNNING, DownloadArtifactState.RUNNING)
        var opens = 0
        setContent {
            MaterialTheme {
                Box(Modifier.width(420.dp).height(800.dp)) {
                    ModelHubScreenLayout(
                        selectedTabIndex = 0,
                        onTabSelected = {},
                        sharedContext = { Text("Device profile") },
                        discoverContent = { chrome ->
                            ModelHubTabLayout(header = chrome.header, context = chrome.context, snackbarHostState = chrome.snackbarHostState, toolbar = {}, results = {}, summary = {
                                Text("Filters")
                                ModelDownloadQueueEntry(listOf(batch), onClick = { opens++ })
                            })
                        },
                        libraryContent = {},
                    )
                }
            }
        }
        val profile = onNodeWithText("Device profile").fetchSemanticsNode().boundsInRoot
        val queue = onNodeWithTag("model-download-queue-entry").fetchSemanticsNode().boundsInRoot
        val tabs = onNodeWithTag("model-tabs").fetchSemanticsNode().boundsInRoot
        val filters = onNodeWithText("Filters").fetchSemanticsNode().boundsInRoot
        kotlin.test.assertTrue(tabs.bottom <= profile.top)
        kotlin.test.assertTrue(tabs.bottom <= filters.top)
        kotlin.test.assertTrue(filters.bottom <= queue.top)
        onNodeWithText("Downloading").assertIsDisplayed()
        onNodeWithText("Download details").performScrollTo().performClick()
        runOnIdle { assertEquals(1, opens) }
    }

    @Test
    fun unknownTransferTotalIsIndeterminateAndCanBePaused() = runComposeUiTest {
        var pauses = 0
        val (batch, artifact) = queueSnapshot(DownloadBatchState.RUNNING, DownloadArtifactState.RUNNING)
        setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column {
                    ModelDownloadQueueRow(batch, artifact)
                    ModelDownloadBatchControls(batch, { pauses++ }, {}, {}, {})
                }
            }
        }
        onNodeWithText("Downloading").assertIsDisplayed()
        onNodeWithText("Progress unavailable").assertIsDisplayed()
        onNodeWithText("0%").assertDoesNotExist()
        onNodeWithText("Pause download").performClick()
        runOnIdle { assertEquals(1, pauses) }
    }

    @Test
    fun pausedVerificationReportsPauseAndResumesOnlyAfterUserAction() = runComposeUiTest {
        val (originalBatch, originalArtifact) = queueSnapshot(DownloadBatchState.VERIFYING, DownloadArtifactState.VERIFYING)
        val artifact = originalArtifact.copy(
            userIntent = DownloadUserIntent.PAUSE,
            bytesReceived = originalArtifact.request.metadata.artifact.expectedBytes,
            expectedBytes = originalArtifact.request.metadata.artifact.expectedBytes,
        )
        val batch = originalBatch.copy(userIntent = DownloadUserIntent.PAUSE, artifacts = listOf(artifact))
        var resumes = 0
        setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column {
                    ModelDownloadQueueRow(batch, artifact)
                    ModelDownloadBatchControls(batch, {}, { resumes++ }, {}, {})
                }
            }
        }
        onNodeWithText("Verification paused").assertIsDisplayed()
        onNodeWithText("100%", substring = true).assertIsDisplayed()
        onNodeWithText("Verifying").assertDoesNotExist()
        onNodeWithText("Pause download").assertDoesNotExist()
        onNodeWithText("Retry download").assertDoesNotExist()
        runOnIdle { assertEquals(0, resumes) }
        onNodeWithText("Resume download").performClick()
        runOnIdle { assertEquals(1, resumes) }
    }

    @Test
    fun activeVerificationDoesNotOfferResume() = runComposeUiTest {
        val (batch, artifact) = queueSnapshot(DownloadBatchState.VERIFYING, DownloadArtifactState.VERIFYING)
        setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column {
                    ModelDownloadQueueRow(batch, artifact)
                    ModelDownloadBatchControls(batch, {}, {}, {}, {})
                }
            }
        }
        onNodeWithText("Verifying").assertIsDisplayed()
        onNodeWithText("Verification paused").assertDoesNotExist()
        onNodeWithText("Resume download").assertDoesNotExist()
    }

    @Test
    fun pausedAndFailedRowsExposeOnlyValidRecovery() = runComposeUiTest {
        val (pausedBatch, pausedArtifact) = queueSnapshot(DownloadBatchState.PAUSED, DownloadArtifactState.PAUSED)
        val (failedBatch, failedArtifact) = queueSnapshot(DownloadBatchState.FAILED_RETRYABLE, DownloadArtifactState.FAILED_RETRYABLE)
        setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column {
                    ModelDownloadQueueRow(pausedBatch, pausedArtifact)
                    ModelDownloadBatchControls(pausedBatch, {}, {}, {}, {})
                    ModelDownloadQueueRow(failedBatch, failedArtifact)
                    ModelDownloadBatchControls(failedBatch, {}, {}, {}, {})
                }
            }
        }
        onNodeWithText("Resume download").assertIsDisplayed()
        onNodeWithText("Retry download").assertIsDisplayed()
        onNodeWithText("Download failed · retry available").assertIsDisplayed()
        onNodeWithText("Pause download").assertDoesNotExist()
    }
}

private fun queueSnapshot(
    batchState: DownloadBatchState,
    artifactState: DownloadArtifactState,
): Pair<DownloadBatchSnapshot, DownloadArtifactSnapshot> {
    val identity = requireNotNull(DownloadArtifactIdentity.create(
        repositoryId = "sample/model",
        immutableRevision = "a".repeat(40),
        relativePath = "model.gguf",
        remoteObjectId = null,
        expectedBytes = 1_000_000L,
    ))
    val artifact = DownloadArtifactSnapshot(
        artifactId = "artifact-$artifactState",
        batchId = "batch-$batchState",
        request = DownloadArtifactRequest(
            metadata = DownloadMetadataDTO(identity, "model", identity.expectedBytes, null, null, null),
            primary = true,
        ),
        state = artifactState,
        userIntent = DownloadUserIntent.RUN,
        bytesReceived = 128L,
        expectedBytes = 0L,
    )
    val batch = DownloadBatchSnapshot(
        batchId = artifact.batchId,
        ownerModelId = identity.repositoryId,
        modelType = "LLM",
        displayName = "Sample model",
        state = batchState,
        userIntent = DownloadUserIntent.RUN,
        artifacts = listOf(artifact),
        evidence = EncodedModelEvidence(InstalledEvidenceState.REQUIRES_ENRICHMENT, 1, "", ""),
    )
    return batch to artifact
}
