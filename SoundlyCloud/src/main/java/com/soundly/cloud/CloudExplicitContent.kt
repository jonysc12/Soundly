package com.soundly.cloud

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal fun JSONObject.hasExplicitBadge(): Boolean =
    hasExplicitMarker(opt("badges")) ||
        hasExplicitMarker(opt("subtitleBadges")) ||
        hasExplicitMarker(opt("inlineBadges"))

private fun hasExplicitMarker(value: Any?): Boolean = when (value) {
    is JSONObject -> value.keys().asSequence().any { hasExplicitMarker(value.opt(it)) }
    is JSONArray -> (0 until value.length()).any { hasExplicitMarker(value.opt(it)) }
    "MUSIC_EXPLICIT_BADGE", "BADGE_STYLE_TYPE_EXPLICIT" -> true
    else -> false
}

private val musicResultRenderers = listOf(
    "musicResponsiveListItemRenderer",
    "musicTwoRowItemRenderer",
    "musicItemRenderer",
    "musicMultiRowItemRenderer",
    "musicVerticalListItemRenderer",
)

internal fun filterMusicSearchResponse(
    body: String,
    allowExplicit: Boolean,
    onExplicitRow: (JSONObject) -> Unit,
): String {
    if ("MUSIC_EXPLICIT_BADGE" !in body && "BADGE_STYLE_TYPE_EXPLICIT" !in body) return body
    val result = try {
        JSONObject(body)
    } catch (_: JSONException) {
        return body
    }
    val removed = filterExplicitSearchRows(result, allowExplicit, onExplicitRow)
    return if (removed) result.toString() else body
}

private fun filterExplicitSearchRows(
    node: Any?,
    allowExplicit: Boolean,
    onExplicitRow: (JSONObject) -> Unit,
): Boolean {
    var removed = false
    when (node) {
        is JSONObject -> {
            for (key in node.keys()) {
                if (filterExplicitSearchRows(node.opt(key), allowExplicit, onExplicitRow)) removed = true
            }
        }
        is JSONArray -> {
            for (index in node.length() - 1 downTo 0) {
                val child = node.opt(index)
                val explicitRow = if (child is JSONObject) {
                    musicResultRenderers.firstNotNullOfOrNull { renderer ->
                        child.optJSONObject(renderer)?.takeIf { it.hasExplicitBadge() }
                    }
                } else null
                if (explicitRow != null) {
                    onExplicitRow(explicitRow)
                    if (!allowExplicit) {
                        node.remove(index)
                        removed = true
                    }
                } else if (filterExplicitSearchRows(child, allowExplicit, onExplicitRow)) {
                    removed = true
                }
            }
        }
    }
    return removed
}
