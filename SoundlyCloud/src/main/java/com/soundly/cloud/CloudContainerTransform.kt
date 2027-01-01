package com.soundly.cloud

import android.os.Build
import android.os.SystemClock
import android.util.LruCache
import android.view.RoundedCorner
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.ImageRequest
import ui.feice.mochi.navigation.mochiNavSource

/** Radio por defecto para tarjetas cuadradas/redondeadas al iniciar el container transform. */
val DefaultCardCornerRadius: Dp = 25.dp

/** Centinela para avatares/tarjetas circulares: interpola desde círculo exacto (50%) hasta las esquinas físicas de pantalla. */
val CircleCornerRadius: Dp = 999.dp

/** Muelle suave estilo Mochy-Music / iOS al abrir una tarjeta hacia pantalla completa (~600ms, interrumpible). */
const val ContainerOpenDamping = 0.88f
const val ContainerOpenStiffness = 150f

/**
 * Curva fija al volver atrás (idéntica a Mochy-Music):
 * Arranca suave (~12 % en los primeros 100 ms) para ocultar el coste de recomposición del primer
 * frame de la pantalla anterior y seguir el dedo 1:1 durante el gesto de Predictive Back.
 */
const val ContainerCloseMillis = 560
val ContainerCloseEasing = CubicBezierEasing(0.4f, 0f, 0.1f, 1f)

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalContainerTransformScope = compositionLocalOf<SharedTransitionScope?> { null }

val LocalContainerTransformVisibility = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Clave, portada y clave de caché en RAM activas para el destino que se está abriendo/cerrando. */
val LocalActiveContainerKey = compositionLocalOf<String?> { null }
val LocalActiveContainerCover = compositionLocalOf<Any?> { null }
val LocalActiveContainerCacheKey = compositionLocalOf<MemoryCache.Key?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
val SharedContainerBoundsTransform = BoundsTransform { initial, target ->
    if (target.width < initial.width) {
        tween(ContainerCloseMillis, easing = ContainerCloseEasing)
    } else {
        spring(
            dampingRatio = ContainerOpenDamping,
            stiffness = ContainerOpenStiffness,
            visibilityThreshold = Rect.VisibilityThreshold,
        )
    }
}

private fun normalizeCoverModelId(model: Any?): String? {
    if (model == null) return null
    val str = model.toString()
    if (str.isBlank() || str == "file:///android_asset/carga") return null
    return str
}

/**
 * Registro acotado (LRU) en memoria de la geometría, radio inicial y portada en caché de cada tarjeta
 * visible, junto con un índice global `modelo -> MemoryCache.Key` para que ninguna carátula
 * parpadee al recomponer pantallas o volver atrás desde un detalle sin acumular fugas de memoria.
 */
object ContainerTransformRegistry {
    private const val MAX_SOURCE_ENTRIES = 256
    private const val MAX_MODEL_CACHE_ENTRIES = 512

    val sourceWidths = LruCache<String, Float>(MAX_SOURCE_ENTRIES)
    val sourceHeights = LruCache<String, Float>(MAX_SOURCE_ENTRIES)
    val sourceRadii = LruCache<String, Dp>(MAX_SOURCE_ENTRIES)
    val sourceCovers = LruCache<String, Any>(MAX_SOURCE_ENTRIES)
    val sourceCacheKeys = LruCache<String, MemoryCache.Key>(MAX_SOURCE_ENTRIES)
    val modelCacheKeys = LruCache<String, MemoryCache.Key>(MAX_MODEL_CACHE_ENTRIES)
    @Volatile
    var targetWidth: Float = 0f

    private var pendingKey: String? = null
    private var pendingTimestampMs: Long = 0L

    /**
     * Clave recién tocada y conjunto ref-contado de claves con `containerTransformTarget` montado.
     * Permite adjuntar `sharedBounds` y `onPlaced` ÚNICAMENTE a la tarjeta en transición, evitando
     * decenas de nodos Lookahead/SharedBounds activos durante el scroll normal del Home.
     */
    internal var activeTappedKey by mutableStateOf<String?>(null)
    private val activeTargetCounts = mutableStateMapOf<String, Int>()

    internal fun isTargetActive(key: String): Boolean = (activeTargetCounts[key] ?: 0) > 0

    internal fun registerActiveTarget(key: String) {
        activeTargetCounts[key] = (activeTargetCounts[key] ?: 0) + 1
        if (activeTappedKey == key) {
            activeTappedKey = null
        }
    }

    internal fun unregisterActiveTarget(key: String) {
        val next = (activeTargetCounts[key] ?: 0) - 1
        if (next <= 0) {
            activeTargetCounts.remove(key)
        } else {
            activeTargetCounts[key] = next
        }
        if (activeTappedKey == key) {
            activeTappedKey = null
        }
    }

