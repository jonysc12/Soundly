package com.soundly.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "songs",
    indices = [
        Index(value = ["albumId"]),
        Index(value = ["artistId"]),
        Index(value = ["titleNormalized", "id"]),
        Index(value = ["dateAdded", "titleNormalized"])
    ]
)
data class SongEntity(
    @PrimaryKey val id: Long,
    val title: String,
    val titleNormalized: String,
    val artist: String,
    val artistId: Long,
    val album: String,
    val albumId: Long,
    val dateAdded: Long,
    val duration: Long,
    val path: String
)