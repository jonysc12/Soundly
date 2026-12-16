package com.soundly.feature.library.components

import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

private val MediaMenuCardShape = RoundedCornerShape(22.dp)
private val PlayerPopoverCardShape = RoundedCornerShape(26.dp)
private val MediaMenuArtworkDefaultShape = RoundedCornerShape(12.dp)
private val FreeformShadowColorFilter = ColorFilter.tint(Color.Black)

private val ItemLiftOpenSpring = spring<Float>(
    dampingRatio = 0.78f,
    stiffness = 430f,
)
private val PlayerPopoverOpenSpring = spring<Float>(
    dampingRatio = 0.82f,
    stiffness = Spring.StiffnessMedium,
)

/**
 * Presentation mode for [MediaContextMenuDialog]:
 * - [ItemLift]: iOS-style context menu that pops the actual item off the screen in its real shape
 *   above a blurred backdrop, paired with a compact floating action list below it.
 * - [PlayerPopover]: Dedicated Now Playing floating popover anchored directly to the player's
 *   overflow button (no lifted item card).
 */
@Immutable
enum class MediaMenuPresentation {
    ItemLift,
    PlayerPopover,
}

/**
 * Controls how a lifted item preview renders its backing and drop shadow above the blur.
 */
@Immutable
sealed interface MediaPreviewBacking {
    /**
     * Irregular or borderless silhouette (e.g. Cookie6Sided artist, circle, tilted album sleeve,
     * borderless grid tile): zero extra box wrapper, transparent corners preserved, soft
     * alpha-silhouette drop shadow on API 31+.
     */
    @Immutable
    data object Freeform : MediaPreviewBacking

    /**
     * Card that already draws its own filled rounded background (e.g. library row card, bento
     * card, stacked deck card, Home song card): zero extra platter, matching rounded shadow.
     */
    @Immutable
    data class Rounded(val cornerRadius: Dp) : MediaPreviewBacking

    /**
     * Transparent-background list row (e.g. song row, playlist row, artist list row): gently fades
     * in a crisp surface platter behind the exact captured row as it lifts off the list.
     */
    @Immutable
    data class Surface(val cornerRadius: Dp = 20.dp) : MediaPreviewBacking
}

internal data class CapturedMediaPreview(
    val origin: Rect,
    val bitmap: ImageBitmap,
    val anchor: MediaMenuAnchor,
    val backing: MediaPreviewBacking,
    val capturedAtMs: Long,
)

/**
 * Coordinates one-shot item snapshots and hides the original item while its lifted preview is
 * visible above the blurred backdrop. Zero allocations and zero Compose state reads during scroll.
 */
internal object MediaMenuCaptureController {
    private const val PREVIEW_TTL_MS = 2_500L
    private const val ORIGIN_TOLERANCE_PX = 4f

    @Volatile
    private var latestPreview: CapturedMediaPreview? = null

    @Volatile
    private var hiddenAnchor: MediaMenuAnchor? = null

    fun recordPreview(preview: CapturedMediaPreview) {
        latestPreview = preview
    }

    fun claimPreviewFor(origin: Rect?, nowMs: Long = currentTimeMs()): CapturedMediaPreview? {
        if (origin == null) return null
        val candidate = latestPreview ?: return null
        if (nowMs - candidate.capturedAtMs > PREVIEW_TTL_MS) {
            latestPreview = null
            return null
        }
        val matches = abs(candidate.origin.left - origin.left) <= ORIGIN_TOLERANCE_PX &&
            abs(candidate.origin.top - origin.top) <= ORIGIN_TOLERANCE_PX &&
            abs(candidate.origin.width - origin.width) <= ORIGIN_TOLERANCE_PX &&
            abs(candidate.origin.height - origin.height) <= ORIGIN_TOLERANCE_PX
        if (!matches) return null
        latestPreview = null
        return candidate
    }

    fun isHidden(anchor: MediaMenuAnchor): Boolean = hiddenAnchor === anchor

    fun hideAnchor(anchor: MediaMenuAnchor) {
        val previous = hiddenAnchor
        if (previous === anchor) return
        hiddenAnchor = anchor
        previous?.invalidateDraw()
        anchor.invalidateDraw()
    }

    fun unhideAnchor(anchor: MediaMenuAnchor) {
        if (hiddenAnchor !== anchor) return
        hiddenAnchor = null
        anchor.invalidateDraw()
    }

