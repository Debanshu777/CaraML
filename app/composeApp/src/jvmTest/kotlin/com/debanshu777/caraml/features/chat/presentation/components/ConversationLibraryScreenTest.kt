@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.CaraMLTheme
import com.debanshu777.caraml.core.theme.ThemeMode
import com.debanshu777.caraml.core.theme.ThemePreferences
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.modelhub.presentation.search.saveModelHubEvidence
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConversationLibraryScreenTest {
    @Test
    fun phoneLibraryKeepsSearchAndGraphReachableWithMixedConversations() = runComposeUiTest {
        val chats = listOf(
            ChatThread("garden", "Kitchen garden", 5, pinned = true, summary = "A planting calendar for mint, basil and chives."),
            ChatThread("flowers", "Wildflowers", 4, mode = GenerationMode.Image, summary = "A field guide in watercolour."),
            ChatThread("bees", "Pollination", 3, summary = "Which flowers attract native bees?"),
            ChatThread("tide", "Rolling waves", 2, mode = GenerationMode.Video, summary = "Morning light on the coast."),
            ChatThread("stars", "A night under the stars", 1, summary = "How to find Polaris from the Big Dipper."),
        )
        var graphOpened = false
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                CaraMLTheme(ThemePreferences(themeMode = ThemeMode.DARK, reduceMotion = true)) {
                    Box(Modifier.requiredSize(390.dp, 800.dp)) {
                        ConversationLibraryScreen(
                            threads = chats, activeId = null, temporary = false, query = "", onQuery = {},
                            onNew = {}, onOpen = {}, onRename = { _, _ -> }, onTags = { _, _ -> },
                            onPin = { _, _ -> }, onDelete = {}, onBack = {}, onGraph = { graphOpened = it == null },
                        )
                    }
                }
            }
        }
        onNodeWithTag("chat-history-search").assertIsDisplayed()
        onNodeWithText("Kitchen garden").assertIsDisplayed()
        onNodeWithText("Wildflowers").assertIsDisplayed()
        onNodeWithText("Rolling waves").assertIsDisplayed()
        saveModelHubEvidence("all-chats.png", "chat-history-screen")
        onNodeWithContentDescription("Knowledge graph").performClick()
        runOnIdle { assertTrue(graphOpened) }
    }

    @Test
    fun libraryShowsTheAnswerWithoutChangingSearchOrEditText() = runComposeUiTest {
        val title = "How many lavender plants are in the Willow garden?"
        val answer = "The Willow garden has twelve lavender plants."
        val row = ChatThread("willow", title, 1, summary = "$title · $answer", summaryManual = false,
            tags = "many, lavender, plants, willow", tagsManual = false)
        assertEquals("", row.copy(summary = title).libraryPreview())
        assertEquals(answer, row.copy(title = "The Willow garden", summary = answer).libraryPreview())
        setContent {
            CaraMLTheme(ThemePreferences(reduceMotion = true)) {
                ConversationLibraryScreen(
                    threads = listOf(row), activeId = null, temporary = false, query = "", onQuery = {},
                    onNew = {}, onOpen = {}, onRename = { _, _ -> }, onTags = { _, _ -> },
                    onPin = { _, _ -> }, onDelete = {}, onBack = {},
                )
            }
        }
        onNodeWithText(title).assertIsDisplayed()
        onNodeWithText(answer).assertIsDisplayed()
        onNodeWithText(row.tags).assertDoesNotExist()
        onNodeWithContentDescription("Manage $title").performClick()
        onNodeWithText("Edit chat").performClick()
        onNodeWithText(row.summary).assertExists()
        onNodeWithText(row.tags).assertExists()
    }

    @Test
    fun compactHistoryKeepsSearchAndBackVisibleAndRestoresTheSelectedRowAfterGraph() = runComposeUiTest {
        val rows = List(32) { ChatThread("chat-$it", "Conversation $it", it.toLong(), summary = "Notes from session $it") }
        var graph by mutableStateOf(false)
        var closed = false
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.5f)) {
                CaraMLTheme(ThemePreferences(reduceMotion = true)) {
                    val pages = rememberSaveableStateHolder()
                    Box(Modifier.requiredSize(320.dp, 640.dp)) {
                        if (graph) {
                            TextButton(onClick = { graph = false }) { Text("Return to history") }
                        } else pages.SaveableStateProvider("history") {
                            ConversationLibraryScreen(
                                threads = rows, activeId = null, temporary = false, query = "", onQuery = {},
                                onNew = {}, onOpen = {}, onRename = { _, _ -> }, onTags = { _, _ -> },
                                onPin = { _, _ -> }, onDelete = {}, onBack = { closed = true },
                                onGraph = { graph = true },
                            )
                        }
                    }
                }
            }
        }
        onNodeWithText("All chats").assertIsDisplayed()
        onNodeWithText("Knowledge graph").performScrollTo().assertIsDisplayed()
        onNodeWithTag("chat-history-list").performScrollToKey("chat-16")
        onNodeWithTag("chat-history-search").assertIsDisplayed()
        onNodeWithContentDescription("Manage Conversation 16").performClick()
        onNodeWithText("View connections").performClick()
        onNodeWithText("Return to history").performClick()
        onNodeWithText("Notes from session 16").assertIsDisplayed()
        onNodeWithContentDescription("Back").assertIsDisplayed().performClick()
        runOnIdle { assertTrue(closed) }
    }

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
    fun graphCanOpenOnTheWholeLibraryOrOneEditedChat() = runComposeUiTest {
        val actions = mutableListOf<String>()
        setContent { Library(actions) }
        onNodeWithContentDescription("Knowledge graph").performClick()
        onNodeWithContentDescription("Manage Kitchen garden").performClick()
        onNodeWithText("Edit chat").performClick()
        onNodeWithTag("chat-history-summary").performTextReplacement("  Spring herbs ")
        onNodeWithText("Save").performClick()
        onNodeWithContentDescription("Manage Kitchen garden").performClick()
        onNodeWithText("View connections").performClick()
        runOnIdle { assertEquals(listOf("graph:null", "summary:one:Spring herbs", "graph:one"), actions) }
    }

    @Test
    fun pinAndTagEditsTargetTheChosenChatAndLeaveItsPromptTitleAlone() = runComposeUiTest {
        val actions = mutableListOf<String>()
        setContent { Library(actions) }
        onNodeWithText("Kitchen garden").assertIsSelected()
        onNodeWithContentDescription("Manage Kitchen garden").performClick()
        onNodeWithText("Pin").performClick()
        onNodeWithContentDescription("Manage Kitchen garden").performClick()
        onNodeWithText("Edit chat").performClick()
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
        onNodeWithText("Edit chat").performClick()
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
        onNodeWithText("Edit chat").performClick()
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
                ConversationLibraryScreen(
                    threads = rows, activeId = null, temporary = false, query = "coast", onQuery = {},
                    onNew = {}, onOpen = { opened += it }, onRename = { _, _ -> }, onTags = { _, _ -> },
                    onPin = { _, _ -> }, onDelete = {}, onBack = {},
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
            ConversationLibraryScreen(
                threads = if (query.isEmpty()) listOf(thread) else emptyList(),
                activeId = thread.id,
                temporary = temporary,
                query = query,
                onQuery = { query = it },
                onNew = { actions += "new:$it" },
                onOpen = { actions += "open:${it.id}" },
                onRename = { id, title -> actions += "rename:$id:$title" },
                onTags = { id, tags -> actions += "tags:$id:$tags" },
                onSummary = { id, summary -> actions += "summary:$id:$summary" },
                onGraph = { actions += "graph:$it" },
                onPin = { id, pinned -> actions += "pin:$id:$pinned" },
                onDelete = { actions += "delete:$it" },
                onBack = { actions += "back" },
            )
        }
    }
}
