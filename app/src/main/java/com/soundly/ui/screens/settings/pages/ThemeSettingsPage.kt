package com.soundly.ui.screens.settings.pages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.data.repository.FontMode
import com.soundly.data.repository.ThemeMode
import com.soundly.ui.screens.settings.SettingsLayout
import com.soundly.ui.theme.LocalIsDarkTheme
import com.soundly.ui.theme.LocalMochiThemeRevealState
import com.soundly.ui.theme.SOUNDLY_MONOCHROME_SEED
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiSelectFrame
import ui.feice.mochi.basic.MochiSelectionCheck
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.effect.content.MochiBlurCrossfade
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.content.revealIfShadeChanges
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.picker.MochiSeedPalette
import ui.feice.mochi.picker.MochiSeedPaletteDefaults
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.PaletteStyle
import ui.feice.mochi.utils.rememberMochiHaptics
import kotlinx.collections.immutable.toImmutableList

@Composable
fun ThemeSettingsPage(
    onBack: () -> Unit,
    onFontClick: () -> Unit,
    viewModel: InterfaceViewModel = hiltViewModel()
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val dynamicColorsEnabled by viewModel.dynamicColorsEnabled.collectAsStateWithLifecycle()
    val m3SeedColor by viewModel.m3SeedColor.collectAsStateWithLifecycle()
    val vividColors by viewModel.vividColors.collectAsStateWithLifecycle()
    val fontMode by viewModel.fontMode.collectAsStateWithLifecycle()

    ThemeSettingsContent(
        themeMode = themeMode,
        dynamicColorsEnabled = dynamicColorsEnabled,
        m3SeedColor = m3SeedColor,
        vividColors = vividColors,
        fontMode = fontMode,
        onBack = onBack,
        onFontClick = onFontClick,
        onSetThemeMode = { viewModel.setThemeMode(it) },
        onSetDynamicColorsEnabled = { viewModel.setDynamicColorsEnabled(it) },
        onSetM3SeedColor = { viewModel.setM3SeedColor(it) },
        onSetVividColors = { viewModel.setVividColors(it) }
    )
}

