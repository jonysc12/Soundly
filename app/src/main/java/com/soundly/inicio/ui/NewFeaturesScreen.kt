package com.soundly.inicio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soundly.R
import com.soundly.inicio.viewmodel.NewFeaturesViewModel
import com.soundly.ui.screens.settings.LocalSettingsRouteTitle
import com.soundly.ui.theme.SoundlyTheme
import kotlinx.coroutines.launch
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiTitleBarDefaults
import ui.feice.mochi.utils.rememberMochiHaptics
import kotlin.math.abs

internal const val NEW_FEATURES_PAGE_COUNT = 7
internal val SoundlyShowcaseCardShape = RoundedCornerShape(28.dp)

@Composable
fun NewFeaturesScreen(
    onBack: () -> Unit,
    onStartClick: () -> Unit = {},
    viewModel: NewFeaturesViewModel = viewModel(),
) {
    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { NEW_FEATURES_PAGE_COUNT },
    )
    val scope = rememberCoroutineScope()
    val haptics = rememberMochiHaptics()
    val routeTitle = LocalSettingsRouteTitle.current
    val flowStep = LocalInicioFlowStep.current
    val currentPage = pagerState.currentPage
    val isLastPage = currentPage == NEW_FEATURES_PAGE_COUNT - 1
    val showBackButton = currentPage > 0 || flowStep == null || flowStep.canGoBack

    BackHandler(enabled = currentPage > 0) {
        scope.launch { pagerState.animateScrollToPage((currentPage - 1).coerceAtLeast(0)) }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ── Top bar aligned to exact MochiTitleBarDefaults geometry so InicioFlowProgressBar aligns seamlessly ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(MochiTitleBarDefaults.Height)
                    .offset(y = -MochiTitleBarDefaults.ContentLift)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.CenterStart) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showBackButton,
                        enter = fadeIn(tween(180)),
                        exit = fadeOut(tween(150)),
                    ) {
                        MochiBackButton(
                            history = routeTitle,
                            onClick = {
                                haptics.tick()
                                if (currentPage > 0) {
                                    scope.launch { pagerState.animateScrollToPage(currentPage - 1) }
                                } else {
                                    onBack()
                                }
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                androidx.compose.animation.AnimatedVisibility(
                    visible = !isLastPage,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(160)),
                ) {
                    Text(
                        text = stringResource(R.string.new_features_skip),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                haptics.tick()
                                onStartClick()
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }

            // ── Paginated Showcase (Real Soundly 2.0 Engines) ──
            HorizontalPager(
                state = pagerState,
                key = { page -> "new_feature_page_$page" },
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { page ->
                val isActive = pagerState.currentPage == page

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // Read pager offset inside graphicsLayer so swiping causes 0 recompositions.
                            val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                            val absOffset = abs(pageOffset).coerceIn(0f, 1f)
                            val s = 1f - absOffset * 0.035f
                            scaleX = s
                            scaleY = s
                            alpha = 1f - absOffset * 0.35f
                        },
                ) {
                    when (page) {
                        0 -> WelcomeLanguagesShowcasePage(isActive = isActive)
                        1 -> PlayerShowcasePage(isActive = isActive)
                        2 -> LyricsShowcasePage(isActive = isActive)
                        3 -> CloudShowcasePage(isActive = isActive)
                        4 -> AudioLabShowcasePage(isActive = isActive)
                        5 -> LiquidGlassDesignShowcasePage(isActive = isActive)
                        else -> MoreFeaturesShowcasePage()
                    }
                }
            }

            // ── Bottom Dock: Minimal Mochi dots + Unified Soundly Frosted Glass Circle CTA ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(top = 8.dp, bottom = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 4.dp),
                ) {
                    repeat(NEW_FEATURES_PAGE_COUNT) { index ->
                        val selected = index == currentPage
                        val dotWidth by animateDpAsState(
                            targetValue = if (selected) 22.dp else 7.dp,
                            animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMedium),
                            label = "mochiDotW",
                        )
                        val dotColor by animateColorAsState(
                            targetValue = if (selected) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                            },
                            animationSpec = tween(220),
                            label = "mochiDotC",
                        )
                        Box(
                            modifier = Modifier
                                .height(7.dp)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(dotColor)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    haptics.tick()
                                    scope.launch { pagerState.animateScrollToPage(index) }
                                },
                        )
                    }
                }

                InicioContinueButton(
                    onClick = {
                        if (isLastPage) {
                            onStartClick()
                        } else {
                            scope.launch { pagerState.animateScrollToPage(currentPage + 1) }
                        }
                    },
                    icon = if (isLastPage) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = stringResource(
                        if (isLastPage) R.string.new_features_start else R.string.new_features_next
                    ),
                    emphasized = isLastPage,
                    size = 76.dp,
                    iconSize = 32.dp,
                    applyNavBarPadding = false,
                )
            }
        }
    }
}

@Composable
internal fun SoundlyEditorialPage(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    fullBleedStage: Boolean = false,
    stage: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fullBleedStage) Modifier else Modifier.padding(horizontal = 24.dp)),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = stage,
        )

        Spacer(modifier = Modifier.height(26.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 28.dp),
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
fun NewFeaturesScreenPreview() {
    SoundlyTheme {
        NewFeaturesScreen(onBack = {})
    }
}