    fun clearAll() {
        val previous = hiddenAnchor
        hiddenAnchor = null
        latestPreview = null
        previous?.invalidateDraw()
    }

    private fun currentTimeMs(): Long = runCatching { SystemClock.uptimeMillis() }.getOrElse { System.currentTimeMillis() }
}

/**
 * Lightweight screen-bounds and on-demand pixel-snapshot anchor for any media item.
 *
 * During normal scrolling this incurs zero GraphicsLayer allocations and zero recompositions:
 * `draw()` is a single reference comparison followed by `drawContent()`. When triggered, a single
 * transient `GraphicsLayer` records the exact composable subtree (preserving rounded corners,
 * `Cookie6Sided`, circles, tilted sleeves, etc.), produces an `ImageBitmap`, and releases the
 * layer immediately.
 */
internal class MediaMenuAnchor(
    val backing: MediaPreviewBacking = MediaPreviewBacking.Freeform,
) {
    internal var coordinates: LayoutCoordinates? = null
    private var node: MediaMenuAnchorNode? = null
    private var pendingCapture: CompletableDeferred<ImageBitmap?>? = null

    val modifier: Modifier = MediaMenuAnchorElement(this)

    fun bounds(): Rect? = coordinates?.screenBounds()

    internal fun attachNode(anchorNode: MediaMenuAnchorNode) {
        node = anchorNode
        if (MediaMenuCaptureController.isHidden(this)) {
            anchorNode.invalidateDraw()
        }
    }

    internal fun detachNode(anchorNode: MediaMenuAnchorNode) {
        if (node === anchorNode) {
            node = null
            pendingCapture?.complete(null)
            pendingCapture = null
        }
    }

    internal fun invalidateDraw() {
        val attachedNode = node ?: return
        if (attachedNode.isAttached) {
            attachedNode.invalidateDraw()
        }
    }

    internal fun consumePendingCapture(): CompletableDeferred<ImageBitmap?>? {
        val pending = pendingCapture ?: return null
        pendingCapture = null
        return pending
    }

    /**
     * Captures the exact visual pixels of this anchor on the next draw frame (typically ~4–12 ms)
     * and invokes [onReady] on the Main thread with the item's screen [Rect]. Falls back cleanly
     * without delaying or blocking if the node is detached or capture times out.
     */
    fun captureAndLaunch(onReady: (Rect?) -> Unit) {
        val origin = bounds()
        val attachedNode = node
        if (origin == null || attachedNode == null || !attachedNode.isAttached) {
            onReady(origin)
            return
        }
        pendingCapture?.complete(null)
        val deferred = CompletableDeferred<ImageBitmap?>()
        pendingCapture = deferred
        attachedNode.invalidateDraw()
        attachedNode.coroutineScope.launch {
            val bitmap = withTimeoutOrNull(140L) { deferred.await() }
            if (bitmap != null && bitmap.width > 0 && bitmap.height > 0) {
                MediaMenuCaptureController.recordPreview(
                    CapturedMediaPreview(
                        origin = origin,
                        bitmap = bitmap,
                        anchor = this@MediaMenuAnchor,
                        backing = backing,
                        capturedAtMs = runCatching { SystemClock.uptimeMillis() }.getOrElse { System.currentTimeMillis() },
                    )
                )
            }
            onReady(origin)
        }
    }
}

