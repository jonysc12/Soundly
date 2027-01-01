package com.soundly.ui.componentes

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp as lerpFloat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudHomeSection
import com.soundly.cloud.ResultType
import com.soundly.data.model.Album
import com.soundly.feature.home.HomeViewModel
import com.soundly.feature.home.ShimmerItemOverlay
import com.soundly.feature.library.components.MediaMenuAnchor
import com.soundly.feature.library.components.MediaPreviewBacking
import com.soundly.feature.library.components.mediaItemClickable
import com.soundly.ui.componentes.listas.Cancion
import com.soundly.ui.componentes.listas.HomeItemCancion
import com.soundly.ui.navigation.LocalBackStackCoordinator
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.hasCachedCover
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.recordContainerCacheKey
import com.soundly.ui.navigation.rememberScopedContainerKey
import com.soundly.ui.navigation.rememberStableCoverRequest
import com.soundly.ui.theme.LocalVisualEffects
import com.soundly.ui.theme.SoundlyMochiSurface
import com.soundly.ui.theme.rememberSoundlyBackdrop
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private val DECK_CARD_SHAPE = RoundedCornerShape(28.dp)
private val DECK_SPINE_SHAPE = RoundedCornerShape(50)
private val LEGACY_ALBUM_CARD_SHAPE = RoundedCornerShape(33.dp)
private val ALBUM_CAROUSEL_CARD_SHAPE = RoundedCornerShape(30.dp)

/** Anchos de reposo de la tarjeta (dp): por debajo del menor no hay texto; desde el mayor, el diseño completo. */
private const val CAROUSEL_MINI_WIDTH_DP = 90f
private const val CAROUSEL_EDITORIAL_WIDTH_DP = 168f

/** Desde este ancho la portada plegada es un cuadrado centrado; más estrecha, llena la tarjeta. */
private const val CAROUSEL_MINI_COVER_MIN_WIDTH_DP = 74f

private fun carouselEditorialProgress(widthDp: Float, focus: Float): Float {
    val widthProgress = ((widthDp - CAROUSEL_MINI_WIDTH_DP) / (CAROUSEL_EDITORIAL_WIDTH_DP - CAROUSEL_MINI_WIDTH_DP))
        .coerceIn(0f, 1f)
    return (widthProgress * focus).coerceIn(0f, 1f)
}

private fun carouselCollapsedAlpha(editorialProgress: Float): Float =
    (1f - editorialProgress * 1.45f).coerceIn(0f, 1f)

private fun carouselEditorialAlpha(editorialProgress: Float): Float =
    ((editorialProgress - 0.16f) / 0.84f).coerceIn(0f, 1f)

private fun editorialCoverTilt(focus: Float): Float = lerpFloat(-2.5f, -7.5f, focus)

/** Mide la portada plegada según el ancho disponible, sin componer por cada ancho. */
private fun Modifier.collapsedCarouselCover(): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    if (width >= CAROUSEL_MINI_COVER_MIN_WIDTH_DP * density) {
        val side = (width - 20.dp.roundToPx()).coerceIn(48.dp.roundToPx(), 82.dp.roundToPx())
        val placeable = measurable.measure(Constraints.fixed(side, side))
        layout(width, height) { placeable.place((width - side) / 2, (height - side) / 2) }
    } else {
        val pad = 5.dp.roundToPx()
        val placeable = measurable.measure(
            Constraints.fixed((width - 2 * pad).coerceAtLeast(0), (height - 2 * pad).coerceAtLeast(0))
        )
        layout(width, height) { placeable.place(pad, pad) }
    }
}

private suspend fun resolveAlbumAccentColor(
    context: android.content.Context,
    coverModel: Any?,
    albumId: Long,
    coverUrlKey: String?,
    bitmap: Bitmap,
    viewModel: HomeViewModel?
): Color? {
    if (!coverUrlKey.isNullOrEmpty()) {
        CloudPaletteColorCache.get(coverUrlKey)?.let {
            return it.takeIf { c -> c != Color.Transparent }
        }
    }
    val color = when {
        bitmap.config == Bitmap.Config.HARDWARE && coverModel != null ->
            extractVibrantColorFromModelCached(context, coverModel, coverUrlKey) ?: Color.Transparent
        viewModel != null ->
            viewModel.getDominantColor(albumId, bitmap)
        else ->
            extractVibrantColorCached(coverUrlKey, bitmap) ?: Color.Transparent
    }
    return color.takeIf { it != Color.Transparent }
}

