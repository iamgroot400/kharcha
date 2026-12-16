package np.spend

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(indices = [Index("timeMs")])
data class Txn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: String,
    val timeMs: Long,
    val amountPaisa: Long,
    val payee: String,
    val isCredit: Boolean,
    val category: String,
    val unreadable: Boolean = false,
    val raw: String,
    val note: String = "",
    val reviewed: Boolean = false,
    val aiTried: Boolean = false, // so a message is sent to the AI at most once
    val synced: Boolean = false,  // pushed to Supabase; a trigger flips it back on any later edit
) {
    fun event() = Event(source, amountPaisa, isCredit, timeMs)
}

/** Local id of a deleted Txn, so the sync can delete it in Supabase too. */
@Entity
data class Tombstone(@PrimaryKey val localId: Long)

/** A payee the user has categorized; key is normalizePayee(payee). */
@Entity
data class Rule(@PrimaryKey val payeeKey: String, val category: String)

/** A category the user made up, and which group it counts toward. Built-ins live in DEFAULT_CATS. */
@Entity
data class Cat(@PrimaryKey val name: String, val kind: Kind)

@Dao
interface TxnDao {
    @Insert suspend fun insert(t: Txn): Long
    @Update suspend fun update(t: Txn)
    @Query("DELETE FROM Txn WHERE id = :id") suspend fun delete(id: Long)
    @Query("SELECT * FROM Txn WHERE unreadable = 1 AND aiTried = 0") suspend fun aiQueue(): List<Txn>
    @Query("SELECT * FROM Txn WHERE synced = 0 LIMIT 200") suspend fun unsynced(): List<Txn>
    /** Marks a pushed row synced only if it wasn't edited while the push was in flight. */
    @Query("UPDATE Txn SET synced = 1 WHERE id = :id AND note = :note AND category = :category AND payee = :payee " +
        "AND reviewed = :reviewed AND unreadable = :unreadable AND amountPaisa = :amountPaisa")
    suspend fun markSyncedIf(id: Long, note: String, category: String, payee: String, reviewed: Boolean,
                             unreadable: Boolean, amountPaisa: Long)
    @Query("SELECT localId FROM Tombstone") suspend fun tombstones(): List<Long>
    @Query("DELETE FROM Tombstone WHERE localId IN (:ids)") suspend fun clearTombstones(ids: List<Long>)
    @Query("SELECT * FROM Txn WHERE id = :id") suspend fun byId(id: Long): Txn?
    @Query("SELECT * FROM Txn WHERE id = :id") fun byIdFlow(id: Long): Flow<Txn?>
    @Query("SELECT * FROM Txn WHERE timeMs >= :from AND timeMs < :to ORDER BY timeMs DESC") suspend fun between(from: Long, to: Long): List<Txn>
    @Query("SELECT * FROM Txn WHERE timeMs >= :from AND timeMs < :to ORDER BY timeMs DESC") fun betweenFlow(from: Long, to: Long): Flow<List<Txn>>
    @Query("SELECT * FROM Txn WHERE timeMs >= :sinceMs AND unreadable = 0") suspend fun recent(sinceMs: Long): List<Txn>
    @Query("SELECT * FROM Txn WHERE note LIKE '%' || :q || '%' OR payee LIKE '%' || :q || '%' ORDER BY timeMs DESC")
    fun search(q: String): Flow<List<Txn>>
}

@Dao
interface RuleDao {
    @Upsert suspend fun upsert(r: Rule)
    @Query("SELECT * FROM Rule") suspend fun all(): List<Rule>
}

@Dao
interface CatDao {
    @Upsert suspend fun upsert(c: Cat)
    @Query("DELETE FROM Cat WHERE name = :name") suspend fun delete(name: String)
    @Query("SELECT * FROM Cat ORDER BY name") fun flow(): Flow<List<Cat>>
    @Query("SELECT * FROM Cat") suspend fun all(): List<Cat>
}

/** A monthly spending limit for one category. Kept on this phone. */
@Entity
data class Budget(@PrimaryKey val category: String, val limitPaisa: Long)

