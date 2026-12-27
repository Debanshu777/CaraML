package com.debanshu777.caraml.sdk.graph

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.debanshu777.caraml.sdk.graph.sample.withHost
import java.nio.file.Files
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VectorDaoTest {
    private val space = VectorSpace("test", 1, 2)
    private val query = floatArrayOf(1f, 0f)
    private fun key(id: String) = NodeId("doc", id)

    @Test
    fun scansAcrossPagesWithStableTiesAndExclusion() = runTest {
        withHost { db ->
            val nodes = (0..132).map { GraphNode(key(it.toString().padStart(3, '0'))) }
            db.graph().write(nodes)
            val dao = db.vectors()
            for ((index, node) in nodes.withIndex()) {
                dao.put(node.key, space, when (index) {
                    131, 132 -> floatArrayOf(5f, 0f)
                    100 -> floatArrayOf(3f, 4f)
                    else -> floatArrayOf(-1f, 0f)
                })
            }
            val best = dao.nearest("doc", space, query, 4)
            assertEquals(listOf("131", "132", "100", "000"), best.map { it.key.id })
            assertEquals(listOf(1.0, 1.0, 0.6, -1.0), best.map { it.similarity })
            assertEquals("132", dao.nearest("doc", space, query, 1, excludeId = "131").single().key.id)
            assertTrue(dao.nearest("other", space, query).isEmpty())
            val job = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                dao.nearest("doc", space, query)
                error("Search completed after cancellation")
            }
            job.cancelAndJoin()
            assertTrue(job.isCancelled)
        }
    }

    @Test
    fun replacementAndCascadePersistAndCorruptPayloadsAreSkipped() = runTest {
        val directory = Files.createTempDirectory("vector-test").toFile()
        val path = directory.resolve("index.db").absolutePath
        try {
            withHost(path) { db ->
                db.graph().write(listOf("a", "b", "c", "d").map { GraphNode(key(it)) })
                for (id in listOf("a", "b", "c", "d")) db.vectors().put(key(id), space, query)
            }
            BundledSQLiteDriver().open(path).use {
                it.execSQL("UPDATE graph_vector SET payload = X'01' WHERE id = 'b'")
                it.execSQL("UPDATE graph_vector SET payload = X'0000C07F00000000' WHERE id = 'c'")
                it.execSQL("UPDATE graph_vector SET payload = zeroblob(8) WHERE id = 'd'")
            }
            withHost(path) { db ->
                val dao = db.vectors()
                assertEquals(key("a"), dao.nearest("doc", space, query).single().key)
                for (changed in listOf(space.copy(version = 2), space.copy(encoder = "other"), space.copy(dimensions = 3))) {
                    val vector = FloatArray(changed.dimensions) { 1f }
                    assertTrue(dao.nearest("doc", changed, vector).isEmpty())
                    dao.put(key("a"), changed, vector)
                    assertTrue(dao.nearest("doc", space, query).isEmpty())
                    assertEquals(key("a"), dao.nearest("doc", changed, vector).single().key)
                    dao.put(key("a"), space, query)
                }
                db.graph().deleteNode(key("a"))
            }
            withHost(path) { db -> assertTrue(db.vectors().nearest("doc", space, query).isEmpty()) }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun invalidInputsDoNotReplaceGoodData() = runTest {
        withHost { db ->
            val dao = db.vectors()
            db.graph().write(listOf(GraphNode(key("a"))))
            dao.put(key("a"), space, query)
            for (bad in listOf(floatArrayOf(1f), FloatArray(2), floatArrayOf(Float.NaN, 1f), floatArrayOf(1f, Float.POSITIVE_INFINITY))) {
                assertFailsWith<IllegalArgumentException> { dao.put(key("a"), space, bad) }
                assertFailsWith<IllegalArgumentException> { dao.nearest("doc", space, bad) }
            }
            assertFailsWith<IllegalArgumentException> { dao.nearest("doc", space, query, 0) }
            assertEquals(1.0, dao.nearest("doc", space, query).single().similarity)
            dao.remove(key("a"))
            assertTrue(dao.nearest("doc", space, query).isEmpty())
        }
    }

    @Test
    fun wordFeaturesAreDeterministicAndIgnoreCasePunctuationAndOrder() = runTest {
        assertNull(WordVectorEncoder.encode("! ?"))
        val words = WordVectorEncoder.encode("Basil, mint")!!
        assertEquals(384, words.size)
        assertContentEquals(words, WordVectorEncoder.encode("mint BASIL"))
        assertTrue(words.any { it != 0f })
    }
}