@Composable
fun ThemeSettingsContent(
    themeMode: ThemeMode,
    dynamicColorsEnabled: Boolean,
    m3SeedColor: Int,
    vividColors: Boolean,
    fontMode: FontMode,
    onBack: () -> Unit,
    onFontClick: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColorsEnabled: (Boolean) -> Unit,
    onSetM3SeedColor: (Int) -> Unit,
    onSetVividColors: (Boolean) -> Unit
) {
    val revealState = LocalMochiThemeRevealState.current
    val haptics = rememberMochiHaptics()
    val nowDark = LocalIsDarkTheme.current
    val systemDark = isSystemInDarkTheme()

    val themeOptions = remember {
        listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)
    }

    val fontDescription = when (fontMode) {
        FontMode.SOUNDLY -> stringResource(R.string.interface_font_soundly)
        FontMode.NUNITO -> stringResource(R.string.interface_font_nunito)
        FontMode.SYSTEM -> stringResource(R.string.interface_font_system)
        FontMode.CUSTOM -> stringResource(R.string.interface_font_custom)
    }

    val isMonochromeSelected = !dynamicColorsEnabled && m3SeedColor == SOUNDLY_MONOCHROME_SEED
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
    val cardShape = RoundedCornerShape(28.dp)

    // 11 semillas curadas + 1 selector personalizado arcoíris = 12 elementos (3 filas exactas de 4).
    val themeSeeds = remember {
        persistentListOf(
            MochiSeedPaletteDefaults.Seeds[0],
            MochiSeedPaletteDefaults.Seeds[1],
            MochiSeedPaletteDefaults.Seeds[2],
            MochiSeedPaletteDefaults.Seeds[3],
            MochiSeedPaletteDefaults.Seeds[4],
            MochiSeedPaletteDefaults.Seeds[5],
            MochiSeedPaletteDefaults.Seeds[6],
            MochiSeedPaletteDefaults.Seeds[7],
            MochiSeedPaletteDefaults.Seeds[8],
            MochiSeedPaletteDefaults.Seeds[9],
            Color(0xFFC94A5A),
        )
    }
    var isPaletteExpanded by rememberSaveable { mutableStateOf(false) }
    val selectedSeedColor = remember(m3SeedColor) {
        if (m3SeedColor == SOUNDLY_MONOCHROME_SEED) null else Color(m3SeedColor)
    }
    val hasSelectedColorInExtraRows = selectedSeedColor != null && selectedSeedColor !in themeSeeds.take(3)
    val arrowRotation by animateFloatAsState(
        targetValue = if (isPaletteExpanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "paletteExpandArrow",
    )

    SettingsLayout(
        title = stringResource(R.string.interface_theme_title),
        onBack = onBack
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 1. Selector limpio de Modo de Tema con mini-pantallitas Mochi
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = cardShape,
                color = cardColor
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 22.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    themeOptions.forEach { mode ->
                        val selected = mode == themeMode
                        val label = when (mode) {
                            ThemeMode.SYSTEM -> stringResource(R.string.interface_theme_system)
                            ThemeMode.LIGHT -> stringResource(R.string.interface_theme_light)
                            ThemeMode.DARK -> stringResource(R.string.interface_theme_dark)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            MochiSelectFrame(
                                selected = selected,
                                cornerRadius = 20.dp,
                                modifier = Modifier
                                    .width(86.dp)
                                    .aspectRatio(0.56f),
                                onClick = {
                                    if (!selected) {
                                        haptics.tick()
                                        val nextDark = when (mode) {
                                            ThemeMode.LIGHT -> false
                                            ThemeMode.DARK -> true
                                            ThemeMode.SYSTEM -> systemDark
                                        }
                                        if (revealState != null) {
                                            revealState.revealIfShadeChanges(nowDark, nextDark) {
                                                onSetThemeMode(mode)
                                            }
                                        } else {
                                            onSetThemeMode(mode)
                                        }
                                    }
                                }
                            ) {
                                ThemeShadeThumb(
                                    mode = mode,
                                    accent = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Spacer(Modifier.height(6.dp))
                            MochiSelectionCheck(selected)
                        }
                    }
                }
            }

            // 2. Tarjeta unificada de Color (M3 del sistema vs M3 definido + Colores vivos)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = cardShape,
                color = cardColor
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ThemeToggleRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = stringResource(R.string.interface_dynamic_colors_title),
                        subtitle = stringResource(R.string.interface_dynamic_colors_desc),
                        checked = dynamicColorsEnabled,
                        onCheckedChange = onSetDynamicColorsEnabled
                    )

                    AnimatedVisibility(
                        visible = !dynamicColorsEnabled,
                        enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                        exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                        ) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
                            )
                            Spacer(Modifier.height(14.dp))

                            // Opción Monocromático (Blanco y negro por defecto)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(
                                        if (isMonochromeSelected) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                                        } else {
                                            Color.Transparent
                                        }
                                    )
                                    .clickable {
                                        haptics.tick()
                                        onSetM3SeedColor(SOUNDLY_MONOCHROME_SEED)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                MonochromeSwatch(selected = isMonochromeSelected)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.theme_monochrome_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (isMonochromeSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(R.string.theme_monochrome_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                MochiSelectionCheck(isMonochromeSelected)
                            }

                            Spacer(Modifier.height(14.dp))

                            // Paleta de colores M3 en modo Tonal fijo: 1 fila colapsada o cuadrícula completa expandida
                            val visibleSeeds = remember(isPaletteExpanded, themeSeeds) {
                                if (isPaletteExpanded) themeSeeds else themeSeeds.take(3).toImmutableList()
                            }
                            MochiSeedPalette(
                                selected = selectedSeedColor,
                                onSelect = { seed ->
                                    onSetM3SeedColor(seed.toArgb())
                                },
                                seeds = visibleSeeds,
                                style = PaletteStyle.TonalSpot,
                            )

                            Spacer(Modifier.height(12.dp))

                            // Botón compacto con flecha animada para expandir o contraer más opciones de color
                            Surface(
                                onClick = {
                                    haptics.tick()
                                    isPaletteExpanded = !isPaletteExpanded
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .mochiPressDeform(scale = 0.98f),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    if (!isPaletteExpanded && hasSelectedColorInExtraRows) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(selectedSeedColor),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text(
                                        text = stringResource(
                                            if (isPaletteExpanded) R.string.theme_color_picker_show_less
                                            else R.string.theme_color_picker_show_more,
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .graphicsLayer { rotationZ = arrowRotation },
                                    )
                                }
                            }

                            Spacer(Modifier.height(16.dp))
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
                    )

                    ThemeToggleRow(
                        icon = Icons.Rounded.ColorLens,
                        title = stringResource(R.string.interface_vivid_colors_title),
                        subtitle = stringResource(R.string.interface_vivid_colors_desc),
                        checked = vividColors,
                        onCheckedChange = onSetVividColors
                    )
                }
            }

            // 3. Tarjeta limpia de Fuente (usa MaterialTheme.typography para reflejar la fuente activa)
            Surface(
                onClick = {
                    haptics.tick()
                    onFontClick()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .mochiPressDeform(scale = 0.97f),
                shape = cardShape,
                color = cardColor
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                            .mochiBounce(fontMode),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TextFields,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.interface_section_font),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        MochiBlurCrossfade(targetState = fontDescription) { desc ->
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(
                    if (checked) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                )
                .mochiBounce(checked),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(22.dp)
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
                text = subtitle,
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

@Composable
private fun MonochromeSwatch(selected: Boolean) {
    val ringColor = MochiTheme.colorScheme.primary
    val borderColor = MochiTheme.colorScheme.outlineVariant
    Spacer(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .drawWithCache {
                val radius = size.minDimension / 2f
                val innerRadius = if (selected) radius - 4.dp.toPx() else radius - 1.dp.toPx()
                val ringWidth = 2.5.dp.toPx()
                val borderWidth = 1.dp.toPx()
                val ringRadius = radius - 1.5.dp.toPx()
                val borderRadius = radius - 0.5.dp.toPx()
                val darkHalf = Path().apply {
                    moveTo(size.width, 0f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                onDrawBehind {
                    drawCircle(color = Color.White, radius = innerRadius)
                    clipPath(darkHalf) {
                        drawCircle(color = Color(0xFF0A0A0A), radius = innerRadius)
                    }
                    if (selected) {
                        drawCircle(
                            color = ringColor,
                            radius = ringRadius,
                            style = Stroke(width = ringWidth)
                        )
                    } else {
                        drawCircle(
                            color = borderColor,
                            radius = borderRadius,
                            style = Stroke(width = borderWidth)
                        )
                    }
                }
            }
    )
}

/** Mini pantallita mostrando el tema (Claro, Oscuro o Seguir al sistema dividido en diagonal) */
@Composable
private fun ThemeShadeThumb(mode: ThemeMode, accent: Color) {
    Spacer(
        Modifier
            .fillMaxSize()
            .drawWithCache {
                val pad = size.width * 0.12f
                val w = size.width - pad * 2f
                val r = CornerRadius(size.width * 0.08f)
                val pillRadius = CornerRadius(size.height)
                val cut = if (mode == ThemeMode.SYSTEM) {
                    Path().apply {
                        moveTo(size.width, 0f)
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    }
                } else {
                    null
                }
                onDrawBehind {
                    fun screen(dark: Boolean) {
                        val bg = if (dark) Color(0xFF111111) else Color(0xFFF2F2F7)
                        val card = if (dark) Color(0xFF2A2A2C) else Color.White
                        val bar = if (dark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.12f)
                        drawRect(bg)
                        drawRoundRect(bar, Offset(pad, size.height * 0.1f), Size(w * 0.55f, size.height * 0.035f), r)
                        drawRoundRect(card, Offset(pad, size.height * 0.2f), Size(w, size.height * 0.28f), r)
                        for (k in 0 until 3) {
                            val y = size.height * (0.24f + k * 0.08f)
                            drawCircle(
                                if (k == 0) accent else bar,
                                size.width * 0.045f,
                                Offset(pad + w * 0.14f, y + size.height * 0.015f)
                            )
                            drawRoundRect(bar, Offset(pad + w * 0.28f, y), Size(w * 0.5f, size.height * 0.03f), r)
                        }
                        drawRoundRect(card, Offset(pad, size.height * 0.53f), Size(w, size.height * 0.16f), r)
                        drawRoundRect(accent, Offset(pad, size.height * 0.82f), Size(w, size.height * 0.08f), pillRadius)
                    }
                    when (mode) {
                        ThemeMode.LIGHT -> screen(false)
                        ThemeMode.DARK -> screen(true)
                        ThemeMode.SYSTEM -> {
                            screen(false)
                            if (cut != null) {
                                clipPath(cut) { screen(true) }
                            }
                        }
                    }
                }
            }
    )
}
