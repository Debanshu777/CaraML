package com.debanshu777.caraml.sdk.graph

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

@Dao
abstract class GraphDao {
    /** Replace node labels in place and add edges atomically. Both endpoints must exist by insert time. */
    @Transaction
    open suspend fun write(nodes: List<GraphNode> = emptyList(), edges: List<GraphEdge> = emptyList()) {
        if (nodes.isNotEmpty()) upsertNodes(nodes)
        if (edges.isNotEmpty()) insertEdges(edges)
    }

    @Upsert
    protected abstract suspend fun upsertNodes(nodes: List<GraphNode>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertEdges(edges: List<GraphEdge>)

    /** One snapshot. Each direction is ordered by relationship type, then the opposite node's key. */
    @Transaction
    open suspend fun read(key: NodeId, type: RelationType? = null): Neighborhood? {
        val node = findNode(key.kind, key.id) ?: return null
        return Neighborhood(
            node,
            outgoing(key.kind, key.id, type?.value),
            incoming(key.kind, key.id, type?.value),
        )
    }

    @Query("SELECT * FROM graph_node WHERE kind = :kind AND id = :id")
    protected abstract suspend fun findNode(kind: String, id: String): GraphNode?

    @Query(
        """
        SELECT * FROM graph_edge
        WHERE source_kind = :kind AND source_id = :id AND (:type IS NULL OR type = :type)
        ORDER BY type, target_kind, target_id
        """,
    )
    protected abstract suspend fun outgoing(kind: String, id: String, type: String?): List<GraphEdge>

    @Query(
        """
        SELECT * FROM graph_edge
        WHERE target_kind = :kind AND target_id = :id AND (:type IS NULL OR type = :type)
        ORDER BY type, source_kind, source_id
        """,
    )
    protected abstract suspend fun incoming(kind: String, id: String, type: String?): List<GraphEdge>

    /** Delete exactly one typed link. Returns the number removed (zero or one). */
    @Delete
    abstract suspend fun deleteEdge(edge: GraphEdge): Int

    /** Cascades to incoming and outgoing edges. Other nodes, including orphans, remain. */
    suspend fun deleteNode(key: NodeId): Int = deleteNodeById(key.kind, key.id)

    @Query("DELETE FROM graph_node WHERE kind = :kind AND id = :id")
    protected abstract suspend fun deleteNodeById(kind: String, id: String): Int
}
