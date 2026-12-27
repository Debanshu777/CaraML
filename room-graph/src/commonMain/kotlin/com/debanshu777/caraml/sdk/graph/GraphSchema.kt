package com.debanshu777.caraml.sdk.graph

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** Call once inside the host's additive Room migration. Room creates these tables on fresh installs. */
fun createGraphTablesV1(connection: SQLiteConnection) {
    connection.execSQL(
        """
        CREATE TABLE graph_node (
            kind TEXT NOT NULL, id TEXT NOT NULL, label TEXT,
            PRIMARY KEY (kind, id)
        )
        """.trimIndent(),
    )
    connection.execSQL(
        """
        CREATE TABLE graph_edge (
            source_kind TEXT NOT NULL, source_id TEXT NOT NULL, type TEXT NOT NULL,
            target_kind TEXT NOT NULL, target_id TEXT NOT NULL,
            PRIMARY KEY (source_kind, source_id, type, target_kind, target_id),
            FOREIGN KEY (source_kind, source_id) REFERENCES graph_node (kind, id) ON DELETE CASCADE,
            FOREIGN KEY (target_kind, target_id) REFERENCES graph_node (kind, id) ON DELETE CASCADE
        )
        """.trimIndent(),
    )
    connection.execSQL(
        """
        CREATE INDEX index_graph_edge_target_kind_target_id_type_source_kind_source_id
        ON graph_edge (target_kind, target_id, type, source_kind, source_id)
        """.trimIndent(),
    )
}

/** Optional vector storage. Introduce it after graph_node in the host migration. */
fun createVectorTableV1(connection: SQLiteConnection) {
    connection.execSQL(
        """
        CREATE TABLE graph_vector (
            kind TEXT NOT NULL, id TEXT NOT NULL, encoder TEXT NOT NULL,
            version INTEGER NOT NULL, dimensions INTEGER NOT NULL, payload BLOB NOT NULL,
            PRIMARY KEY (kind, id),
            FOREIGN KEY (kind, id) REFERENCES graph_node (kind, id) ON DELETE CASCADE
        )
        """.trimIndent(),
    )
    connection.execSQL(
        """
        CREATE INDEX index_graph_vector_kind_encoder_version_dimensions_id
        ON graph_vector (kind, encoder, version, dimensions, id)
        """.trimIndent(),
    )
}
