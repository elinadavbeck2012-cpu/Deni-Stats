package il.deni.tracker.data.db

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** Generic JSON cache: identity, schedule, game:{id}, averages, standings, message:{id}, flags... */
@Entity(tableName = "cache")
data class CacheEntry(@PrimaryKey val key: String, val json: String, val updatedAtMs: Long)

@Entity(tableName = "career_game")
data class CareerGameEntity(
    @PrimaryKey val eventId: String,
    val season: Int,
    val dateMs: Long,
    val pts: Int,
    val reb: Int,
    val ast: Int,
    val stl: Int,
    val blk: Int,
)

@Dao
interface AppDao {
    @Query("SELECT * FROM cache WHERE `key` = :key")
    fun observe(key: String): Flow<CacheEntry?>

    @Query("SELECT * FROM cache WHERE `key` = :key")
    suspend fun get(key: String): CacheEntry?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(e: CacheEntry)

    @Query("DELETE FROM cache WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("SELECT * FROM career_game")
    suspend fun allCareer(): List<CareerGameEntity>

    @Query("SELECT * FROM career_game")
    fun observeCareer(): Flow<List<CareerGameEntity>>

    @Query("DELETE FROM career_game WHERE season = :season")
    suspend fun deleteSeason(season: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putCareer(list: List<CareerGameEntity>)

    @Transaction
    suspend fun replaceSeason(season: Int, list: List<CareerGameEntity>) {
        deleteSeason(season)
        putCareer(list)
    }
}

@Database(entities = [CacheEntry::class, CareerGameEntity::class], version = 1, exportSchema = false)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        fun create(ctx: Context): AppDb =
            Room.databaseBuilder(ctx.applicationContext, AppDb::class.java, "deni.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
