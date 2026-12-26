package com.debanshu777.caraml.sdk.graph

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import kotlin.jvm.JvmInline

/** A stable host key scoped by kind. Both parts are opaque and case-sensitive. */
data class NodeId(val kind: String, val id: String) {
    init {
        require(kind.isNotBlank() && id.isNotBlank()) { "A node needs a kind and an ID" }
    }
}

@JvmInline
value class RelationType(val value: String) {
    init {
        require(value.isNotBlank()) { "A relationship needs a type" }
    }
}

@Entity(tableName = "graph_node", primaryKeys = ["kind", "id"])
data class GraphNode(@Embedded val key: NodeId, val label: String? = null)

/** A directed edge. The same endpoints can participate in multiple relationship types. */
@Entity(
    tableName = "graph_edge",
    primaryKeys = ["source_kind", "source_id", "type", "target_kind", "target_id"],
    indices = [Index(value = ["target_kind", "target_id", "type", "source_kind", "source_id"])],
    foreignKeys = [
        ForeignKey(
            entity = GraphNode::class,
            parentColumns = ["kind", "id"],
            childColumns = ["source_kind", "source_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = GraphNode::class,
            parentColumns = ["kind", "id"],
            childColumns = ["target_kind", "target_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class GraphEdge(
    @Embedded(prefix = "source_") val source: NodeId,
    val type: RelationType,
    @Embedded(prefix = "target_") val target: NodeId,
)

data class Neighborhood(
    val node: GraphNode,
    val outgoing: List<GraphEdge>,
    val incoming: List<GraphEdge>,
)