    fun clearActiveTappedKey() {
        activeTappedKey = null
    }

    fun markTapped(
        key: String?,
        coverModel: Any? = null,
        cacheKey: MemoryCache.Key? = null,
    ) {
        if (key.isNullOrBlank()) return
        pendingKey = key
        pendingTimestampMs = SystemClock.uptimeMillis()
        activeTappedKey = key
        if (coverModel != null) sourceCovers.put(key, coverModel)
        val resolvedCache = cacheKey
            ?: sourceCacheKeys.get(key)
            ?: normalizeCoverModelId(coverModel)?.let { modelCacheKeys.get(it) }
        if (resolvedCache != null) {
            sourceCacheKeys.put(key, resolvedCache)
            normalizeCoverModelId(coverModel)?.let { modelCacheKeys.put(it, resolvedCache) }
        }
    }

    fun consumePendingKey(maxAgeMs: Long = 750L): String? {
        val k = pendingKey ?: return null
        pendingKey = null
        val age = SystemClock.uptimeMillis() - pendingTimestampMs
        return if (age in 0..maxAgeMs) k else null
    }

    fun peekPendingKey(maxAgeMs: Long = 750L): String? {
        val k = pendingKey ?: return null
        val age = SystemClock.uptimeMillis() - pendingTimestampMs
        return if (age in 0..maxAgeMs) k else null
    }

    fun clearPendingKey() {
        pendingKey = null
    }
}

fun markContainerTransformTap(
    key: String?,
    coverModel: Any? = null,
    cacheKey: MemoryCache.Key? = null,
) {
    ContainerTransformRegistry.markTapped(key, coverModel, cacheKey)
}

fun consumePendingContainerTransformKey(): String? =
    ContainerTransformRegistry.consumePendingKey()

fun recordContainerCacheKey(
    key: String?,
    cacheKey: MemoryCache.Key?,
    coverModel: Any? = null,
) {
    if (cacheKey == null) return
    if (!key.isNullOrBlank()) {
        ContainerTransformRegistry.sourceCacheKeys.put(key, cacheKey)
        val knownModel = coverModel ?: ContainerTransformRegistry.sourceCovers.get(key)
        normalizeCoverModelId(knownModel)?.let {
            ContainerTransformRegistry.modelCacheKeys.put(it, cacheKey)
        }
    } else {
        normalizeCoverModelId(coverModel)?.let {
            ContainerTransformRegistry.modelCacheKeys.put(it, cacheKey)
        }
    }
}

fun recordCoverModelCacheKey(coverModel: Any?, cacheKey: MemoryCache.Key?) {
    if (cacheKey == null) return
    normalizeCoverModelId(coverModel)?.let {
        ContainerTransformRegistry.modelCacheKeys.put(it, cacheKey)
    }
}

fun recordContainerCover(key: String?, coverModel: Any?) {
    if (!key.isNullOrBlank() && coverModel != null) {
        ContainerTransformRegistry.sourceCovers.put(key, coverModel)
    }
}

fun containerTransformCover(key: String?): Any? =
    key?.let { ContainerTransformRegistry.sourceCovers.get(it) }

fun containerTransformCacheKey(key: String?): MemoryCache.Key? =
    key?.let { k ->
        ContainerTransformRegistry.sourceCacheKeys.get(k)
            ?: normalizeCoverModelId(ContainerTransformRegistry.sourceCovers.get(k))?.let {
                ContainerTransformRegistry.modelCacheKeys.get(it)
            }
    }

fun resolveCachedCoverKey(
    coverModel: Any? = null,
    transitionKey: String? = null,
): MemoryCache.Key? {
    if (!transitionKey.isNullOrBlank()) {
        ContainerTransformRegistry.sourceCacheKeys.get(transitionKey)?.let { return it }
        normalizeCoverModelId(ContainerTransformRegistry.sourceCovers.get(transitionKey))?.let { id ->
            ContainerTransformRegistry.modelCacheKeys.get(id)?.let { return it }
        }
    }
    if (coverModel is String) {
        ContainerTransformRegistry.sourceCacheKeys.get(coverModel)?.let { return it }
    }
    normalizeCoverModelId(coverModel)?.let { id ->
        ContainerTransformRegistry.modelCacheKeys.get(id)?.let { return it }
    }
    return null
}

fun hasCachedCover(
    coverModel: Any? = null,
    transitionKey: String? = null,
): Boolean = resolveCachedCoverKey(coverModel, transitionKey) != null

/**
 * Construye y memoriza un [ImageRequest] libre de parpadeos:
 * si la carátula ya estuvo en RAM (por su clave de transición o su URL/URI), inyecta
 * `placeholderMemoryCacheKey` y desactiva `crossfade` para que pinte de forma síncrona
 * en el frame 1 (0 ms) al regresar del detalle sin mostrar jamás `R.drawable.carga`.
 */
