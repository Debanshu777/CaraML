package com.debanshu777.caraml.sdk.graph

import androidx.sqlite.SQLiteException
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.debanshu777.caraml.sdk.graph.sample.Document
import com.debanshu777.caraml.sdk.graph.sample.withHost
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class GraphDaoTest {
    private val first = GraphNode(NodeId("document", "1"))
    private val second = GraphNode(NodeId("document", "2"))
    private val topic = GraphNode(NodeId("topic", "1"), "Travel")
    private val tagged = RelationType("tagged")
    private val related = RelationType("related")
    private val link = GraphEdge(first.key, tagged, topic.key)

    @Test
    fun migrationPreservesHostDataAndExplicitLinksSurviveReopen() = runTest {
        val directory = Files.createTempDirectory("room-graph").toFile()
        val path = directory.resolve("host.db").absolutePath
        val original = Document("1", "Private body")
        try {
            BundledSQLiteDriver().open(path).use { connection ->
                connection.execSQL("CREATE TABLE document (id TEXT NOT NULL PRIMARY KEY, body TEXT NOT NULL)")
                connection.execSQL("INSERT INTO document VALUES ('1', 'Private body')")
                connection.execSQL("PRAGMA user_version = 1")
            }
            withHost(path) { db ->
                assertEquals(original, db.documents().get("1"))
                assertNull(db.graph().read(first.key))
                db.graph().write(listOf(first, topic), listOf(link))
            }
            withHost(path) { db ->
                assertEquals(Neighborhood(first, listOf(link), emptyList()), db.graph().read(first.key))
                assertEquals(Neighborhood(topic, emptyList(), listOf(link)), db.graph().read(topic.key))
                assertEquals(1, db.graph().deleteNode(first.key))
            }
            withHost(path) { db ->
                assertNull(db.graph().read(first.key))
                assertEquals(Neighborhood(topic, emptyList(), emptyList()), db.graph().read(topic.key))
                assertEquals(original, db.documents().get("1"))
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun repeatedWritesAndLabelUpdatesKeepUniqueTypedLinksInStableOrder() = runTest {
        withHost { db ->
            val graph = db.graph()
            val other = link.copy(type = related)
            val reverse = GraphEdge(topic.key, related, first.key)
            val another = GraphEdge(first.key, related, second.key)
            val links = listOf(link, reverse, other, another)
            repeat(2) { graph.write(listOf(first, topic, second), links) }
            val edited = first.copy(label = "Edited")
            graph.write(nodes = listOf(edited))
            assertEquals(Neighborhood(edited, listOf(another, other, link), listOf(reverse)), graph.read(first.key))
            assertEquals(Neighborhood(edited, listOf(link), emptyList()), graph.read(first.key, tagged))
            assertEquals(Neighborhood(topic, listOf(reverse), listOf(other)), graph.read(topic.key, related))
            assertEquals(1, graph.deleteEdge(other))
            assertEquals(0, graph.deleteEdge(other))
            assertEquals(Neighborhood(edited, listOf(another, link), listOf(reverse)), graph.read(first.key))
        }
    }

    @Test
    fun missingEndpointRollsBackLabelNewNodeAndEarlierEdge() = runTest {
        withHost { db ->
            val graph = db.graph()
            graph.write(nodes = listOf(topic))
            assertFailsWith<SQLiteException> {
                graph.write(
                    nodes = listOf(first, topic.copy(label = "Rolled back")),
                    edges = listOf(link, link.copy(target = second.key)),
                )
            }
            assertNull(graph.read(first.key))
            assertEquals(Neighborhood(topic, emptyList(), emptyList()), graph.read(topic.key))
        }
    }

    @Test
    fun deletingANodeRemovesBothDirectionsAndSelfLinksButPreservesSharedNeighbors() = runTest {
        withHost { db ->
            val graph = db.graph()
            val incoming = GraphEdge(second.key, related, first.key)
            val self = GraphEdge(first.key, related, first.key)
            val shared = link.copy(source = second.key)
            graph.write(listOf(first, topic, second), listOf(link, incoming, self, shared))
            assertEquals(listOf(self, link), assertNotNull(graph.read(first.key)).outgoing)
            assertEquals(1, graph.deleteNode(first.key))
            assertEquals(0, graph.deleteNode(first.key))
            assertNull(graph.read(first.key))
            assertEquals(Neighborhood(second, listOf(shared), emptyList()), graph.read(second.key))
            assertEquals(Neighborhood(topic, emptyList(), listOf(shared)), graph.read(topic.key))
            graph.write(nodes = listOf(first))
            assertEquals(Neighborhood(first, emptyList(), emptyList()), graph.read(first.key))
        }
    }

    @Test
    fun blankIdentifiersAndTypesAreRejected() {
        assertFailsWith<IllegalArgumentException> { NodeId("", "1") }
        assertFailsWith<IllegalArgumentException> { NodeId("document", " ") }
        assertFailsWith<IllegalArgumentException> { RelationType("\n") }
    }
}
