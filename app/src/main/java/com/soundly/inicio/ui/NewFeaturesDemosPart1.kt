package com.soundly.inicio.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundly.BuildConfig
import com.soundly.R
import com.soundly.data.repository.LyricsStyle
import com.soundly.feature.home.TopPick
import com.soundly.feature.home.TopPickKind
import com.soundly.feature.home.TopPickMood
import com.soundly.feature.home.TopPicksShelf
import com.soundly.ui.componentes.CloudStackedDeckShowcase
import com.soundly.ui.componentes.LocalDetailHeaderHostActive
import com.soundly.ui.componentes.PlayerStylePreview
import com.soundly.ui.componentes.lyrics_constellation.ConstellationPreview
import com.soundly.ui.componentes.lyrics_line.ContinuousLinePreview
import com.soundly.ui.navigation.BackStackCoordinator
import com.soundly.ui.navigation.LocalBackStackCoordinator
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiSegmentedBehavior
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.utils.rememberMochiHaptics
import kotlin.math.abs

private data class ShowcaseLanguage(val code: String, val language: String, val greeting: String)

private val ShowcaseLanguages = listOf(
    ShowcaseLanguage("EN", "English", "Hello!"),
    ShowcaseLanguage("ES", "Español", "¡Hola!"),
    ShowcaseLanguage("ZH", "中文", "你好"),
    ShowcaseLanguage("ID", "Indonesia", "Halo!"),
    ShowcaseLanguage("DE", "Deutsch", "Hallo!"),
    ShowcaseLanguage("PT", "Português", "Olá!"),
    ShowcaseLanguage("RU", "Русский", "Привет!"),
)

private val SoundlyLogoGradient = listOf(
    Color(0xFF469AD9),
    Color(0xFF74A5E0),
    Color(0xFF6F83FF),
)

// Identical AGSL wave shader used in LyricsPage.kt
private const val SHOWCASE_LYRICS_WAVE_SHADER = """
    uniform float2 iResolution;
    uniform float iTime;
    layout(color) uniform half4 color1;
    layout(color) uniform half4 color2;
    layout(color) uniform half4 color3;
    layout(color) uniform half4 bgColor;

    float2 hash(float2 p) {
        p = float2(dot(p, float2(127.1, 311.7)), dot(p, float2(269.5, 183.3)));
        return -1.0 + 2.0 * fract(sin(p) * 43758.5453123);
    }

    float noise(float2 p) {
        float2 i = floor(p);
        float2 f = fract(p);
        float2 u = f * f * (3.0 - 2.0 * f);
        return mix(mix(dot(hash(i + float2(0.0, 0.0)), f - float2(0.0, 0.0)),
                       dot(hash(i + float2(1.0, 0.0)), f - float2(1.0, 0.0)), u.x),
                   mix(dot(hash(i + float2(0.0, 1.0)), f - float2(0.0, 1.0)),
                       dot(hash(i + float2(1.0, 1.0)), f - float2(1.0, 1.0)), u.x), u.y);
    }

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / iResolution.xy;
        float t = iTime * 0.12;

        float n = noise(uv * 1.0 + t * 0.15);
        float n2 = noise(uv * 1.8 - t * 0.25);
        float combined = (n + n2) * 0.5 + 0.5;
        float mixVal = smoothstep(0.3, 0.7, combined);
        half4 baseColor = mix(color1, color2, mixVal);

        float n3 = noise(uv * 2.0 + t * 0.3) * 0.5 + 0.5;
        float highlight = smoothstep(0.4, 0.8, n3);

        half4 finalColor = mix(baseColor, color3, highlight * 0.7);
        finalColor += color3 * highlight * 0.2;

        return mix(bgColor, finalColor, 0.95);
    }
"""

// =================================================================================================
// PAGE 0: SOUNDLY 2.0 + 7 LANGUAGES (CALM MOCHI EDITORIAL)
// =================================================================================================

