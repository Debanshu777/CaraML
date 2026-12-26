@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import com.debanshu777.caraml.core.theme.CaraMLTheme
import com.debanshu777.caraml.core.theme.ThemePreferences
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConversationLibraryUiTest {
    @Test
    fun savedAndTemporaryActionsAreDistinctAndSearchCanBeCleared() = runComposeUiTest {
        val actions = mutableListOf<String>()
        setContent { Library(actions, temporary = true) }
        onNodeWithText("Incognito is on.", substring = true).assertIsDisplayed()
        onNodeWithText("New chat").performClick()
        onNodeWithText("Incognito chat").performClick()
        onNodeWithTag("chat-history-search").performTextReplacement("missing")
        onNodeWithText("No chats match this search.").assertIsDisplayed()
        onNodeWithText("Kitchen garden").assertDoesNotExist()
        onNodeWithContentDescription("Clear chat search").performClick()
        onNodeWithText("Kitchen garden").performClick()
        runOnIdle { assertEquals(listOf("new:false", "new:true", "open:one"), actions) }
    }

    @Test
    fun pinAndTagEditsTargetTheChosenChatAndLeaveItsPromptTitleAlone() = runComposeUiTest {
        val actions = mutableListOf<String>()
        setContent { Library(actions) }
        onNodeWithText("Kitchen garden").assertIsSelected()
        onNodeWithContentDescription("Manage Kitchen garden").performClick()
        onNodeWithText("Pin").performClick()
        onNodeWithContentDescription("Manage Kitchen garden").performClick()
        onNodeWithText("Edit title and tags").performClick()
        onNodeWithTag("chat-history-tags").performTextReplacement("herbs, mint")
        onNodeWithText("Save").performClick()
        runOnIdle { assertEquals(listOf("pin:one:true", "tags:one:herbs, mint"), actions) }
    }

    @Test
    fun titleNextMovesToTagsAndDoneSavesTheSameChat() = runComposeUiTest {
        val actions = mutableListOf<String>()
        setContent { Library(actions) }
        onNodeWithTag("chat-history-list").performScrollToKey("one")
        onNodeWithContentDescription("Manage Kitchen garden").performClick()
        onNodeWithText("Edit title and tags").performClick()
        onNodeWithTag("chat-history-title").performClick().performTextReplacement(" Mint ")
        onNodeWithTag("chat-history-title").performImeAction()
        onNodeWithTag("chat-history-tags").assertIsFocused().performTextReplacement(" herbs ")
        onNodeWithTag("chat-history-tags").performImeAction()
        onNodeWithTag("chat-history-title").assertDoesNotExist()
        runOnIdle { assertEquals(listOf("rename:one:Mint", "tags:one:herbs"), actions) }
    }

    @Test
    fun emptyTitleCannotBeSavedAndRenamePreservesTags() = runComposeUiTest {
        val actions = mutableListOf<String>()
        setContent { Library(actions) }
        onNodeWithContentDescription("Manage Kitchen garden").performClick()
        onNodeWithText("Edit title and tags").performClick()
        onNodeWithTag("chat-history-title").performTextReplacement("  ")
        onNodeWithText("Save").assertIsNotEnabled()
        onNodeWithTag("chat-history-title").performTextReplacement("  Balcony herbs  ")
        onNodeWithText("Save").performClick()
        runOnIdle { assertEquals(listOf("rename:one:Balcony herbs"), actions) }
    }

    @Test
    fun deletionRequiresConfirmationAndExplainsBranchRetention() = runComposeUiTest {
        val actions = mutableListOf<String>()
        setContent { Library(actions) }
        onNodeWithContentDescription("Manage Kitchen garden").performClick()
        onNodeWithText("Delete chat").performClick()
        onNodeWithText("Separate branch copies will remain.", substring = true).assertIsDisplayed()
        onNodeWithText("Cancel").performClick()
        runOnIdle { assertTrue(actions.isEmpty()) }
        onNodeWithContentDescription("Manage Kitchen garden").performClick()
        onNodeWithText("Delete chat").performClick()
        onNodeWithText("Delete").performClick()
        runOnIdle { assertEquals(listOf("delete:one"), actions) }
    }

    @Test
    fun searchOpensTheSelectedMediaConversationWithItsMode() = runComposeUiTest {
        val opened = mutableListOf<ChatThread>()
        val rows = listOf(
            ChatThread("still", "Morning coast", 2, mode = GenerationMode.Image),
            ChatThread("motion", "Rolling waves", 1, mode = GenerationMode.Video),
        )
        setContent {
            CaraMLTheme(ThemePreferences(reduceMotion = true)) {
                ConversationLibrarySheet(
                    threads = rows, activeId = null, temporary = false, query = "coast", onQuery = {},
                    onNew = {}, onOpen = { opened += it }, onRename = { _, _ -> }, onTags = { _, _ -> },
                    onPin = { _, _ -> }, onDelete = {}, onDismiss = {},
                )
            }
        }
        onNodeWithText("Images").assertIsDisplayed()
        onNodeWithText("Videos").assertIsDisplayed()
        onNodeWithText("Rolling waves").performClick()
        onNodeWithText("Morning coast").performClick()
        runOnIdle { assertEquals(rows.reversed(), opened) }
    }

    @Composable
    private fun Library(actions: MutableList<String>, temporary: Boolean = false) {
        val thread = remember { ChatThread("one", "Kitchen garden", 1, tags = "plants") }
        var query by remember { mutableStateOf("") }
        CaraMLTheme(ThemePreferences(reduceMotion = true)) {
            ConversationLibrarySheet(
                threads = if (query.isEmpty()) listOf(thread) else emptyList(),
                activeId = thread.id,
                temporary = temporary,
                query = query,
                onQuery = { query = it },
                onNew = { actions += "new:$it" },
                onOpen = { actions += "open:${it.id}" },
                onRename = { id, title -> actions += "rename:$id:$title" },
                onTags = { id, tags -> actions += "tags:$id:$tags" },
                onPin = { id, pinned -> actions += "pin:$id:$pinned" },
                onDelete = { actions += "delete:$it" },
                onDismiss = { actions += "dismiss" },
            )
        }
    }
}
