package com.debanshu777.caraml.features.chat.presentation

import com.debanshu777.caraml.core.media.GeneratedMediaStore
import com.debanshu777.caraml.features.chat.data.ChatMessage
import com.debanshu777.caraml.features.chat.data.MessageDelivery
import com.debanshu777.caraml.features.chat.data.MessageRole
import com.debanshu777.caraml.features.chat.data.history.CHAT_HISTORY_FILE
import com.debanshu777.caraml.features.chat.data.history.openChatHistoryDatabase
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.sdk.graph.NodeId
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConversationMediaHistoryTest {
    @Test
    fun editingAReopenedImageThreadKeepsEarlierMediaWhenParentIsDeletedBeforeSubmission() = runTest {
        val base = Files.createTempDirectory("caraml-media-branch")
        val store = GeneratedMediaStore(base.toString(), "branch")
        val database = openChatHistoryDatabase(base.resolve(CHAT_HISTORY_FILE).toString())
        try {
            var visible = persistentListOf<ChatMessage>()
            val history = ConversationHistory(backgroundScope, Dispatchers.Default, database::history, store) { visible = it }
            history.switchMode(GenerationMode.Image, visible)
            val parent = history.active.value.id
            val image = store.saveImage("still", byteArrayOf(7))
            history.record(
                persistentListOf(
                    ChatMessage(role = MessageRole.User, text = "A lake"),
                    ChatMessage("still", MessageRole.Assistant, "", imagePath = image, delivery = MessageDelivery.Complete),
                    ChatMessage("edit", MessageRole.User, "Add waves"),
                    ChatMessage(role = MessageRole.Assistant, text = "", delivery = MessageDelivery.Stopped),
                ),
            )
            history.open(parent)
            history.busy.first { !it }
            history.branch(visible, "edit")
            history.busy.first { !it }
            val child = history.active.value
            assertEquals(parent, child.parentId)
            assertEquals("Add waves", child.initialDraft)
            assertNull(database.history().thread(child.id))
            history.delete(parent)
            history.busy.first { !it }
            assertContentEquals(byteArrayOf(7), store.read(assertNotNull(visible.last().imagePath)))
            history.submitted()
            history.record(
                visible
                    .add(ChatMessage(role = MessageRole.User, text = "Add mountains"))
                    .add(ChatMessage(role = MessageRole.Assistant, text = "", delivery = MessageDelivery.Stopped)),
            )
            history.open(child.id)
            history.busy.first { !it }
            assertNull(history.error.value)
            assertEquals(GenerationMode.Image, database.history().thread(child.id)?.mode)
            assertEquals("Add mountains", database.history().thread(child.id)?.title)
            assertTrue(history.connections(child.id).first().linked.isEmpty())
            assertNull(database.graph().read(NodeId("conversation", parent)))
            store.clear()
            assertContentEquals(byteArrayOf(7), store.read(assertNotNull(visible[1].imagePath)))
        } finally {
            database.close()
            store.clear()
            base.toFile().deleteRecursively()
        }
    }

    @Test
    fun reopenAcrossStoresPreservesFrameOrderAndIsolatesMissingAndDeletedMedia() = runTest {
        val base = Files.createTempDirectory("caraml-media-history")
        val path = base.resolve(CHAT_HISTORY_FILE).toString()
        var visible = persistentListOf<ChatMessage>()
        val first = openChatHistoryDatabase(path)
        val cache = GeneratedMediaStore(base.toString(), "before")
        val imageId: String
        val videoId: String
        try {
            val history = ConversationHistory(backgroundScope, Dispatchers.Default, first::history, cache) { visible = it }
            history.switchMode(GenerationMode.Image, visible)
            imageId = history.active.value.id
            val image = cache.saveImage("still", byteArrayOf(42))
            visible = persistentListOf(
                ChatMessage(role = MessageRole.User, text = "A lake"),
                ChatMessage("still", MessageRole.Assistant, "", imagePath = image, delivery = MessageDelivery.Complete),
            )
            history.record(visible)
            history.switchMode(GenerationMode.Video, visible)
            videoId = history.active.value.id
            val frames = cache.saveVideo("clip", listOf(byteArrayOf(3), byteArrayOf(1), byteArrayOf(2)))
            visible = persistentListOf(
                ChatMessage(role = MessageRole.User, text = "Waves"),
                ChatMessage("clip", MessageRole.Assistant, "", videoFramePaths = frames, delivery = MessageDelivery.Complete),
            )
            history.record(visible)
            history.new(temporary = true)
            val incognitoId = history.active.value.id
            history.record(
                persistentListOf(
                    ChatMessage(role = MessageRole.User, text = "Private waves"),
                    ChatMessage("private-clip", MessageRole.Assistant, "", videoFramePaths = frames),
                ),
            )
            // Opening is queued behind both pending writes.
            history.open(videoId)
            history.busy.first { !it }
            assertNull(history.error.value)
            assertNull(first.history().thread(incognitoId))
            assertNull(first.graph().read(NodeId("conversation", incognitoId)))
            assertNull(first.graph().read(NodeId("tag", "private")))
            assertTrue(first.history().search("Private waves").first().isEmpty())
            assertNull(cache.savedPaths(incognitoId, "private-clip", 3))
            assertEquals(1, first.history().messages(imageId).last().mediaCount)
            assertEquals(3, first.history().messages(videoId).last().mediaCount)
        } finally {
            first.close()
            cache.clear()
        }

        val second = openChatHistoryDatabase(path)
        val store = GeneratedMediaStore(base.toString(), "after", maxAbandonedAgeMillis = 0)
        try {
            store.prepare()
            visible = persistentListOf()
            val history = ConversationHistory(backgroundScope, Dispatchers.Default, second::history, store) { visible = it }
            suspend fun open(id: String) {
                history.open(id) { mode -> history.switchMode(mode, visible) }
                history.busy.first { !it }
                assertNull(history.error.value)
                assertEquals(id, history.active.value.id)
            }
            open(imageId)
            assertEquals(GenerationMode.Image, history.active.value.mode)
            assertEquals("A lake", visible.first().text)
            val savedImage = assertNotNull(visible.last().imagePath)
            assertContentEquals(byteArrayOf(42), store.read(savedImage))
            open(videoId)
            assertEquals(GenerationMode.Video, history.active.value.mode)
            val savedFrames = assertNotNull(visible.last().videoFramePaths)
            assertEquals(listOf(3, 1, 2), savedFrames.map { assertNotNull(store.read(it)).single().toInt() })

            Files.delete(Path.of(savedFrames[1]))
            history.new()
            open(videoId)
            assertEquals("Waves", visible.first().text)
            assertNull(visible.last().videoFramePaths)
            assertTrue("no longer available" in visible.last().text)
            assertNull(store.read(savedFrames[1]))
            history.delete(videoId)
            history.busy.first { !it }
            assertTrue(visible.isEmpty())
            assertFalse(Files.exists(Path.of(savedFrames.first())))
            assertContentEquals(byteArrayOf(42), store.read(savedImage))
            Files.delete(Path.of(savedImage))
            open(imageId)
            assertNull(visible.last().imagePath)
            assertTrue("no longer available" in visible.last().text)
        } finally {
            second.close()
            store.clear()
            base.toFile().deleteRecursively()
        }
    }
}