private data class MediaMenuAnchorElement(
    val anchor: MediaMenuAnchor,
) : ModifierNodeElement<MediaMenuAnchorNode>() {
    override fun create(): MediaMenuAnchorNode = MediaMenuAnchorNode(anchor)

    override fun update(node: MediaMenuAnchorNode) {
        if (node.anchor !== anchor) {
            val previous = node.anchor
            previous.detachNode(node)
            node.anchor = anchor
            anchor.attachNode(node)
            if (MediaMenuCaptureController.isHidden(previous) || MediaMenuCaptureController.isHidden(anchor)) {
                node.invalidateDraw()
            }
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "mediaMenuAnchor"
    }
}

internal class MediaMenuAnchorNode(
    var anchor: MediaMenuAnchor,
) : Modifier.Node(), LayoutAwareModifierNode, DrawModifierNode {
    override fun onAttach() {
        anchor.attachNode(this)
    }

    override fun onDetach() {
        anchor.detachNode(this)
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        anchor.coordinates = coordinates
    }

    override fun ContentDrawScope.draw() {
        if (MediaMenuCaptureController.isHidden(anchor)) {
            return
        }
        val pending = anchor.consumePendingCapture()
        if (pending != null) {
            val widthPx = size.width.roundToInt()
            val heightPx = size.height.roundToInt()
            if (widthPx <= 0 || heightPx <= 0) {
                pending.complete(null)
                drawContent()
                return
            }
            val graphicsContext = requireGraphicsContext()
            val layer = graphicsContext.createGraphicsLayer()
            try {
                layer.record(size = IntSize(widthPx, heightPx)) {
                    this@draw.drawContent()
                }
                drawLayer(layer)
            } catch (_: Throwable) {
                graphicsContext.releaseGraphicsLayer(layer)
                pending.complete(null)
                drawContent()
                return
            }
            coroutineScope.launch {
                try {
                    val bitmap = layer.toImageBitmap()
                    pending.complete(bitmap)
                } catch (_: Throwable) {
                    pending.complete(null)
                } finally {
                    graphicsContext.releaseGraphicsLayer(layer)
                }
            }
            return
        }
        drawContent()
    }
}

private fun LayoutCoordinates.screenBounds(): Rect? {
    if (!isAttached) return null
    val start = localToScreen(Offset.Zero)
    val end = localToScreen(Offset(size.width.toFloat(), size.height.toFloat()))
    if (!start.x.isFinite() || !start.y.isFinite() || !end.x.isFinite() || !end.y.isFinite()) return null
    if (start.x == end.x || start.y == end.y) return null
    return Rect(minOf(start.x, end.x), minOf(start.y, end.y), maxOf(start.x, end.x), maxOf(start.y, end.y))
}

internal data class ItemLiftPlacement(
    val previewRect: Rect,
    val menuLeft: Float,
    val menuTop: Float,
    val menuMaxHeight: Float,
    val menuPivotX: Float,
)

internal fun computeItemLiftPlacement(
    safeRect: Rect,
    origin: Rect,
    menuWidth: Float,
    menuNaturalHeight: Float,
    gapPx: Float,
    minMenuHeightPx: Float,
): ItemLiftPlacement {
    val origW = origin.width.coerceAtLeast(1f)
    val origH = origin.height.coerceAtLeast(1f)
    val maxPreviewW = safeRect.width.coerceAtLeast(1f)
    val maxPreviewH = ((safeRect.height - gapPx - minMenuHeightPx)
        .coerceAtMost(safeRect.height * 0.44f))
        .coerceAtLeast(minOf(origH, safeRect.height * 0.34f).coerceAtLeast(1f))

    val fitScale = minOf(maxPreviewW / origW, maxPreviewH / origH)
    val liftScale = when {
        fitScale >= 1.035f && origW <= maxPreviewW * 0.90f -> 1.035f
        fitScale >= 1f -> 1f
        else -> fitScale
    }
    val targetW = (origW * liftScale).coerceAtMost(maxPreviewW)
    val targetH = (origH * liftScale).coerceAtMost(maxPreviewH)

    val previewLeft = (origin.center.x - targetW / 2f)
        .coerceIn(safeRect.left, (safeRect.right - targetW).coerceAtLeast(safeRect.left))

    val clampedMenuW = menuWidth.coerceAtMost(safeRect.width)
    val isNarrowCard = targetW < safeRect.width * 0.72f
    val rawMenuLeft = when {
        isNarrowCard && origin.center.x < safeRect.center.x - 16f -> previewLeft
        isNarrowCard && origin.center.x > safeRect.center.x + 16f -> previewLeft + targetW - clampedMenuW
        else -> previewLeft + (targetW - clampedMenuW) / 2f
    }
    val menuLeft = rawMenuLeft.coerceIn(safeRect.left, (safeRect.right - clampedMenuW).coerceAtLeast(safeRect.left))

    val desiredMenuH = menuNaturalHeight.coerceAtMost((safeRect.height - targetH - gapPx).coerceAtLeast(minMenuHeightPx))
    val idealPreviewTop = origin.top - (targetH - origH) / 2f
    val maxPreviewTop = (safeRect.bottom - targetH - gapPx - desiredMenuH).coerceAtLeast(safeRect.top)
    val previewTop = idealPreviewTop.coerceIn(safeRect.top, maxPreviewTop)
    val menuTop = previewTop + targetH + gapPx
    val menuMaxHeight = (safeRect.bottom - menuTop).coerceAtLeast(minMenuHeightPx)
    val menuPivotX = if (clampedMenuW > 0f) {
        ((previewLeft + targetW / 2f - menuLeft) / clampedMenuW).coerceIn(0.15f, 0.85f)
    } else 0.5f

    return ItemLiftPlacement(
        previewRect = Rect(previewLeft, previewTop, previewLeft + targetW, previewTop + targetH),
        menuLeft = menuLeft,
        menuTop = menuTop,
        menuMaxHeight = menuMaxHeight,
        menuPivotX = menuPivotX,
    )
}

internal data class PlayerPopoverPlacement(
    val left: Float,
    val top: Float,
    val maxHeight: Float,
    val pivotX: Float,
    val pivotY: Float,
)

internal fun computePlayerPopoverPlacement(
    safeRect: Rect,
    anchorRect: Rect?,
    menuWidth: Float,
    menuNaturalHeight: Float,
    gapPx: Float,
): PlayerPopoverPlacement {
    val clampedW = menuWidth.coerceAtMost(safeRect.width)
    if (anchorRect == null) {
        val left = (safeRect.right - clampedW).coerceAtLeast(safeRect.left)
        val top = safeRect.top + 8f
        val maxH = (safeRect.bottom - top).coerceAtLeast(1f)
        return PlayerPopoverPlacement(left, top, maxH, pivotX = 0.88f, pivotY = 0.08f)
    }

    val openFromRight = anchorRect.center.x >= safeRect.center.x
    val rawLeft = if (openFromRight) anchorRect.right - clampedW else anchorRect.left
    val left = rawLeft.coerceIn(safeRect.left, (safeRect.right - clampedW).coerceAtLeast(safeRect.left))
    val pivotX = if (clampedW > 0f) {
        ((anchorRect.center.x - left) / clampedW).coerceIn(0.08f, 0.92f)
    } else if (openFromRight) 0.88f else 0.12f

    val spaceBelow = (safeRect.bottom - (anchorRect.bottom + gapPx)).coerceAtLeast(0f)
    val spaceAbove = ((anchorRect.top - gapPx) - safeRect.top).coerceAtLeast(0f)
    val openBelow = spaceBelow >= menuNaturalHeight || spaceBelow >= spaceAbove

    return if (openBelow) {
        val clampedH = menuNaturalHeight.coerceAtMost(safeRect.height)
        val top = (anchorRect.bottom + gapPx).coerceIn(safeRect.top, (safeRect.bottom - clampedH).coerceAtLeast(safeRect.top))
        val maxH = (safeRect.bottom - top).coerceAtLeast(1f)
        PlayerPopoverPlacement(left, top, maxH, pivotX = pivotX, pivotY = 0f)
    } else {
        val clampedH = menuNaturalHeight.coerceAtMost(safeRect.height)
        val top = (anchorRect.top - gapPx - clampedH).coerceIn(safeRect.top, (safeRect.bottom - clampedH).coerceAtLeast(safeRect.top))
        val maxH = ((anchorRect.top - gapPx) - top).coerceAtLeast(clampedH).coerceAtMost(safeRect.height)
        PlayerPopoverPlacement(left, top, maxH, pivotX = pivotX, pivotY = 1f)
    }
}

/**
 * Context menu with two cohesive global presentations:
 * - [MediaMenuPresentation.ItemLift]: pops the exact item off the blurred screen in its real shape.
 * - [MediaMenuPresentation.PlayerPopover]: distinct anchored floating popover for the player's
 *   overflow button without lifting an item card.
 */
@Composable
fun MediaContextMenuDialog(
    itemKey: Any?,
    onDismissRequest: () -> Unit,
    origin: Rect? = null,
    presentation: MediaMenuPresentation = MediaMenuPresentation.ItemLift,
    header: @Composable (onClose: () -> Unit) -> Unit = {},
    actions: LazyListScope.() -> Unit,
) {
    val hostView = LocalView.current
    val progress = remember(itemKey) { Animatable(0f) }
    val currentDismiss by rememberUpdatedState(onDismissRequest)
    var closing by remember(itemKey) { mutableStateOf(false) }
    val close: () -> Unit = remember { { closing = true } }

    val capturedPreview = remember(itemKey, origin, presentation) {
        if (presentation == MediaMenuPresentation.ItemLift) {
            MediaMenuCaptureController.claimPreviewFor(origin)
        } else {
            null
        }
    }

    DisposableEffect(capturedPreview) {
        if (capturedPreview != null) {
            MediaMenuCaptureController.hideAnchor(capturedPreview.anchor)
        }
        onDispose {
            if (capturedPreview != null) {
                MediaMenuCaptureController.unhideAnchor(capturedPreview.anchor)
            }
        }
    }

    LaunchedEffect(itemKey, closing, presentation) {
        if (closing) {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 195, easing = FastOutSlowInEasing),
            )
            currentDismiss()
        } else {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = if (presentation == MediaMenuPresentation.PlayerPopover) {
                    PlayerPopoverOpenSpring
                } else {
                    ItemLiftOpenSpring
                },
            )
        }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        BlurMediaMenuBackdrop(
            view = hostView,
            progress = progress.asState(),
            maxRadiusDp = if (presentation == MediaMenuPresentation.PlayerPopover) 10.dp else 18.dp,
        )
    }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        ConfigureMediaContextWindow()
        val scrim = MaterialTheme.colorScheme.scrim
        val interaction = remember { MutableInteractionSource() }
        val scrimAlpha = when {
            presentation == MediaMenuPresentation.PlayerPopover -> if (Build.VERSION.SDK_INT >= 31) 0.22f else 0.44f
            Build.VERSION.SDK_INT >= 31 -> 0.28f
            else -> 0.54f
        }
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                    .background(scrim.copy(alpha = scrimAlpha))
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClickLabel = stringResource(R.string.cd_close),
                        onClick = close,
                    ),
            )
            when {
                presentation == MediaMenuPresentation.PlayerPopover -> {
                    AnchoredPlayerPopoverMenu(
                        anchorRect = origin,
                        progress = progress.asState(),
                        actions = actions,
                    )
                }
                capturedPreview != null -> {
                    LiftedSnapshotContextMenu(
                        preview = capturedPreview,
                        progress = progress.asState(),
                        actions = actions,
                    )
                }
                else -> {
                    AnchoredFallbackMediaMenu(
                        origin = origin,
                        progress = progress.asState(),
                        header = { header(close) },
                        actions = actions,
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LiftedSnapshotContextMenu(
    preview: CapturedMediaPreview,
    progress: State<Float>,
    actions: LazyListScope.() -> Unit,
) {
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    var rootBounds by remember { mutableStateOf<Rect?>(null) }
    var safeBounds by remember { mutableStateOf<Rect?>(null) }

    val freeformShadowEffect = remember(density, preview.backing) {
        if (preview.backing is MediaPreviewBacking.Freeform && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RenderEffect.createBlurEffect(
                with(density) { 14.dp.toPx() },
                with(density) { 14.dp.toPx() },
                Shader.TileMode.DECAL,
            ).asComposeRenderEffect()
        } else {
            null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootBounds = it.screenBounds() }
    ) {
        // Invisible safe-area probe respecting status/navigation bars + margins.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .onGloballyPositioned { safeBounds = it.screenBounds() }
        )

        val root = rootBounds
        val safe = safeBounds
        if (root != null && safe != null) {
            val gapPx = with(density) { 10.dp.toPx() }
            val minMenuHeightPx = with(density) { 160.dp.toPx() }
            val maxMenuWidthPx = with(density) { 304.dp.toPx() }.coerceAtMost(safe.width)

            Layout(
                modifier = Modifier.fillMaxSize(),
                content = {
                    // Child 0: Floating compact iOS action list
                    Surface(
                        modifier = Modifier.widthIn(min = 248.dp, max = 304.dp),
                        shape = MediaMenuCardShape,
                        color = colors.surfaceContainerHigh.copy(alpha = 0.96f),
                        border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.30f)),
                    ) {
                        LazyColumn(
                            contentPadding = PaddingValues(vertical = 6.dp),
                            content = actions,
                        )
                    }

                    // Child 1: The exact lifted item bitmap preserving its original visual shape
                    LiftedItemPreviewSurface(
                        preview = preview,
                        progress = progress,
                        freeformShadowEffect = freeformShadowEffect,
                    )
                },
            ) { measurables, constraints ->
                val menuMeasurable = measurables[0]
                val previewMeasurable = measurables[1]

                val menuMaxW = maxMenuWidthPx.roundToInt().coerceAtMost(constraints.maxWidth)
                val initialMenuPlaceable = menuMeasurable.measure(
                    Constraints(
                        minWidth = minOf(248.dp.roundToPx(), menuMaxW),
                        maxWidth = menuMaxW,
                        minHeight = 0,
                        maxHeight = safe.height.roundToInt().coerceAtLeast(1),
                    )
                )

                val placement = computeItemLiftPlacement(
                    safeRect = safe,
                    origin = preview.origin,
                    menuWidth = initialMenuPlaceable.width.toFloat(),
                    menuNaturalHeight = initialMenuPlaceable.height.toFloat(),
                    gapPx = gapPx,
                    minMenuHeightPx = minMenuHeightPx,
                )

                val finalMenuPlaceable = if (initialMenuPlaceable.height > placement.menuMaxHeight.roundToInt()) {
                    menuMeasurable.measure(
                        Constraints(
                            minWidth = initialMenuPlaceable.width,
                            maxWidth = initialMenuPlaceable.width,
                            minHeight = 0,
                            maxHeight = placement.menuMaxHeight.roundToInt().coerceAtLeast(1),
                        )
                    )
                } else {
                    initialMenuPlaceable
                }

                val targetW = placement.previewRect.width.roundToInt().coerceAtLeast(1)
                val targetH = placement.previewRect.height.roundToInt().coerceAtLeast(1)
                val previewPlaceable = previewMeasurable.measure(Constraints.fixed(targetW, targetH))

                val previewX = (placement.previewRect.left - root.left).roundToInt()
                val previewY = (placement.previewRect.top - root.top).roundToInt()
                val menuX = (placement.menuLeft - root.left).roundToInt()
                val menuY = (placement.menuTop - root.top).roundToInt()

                val originCenterX = preview.origin.center.x
                val originCenterY = preview.origin.center.y
                val targetCenterX = placement.previewRect.center.x
                val targetCenterY = placement.previewRect.center.y
                val startScale = (preview.origin.width / placement.previewRect.width).coerceIn(0.4f, 2.5f)

                layout(constraints.maxWidth, constraints.maxHeight) {
                    // Place menu first (below), then lifted item on top so shadow/overlap stays crisp.
                    finalMenuPlaceable.placeRelativeWithLayer(menuX, menuY) {
                        val t = progress.value
                        val reveal = ((t - 0.14f) / 0.86f).coerceIn(0f, 1f)
                        val scale = 0.88f + 0.12f * reveal + ((t - 1f).coerceAtLeast(0f) * 0.22f)
                        alpha = reveal
                        scaleX = scale
                        scaleY = scale
                        translationY = -10.dp.toPx() * (1f - reveal)
                        shadowElevation = 18.dp.toPx() * reveal
                        shape = MediaMenuCardShape
                        clip = false
                        transformOrigin = TransformOrigin(placement.menuPivotX, 0f)
                    }
                    previewPlaceable.placeRelativeWithLayer(previewX, previewY) {
                        val t = progress.value
                        val scale = startScale + (1f - startScale) * t
                        translationX = (originCenterX - targetCenterX) * (1f - t)
                        translationY = (originCenterY - targetCenterY) * (1f - t)
                        scaleX = scale
                        scaleY = scale
                    }
                }
            }
        }
    }
}

