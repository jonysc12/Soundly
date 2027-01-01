package com.soundly.data.repository

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.soundly.data.local.SoundlyDatabase
import com.soundly.data.spotify.LocalCloudPlaylistStore
import com.soundly.feature.biblioteca.bibliotecaUiDataStore
import com.soundly.feature.library.libraryUiDataStore
import com.soundly.ui.dynamicisland.dynamicIslandDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

private val OLD_BACKUP_KEYS = Regex("""\borem_(?=ai_|downloads\b)""")
private val OLD_BACKUP_ALBUM = Regex("""(?<=")Orem Cloud(?=\\?")""")

/** Los respaldos hechos cuando la app se llamaba Orem Music guardan ajustes e identificadores con ese nombre. */
internal fun modernizeBackupNames(json: String): String =
    json.replace(OLD_BACKUP_KEYS, "soundly_").replace(OLD_BACKUP_ALBUM, "Soundly Cloud")

/**
 * Exporta e importa los datos del usuario (ajustes, favoritos, playlists e historial) como JSON.
 *
 * Las sesiones de YouTube nunca salen del dispositivo: [EXCLUDED_KEYS] se aplica al exportar y
 * también al importar, para que un archivo manipulado no pueda inyectar una cuenta.
 * La importación solo añade: nunca borra ni sobrescribe la biblioteca existente.
 */
