# Room graph

Add a small directed graph and optional vector search to an existing Kotlin Multiplatform Room database. The host keeps its own database file, driver, schema version and application models. The library uses Room and coroutines. It targets Android, JVM, iOS arm64 and the arm64 iOS simulator.

[See the graph in CaraML](../docs/demo.md#knowledge-graph) · [How saved chats are indexed](../docs/architecture.md#local-conversation-history)

The app groups saved chats by tag and draws topic branches in Compose. This module stores and queries links and vectors. A host can use its own UI and embedding provider.

## Add the graph to a host

1. Depend on `implementation(project(":room-graph"))` in the host’s `commonMain`. Keep the host’s Room compiler configured through KSP for each target. This is a source module with no published Maven artifact. The [version catalog](../gradle/libs.versions.toml) lists the Room and KSP dependencies.
2. Import `com.debanshu777.caraml.sdk.graph.*`. Add `GraphNode::class` and `GraphEdge::class` alongside the existing entities and expose `abstract fun graph(): GraphDao` on the host database. Keep the host’s Room constructor and builder.
3. For an existing database, advance its version and register an additive migration. For example, a host upgrading from version 1 to 2 can use the following migration with `builder.addMigrations(addGraph)`. Room creates the tables itself for new installations.

```kotlin
val addGraph = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) = createGraphTablesV1(connection)
}
```

The migration reserves `graph_node` and `graph_edge`. It creates empty tables without scanning host rows. See the [working host](src/jvmTest/kotlin/com/debanshu777/caraml/sdk/graph/sample/HostDatabase.kt) for the complete JVM setup. CaraML’s [chat history DAO](../app/composeApp/src/commonMain/kotlin/com/debanshu777/caraml/features/chat/data/history/ChatHistoryDao.kt) maps saved conversation IDs and normalized tags to graph keys and backfills existing chats.

## Write and read links

```kotlin
val graph = db.graph()
val document = NodeId("document", "42")
val topic = NodeId("topic", "7")
val tagged = RelationType("tagged")
val edge = GraphEdge(document, tagged, topic)

graph.write(
    nodes = listOf(GraphNode(document), GraphNode(topic, label = "Travel")),
    edges = listOf(edge),
)
val topics = graph.read(document, tagged)?.outgoing?.map { it.target }
val references = graph.read(topic)?.incoming
```

- Keys consist of a nonblank kind and ID. Use stable host IDs even when labels change. Kinds, IDs and relation types are case-sensitive. The host defines the vocabulary.
- `write` upserts the supplied nodes, including their nullable labels, then inserts edges in one transaction. Pass only `edges` to link existing nodes without changing labels. A missing endpoint rolls back the batch. Repeating the same source, type and target adds no duplicate. Self-links are allowed.
- `read` returns a one-hop snapshot or `null` for an unknown key. The optional type filter applies to both directions. Each list sorts by type, then the opposite kind and ID. A self-link appears in both lists. Reads load the entire matching neighborhood.
- `deleteEdge(edge)` removes one exact link. `deleteNode(document)` removes the node and all incident edges, preserving other nodes and host rows. Each returns the number of directly deleted rows, zero or one. Deleting a host row does not delete a graph node automatically. Coordinate both deletions in a host transaction.

## Optional vector lookup

Include `GraphVector::class`, expose `abstract fun vectors(): VectorDao` and call `createVectorTableV1(connection)` after `createGraphTablesV1(connection)` in the migration. Existing graph hosts can add only the vector table. Use compatible spaces for writes and queries.

```kotlin
suspend fun rank(db: HostDatabase, document: NodeId, encoder: TextVectorEncoder = WordVectorEncoder) {
    val vectors = db.vectors()
    val values = encoder.encode("Winter garden") ?: return
    vectors.put(document, encoder.space, values)
    val query = encoder.encode("garden") ?: return
    val matches = vectors.nearest(document.kind, encoder.space, query, limit = 10)
}
```

The default encoder hashes words into 384 signed counts without a model. Cosine similarity measures shared wording and can have hash collisions. A host can supply a learned encoder via `TextVectorEncoder`. Use a new `VectorSpace` identity whenever encoding changes and rebuild the relevant records. Each node has one current vector. A replacement supersedes the previous space. Missing nodes fail the foreign key check. Empty features should trigger `remove(key)`. Node deletion cascades to its vector.

`nearest` scans matching kind, encoder, version and dimensions in 64-row pages on a worker dispatcher. It returns the highest cosine scores including negative ones, breaking ties by ascending database ID. Choose a limit from 1 to 100 and optionally exclude the source ID. The scan checks cancellation and skips malformed, nonfinite or zero-length vectors. Stored payloads use little-endian Float32. The scan holds a Room transaction and total work grows with the number of eligible vectors.

The host controls consent, which text is encoded, cleanup and access. Keep sensitive text out of keys and labels. Graph rows and vectors have the same storage protections as the rest of the host database.

## Verification

```bash
./gradlew -PsdkOnly=true :room-graph:jvmTest :room-graph:compileCommonMainKotlinMetadata verifySdkBoundaries
```

[Persistence tests](src/jvmTest/kotlin/com/debanshu777/caraml/sdk/graph/GraphDaoTest.kt) use Room with bundled SQLite, including a populated database upgraded and reopened on disk. [Vector tests](src/jvmTest/kotlin/com/debanshu777/caraml/sdk/graph/VectorDaoTest.kt) cover ranking, cancellation, corrupt payloads, encoder changes and deletion.

## Recent Changes

- The [app tour](../docs/demo.md#knowledge-graph) shows how saved conversations, topics and follow-ups relate to these records.
- Added stable node keys, typed links and optional versioned vector storage with cancellable exact cosine ranking. Graph and vector migrations compose in the host database.