@Dao
interface BudgetDao {
    @Upsert suspend fun upsert(b: Budget)
    @Query("DELETE FROM Budget WHERE category = :category") suspend fun delete(category: String)
    @Query("SELECT * FROM Budget ORDER BY category") fun flow(): Flow<List<Budget>>
}

/** Something you're saving towards. Money is moved in by hand; the app never touches a real account. */
@Entity
data class SavingsGoal(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val icon: String,
                       val targetPaisa: Long, val savedPaisa: Long = 0, val deadlineMs: Long = 0)

/** An account, holding or debt you track by hand for net worth. Debts count against it. */
@Entity
data class Asset(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val kind: String,
                 val valuePaisa: Long, val updatedMs: Long)

@Dao
interface GoalDao {
    @Upsert suspend fun upsert(g: SavingsGoal)
    @Query("DELETE FROM SavingsGoal WHERE id = :id") suspend fun delete(id: Long)
    @Query("SELECT * FROM SavingsGoal ORDER BY id") fun flow(): Flow<List<SavingsGoal>>
}

@Dao
interface AssetDao {
    @Upsert suspend fun upsert(a: Asset)
    @Query("DELETE FROM Asset WHERE id = :id") suspend fun delete(id: Long)
    @Query("SELECT * FROM Asset ORDER BY kind, name") fun flow(): Flow<List<Asset>>
}

@Database(entities = [Txn::class, Rule::class, Tombstone::class, Cat::class, Budget::class, SavingsGoal::class, Asset::class],
    version = 4, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun txns(): TxnDao
    abstract fun rules(): RuleDao
    abstract fun cats(): CatDao
    abstract fun budgets(): BudgetDao
    abstract fun goals(): GoalDao
    abstract fun assets(): AssetDao
}

/** v1 had a fixed enum (RENT, NECESSITY, ME, OTHER, TRANSFER); v2 stores category names. Keeps every row. */
val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        val rename = "CASE category WHEN 'RENT' THEN 'Rent' WHEN 'NECESSITY' THEN 'Groceries' WHEN 'ME' THEN 'Shopping' " +
            "WHEN 'TRANSFER' THEN 'Transfer' ELSE 'Other' END"
        db.execSQL("UPDATE Txn SET category = $rename") // the sync trigger re-uploads them with the new names
        db.execSQL("UPDATE Rule SET category = $rename")
        db.execSQL("CREATE TABLE IF NOT EXISTS Cat (name TEXT NOT NULL PRIMARY KEY, kind TEXT NOT NULL)")
    }
}

/** v3 adds per-category budgets. Only a new table: every existing row is untouched. */
val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS Budget (category TEXT NOT NULL PRIMARY KEY, limitPaisa INTEGER NOT NULL)")
    }
}

/** v4 adds savings goals and wealth. New tables only. */
val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS SavingsGoal (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, " +
            "icon TEXT NOT NULL, targetPaisa INTEGER NOT NULL, savedPaisa INTEGER NOT NULL, deadlineMs INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS Asset (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, " +
            "kind TEXT NOT NULL, valuePaisa INTEGER NOT NULL, updatedMs INTEGER NOT NULL)")
    }
}

object AppDb {
    @Volatile private var db: Db? = null
    fun get(ctx: Context): Db = db ?: synchronized(this) {
        db ?: Room.databaseBuilder(ctx.applicationContext, Db::class.java, "spend.db")
            .addCallback(object : RoomDatabase.Callback() {
                // Triggers mark every change for sync, so no screen or worker can forget to.
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL("CREATE TRIGGER txn_dirty AFTER UPDATE ON Txn WHEN OLD.synced = 1 AND NEW.synced = 1 " +
                        "BEGIN UPDATE Txn SET synced = 0 WHERE id = NEW.id; END")
                    db.execSQL("CREATE TRIGGER txn_gone AFTER DELETE ON Txn " +
                        "BEGIN INSERT OR IGNORE INTO Tombstone(localId) VALUES (OLD.id); END")
                }
            })
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build().also { db = it }
    }
}
