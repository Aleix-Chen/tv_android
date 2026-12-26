package com.aleix.tvfornas.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.room.Dao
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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aleix.tvfornas.data.nas.NasServerConfig
import com.aleix.tvfornas.data.settings.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Immutable
@Serializable
data class CastMemberInfo(
    val name: String,
    val role: String = "",
    val avatarUrl: String? = null
)

@Immutable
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

@Immutable
@Entity(
    tableName = "media_items",
    indices = [
        Index(value = ["uri"], unique = true),
        Index(value = ["seriesKey"])
    ]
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
    val addedAtMs: Long = System.currentTimeMillis(),
    // v2 Infuse + Douban metadata columns
    val doubanId: String? = null,
    val doubanRating: Double = 0.0,
    val doubanVotes: Int = 0,
    val castJson: String = "",
    val collectionName: String? = null,
    val seriesKey: String = "",
    val episodeTitle: String? = null,
    val episodeOverview: String? = null,
    val episodeStillUrl: String? = null
) {
    val badges: List<String>
        get() = badgesCsv.split('|').map { it.trim() }.filter { it.isNotEmpty() }

    val genres: List<String>
        get() = genresCsv.split('|').map { it.trim() }.filter { it.isNotEmpty() }

    val castMembers: List<CastMemberInfo>
        get() = if (castJson.isBlank()) {
            emptyList()
        } else {
            runCatching { CAST_JSON.decodeFromString<List<CastMemberInfo>>(castJson) }
                .getOrDefault(emptyList())
        }

    val effectiveRating: Double
        get() = if (doubanRating > 0.0) doubanRating else rating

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

    val effectiveSeriesKey: String
        get() = seriesKey.ifBlank {
            when {
                !isTvShow -> ""
                !doubanId.isNullOrBlank() -> "db_$doubanId"
                tmdbId != null && tmdbId > 0 -> "tmdb_$tmdbId"
                else -> "title_${title.trim().lowercase()}"
            }
        }

    /**
     * Infuse-style display title respecting user toggles for Full Filename & File Extension.
     */
    fun displayTitle(settings: AppSettings): String {
        val rawNameNoExt = fileName.lastIndexOf('.').let { idx ->
            if (idx > 0) fileName.substring(0, idx) else fileName
        }
        val extSuffix = if (settings.showFileExtension) {
            fileName.lastIndexOf('.').let { idx ->
                if (idx > 0) fileName.substring(idx) else ""
            }
        } else {
            ""
        }
        return if (settings.useFullFileName) {
            rawNameNoExt + extSuffix
        } else {
            title + extSuffix
        }
    }

    companion object {
        private val CAST_JSON = Json { ignoreUnknownKeys = true }

        fun encodeCast(list: List<CastMemberInfo>): String {
            return if (list.isEmpty()) "" else runCatching { CAST_JSON.encodeToString(list) }.getOrDefault("")
        }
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

    @Query("SELECT * FROM media_items")
    suspend fun getAll(): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE lastPositionMs > 5000 AND isWatched = 0 ORDER BY lastPlayedAtMs DESC LIMIT 30")
    fun observeContinueWatching(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<MediaItemEntity?>

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE uri = :uri LIMIT 1")
    suspend fun getByUri(uri: String): MediaItemEntity?

    @Query(
        """
        SELECT * FROM media_items
        WHERE isTvShow = 1 AND (
            (:seriesKey != '' AND seriesKey = :seriesKey)
            OR title = :fallbackTitle
        )
        ORDER BY COALESCE(season, 1) ASC, COALESCE(episode, 1) ASC, fileName ASC
        """
    )
    fun observeSeriesEpisodes(seriesKey: String, fallbackTitle: String): Flow<List<MediaItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: MediaItemEntity): Long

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

    @Query("UPDATE media_items SET isWatched = :watched, lastPositionMs = CASE WHEN :watched THEN 0 ELSE lastPositionMs END, lastPlayedAtMs = CASE WHEN :watched THEN :nowMs ELSE lastPlayedAtMs END WHERE id = :id")
    suspend fun setWatched(id: Long, watched: Boolean, nowMs: Long = System.currentTimeMillis())

    @Query("UPDATE media_items SET lastPositionMs = 0, lastPlayedAtMs = 0")
    suspend fun clearContinueWatchingHistory()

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
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN doubanId TEXT")
                db.execSQL("ALTER TABLE media_items ADD COLUMN doubanRating REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE media_items ADD COLUMN doubanVotes INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_items ADD COLUMN castJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_items ADD COLUMN collectionName TEXT")
                db.execSQL("ALTER TABLE media_items ADD COLUMN seriesKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_items ADD COLUMN episodeTitle TEXT")
                db.execSQL("ALTER TABLE media_items ADD COLUMN episodeOverview TEXT")
                db.execSQL("ALTER TABLE media_items ADD COLUMN episodeStillUrl TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_items_seriesKey ON media_items(seriesKey)")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "tv_for_nas.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
