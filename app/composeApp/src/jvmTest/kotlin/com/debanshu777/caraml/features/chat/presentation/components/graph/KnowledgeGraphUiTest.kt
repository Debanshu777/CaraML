@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.features.chat.presentation.components.graph

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.CaraMLTheme
import com.debanshu777.caraml.core.theme.ThemeMode
import com.debanshu777.caraml.core.theme.ThemePreferences
import com.debanshu777.caraml.features.chat.data.history.ChatConnections
import com.debanshu777.caraml.features.chat.data.history.ChatReference
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.data.history.LinkedChat
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.modelhub.presentation.search.saveModelHubEvidence
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals

class KnowledgeGraphUiTest {
    private val garden = ChatThread("herbs", "Herb garden", 3, tags = "herbs, Plants", summary = "Grow mint in shade.")
    private val coast = ChatThread("coast", "Coastal walk", 2, mode = GenerationMode.Video, tags = "coast")
    private val image = ChatThread("photo", "Mint study", 1, mode = GenerationMode.Image, tags = "plants, sketch")
    private val library = listOf(garden, coast, image)

    @Test
    fun overviewPrefersCommonTagsWithoutRepeatingChatsOrRenderingUnboundedHistory() {
        assertEquals(listOf(Topic("coast", listOf(coast)), Topic("plants", listOf(garden, image))), libraryTopics(library))
        val many = List(500) { garden.copy(id = "$it", tags = "") }
        assertEquals(many.take(GraphLimit), libraryTopics(many).single().chats)
        assertEquals("Videos", libraryTopics(listOf(coast.copy(tags = ""))).single().label)
    }

    @Test
    fun aFollowUpOccupiesOneOuterSpokeBesideItsSourceEvenWithDifferentTags() {
        val extra = garden.copy(id = "follow", title = "How much light?", tags = "sunlight")
        val chart = libraryTopics(listOf(extra) + library, listOf(ChatReference(extra.id, garden.id)))
        val plants = chart.single { it.label == "plants" }
        assertEquals(listOf(garden, extra, image), plants.chats)
        assertEquals(garden, plants.sources[extra.id])
        assertEquals(4, chart.sumOf { it.chats.size })
    }

    @Test
    fun zoomPreservesThePointUnderTheFingerAndFitResetsPan() {
        val size = IntSize(400, 800)
        val anchor = Offset(70f, 50f)
        val drag = Offset(-12f, 40f)
        val view = GraphViewport().transform(anchor, drag, 2f, size)
        assertEquals(anchor + drag, anchor * view.zoom + view.pan)
        assertEquals(GraphViewport(), view.transform(anchor, drag, .3f, size))
        assertEquals(8f, view.transform(anchor, drag, 20f, size).zoom)
    }

    @Test
    fun listSelectsAndRefocusesWithStoredLinksAndSimilarChats() = runComposeUiTest {
        val opened = mutableListOf<ChatThread>()
        setContent { Graph(library, onOpen = { opened += it }) }
        onNodeWithContentDescription("Show list").performClick()
        onNodeWithText("Herb garden").performClick()
        onNodeWithText("Grow mint in shade.").assertIsDisplayed()
        onNodeWithText("Connections").performClick()
        onNodeWithText("Overview").assertIsDisplayed()
        onNodeWithContentDescription("Show list").performClick()
        onNodeWithText("plants").assertIsDisplayed()
        onNodeWithText("Similar").assertIsDisplayed()
        onNodeWithText("Coastal walk").performClick()
        onNodeWithText("Open chat").performClick()
        runOnIdle { assertEquals(listOf(coast), opened) }
    }

    @Test
    fun singleLeafCanBeTappedAndOpenIsGuardedWhileBusy() = runComposeUiTest {
        setContent { Graph(listOf(garden), canSwitch = false) }
        onNodeWithContentDescription("Zoom in").performClick()
        onNodeWithText("Fit").performClick()
        onNodeWithContentDescription("Zoom out").assertIsNotEnabled()
        onNodeWithText("herbs").performClick()
        onNodeWithText("Herb garden").performClick()
        onNodeWithText("Grow mint in shade.").assertIsDisplayed()
        onNodeWithText("Open chat").assertIsNotEnabled()
        onNodeWithContentDescription("Clear selection").performClick()
        onNodeWithText("Open chat").assertDoesNotExist()
    }

    @Test
    fun denseBranchScrollsAndReturnsToOverview() = runComposeUiTest {
        val title = "Which herbs keep growing under the biggest trees in the northern garden after winter?"
        val chats = List(40) { garden.copy(id = "garden-$it", title = "$title $it", tags = "garden") }
        setContent { Graph(chats, width = 320, height = 600, dark = true) }
        onNodeWithText("garden").assertIsDisplayed().performClick()
        onNodeWithText("$title 0").assertIsDisplayed()
        onNodeWithTag("topic-branch").performScrollToKey("garden-39")
        onNodeWithText("$title 39").assertIsDisplayed()
        saveModelHubEvidence("graph-dense-branch.png", "graph-root")
        onNodeWithContentDescription("Back").performClick()
        onNodeWithTag("knowledge-graph-canvas").assertIsDisplayed()
        onNodeWithTag("topic-branch").assertDoesNotExist()
    }

