package com.debanshu777.caraml.sdk.graph

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

data class VectorSpace(val encoder: String, val version: Int, val dimensions: Int) {
    init {
        require(encoder.isNotBlank() && version > 0 && dimensions in 1..16384)
    }
}

/** One current vector per node. Bind this entity alongside GraphNode when using VectorDao. */
@Entity(
    tableName = "graph_vector",
    primaryKeys = ["kind", "id"],
    indices = [Index(value = ["kind", "encoder", "version", "dimensions", "id"])],
    foreignKeys = [
        ForeignKey(
            entity = GraphNode::class, parentColumns = ["kind", "id"], childColumns = ["kind", "id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
class GraphVector(@Embedded val key: NodeId, @Embedded val space: VectorSpace, val payload: ByteArray)

data class VectorMatch(val key: NodeId, val similarity: Double)

@Dao
abstract class VectorDao {
    /** A replacement may change encoder or dimensions. Invalid input leaves the old vector intact. */
    suspend fun put(key: NodeId, space: VectorSpace, values: FloatArray) {
        require(values.size == space.dimensions && values.all { it.isFinite() } && values.any { it != 0f })
        val bytes = ByteArray(values.size * 4)
        for (i in values.indices) {
            val bits = values[i].toBits()
            for (b in 0..3) bytes[4 * i + b] = (bits ushr (8 * b)).toByte()
        }
        store(GraphVector(key, space, bytes))
    }

    @Upsert
    protected abstract suspend fun store(vector: GraphVector)

    suspend fun remove(key: NodeId) = removeById(key.kind, key.id)

    @Query("DELETE FROM graph_vector WHERE kind = :kind AND id = :id")
    protected abstract suspend fun removeById(kind: String, id: String)

    @Query(
        """
        SELECT * FROM graph_vector
        WHERE kind = :kind AND encoder = :encoder AND version = :version AND dimensions = :dimensions
          AND id > :after AND length(payload) = :dimensions * 4
        ORDER BY id LIMIT 64
        """,
    )
    protected abstract suspend fun page(
        kind: String, encoder: String, version: Int, dimensions: Int, after: String,
    ): List<GraphVector>

    /** Exact cosine scan in a single snapshot. Ties keep the database's ascending ID order. */
    @Transaction
    open suspend fun nearest(
        kind: String,
        space: VectorSpace,
        query: FloatArray,
        limit: Int = 10,
        excludeId: String? = null,
    ): List<VectorMatch> = withContext(Dispatchers.Default) {
        require(kind.isNotBlank() && limit in 1..100 && query.size == space.dimensions)
        val norm = sqrt(query.sumOf { it.toDouble() * it })
        require(norm.isFinite() && norm > 0.0)
        val best = ArrayList<VectorMatch>(limit + 1)
        var after = ""
        while (true) {
            ensureActive()
            val batch = page(kind, space.encoder, space.version, space.dimensions, after)
            for (row in batch) {
                ensureActive()
                if (row.key.id == excludeId) continue
                val raw = cosine(query, norm, row.payload)
                if (!raw.isFinite()) continue
                val score = raw.coerceIn(-1.0, 1.0)
                val index = best.indexOfFirst { score > it.similarity }.let { if (it < 0) best.size else it }
                if (index < limit) {
                    best.add(index, VectorMatch(row.key, score))
                    if (best.size > limit) best.removeAt(limit)
                }
            }
            if (batch.size < 64) break
            after = batch.last().key.id
        }
        best
    }
}

// Little-endian Float32. Accumulate in Double so even very small or large finite inputs are safe.
private fun cosine(query: FloatArray, queryNorm: Double, bytes: ByteArray): Double {
    var dot = 0.0
    var squared = 0.0
    for (i in query.indices) {
        val offset = 4 * i
        val bits = (bytes[offset].toInt() and 255) or ((bytes[offset + 1].toInt() and 255) shl 8) or
            ((bytes[offset + 2].toInt() and 255) shl 16) or (bytes[offset + 3].toInt() shl 24)
        val x = Float.fromBits(bits).toDouble()
        dot += query[i] * x
        squared += x * x
    }
    return dot / (queryNorm * sqrt(squared))
}