@Composable
internal fun WelcomeLanguagesShowcasePage(
    isActive: Boolean,
) {
    val scope = rememberCoroutineScope()
    val haptics = rememberMochiHaptics()
    val basePage = remember { Int.MAX_VALUE / 2 - ((Int.MAX_VALUE / 2) % ShowcaseLanguages.size) }
    val langPagerState = rememberPagerState(initialPage = basePage, pageCount = { Int.MAX_VALUE })
    val activeLangIndex = ((langPagerState.currentPage % ShowcaseLanguages.size) + ShowcaseLanguages.size) % ShowcaseLanguages.size

    LaunchedEffect(isActive, langPagerState) {
        if (!isActive) return@LaunchedEffect
        while (true) {
            delay(2400)
            if (!langPagerState.isScrollInProgress) {
                langPagerState.animateScrollToPage(
                    page = langPagerState.currentPage + 1,
                    animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing),
                )
            }
        }
    }

    SoundlyEditorialPage(
        title = stringResource(R.string.new_feature_languages_title),
        subtitle = stringResource(R.string.new_feature_languages_desc),
    ) {
        // Soundly 2.0 Brand Lockup
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.logo_soundly),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(
                        width = 0.75.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(18.dp),
                    ),
            )
            Text(
                text = BuildConfig.VERSION_NAME,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 68.sp,
                    lineHeight = 72.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-2).sp,
                    brush = Brush.linearGradient(colors = SoundlyLogoGradient),
                ),
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = stringResource(R.string.new_features_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp),
        )

        Spacer(modifier = Modifier.height(28.dp))

        // Calm Soundly Mochi Surface housing the 7-language greeting carousel
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = SoundlyShowcaseCardShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HorizontalPager(
                    state = langPagerState,
                    key = { page -> ShowcaseLanguages[((page % ShowcaseLanguages.size) + ShowcaseLanguages.size) % ShowcaseLanguages.size].code + "_$page" },
                    contentPadding = PaddingValues(horizontal = 64.dp),
                    pageSpacing = 8.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(82.dp)
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0f to Color.Transparent,
                                    0.15f to Color.Black,
                                    0.85f to Color.Black,
                                    1f to Color.Transparent,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        },
                ) { page ->
                    val item = ShowcaseLanguages[((page % ShowcaseLanguages.size) + ShowcaseLanguages.size) % ShowcaseLanguages.size]
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val pageOffset = abs((langPagerState.currentPage - page) + langPagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
                                val s = 1f - pageOffset * 0.22f
                                scaleX = s
                                scaleY = s
                                alpha = 1f - pageOffset * 0.65f
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = item.greeting,
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        Text(
                            text = item.language,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ShowcaseLanguages.forEachIndexed { idx, lang ->
                        val selected = idx == activeLangIndex
                        val chipBg by animateColorAsState(
                            targetValue = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            animationSpec = tween(220),
                            label = "langChipBg",
                        )
                        val chipFg by animateColorAsState(
                            targetValue = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            animationSpec = tween(220),
                            label = "langChipFg",
                        )
                        Box(
                            modifier = Modifier
                                .mochiPressDeform(scale = 0.92f)
                                .clip(CircleShape)
                                .background(chipBg)
                                .clickable {
                                    haptics.tick()
                                    val delta = idx - activeLangIndex
                                    scope.launch {
                                        langPagerState.animateScrollToPage(langPagerState.currentPage + delta)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = lang.code,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = chipFg,
                            )
                        }
                    }
                }
            }
        }
    }
}

// =================================================================================================
// PAGE 1: REAL SOUNDLY PLAYER ENGINE (VINYL + MODERN LIVE PREVIEW)
// =================================================================================================