    @Test
    fun backDuringFocusRestoresTheSameTopicBounds() = runComposeUiTest {
        mainClock.autoAdvance = false
        setContent { Graph(sample, width = 360, height = 740, reduceMotion = false) }
        mainClock.advanceTimeBy(350)
        val before = onNodeWithText("botany").fetchSemanticsNode().boundsInRoot
        onNodeWithText("botany").performClick()
        mainClock.advanceTimeBy(96)
        onNodeWithContentDescription("Back").performClick()
        mainClock.advanceTimeBy(400)
        onNodeWithTag("topic-branch").assertDoesNotExist()
        assertEquals(before, onNodeWithText("botany").assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun graphUsesPageChromeAndBackNavigation() = runComposeUiTest {
        setContent { Graph(library) }
        onNodeWithTag("page-sticky-chrome").assertIsDisplayed()
        onNodeWithContentDescription("Back").assertIsDisplayed()
        onNodeWithContentDescription("Close knowledge graph").assertDoesNotExist()
    }

    @Test
    fun emptyHistoryExplainsPrivacy() = runComposeUiTest {
        setContent { Graph(emptyList()) }
        onNodeWithText("Incognito chats stay out", substring = true).assertIsDisplayed()
        onNodeWithTag("knowledge-graph-canvas").assertDoesNotExist()
    }

    @Test
    fun denseDarkOverview() = runComposeUiTest {
        setContent { Graph(sample, width = 980, height = 760, dark = true) }
        onNodeWithTag("knowledge-graph-canvas").assertIsDisplayed()
        saveModelHubEvidence("graph-wide.png", "graph-root")
    }

    @Test
    fun portraitDarkOverviewAndSelection() = runComposeUiTest {
        setContent { Graph(sample.take(16), dark = true) }
        onNodeWithText("Knowledge graph").assertIsDisplayed()
        saveModelHubEvidence("graph-phone.png", "graph-root")
        onNodeWithText("botany").performClick()
        saveModelHubEvidence("graph-branch.png", "graph-root")
        onNodeWithText("Wildflowers").performClick()
        onNodeWithText("Open chat").assertIsDisplayed()
        saveModelHubEvidence("graph-selected.png", "graph-root")
    }

    // Opt-in capture for the website. Use the real topic transition and the same
    // four groups as the picker, without reading an installed app's chat history.
    @Test
    fun recordSampleGraph() {
        if (System.getenv("CARAML_VISUAL_EVIDENCE_DIR").isNullOrBlank()) return
        runComposeUiTest {
            val topics = listOf("botany", "space", "ocean", "cinema")
            val chats = sample.filter { it.tags in topics }
            mainClock.autoAdvance = false
            setContent { Graph(chats, dark = true, reduceMotion = false) }
            mainClock.advanceTimeBy(400)
            for (topic in topics) {
                var index = 0
                fun frames(count: Int) = repeat(count) {
                    mainClock.advanceTimeBy(48)
                    saveModelHubEvidence("graph-motion/$topic/${index++}.png", "graph-root")
                }
                frames(10)
                onNodeWithText(topic).assertIsDisplayed().performClick()
                frames(24)
                onNodeWithText(chats.first { it.tags == topic }.title).assertIsDisplayed().performClick()
                frames(24)
                onNodeWithText("Open chat").assertIsDisplayed()
                onNodeWithContentDescription("Clear selection").performClick()
                onNodeWithContentDescription("Back").performClick()
                mainClock.advanceTimeBy(400)
                onNodeWithTag("knowledge-graph-canvas").assertIsDisplayed()
            }
        }
    }

    @Composable
    private fun Graph(
        chats: List<ChatThread>,
        width: Int = 390,
        height: Int = 760,
        dark: Boolean = false,
        reduceMotion: Boolean = true,
        canSwitch: Boolean = true,
        onOpen: (ChatThread) -> Unit = {},
    ) {
        CompositionLocalProvider(LocalDensity provides Density(1f)) {
            Box(Modifier.requiredSize(width.dp, height.dp).testTag("graph-root")) {
                CaraMLTheme(ThemePreferences(reduceMotion = reduceMotion, themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
                    KnowledgeGraphScreen(
                        chats, initialFocusId = null, connections = { id ->
                            assertEquals(garden.id, id)
                            flowOf(ChatConnections(listOf(LinkedChat(image.id, image.title, "Shared tag · plants")), listOf(coast)))
                        },
                        canSwitch = canSwitch, onOpen = onOpen, onBack = {},
                        references = { ids ->
                            flowOf(sample.groupBy { it.tags }.values.mapNotNull { group ->
                                val first = group.first()
                                val next = group.last()
                                if (first.id in ids && next.id in ids) ChatReference(next.id, first.id) else null
                            })
                        },
                    )
                }
            }
        }
    }

    private val sample = listOf(
        "botany" to "Wildflowers|Fern study|Pine needles|Pollination",
        "design" to "Letterforms|Grid systems|Ink swatches|Type scale|Paper grain",
        "ocean" to "Coral reefs|Tide pools|Kelp forests|Sea glass",
        "space" to "Solar flares|Moon atlas|Night sky|Aurora",
        "architecture" to "Bauhaus|Courtyards|Cedar homes|Arcades|Stonework|Light wells",
        "geology" to "Crystals|Fault lines|Glaciers|Sand dunes|Lava tubes",
        "cinema" to "Storyboards|Film grain|Color timing|Long takes",
        "computing" to "Vector search|Graph theory|Algorithms|Databases|Networks|Kotlin",
        "travel" to "Kyoto walks|Alpine lakes|Cycling routes|Rail maps|Lisbon",
        "weather" to "Cloud atlas|Monsoon|Trade winds|Fog banks|Snowfall|Lightning",
        "music" to "Jazz history|Cello studies|Acoustics|Piano tuning|Concert halls",
    ).flatMap { (topic, titles) ->
        titles.split('|').mapIndexed { i, title ->
            val mode = when (i) {
                1, 2 -> GenerationMode.Image
                3 -> GenerationMode.Video
                else -> GenerationMode.Text
            }
            ChatThread(title, title, 1, tags = topic, mode = mode,
                summary = if (title == "Wildflowers") "Field notes on meadow flowers and their pollinators." else "")
        }
    }
}
