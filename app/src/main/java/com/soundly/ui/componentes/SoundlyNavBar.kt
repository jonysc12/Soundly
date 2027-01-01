package com.soundly.ui.componentes

import android.os.Build
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.request.ImageRequest
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import com.soundly.R
import com.soundly.ui.componentes.MiniPlayerState
import com.soundly.ui.componentes.NavDimens
import com.soundly.ui.componentes.rememberPressState
import com.soundly.ui.componentes.rememberAnimatedDominant
import com.soundly.ui.componentes.adaptDominantInstant

import com.soundly.ui.componentes.blendOnSurface
import com.soundly.feature.search.SearchViewModel
import com.soundly.data.repository.MiniPlayerStyle
import com.soundly.data.repository.ArtworkShape
import com.soundly.data.repository.MiniProgressBarType
import com.soundly.data.repository.MiniProgressBarThickness
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import com.soundly.ui.theme.LocalVisualEffects
import com.soundly.ui.theme.SoundlyMochiSurface
import com.soundly.ui.theme.soundlySoftShadow
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.basic.MochiProgressRing
import ui.feice.mochi.basic.MochiTabBar
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.basic.MochiTabBarScrollBehavior
import ui.feice.mochi.basic.MochiTabBarSearch
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.effect.glass.MochiBackdrop
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.theme.MochiGlass
import ui.feice.mochi.theme.MochiGlassDefaults
import ui.feice.mochi.theme.MochiGlassStyle
import ui.feice.mochi.theme.MochiTheme

private val SpringSnappy = spring<Float>(dampingRatio = 0.90f, stiffness = 550f)
private val SpringBouncy = spring<Float>(dampingRatio = 0.58f, stiffness = 370f)
private val SpringSearchIn = spring<Float>(dampingRatio = 0.62f, stiffness = 350f)
private val SpringSearchOut = spring<Float>(dampingRatio = 0.82f, stiffness = 520f)
private val PagerSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 420f)
private val NavEnterFade = fadeIn(tween(220))
private val NavEnterScale = scaleIn(initialScale = 0.86f, animationSpec = SpringSnappy)
private val NavExitFade = fadeOut(tween(160))
private val NavExitScale = scaleOut(targetScale = 0.86f, animationSpec = tween(160))
private val SearchExpandEnterFade = fadeIn(tween(270))
private val SearchExpandEnterScale = scaleIn(initialScale = 0.80f, animationSpec = SpringSearchIn)
private val SearchExpandEnterHoriz = expandHorizontally(expandFrom = Alignment.Start, animationSpec = spring(dampingRatio = 0.60f, stiffness = 360f))
private val SearchExpandExitFade = fadeOut(tween(140))
private val SearchExpandExitScale = scaleOut(targetScale = 0.80f, animationSpec = tween(130))
private val SearchExpandExitHoriz = shrinkHorizontally(shrinkTowards = Alignment.Start, animationSpec = tween(165, easing = FastOutSlowInEasing))
private val SearchCollapseEnterFade = fadeIn(tween(210))
private val SearchCollapseEnterScale = scaleIn(initialScale = 0.70f, animationSpec = SpringBouncy)
private val SearchCollapseExitFade = fadeOut(tween(180))
private val SearchCollapseExitScale = scaleOut(targetScale = 0.70f, animationSpec = tween(175))
private val SearchCollapseExitHoriz = shrinkHorizontally(shrinkTowards = Alignment.End, animationSpec = spring(dampingRatio = 0.68f, stiffness = 490f))
private val TabSelectedEnterScale = scaleIn(initialScale = 0.55f, animationSpec = SpringBouncy)
private val TabSelectedEnterFade = fadeIn(tween(160))
private val TabSelectedExitFade = fadeOut(tween(60))
private val TabUnselectedEnterFade = fadeIn(tween(60))
private val TabUnselectedExitScale = scaleOut(targetScale = 0.55f, animationSpec = tween(140))
private val TabUnselectedExitFade = fadeOut(tween(120))
private val SearchCircleSpring = spring<Float>(dampingRatio = 0.40f, stiffness = 300f)

@Immutable
data class NavItem(
    val labelRes: Int,
    val icon: ImageVector,
    val index: Int,
)

val defaultNavItems = listOf(
    NavItem(R.string.nav_home, Icons.Rounded.Home, 0),
    NavItem(R.string.nav_music, Icons.Rounded.MusicNote, 1),
    NavItem(R.string.nav_library, Icons.Rounded.LibraryMusic, 2),
)

