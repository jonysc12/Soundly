package com.soundly.ui.componentes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.soundly.R
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.basic.MochiAlign
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonGroup
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDropdown
import ui.feice.mochi.basic.MochiDropdownDefaults
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.theme.LocalContentColor as MochiContentColor
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.utils.rememberMochiHaptics

data class ListOptionsLeadingAction(
    val icon: ImageVector,
    val contentDescription: String,
    val onClick: () -> Unit,
)

data class ListOptionsMenuItem(
    val id: String,
    val label: String,
)

sealed interface ListOptionsTrailingAction {
    data class Menu(
        val label: String,
        val options: List<ListOptionsMenuItem>,
        val selectedOptionId: String,
        val onOptionSelected: (String) -> Unit,
        val icon: ImageVector = Icons.Rounded.Menu,
        val contentDescription: String,
    ) : ListOptionsTrailingAction

    data class Toggle(
        val label: String,
        val icon: ImageVector,
        val onClick: () -> Unit,
        val contentDescription: String,
    ) : ListOptionsTrailingAction
}

@Composable
fun List_options(
    leadingActions: List<ListOptionsLeadingAction>,
    trailingAction: ListOptionsTrailingAction,
    modifier: Modifier = Modifier,
    onColor: Color = if (MochiTheme.colorScheme.isDark) Color.White else Color(0xFF0A0A0A),
    topPadding: Dp = 22.dp,
    horizontalPadding: Dp = 12.dp,
) {
    val haptics = rememberMochiHaptics()
    var showMenuPopup by remember { mutableStateOf(false) }

    val cs = MochiTheme.colorScheme
    // Controles neutros sin tinte de acento del tema (ni Material You)
    val neutralBg = if (cs.isDark) Color(0xFF0A0A0A) else Color.White
    val tonalContainer = remember(cs.isDark, onColor, neutralBg) {
        onColor.copy(alpha = if (cs.isDark) 0.14f else 0.075f).compositeOver(neutralBg)
    }
    val tonalContent = onColor
    val buttonColors = MochiButtonDefaults.colors(MochiButtonStyle.Tonal).copy(
        container = tonalContainer,
        content = tonalContent,
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = topPadding,
            ),
        horizontalArrangement = if (leadingActions.isEmpty()) {
            Arrangement.End
        } else {
            Arrangement.SpaceBetween
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingActions.isNotEmpty()) {
            MochiButtonGroup(spacing = 6.dp) {
                leadingActions.forEach { action ->
                    MochiButton(
                        onClick = {
                            haptics.tick()
                            action.onClick()
                        },
                        style = MochiButtonStyle.Tonal,
                        colors = buttonColors,
                        minHeight = 42.dp,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                    ) {
                        Icon(
                            imageVector = action.icon,
                            contentDescription = action.contentDescription,
                            tint = MochiContentColor.current,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        when (trailingAction) {
            is ListOptionsTrailingAction.Menu -> {
                val panelColor = if (cs.isDark) Color(0xFF222222) else Color.White
                val selectedColor = remember(cs.isDark, onColor, panelColor) {
                    onColor.copy(alpha = if (cs.isDark) 0.14f else 0.08f).compositeOver(panelColor)
                }
                val dropdownColors = MochiDropdownDefaults.dropdownColors(
                    buttonColor = panelColor.copy(alpha = 0f),
                    buttonContentColor = tonalContent,
                    panelColor = panelColor,
                    panelContentColor = tonalContent,
                    selectedColor = selectedColor,
                    selectedContentColor = tonalContent,
                    highlightColor = onColor.copy(alpha = if (cs.isDark) 0.10f else 0.06f),
                )
                val mochiItems = remember(trailingAction.options) {
                    trailingAction.options.map { MochiItem(label = it.label) }.toImmutableList()
                }
                val selectedIndex = remember(trailingAction.options, trailingAction.selectedOptionId) {
                    trailingAction.options.indexOfFirst { it.id == trailingAction.selectedOptionId }
                }

                MochiDropdown(
                    expanded = showMenuPopup,
                    onExpandedChange = { showMenuPopup = it },
                    items = mochiItems,
                    onItemClick = { index ->
                        haptics.tick()
                        trailingAction.options.getOrNull(index)?.let { trailingAction.onOptionSelected(it.id) }
                    },
                    selectedIndex = selectedIndex,
                    colors = dropdownColors,
                    behavior = MochiDropdownDefaults.behavior(align = MochiAlign.End),
                    buttonMinHeight = 42.dp,
                    buttonPadding = PaddingValues(start = 12.dp, end = 8.dp),
                ) {
                    Icon(
                        imageVector = trailingAction.icon,
                        contentDescription = trailingAction.contentDescription,
                        tint = MochiContentColor.current,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    MochiBlurText(
                        text = trailingAction.label,
                        style = MochiTheme.textStyles.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MochiContentColor.current,
                        maxLines = 1,
                    )
                }
            }

            is ListOptionsTrailingAction.Toggle -> {
                val transparentTrailingColors = MochiButtonDefaults.colors(MochiButtonStyle.Text).copy(
                    content = tonalContent,
                    pressedContainer = onColor.copy(alpha = if (cs.isDark) 0.12f else 0.06f),
                    glow = onColor.copy(alpha = if (cs.isDark) 0.18f else 0.12f),
                )
                MochiButton(
                    onClick = {
                        haptics.tick()
                        trailingAction.onClick()
                    },
                    style = MochiButtonStyle.Text,
                    colors = transparentTrailingColors,
                    minHeight = 42.dp,
                    contentPadding = PaddingValues(start = 12.dp, end = 8.dp),
                ) {
                    Icon(
                        imageVector = trailingAction.icon,
                        contentDescription = trailingAction.contentDescription,
                        tint = MochiContentColor.current,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    MochiBlurText(
                        text = trailingAction.label,
                        style = MochiTheme.textStyles.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MochiContentColor.current,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewListOptions() {
    List_options(
        leadingActions = listOf(
            ListOptionsLeadingAction(
                icon = Icons.Rounded.PlayArrow,
                contentDescription = stringResource(R.string.cd_play),
                onClick = {},
            ),
            ListOptionsLeadingAction(
                icon = Icons.Rounded.Shuffle,
                contentDescription = stringResource(R.string.cd_shuffle),
                onClick = {},
            ),
        ),
        trailingAction = ListOptionsTrailingAction.Menu(
            label = "A-Z",
            options = listOf(
                ListOptionsMenuItem("a_z", "A-Z"),
                ListOptionsMenuItem("z_a", "Z-A"),
            ),
            selectedOptionId = "a_z",
            onOptionSelected = {},
            contentDescription = stringResource(R.string.cd_open_options),
        ),
    )
}
