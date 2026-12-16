package com.soundly.ui.componentes

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.viewmodel.HomeUiState

enum class HeaderMode {
    HOME,
    LIBRARY,
    BIBLIOTECA,
    SEARCH,
    SETTINGS,
}

@Composable
fun SoundlyUserHeader(
    mode: HeaderMode,
    modifier: Modifier = Modifier,
    useStatusBarsPadding: Boolean = true,
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
    showIcon: Boolean = true,
    onSettingsClick: () -> Unit = {},
    onBackClick: (() -> Unit)? = null,
    iconOverride: androidx.compose.ui.graphics.vector.ImageVector? = null,
    titleStyle: TextStyle = MaterialTheme.typography.headlineMedium,
) {
    SoundlyUserHeaderContent(
        uiState = null,
        mode = mode,
        modifier = modifier,
        useStatusBarsPadding = useStatusBarsPadding,
        horizontalPadding = horizontalPadding,
        showIcon = showIcon,
        onSettingsClick = onSettingsClick,
        onBackClick = onBackClick,
        iconOverride = iconOverride,
        titleStyle = titleStyle,
    )
}

@Composable
fun SoundlyUserHeaderContent(
    uiState: HomeUiState? = null,
    mode: HeaderMode,
    modifier: Modifier = Modifier,
    useStatusBarsPadding: Boolean = true,
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
    showIcon: Boolean = true,
    onSettingsClick: () -> Unit = {},
    onBackClick: (() -> Unit)? = null,
    iconOverride: androidx.compose.ui.graphics.vector.ImageVector? = null,
    titleStyle: TextStyle = MaterialTheme.typography.headlineMedium,
) {
    val titleText = when (mode) {
        HeaderMode.HOME -> "Escucha Ahora"
        HeaderMode.LIBRARY -> stringResource(R.string.nav_music)
        HeaderMode.BIBLIOTECA -> stringResource(R.string.nav_library)
        HeaderMode.SEARCH -> stringResource(R.string.search_title)
        HeaderMode.SETTINGS -> stringResource(R.string.edit)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (useStatusBarsPadding) Modifier.statusBarsPadding() else Modifier)
            .padding(top = 12.dp, bottom = 12.dp)
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val haptic = LocalHapticFeedback.current

        if (onBackClick != null) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier.padding(end = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.button_back),
                    tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp),
        ) {
            Text(
                text = titleText,
                style = titleStyle.copy(
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val resolvedIcon = iconOverride ?: if (mode == HeaderMode.SETTINGS) Icons.Rounded.Edit else null
        if (showIcon && resolvedIcon != null) {
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSettingsClick()
                }
            ) {
                Icon(
                    imageVector = resolvedIcon,
                    contentDescription = stringResource(R.string.edit),
                    tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                    modifier = Modifier.width(24.dp).height(24.dp),
                )
            }
        }
    }
}