@Composable
private fun LiftedItemPreviewSurface(
    preview: CapturedMediaPreview,
    progress: State<Float>,
    freeformShadowEffect: androidx.compose.ui.graphics.RenderEffect?,
) {
    val colors = MaterialTheme.colorScheme
    when (val backing = preview.backing) {
        is MediaPreviewBacking.Surface -> {
            val shape = remember(backing.cornerRadius) { RoundedCornerShape(backing.cornerRadius) }
            Box(modifier = Modifier.fillMaxSize()) {
                // Smoothly materializes a clean rounded surface card behind transparent list rows.
                Surface(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            val t = progress.value.coerceIn(0f, 1f)
                            alpha = t
                            shadowElevation = 18.dp.toPx() * t
                            this.shape = shape
                            clip = false
                        },
                    shape = shape,
                    color = colors.surfaceContainerHigh,
                    border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.28f)),
                    content = {},
                )
                Image(
                    bitmap = preview.bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .matchParentSize()
                        .clip(shape),
                )
            }
        }

        is MediaPreviewBacking.Rounded -> {
            val shape = remember(backing.cornerRadius) { RoundedCornerShape(backing.cornerRadius) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val t = progress.value.coerceIn(0f, 1f)
                        shadowElevation = 20.dp.toPx() * t
                        this.shape = shape
                        clip = false
                    }
            ) {
                Image(
                    bitmap = preview.bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }

        MediaPreviewBacking.Freeform -> {
            Box(modifier = Modifier.fillMaxSize()) {
                if (freeformShadowEffect != null) {
                    Image(
                        bitmap = preview.bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        colorFilter = FreeformShadowColorFilter,
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer {
                                val t = progress.value.coerceIn(0f, 1f)
                                translationY = 8.dp.toPx() * t
                                alpha = 0.28f * t
                                renderEffect = freeformShadowEffect
                            },
                    )
                }
                Image(
                    bitmap = preview.bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }
    }
}

@Composable
private fun AnchoredPlayerPopoverMenu(
    anchorRect: Rect?,
    progress: State<Float>,
    actions: LazyListScope.() -> Unit,
) {
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    var rootBounds by remember { mutableStateOf<Rect?>(null) }
    var safeBounds by remember { mutableStateOf<Rect?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootBounds = it.screenBounds() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .onGloballyPositioned { safeBounds = it.screenBounds() }
        )

        val root = rootBounds
        val safe = safeBounds
        if (root != null && safe != null) {
            val gapPx = with(density) { 8.dp.toPx() }
            val popoverWidthDp = 286.dp
            val containerColor = if (isDark) {
                colors.surfaceContainerHigh.copy(alpha = 0.94f)
            } else {
                colors.surfaceContainerLowest.copy(alpha = 0.96f)
            }
            val borderColor = if (isDark) {
                Color.White.copy(alpha = 0.14f)
            } else {
                colors.outlineVariant.copy(alpha = 0.36f)
            }

            Layout(
                modifier = Modifier.fillMaxSize(),
                content = {
                    Surface(
                        modifier = Modifier
                            .width(popoverWidthDp)
                            .heightIn(max = with(density) { safe.height.toDp() }),
                        shape = PlayerPopoverCardShape,
                        color = containerColor,
                        border = BorderStroke(0.8.dp, borderColor),
                    ) {
                        LazyColumn(
                            contentPadding = PaddingValues(vertical = 8.dp),
                            content = actions,
                        )
                    }
                },
            ) { measurables, constraints ->
                val menuMeasurable = measurables.single()
                val maxW = minOf(popoverWidthDp.roundToPx(), safe.width.roundToInt().coerceAtLeast(1))
                val initial = menuMeasurable.measure(
                    Constraints(
                        minWidth = maxW,
                        maxWidth = maxW,
                        minHeight = 0,
                        maxHeight = safe.height.roundToInt().coerceAtLeast(1),
                    )
                )
                val placement = computePlayerPopoverPlacement(
                    safeRect = safe,
                    anchorRect = anchorRect,
                    menuWidth = initial.width.toFloat(),
                    menuNaturalHeight = initial.height.toFloat(),
                    gapPx = gapPx,
                )
                val finalPlaceable = if (initial.height > placement.maxHeight.roundToInt()) {
                    menuMeasurable.measure(
                        Constraints(
                            minWidth = initial.width,
                            maxWidth = initial.width,
                            minHeight = 0,
                            maxHeight = placement.maxHeight.roundToInt().coerceAtLeast(1),
                        )
                    )
                } else {
                    initial
                }

                val menuX = (placement.left - root.left).roundToInt()
                val menuY = (placement.top - root.top).roundToInt()
                layout(constraints.maxWidth, constraints.maxHeight) {
                    finalPlaceable.placeRelativeWithLayer(menuX, menuY) {
                        val t = progress.value
                        val clamped = t.coerceIn(0f, 1f)
                        val scale = 0.84f + 0.16f * t
                        alpha = (clamped * 1.45f).coerceIn(0f, 1f)
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(placement.pivotX, placement.pivotY)
                        shadowElevation = 24.dp.toPx() * clamped
                        shape = PlayerPopoverCardShape
                        clip = false
                    }
                }
            }
        }
    }
}

