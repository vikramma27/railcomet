package io.github.vikramma27.railcomet.data

import android.content.Context
import android.util.Log
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.withTransaction
import kotlinx.coroutines.delay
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
    @Query("DELETE FROM item WHERE kind = :kind AND id IN (:ids)") suspend fun drop(kind: String, ids: List<String>)
    @Query("DELETE FROM item WHERE kind = :kind") suspend fun clear(kind: String)
    @Query("DELETE FROM item WHERE kind = :kind AND at < :before") suspend fun older(kind: String, before: Long)
    @Query("SELECT COUNT(*) FROM item WHERE kind = :kind") suspend fun count(kind: String): Int
}

@Database(entities = [Item::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun items(): Items
    companion object {
        /** True when saved data could not be opened and the app had to start again. The app tells the owner. */
        @Volatile var lost = false
        private const val FILE = "railcomet.db"
        /** Waits for a key store that does not answer yet, as happens on some phones right after starting. Saved data is given up only when its key is gone for certain. */
        suspend fun open(ctx: Context, file: String = FILE, slow: () -> Unit = {}): Db {
            System.loadLibrary("sqlcipher"); var gone = 0; var tries = 0; var key: ByteArray? = null
            while (key == null) {
                when (val r = Vault.look(ctx, "db")) {
                    is Vault.Look.Here -> key = r.key
                    Vault.Look.Busy -> gone = 0
                    Vault.Look.Gone -> if (++gone >= 8) { gone = 0; lost = true; Log.w("Railcomet", "the key of the saved data is gone"); ctx.deleteDatabase(file); drop(ctx, file); Vault.wipe(ctx); Vault.forget(ctx, "db"); Vault.forget(ctx, "files") }
                }
                if (key == null) { if (++tries == 4) slow(); delay(minOf(300L * tries, 5_000L)) }
            }
            val k = requireNotNull(key); val db = make(ctx, file, if (direct(ctx, file)) raw(k) else k)
            // A damaged file would stop the app at every start. It is put aside, not deleted, and the app begins again.
            val bad = runCatching { db.items().count("set") }.exceptionOrNull() ?: return db
            if (generateSequence<Throwable>(bad) { it.cause }.take(6).none { x -> (x.javaClass.simpleName + " " + x.message).let { "NotADatabase" in it || "Corrupt" in it || "not a database" in it || "malformed" in it } }) throw bad
            runCatching { db.close() }; val f = ctx.getDatabasePath(file); f.renameTo(java.io.File(f.path + ".damaged")); ctx.deleteDatabase(file)
            // Right after an update there is a copy from just before it. It is a few days old at most, and far better than nothing.
            val copy = java.io.File(f.path + BEFORE)
            if (copy.exists()) { val at = copy.lastModified(); copy.renameTo(f); java.io.File(copy.path + "-wal").renameTo(java.io.File(f.path + "-wal")); val old = make(ctx, file, if (direct(ctx, file)) raw(k) else k); if (runCatching { old.items().count("set") }.isSuccess) { back = java.time.Instant.ofEpochMilli(at); return old }; runCatching { old.close() }; ctx.deleteDatabase(file) }
            lost = true; return make(ctx, file, if (direct(ctx, file)) raw(k) else k)
        }
        /** Set when the saved data was damaged and the copy made before an update took its place: when that copy was made. */
        @Volatile var back: java.time.Instant? = null
        internal const val BEFORE = ".before"; private const val DAYS = 3
        /** Copies the saved data as it is, still encrypted. Nothing is written while the two files are read, so they belong together. */
        suspend fun keep(ctx: Context, db: Db, file: String = FILE) { val f = ctx.getDatabasePath(file); val to = java.io.File(f.path + BEFORE); drop(ctx, file)
            try { db.withTransaction { db.items().count("set"); f.copyTo(to, true); java.io.File(f.path + "-wal").takeIf { it.exists() }?.copyTo(java.io.File(to.path + "-wal"), true) } } catch (e: Exception) { drop(ctx, file); throw e } }
        private fun drop(ctx: Context, file: String) { val p = ctx.getDatabasePath(file).path + BEFORE; java.io.File(p).delete(); java.io.File("$p-wal").delete() }
        /** The copy goes after a few days: what the owner deletes must really be gone. */
        fun forget(ctx: Context, file: String = FILE, now: Long = System.currentTimeMillis()) { val f = java.io.File(ctx.getDatabasePath(file).path + BEFORE); if (f.exists() && kotlin.math.abs(now - f.lastModified()) > DAYS * 86_400_000L) drop(ctx, file) }
        /** The key is 32 random bytes, so new storage takes it as it is. As a password it is stretched again for each of several connections while everything else waits, which a slow phone feels at every start.
         *  Storage made by versions up to 1.0.3 goes on being opened with a password. Which way a file was made is noted before it is made, so it never has to be guessed. */
        private fun direct(ctx: Context, file: String): Boolean { val p = ctx.getSharedPreferences("storage", Context.MODE_PRIVATE); if (!ctx.getDatabasePath(file).exists() && !p.getBoolean(file, false)) p.edit().putBoolean(file, true).commit(); return p.getBoolean(file, false) }
        private fun raw(key: ByteArray) = ("x'" + key.joinToString("") { "%02x".format(it) } + "'").toByteArray(Charsets.US_ASCII)
        internal fun make(ctx: Context, file: String, key: ByteArray) = Room.databaseBuilder(ctx, Db::class.java, file).openHelperFactory(SupportOpenHelperFactory(key)).build()
    }
}
