package com.soundly.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.effect.glass.rememberMochiBarBackdrop
import ui.feice.mochi.effect.mask.mochiScrollEdgeBlur
import ui.feice.mochi.effect.overscroll.MochiScrollDefaults
import ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll
import ui.feice.mochi.effect.overscroll.rememberMochiOverscrollEffect
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiCompactTitleScaffold
import ui.feice.mochi.navigation.MochiScrollEdgeDefaults
import ui.feice.mochi.navigation.MochiTitleBar
import ui.feice.mochi.navigation.MochiTitleBarDefaults
import ui.feice.mochi.theme.MochiMaterialsScope
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.utils.rememberMochiHaptics

/**
 * Resolves route keys to human-readable titles for MochiBackButton long-press history menus.
 */
internal val LocalSettingsRouteTitle = staticCompositionLocalOf<((String) -> String)?> { null }

/**
 * Layout base de las pantallas de ajustes e inicio, respaldado por los componentes de navegación
 * y materiales liquid glass de Mochi ([MochiCompactTitleScaffold], [MochiTitleBar], [MochiBackButton]
 * y [mochiScrollEdgeBlur]).
 */
@Composable
fun SettingsLayout(
    title: String,
    onBack: () -> Unit,
    scrollable: Boolean = true,
    showBackButton: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.background,
    hero: (@Composable () -> Unit)? = null,
    heroFadeDistance: Dp = 240.dp,
    headerBlurEnabled: Boolean = true,
    bottomContentPadding: Dp = 0.dp,
    scrollProgress: (() -> Float)? = null,
    backdropContent: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val haptics = rememberMochiHaptics()
    val routeTitle = LocalSettingsRouteTitle.current
    val currentMaterials = MochiTheme.materials
    val scopedMaterials = remember(currentMaterials, headerBlurEnabled) {
        if (headerBlurEnabled) currentMaterials else currentMaterials.copy(scrollEdge = null)
    }

    ProvideMochiOverscroll {
        MochiMaterialsScope(scopedMaterials) {
            if (scrollable && hero == null && backdropContent == null) {
                MochiCompactTitleScaffold(
                    title = title,
                    background = containerColor,
                    navigationIcon = if (showBackButton) {
                        {
                            MochiBackButton(
                                history = routeTitle,
                                onClick = {
                                    haptics.tick()
                                    onBack()
                                },
                            )
                        }
                    } else {
                        null
                    },
                    contentSpacing = 0.dp,
                ) {
                    content()
                    if (bottomContentPadding > 0.dp) {
                        Spacer(modifier = Modifier.height(bottomContentPadding))
                    }
                }
            } else {
                val scrollState = rememberScrollState()
                val overscroll = rememberMochiOverscrollEffect()
                val density = LocalDensity.current
                val fadePx = with(density) { heroFadeDistance.toPx() }
                val hasHero = hero != null
                val defaultScrollProgress = MochiScrollEdgeDefaults.progress(scrollState, extent = 8.dp)
                val titleProgress: () -> Float = remember(hasHero, scrollState, fadePx) {
                    {
                        if (!hasHero) 1f else (scrollState.value / fadePx).coerceIn(0f, 1f)
                    }
                }
                val zeroProgress = remember { { 0f } }
                val edgeProgress: () -> Float = remember(
                    scrollProgress,
                    hasHero,
                    scrollable,
                    titleProgress,
                    defaultScrollProgress,
                    zeroProgress,
                ) {
                    when {
                        scrollProgress != null -> scrollProgress
                        hasHero -> titleProgress
                        scrollable -> defaultScrollProgress
                        else -> zeroProgress
                    }
                }
                val barBottom = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + MochiTitleBarDefaults.Height
                val barBackdrop = rememberMochiBarBackdrop(background = containerColor)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(containerColor)
                ) {
                    val bodyContainerModifier = Modifier
                        .fillMaxSize()
                        .mochiBackdropSource(barBackdrop)
                        .mochiScrollEdgeBlur(barBottom, edgeProgress)

                    val columnModifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (scrollable) {
                                Modifier.verticalScroll(
                                    state = scrollState,
                                    overscrollEffect = overscroll,
                                    flingBehavior = MochiScrollDefaults.flingBehavior(),
                                )
                            } else {
                                Modifier
                            }
                        )
                        .then(if (hasHero) Modifier else Modifier.padding(horizontal = 16.dp))

                    CompositionLocalProvider(LocalMochiBackdrop provides (barBackdrop ?: LocalMochiBackdrop.current)) {
                        Box(modifier = bodyContainerModifier) {
                            backdropContent?.invoke(this)
                            Column(modifier = columnModifier) {
                                if (hero != null) {
                                    hero()
                                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                                        content()
                                    }
                                } else {
                                    Spacer(modifier = Modifier.statusBarsPadding())
                                    Spacer(modifier = Modifier.height(MochiTitleBarDefaults.Height + 12.dp))
                                    content()
                                    if (scrollable) {
                                        Spacer(modifier = Modifier.navigationBarsPadding())
                                        Spacer(modifier = Modifier.height(24.dp))
                                    }
                                }

                                if (bottomContentPadding > 0.dp) {
                                    Spacer(modifier = Modifier.height(bottomContentPadding))
                                }
                            }
                        }

                        MochiTitleBar(
                            title = title,
                            navigationIcon = if (showBackButton) {
                                {
                                    MochiBackButton(
                                        history = routeTitle,
                                        onClick = {
                                            haptics.tick()
                                            onBack()
                                        },
                                        colors = if (hasHero) {
                                            MochiButtonDefaults.barColors().copy(
                                                container = Color.Black.copy(alpha = 0.35f),
                                                content = Color.White,
                                            )
                                        } else {
                                            MochiButtonDefaults.barColors()
                                        },
                                    )
                                }
                            } else {
                                null
                            },
                            background = containerColor,
                            titleProgress = titleProgress,
                            backgroundProgress = edgeProgress,
                            backdrop = barBackdrop,
                        )
                    }
                }
            }
        }
    }
}