@Composable
private fun AnchoredFallbackMediaMenu(
    origin: Rect?,
    progress: State<Float>,
    header: @Composable () -> Unit,
    actions: LazyListScope.() -> Unit,
    modifier: Modifier,
) {
    var safeBounds by remember { mutableStateOf<Rect?>(null) }
    var restingHeader by remember { mutableStateOf<Rect?>(null) }
    val shape = MediaMenuCardShape
    val colors = MaterialTheme.colorScheme

    Layout(
        modifier = modifier.onGloballyPositioned { safeBounds = it.screenBounds() },
        content = {
            Column(
                modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier.onGloballyPositioned { restingHeader = it.screenBounds() },
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().graphicsLayer {
                            val t = progress.value
                            val clamped = t.coerceIn(0f, 1f)
                            val frame = restingHeader
                            if (origin != null && frame != null) {
                                val startScale = minOf(origin.width / frame.width, origin.height / frame.height)
                                    .coerceIn(0.45f, 1.18f)
                                translationX = (origin.center.x - frame.center.x) * (1f - t)
                                translationY = (origin.center.y - frame.center.y) * (1f - t)
                                scaleX = startScale + (1f - startScale) * t
                            } else {
                                translationY = 7.dp.toPx() * (1f - t)
                                scaleX = 0.95f + 0.05f * t
                            }
                            scaleY = scaleX
                            alpha = (clamped * 6f).coerceIn(0f, 1f)
                            shadowElevation = 14.dp.toPx() * clamped
                            this.shape = shape
                        },
                        shape = shape,
                        color = colors.surfaceContainerHigh,
                        border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.28f)),
                        content = header,
                    )
                }
                Surface(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false).graphicsLayer {
                        val reveal = ((progress.value - 0.22f) / 0.78f).coerceIn(0f, 1f)
                        alpha = reveal
                        translationY = -8.dp.toPx() * (1f - reveal)
                        scaleY = 0.94f + 0.06f * reveal
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    },
                    shape = shape,
                    color = colors.surfaceContainer,
                    border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.28f)),
                ) {
                    LazyColumn(contentPadding = PaddingValues(vertical = 5.dp), content = actions)
                }
            }
        },
    ) { measurables, constraints ->
        val menu = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val frame = safeBounds
        val left = if (frame != null && origin != null) {
            (origin.center.x - frame.left - menu.width / 2f).roundToInt().coerceIn(0, width - menu.width)
        } else (width - menu.width) / 2
        val top = if (frame != null && origin != null) {
            (origin.top - frame.top - 6.dp.toPx()).roundToInt().coerceIn(0, height - menu.height)
        } else (height - menu.height) / 2
        layout(width, height) { menu.place(left, top) }
    }
}