@Composable
internal fun PlayerShowcasePage(
    isActive: Boolean,
) {
    var selectedStyle by remember { mutableIntStateOf(0) } // 0 = Vinyl, 1 = Modern
    // Warm-mount the full live player engine after Page 0 settles so opening Novedades drops 0 frames.
    var engineMounted by remember { mutableStateOf(isActive) }
    LaunchedEffect(isActive) {
        if (!engineMounted) {
            if (!isActive) delay(280L)
            engineMounted = true
        }
    }
    val haptics = rememberMochiHaptics()
    val vinylLabel = stringResource(R.string.player_style_vinyl)
    val modernLabel = stringResource(R.string.player_style_modern)
    val items = remember(vinylLabel, modernLabel) {
        persistentListOf(vinylLabel, modernLabel)
    }

    SoundlyEditorialPage(
        title = stringResource(R.string.new_feature_player_style),
        subtitle = "${stringResource(R.string.new_feature_animated_artwork)} · ${stringResource(R.string.new_feature_videos)}",
    ) {
        // Real Soundly PlayerStylePreview (same engine as PlayerStylePage)
        Box(
            modifier = Modifier
                .width(178.dp)
                .aspectRatio(390f / 844f)
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(
                    width = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f),
                    shape = RoundedCornerShape(28.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (engineMounted) {
                AnimatedContent(
                    targetState = selectedStyle,
                    transitionSpec = {
                        (fadeIn(tween(320, easing = FastOutSlowInEasing)) +
                            scaleIn(initialScale = 0.96f, animationSpec = tween(320, easing = FastOutSlowInEasing)))
                            .togetherWith(
                                fadeOut(tween(200, easing = FastOutSlowInEasing)) +
                                    scaleOut(targetScale = 1.02f, animationSpec = tween(200, easing = FastOutSlowInEasing)),
                            )
                    },
                    label = "playerStyleEngineSwitch",
                ) { style ->
                    PlayerStylePreview(
                        videoAllowed = true,
                        vinyl = style == 0,
                        fullBleedArtwork = true,
                        showLyricsPreview = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        MochiSegmentedControl(
            selectedIndex = selectedStyle,
            onSelect = { index ->
                haptics.tick()
                selectedStyle = index
            },
            items = items,
            behavior = remember { MochiSegmentedBehavior(segmentPadding = 8.dp) },
            modifier = Modifier.widthIn(max = 260.dp).fillMaxWidth(),
        )
    }
}

// =================================================================================================
// PAGE 2: REAL LYRICS ENGINES (MOCHI WRITING + CONSTELLATION + AGSL SHADER)
// =================================================================================================

@Composable
internal fun LyricsShowcasePage(
    isActive: Boolean,
) {
    var selectedStyle by remember { mutableIntStateOf(0) } // 0 = Mochi Writing, 1 = Constellation
    val haptics = rememberMochiHaptics()
    val styleItems = remember {
        persistentListOf(
            LyricsStyle.MOCHI_WRITING.label,
            LyricsStyle.CONSTELLATION.label,
        )
    }

    val containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val vibrantColor = remember(containerColor) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(containerColor.toArgb(), hsv)
        hsv[1] = (hsv[1] * 2.2f).coerceIn(0f, 1f)
        hsv[2] = (hsv[2] * 1.4f).coerceIn(0f, 1f)
        Color(android.graphics.Color.HSVToColor(hsv))
    }
    val lightColor = remember(containerColor) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(containerColor.toArgb(), hsv)
        hsv[2] = (hsv[2] * 2.5f).coerceIn(0f, 1f)
        hsv[1] = (hsv[1] * 0.35f).coerceIn(0f, 1f)
        Color(android.graphics.Color.HSVToColor(hsv))
    }

    val infiniteTransition = if (isActive) rememberInfiniteTransition(label = "showcase_agsl") else null
    val timeState = infiniteTransition?.animateFloat(
        initialValue = 0f,
        targetValue = 100f,
        animationSpec = infiniteRepeatable(
            animation = tween(60_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "showcase_agsl_time",
    )

    SoundlyEditorialPage(
        title = stringResource(R.string.new_feature_lyrics_styles),
        subtitle = stringResource(R.string.new_feature_lyrics_translation),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .clip(SoundlyShowcaseCardShape)
                .background(containerColor),
            contentAlignment = Alignment.Center,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val shader = remember { RuntimeShader(SHOWCASE_LYRICS_WAVE_SHADER) }
                val shaderBrush = remember(shader) { ShaderBrush(shader) }
                val c1 = containerColor.toArgb()
                val c2 = vibrantColor.toArgb()
                val c3 = lightColor.toArgb()
                LaunchedEffect(shader, c1, c2, c3) {
                    shader.setColorUniform("color1", c1)
                    shader.setColorUniform("color2", c2)
                    shader.setColorUniform("color3", c3)
                    shader.setColorUniform("bgColor", c1)
                }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    shader.setFloatUniform("iResolution", size.width, size.height)
                    shader.setFloatUniform("iTime", timeState?.value ?: 0f)
                    drawRect(brush = shaderBrush)
                }
            } else {
                val fallbackColors = remember(vibrantColor, lightColor) {
                    listOf(vibrantColor.copy(alpha = 0.4f), lightColor.copy(alpha = 0.4f), Color.Transparent)
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(80.dp),
                ) {
                    val t = timeState?.value ?: 0f
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = fallbackColors,
                            center = Offset(t * 5f, t * 2.5f),
                            radius = 600f,
                        ),
                    )
                }
            }

            AnimatedContent(
                targetState = selectedStyle,
                transitionSpec = {
                    (fadeIn(tween(360, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(360, easing = FastOutSlowInEasing)) { it / 12 } +
                        scaleIn(initialScale = 0.96f, animationSpec = tween(360, easing = FastOutSlowInEasing)))
                        .togetherWith(
                            fadeOut(tween(220, easing = FastOutSlowInEasing)) +
                                slideOutVertically(tween(220, easing = FastOutSlowInEasing)) { -it / 12 } +
                                scaleOut(targetScale = 1.03f, animationSpec = tween(220, easing = FastOutSlowInEasing)),
                        )
                        .using(SizeTransform(clip = false))
                },
                modifier = Modifier.fillMaxSize(),
                label = "showcaseLyricsEngineSwitch",
            ) { mode ->
                if (mode == 0) {
                    ContinuousLinePreview(
                        inkColor = MaterialTheme.colorScheme.onSurface,
                        accentColor = MaterialTheme.colorScheme.primary,
                        active = isActive,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    ConstellationPreview(
                        inkColor = MaterialTheme.colorScheme.onSurface,
                        accentColor = MaterialTheme.colorScheme.primary,
                        active = isActive,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        MochiSegmentedControl(
            selectedIndex = selectedStyle,
            onSelect = { index ->
                haptics.tick()
                selectedStyle = index
            },
            items = styleItems,
            behavior = remember { MochiSegmentedBehavior(segmentPadding = 8.dp) },
            modifier = Modifier.widthIn(max = 280.dp).fillMaxWidth(),
        )
    }
}

// =================================================================================================
// PAGE 3: REAL SOUNDLY CLOUD (TOP PICKS SHELF + STACKED ALBUM DECK)
// =================================================================================================

@Composable
internal fun CloudShowcasePage(
    isActive: Boolean,
) {
    var selectedView by remember { mutableIntStateOf(0) } // 0 = Top Picks, 1 = Cloud Deck
    val haptics = rememberMochiHaptics()
    val showcaseCoordinator = remember { BackStackCoordinator(initialOverlayActive = false) }
    val cloudTabs = remember { persistentListOf("Top Picks", "Cloud") }

    val sampleTopPicks = remember {
        persistentListOf(
            TopPick(
                id = "showcase_personal",
                kind = TopPickKind.PERSONAL_STATION,
            ),
            TopPick(
                id = "showcase_discovery",
                kind = TopPickKind.DISCOVERY_STATION,
            ),
            TopPick(
                id = "showcase_feel_good",
                kind = TopPickKind.MOOD,
                mood = TopPickMood.FEEL_GOOD,
            ),
            TopPick(
                id = "showcase_after_hours",
                kind = TopPickKind.MOOD,
                mood = TopPickMood.AFTER_HOURS,
            ),
        )
    }

    SoundlyEditorialPage(
        title = stringResource(R.string.new_feature_cloud_integration),
        subtitle = "${stringResource(R.string.new_feature_cloud_feed)} · ${stringResource(R.string.new_feature_google_account)}",
        fullBleedStage = true,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 350.dp),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = selectedView,
                transitionSpec = {
                    fadeIn(tween(280, easing = FastOutSlowInEasing))
                        .togetherWith(fadeOut(tween(180, easing = FastOutSlowInEasing)))
                },
                label = "cloudShowcaseSwitch",
            ) { view ->
                if (view == 0) {
                    CompositionLocalProvider(
                        LocalDetailHeaderHostActive provides isActive,
                        LocalBackStackCoordinator provides showcaseCoordinator,
                    ) {
                        TopPicksShelf(
                            picks = sampleTopPicks,
                            loadingPickId = null,
                            isLoadingInitial = false,
                            userName = null,
                            onPickClick = { _, _ -> haptics.tick() },
                        )
                    }
                } else {
                    CloudStackedDeckShowcase(
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        MochiSegmentedControl(
            selectedIndex = selectedView,
            onSelect = { index ->
                haptics.tick()
                selectedView = index
            },
            items = cloudTabs,
            behavior = remember { MochiSegmentedBehavior(segmentPadding = 8.dp) },
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 260.dp)
                .fillMaxWidth(),
        )
    }
}
