package com.soundly.ui.screens.settings.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.data.repository.PlayerType
import com.soundly.ui.screens.settings.SettingsLayout
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import com.soundly.ui.theme.SoundlyTheme

@Composable
fun MiniPlayerAnimationsPage(
    onBack: () -> Unit,
    onAnimationsClick: () -> Unit = {},
    onStyleClick: () -> Unit = {},
    viewModel: AnimationsViewModel = hiltViewModel()
) {
    val playerType by viewModel.playerType.collectAsStateWithLifecycle()
    val openPlayerOnSongClick by viewModel.openPlayerOnSongClick.collectAsStateWithLifecycle()
    val animatedArtwork by viewModel.playerAnimatedArtwork.collectAsStateWithLifecycle(initialValue = true)
    val videoAllowed by viewModel.playerVideoAllowed.collectAsStateWithLifecycle(initialValue = true)

    SettingsLayout(
        title = "",
        onBack = onBack
    ) {
        // Hero Section
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 32.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.05f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Animation,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.player_settings_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Personaliza el comportamiento, diseño y animaciones de tu minirreproductor",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Selector de tipo de reproductor
        PlayerTypeSelector(
            selectedOption = playerType,
            onOptionSelected = viewModel::setPlayerType,
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Customization Group
        PageGroupHeader(stringResource(R.string.player_section_customization))

        PageHeroCard(
            title = stringResource(R.string.player_animation_title),
            description = stringResource(R.string.player_animation_desc),
            icon = Icons.Rounded.Animation,
            onClick = onAnimationsClick
        )

        PageHeroCard(
            title = stringResource(R.string.player_style_title),
            description = stringResource(R.string.player_style_desc),
            icon = Icons.Rounded.Palette,
            onClick = onStyleClick
        )

        PageSwitchCard(
            title = stringResource(R.string.player_animated_artwork_title),
            description = stringResource(R.string.player_animated_artwork_desc),
            icon = Icons.Rounded.Animation,
            checked = animatedArtwork,
            onCheckedChange = viewModel::setPlayerAnimatedArtwork,
        )

        PageSwitchCard(
            title = stringResource(R.string.player_video_allowed_title),
            description = stringResource(R.string.player_video_allowed_desc),
            icon = Icons.Rounded.Movie,
            checked = videoAllowed,
            onCheckedChange = viewModel::setPlayerVideoAllowed,
        )

        PageSwitchCard(
            title = "Pantalla completa al reproducir",
            description = "Abrir el reproductor en pantalla completa al tocar una canción",
            icon = Icons.Rounded.MusicNote,
            checked = openPlayerOnSongClick,
            onCheckedChange = { viewModel.setOpenPlayerOnSongClick(it) }
        )

        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun PlayerTypeSelector(
    selectedOption: PlayerType,
    onOptionSelected: (PlayerType) -> Unit
) {
    val styles = listOf(PlayerType.CLASSIC, PlayerType.MODERN, PlayerType.VINYL)
    val options = persistentListOf(
        stringResource(R.string.player_style_classic),
        stringResource(R.string.player_style_modern),
        stringResource(R.string.player_style_vinyl),
    )
    MochiSegmentedControl(
        selectedIndex = styles.indexOf(selectedOption),
        onSelect = { index -> onOptionSelected(styles[index]) },
        items = options,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    )
}

@Composable
private fun PageGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp)
    )
}

@Composable
private fun PageHeroCard(
    title: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .mochiPressDeform(scale = 0.97f),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        }
    }
}

@Composable
private fun PageSwitchCard(
    title: String,
    description: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)

    Surface(
        onClick = { onCheckedChange(!checked) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .mochiPressDeform(scale = 0.98f),
        shape = RoundedCornerShape(24.dp),
        color = backgroundColor
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .mochiBounce(checked),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            MochiSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun MiniPlayerAnimationsPagePreview() {
    SoundlyTheme {
        MiniPlayerAnimationsPage(onBack = {})
    }
}
