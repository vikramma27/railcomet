package io.github.vikramma27.railcomet.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/** Everything the app keeps, as one encrypted table: what it is, its name, the content and when it was saved. */
@Entity(tableName = "item", primaryKeys = ["kind", "id"])
data class Item(val kind: String, val id: String, val json: String, val at: Long)

@Dao interface Items {
    @Query("SELECT * FROM item WHERE kind = :kind ORDER BY at DESC") fun flow(kind: String): Flow<List<Item>>
    @Query("SELECT * FROM item WHERE kind = :kind ORDER BY at DESC") suspend fun all(kind: String): List<Item>
    @Query("SELECT * FROM item WHERE kind = :kind AND id = :id") suspend fun get(kind: String, id: String): Item?
    @Query("SELECT * FROM item WHERE kind = :kind AND id IN (:ids)") suspend fun some(kind: String, ids: List<String>): List<Item>
    @Upsert suspend fun put(i: Item)
    @Upsert suspend fun put(i: List<Item>)
    @Query("DELETE FROM item WHERE kind = :kind AND id = :id") suspend fun drop(kind: String, id: String)
    @Query("DELETE FROM item WHERE kind = :kind") suspend fun clear(kind: String)
    @Query("DELETE FROM item WHERE kind = :kind AND at < :before") suspend fun older(kind: String, before: Long)
    @Query("SELECT COUNT(*) FROM item WHERE kind = :kind") suspend fun count(kind: String): Int
}

@Database(entities = [Item::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun items(): Items
    companion object {
        /** True when saved data could not be opened and the app had to start again. The app tells the owner. */
        @Volatile var lost = false; private set
        fun open(ctx: Context): Db {
            System.loadLibrary("sqlcipher")
            val key = Vault.secret(ctx, "db") ?: run {
                // The phone's key store was reset, so the old data can no longer be read by anyone.
                lost = true; ctx.deleteDatabase("railcomet.db"); Vault.wipe(ctx); Vault.forget(ctx, "db"); Vault.forget(ctx, "files"); Vault.secret(ctx, "db")!!
            }
            return Room.databaseBuilder(ctx, Db::class.java, "railcomet.db").openHelperFactory(SupportOpenHelperFactory(key)).build()
        }
    }
}
