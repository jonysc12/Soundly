package com.soundly.ui.screens.settings.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.shape.MochiCapsule

/** Columna estándar de una página de ajustes: un ritmo único entre grupos. */
@Composable
internal fun SettingsPageColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        content = content,
    )
}

/** Tarjeta libre con el mismo fondo y forma que los grupos de filas. */
@Composable
internal fun SettingsCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    MochiListCard(
        modifier = modifier,
        colors = MochiListDefaults.colors(container = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}

@Composable
internal fun SettingsRowIcon(
    icon: ImageVector,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    Icon(imageVector = icon, contentDescription = null, tint = tint)
}

/** Fila que abre otra pantalla u hoja. */
@Composable
internal fun SettingsLinkRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    subtitle: String? = null,
    value: String? = null,
) {
    MochiListRow(
        title = title,
        subtitle = subtitle,
        value = value,
        leading = { SettingsRowIcon(icon) },
        leadingStyle = MochiListLeadingStyle.Symbol,
        chevron = true,
        onClick = onClick,
    )
}

/** Fila con interruptor; toda la fila responde al toque. */
@Composable
internal fun SettingsSwitchRow(
    title: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    MochiListRow(
        title = title,
        subtitle = subtitle,
        leading = { SettingsRowIcon(icon) },
        leadingStyle = MochiListLeadingStyle.Symbol,
        enabled = enabled,
        onClick = { onCheckedChange(!checked) },
        trailing = {
            MochiSwitch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
        },
    )
}

@Composable
internal fun SettingsBadge(text: String) {
    Surface(shape = MochiCapsule, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
