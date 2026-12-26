package com.aleix.tvfornas.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import com.aleix.tvfornas.data.nas.NasServerConfig
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "nas_servers")
data class NasServerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val host: String,
    val port: Int = 445,
    val shareName: String,
    val basePath: String = "",
    val username: String = "",
    val password: String = "",
    val domain: String = "",
    val isGuest: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    fun toConfig(): NasServerConfig = NasServerConfig(
        id = id,
        name = name,
        host = host,
        port = port,
        shareName = shareName,
        basePath = basePath,
        username = username,
        password = password,
        domain = domain,
        isGuest = isGuest
    )

    companion object {
        fun fromConfig(config: NasServerConfig): NasServerEntity = NasServerEntity(
            id = config.id,
            name = config.name,
            host = config.host,
            port = config.port,
            shareName = config.shareName,
            basePath = config.basePath,
            username = config.username,
            password = config.password,
            domain = config.domain,
            isGuest = config.isGuest
        )
    }
}

@Entity(
    tableName = "media_items",
    indices = [Index(value = ["uri"], unique = true)]
)
data class MediaItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val uri: String,
    val serverId: Long = 0L,
    val fileName: String,
    val relativePath: String = "",
    val fileSizeBytes: Long = 0L,
    val title: String,
    val originalTitle: String? = null,
    val overview: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val year: Int? = null,
    val rating: Double = 0.0,
    val doubanRating: Double? = null,
    val credits: String? = null,
    val collectionName: String? = null,
    val scrapedAtMs: Long? = null,
    val runtimeMinutes: Int? = null,
    val genresCsv: String = "",
    val badgesCsv: String = "",
    val isTvShow: Boolean = false,
    val season: Int? = null,
    val episode: Int? = null,
    val tmdbId: Int? = null,
    val imdbId: String? = null,
    val lastPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastPlayedAtMs: Long = 0L,
    val isWatched: Boolean = false,
    val externalSubtitlePath: String? = null,
    val addedAtMs: Long = System.currentTimeMillis()
) {
    val badges: List<String>
        get() = badgesCsv.split('|').map { it.trim() }.filter { it.isNotEmpty() }

    val genres: List<String>
        get() = genresCsv.split('|').map { it.trim() }.filter { it.isNotEmpty() }

    val progressFraction: Float
        get() = if (durationMs > 0L && lastPositionMs > 0L) {
            (lastPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val episodeTag: String?
        get() = if (isTvShow && season != null && episode != null) {
            "S%02dE%02d".format(season, episode)
        } else if (isTvShow && episode != null) {
            "EP%02d".format(episode)
        } else {
            null
        }
}

@Dao
interface NasServerDao {
    @Query("SELECT * FROM nas_servers ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<NasServerEntity>>

    @Query("SELECT * FROM nas_servers")
    suspend fun getAll(): List<NasServerEntity>

    @Query("SELECT * FROM nas_servers WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): NasServerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(server: NasServerEntity): Long

    @Delete
    suspend fun delete(server: NasServerEntity)
}

@Dao
interface MediaItemDao {
    @Query("SELECT * FROM media_items ORDER BY addedAtMs DESC")
    fun observeAll(): Flow<List<MediaItemEntity>>

    @Query("""
        SELECT * FROM media_items WHERE isTvShow = 1 AND
        ((:tmdb IS NOT NULL AND tmdbId = :tmdb) OR
         (:tmdb IS NULL AND tmdbId IS NULL AND title = :title COLLATE NOCASE AND year IS :year))
    """)
    fun observeSeries(tmdb: Int?, title: String, year: Int?): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<MediaItemEntity?>

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE uri = :uri LIMIT 1")
    suspend fun getByUri(uri: String): MediaItemEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addNew(items: List<MediaItemEntity>)

    @Query("SELECT * FROM media_items WHERE serverId = :serverId")
    suspend fun getByServer(serverId: Long): List<MediaItemEntity>

    // Network requests run outside this transaction. Re-read the playback fields
    // here so a late response cannot undo a resume point, subtitle or deletion.
    @Transaction
    suspend fun saveMetadata(items: List<MediaItemEntity>) {
        for (info in items) {
            val current = getById(info.id) ?: continue
            if (current.uri != info.uri) continue
            update(info.copy(
                lastPositionMs = current.lastPositionMs,
                durationMs = current.durationMs,
                lastPlayedAtMs = current.lastPlayedAtMs,
                isWatched = current.isWatched,
                externalSubtitlePath = current.externalSubtitlePath
            ))
        }
    }

    @Update
    suspend fun update(item: MediaItemEntity)

    @Query(
        """
        UPDATE media_items
        SET lastPositionMs = :positionMs,
            durationMs = CASE WHEN :durationMs > 0 THEN :durationMs ELSE durationMs END,
            lastPlayedAtMs = :playedAtMs,
            isWatched = :isWatched
        WHERE id = :id
        """
    )
    suspend fun updatePlaybackProgress(
        id: Long,
        positionMs: Long,
        durationMs: Long,
        playedAtMs: Long = System.currentTimeMillis(),
        isWatched: Boolean
    )

    @Query("UPDATE media_items SET isWatched = :watched, lastPositionMs = CASE WHEN :watched THEN 0 ELSE lastPositionMs END WHERE id = :id")
    suspend fun setWatched(id: Long, watched: Boolean)

    @Query("UPDATE media_items SET externalSubtitlePath = :subtitlePath WHERE id = :id")
    suspend fun updateExternalSubtitle(id: Long, subtitlePath: String?)

    @Query("DELETE FROM media_items WHERE serverId = :serverId")
    suspend fun deleteByServerId(serverId: Long)
}

@Database(
    entities = [NasServerEntity::class, MediaItemEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun nasServerDao(): NasServerDao
    abstract fun mediaItemDao(): MediaItemDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN doubanRating REAL")
                db.execSQL("ALTER TABLE media_items ADD COLUMN credits TEXT")
                db.execSQL("ALTER TABLE media_items ADD COLUMN collectionName TEXT")
                db.execSQL("ALTER TABLE media_items ADD COLUMN scrapedAtMs INTEGER")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "tv_for_nas.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