@Composable
fun rememberStableCoverRequest(
    data: Any? = null,
    model: Any? = data,
    transitionKey: String? = null,
    containerKey: String? = transitionKey,
    sizePx: Int? = null,
    targetSizePx: Int? = sizePx,
    allowHardware: Boolean = true,
    diskCacheKey: String? = null,
    memoryCacheKey: String? = null,
): ImageRequest {
    val actualData = model ?: data
    val actualKey = containerKey ?: transitionKey
    val actualSize = targetSizePx ?: sizePx
    val context = LocalContext.current
    return remember(context, actualData, actualKey, actualSize, allowHardware, diskCacheKey, memoryCacheKey) {
        val memCache = context.imageLoader.memoryCache
        val rawCachedKey = resolveCachedCoverKey(coverModel = actualData, transitionKey = actualKey)
        val cachedKey = rawCachedKey?.takeIf { memCache == null || memCache[it] != null }
        ImageRequest.Builder(context)
            .data(actualData)
            .apply {
                if (actualSize != null) size(actualSize)
                if (diskCacheKey != null) diskCacheKey(diskCacheKey)
                if (memoryCacheKey != null) memoryCacheKey(memoryCacheKey)
                if (cachedKey != null) {
                    placeholderMemoryCacheKey(cachedKey)
                    crossfade(false)
                } else {
                    crossfade(true)
                }
            }
            .allowHardware(allowHardware)
            .build()
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun isContainerTransitionActive(): Boolean {
    if (LocalMochiContainerHost.current != null) return false
    val sharedScope = LocalContainerTransformScope.current
    if (sharedScope?.isTransitionActive == true) return true
    val vis = LocalContainerTransformVisibility.current ?: return false
    return vis.transition.currentState != vis.transition.targetState
}

/**
 * Recorte dinámico acoplado directamente al ancho instantáneo de `bounds` durante la transición:
 * interpola sin desfase entre el radio de la tarjeta (o círculo) y las esquinas físicas de pantalla,
 * tanto con el muelle de apertura como al arrastrar el gesto de Predictive Back.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
private class MorphingCornerClip(
    private val key: String,
    private val fallbackStartRadius: Dp,
    private val endRadiusPx: Float,
) : SharedTransitionScope.OverlayClip {
    private val path = Path()

    override fun getClipPath(
        state: SharedTransitionScope.SharedContentState,
        bounds: Rect,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Path {
        val fromW = ContainerTransformRegistry.sourceWidths.get(key)
        val fromH = ContainerTransformRegistry.sourceHeights.get(key) ?: fromW
        val toW = ContainerTransformRegistry.targetWidth
        val t = if (fromW != null && toW > fromW + 1f) {
            ((bounds.width - fromW) / (toW - fromW)).coerceIn(0f, 1f)
        } else {
            1f
        }
        val recordedRadius = ContainerTransformRegistry.sourceRadii.get(key) ?: fallbackStartRadius
        val startPx = if (recordedRadius >= 900.dp) {
            val minDim = if (fromW != null && fromH != null) {
                minOf(fromW, fromH)
            } else {
                minOf(bounds.width, bounds.height)
            }
            minDim / 2f
        } else {
            with(density) { recordedRadius.toPx() }
        }
        val radius = lerp(startPx, endRadiusPx, t)
        path.rewind()
        path.addRoundRect(RoundRect(bounds, CornerRadius(radius)))
        return path
    }
}

private val screenCornerRadiusCache = java.util.WeakHashMap<View, Float>()

@Composable
private fun rememberMorphingCornerClip(key: String, startRadius: Dp): MorphingCornerClip {
    val view = LocalView.current
    val cachedScreenCornerPx = remember(view) {
        synchronized(screenCornerRadiusCache) {
            screenCornerRadiusCache.getOrPut(view) { screenCornerRadiusPx(view) }
        }
    }
    return remember(key, startRadius, cachedScreenCornerPx) {
        MorphingCornerClip(key, startRadius, cachedScreenCornerPx)
    }
}

private fun screenCornerRadiusPx(view: View): Float =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) roundedCornerRadiusPx(view) else 0f

@RequiresApi(Build.VERSION_CODES.S)
private fun roundedCornerRadiusPx(view: View): Float =
    view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f

/** Registra la tarjeta como origen de Mochi: `push(route, from)` la expande y al volver encoge hasta ella. */
@Composable
private fun Modifier.mochiContainerSource(host: MochiContainerHost, key: String, cornerRadius: Dp): Modifier {
    val sourceKey = remember(host, key) { mochiSourceKey(host.page, key) }
    DisposableEffect(host, sourceKey) {
        host.sources.mount(sourceKey)
        onDispose { host.sources.unmount(sourceKey) }
    }
    val color = MaterialTheme.colorScheme.background
    if (cornerRadius < CircleCornerRadius) return mochiNavSource(sourceKey, cornerRadius, color)
    // Mochi interpola el radio en píxeles: un círculo necesita su radio real, no el centinela.
    var minSizePx by remember(sourceKey) { mutableIntStateOf(0) }
    val radius = with(LocalDensity.current) { (minSizePx / 2f).toDp() }
    return onSizeChanged { minSizePx = minOf(it.width, it.height) }.mochiNavSource(sourceKey, radius, color)
}

/**
 * Modificador para la portada/contenedor del ítem pulsado (origen del container transform).
 *
 * Permanece 100 % opaco (`EnterTransition.None` / `ExitTransition.None`) debajo del destino
 * (`zIndexInOverlay = 1f`), garantizando opacidad combinada 1.0 en todo instante sin caídas de
 * alfa ni parpadeos de la carátula a mitad del vuelo.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.containerTransformSource(
    key: String?,
    cornerRadius: Dp = DefaultCardCornerRadius,
    coverModel: Any? = null,
): Modifier {
    if (key.isNullOrBlank()) return this
    LocalMochiContainerHost.current?.let { return mochiContainerSource(it, key, cornerRadius) }
    val sharedScope = LocalContainerTransformScope.current ?: return this
    val visibilityScope = LocalContainerTransformVisibility.current ?: return this
    val isActiveSource by remember(key) {
        derivedStateOf {
            ContainerTransformRegistry.activeTappedKey == key ||
                ContainerTransformRegistry.isTargetActive(key)
        }
    }
    if (!isActiveSource) return this

    val clip = rememberMorphingCornerClip(key, cornerRadius)
    val lastPlaced = remember(key, cornerRadius, coverModel) { FloatArray(2) { -1f } }

    return with(sharedScope) {
        this@containerTransformSource
            .onPlaced { coordinates ->
                val w = coordinates.size.width.toFloat()
                val h = coordinates.size.height.toFloat()
                if (w > 0f && h > 0f && (lastPlaced[0] != w || lastPlaced[1] != h)) {
                    lastPlaced[0] = w
                    lastPlaced[1] = h
                    if (ContainerTransformRegistry.sourceWidths.get(key) != w) {
                        ContainerTransformRegistry.sourceWidths.put(key, w)
                    }
                    if (ContainerTransformRegistry.sourceHeights.get(key) != h) {
                        ContainerTransformRegistry.sourceHeights.put(key, h)
                    }
                    if (ContainerTransformRegistry.sourceRadii.get(key) != cornerRadius) {
                        ContainerTransformRegistry.sourceRadii.put(key, cornerRadius)
                    }
                    if (coverModel != null && ContainerTransformRegistry.sourceCovers.get(key) != coverModel) {
                        ContainerTransformRegistry.sourceCovers.put(key, coverModel)
                    }
                }
            }
            .sharedBounds(
                sharedContentState = rememberSharedContentState(key),
                animatedVisibilityScope = visibilityScope,
                enter = EnterTransition.None,
                exit = ExitTransition.None,
                boundsTransform = SharedContainerBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                    ContentScale.FillWidth,
                    Alignment.TopCenter,
                ),
                clipInOverlayDuringTransition = clip,
            )
    }
}

/**
 * Modificador para la raíz a pantalla completa de cualquier vista de detalle (destino del container transform).
 * Se dibuja encima de la tarjeta origen (`zIndexInOverlay = 1f`) dentro del mismo `MorphingCornerClip`.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.containerTransformTarget(
    key: String?,
    sourceCornerRadius: Dp = DefaultCardCornerRadius,
): Modifier {
    if (key.isNullOrBlank()) return this
    if (LocalMochiContainerHost.current != null) return this
    val sharedScope = LocalContainerTransformScope.current ?: return this
    val visibilityScope = LocalContainerTransformVisibility.current ?: return this
    DisposableEffect(key) {
        ContainerTransformRegistry.registerActiveTarget(key)
        onDispose {
            ContainerTransformRegistry.unregisterActiveTarget(key)
        }
    }
    val clip = rememberMorphingCornerClip(key, sourceCornerRadius)

    return with(sharedScope) {
        this@containerTransformTarget
            .onSizeChanged { size ->
                if (size.width > 0) {
                    ContainerTransformRegistry.targetWidth = size.width.toFloat()
                }
            }
            .sharedBounds(
                sharedContentState = rememberSharedContentState(key),
                animatedVisibilityScope = visibilityScope,
                enter = fadeIn(tween(durationMillis = 250)),
                exit = fadeOut(tween(durationMillis = 220, delayMillis = 100)),
                boundsTransform = SharedContainerBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                    ContentScale.FillWidth,
                    Alignment.TopCenter,
                ),
                zIndexInOverlay = 1f,
                clipInOverlayDuringTransition = clip,
            )
    }
}
