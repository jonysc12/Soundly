package com.soundly.home.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.soundly.ui.componentes.FloatingTabFilterRegistration
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.basic.MochiBarGroup
import ui.feice.mochi.basic.MochiBarGroupDropdownItem
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.theme.MochiTheme

/**
 * Hace que "atrás" cierre primero un menú de Mochi abierto.
 *
 * Mochi registra su propio handler al componer el botón, así que cualquier pantalla compuesta después
 * tendría prioridad y se cerraría ella. Este se registra al abrir el menú, y por tanto va el primero.
 */
@Composable
internal fun OpenMenuBackHandler(expanded: Boolean, onClose: () -> Unit) {
    if (expanded) BackHandler(onBack = onClose)
}

/** Filtro de la raíz de una pestaña; ocupa el lugar de `⋯`, y uno se transforma en el otro. */
@Composable
internal fun TabFilterMenu(
    filter: FloatingTabFilterRegistration,
    modifier: Modifier = Modifier,
    navId: String? = OPTIONS_NAV_ID,
) {
    var expanded by remember { mutableStateOf(false) }
    val items = remember(filter.options) { filter.options.map { MochiItem(label = it) }.toImmutableList() }
    val selected = filter.selectedIndex().coerceIn(0, (filter.options.size - 1).coerceAtLeast(0))
    val label = filter.options.getOrElse(selected) { "" }
    val style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold)
    // Los elementos de un grupo de Mochi tienen ancho fijo: se ajusta al texto.
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val textWidth = remember(label, style, density) {
        with(density) { measurer.measure(label, style, maxLines = 1).size.width.toDp() }
    }
    val width by animateDpAsState(textWidth + 30.dp, spring(dampingRatio = 0.85f, stiffness = 380f), label = "tabFilterWidth")
    OpenMenuBackHandler(expanded) { expanded = false }
    MochiBarGroup(modifier = modifier, navId = navId) {
        MochiBarGroupDropdownItem(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            items = items,
            onItemClick = { index ->
                expanded = false
                filter.onSelect(index)
            },
            selectedIndex = selected,
            navId = navId,
            contentKey = label,
            width = width,
        ) {
            Text(label, style = style, color = MochiTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
        }
    }
}
