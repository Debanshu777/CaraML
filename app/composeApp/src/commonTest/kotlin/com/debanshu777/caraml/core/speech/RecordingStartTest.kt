package com.debanshu777.caraml.core.speech

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecordingStartTest {
    @Test
    fun cancellingDuringPreparationDiscardsLateSuccessAndAllowsTheNextStart() = runTest {
        val startup = RecordingStart()
        val preparing = CompletableDeferred<Unit>()
        val ready = CompletableDeferred<Unit>()
        var opened = 0
        val first = launch {
            startup.run(prepare = {
                preparing.complete(Unit)
                // A local model check may finish even after cancellation.
                withContext(NonCancellable) { ready.await() }
            }) { opened++ }
        }
        preparing.await()
        startup.cancel()
        ready.complete(Unit)
        first.join()
        assertTrue(first.isCancelled)
        assertEquals(0, opened)

        startup.run(prepare = {}) { opened++ }
        assertEquals(1, opened)
    }

    @Test
    fun duplicateTapsDoNotQueueASecondCapture() = runTest {
        val startup = RecordingStart()
        val preparing = CompletableDeferred<Unit>()
        val ready = CompletableDeferred<Unit>()
        var opened = 0
        val first = launch {
            startup.run(prepare = {
                preparing.complete(Unit)
                ready.await()
            }) { opened++ }
        }
        preparing.await()
        startup.run(prepare = { error("Duplicate microphone request") }) { opened++ }
        ready.complete(Unit)
        first.join()
        assertEquals(1, opened)
    }
}