val LocalNavStackHeight = compositionLocalOf { 0.dp }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SoundlyNavStack(
    pagerState: PagerState,
    miniPlayerMetadata: MiniPlayerMetadata,
    miniPlayerProgress: () -> Float,
    onPlayPause: () -> Unit,
    onSearchToggle: () -> Unit,
    modifier: Modifier = Modifier,
    onMiniPlayerClick: () -> Unit = {},
    miniPlayerModifier: Modifier = Modifier,
    onNext: () -> Unit = {},
    showMini: Boolean = true,
    accentColor: Color = Color.Unspecified,
    searchViewModel: SearchViewModel? = null,
    miniPlayerStyle: MiniPlayerStyle = MiniPlayerStyle.SOLID,
    artworkShape: ArtworkShape = ArtworkShape.CIRCLE,
    miniProgressBarType: MiniProgressBarType = MiniProgressBarType.WAVE,
    miniProgressBarThickness: MiniProgressBarThickness = MiniProgressBarThickness.NORMAL,
    showMiniPrevious: Boolean = false,
    swipeToDismiss: Boolean = true,
    vividColors: Boolean = false,
    onPrevious: () -> Unit = {},
    onDismiss: () -> Unit = {},
    showHomePage: Boolean = true,
    appMode: com.soundly.data.repository.AppMode = com.soundly.data.repository.AppMode.ONLINE,
    placeholderOnly: Boolean = false,
    mochiBackdrop: MochiBackdrop? = null,
    onNavigate: () -> Unit = {},
) {
    var navWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    val currentNavItems = remember(showHomePage, appMode) {
        var items = defaultNavItems
        if (!showHomePage) {
            items = items.filter { it.labelRes != R.string.nav_home }
        }
        if (appMode == com.soundly.data.repository.AppMode.ONLINE) {
            items = items.filter { it.labelRes != R.string.nav_music }
        }
        items.mapIndexed { index, item -> item.copy(index = index) }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showMini) {
            val miniWidthDp = with(density) { navWidthPx.toDp() }
            val widthMod = if (navWidthPx > 0) Modifier.width(miniWidthDp) else Modifier.fillMaxWidth()
            if (placeholderOnly) {
                CollapsedMiniPlaceholder(
                    modifier = miniPlayerModifier.then(widthMod)
                )
            } else {
                MiniPlayer(
                    metadata = miniPlayerMetadata,
                    progress = miniPlayerProgress,
                    onPlayPauseClick = onPlayPause,
                    onNextClick = onNext,
                    onPreviousClick = onPrevious,
                    onClick = onMiniPlayerClick,
                    accentColor = accentColor,
                    miniPlayerStyle = miniPlayerStyle,
                    mochiBackdrop = mochiBackdrop,
                    artworkShape = artworkShape,
                    miniProgressBarType = miniProgressBarType,
                    miniProgressBarThickness = miniProgressBarThickness,
                    showPrevious = showMiniPrevious,
                    swipeToDismiss = swipeToDismiss,
                    vividColors = vividColors,
                    onDismiss = onDismiss,
                    modifier = miniPlayerModifier.then(widthMod)
                )
            }
        } else {
            Spacer(Modifier.height(0.dp))
        }

        SoundlyBottomNav(
            onNavigate = onNavigate,
            pagerState = pagerState,
            accentColor = accentColor,
            onSearchToggle = onSearchToggle,
            searchViewModel = searchViewModel,
            miniPlayerStyle = miniPlayerStyle,
            mochiBackdrop = mochiBackdrop,
            vividColors = vividColors,
            navItems = currentNavItems,
            modifier = Modifier
                .onSizeChanged { size -> 
                    if (navWidthPx != size.width) navWidthPx = size.width 
                }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SoundlyBottomNav(
    pagerState: PagerState,
    modifier: Modifier = Modifier,
    onSearchToggle: () -> Unit = {},
    accentColor: Color = Color.Unspecified,
    searchViewModel: SearchViewModel? = null,
    miniPlayerStyle: MiniPlayerStyle = MiniPlayerStyle.SOLID,
    vividColors: Boolean = false,
    navItems: List<NavItem> = defaultNavItems,
    mochiBackdrop: MochiBackdrop? = null,
    onNavigate: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val navLastIndex = navItems.size - 1
    val searchPageIndex = navItems.size

    // Check if we are in the Search tab to expand the bar
    val isSearchExpanded by remember(pagerState, searchPageIndex) { derivedStateOf { pagerState.currentPage == searchPageIndex } }
    val lastContentPage by remember(pagerState, navLastIndex) { derivedStateOf { pagerState.currentPage.coerceAtMost(navLastIndex) } }

    val navigateTo: (Int) -> Unit = remember(scope, pagerState, onNavigate) {
        { page -> onNavigate(); scope.launch { pagerState.animateScrollToPage(page = page, animationSpec = PagerSpring) } }
    }
    val activeBackdrop = mochiBackdrop.takeIf { miniPlayerStyle == MiniPlayerStyle.BLUR }
    val baseSurface = MaterialTheme.colorScheme.surface
    val isDark = baseSurface.luminance() < 0.5f
    val accentInstant = adaptDominantInstant(
        rawColor = accentColor.takeIf { it != Color.Unspecified } ?: Color.Transparent,
        isDarkTheme = isDark,
        fallback = baseSurface,
        isVivid = vividColors
    )
    
    val navBg: Color
    val navPill: Color
    val onNavBase: Color
    val accentVibrant: Color
    val onNavMuted: Color

    if (!isDark && vividColors) {
        navBg = if (miniPlayerStyle == MiniPlayerStyle.BLUR) baseSurface else blendOnSurface(accentInstant, baseSurface, 0.12f)
        navPill = accentInstant.copy(alpha = 0.18f)
        onNavBase = accentInstant
        accentVibrant = accentInstant
        onNavMuted = accentInstant.copy(alpha = 0.60f)
    } else {
        navBg = when(miniPlayerStyle) {
            MiniPlayerStyle.SOLID -> baseSurface
            MiniPlayerStyle.TINTED -> blendOnSurface(accentInstant, baseSurface, if (vividColors) 0.65f else 0.25f)
            MiniPlayerStyle.BLUR -> baseSurface
        }
        onNavBase = if (navBg.luminance() < 0.52f) Color.White else Color.Black
        navPill = resolveSoundlyTintPillColor(
            adaptedAccent = accentInstant,
            surfaceVariant = MaterialTheme.colorScheme.surfaceVariant,
            onBase = onNavBase,
            isDark = isDark,
            vividColors = vividColors,
            isBlur = miniPlayerStyle == MiniPlayerStyle.BLUR,
        )
        val vividFactor = if (vividColors) 0.25f else 0.70f
        accentVibrant = blendOnSurface(accentInstant, onNavBase, vividFactor)
        val mutedFactor = if (vividColors) 0.45f else 0.25f
        onNavMuted = blendOnSurface(accentInstant, onNavBase, mutedFactor)
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnimatedContent(
            targetState = isSearchExpanded,
            transitionSpec = { (NavEnterFade + NavEnterScale) togetherWith (NavExitFade + NavExitScale) },
            label = "navOrDot",
        ) { expanded ->
            if (!expanded) {
                GooglePhotosNavBar(
                    pagerState = pagerState,
                    onItemSelected = navigateTo,
                    navBg = navBg,
                    pillColor = navPill,
                    textColor = accentVibrant,
                    mutedColor = onNavMuted,
                    mochiBackdrop = activeBackdrop,
                    navItems = navItems,
                )
            } else {
                CollapsedNavDot(
                    currentPage = lastContentPage,
                    onClick = onSearchToggle,
                    bg = navBg,
                    contentColor = accentVibrant,
                    mochiBackdrop = activeBackdrop,
                    navItems = navItems,
                )
            }
        }
        AnimatedContent(
            targetState = isSearchExpanded,
            transitionSpec = {
                if (targetState) {
                    (SearchExpandEnterFade + SearchExpandEnterScale + SearchExpandEnterHoriz) togetherWith (SearchExpandExitFade + SearchExpandExitScale + SearchExpandExitHoriz)
                } else {
                    (SearchCollapseEnterFade + SearchCollapseEnterScale) togetherWith (SearchCollapseExitFade + SearchCollapseExitScale + SearchCollapseExitHoriz)
                }
            },
            label = "searchToggle",
        ) { expanded ->
            if (!expanded) {
                SearchCircle(onClick = onSearchToggle, bg = navBg, contentColor = onNavMuted, mochiBackdrop = activeBackdrop)
            } else {
                SearchBar(
                    onClose = onSearchToggle,
                    bg = navBg,
                    contentColor = accentVibrant,
                    onColor = onNavBase,
                    viewModel = searchViewModel,
                    mochiBackdrop = activeBackdrop,
                )
            }
        }
    }
}

@Composable
private fun CollapsedNavDot(
    currentPage: Int,
    onClick: () -> Unit,
    bg: Color,
    contentColor: Color,
    mochiBackdrop: MochiBackdrop?,
    navItems: List<NavItem> = defaultNavItems
) {
    val currentItem = remember(currentPage, navItems) { navItems.getOrElse(currentPage) { navItems.firstOrNull() ?: defaultNavItems[0] } }
    val haptic = LocalHapticFeedback.current
    val (isPressed, triggerPress) = rememberPressState(duration = 90L)
    val interactionSource = remember { MutableInteractionSource() }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1f,
        animationSpec = SpringSnappy,
        label = "dotScale",
    )

    SoundlyNavigationSurface(
        modifier = Modifier
            .size(NavDimens.TOTAL_HEIGHT_DP.dp)
            .graphicsLayer { val s = scale; scaleX = s; scaleY = s }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    triggerPress()
                    onClick()
                },
            ),
        shape = CircleShape,
        color = bg,
        mochiBackdrop = mochiBackdrop,
    ) {
        Box(
            modifier = Modifier.padding(NavDimens.NAV_PADDING_DP.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(NavDimens.PILL_HEIGHT_DP.dp)
                    .clip(CircleShape)
                    .background(contentColor.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = currentItem.icon,
                    contentDescription = stringResource(currentItem.labelRes),
                    tint = contentColor,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun SearchBar(
    onClose: () -> Unit,
    bg: Color,
    contentColor: Color,
    onColor: Color,
    viewModel: SearchViewModel?,
    mochiBackdrop: MochiBackdrop?,
) {
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val (isPressed, triggerPress) = rememberPressState(duration = 75L)
    val interactionSource = remember { MutableInteractionSource() }
    
    val query by viewModel?.query?.collectAsStateWithLifecycle() ?: remember { mutableStateOf("") }

    val surfaceScale by animateFloatAsState(
        targetValue = if (isPressed) 0.975f else 1f,
        animationSpec = SpringSnappy,
        label = "searchBarScale",
    )
    var closeRotation by remember { mutableIntStateOf(0) }
    val animatedRotation by animateFloatAsState(
        targetValue = closeRotation.toFloat(),
        animationSpec = SpringBouncy,
        label = "closeRot",
    )
    val surfVarColor = contentColor.copy(alpha = 0.25f)
    val onSurfVarColor = contentColor
    val onSurfColor = onColor

    SoundlyNavigationSurface(
        modifier = Modifier
            .height(NavDimens.TOTAL_HEIGHT_DP.dp)
            .graphicsLayer { val s = surfaceScale; scaleX = s; scaleY = s },
        shape = RoundedCornerShape(50.dp),
        color = bg,
        mochiBackdrop = mochiBackdrop,
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 20.dp)
                .widthIn(min = 250.dp, max = 340.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = onSurfVarColor,
                modifier = Modifier.size(22.dp),
            )
            BasicTextField(
                value = query,
                onValueChange = { viewModel?.onQueryChange(it) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        viewModel?.submitSearch()
                        focusManager.clearFocus()
                    },
                ),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = onSurfColor),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(focusRequester),
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.nav_search) + "...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = onSurfColor.copy(alpha = 0.55f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .graphicsLayer { rotationZ = animatedRotation }
                    .clip(CircleShape)
                    .background(surfVarColor.copy(alpha = 0.50f))
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            triggerPress()
                            closeRotation += 90
                            viewModel?.onQueryChange("")
                            focusManager.clearFocus()
                            onClose()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.button_close),
                    tint = onSurfVarColor,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GooglePhotosNavBar(
    pagerState: PagerState,
    onItemSelected: (Int) -> Unit,
    navBg: Color,
    pillColor: Color,
    textColor: Color,
    mutedColor: Color,
    mochiBackdrop: MochiBackdrop?,
    navItems: List<NavItem> = defaultNavItems,
) {
    val navLastIndex = navItems.size - 1
    val scrollPosProvider = remember(pagerState, navLastIndex) {
        {
            val page = pagerState.currentPage.coerceAtMost(navLastIndex)
            val offset = if (pagerState.currentPage >= navItems.size) 0f else pagerState.currentPageOffsetFraction.coerceIn(-0.5f, 0.5f)
            (page + offset).coerceIn(0f, navLastIndex.toFloat())
        }
    }

    val overshootProvider = rememberPillOvershoot(scrollPosProvider)

    SoundlyNavigationSurface(
        shape = RoundedCornerShape(50.dp),
        color = navBg,
        mochiBackdrop = mochiBackdrop,
    ) {
        NavBarLayout(
            scrollPosProvider = scrollPosProvider,
            overshootProvider = overshootProvider,
            pillColor = pillColor,
            navItemsCount = navItems.size,
            modifier = Modifier.padding(NavDimens.NAV_PADDING_DP.dp),
        ) {
            navItems.forEachIndexed { index, item ->
                val selected by remember(pagerState, index, navLastIndex) {
                    derivedStateOf { index == pagerState.currentPage.coerceAtMost(navLastIndex) }
                }
                NavTabItem(
                    item = item,
                    selected = selected,
                    pillTextColor = textColor,
                    inactiveColor = mutedColor,
                    onClick = onItemSelected,
                )
            }
        }
    }
}

@Composable
private fun SearchCircle(onClick: () -> Unit, bg: Color, contentColor: Color, mochiBackdrop: MochiBackdrop?) {
    val haptic = LocalHapticFeedback.current
    val (isPressed, triggerPress) = rememberPressState(duration = 110L)
    val interactionSource = remember { MutableInteractionSource() }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.86f else 1f,
        animationSpec = SearchCircleSpring,
        label = "searchCircleScale",
    )
    val onSurfVarColor = contentColor

    SoundlyNavigationSurface(
        modifier = Modifier
            .size(NavDimens.TOTAL_HEIGHT_DP.dp)
            .graphicsLayer { val s = scale; scaleX = s; scaleY = s }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    triggerPress()
                    onClick()
                },
            ),
        shape = CircleShape,
        color = bg,
        mochiBackdrop = mochiBackdrop,
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = stringResource(R.string.nav_search),
                tint = onSurfVarColor,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun SoundlyNavigationSurface(
    shape: Shape,
    color: Color,
    mochiBackdrop: MochiBackdrop?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val visualEffects = LocalVisualEffects.current
    val useBlur = mochiBackdrop != null &&
        (visualEffects?.isBlurActive ?: (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)) &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val useShadows = visualEffects?.shadowsEnabled ?: true
    val isDark = MochiTheme.colorScheme.isDark
    if (useBlur) {
        val tint = if (visualEffects?.isLiquidGlassActive == true) {
            color.copy(alpha = if (isDark) 0.20f else 0.12f)
        } else {
            color.copy(alpha = 0.57f)
        }
        SoundlyMochiSurface(
            modifier = modifier,
            shape = shape,
            cornerRadius = 28.dp,
            surfaceColor = color,
            isDark = isDark,
            backdrop = mochiBackdrop,
            forceFrosted = false,
            tint = tint,
            solidAlpha = 0.94f,
            contentAlignment = Alignment.Center,
            content = content,
        )
    } else {
        val shadowMod = if (useShadows) modifier.soundlySoftShadow(cornerRadius = 28.dp) else modifier
        Surface(
            modifier = shadowMod,
            shape = shape,
            color = color,
            tonalElevation = if (!useShadows) 0.dp else 2.dp,
        ) {
            Box(content = content)
        }
    }
}

private val PILL_OVERSHOOT_SPRING = spring<Float>(dampingRatio = 0.34f, stiffness = 200f)
private val NAV_PILL_SHAPE = RoundedCornerShape(50.dp)

@Composable
private fun rememberPillOvershoot(scrollPosProvider: () -> Float, sensitivity: Float = 9f): () -> Float {
    val lastPos = remember { FloatArray(1) { Float.NaN } }
    val overshootAnim = remember { Animatable(0f) }

    LaunchedEffect(scrollPosProvider, sensitivity) {
        var velocity = 0f
        var settleJob: kotlinx.coroutines.Job? = null
        snapshotFlow { scrollPosProvider() }.collect { currentPos ->
            val prev = lastPos[0]
            lastPos[0] = currentPos
            if (!prev.isNaN()) {
                velocity = velocity * 0.80f + (currentPos - prev) * 0.20f
                settleJob?.cancel()
                overshootAnim.snapTo((velocity * sensitivity).coerceIn(-22f, 22f))
                settleJob = launch {
                    kotlinx.coroutines.delay(32L)
                    velocity = 0f
                    overshootAnim.animateTo(0f, PILL_OVERSHOOT_SPRING)
                }
            }
        }
    }
    return remember(overshootAnim) { { overshootAnim.value.coerceIn(-22f, 22f) } }
}

@Suppress("NOTHING_TO_INLINE")
private inline fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private class TabMeasurements(val count: Int) {
    val lefts = FloatArray(count)
    val widths = FloatArray(count)
}

@Composable
private fun NavBarLayout(
    scrollPosProvider: () -> Float,
    overshootProvider: () -> Float,
    pillColor: Color,
    navItemsCount: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val measurements = remember(navItemsCount) { TabMeasurements(navItemsCount) }

    Layout(
        modifier = modifier,
        content = {
            Box(
                modifier = Modifier
                    .height(NavDimens.PILL_HEIGHT_DP.dp)
                    .clip(NAV_PILL_SHAPE)
                    .background(pillColor),
            )
            content()
        },
    ) { measurables, _ ->
        if (measurables.size < 2) return@Layout layout(0, 0) {}

        val scrollPos = scrollPosProvider()
        val overshoot = overshootProvider()
        val leftIdx = scrollPos.toInt().coerceIn(0, measurements.count - 1)
        val rightIdx = (leftIdx + 1).coerceIn(0, measurements.count - 1)
        val fraction = (scrollPos - leftIdx).coerceIn(0f, 1f)

        val pillMeasurable = measurables[0]
        val tabCount = measurables.size - 1
        var xCursor = 0
        var maxHeight = 0
        val tabPlaceables = Array(tabCount) { i ->
            val p = measurables[i + 1].measure(Constraints())
            measurements.lefts[i] = xCursor.toFloat()
            measurements.widths[i] = p.width.toFloat()
            xCursor += p.width
            maxHeight = maxOf(maxHeight, p.height)
            p
        }
        val totalWidth = xCursor
        val pillHeightPx = NavDimens.PILL_HEIGHT_DP.dp.roundToPx()
        val totalHeight = maxOf(maxHeight, pillHeightPx)
        val pillLeft = lerpF(measurements.lefts[leftIdx], measurements.lefts[rightIdx], fraction) + overshoot
        val pillWidth = lerpF(measurements.widths[leftIdx], measurements.widths[rightIdx], fraction)
        val pillPlaceable = pillMeasurable.measure(
            Constraints.fixed(
                width = pillWidth.roundToInt().coerceAtLeast(1),
                height = totalHeight,
            )
        )
        layout(totalWidth, totalHeight) {
            pillPlaceable.placeRelative(
                x = pillLeft.roundToInt(),
                y = (totalHeight - pillPlaceable.height) / 2,
            )
            var x = 0
            tabPlaceables.forEach { p ->
                p.placeRelative(x = x, y = (totalHeight - p.height) / 2)
                x += p.width
            }
        }
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun NavTabItem(
    item: NavItem,
    selected: Boolean,
    pillTextColor: Color,
    inactiveColor: Color,
    onClick: (Int) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val (isPressed, triggerPress) = rememberPressState(duration = 85L)
    val interactionSource = remember { MutableInteractionSource() }
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = SpringSnappy,
        label = "tabPressScale",
    )
    val hPadding by animateFloatAsState(
        targetValue = if (selected) 16f else 12f,
        animationSpec = SpringBouncy,
        label = "tabHPad",
    )
    val onClickItem = remember(item.index, onClick) { { onClick(item.index) } }

    Row(
        modifier = Modifier
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    triggerPress()
                    onClickItem()
                },
            )
            .graphicsLayer { val s = pressScale; scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(50.dp))
            .padding(horizontal = hPadding.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(
            targetState = selected,
            transitionSpec = {
                if (targetState) {
                    (TabSelectedEnterScale + TabSelectedEnterFade) togetherWith TabSelectedExitFade
                } else {
                    TabUnselectedEnterFade togetherWith (TabUnselectedExitScale + TabUnselectedExitFade)
                }
            },
            label = "tabIcon_${item.index}",
        ) { isSelected ->
            if (isSelected) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = stringResource(item.labelRes),
                        tint = pillTextColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                }
            } else {
                Spacer(Modifier.size(0.dp))
            }
        }
        Text(
            text = stringResource(item.labelRes),
            style = if (selected) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (selected) pillTextColor else inactiveColor,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MochiSoundlyNavBar(
    pagerState: PagerState,
    miniPlayerMetadata: MiniPlayerMetadata,
    onPlayPause: () -> Unit,
    onMiniPlayerClick: () -> Unit,
    miniPlayerModifier: Modifier = Modifier,
    showMini: Boolean = false,
    showHomePage: Boolean = true,
    appMode: com.soundly.data.repository.AppMode = com.soundly.data.repository.AppMode.ONLINE,
    searchViewModel: SearchViewModel? = null,
    scrollBehavior: MochiTabBarScrollBehavior? = null,
    mochiNavBlurEnabled: Boolean = false,
    mochiNavLiquidGlassEnabled: Boolean = false,
    mochiBackdrop: MochiBackdrop? = null,
    playerProgressState: State<Float> = remember { mutableFloatStateOf(0f) },
    modifier: Modifier = Modifier,
    onNavigate: () -> Unit = {},
    swipeToDismiss: Boolean = false,
    onDismiss: () -> Unit = {},
    marqueeTextEnabled: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val baseItems = remember(showHomePage, appMode) {
        var items = defaultNavItems
        if (!showHomePage) {
            items = items.filter { it.labelRes != R.string.nav_home }
        }
        if (appMode == com.soundly.data.repository.AppMode.ONLINE) {
            items = items.filter { it.labelRes != R.string.nav_music }
        }
        items.mapIndexed { index, item -> item.copy(index = index) }
    }
    val labels = baseItems.map { stringResource(it.labelRes) }
    val mochiItems = remember(baseItems, labels) {
        baseItems.mapIndexed { idx, nav ->
            val label = labels[idx]
            MochiTabItem(
                label = label,
                icon = { tint ->
                    Icon(
                        imageVector = nav.icon,
                        contentDescription = label,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                },
            )
        }.toImmutableList()
    }
    val pageCount = pagerState.pageCount
    val searchPageIndex = baseItems.size
    val isSearchActive by remember(pagerState, searchPageIndex) {
        derivedStateOf { pagerState.currentPage == searchPageIndex }
    }
    var lastContentPage by remember { mutableIntStateOf(0) }
    LaunchedEffect(pagerState, searchPageIndex) {
        snapshotFlow { pagerState.currentPage }
            .collect { page ->
                if (page < searchPageIndex) {
                    lastContentPage = page
                }
            }
    }
    // Hacia otra pestaña manda el destino: con `currentPage` la píldora no se movía hasta media animación y el toque
    // parecía llegar tarde. La búsqueda no es una píldora, sino que transforma la barra al pasar la mitad.
    val selectedIndex by remember(pagerState, searchPageIndex) {
        derivedStateOf {
            val target = pagerState.targetPage
            (if (target < searchPageIndex) target else pagerState.currentPage)
                .coerceIn(0, (searchPageIndex - 1).coerceAtLeast(0))
        }
    }
    val searchQuery = if (searchViewModel != null) {
        searchViewModel.query.collectAsStateWithLifecycle().value
    } else ""

    val cs = MochiTheme.colorScheme
    val isDark = cs.isDark
    val systemSurface = MaterialTheme.colorScheme.surface
    val systemPrimary = MaterialTheme.colorScheme.primary
    val systemContainer = MaterialTheme.colorScheme.surfaceContainerHigh
    val focusManager = LocalFocusManager.current

    val visualEffects = LocalVisualEffects.current
    val requestedGlass = visualEffects?.mochiGlass
    // Sin [MochiGlass.adaptive]: medir el tono del fondo copia píxeles de la ventana, y aquí los colores
    // de iconos y texto ya salen del tema.
    val effectiveGlassMaterial: MochiGlass? = remember(requestedGlass, mochiNavLiquidGlassEnabled, mochiNavBlurEnabled) {
        val glass = requestedGlass ?: when {
            mochiNavLiquidGlassEnabled -> MochiGlassDefaults.Regular
            mochiNavBlurEnabled -> MochiGlass(style = MochiGlassStyle.Frosted)
            else -> null
        }
        glass?.copy(adaptive = false)
    }
    val effectiveBackdrop = if (effectiveGlassMaterial != null) mochiBackdrop else null
    val fallbackPlateTint = remember(systemSurface, systemContainer, systemPrimary, isDark) {
        val base = if (isDark) systemContainer else systemSurface
        blendOnSurface(systemPrimary, base, if (isDark) 0.14f else 0.10f)
    }
    val containerColor = when {
        effectiveGlassMaterial != null && effectiveBackdrop != null -> Color.Transparent
        visualEffects?.isBlurActive == true -> fallbackPlateTint.copy(alpha = if (isDark) 0.88f else 0.92f)
        else -> if (isDark) cs.surfaceContainerHigh else Color.White
    }
    val indicatorColor = systemPrimary.copy(alpha = if (isDark) 0.28f else 0.18f)

    val metadataState = rememberUpdatedState(miniPlayerMetadata)
    val onPlayPauseState = rememberUpdatedState(onPlayPause)
    val onMiniClickState = rememberUpdatedState<() -> Unit>({
        if (isSearchActive) focusManager.clearFocus()
        onMiniPlayerClick()
    })
    val onDismissState = rememberUpdatedState(onDismiss)

    MochiTabBar(
        selectedIndex = selectedIndex,
        onSelect = { targetIndex ->
            onNavigate()
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            val safeTarget = targetIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            scope.launch { pagerState.animateScrollToPage(safeTarget, animationSpec = PagerSpring) }
        },
        items = mochiItems,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        scrollBehavior = scrollBehavior,
        colors = MochiTabBarDefaults.colors(
            container = containerColor,
            indicator = indicatorColor,
            selectedContent = systemPrimary,
        ),
        behavior = MochiTabBarDefaults.behavior(
            showLabels = true,
            selectedLabelOnly = true,
            gel = 1f,
            fuseRadius = 0.dp,
        ),
        windowInsets = WindowInsets(0),
        search = if (searchViewModel != null) {
            MochiTabBarSearch(
                active = isSearchActive,
                onActiveChange = { active ->
                    onNavigate()
                    val target = if (active) searchPageIndex else lastContentPage.coerceIn(0, (searchPageIndex - 1).coerceAtLeast(0))
                    scope.launch { pagerState.animateScrollToPage(target.coerceIn(0, (pageCount - 1).coerceAtLeast(0)), animationSpec = PagerSpring) }
                },
                query = searchQuery,
                onQueryChange = { searchViewModel.onQueryChange(it) },
                placeholder = stringResource(R.string.search_title),
                onSearch = { query ->
                    searchViewModel.onQueryChange(query)
                    searchViewModel.submitSearch()
                },
            )
        } else {
            null
        },
        material = effectiveGlassMaterial,
        backdrop = effectiveBackdrop,
        accessory = if (showMini) {
            { inline ->
                val content: @Composable () -> Unit = {
                    MochiMiniPlayerAccessory(
                        inline = inline,
                        metadataState = metadataState,
                        onPlayPauseState = onPlayPauseState,
                        onClickState = onMiniClickState,
                        playerProgressState = playerProgressState,
                        marqueeTextEnabled = marqueeTextEnabled,
                        modifier = miniPlayerModifier,
                    )
                }
                if (swipeToDismiss) {
                    val dismissState = rememberSwipeToDismissBoxState()
                    LaunchedEffect(dismissState.currentValue) {
                        if (dismissState.currentValue != SwipeToDismissBoxValue.Settled) {
                            onDismissState.value()
                            dismissState.reset()
                        }
                    }
                    SwipeToDismissBox(state = dismissState, backgroundContent = {}) { content() }
                } else {
                    content()
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun MochiMiniPlayerAccessory(
    inline: Boolean,
    metadataState: State<MiniPlayerMetadata>,
    onPlayPauseState: State<() -> Unit>,
    onClickState: State<() -> Unit>,
    playerProgressState: State<Float>,
    marqueeTextEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val cs = MochiTheme.colorScheme
    val contentColor = cs.onSurface
    val secondaryColor = cs.onSurfaceVariant
    val metadata = metadataState.value
    val marquee = if (marqueeTextEnabled) Modifier.basicMarquee() else Modifier
    val pausedTimeText = remember(metadata.isPlaying, metadata.pausedPositionMs) {
        if (!metadata.isPlaying && metadata.pausedPositionMs > 0L) {
            formatMiniPlaybackTime(metadata.pausedPositionMs)
        } else {
            null
        }
    }
    val pausedFraction = remember(metadata.isPlaying, metadata.pausedPositionMs, metadata.durationMs) {
        if (!metadata.isPlaying && metadata.pausedPositionMs > 0L && metadata.durationMs > 0L) {
            (metadata.pausedPositionMs.toFloat() / metadata.durationMs.toFloat()).coerceIn(0.02f, 1f)
        } else {
            0f
        }
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = (1f - playerProgressState.value * 6f).coerceIn(0f, 1f)
            }
            .padding(start = 8.dp, end = if (inline) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(CircleShape)
                .clickable(
                    role = Role.Button,
                    onClick = { onClickState.value.invoke() },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MochiMiniArtwork(
                artwork = metadata.artwork,
                songName = metadata.songName,
                containerColor = cs.primary.copy(alpha = 0.22f),
                iconTint = contentColor,
                sizeDp = if (inline) 34 else 36,
                iconSizeDp = if (inline) 16 else 18,
            )
            Spacer(Modifier.width(if (inline) 10.dp else 12.dp))
            if (inline) {
                if (pausedTimeText != null) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = metadata.songName.ifBlank { stringResource(R.string.app_name) },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = marquee,
                        )
                        Text(
                            text = pausedTimeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = secondaryColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(
                        text = metadata.songName.ifBlank { stringResource(R.string.app_name) },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).then(marquee),
                    )
                }
            } else {
                val subtitleText = remember(metadata.artistName, pausedTimeText) {
                    when {
                        pausedTimeText != null && metadata.artistName.isNotBlank() ->
                            "$pausedTimeText · ${metadata.artistName}"
                        pausedTimeText != null -> pausedTimeText
                        else -> metadata.artistName
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = metadata.songName.ifBlank { stringResource(R.string.app_name) },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = marquee,
                    )
                    if (subtitleText.isNotBlank()) {
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = marquee,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(4.dp))
        MochiMiniPlayPauseButton(
            isPlaying = metadata.isPlaying,
            isLoading = metadata.isLoading || metadata.isBuffering,
            contentColor = contentColor,
            iconSizeDp = if (inline) 20 else 22,
            pausedFraction = pausedFraction,
            onClick = { onPlayPauseState.value.invoke() },
        )
    }
}

@Composable
private fun MochiMiniArtwork(
    artwork: Any?,
    songName: String,
    containerColor: Color,
    iconTint: Color,
    sizeDp: Int,
    iconSizeDp: Int,
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        if (artwork != null && artwork != R.drawable.carga) {
            val context = LocalContext.current
            val request = remember(context, artwork) {
                ImageRequest.Builder(context)
                    .data(artwork)
                    .size(108)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = songName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(iconSizeDp.dp),
            )
        }
    }
}

@Composable
private fun MochiMiniPlayPauseButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    contentColor: Color,
    iconSizeDp: Int,
    pausedFraction: Float = 0f,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = 20.dp),
                role = Role.Button,
                onClickLabel = stringResource(if (isPlaying) R.string.cd_pause else R.string.cd_play),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (!isPlaying && !isLoading && pausedFraction > 0f) {
            MochiProgressRing(
                progress = pausedFraction,
                size = 32.dp,
                strokeWidth = 2.dp,
                color = contentColor.copy(alpha = 0.72f),
                trackColor = contentColor.copy(alpha = 0.14f),
            )
        }
        if (isLoading) {
            PlayerLoadingDots(
                color = contentColor,
                dotSize = 4.dp,
                spaceBetween = 2.dp,
            )
        } else {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = { PlayEnterTransition togetherWith PlayExitTransition },
                label = "mochiPlayPause",
            ) { playing ->
                Icon(
                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(if (playing) R.string.cd_pause else R.string.cd_play),
                    tint = contentColor,
                    modifier = Modifier.size(iconSizeDp.dp),
                )
            }
        }
    }
}
