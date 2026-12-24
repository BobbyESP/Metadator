/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.database

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert

/**
 * A backup of a file's tags, taken before Metadator wrote it. The pictures are files next to the
 * database ([TagBackupFiles]); a row only names them, so the database stays small.
 */
@Entity(tableName = "tag_backups", indices = [Index("uri"), Index("created_at")])
data class TagBackupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    /** The property map as JSON: `{"TITLE": ["…"], …}`. */
    @ColumnInfo(name = "tags_json") val tagsJson: String,
    /** The pictures' descriptions as JSON; their bytes are files. */
    @ColumnInfo(name = "pictures_json") val picturesJson: String,
)

data class TagBackupPictures(
    val id: Long,
    @ColumnInfo(name = "pictures_json") val picturesJson: String,
)

@Dao
interface TagBackupDao {
    @Insert suspend fun insert(backup: TagBackupEntity): Long

    @Query("SELECT * FROM tag_backups WHERE id = :id") suspend fun get(id: Long): TagBackupEntity?

    @Query("SELECT * FROM tag_backups WHERE uri = :uri ORDER BY created_at DESC, id DESC")
    suspend fun forUri(uri: String): List<TagBackupEntity>

    @Query("DELETE FROM tag_backups WHERE id IN (:ids)") suspend fun delete(ids: List<Long>)

    @Query("UPDATE tag_backups SET pictures_json = :picturesJson WHERE id = :id")
    suspend fun setPictures(id: Long, picturesJson: String)

    @Query("SELECT id FROM tag_backups ORDER BY created_at DESC, id DESC")
    suspend fun idsNewestFirst(): List<Long>

    @Query("SELECT id, pictures_json FROM tag_backups")
    suspend fun allPictures(): List<TagBackupPictures>

    @Query("SELECT id, pictures_json FROM tag_backups WHERE id IN (:ids)")
    suspend fun picturesOf(ids: List<Long>): List<TagBackupPictures>

    @Query("DELETE FROM tag_backups") suspend fun clear()
}

/**
 * Cached file tags read directly from a song to fill in fields MediaStore omits. Each row is valid
 * only while the file matches [dateModified] and [sizeBytes].
 */
@Entity(tableName = "track_tags")
data class TrackTagsEntity(
    @PrimaryKey @ColumnInfo(name = "track_id") val trackId: Long,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    val artist: String?,
    val album: String?,
    @ColumnInfo(name = "album_artist") val albumArtist: String?,
    val year: Int?,
    @ColumnInfo(name = "track_number") val trackNumber: Int?,
    @ColumnInfo(name = "disc_number") val discNumber: Int?,
    val genre: String?,
)

@Dao
interface TrackTagsDao {
    @Query("SELECT * FROM track_tags WHERE track_id > :id ORDER BY track_id LIMIT :limit")
    suspend fun after(id: Long, limit: Int): List<TrackTagsEntity>

    @Upsert suspend fun upsert(rows: List<TrackTagsEntity>)

    @Query("DELETE FROM track_tags WHERE track_id IN (:ids)") suspend fun delete(ids: List<Long>)
}

@Database(
    entities = [TagBackupEntity::class, TrackTagsEntity::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class MetadatorDatabase : RoomDatabase() {
    abstract fun tagBackups(): TagBackupDao

    abstract fun trackTags(): TrackTagsDao

    companion object {
        fun build(context: Context): MetadatorDatabase =
            Room.databaseBuilder(context, MetadatorDatabase::class.java, "metadator.db").build()
    }
}
