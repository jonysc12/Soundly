package com.soundly.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.searchHistoryDataStore by preferencesDataStore(name = "search_history")

internal const val MAX_SEARCH_HISTORY = 20
private const val MAX_QUERY_LENGTH = 120
private val Whitespace = Regex("\\s+")

/** Búsquedas recientes del usuario, de la más nueva a la más antigua. Solo se guardan en el dispositivo. */
@Singleton
class SearchHistoryRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val queriesKey = stringPreferencesKey("queries")

    val history: Flow<List<String>> = context.searchHistoryDataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { decodeSearchHistory(it[queriesKey]) }
        .distinctUntilChanged()

    suspend fun record(query: String) = update { addToSearchHistory(it, query) }

    suspend fun remove(query: String) = update { current -> current.filterNot { it.equals(query, ignoreCase = true) } }

    suspend fun clear() = update { emptyList() }

    private suspend fun update(transform: (List<String>) -> List<String>) {
        try {
            context.searchHistoryDataStore.edit { preferences ->
                val updated = transform(decodeSearchHistory(preferences[queriesKey]))
                if (updated.isEmpty()) preferences.remove(queriesKey)
                else preferences[queriesKey] = updated.joinToString("\n")
            }
        } catch (_: IOException) {
            // Perder una entrada del historial no debe interrumpir la búsqueda.
        }
    }
}

internal fun decodeSearchHistory(stored: String?): List<String> =
    stored?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

/** Pone [query] la primera, sin repetirla aunque cambien mayúsculas o espacios. */
internal fun addToSearchHistory(current: List<String>, query: String): List<String> {
    val clean = query.trim().replace(Whitespace, " ").take(MAX_QUERY_LENGTH)
    if (clean.isEmpty()) return current
    return (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) }).take(MAX_SEARCH_HISTORY)
}

/** Entradas que contienen lo que se está escribiendo; las que empiezan igual van delante. */
internal fun matchingSearchHistory(history: List<String>, query: String, limit: Int): List<String> {
    val clean = query.trim()
    if (clean.isEmpty()) return emptyList()
    return history
        .filter { it.contains(clean, ignoreCase = true) && !it.equals(clean, ignoreCase = true) }
        .sortedByDescending { it.startsWith(clean, ignoreCase = true) }
        .take(limit)
}
