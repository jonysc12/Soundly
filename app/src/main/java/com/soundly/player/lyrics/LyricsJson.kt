package com.soundly.player.lyrics

import org.json.JSONArray
import org.json.JSONObject

/**
 * Ayudas JSON compartidas por los proveedores.
 *
 * BitChord los parseaba con `kotlinx.serialization`, que Soundly no tiene; aquí
 * se usan los mismos `JSONObject`/`JSONArray` que el resto de Soundly, con
 * envoltorios pequeños para no repetir la lógica de coerción en cada proveedor.
 */

/** Un objeto/array JSON del texto, o null si no empieza como uno o está malformado. */
internal fun parseJsonOrNull(text: String): Any? {
    val trimmed = text.trim()
    return when {
        trimmed.startsWith("{") -> runCatching { JSONObject(trimmed) }.getOrNull()
        trimmed.startsWith("[") -> runCatching { JSONArray(trimmed) }.getOrNull()
        else -> null
    }
}

/** El texto de [key], o null si falta o no es una cadena no vacía. */
internal fun JSONObject.stringOrNull(key: String): String? =
    if (has(key) && opt(key) is String) optString(key).takeIf { it.isNotBlank() } else null

/** El número de [key] como Long, o null. */
internal fun JSONObject.longOrNull(key: String): Long? = when (val value = opt(key)) {
    is Number -> value.toLong()
    is String -> value.toLongOrNull()
    else -> null
}

/** El número de [key] como Double, o null. */
internal fun JSONObject.doubleOrNull(key: String): Double? = when (val value = opt(key)) {
    is Number -> value.toDouble()
    is String -> value.toDoubleOrNull()
    else -> null
}

/** El booleano de [key], o null. */
internal fun JSONObject.booleanOrNull(key: String): Boolean? =
    (opt(key) as? Boolean)

/** El primer texto no vacío entre [keys], o null. */
internal fun JSONObject.firstString(keys: List<String>): String? =
    keys.firstNotNullOfOrNull { stringOrNull(it) }

/** El primer número entre [keys], o null. */
internal fun JSONObject.firstLong(keys: List<String>): Long? =
    keys.firstNotNullOfOrNull { longOrNull(it) }

/** Los objetos dentro del array, descartando lo que no lo sea. */
internal fun JSONArray.objects(): List<JSONObject> =
    (0 until length()).mapNotNull { optJSONObject(it) }
