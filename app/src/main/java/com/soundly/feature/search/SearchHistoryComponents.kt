package com.soundly.feature.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundly.R
import com.soundly.ui.componentes.soundlyAnimateItem

private val HistoryChipShape = RoundedCornerShape(50)
private val HistoryRowShape = RoundedCornerShape(16.dp)
private val SearchEdgePadding = 20.dp
private const val STRIP_LIMIT = 10

/**
 * Búsquedas recientes con el campo vacío. En reposo ocupa una sola fila de chips para no empujar las
 * recomendaciones; con el teclado abierto pasa a lista completa, donde se puede borrar cada una.
 */
internal fun LazyListScope.searchHistorySection(
    history: List<String>,
    expanded: Boolean,
    onQueryClick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
) {
    if (history.isEmpty()) return

    item(key = "history_header", contentType = "history_header") {
        HistoryHeader(onClear = onClear, modifier = soundlyAnimateItem())
    }
    if (expanded) {
        items(items = history, key = { "history_$it" }, contentType = { "history_row" }) { query ->
            SearchHistoryRow(
                query = query,
                onClick = { onQueryClick(query) },
                onRemove = { onRemove(query) },
                modifier = soundlyAnimateItem(),
            )
        }
    } else {
        item(key = "history_strip", contentType = "history_strip") {
            LazyRow(
                modifier = soundlyAnimateItem().bleedHorizontally(SearchEdgePadding),
                contentPadding = PaddingValues(horizontal = SearchEdgePadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = history.take(STRIP_LIMIT), key = { it }, contentType = { "history_chip" }) { query ->
                    HistoryChip(
                        query = query,
                        onClick = { onQueryClick(query) },
                        modifier = soundlyAnimateItem(),
                    )
                }
            }
        }
    }
}

/** Búsquedas anteriores que coinciden con lo que se está escribiendo, delante de las sugerencias. */
internal fun LazyListScope.historyMatchesSection(matches: List<String>, onQueryClick: (String) -> Unit) {
    items(items = matches, key = { "history_match_$it" }, contentType = { "history_match" }) { query ->
        SearchHistoryRow(query = query, onClick = { onQueryClick(query) }, modifier = soundlyAnimateItem())
    }
}

@Composable
private fun HistoryHeader(onClear: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.search_history_title),
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.2.sp,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
        )
        TextButton(onClick = onClear) {
            Text(
                text = stringResource(R.string.search_history_clear),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun HistoryChip(query: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.height(40.dp),
        shape = HistoryChipShape,
        color = scheme.onSurface.copy(alpha = 0.06f),
        contentColor = scheme.onSurface,
        border = BorderStroke(1.dp, scheme.onSurface.copy(alpha = 0.07f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = query,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 190.dp),
            )
        }
    }
}

/** Fila del historial. Sin [onRemove] sirve como sugerencia mientras se escribe. */
@Composable
internal fun SearchHistoryRow(
    query: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(HistoryRowShape)
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = if (onRemove == null) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.History,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
            Text(
                text = query,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.search_history_remove, query),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** Deja que una fila horizontal llegue al borde de la pantalla dentro de una lista con márgenes. */
private fun Modifier.bleedHorizontally(edge: Dp): Modifier = layout { measurable, constraints ->
    val extra = edge.roundToPx() * 2
    val placeable = measurable.measure(
        constraints.copy(
            minWidth = constraints.maxWidth + extra,
            maxWidth = constraints.maxWidth + extra,
        )
    )
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}