@Singleton
class UserDataBackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: SoundlyDatabase,
    private val playlistStore: LocalCloudPlaylistStore,
) {
    private val stores: Map<String, DataStore<Preferences>>
        get() = mapOf(
            "user_settings" to context.userDataStore,
            "audio_settings" to context.audioDataStore,
            "artist_subscriptions" to context.subscriptionsDataStore,
            "library_ui" to context.libraryUiDataStore,
            "biblioteca_ui" to context.bibliotecaUiDataStore,
            "dynamic_island" to context.dynamicIslandDataStore,
        )

    suspend fun export(target: Uri) = withContext(Dispatchers.IO) {
        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("createdAt", System.currentTimeMillis())
        val settings = JSONObject()
        for ((name, store) in stores) settings.put(name, encodePreferences(store.data.first()))
        root.put("settings", settings)

        val tables = JSONObject()
        val db = database.openHelper.readableDatabase
        TABLES.forEach { tables.put(it, readRows(db, "SELECT * FROM $it")) }
        // Solo identifica canciones locales para reencontrarlas en otro teléfono; sin rutas.
        tables.put(
            "songs",
            readRows(db, "SELECT id, title, artist, artistId, album, albumId, duration FROM songs"),
        )
        root.put("library", tables)
        root.put("onlinePlaylists", playlistStore.exportJson())

        val output = context.contentResolver.openOutputStream(target, "wt")
            ?: throw IOException("Cannot open backup target")
        output.use { it.write(root.toString().toByteArray(Charsets.UTF_8)) }
    }

    suspend fun import(source: Uri) = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(source)
            ?: throw IOException("Cannot open backup")
        val root = JSONObject(modernizeBackupNames(input.use(::readLimited).toString(Charsets.UTF_8)))
        require(root.optString("format") in ACCEPTED_FORMATS && root.optInt("version") in 1..VERSION) {
            "Not a compatible backup"
        }

        root.optJSONObject("library")?.let { library ->
            database.withTransaction { importLibrary(database.openHelper.writableDatabase, library) }
            database.invalidationTracker.refreshVersionsAsync()
        }
        root.optJSONArray("onlinePlaylists")?.let(playlistStore::importJson)
        root.optJSONObject("settings")?.let { settings ->
            for ((name, store) in stores) {
                settings.optJSONObject(name)?.let { applyPreferences(store, it) }
            }
        }
    }

    // ── Preferencias ────────────────────────────────────────────────────────

    private fun encodePreferences(preferences: Preferences): JSONObject {
        val result = JSONObject()
        preferences.asMap().forEach { (key, value) ->
            if (key.name in EXCLUDED_KEYS) return@forEach
            val (type, encoded) = when (value) {
                is Boolean -> "b" to value
                is Int -> "i" to value
                is Long -> "l" to value
                is Float -> "f" to value.toDouble()
                is Double -> "d" to value
                is String -> "s" to value
                is Set<*> -> "ss" to JSONArray(value.toList())
                else -> return@forEach
            }
            result.put(key.name, JSONObject().put("t", type).put("v", encoded))
        }
        return result
    }

    private suspend fun applyPreferences(store: DataStore<Preferences>, source: JSONObject) {
        store.edit { target ->
            val currentTypes = target.asMap().entries.associate { (key, value) -> key.name to typeOf(value) }
            source.keys().forEach { name ->
                val entry = source.optJSONObject(name) ?: return@forEach
                val type = entry.optString("t")
                if (name in EXCLUDED_KEYS || !entry.has("v")) return@forEach
                // Un tipo distinto al que espera la app provocaría un ClassCastException al leerlo.
                if (currentTypes[name]?.let { it != type } == true) return@forEach
                when (type) {
                    "b" -> target[booleanPreferencesKey(name)] = entry.getBoolean("v")
                    "i" -> target[intPreferencesKey(name)] = entry.getInt("v")
                    "l" -> target[longPreferencesKey(name)] = entry.getLong("v")
                    "f" -> target[floatPreferencesKey(name)] = entry.getDouble("v").toFloat()
                    "d" -> target[doublePreferencesKey(name)] = entry.getDouble("v")
                    "s" -> target[stringPreferencesKey(name)] = entry.getString("v")
                    "ss" -> {
                        val array = entry.getJSONArray("v")
                        target[stringSetPreferencesKey(name)] =
                            (0 until array.length()).mapTo(mutableSetOf()) { array.getString(it) }
                    }
                }
            }
        }
    }

    private fun typeOf(value: Any): String = when (value) {
        is Boolean -> "b"
        is Int -> "i"
        is Long -> "l"
        is Float -> "f"
        is Double -> "d"
        is String -> "s"
        else -> "ss"
    }

    // ── Biblioteca ──────────────────────────────────────────────────────────

    private fun readRows(db: SupportSQLiteDatabase, sql: String): JSONArray {
        val rows = JSONArray()
        db.query(sql).use { cursor ->
            while (cursor.moveToNext()) {
                val row = JSONObject()
                for (i in 0 until cursor.columnCount) {
                    val value: Any = when (cursor.getType(i)) {
                        Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(i)
                        Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(i)
                        Cursor.FIELD_TYPE_STRING -> cursor.getString(i)
                        else -> JSONObject.NULL
                    }
                    row.put(cursor.getColumnName(i), value)
                }
                rows.put(row)
            }
        }
        return rows
    }

    private fun importLibrary(db: SupportSQLiteDatabase, library: JSONObject) {
        val ids = LocalIdMapper(db, library)
        for (table in TABLES) {
            val columns = tableColumns(db, table)
            library.optJSONArray(table).objects().forEach { row ->
                val values = android.content.ContentValues()
                for (column in columns) {
                    if (!row.has(column)) continue
                    when (val value = row.get(column)) {
                        JSONObject.NULL -> values.putNull(column)
                        is Int -> values.put(column, value)
                        is Long -> values.put(column, value)
                        is Number -> values.put(column, value.toDouble())
                        is String -> values.put(column, value)
                    }
                }
                // Los ids de canciones, álbumes y artistas locales cambian de un teléfono a otro.
                if (table != "cloud_tracks" && !ids.remap(values)) return@forEach
                if (table in EVENT_TABLES) {
                    values.remove("id")
                    val exists = db.query(
                        "SELECT 1 FROM $table WHERE profileId = ? AND songId = ? AND timestamp = ? LIMIT 1",
                        arrayOf(values.get("profileId"), values.get("songId"), values.get("timestamp")),
                    ).use { it.moveToFirst() }
                    if (exists) return@forEach
                }
                db.insert(table, SQLiteDatabase.CONFLICT_IGNORE, values)
            }
        }
    }

    private fun tableColumns(db: SupportSQLiteDatabase, table: String): List<String> =
        db.query("PRAGMA table_info($table)").use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            buildList { while (cursor.moveToNext()) add(cursor.getString(nameIndex)) }
        }

    /** Traduce los ids de MediaStore de la copia a los de este teléfono; los de la nube no cambian. */
    private class LocalIdMapper(db: SupportSQLiteDatabase, library: JSONObject) {
        private val songs = HashMap<Long, Long?>()
        private val albums = HashMap<Long, Long?>()
        private val artists = HashMap<Long, Long?>()

        init {
            val hereSongs = HashMap<String, Long>()
            val hereAlbums = HashMap<String, Long>()
            val hereArtists = HashMap<String, Long>()
            db.query("SELECT id, title, artist, artistId, album, albumId, duration FROM songs").use { c ->
                while (c.moveToNext()) {
                    hereSongs[songKey(c.getString(1), c.getString(2), c.getLong(6))] = c.getLong(0)
                    hereArtists[c.getString(2)] = c.getLong(3)
                    hereAlbums["${c.getString(4)}\u0000${c.getString(2)}"] = c.getLong(5)
                }
            }
            val cloudIds = library.optJSONArray("cloud_tracks").objects().map { it.optLong("songId") }.toSet()
            library.optJSONArray("songs").objects().forEach { song ->
                val artist = song.optString("artist")
                val id = song.optLong("id")
                if (id !in cloudIds) {
                    songs[id] = hereSongs[songKey(song.optString("title"), artist, song.optLong("duration"))]
                }
                artists[song.optLong("artistId")] = hereArtists[artist]
                val album = hereAlbums["${song.optString("album")}\u0000$artist"]
                if (album != null || song.optLong("albumId") !in albums) albums[song.optLong("albumId")] = album
            }
        }

        private fun songKey(title: String, artist: String, durationMs: Long) =
            "$title\u0000$artist\u0000${durationMs / 1000}"

        /** `false` si la fila apunta a música local que no existe en este teléfono. */
        fun remap(values: android.content.ContentValues): Boolean =
            remap(values, "songId", songs) && remap(values, "albumId", albums) && remap(values, "artistId", artists)

        private fun remap(values: android.content.ContentValues, column: String, map: Map<Long, Long?>): Boolean {
            val old = values.getAsLong(column) ?: return true
            if (old !in map) return true
            values.put(column, map[old] ?: return false)
            return true
        }
    }

    private fun readLimited(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return output.toByteArray()
            if (output.size() + read > MAX_BACKUP_BYTES) throw IOException("Backup too large")
            output.write(buffer, 0, read)
        }
    }

    private companion object {
        const val FORMAT = "soundly-user-data"
        val ACCEPTED_FORMATS = setOf(FORMAT, "orem-music-user-data", "oren-music-user-data")
        const val VERSION = 1
        const val MAX_BACKUP_BYTES = 64 * 1024 * 1024

        // cloud_tracks va primero: el resto de tablas referencia sus canciones.
        val TABLES = listOf(
            "cloud_tracks",
            "favorite_songs",
            "favorite_albums",
            "favorite_artists",
            "playlists",
            "playlist_songs",
            "play_history",
            "play_events",
            "taste_signals",
        )
        val EVENT_TABLES = setOf("play_events", "taste_signals")

        val EXCLUDED_KEYS = setOf(
            // Sesiones y servicios privados.
            "youtube_cookies",
            "saved_youtube_accounts_v1",
            "active_cloud_account_id",
            "signature_api_enabled",
            "signature_api_url",
            // Estado propio de este teléfono: archivo de fuente, Bluetooth y exposición sonora.
            "font_mode",
            "bluetooth_autoplay_devices",
            "daily_exposure_minutes",
            "weekly_exposure_minutes",
            "last_exposure_reset_timestamp",
            "is_resting",
            "rest_end_time",
        )
    }
}

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)