@Composable
private fun TiltedAlbumArtworkStage(
    coverRequest: ImageRequest,
    coverModel: Any?,
    contentDescription: String?,
    palette: SoundlyShowcasePalette,
    accentColor: Color,
    coverSize: Dp,
    cornerRadius: Dp,
    focusProgress: () -> Float,
    modifier: Modifier = Modifier,
    isImageLoading: Boolean = false,
    hasCache: Boolean = false,
    onLoading: () -> Unit = {},
    onError: () -> Unit = {},
    onSuccess: (AsyncImagePainter.State.Success) -> Unit = {},
    previewTitle: String = ""
) {
    val coverShape = remember(cornerRadius) {
        if (cornerRadius == 16.dp) MINI_COVER_SHAPE_16 else RoundedCornerShape(cornerRadius)
    }
    val isInspection = LocalInspectionMode.current
    val rimBrush = remember(palette.coverRimStart) {
        createHalfFadeBorderBrush(
            startColor = palette.coverRimStart,
            midColor = palette.coverRimStart.copy(alpha = palette.coverRimStart.alpha * 0.25f),
            midStop = 0.38f,
            fadeStop = 0.56f
        )
    }
    val vinylSize = coverSize * 0.84f
    val vinylTint = remember(accentColor, palette.playButtonBackground) {
        lerp(accentColor, palette.playButtonBackground, 0.25f)
    }
    val fallbackPainter = rememberCargaPainter()

    Box(
        modifier = modifier.size(width = coverSize + 20.dp, height = coverSize + 12.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        Spacer(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(vinylSize)
                .graphicsLayer {
                    val focus = focusProgress()
                    translationX = (1f - focus) * 22.dp.toPx()
                    translationY = 2.dp.toPx()
                    alpha = focus
                    rotationZ = editorialCoverTilt(focus) * 1.6f * focus
                }
                .drawWithCache {
                    val radius = size.minDimension / 2f
                    val grooveStroke = Stroke(width = 0.9.dp.toPx())
                    val discColor = palette.vinylDiscColor
                    val grooveColor = palette.vinylGrooveColor
                    val centerBg = palette.cardBackground
                    onDrawBehind {
                        drawCircle(color = discColor, radius = radius)
                        drawCircle(color = grooveColor, radius = radius * 0.82f, style = grooveStroke)
                        drawCircle(color = grooveColor, radius = radius * 0.64f, style = grooveStroke)
                        drawCircle(color = vinylTint, radius = radius * 0.34f)
                        drawCircle(color = centerBg, radius = radius * 0.11f)
                    }
                }
        )

        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(coverSize)
                .graphicsLayer {
                    rotationZ = editorialCoverTilt(focusProgress())
                }
                .clip(coverShape)
                .background(palette.coverPlaceholderBg)
                .border(1.dp, rimBrush, coverShape)
        ) {
            if (isInspection && coverModel == null) {
                PreviewArtworkSleeve(
                    title = previewTitle,
                    accentColor = accentColor,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                AsyncImage(
                    model = coverRequest,
                    contentDescription = contentDescription,
                    placeholder = if (hasCache) null else fallbackPainter,
                    error = fallbackPainter,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onLoading = { onLoading() },
                    onError = { onError() },
                    onSuccess = onSuccess
                )
                ShimmerItemOverlay(
                    visible = isImageLoading,
                    shape = coverShape,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
fun CloudHomeCarouselSection(
    section: CloudHomeSection,
    viewModel: HomeViewModel,
    onItemClick: (CloudHomeItem) -> Unit
) {
    val listState = rememberLazyListState()
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val hostActive = LocalDetailHeaderHostActive.current
    val backStackCoordinator = LocalBackStackCoordinator.current
    // Auto-scroll every 5 seconds only when screen is resumed, Home tab is active, no overlay is open, and user is not scrolling
    LaunchedEffect(section.items, listState, hostActive, backStackCoordinator) {
        if (section.items.size > 1) {
            snapshotFlow { isResumed && hostActive && !backStackCoordinator.isOverlayActive && !listState.isScrollInProgress }
                .distinctUntilChanged()
                .collectLatest { canAutoScroll ->
                    if (canAutoScroll) {
                        while (true) {
                            delay(5000L)
                            val nextIndex = (listState.firstVisibleItemIndex + 1) % section.items.size
                            listState.animateScrollToItem(nextIndex)
                        }
                    }
                }
        }
    }

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(
            text = section.title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
        )

        Box(modifier = Modifier.fillMaxWidth().height(80.dp)) {
            val windowInfo = LocalWindowInfo.current
            val density = LocalDensity.current
            val itemWidth = remember(windowInfo, density) {
                val screenWidth = with(density) { windowInfo.containerSize.width.toDp() }
                (screenWidth - 48.dp) / 2
            }

            LazyRow(
                state = listState,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    items = section.items,
                    key = { it.id + it.title },
                    contentType = { "cloud_quick_pick_item" }
                ) { item ->
                    val cancion = remember(item.thumbnailUrl, item.title, item.subtitle) {
                        Cancion(
                            caratulaUri = Uri.parse(item.thumbnailUrl),
                            titulo = item.title,
                            artista = item.subtitle
                        )
                    }

                    val itemKey = if (item.opensDetailScreen()) {
                        rememberScopedContainerKey(null, "quick_pick_${item.id}")
                    } else {
                        null
                    }
                    val handleItemClick = remember(item, onItemClick) { { onItemClick(item) } }
                    Box(modifier = Modifier.width(itemWidth)) {
                        HomeItemCancion(
                            cancion = cancion,
                            onClick = handleItemClick,
                            actionItem = item,
                            transitionKey = itemKey
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeAlbumCarouselItem(
    album: Album,
    artUri: Uri,
    viewModel: HomeViewModel? = null,
    modifier: Modifier = Modifier,
    onPlayClick: () -> Unit = {},
    selectedIndex: Int = 0,
    currentIndex: Int = 0,
    transitionKey: String? = null,
    useLegacyDesign: Boolean = false
) {
    if (useLegacyDesign) {
        LegacyDarkAlbumCardContent(
            album = album,
            artUri = artUri,
            viewModel = viewModel,
            modifier = modifier,
            onPlayClick = onPlayClick,
            transitionKey = transitionKey,
            showFooter = currentIndex == selectedIndex,
            useFrostedPlayShape = true
        )
        return
    }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val isInspection = LocalInspectionMode.current
    val resolvedKey = rememberScopedContainerKey(
        transitionKey,
        "carousel-album-${album.id}-${album.name.hashCode()}"
    )
    val coverModel = remember(artUri) {
        artUri.takeIf { it != Uri.EMPTY && it.toString() != "file:///android_asset/carga" }
    }
    val coverUrlKey = remember(coverModel) { coverModel?.toString() }
    var accentColor by remember(album.id, coverUrlKey) {
        mutableStateOf(
            coverUrlKey?.let { CloudPaletteColorCache.get(it) }
                ?: if (isInspection && coverModel == null) previewAccentColorForTitle(album.name) else Color.Transparent
        )
    }

    val imageRequest = rememberStableCoverRequest(
        model = coverModel ?: artUri,
        containerKey = resolvedKey,
        targetSizePx = 360
    )
    val hasCache = imageRequest.placeholderMemoryCacheKey != null || hasCachedCover(coverModel ?: artUri, resolvedKey)
    var isImageLoading by remember(artUri) { mutableStateOf(!hasCache && coverModel != null) }

    val isExpanded = currentIndex == selectedIndex
    val focusState = animateFloatAsState(
        targetValue = if (isExpanded) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.74f,
            stiffness = 310f
        ),
        label = "albumCarouselFocus"
    )
    val focusPalette = rememberSoundlyShowcaseFocusPalette(accentColor)
    val palette = focusPalette.focused
    val cardShape = ALBUM_CAROUSEL_CARD_SHAPE
    val miniRimBrush = remember(palette.coverRimStart) {
        createHalfFadeBorderBrush(
            startColor = palette.coverRimStart,
            midColor = palette.coverRimStart.copy(alpha = palette.coverRimStart.alpha * 0.25f),
            midStop = 0.38f,
            fadeStop = 0.56f
        )
    }

    val handleLoading: () -> Unit = remember(hasCache, coverModel) {
        { if (!hasCache && coverModel != null) isImageLoading = true }
    }
    val handleError: () -> Unit = remember { { isImageLoading = false } }
    val handleSuccess: (AsyncImagePainter.State.Success) -> Unit = remember(context, coverModel, resolvedKey, album.id, coverUrlKey, viewModel, scope) {
        { result ->
            isImageLoading = false
            recordContainerCacheKey(resolvedKey, result.result.memoryCacheKey, coverModel)
            val bitmap = (result.result.drawable as? BitmapDrawable)?.bitmap
            if (bitmap != null) {
                scope.launch {
                    resolveAlbumAccentColor(context, coverModel, album.id, coverUrlKey, bitmap, viewModel)?.let {
                        accentColor = it
                    }
                }
            }
        }
    }

    // El ancho cambia en cada fotograma mientras el carrusel se mueve. Se guarda como estado y se lee al medir y
    // al dibujar: componer (o subcomponer) la tarjeta por cada píxel era lo más caro del desplazamiento.
    // El valor inicial es el del reposo, así la primera composición ya acierta qué partes hacen falta.
    val density = LocalDensity.current
    val widthDp = remember { mutableFloatStateOf(if (isExpanded) CAROUSEL_EDITORIAL_WIDTH_DP else CAROUSEL_MINI_WIDTH_DP) }
    val focusProgress: () -> Float = remember(focusState) { { focusState.value } }
    val editorialProgress: () -> Float = remember(focusState) {
        { carouselEditorialProgress(widthDp.floatValue, focusState.value) }
    }
    val showCollapsed by remember(editorialProgress) {
        derivedStateOf { carouselCollapsedAlpha(editorialProgress()) > 0.01f }
    }
    val showEditorial by remember(editorialProgress) {
        derivedStateOf { carouselEditorialAlpha(editorialProgress()) > 0.01f }
    }
    val playEnabled by remember(editorialProgress) {
        derivedStateOf { carouselEditorialAlpha(editorialProgress()) > 0.35f }
    }

    Box(
        modifier = modifier
            .containerTransformSource(
                key = resolvedKey,
                cornerRadius = 30.dp,
                coverModel = coverModel
            )
            .onSizeChanged { widthDp.floatValue = it.width / density.density }
            .clip(cardShape)
            .showcaseFocusSurface(
                palette = focusPalette,
                cornerRadius = 30.dp,
                midStop = 0.30f,
                fadeStop = 0.52f,
                focus = focusProgress,
            )
            .fillMaxSize()
    ) {
        val resolvedAccent = accentColor.takeIf { it != Color.Transparent }
            ?: MaterialTheme.colorScheme.primary

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = ((size.width / this.density - 6f) / 30f).coerceIn(0f, 1f) }
                .drawWithCache {
                    val glowRadius = size.maxDimension * 0.72f
                    val glowBrush = Brush.radialGradient(
                        colors = listOf(focusPalette.focused.accentGlow, Color.Transparent),
                        center = Offset.Zero,
                        radius = glowRadius
                    )
                    val restGlow = focusPalette.rest.accentGlow.alpha / focusPalette.focused.accentGlow.alpha
                    onDrawBehind {
                        val editorial = editorialProgress()
                        translate(
                            left = lerpFloat(size.width * 0.50f, size.width * 0.76f, editorial),
                            top = lerpFloat(size.height * 0.48f, size.height * 0.28f, editorial)
                        ) {
                            drawCircle(
                                brush = glowBrush,
                                center = Offset.Zero,
                                radius = glowRadius,
                                alpha = lerpFloat(restGlow, 1f, focusProgress()).coerceIn(0f, 1f)
                            )
                        }
                    }
                }
        ) {
            if (showCollapsed) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val collapsed = carouselCollapsedAlpha(editorialProgress())
                            alpha = collapsed
                            val scale = lerpFloat(1f, 1.05f, 1f - collapsed)
                            scaleX = scale
                            scaleY = scale
                        }
                ) {
                    // Una sola portada para los dos tamaños: al cruzar los 74 dp cambian la medida y el recorte,
                    // pero la imagen no se vuelve a crear.
                    CoverArtworkImage(
                        coverRequest = imageRequest,
                        coverModel = coverModel,
                        contentDescription = album.name,
                        previewTitle = album.name,
                        accentColor = resolvedAccent,
                        shape = RectangleShape,
                        isImageLoading = isImageLoading,
                        hasCache = hasCache,
                        modifier = Modifier
                            .collapsedCarouselCover()
                            .graphicsLayer {
                                val mini = widthDp.floatValue >= CAROUSEL_MINI_COVER_MIN_WIDTH_DP
                                rotationZ = if (mini) lerpFloat(-4.5f, -7f, focusProgress()) else 0f
                                shape = if (mini) MINI_COVER_SHAPE_16 else COVER_SHAPE_24
                                clip = true
                            }
                            .drawWithCache {
                                val strokePx = 1.dp.toPx()
                                val inset = strokePx / 2f
                                val rimSize = Size(
                                    (size.width - strokePx).coerceAtLeast(0f),
                                    (size.height - strokePx).coerceAtLeast(0f)
                                )
                                val rimCorner = CornerRadius(16.dp.toPx() - inset)
                                val rimStroke = Stroke(strokePx)
                                onDrawWithContent {
                                    drawContent()
                                    if (widthDp.floatValue >= CAROUSEL_MINI_COVER_MIN_WIDTH_DP) {
                                        drawRoundRect(
                                            brush = miniRimBrush,
                                            topLeft = Offset(inset, inset),
                                            size = rimSize,
                                            cornerRadius = rimCorner,
                                            style = rimStroke
                                        )
                                    }
                                }
                            },
                        onLoading = handleLoading,
                        onError = handleError,
                        onSuccess = handleSuccess
                    )
                }
            }

            if (showEditorial) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = carouselEditorialAlpha(editorialProgress()) }
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(106.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .graphicsLayer {
                                    translationY = (1f - carouselEditorialAlpha(editorialProgress())) * 8.dp.toPx()
                                },
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MediaTypeBadge(
                                label = stringResource(R.string.widget_badge_album).uppercase(),
                                icon = Icons.Rounded.Album,
                                palette = palette
                            )
                            if (album.songCount > 0) {
                                Text(
                                    text = pluralStringResource(R.plurals.search_count_tracks, album.songCount, album.songCount),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                    color = palette.subtitleColor
                                )
                            }
                        }

                        TiltedAlbumArtworkStage(
                            coverRequest = imageRequest,
                            coverModel = coverModel,
                            contentDescription = album.name,
                            palette = palette,
                            accentColor = resolvedAccent,
                            coverSize = 82.dp,
                            cornerRadius = 16.dp,
                            focusProgress = focusProgress,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 2.dp),
                            isImageLoading = isImageLoading,
                            hasCache = hasCache,
                            onLoading = handleLoading,
                            onError = handleError,
                            onSuccess = handleSuccess,
                            previewTitle = album.name
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer {
                                    translationY = (1f - carouselEditorialAlpha(editorialProgress())) * 14.dp.toPx()
                                },
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = album.name,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 16.sp,
                                    lineHeight = 19.sp
                                ),
                                color = palette.titleColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = album.artist,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                color = palette.subtitleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        ShowcasePlayCircleButton(
                            palette = palette,
                            onClick = onPlayClick,
                            size = 42.dp,
                            enabled = playEnabled,
                            haloProgress = focusProgress,
                            modifier = Modifier.graphicsLayer {
                                val s = lerpFloat(0.76f, 1f, carouselEditorialAlpha(editorialProgress()))
                                scaleX = s
                                scaleY = s
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LegacyDarkAlbumCardContent(
    album: Album,
    artUri: Uri,
    viewModel: HomeViewModel?,
    modifier: Modifier,
    onPlayClick: () -> Unit,
    transitionKey: String?,
    showFooter: Boolean,
    useFrostedPlayShape: Boolean
) {
    var dominantColor by remember { mutableStateOf(Color.Black) }
    val scope = rememberCoroutineScope()
    val coverModel = remember(artUri) {
        artUri.takeIf { it != Uri.EMPTY && it.toString() != "file:///android_asset/carga" }
    }
    val imageRequest = rememberStableCoverRequest(
        model = coverModel ?: artUri,
        containerKey = transitionKey,
        targetSizePx = 420
    )
    val hasCache = imageRequest.placeholderMemoryCacheKey != null || hasCachedCover(coverModel ?: artUri, transitionKey)
    var isImageLoading by remember(artUri) { mutableStateOf(!hasCache) }
    val fallbackPainter = rememberCargaPainter()
    // Solo la tarjeta que muestra el botón de vidrio captura su carátula; el resto no paga la capa extra.
    val artworkBackdrop = rememberSoundlyBackdrop(
        background = Color.Black,
        enabled = showFooter && useFrostedPlayShape,
    )

    Box(
        modifier = modifier
            .containerTransformSource(
                key = transitionKey,
                cornerRadius = 33.dp,
                coverModel = coverModel
            )
            .clip(LEGACY_ALBUM_CARD_SHAPE)
            .background(Color.Black)
            .fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .mochiBackdropSource(artworkBackdrop)
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                placeholder = if (hasCache) null else fallbackPainter,
                error = fallbackPainter,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onLoading = { if (!hasCache) isImageLoading = true },
                onError = { isImageLoading = false },
                onSuccess = { result ->
                    isImageLoading = false
                    recordContainerCacheKey(transitionKey, result.result.memoryCacheKey, coverModel)
                    val bitmap = (result.result.drawable as? BitmapDrawable)?.bitmap
                    if (bitmap != null) {
                        scope.launch {
                            dominantColor = if (viewModel != null) {
                                viewModel.getDominantColor(album.id, bitmap)
                            } else {
                                Color.DarkGray
                            }
                        }
                    }
                }
            )
            ShimmerItemOverlay(
                visible = isImageLoading,
                shape = LEGACY_ALBUM_CARD_SHAPE,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val color = dominantColor
                        val brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                color.copy(alpha = 0.2f),
                                color.copy(alpha = 0.8f)
                            )
                        )
                        onDrawBehind {
                            drawRect(brush = brush)
                        }
                    }
            )
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Icon(
                imageVector = Icons.Default.Album,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.75f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(20.dp)
                    .size(24.dp)
            )

            if (showFooter) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val typo = MaterialTheme.typography
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = album.name,
                            style = typo.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = album.artist,
                            style = typo.bodyMedium.copy(fontSize = 14.sp),
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val playShape = if (useFrostedPlayShape) {
                        MaterialShapes.Square.toShape()
                    } else {
                        RoundedCornerShape(16.dp)
                    }
                    val visualEffects = LocalVisualEffects.current
                    val playGlyph: @Composable () -> Unit = {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    if (useFrostedPlayShape && visualEffects?.isBlurActive != false) {
                        val tint = if (dominantColor == Color.Black) {
                            Color(0xFF666666).copy(alpha = 0.45f)
                        } else {
                            dominantColor.copy(alpha = 0.45f)
                        }
                        SoundlyMochiSurface(
                            modifier = Modifier
                                .size(48.dp)
                                .clickable(onClick = onPlayClick),
                            shape = playShape,
                            cornerRadius = 16.dp,
                            surfaceColor = tint,
                            isDark = MochiTheme.colorScheme.isDark,
                            backdrop = artworkBackdrop,
                            forceFrosted = false,
                            tint = tint,
                            borderAlpha = 0.14f,
                            contentAlignment = Alignment.Center,
                        ) {
                            playGlyph()
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(playShape)
                                .background(Color.White.copy(alpha = 0.25f), playShape)
                                .clickable(onClick = onPlayClick)
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            playGlyph()
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CloudAlbumCard(
    album: Album,
    artUri: Uri,
    viewModel: HomeViewModel? = null,
    modifier: Modifier = Modifier,
    onPlayClick: () -> Unit = {},
    transitionKey: String? = null
) {
    LegacyDarkAlbumCardContent(
        album = album,
        artUri = artUri,
        viewModel = viewModel,
        modifier = modifier,
        onPlayClick = onPlayClick,
        transitionKey = transitionKey,
        showFooter = true,
        useFrostedPlayShape = false
    )
}

@Immutable
private data class DeckCardPose(
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
    val rotationZ: Float,
    val alpha: Float
)

private val DeckDepthScales = floatArrayOf(1f, 0.935f, 0.87f, 0.805f, 0.755f)
private val DeckDepthPeeksDp = floatArrayOf(0f, 15f, 29f, 41f, 48f)
private val DeckDepthOffsetsYDp = floatArrayOf(-3f, 4f, 9f, 13f, 17f)
private val DeckDepthRotationsDeg = floatArrayOf(0f, 2.6f, 5.0f, 7.2f, 9.0f)
private val DeckDepthAlphas = floatArrayOf(1f, 0.98f, 0.92f, 0.80f, 0f)

private fun resolveDeckPoseForDepth(
    depth: Float,
    cardWidthPx: Float,
    density: Density
): DeckCardPose {
    val clamped = depth.coerceIn(0f, 4f)
    val low = clamped.toInt().coerceIn(0, 3)
    val high = (low + 1).coerceIn(0, 4)
    val fraction = (clamped - low).coerceIn(0f, 1f)

    val scale = lerpFloat(DeckDepthScales[low], DeckDepthScales[high], fraction)
    val peekDp = lerpFloat(DeckDepthPeeksDp[low], DeckDepthPeeksDp[high], fraction)
    val yDp = lerpFloat(DeckDepthOffsetsYDp[low], DeckDepthOffsetsYDp[high], fraction)
    val rot = lerpFloat(DeckDepthRotationsDeg[low], DeckDepthRotationsDeg[high], fraction)
    val alpha = lerpFloat(DeckDepthAlphas[low], DeckDepthAlphas[high], fraction)

    return with(density) {
        DeckCardPose(
            scale = scale,
            translationX = ((1f - scale) * cardWidthPx * 0.5f) + peekDp.dp.toPx(),
            translationY = yDp.dp.toPx(),
            rotationZ = rot,
            alpha = alpha
        )
    }
}

@Composable
private fun DeckCollectorArtworkStage(
    coverRequest: ImageRequest,
    coverModel: Any?,
    albumTitle: String,
    palette: SoundlyShowcasePalette,
    accentColor: Color,
    coverSize: Dp,
    motion: () -> DeckRenderCardSpec,
    isImageLoading: Boolean,
    hasCache: Boolean,
    modifier: Modifier = Modifier,
    onLoading: () -> Unit = {},
    onError: () -> Unit = {},
    onSuccess: (AsyncImagePainter.State.Success) -> Unit = {}
) {
    val coverShape = TILTED_TILE_SHAPE_18
    val rimBrush = remember(palette.coverRimStart) {
        createHalfFadeBorderBrush(
            startColor = palette.coverRimStart,
            midColor = palette.coverRimStart.copy(alpha = palette.coverRimStart.alpha * 0.25f),
            midStop = 0.38f,
            fadeStop = 0.56f
        )
    }
    val vinylSize = coverSize * 0.84f
    val vinylTint = remember(accentColor, palette.playButtonBackground) {
        lerp(accentColor, palette.playButtonBackground, 0.24f)
    }

    Box(
        modifier = modifier.size(width = coverSize + 18.dp, height = coverSize + 14.dp),
        contentAlignment = Alignment.BottomStart
    ) {
        Spacer(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(vinylSize)
                .graphicsLayer {
                    val spec = motion()
                    translationX = -(1f - spec.activeWeight) * 18.dp.toPx()
                    translationY = 4.dp.toPx()
                    alpha = 0.30f + 0.70f * spec.activeWeight
                    rotationZ = spec.vinylSpinDeg
                }
                .drawWithCache {
                    val radius = size.minDimension / 2f
                    val grooveStroke = Stroke(width = 0.9.dp.toPx())
                    val discColor = palette.vinylDiscColor
                    val grooveColor = palette.vinylGrooveColor
                    val centerBg = palette.cardBackground
                    onDrawBehind {
                        drawCircle(color = discColor, radius = radius)
                        drawCircle(color = grooveColor, radius = radius * 0.82f, style = grooveStroke)
                        drawCircle(color = grooveColor, radius = radius * 0.64f, style = grooveStroke)
                        drawCircle(color = vinylTint, radius = radius * 0.34f)
                        drawCircle(color = centerBg, radius = radius * 0.11f)
                    }
                }
        )

        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .size(coverSize)
                .graphicsLayer {
                    val spec = motion()
                    rotationZ = lerpFloat(-1.5f, -4.5f, spec.activeWeight) + spec.dragTiltOffset
                }
                .clip(coverShape)
                .background(palette.coverPlaceholderBg)
                .border(1.dp, rimBrush, coverShape)
        ) {
            CoverArtworkImage(
                coverRequest = coverRequest,
                coverModel = coverModel,
                contentDescription = albumTitle,
                previewTitle = albumTitle,
                accentColor = accentColor,
                shape = coverShape,
                isImageLoading = isImageLoading,
                hasCache = hasCache,
                modifier = Modifier.fillMaxSize(),
                onLoading = onLoading,
                onError = onError,
                onSuccess = onSuccess
            )
        }
    }
}

@Composable
private fun DeckBackingSleevePlate(
    accentColor: Color,
    pose: () -> DeckCardPose,
    cardWidth: Dp,
    cardHeight: Dp,
    cardWidthPx: Float,
    cardHeightPx: Float
) {
    val palette = rememberSoundlyShowcasePalette(
        accentColor = accentColor,
        focusFraction = 0.15f,
        animateAccent = false,
    )
    val cardShape = DECK_CARD_SHAPE
    val borderBrush = remember(palette.cardBorderStart, palette.cardBorderMid, cardWidthPx, cardHeightPx) {
        createHalfFadeBorderBrush(
            startColor = palette.cardBorderStart,
            midColor = palette.cardBorderMid,
            midStop = 0.34f,
            fadeStop = 0.56f,
            startOffset = Offset(cardWidthPx, 0f),
            endOffset = Offset(0f, cardHeightPx)
        )
    }

    Box(
        modifier = Modifier
            .size(width = cardWidth, height = cardHeight)
            .graphicsLayer { applyDeckPose(pose()) }
            .clip(cardShape)
            .background(palette.cardBackground)
            .border(1.dp, borderBrush, cardShape)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp)
                .width(3.5.dp)
                .height(44.dp)
                .clip(DECK_SPINE_SHAPE)
                .background(accentColor.copy(alpha = 0.42f))
        )
    }
}

private fun GraphicsLayerScope.applyDeckPose(pose: DeckCardPose) {
    scaleX = pose.scale
    scaleY = pose.scale
    translationX = pose.translationX
    translationY = pose.translationY
    rotationZ = pose.rotationZ
    alpha = pose.alpha
}

private fun deckContentAlpha(activeWeight: Float): Float = ((activeWeight - 0.14f) / 0.86f).coerceIn(0f, 1f)

/** [motion] se lee solo en las capas y al dibujar: arrastrar el mazo no recompone ninguna tarjeta. */
@Composable
private fun StackedAlbumDeckCard(
    item: CloudHomeItem,
    index: Int,
    totalCount: Int,
    viewModel: HomeViewModel?,
    motion: () -> DeckRenderCardSpec,
    transformOrigin: TransformOrigin,
    isFrontInteractive: Boolean,
    isPeekClickable: Boolean,
    cardWidth: Dp,
    cardHeight: Dp,
    transitionKey: String?,
    onOpenItem: () -> Unit,
    onPeekTap: () -> Unit,
    onAccentResolved: (Color) -> Unit = {},
    onPlayItem: (() -> Unit)? = null,
    onMenuAt: ((Rect?) -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val isInspection = LocalInspectionMode.current
    val coverModel = remember(item.thumbnailUrl) {
        item.thumbnailUrl.ifEmpty { null }
    }
    val resolvedKey = if (item.opensDetailScreen()) {
        rememberScopedContainerKey(null, "cloud_mixed_album_${item.id}")
    } else {
        transitionKey
    }
    var accentColor by remember(item.id, coverModel) {
        mutableStateOf(
            coverModel?.let { CloudPaletteColorCache.get(it) }
                ?: if (isInspection && coverModel == null) previewAccentColorForTitle(item.title) else Color.Transparent
        )
    }
    val resolvedAccent = accentColor.takeIf { it != Color.Transparent }
        ?: MaterialTheme.colorScheme.primary

    LaunchedEffect(resolvedAccent) {
        onAccentResolved(resolvedAccent)
    }

    val openWithContainer = remember(resolvedKey, coverModel, onOpenItem) {
        {
            if (resolvedKey != null) markContainerTransformTap(resolvedKey, coverModel)
            onOpenItem()
        }
    }

    val imageRequest = rememberStableCoverRequest(
        model = coverModel ?: R.drawable.carga,
        containerKey = resolvedKey,
        targetSizePx = 360
    )
    val hasCache = imageRequest.placeholderMemoryCacheKey != null || hasCachedCover(coverModel ?: R.drawable.carga, resolvedKey)
    var isImageLoading by remember(item.thumbnailUrl) { mutableStateOf(!hasCache && coverModel != null) }

    val focusPalette = rememberSoundlyShowcaseFocusPalette(accentColor)
    val palette = focusPalette.focused
    val cardShape = DECK_CARD_SHAPE
    val isCompactCard = cardWidth < 292.dp
    val coverSize = if (isCompactCard) 90.dp else (cardHeight - 92.dp).coerceIn(92.dp, 112.dp)
    val horizontalPad = if (isCompactCard) 13.dp else 16.dp
    val contentGap = if (isCompactCard) 11.dp else 14.dp

    val deckAnchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(28.dp)) }
    Box(
        modifier = Modifier
            .size(width = cardWidth, height = cardHeight)
            .graphicsLayer {
                applyDeckPose(motion().pose)
                this.transformOrigin = transformOrigin
            }
            .then(if (isFrontInteractive) deckAnchor.modifier else Modifier)
            .then(
                if (isFrontInteractive) {
                    Modifier.containerTransformSource(
                        key = resolvedKey,
                        cornerRadius = 28.dp,
                        coverModel = coverModel
                    )
                } else {
                    Modifier
                }
            )
            .clip(cardShape)
            .showcaseFocusSurface(
                palette = focusPalette,
                cornerRadius = 28.dp,
                midStop = 0.34f,
                fadeStop = 0.56f,
                mirrored = true,
                focus = { motion().activeWeight },
            )
            .then(
                when {
                    isFrontInteractive -> Modifier.mediaItemClickable(
                        item = item,
                        anchor = deckAnchor,
                        onClick = openWithContainer,
                        onMenuAt = onMenuAt
                    )
                    isPeekClickable -> Modifier.clickable(onClick = onPeekTap)
                    else -> Modifier
                }
            )
    ) {
        val spineGlowColor = resolvedAccent.copy(alpha = if (palette.isDark) 0.22f else 0.14f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val coverGlow = Offset(size.width * 0.25f, size.height * 0.50f)
                    val coverRadius = size.maxDimension * 0.64f
                    val restGlow = focusPalette.rest.accentGlow.alpha / focusPalette.focused.accentGlow.alpha
                    val coverBrush = Brush.radialGradient(
                        colors = listOf(focusPalette.focused.accentGlow, Color.Transparent),
                        center = coverGlow,
                        radius = coverRadius
                    )
                    val spineGlow = Offset(size.width * 0.96f, size.height * 0.50f)
                    val spineRadius = size.height * 0.78f
                    val spineBrush = Brush.radialGradient(
                        colors = listOf(spineGlowColor, Color.Transparent),
                        center = spineGlow,
                        radius = spineRadius
                    )
                    onDrawBehind {
                        val weight = motion().activeWeight
                        drawCircle(
                            brush = coverBrush,
                            center = coverGlow,
                            radius = coverRadius,
                            alpha = (lerpFloat(restGlow, 1f, weight) * (0.28f + 0.72f * weight)).coerceIn(0f, 1f)
                        )
                        drawCircle(brush = spineBrush, center = spineGlow, radius = spineRadius)
                    }
                }
        ) {
            // Vertical collector tab along the right edge so stacked cards peeking behind show distinct album spines
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp)
                    .width(3.5.dp)
                    .height(52.dp)
                    .drawBehind {
                        drawRoundRect(
                            color = resolvedAccent.copy(
                                alpha = lerpFloat(0.75f, 0.20f, deckContentAlpha(motion().activeWeight))
                            ),
                            cornerRadius = CornerRadius(size.minDimension / 2f)
                        )
                    }
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = deckContentAlpha(motion().activeWeight) }
                    .padding(horizontal = horizontalPad, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(contentGap)
            ) {
                DeckCollectorArtworkStage(
                    coverRequest = imageRequest,
                    coverModel = coverModel,
                    albumTitle = item.title,
                    palette = palette,
                    accentColor = resolvedAccent,
                    coverSize = coverSize,
                    motion = motion,
                    isImageLoading = isImageLoading,
                    hasCache = hasCache,
                    onLoading = { if (!hasCache && coverModel != null) isImageLoading = true },
                    onError = { isImageLoading = false },
                    onSuccess = { state ->
                        isImageLoading = false
                        recordContainerCacheKey(resolvedKey, state.result.memoryCacheKey)
                        val bitmap = (state.result.drawable as? BitmapDrawable)?.bitmap
                        if (bitmap != null) {
                            scope.launch {
                                resolveAlbumAccentColor(
                                    context = context,
                                    coverModel = coverModel,
                                    albumId = item.id.hashCode().toLong(),
                                    coverUrlKey = coverModel,
                                    bitmap = bitmap,
                                    viewModel = viewModel
                                )?.let { accentColor = it }
                            }
                        }
                    }
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MediaTypeBadge(
                            label = stringResource(R.string.info_label_album).uppercase(),
                            icon = Icons.Rounded.Album,
                            palette = palette
                        )
                        if (totalCount > 1) {
                            Text(
                                text = "%02d/%02d".format(index + 1, totalCount),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.4.sp
                                ),
                                color = palette.subtitleColor,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(palette.badgeBackground.copy(alpha = 0.60f))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.graphicsLayer {
                            translationY = (1f - deckContentAlpha(motion().activeWeight)) * 8.dp.toPx()
                        },
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = if (isCompactCard) 15.5.sp else 17.sp,
                                lineHeight = if (isCompactCard) 18.sp else 20.sp
                            ),
                            color = palette.titleColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.subtitle.isNotBlank()) {
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                color = palette.subtitleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .drawBehind {
                                drawRoundRect(
                                    color = palette.playHaloColor,
                                    cornerRadius = CornerRadius(size.minDimension / 2f),
                                    alpha = motion().activeWeight.coerceIn(0f, 1f)
                                )
                            }
                            .padding(3.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(50))
                                .background(palette.playButtonBackground)
                                .clickable(enabled = isFrontInteractive, onClick = onPlayItem ?: openWithContainer)
                                .padding(
                                    start = if (isCompactCard) 8.dp else 10.dp,
                                    end = if (isCompactCard) 10.dp else 12.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = palette.playButtonContent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.library_btn_play),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = if (isCompactCard) 11.sp else 11.5.sp
                                ),
                                color = palette.playButtonContent,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeckNavCircleButton(
    icon: ImageVector,
    contentDescription: String,
    borderColor: Color,
    contentColor: Color,
    surfaceColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(surfaceColor)
            .border(1.dp, borderColor, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Immutable
private data class DeckRenderCardSpec(
    val index: Int,
    val pose: DeckCardPose,
    val activeWeight: Float,
    val dragTiltOffset: Float,
    val vinylSpinDeg: Float,
    val transformOrigin: TransformOrigin,
    val isFrontInteractive: Boolean,
    val isPeekClickable: Boolean,
    val isAccentSource: Boolean
)

@Immutable
private data class DeckRenderPlateSpec(
    val id: String,
    val tintAlpha: Float,
    val pose: DeckCardPose
)

/** Lo que el mazo coloca en cada instante; [slots] es solo la parte que decide qué se compone. */
@Immutable
private class DeckRenderLayers(
    val plates: List<DeckRenderPlateSpec>,
    val cards: List<DeckRenderCardSpec>,
) {
    fun slots() = DeckSlots(
        plates = plates.map { DeckPlateSlot(it.id, it.tintAlpha) },
        cards = cards.map {
            DeckCardSlot(it.index, it.transformOrigin, it.isFrontInteractive, it.isPeekClickable, it.isAccentSource)
        },
    )
}

@Immutable
private data class DeckPlateSlot(val id: String, val tintAlpha: Float)

@Immutable
private data class DeckCardSlot(
    val index: Int,
    val transformOrigin: TransformOrigin,
    val isFrontInteractive: Boolean,
    val isPeekClickable: Boolean,
    val isAccentSource: Boolean,
)

@Immutable
private data class DeckSlots(val plates: List<DeckPlateSlot>, val cards: List<DeckCardSlot>)

/** Pose de una pieza que acaba de salir del mazo, hasta que la recomposición la retire. */
private val HiddenDeckPose = DeckCardPose(scale = 1f, translationX = 0f, translationY = 0f, rotationZ = 0f, alpha = 0f)

private fun hiddenDeckCard(index: Int) = DeckRenderCardSpec(
    index = index,
    pose = HiddenDeckPose,
    activeWeight = 0f,
    dragTiltOffset = 0f,
    vinylSpinDeg = 0f,
    transformOrigin = TransformOrigin.Center,
    isFrontInteractive = false,
    isPeekClickable = false,
    isAccentSource = false,
)

private fun buildDeckRenderLayers(
    count: Int,
    safeFront: Int,
    dragValue: Float,
    swipeSpanPx: Float,
    cardWidthPx: Float,
    density: Density
): DeckRenderLayers {
    val dragArcLiftPx = with(density) { 12.dp.toPx() }
    val dragSettledDropPx = with(density) { 8.dp.toPx() }
    val plates = ArrayList<DeckRenderPlateSpec>(2)
    val cards = ArrayList<DeckRenderCardSpec>(5)

    if (dragValue <= 0f) {
        val promote = (-dragValue / swipeSpanPx).coerceIn(0f, 1f)
        when (count) {
            1 -> {
                plates += DeckRenderPlateSpec("plate_2", 0.45f, resolveDeckPoseForDepth(2f, cardWidthPx, density))
                plates += DeckRenderPlateSpec("plate_1", 0.70f, resolveDeckPoseForDepth(1f, cardWidthPx, density))
            }
            2 -> {
                plates += DeckRenderPlateSpec("plate_2", 0.50f, resolveDeckPoseForDepth(2f - promote * 0.25f, cardWidthPx, density))
            }
            3, 4 -> if (promote > 0.15f) {
                val tailPose = resolveDeckPoseForDepth((count.toFloat() - promote).coerceIn(count - 1f, 4f), cardWidthPx, density)
                val fade = ((promote - 0.15f) / 0.85f).coerceIn(0f, 1f)
                plates += DeckRenderPlateSpec("plate_tail", 1f, tailPose.copy(alpha = tailPose.alpha * fade))
            }
        }

        val backMax = if (count >= 5) (if (promote > 0.02f) 4 else 3) else count - 1
        for (slot in backMax downTo 1) {
            val realIndex = (safeFront + slot) % count
            val depth = (slot.toFloat() - promote).coerceAtLeast(0f)
            val weight = (1f - depth).coerceIn(0f, 1f)
            cards += DeckRenderCardSpec(
                index = realIndex,
                pose = resolveDeckPoseForDepth(depth, cardWidthPx, density),
                activeWeight = weight,
                dragTiltOffset = 0f,
                vinylSpinDeg = weight * 22f,
                transformOrigin = TransformOrigin.Center,
                isFrontInteractive = false,
                isPeekClickable = slot <= 2,
                isAccentSource = false
            )
        }

        val baseFrontPose = resolveDeckPoseForDepth(0f, cardWidthPx, density)
        cards += DeckRenderCardSpec(
            index = safeFront,
            pose = DeckCardPose(
                scale = lerpFloat(1f, 0.91f, promote),
                translationX = dragValue * 1.04f,
                translationY = baseFrontPose.translationY -
                    (sin(promote * PI).toFloat() * dragArcLiftPx) +
                    (promote * dragSettledDropPx),
                rotationZ = -(promote * 13f),
                alpha = (1f - promote * 1.12f).coerceIn(0f, 1f)
            ),
            activeWeight = (1f - promote * 0.55f).coerceIn(0f, 1f),
            dragTiltOffset = -(promote * 5f),
            vinylSpinDeg = 22f - promote * 36f,
            transformOrigin = TransformOrigin(0.45f, 0.85f),
            isFrontInteractive = promote < 0.08f,
            isPeekClickable = false,
            isAccentSource = true
        )
    } else {
        val pull = (dragValue / swipeSpanPx).coerceIn(0f, 1f)
        val prevIndex = (safeFront - 1 + count) % count
        if (count <= 3) {
            plates += DeckRenderPlateSpec(
                id = "plate_pull",
                tintAlpha = 0.55f,
                pose = resolveDeckPoseForDepth((count - 1).toFloat() + pull * 0.45f, cardWidthPx, density)
            )
        }

        for (slot in minOf(3, count - 1) downTo 0) {
            val realIndex = (safeFront + slot) % count
            if (realIndex == prevIndex) continue
            val depth = (slot.toFloat() + pull).coerceIn(0f, 4f)
            val weight = (1f - depth).coerceIn(0f, 1f)
            cards += DeckRenderCardSpec(
                index = realIndex,
                pose = resolveDeckPoseForDepth(depth, cardWidthPx, density),
                activeWeight = weight,
                dragTiltOffset = 0f,
                vinylSpinDeg = weight * 22f,
                transformOrigin = TransformOrigin.Center,
                isFrontInteractive = false,
                isPeekClickable = false,
                isAccentSource = false
            )
        }

        val targetPose = resolveDeckPoseForDepth(0f, cardWidthPx, density)
        cards += DeckRenderCardSpec(
            index = prevIndex,
            pose = DeckCardPose(
                scale = lerpFloat(0.91f, 1f, pull),
                translationX = lerpFloat(-swipeSpanPx, 0f, pull),
                translationY = targetPose.translationY -
                    (sin((1f - pull) * PI).toFloat() * dragArcLiftPx),
                rotationZ = lerpFloat(-11.5f, 0f, pull),
                alpha = (pull * 1.35f).coerceIn(0f, 1f)
            ),
            activeWeight = pull,
            dragTiltOffset = lerpFloat(-4f, 0f, pull),
            vinylSpinDeg = lerpFloat(-18f, 22f, pull),
            transformOrigin = TransformOrigin(0.45f, 0.85f),
            isFrontInteractive = false,
            isPeekClickable = false,
            isAccentSource = pull > 0.65f
        )
    }

    return DeckRenderLayers(plates, cards)
}

@Composable
private fun DeckPageDot(
    selected: Boolean,
    activeColor: Color,
    idleColor: Color,
    onClick: () -> Unit
) {
    val pillWidth = animateDpAsState(
        targetValue = if (selected) 20.dp else 6.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 380f),
        label = "deckDotWidth"
    )
    val dotColor = animateColorAsState(
        targetValue = if (selected) activeColor else idleColor,
        animationSpec = tween(220),
        label = "deckDotColor"
    )
    Box(
        modifier = Modifier
            .layout { measurable, _ ->
                val placeable = measurable.measure(
                    Constraints.fixed(pillWidth.value.roundToPx().coerceAtLeast(0), 6.dp.roundToPx())
                )
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .clip(CircleShape)
            .drawBehind { drawRect(dotColor.value) }
            .clickable(onClick = onClick)
    )
}

@Composable
private fun MixedAlbumDeckControlsFooter(
    safeFront: Int,
    count: Int,
    nextAlbumTitle: String,
    frontAccentColor: Color,
    nextLabel: String,
    onJumpToIndex: (Int) -> Unit,
    onStepDeck: (Boolean) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val activeAccent = frontAccentColor.takeIf { it != Color.Unspecified && it != Color.Transparent }
        ?: scheme.primary
    val navBorderColor = scheme.onSurface.copy(alpha = 0.14f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (count <= 7) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(count) { dotIndex ->
                    DeckPageDot(
                        selected = dotIndex == safeFront,
                        activeColor = activeAccent,
                        idleColor = scheme.onSurface.copy(alpha = 0.22f),
                        onClick = { onJumpToIndex(dotIndex) }
                    )
                }
            }
        } else {
            Text(
                text = "${safeFront + 1} / $count",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = activeAccent
            )
        }

        Text(
            text = "$nextLabel: $nextAlbumTitle",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DeckNavCircleButton(
                icon = Icons.Rounded.ChevronLeft,
                contentDescription = stringResource(R.string.cd_previous),
                borderColor = navBorderColor,
                contentColor = scheme.onSurface,
                surfaceColor = scheme.surface,
                onClick = { onStepDeck(false) }
            )
            DeckNavCircleButton(
                icon = Icons.Rounded.ChevronRight,
                contentDescription = stringResource(R.string.cd_next),
                borderColor = navBorderColor,
                contentColor = scheme.onSurface,
                surfaceColor = scheme.surface,
                onClick = { onStepDeck(true) }
            )
        }
    }
}

/** Con [onPlayItem], el botón reproduce en lugar de abrir; con [onMenuAt], la pulsación larga abre ese menú y no el general. */
@Composable
internal fun MixedAlbumStackedDeck(
    albums: ImmutableList<CloudHomeItem>,
    viewModel: HomeViewModel?,
    onItemClick: (CloudHomeItem) -> Unit,
    sectionKey: String,
    onPlayItem: ((CloudHomeItem) -> Unit)? = null,
    onMenuAt: ((CloudHomeItem, Rect?) -> Unit)? = null,
    nextLabel: String = "Sig."
) {
    if (albums.isEmpty()) return

    val count = albums.size
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val isInspection = LocalInspectionMode.current

    var frontIndex by rememberSaveable(sectionKey) { mutableIntStateOf(0) }
    val safeFront = ((frontIndex % count) + count) % count
    val latestFront by rememberUpdatedState(safeFront)

    val dragX = remember(sectionKey) { Animatable(0f) }
    var isDraggingDeck by remember(sectionKey) { mutableStateOf(false) }
    var liveDragPx by remember(sectionKey) { mutableFloatStateOf(0f) }
    var frontAccentColor by remember(sectionKey) { mutableStateOf(Color.Unspecified) }

    val cardHeight = 200.dp
    val deckStageHeight = 232.dp
    val stackPeekTotalDp = when {
        count >= 3 -> 52.dp
        count == 2 -> 34.dp
        else -> 22.dp
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
    ) {
        val cardWidth = (maxWidth - stackPeekTotalDp).coerceAtLeast(220.dp)
        val cardWidthPx = with(density) { cardWidth.toPx() }
        val cardHeightPx = with(density) { cardHeight.toPx() }
        val swipeSpanPx = (cardWidthPx * 0.88f).coerceAtLeast(180f)
        val commitDistancePx = cardWidthPx * 0.26f

        fun stepDeck(forward: Boolean) {
            if (count <= 1) return
            scope.launch {
                isDraggingDeck = false
                var activeFront = latestFront
                if (dragX.isRunning) {
                    val pending = dragX.targetValue
                    dragX.stop()
                    if (pending <= -swipeSpanPx * 0.5f) {
                        activeFront = (activeFront + 1) % count
                        frontIndex = activeFront
                    } else if (pending >= swipeSpanPx * 0.5f) {
                        activeFront = (activeFront - 1 + count) % count
                        frontIndex = activeFront
                    }
                    dragX.snapTo(0f)
                }
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val targetX = if (forward) -swipeSpanPx else swipeSpanPx
                dragX.animateTo(
                    targetValue = targetX,
                    animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
                )
                frontIndex = if (forward) (activeFront + 1) % count else (activeFront - 1 + count) % count
                dragX.snapTo(0f)
            }
        }

        fun jumpToIndex(targetIndex: Int) {
            if (count <= 1) return
            val target = ((targetIndex % count) + count) % count
            val current = latestFront
            if (target == current) return
            when {
                target == (current + 1) % count -> stepDeck(forward = true)
                target == (current - 1 + count) % count -> stepDeck(forward = false)
                else -> scope.launch {
                    isDraggingDeck = false
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    dragX.animateTo(
                        targetValue = -swipeSpanPx * 0.72f,
                        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
                    )
                    frontIndex = target
                    dragX.snapTo(0f)
                }
            }
        }

        val latestStepDeck by rememberUpdatedState(::stepDeck)
        val latestJumpToIndex by rememberUpdatedState(::jumpToIndex)
        val onStepDeckCallback = remember { { forward: Boolean -> latestStepDeck(forward) } }
        val onJumpToIndexCallback = remember { { index: Int -> latestJumpToIndex(index) } }

        val baseAccent = remember(albums[safeFront], isInspection) {
            val item = albums[safeFront]
            val url = item.thumbnailUrl.ifEmpty { null }
            url?.let { CloudPaletteColorCache.get(it) }
                ?: if (isInspection && url == null) previewAccentColorForTitle(item.title) else Color(0xFF7B8794)
        }
        val layersState = remember(sectionKey, count, swipeSpanPx, cardWidthPx, density) {
            derivedStateOf {
                buildDeckRenderLayers(
                    count = count,
                    safeFront = ((frontIndex % count) + count) % count,
                    dragValue = if (isDraggingDeck) liveDragPx else dragX.value,
                    swipeSpanPx = swipeSpanPx,
                    cardWidthPx = cardWidthPx,
                    density = density
                )
            }
        }
        // El arrastre mueve capas; solo se recompone cuando entra o sale una pieza o cambia cuál responde al toque.
        val slots by remember(layersState) {
            derivedStateOf(structuralEqualityPolicy()) { layersState.value.slots() }
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(deckStageHeight)
                    .pointerInput(count, cardWidthPx) {
                        val velocityTracker = VelocityTracker()
                        var gestureDragPx = 0f
                        var thresholdHapticFired = false

                        detectHorizontalDragGestures(
                            onDragStart = {
                                gestureDragPx = if (isDraggingDeck) liveDragPx else dragX.value
                                liveDragPx = gestureDragPx
                                isDraggingDeck = true
                                velocityTracker.resetTracking()
                                thresholdHapticFired = false
                                scope.launch { dragX.stop() }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                velocityTracker.addPointerInputChange(change)
                                val resistance = if (count <= 1) 0.24f else 1f
                                gestureDragPx = (gestureDragPx + dragAmount * resistance)
                                    .coerceIn(-swipeSpanPx * 1.04f, swipeSpanPx * 1.04f)
                                if (count > 1) {
                                    val crossed = abs(gestureDragPx) >= commitDistancePx
                                    if (crossed && !thresholdHapticFired) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        thresholdHapticFired = true
                                    } else if (!crossed && thresholdHapticFired) {
                                        thresholdHapticFired = false
                                    }
                                }
                                // Actualización síncrona directa sin lanzar una corrutina por evento de movimiento.
                                liveDragPx = gestureDragPx
                            },
                            onDragCancel = {
                                velocityTracker.resetTracking()
                                val startPx = gestureDragPx
                                scope.launch {
                                    dragX.snapTo(startPx)
                                    isDraggingDeck = false
                                    dragX.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
                                    )
                                }
                            },
                            onDragEnd = {
                                val velocityX = velocityTracker.calculateVelocity().x
                                velocityTracker.resetTracking()
                                val current = latestFront
                                val startPx = gestureDragPx
                                scope.launch {
                                    dragX.snapTo(startPx)
                                    isDraggingDeck = false
                                    if (count <= 1) {
                                        dragX.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
                                        )
                                        return@launch
                                    }
                                    val commitNext = startPx < -commitDistancePx || velocityX < -780f
                                    val commitPrev = startPx > commitDistancePx || velocityX > 780f
                                    if (commitNext || commitPrev) {
                                        dragX.animateTo(
                                            targetValue = if (commitNext) -swipeSpanPx else swipeSpanPx,
                                            animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing)
                                        )
                                        frontIndex = if (commitNext) (current + 1) % count else (current - 1 + count) % count
                                        dragX.snapTo(0f)
                                    } else {
                                        dragX.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f)
                                        )
                                    }
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                for (plate in slots.plates) {
                    key(plate.id) {
                        val plateId = plate.id
                        DeckBackingSleevePlate(
                            accentColor = baseAccent.copy(alpha = plate.tintAlpha),
                            pose = remember(layersState, plateId) {
                                { layersState.value.plates.firstOrNull { it.id == plateId }?.pose ?: HiddenDeckPose }
                            },
                            cardWidth = cardWidth,
                            cardHeight = cardHeight,
                            cardWidthPx = cardWidthPx,
                            cardHeightPx = cardHeightPx
                        )
                    }
                }

                for (layer in slots.cards) {
                    key(layer.index) {
                        val item = albums[layer.index]
                        val latestIsAccentSource by rememberUpdatedState(layer.isAccentSource)
                        val onOpenCard = remember(item, onItemClick) { { onItemClick(item) } }
                        val onPlayCard = remember(item, onPlayItem) { onPlayItem?.let { play -> { play(item) } } }
                        val onCardMenu = remember(item, onMenuAt) {
                            onMenuAt?.let { menu -> { origin: Rect? -> menu(item, origin) } }
                        }
                        val onPeekCardTap = remember(layer.index, onJumpToIndexCallback) { { onJumpToIndexCallback(layer.index) } }
                        val onAccentResolvedCallback = remember {
                            { resolved: Color ->
                                if (latestIsAccentSource) frontAccentColor = resolved
                            }
                        }
                        val cardIndex = layer.index
                        val motion = remember(layersState, cardIndex) {
                            { layersState.value.cards.firstOrNull { it.index == cardIndex } ?: hiddenDeckCard(cardIndex) }
                        }
                        StackedAlbumDeckCard(
                            item = item,
                            index = layer.index,
                            totalCount = count,
                            viewModel = viewModel,
                            motion = motion,
                            transformOrigin = layer.transformOrigin,
                            isFrontInteractive = layer.isFrontInteractive,
                            isPeekClickable = layer.isPeekClickable,
                            cardWidth = cardWidth,
                            cardHeight = cardHeight,
                            transitionKey = null,
                            onOpenItem = onOpenCard,
                            onPeekTap = onPeekCardTap,
                            onAccentResolved = onAccentResolvedCallback,
                            onPlayItem = onPlayCard,
                            onMenuAt = onCardMenu
                        )
                    }
                }
            }

            if (count > 1) {
                MixedAlbumDeckControlsFooter(
                    safeFront = safeFront,
                    count = count,
                    nextAlbumTitle = albums[(safeFront + 1) % count].title,
                    frontAccentColor = frontAccentColor,
                    nextLabel = nextLabel,
                    onJumpToIndex = onJumpToIndexCallback,
                    onStepDeck = onStepDeckCallback
                )
            }
        }
    }
}

@Immutable
private data class MixedAlbumSlotModel(
    val album: Album,
    val item: CloudHomeItem,
    val artUri: Uri,
    val transitionKey: String?,
    val openItem: () -> Unit
)

@Composable
private fun rememberMixedAlbumSlot(
    item: CloudHomeItem,
    keyPrefix: String,
    onItemClick: (CloudHomeItem) -> Unit
): MixedAlbumSlotModel {
    val artUri = remember(item.thumbnailUrl) {
        Uri.parse(item.thumbnailUrl.ifEmpty { "file:///android_asset/carga" })
    }
    val albumModel = remember(item.id, item.title, item.subtitle, item.thumbnailUrl) {
        Album(
            id = item.id.hashCode().toLong(),
            name = item.title,
            artist = item.subtitle,
            songCount = 0,
            artworkUri = Uri.parse(item.thumbnailUrl)
        )
    }
    val itemKey = if (item.opensDetailScreen()) {
        rememberScopedContainerKey(null, "${keyPrefix}_${item.id}")
    } else {
        null
    }
    val openItem = remember(itemKey, item, onItemClick) {
        {
            if (itemKey != null) markContainerTransformTap(itemKey, item.thumbnailUrl.ifEmpty { null })
            onItemClick(item)
        }
    }
    return MixedAlbumSlotModel(
        album = albumModel,
        item = item,
        artUri = artUri,
        transitionKey = itemKey,
        openItem = openItem
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MixedAlbumLegacySectionContent(
    albums: ImmutableList<CloudHomeItem>,
    viewModel: HomeViewModel?,
    onItemClick: (CloudHomeItem) -> Unit
) {
    Box(modifier = Modifier.fillMaxWidth().height(220.dp)) {
        when (albums.size) {
            1 -> {
                val slot = rememberMixedAlbumSlot(albums[0], "cloud_mixed_album", onItemClick)
                CloudAlbumCard(
                    album = slot.album,
                    artUri = slot.artUri,
                    viewModel = viewModel,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp)
                        .mediaItemClickable(slot.item, onClick = slot.openItem),
                    onPlayClick = slot.openItem,
                    transitionKey = slot.transitionKey
                )
            }
            2 -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    albums.forEach { item ->
                        val slot = rememberMixedAlbumSlot(item, "cloud_mixed_album", onItemClick)
                        CloudAlbumCard(
                            album = slot.album,
                            artUri = slot.artUri,
                            viewModel = viewModel,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .mediaItemClickable(slot.item, onClick = slot.openItem),
                            onPlayClick = slot.openItem,
                            transitionKey = slot.transitionKey
                        )
                    }
                }
            }
            else -> {
                val carouselState = rememberSoundlyCarouselState { albums.size }
                SoundlyMultiBrowseCarousel(
                    state = carouselState,
                    preferredItemWidth = 220.dp,
                    itemSpacing = 10.dp,
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) { index ->
                    val slot = rememberMixedAlbumSlot(albums[index], "cloud_mixed_carousel", onItemClick)
                    HomeAlbumCarouselItem(
                        album = slot.album,
                        artUri = slot.artUri,
                        viewModel = viewModel,
                        modifier = Modifier
                            .fillMaxSize()
                            .mediaItemClickable(slot.item, onClick = slot.openItem),
                        onPlayClick = slot.openItem,
                        selectedIndex = if (isExpanded) index else -1,
                        currentIndex = index,
                        transitionKey = slot.transitionKey,
                        useLegacyDesign = true
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun CloudAlbumCardPreview() {
    MaterialTheme(colorScheme = darkColorScheme()) {
        Box(modifier = Modifier.padding(16.dp).width(340.dp).height(200.dp)) {
            CloudAlbumCard(
                album = Album(
                    id = 1L,
                    name = "Álbum Éxito Mundial",
                    artist = "Banda o Artista",
                    songCount = 10,
                    artworkUri = Uri.EMPTY
                ),
                artUri = Uri.EMPTY,
                onPlayClick = {}
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HomeAlbumMultiBrowsePreviewContent() {
    val albums = remember {
        listOf(
            Album(1L, "Horizonte Analógico", "Aura Sonora", 12, Uri.EMPTY),
            Album(2L, "Luz de Invierno", "Kairo", 9, Uri.EMPTY),
            Album(3L, "Ecos del Sur", "Solís", 14, Uri.EMPTY),
            Album(4L, "Frecuencia Cero", "Vela", 11, Uri.EMPTY)
        )
    }
    val carouselState = rememberSoundlyCarouselState { albums.size }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(vertical = 16.dp)
    ) {
        Text(
            text = "Descubre álbumes",
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
        )
        Box(modifier = Modifier.fillMaxWidth().height(220.dp)) {
            SoundlyMultiBrowseCarousel(
                state = carouselState,
                preferredItemWidth = 220.dp,
                itemSpacing = 10.dp,
                contentPadding = PaddingValues(horizontal = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) { index ->
                val album = albums[index]
                HomeAlbumCarouselItem(
                    album = album,
                    artUri = Uri.EMPTY,
                    viewModel = null,
                    modifier = Modifier.fillMaxSize(),
                    onPlayClick = {},
                    selectedIndex = carouselState.currentItem,
                    currentIndex = index
                )
            }
        }
    }
}

@Preview(name = "Carrusel Álbumes - Claro", showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 412)
@Composable
fun HomeAlbumMultiBrowseCarouselLightPreview() {
    SoundlyPreviewTheme(darkTheme = false) {
        HomeAlbumMultiBrowsePreviewContent()
    }
}

@Preview(name = "Carrusel Álbumes - Oscuro", showBackground = true, backgroundColor = 0xFF0A0A0A, widthDp = 412)
@Composable
fun HomeAlbumMultiBrowseCarouselDarkPreview() {
    SoundlyPreviewTheme(darkTheme = true) {
        HomeAlbumMultiBrowsePreviewContent()
    }
}

@Composable
internal fun CloudStackedDeckShowcase(
    modifier: Modifier = Modifier,
) {
    val sampleAlbums = remember {
        persistentListOf(
            CloudHomeItem(
                id = "showcase_album_1",
                title = "Horizonte Analógico",
                subtitle = "Aura Sonora",
                thumbnailUrl = "",
                type = ResultType.ALBUM,
            ),
            CloudHomeItem(
                id = "showcase_album_2",
                title = "Luz de Invierno",
                subtitle = "Kairo",
                thumbnailUrl = "",
                type = ResultType.ALBUM,
            ),
            CloudHomeItem(
                id = "showcase_album_3",
                title = "Ecos del Sur",
                subtitle = "Solís",
                thumbnailUrl = "",
                type = ResultType.ALBUM,
            ),
            CloudHomeItem(
                id = "showcase_album_4",
                title = "Noche en Neón",
                subtitle = "Bruma Club",
                thumbnailUrl = "",
                type = ResultType.ALBUM,
            ),
        )
    }
    Box(modifier = modifier.fillMaxWidth()) {
        CompositionLocalProvider(LocalInspectionMode provides true) {
            MixedAlbumStackedDeck(
                albums = sampleAlbums,
                viewModel = null,
                onItemClick = {},
                sectionKey = "new_features_stacked_deck",
            )
        }
    }
}

@Composable
private fun MixedAlbumStackedDeckPreviewContent() {
    val sampleAlbums = remember {
        persistentListOf(
            CloudHomeItem(
                id = "MPREb_preview_1",
                title = "Horizonte Analógico",
                subtitle = "Aura Sonora",
                thumbnailUrl = "",
                type = ResultType.ALBUM
            ),
            CloudHomeItem(
                id = "MPREb_preview_2",
                title = "Luz de Invierno",
                subtitle = "Kairo",
                thumbnailUrl = "",
                type = ResultType.ALBUM
            ),
            CloudHomeItem(
                id = "MPREb_preview_3",
                title = "Ecos del Sur",
                subtitle = "Solís",
                thumbnailUrl = "",
                type = ResultType.ALBUM
            ),
            CloudHomeItem(
                id = "MPREb_preview_4",
                title = "Frecuencia Cero",
                subtitle = "Vela",
                thumbnailUrl = "",
                type = ResultType.ALBUM
            ),
            CloudHomeItem(
                id = "MPREb_preview_5",
                title = "Noche en Neón",
                subtitle = "Bruma Club",
                thumbnailUrl = "",
                type = ResultType.ALBUM
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(vertical = 16.dp)
    ) {
        Text(
            text = "Álbumes",
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 10.dp)
        )
        MixedAlbumStackedDeck(
            albums = sampleAlbums,
            viewModel = null,
            onItemClick = {},
            sectionKey = "preview_mixed_stacked_albums"
        )
    }
}

@Preview(name = "Álbumes Apilados - Claro", showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 412)
@Composable
fun CloudMixedAlbumsStackedDeckLightPreview() {
    SoundlyPreviewTheme(darkTheme = false) {
        MixedAlbumStackedDeckPreviewContent()
    }
}

@Preview(name = "Álbumes Apilados - Oscuro", showBackground = true, backgroundColor = 0xFF0A0A0A, widthDp = 412)
@Composable
fun CloudMixedAlbumsStackedDeckDarkPreview() {
    SoundlyPreviewTheme(darkTheme = true) {
        MixedAlbumStackedDeckPreviewContent()
    }
}
