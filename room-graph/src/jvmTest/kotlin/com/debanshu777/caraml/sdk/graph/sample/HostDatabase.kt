package com.debanshu777.caraml.sdk.graph.sample

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.debanshu777.caraml.sdk.graph.GraphDao
import com.debanshu777.caraml.sdk.graph.GraphEdge
import com.debanshu777.caraml.sdk.graph.GraphNode
import com.debanshu777.caraml.sdk.graph.GraphVector
import com.debanshu777.caraml.sdk.graph.VectorDao
import com.debanshu777.caraml.sdk.graph.createGraphTablesV1
import com.debanshu777.caraml.sdk.graph.createVectorTableV1

@Entity(tableName = "document")
data class Document(@PrimaryKey val id: String, val body: String)

@Dao
interface Documents {
    @Query("SELECT * FROM document WHERE id = :id")
    suspend fun get(id: String): Document?
}

@Database(entities = [Document::class, GraphNode::class, GraphEdge::class, GraphVector::class], version = 2, exportSchema = false)
abstract class HostDatabase : RoomDatabase() {
    abstract fun documents(): Documents
    abstract fun graph(): GraphDao
    abstract fun vectors(): VectorDao
}

internal suspend fun withHost(path: String? = null, block: suspend (HostDatabase) -> Unit) {
    val builder = if (path == null) {
        Room.inMemoryDatabaseBuilder<HostDatabase>()
    } else {
        Room.databaseBuilder<HostDatabase>(name = path)
    }
    val db = builder.setDriver(BundledSQLiteDriver())
        .addMigrations(object : Migration(1, 2) {
            override fun migrate(connection: SQLiteConnection) {
                createGraphTablesV1(connection)
                createVectorTableV1(connection)
            }
        })
        .build()
    try {
        block(db)
    } finally {
        db.close()
    }
}