@Composable
fun MediaContextMenuHeader(
    title: String,
    subtitle: String,
    artwork: Any?,
    fallbackIcon: ImageVector,
    onClose: () -> Unit,
    artworkShape: Shape = MediaMenuArtworkDefaultShape,
) {
    val context = LocalContext.current
    val artworkRequest = remember(context, artwork) {
        if (artwork != null && artwork.toString().isNotBlank()) {
            ImageRequest.Builder(context)
                .data(artwork)
                .size(192)
                .crossfade(true)
                .build()
        } else null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(artworkShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            if (artworkRequest != null) {
                AsyncImage(
                    model = artworkRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        IconButton(onClick = onClose) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.S)
@Composable
private fun BlurMediaMenuBackdrop(
    view: View,
    progress: State<Float>,
    maxRadiusDp: Dp = 18.dp,
) {
    val radius = with(LocalDensity.current) { maxRadiusDp.toPx() }
    LaunchedEffect(view, radius, progress) {
        // Quantize the animation so RenderEffect does not allocate on every frame.
        val steps = 8
        val effects = arrayOfNulls<RenderEffect>(steps + 1)
        try {
            snapshotFlow { (progress.value.coerceIn(0f, 1f) * steps).roundToInt().coerceIn(0, steps) }
                .collect { step ->
                    val effect = if (step == 0) null else effects[step] ?: run {
                        val amount = radius * step / steps
                        RenderEffect.createBlurEffect(amount, amount, Shader.TileMode.CLAMP)
                            .also { effects[step] = it }
                    }
                    view.setRenderEffect(effect)
                }
        } finally {
            view.setRenderEffect(null)
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun ConfigureMediaContextWindow() {
    val view = LocalView.current
    val lightBars = MaterialTheme.colorScheme.background.luminance() > 0.5f
    DisposableEffect(view, lightBars) {
        val window = (view as? DialogWindowProvider)?.window
            ?: (view.parent as? DialogWindowProvider)?.window
        if (window != null) {
            window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            window.setWindowAnimations(0)
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarDividerColor = android.graphics.Color.TRANSPARENT
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = lightBars
                isAppearanceLightNavigationBars = lightBars
            }
        }
        onDispose { }
    }
}
