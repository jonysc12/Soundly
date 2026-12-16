package com.soundly.ui.componentes

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * El color de la propia carátula, boca abajo y reducido a una malla, para que el
 * reproductor se pare encima.
 *
 * No hay cuantizador por ningún lado. La carátula se promedia en una rejilla de
 * [MESH_GRID] cuadrada de medias; la fila contra la costura se deja en su sitio,
 * y todo lo que va por debajo se voltea y luego se rota de lado — ver
 * [rotatedBelowSeam]. Lo que sostiene el fondo son los colores de la propia
 * carátula, más o menos en las proporciones de la propia carátula (nueve décimos
 * de negro siguen siendo nueve décimos de negro) y con los vecinos de cada celda
 * exactamente los que eran en la fuente, pero no alineados en la *posición*
 * original: un volteo por sí solo se lee como un reflejo en cualquier carátula
 * con estructura real — una cara, un horizonte, un logo — por tosca que sea la
 * rejilla, porque la disposición sigue cuadrando columna a columna con lo que hay
 * en pantalla encima. La rotación es lo que rompe ese emparejamiento columna a
 * columna; la tosquedad sólo evita que una celda suelta sea reconocible.
 *
 * Se guarda como un bitmap diminuto en vez de una lista de colores porque es
 * justo lo que el hardware quiere: un [DrawScope.drawImage] con filtrado
 * bilineal interpola el resultado entero gratis.
 */
@Immutable
internal class ArtworkMesh internal constructor(internal val image: ImageBitmap)

/**
 * La malla de la carátula en [artworkUri], o null hasta que se haya leído una.
 *
 * [artworkUri] es la misma URL que ya usa la carátula grande, así que esto es
 * una decodificación pequeña sobre el resultado compartido de Coil en vez de
 * otra descarga.
 */
@Composable
internal fun rememberArtworkMesh(
    artworkUri: Uri?,
    artworkBitmap: Bitmap? = null,
): ArtworkMesh? {
    val context = LocalContext.current
    val key = artworkUri?.toString()
    val heldMesh = remember { mutableStateOf<ArtworkMesh?>(null) }
    val verifiedBitmap = remember(key, artworkBitmap) {
        if (key != null && artworkBitmap != null && !artworkBitmap.isRecycled && verifiedBitmapUriOf(artworkBitmap) == key) {
            artworkBitmap
        } else {
            null
        }
    }
    val initialCached = remember(key, verifiedBitmap) {
        if (key == null) {
            null
        } else {
            synchronized(meshCacheLock) { meshCache[key] } ?: run {
                if (verifiedBitmap != null) {
                    runCatching { meshOf(verifiedBitmap, key.hashCode()) }.getOrNull()?.also { computed ->
                        synchronized(meshCacheLock) { meshCache[key] = computed }
                    }
                } else {
                    null
                }
            }
        }
    }
    var mesh by remember(key) {
        mutableStateOf(if (key == null) null else (initialCached ?: heldMesh.value))
    }
    var meshUrl by remember(key) {
        mutableStateOf(if (key != null && initialCached != null) key else null)
    }
    if (key == null) {
        if (mesh != null) mesh = null
        if (heldMesh.value != null) heldMesh.value = null
    } else if (initialCached != null && meshUrl != key) {
        mesh = initialCached
        meshUrl = key
        heldMesh.value = initialCached
    }

    LaunchedEffect(key, artworkUri, initialCached) {
        if (key == null) {
            mesh = null
            heldMesh.value = null
            return@LaunchedEffect
        }
        if (meshUrl == key && mesh != null) {
            heldMesh.value = mesh
            return@LaunchedEffect
        }
        val cachedNow = synchronized(meshCacheLock) { meshCache[key] }
        if (cachedNow != null) {
            mesh = cachedNow
            meshUrl = key
            heldMesh.value = cachedNow
            return@LaunchedEffect
        }
        val request = ImageRequest.Builder(context)
            .data(artworkUri)
            .size(MESH_PX)
            // Sin hardware: la carátula se lee píxel a píxel de vuelta.
            .allowHardware(false)
            .build()
        repeat(MESH_ATTEMPTS) { attempt ->
            if (attempt > 0) delay(MESH_RETRY_DELAY_MS)
            val cachedDuringWait = synchronized(meshCacheLock) { meshCache[key] }
            if (cachedDuringWait != null) {
                mesh = cachedDuringWait
                meshUrl = key
                heldMesh.value = cachedDuringWait
                return@LaunchedEffect
            }
            val result = runCatching { context.imageLoader.execute(request) }.getOrNull()
            val bitmap = (result as? SuccessResult)?.drawable?.toBitmap()
            if (bitmap != null) {
                markBitmapVerifiedForUri(bitmap, key)
                val found = withContext(Dispatchers.Default) { meshOf(bitmap, key.hashCode()) }
                if (found != null) {
                    synchronized(meshCacheLock) { meshCache[key] = found }
                    mesh = found
                    heldMesh.value = found
                } else {
                    mesh = null
                    heldMesh.value = null
                }
                meshUrl = key
                return@LaunchedEffect
            }
        }
        // Si tras todos los intentos no se pudo decodificar la carátula, limpiamos la malla
        // retenida para no dejar pegado el fondo de la canción anterior.
        mesh = null
        heldMesh.value = null
        meshUrl = key
    }
    return mesh
}

/**
 * El fondo del reproductor: [mesh] colgada desde donde termina la carátula, y
 * estirada sobre todo lo que hay debajo.
 *
 * La malla está anclada, no centrada. Su primera fila es el propio borde
 * inferior de la carátula y se dibuja empezando en [seam], así que el color
 * inmediatamente bajo la carátula es el color con el que la carátula terminó y
 * no hay junta que esconder. Por encima de [seam] esa primera fila simplemente
 * se sostiene — ese estirón va detrás de la carátula, y sostenerlo hace que el
 * fondo sea continuo en todas partes en vez de sólo por debajo.
 *
 * ### Lo que cuesta
 *
 * Un [blur] a pantalla completa es un `RenderEffect` sobre cada píxel de la
 * pantalla, y se reaplica en cada fotograma que el fondo se redibuja — así que
 * la factura la fija cuánto del tiempo se está moviendo algo.
 *
 * Una carátula fija es el caso barato y el habitual: el fondo se dibuja una vez
 * cuando cambia el tema y luego sólo se compone, y el crossfade cuesta su
 * [MESH_FADE_MS] una vez por salto.
 *
 * Cada uno de esos fotogramas está hecho lo más barato posible en vez de
 * meramente raro. La malla se suaviza en la CPU antes de subirse (ver
 * [MESH_TEX]), así que el blur es pulido en vez de lo que hace suave el
 * degradado y puede quedarse estrecho; y un fotograma de fundido redibuja dos
 * quads estirados de 32 texels y nada más — ni decodificación, ni readback, ni
 * muestreo, todo eso pasa una vez por lectura y fuera del hilo principal.
 */
@Composable
internal fun ArtworkMeshBackdrop(
    mesh: ArtworkMesh?,
    modifier: Modifier = Modifier,
    /**
     * Cuánto baja la superficie hasta el borde inferior de la carátula. Cero para
     * una superficie sin carátula encima, que pone toda la malla en pantalla.
     */
    seam: Dp = 0.dp,
    seamProvider: (() -> Dp)? = null,
    /** Lo que la superficie es antes de que ninguna carátula se haya leído. */
    fallback: Color = FallbackBackdrop,
    /**
     * Cuánto se emborrona la malla.
     *
     * Estrecho a propósito, y no es lo que hace suave el fondo: la rejilla ya se
     * interpola en la CPU a [MESH_TEX] con una curva que se aplana en cada punto
     * de control, así que no quedan arrugas que esto deba quitar. Está aquí para
     * quitarle el último filo al borde, y uno más ancho sólo costaría milisegundos.
     */
    @Suppress("UNUSED_PARAMETER")
    blurRadius: Dp = 32.dp,
    /** Duración del crossfade; más rápida para fotogramas vivos de vídeo/canvas. */
    fadeMs: Int = MESH_FADE_MS,
    scrim: Brush = BackdropScrimBrush,
) {
    // La malla 32x32 ya sale difuminada en CPU con 3 pases de box-blur; dibujar el bitmap
    // directamente con FilterQuality.Low evita costes extra de RenderEffect a pantalla completa.

    // La malla en pantalla, y la que se funde encima de ella. Dos estados en
    // lugar de un valor animado porque lo que hace crossfade aquí es un par de
    // bitmaps, no un par de colores: la saliente tiene que seguir dibujable hasta
    // que el fundido haya terminado con ella.
    var shown by remember { mutableStateOf(mesh) }
    var incoming by remember { mutableStateOf<ArtworkMesh?>(null) }
    var fadingToFallback by remember { mutableStateOf(false) }
    val fade = remember { Animatable(0f) }

    LaunchedEffect(mesh) {
        val next = mesh
        incoming?.let { shown = it }
        incoming = null
        fadingToFallback = false
        val current = shown
        if (next === current) return@LaunchedEffect
        if (current == null) {
            shown = next
            return@LaunchedEffect
        }

        incoming = next
        fadingToFallback = next == null
        fade.snapTo(0f)
        fade.animateTo(1f, tween(fadeMs, easing = FastOutSlowInEasing))
        shown = next
        incoming = null
        fadingToFallback = false
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            // Suelo plano opaco fuera del sampler de textura.
            .background(fallback),
    ) {
        val currentSeam = seamProvider?.invoke() ?: seam
        val seamY = currentSeam.toPx().coerceIn(0f, size.height)
        val baseAlpha = if (fadingToFallback) 1f - fade.value else 1f
        shown?.let { drawMesh(it, seamY, alpha = baseAlpha) }
        incoming?.let { drawMesh(it, seamY, alpha = fade.value) }

        drawRect(brush = scrim)
    }
}

private val BackdropScrimBrush = Brush.verticalGradient(
    colors = listOf(
        Color.Black.copy(alpha = 0.06f),
        Color.Black.copy(alpha = 0.30f),
    ),
)

/**
 * Controlador con propietario para fotogramas vivos (vídeo o carátula animada), evitando que
 * el desmontaje diferido de un Canvas pise el fotograma del videoclip o deje congelado el fondo
 * al regresar al modo canción.
 */
internal class LiveBackdropController {
    var frame by mutableStateOf<Bitmap?>(null)
        private set
    var revision by mutableIntStateOf(0)
        private set
    private var activeOwner: String? = null
    private var allowVideo: Boolean = false
    private var allowCanvas: Boolean = true

    fun submit(owner: String, bitmap: Bitmap?) {
        val isVideo = owner.startsWith("video:")
        if (isVideo && !allowVideo) return
        if (!isVideo && !allowCanvas) return
        if (bitmap == null) {
            if (activeOwner == owner) {
                activeOwner = null
                frame = null
                revision++
            }
        } else {
            if (!isVideo && allowVideo && activeOwner?.startsWith("video:") == true) return
            activeOwner = owner
            frame = bitmap
            revision++
        }
    }

    fun updateMode(videoMode: Boolean, animatedArtwork: Boolean) {
        allowVideo = videoMode
        allowCanvas = animatedArtwork && !videoMode
        val current = activeOwner
        val shouldClear = (!allowVideo && !allowCanvas) ||
            (videoMode && current?.startsWith("canvas:") == true) ||
            (!videoMode && current?.startsWith("video:") == true)
        if (shouldClear && (current != null || frame != null)) {
            activeOwner = null
            frame = null
            revision++
        }
    }

    fun reset() {
        if (activeOwner != null || frame != null) {
            activeOwner = null
            frame = null
            revision++
        }
    }
}

/**
 * Sumidero opcional de fotogramas vivos con identificador de fuente (`"video:..."` o `"canvas:..."`).
 */
internal val LocalLiveBackdropBitmapSink = compositionLocalOf<((owner: String, frame: Bitmap?) -> Unit)?> { null }

/**
 * Permite controlar el `Modifier.blur` de pantalla completa del fondo Moderno.
 */
internal val LocalPlayerBackdropBlurEnabled = compositionLocalOf { true }

/**
 * El fondo de carátula del reproductor, listo para colgar. Envoltura de
 * [rememberArtworkMesh] + [ArtworkMeshBackdrop] para los dos layouts.
 */
@Composable
internal fun FullArtworkBackdrop(
    artworkUri: Uri?,
    modifier: Modifier = Modifier,
    seam: Dp = 0.dp,
    seamProvider: (() -> Dp)? = null,
    liveFrame: Bitmap? = null,
    liveRevision: Int = 0,
    artworkBitmap: Bitmap? = null,
    songKey: Any? = artworkUri,
) {
    val staticMesh = rememberArtworkMesh(artworkUri, artworkBitmap)
    var liveMesh by remember(songKey, artworkUri) { mutableStateOf<ArtworkMesh?>(null) }
    var hadLiveMesh by remember(songKey, artworkUri) { mutableStateOf(false) }
    LaunchedEffect(liveFrame, liveRevision, songKey, artworkUri) {
        val currentFrame = liveFrame
        if (currentFrame == null || currentFrame.isRecycled) {
            liveMesh = null
        } else {
            val computed = withContext(Dispatchers.Default) {
                if (isLikelyBlackFrame(currentFrame)) {
                    null
                } else {
                    meshOf(currentFrame, artworkUri?.toString()?.hashCode() ?: 0)
                }
            }
            if (computed != null) {
                liveMesh = computed
                hadLiveMesh = true
            }
        }
    }
    val activeLiveMesh = if (liveFrame != null) liveMesh else null
    val returningFromLive = activeLiveMesh == null && hadLiveMesh
    LaunchedEffect(activeLiveMesh) {
        if (activeLiveMesh == null && hadLiveMesh) {
            delay(450L)
            hadLiveMesh = false
        }
    }
    ArtworkMeshBackdrop(
        mesh = activeLiveMesh ?: staticMesh,
        modifier = modifier,
        seam = seam,
        seamProvider = seamProvider,
        fadeMs = when {
            activeLiveMesh != null -> LIVE_MESH_FADE_MS
            returningFromLive -> MODE_SWITCH_MESH_FADE_MS
            else -> MESH_FADE_MS
        },
    )
}

private fun isLikelyBlackFrame(bitmap: Bitmap): Boolean {
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return true
    if (bitmap.config == Bitmap.Config.HARDWARE) return false
    val w = bitmap.width
    val h = bitmap.height
    val stepX = (w / 6).coerceAtLeast(1)
    val stepY = (h / 6).coerceAtLeast(1)
    var sumLuma = 0f
    var maxLuma = 0f
    var samples = 0
    var y = stepY / 2
    while (y < h) {
        var x = stepX / 2
        while (x < w) {
            val p = bitmap.getPixel(x, y)
            val alpha = (p ushr 24) and 0xFF
            if (alpha > 16) {
                val r = ((p shr 16) and 0xFF) / 255f
                val g = ((p shr 8) and 0xFF) / 255f
                val b = (p and 0xFF) / 255f
                val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                sumLuma += luma
                if (luma > maxLuma) maxLuma = luma
                samples++
            }
            x += stepX
        }
        y += stepY
    }
    if (samples == 0) return true
    return (sumLuma / samples) < 0.012f && maxLuma < 0.045f
}

private val FullArtworkScrimBrush = Brush.verticalGradient(
    colors = listOf(
        Color.Black.copy(alpha = 0.34f),
        Color.Black.copy(alpha = 0.48f),
        Color.Black.copy(alpha = 0.64f),
    ),
)

private val fullBlurCacheLock = Any()
private val fullBlurCache = object : LinkedHashMap<String, ImageBitmap>(0, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<String, ImageBitmap>) = size > MESH_CACHE_ENTRIES
}

/**
 * Fondo de carátula completa desenfocada en CPU (estilo BitChord para vistas de letras, cola
 * y modo apaisado), con recorte CenterCrop y scrim vertical calibrado.
 */
@Composable
internal fun FullArtworkBlurBackdrop(
    artworkUri: Uri?,
    modifier: Modifier = Modifier,
    artworkBitmap: Bitmap? = null,
    fallback: Color = FallbackBackdrop,
) {
    val context = LocalContext.current
    val key = artworkUri?.toString()
    val verifiedBitmap = remember(key, artworkBitmap) {
        if (key != null && artworkBitmap != null && !artworkBitmap.isRecycled && verifiedBitmapUriOf(artworkBitmap) == key) {
            artworkBitmap
        } else {
            null
        }
    }
    val cachedInitial = remember(key, verifiedBitmap) {
        key?.let { synchronized(fullBlurCacheLock) { fullBlurCache[it] } }
            ?: verifiedBitmap?.let { bmp ->
                runCatching { fullBlurImageOf(bmp) }.getOrNull()?.also { img ->
                    if (key != null) synchronized(fullBlurCacheLock) { fullBlurCache[key] = img }
                }
            }
    }
    var blurredImage by remember(key) { mutableStateOf(cachedInitial) }
    if (key == null && blurredImage != null) {
        blurredImage = null
    } else if (cachedInitial != null && blurredImage == null) {
        blurredImage = cachedInitial
    }
    LaunchedEffect(key, verifiedBitmap) {
        if (key == null) {
            blurredImage = null
            return@LaunchedEffect
        }
        if (blurredImage != null) return@LaunchedEffect
        val cachedNow = synchronized(fullBlurCacheLock) { fullBlurCache[key] }
        if (cachedNow != null) {
            blurredImage = cachedNow
            return@LaunchedEffect
        }
        val computed = withContext(Dispatchers.Default) {
            val bmp = verifiedBitmap ?: artworkUri.let { uri ->
                val result = runCatching {
                    context.imageLoader.execute(
                        ImageRequest.Builder(context)
                            .data(uri)
                            .size(MESH_PX)
                            .allowHardware(false)
                            .build(),
                    )
                }.getOrNull()
                (result as? SuccessResult)?.drawable?.toBitmap()?.also { decoded ->
                    markBitmapVerifiedForUri(decoded, key)
                }
            }
            bmp?.let { fullBlurImageOf(it) }
        }
        if (computed != null) {
            synchronized(fullBlurCacheLock) { fullBlurCache[key] = computed }
            blurredImage = computed
        } else {
            blurredImage = null
        }
    }

    var shown by remember { mutableStateOf(blurredImage) }
    var incoming by remember { mutableStateOf<ImageBitmap?>(null) }
    var fadingToFallback by remember { mutableStateOf(false) }
    val fade = remember { Animatable(0f) }

    LaunchedEffect(blurredImage) {
        val next = blurredImage
        incoming?.let { shown = it }
        incoming = null
        fadingToFallback = false
        val current = shown
        if (next === current) return@LaunchedEffect
        if (current == null) {
            shown = next
            return@LaunchedEffect
        }
        incoming = next
        fadingToFallback = next == null
        fade.snapTo(0f)
        fade.animateTo(1f, tween(MESH_FADE_MS, easing = FastOutSlowInEasing))
        shown = next
        incoming = null
        fadingToFallback = false
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(fallback),
    ) {
        val baseAlpha = if (fadingToFallback) 1f - fade.value else 1f
        shown?.let { drawCenterCropBlur(it, alpha = baseAlpha) }
        incoming?.let { drawCenterCropBlur(it, alpha = fade.value) }
        drawRect(brush = FullArtworkScrimBrush)
    }
}

private fun DrawScope.drawCenterCropBlur(image: ImageBitmap, alpha: Float) {
    if (alpha <= 0.001f || size.width <= 0f || size.height <= 0f) return
    val scale = max(size.width / image.width.toFloat(), size.height / image.height.toFloat())
    val dstW = (image.width * scale).roundToInt().coerceAtLeast(1)
    val dstH = (image.height * scale).roundToInt().coerceAtLeast(1)
    val dstX = ((size.width - dstW) / 2f).roundToInt()
    val dstY = ((size.height - dstH) / 2f).roundToInt()
    drawImage(
        image = image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(image.width, image.height),
        dstOffset = IntOffset(dstX, dstY),
        dstSize = IntSize(dstW, dstH),
        alpha = alpha,
        filterQuality = FilterQuality.Medium,
    )
}

private fun fullBlurImageOf(source: Bitmap): ImageBitmap? {
    if (source.width <= 0 || source.height <= 0) return null
    val size = FULL_BLUR_PX
    val scaled = if (source.width == size && source.height == size) {
        source
    } else {
        Bitmap.createScaledBitmap(source, size, size, true)
    }
    val pixels = IntArray(size * size)
    scaled.getPixels(pixels, 0, size, 0, 0, size, size)
    if (scaled !== source) scaled.recycle()
    val blurred = pixels.boxBlurred(size, size, radius = FULL_BLUR_RADIUS, passes = FULL_BLUR_PASSES)
    return Bitmap.createBitmap(blurred, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private const val FULL_BLUR_PX = 64
private const val FULL_BLUR_RADIUS = 3
private const val FULL_BLUR_PASSES = 3

/**
 * Pinta [mesh] sobre toda la superficie: la rejilla desde [seamY] hacia abajo, y
 * su primera fila sostenida desde ahí hacia arriba. Dos dibujos de una misma
 * textura pequeña, ambos estirados por el sampler.
 */
private fun DrawScope.drawMesh(mesh: ArtworkMesh, seamY: Float, alpha: Float) {
    if (alpha <= 0.001f) return
    val image = mesh.image
    val width = size.width.roundToInt()

    // Por encima de la costura: el borde inferior de la carátula, sostenido.
    // Se omite cuando la costura está justo arriba, donde no hay tal estirón.
    if (seamY > 0.5f) {
        drawImage(
            image = image,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(image.width, 1),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(width, seamY.roundToInt()),
            alpha = alpha,
            filterQuality = FilterQuality.Low,
        )
    }

    // Desde la costura hacia abajo: la malla misma, estirada sobre lo que quede.
    drawImage(
        image = image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(image.width, image.height),
        dstOffset = IntOffset(0, seamY.roundToInt()),
        dstSize = IntSize(width, (size.height - seamY).roundToInt()),
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
}

/** Se dibuja sólo hasta que una carátula se haya leído — nunca un color elegido. */
private val FallbackBackdrop = Color(0xFF121212)

/** Una pantalla no puede recuperar detalle descartado aquí; pequeño es lo que da el rendimiento. */
private const val MESH_PX = 120

/**
 * Cuántos intentos tiene la lectura del fondo antes de darse por vencida, y
 * cuánto espera entre ellos.
 */
private const val MESH_ATTEMPTS = 4

/** @see MESH_ATTEMPTS */
private const val MESH_RETRY_DELAY_MS = 1_500L

/**
 * De cuántas celdas es la malla a lo ancho.
 *
 * Tosca a propósito — ver [ArtworkMesh]. Suficiente para que la disposición de
 * una carátula sobreviva (dónde estaba la parte brillante, cuánto del encuadre
 * ocupaba) y pocas para que nada reconocible lo haga.
 */
private const val MESH_GRID = 6

/**
 * Hasta dónde se interpola la rejilla en la CPU antes de que la GPU la estire.
 *
 * El filtrado bilineal directo sobre una textura de 6x6 es suave pero no
 * *blando*: es lineal a trozos, y el ojo encuentra la arruga en cada frontera de
 * celda cuando están a ciento ochenta píxeles. Remuestrear a esto primero, con
 * una curva que se aplana en cada punto de control, deja arrugas demasiado
 * pequeñas para verlas antes de que se magnifiquen — y es lo que permite que el
 * blur de la GPU sea estrecho. Cuesta alrededor de mil lerps, fuera del hilo
 * principal, y los puntos de control salen intactos, así que las proporciones de
 * la carátula son exactamente las que eran.
 */
private const val MESH_TEX = 32

/**
 * Cuánto tarda el fondo en cambiar de color, sea un salto de tema o la lectura
 * siguiente de una carátula.
 *
 * Suficientemente largo para leerse como que la pantalla cambia de color en vez
 * de cortar.
 */
private const val MESH_FADE_MS = 900

/** Crossfade ágil cuando el fondo sigue fotogramas vivos de vídeo o carátula animada. */
private const val LIVE_MESH_FADE_MS = 160

/** Crossfade rápido al salir de vídeo/animación hacia la malla fija de la canción. */
private const val MODE_SWITCH_MESH_FADE_MS = 380

/**
 * El máximo de filas y columnas de [source] que se miran de verdad.
 *
 * Una carátula fija se decodifica a [MESH_PX] y queda muy por debajo de esto.
 * Muestrear con un paso acota el trabajo a un coste fijo por lectura.
 */
private const val MESH_SAMPLE = 128

/** Un puñado de carátulas recientes; cada entrada son sólo 4 KiB a 32x32 ARGB. */
private const val MESH_CACHE_ENTRIES = 64

/**
 * `Modifier.blur` es un RenderEffect de verdad sólo desde API 31; por debajo es
 * un no-op. No se echa de menos: la interpolación del lado CPU es la que lleva
 * la suavidad.
 */
private val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Mallas ya leídas, indexadas por URL de carátula — la carátula de una URL no
 * puede cambiar, así que leerla dos veces cuesta una decodificación y un
 * downsample para la misma respuesta. Se toca desde la composición y desde la
 * reanudación del efecto, ambos en el hilo principal, así que no necesita lock.
 */
private val meshCacheLock = Any()
private val meshCache = object : LinkedHashMap<String, ArtworkMesh>(0, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<String, ArtworkMesh>) = size > MESH_CACHE_ENTRIES
}

private val verifiedBitmapLock = Any()
private val verifiedBitmapUris = java.util.WeakHashMap<Bitmap, String>()

internal fun markBitmapVerifiedForUri(bitmap: Bitmap?, uriKey: String?) {
    if (bitmap == null || uriKey.isNullOrBlank()) return
    synchronized(verifiedBitmapLock) {
        verifiedBitmapUris[bitmap] = uriKey
    }
}

internal fun verifiedBitmapUriOf(bitmap: Bitmap?): String? {
    if (bitmap == null) return null
    return synchronized(verifiedBitmapLock) {
        verifiedBitmapUris[bitmap]
    }
}

/**
 * Pre-computes and caches the artwork mesh & blur off the main thread (from `PlaybackManager.visualJob`)
 * so expanding the mini-player into full screen renders the backdrop immediately on frame 0
 * with zero Coil decode or crossfade jank, while tagging [bitmap] with its verified [artworkUri]
 * so a previous track's bitmap can never poison the next track's cache entry.
 */
fun seedArtworkMeshCache(artworkUri: Uri?, bitmap: Bitmap?) {
    val key = artworkUri?.toString() ?: return
    if (bitmap == null || bitmap.isRecycled) return
    markBitmapVerifiedForUri(bitmap, key)
    val alreadyMesh = synchronized(meshCacheLock) { meshCache[key] != null }
    if (!alreadyMesh) {
        runCatching { meshOf(bitmap, key.hashCode()) }.getOrNull()?.let { computed ->
            synchronized(meshCacheLock) { meshCache[key] = computed }
        }
    }
    val alreadyBlur = synchronized(fullBlurCacheLock) { fullBlurCache[key] != null }
    if (!alreadyBlur) {
        runCatching { fullBlurImageOf(bitmap) }.getOrNull()?.let { blurred ->
            synchronized(fullBlurCacheLock) { fullBlurCache[key] = blurred }
        }
    }
}

/**
 * Promedia [source] en la textura de malla, volteada de arriba abajo y luego
 * rotada de lado — ver [rotatedBelowSeam] para por qué el volteo solo no es la
 * meta.
 *
 * La fila 0 de la rejilla es el propio borde inferior de la carátula y las filas
 * posteriores van volviendo hacia arriba dentro de ella, que es el orden en que
 * [ArtworkMeshBackdrop] dibuja hacia abajo de la pantalla.
 *
 * Una media por celda, no una muestra cuantizada: lo que debe quedarse bajo la
 * carátula es lo que dejaría un blur de la carátula, y un blur no tiene opinión
 * sobre qué color del encuadre era el interesante.
 */
internal fun meshOf(source: Bitmap, seed: Int): ArtworkMesh? {
    val width = source.width
    val height = source.height
    if (width < 1 || height < 1) return null

    // Una celda en la que no cae nada saldría negra, así que la rejilla nunca
    // pide más celdas que píxeles tiene la carátula.
    val cols = MESH_GRID.coerceAtMost(width)
    val rows = MESH_GRID.coerceAtMost(height)
    val rowStep = (height / MESH_SAMPLE).coerceAtLeast(1)
    val colStep = (width / MESH_SAMPLE).coerceAtLeast(1)

    val cells = rows * cols
    val red = LongArray(cells)
    val green = LongArray(cells)
    val blue = LongArray(cells)
    val count = IntArray(cells)

    // De una fila en una, para que el búfer de trabajo sea el ancho de la
    // carátula en vez de toda ella.
    val line = IntArray(width)
    var y = 0
    while (y < height) {
        source.getPixels(line, 0, width, 0, y, width, 1)
        // Volteada mientras se lee — ver la nota de arriba.
        val rowBase = ((height - 1 - y) * rows / height) * cols
        var x = 0
        while (x < width) {
            val cell = rowBase + x * cols / width
            val pixel = line[x]
            red[cell] += (pixel shr 16) and 0xFF
            green[cell] += (pixel shr 8) and 0xFF
            blue[cell] += pixel and 0xFF
            count[cell]++
            x += colStep
        }
        y += rowStep
    }

    val grid = IntArray(cells) { cell ->
        val n = count[cell].coerceAtLeast(1)
        argb((red[cell] / n).toInt(), (green[cell] / n).toInt(), (blue[cell] / n).toInt()).lifted()
    }
    val texels = grid.rotatedBelowSeam(cols, rows, seed)
        .resampled(cols, rows, MESH_TEX)
        .boxBlurred(MESH_TEX, MESH_TEX, radius = MESH_BLUR_RADIUS, passes = MESH_BLUR_PASSES)
    return ArtworkMesh(Bitmap.createBitmap(texels, MESH_TEX, MESH_TEX, Bitmap.Config.ARGB_8888).asImageBitmap())
}

private fun IntArray.boxBlurred(width: Int, height: Int, radius: Int, passes: Int): IntArray {
    if (radius <= 0 || passes <= 0 || width <= 0 || height <= 0) return this
    var curr = copyOf()
    val temp = IntArray(width * height)
    val span = radius * 2 + 1
    repeat(passes) {
        // Horizontal
        for (y in 0 until height) {
            val rowOffset = y * width
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (k in -radius..radius) {
                val c = curr[rowOffset + k.coerceIn(0, width - 1)]
                rSum += (c shr 16) and 0xFF
                gSum += (c shr 8) and 0xFF
                bSum += c and 0xFF
            }
            for (x in 0 until width) {
                temp[rowOffset + x] = argb(rSum / span, gSum / span, bSum / span)
                val outC = curr[rowOffset + (x - radius).coerceIn(0, width - 1)]
                val inC = curr[rowOffset + (x + radius + 1).coerceIn(0, width - 1)]
                rSum += ((inC shr 16) and 0xFF) - ((outC shr 16) and 0xFF)
                gSum += ((inC shr 8) and 0xFF) - ((outC shr 8) and 0xFF)
                bSum += (inC and 0xFF) - (outC and 0xFF)
            }
        }
        // Vertical
        for (x in 0 until width) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (k in -radius..radius) {
                val c = temp[k.coerceIn(0, height - 1) * width + x]
                rSum += (c shr 16) and 0xFF
                gSum += (c shr 8) and 0xFF
                bSum += c and 0xFF
            }
            for (y in 0 until height) {
                curr[y * width + x] = argb(rSum / span, gSum / span, bSum / span)
                val outC = temp[(y - radius).coerceIn(0, height - 1) * width + x]
                val inC = temp[(y + radius + 1).coerceIn(0, height - 1) * width + x]
                rSum += ((inC shr 16) and 0xFF) - ((outC shr 16) and 0xFF)
                gSum += ((inC shr 8) and 0xFF) - ((outC shr 8) and 0xFF)
                bSum += (inC and 0xFF) - (outC and 0xFF)
            }
        }
    }
    return curr
}

private const val MESH_BLUR_RADIUS = 1
private const val MESH_BLUR_PASSES = 3

/**
 * Todas las filas menos la 0 — la fila de la costura que [meshOf] mantiene
 * literal — rotadas de lado por la misma cantidad aleatoria, y espejadas de
 * izquierda a derecha la mitad de las veces.
 *
 * El volteo solo se lee como un espejo en una carátula con disposición real: una
 * cara, un logo, una línea de horizonte reaparecen boca abajo en las mismas
 * columnas en las que se quedaron arriba, y esa simetría es lo que hace que el
 * fondo parezca un reflejo en vez de un campo de color.
 *
 * Un desplazamiento cíclico no tiene ese problema: cada celda conserva
 * exactamente los vecinos con los que empezó, sólo llevados alrededor de la
 * fila, así que cualquier degradado que existiera entre ellos sobrevive intacto.
 * Lo que se mueve es *dónde en pantalla* se sienta ese degradado — que es justo
 * lo suficiente para que la columna directamente bajo la cara o el logo de la
 * carátula no sea la misma columna en la que esa cara o logo estaban por
 * encima, sin inventar una sola frontera nueva entre colores que no eran
 * adyacentes en la fuente.
 *
 * Seeded y no re-echado en cada llamada: la misma carátula debe caer en la misma
 * disposición cada vez que se lee, o el layout giraría visiblemente bajo sus
 * propios colores en vez de sólo cambiar de tono.
 */
private fun IntArray.rotatedBelowSeam(cols: Int, rows: Int, seed: Int): IntArray {
    if (rows <= 1) return this
    val random = Random(seed)
    val mirror = random.nextBoolean()
    val shift = random.nextInt(cols)
    val out = copyOf()
    for (row in 1 until rows) {
        val base = row * cols
        for (x in 0 until cols) {
            val src = if (mirror) cols - 1 - x else x
            out[base + x] = this[base + (src + shift) % cols]
        }
    }
    return out
}

/**
 * Remuestrea suavemente una rejilla de [cols] x [rows] puntos de control hasta
 * una textura de [size] x [size] — ver [MESH_TEX] para por qué pasa esto.
 */
private fun IntArray.resampled(cols: Int, rows: Int, size: Int): IntArray {
    val out = IntArray(size * size)
    for (ty in 0 until size) {
        val fy = (ty + 0.5f) / size * rows - 0.5f
        val y0 = floor(fy).toInt().coerceIn(0, rows - 1)
        val y1 = (y0 + 1).coerceAtMost(rows - 1)
        val wy = smoothstep(fy - y0)
        for (tx in 0 until size) {
            val fx = (tx + 0.5f) / size * cols - 0.5f
            val x0 = floor(fx).toInt().coerceIn(0, cols - 1)
            val x1 = (x0 + 1).coerceAtMost(cols - 1)
            val wx = smoothstep(fx - x0)
            val top = lerpArgb(this[y0 * cols + x0], this[y0 * cols + x1], wx)
            val bottom = lerpArgb(this[y1 * cols + x0], this[y1 * cols + x1], wx)
            out[ty * size + tx] = lerpArgb(top, bottom, wy)
        }
    }
    return out
}

/** Plana en ambos extremos, para que ninguna frontera de celda salga como arruga al magnificarse. */
private fun smoothstep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

private fun lerpArgb(from: Int, to: Int, t: Float): Int {
    if (t <= 0f) return from
    if (t >= 1f) return to
    fun channel(shift: Int): Int {
        val a = (from shr shift) and 0xFF
        val b = (to shr shift) and 0xFF
        return (a + ((b - a) * t)).roundToInt().coerceIn(0, 255)
    }
    return argb(channel(16), channel(8), channel(0))
}

private fun argb(red: Int, green: Int, blue: Int): Int =
    (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

/**
 * La única libertad que se toma con los colores de la carátula.
 *
 * La saturación se empuja un poco porque promediar un bloque de píxeles lo
 * agrisa — la media de una franja roja y el negro de alrededor es un granate
 * apagado, y esto devuelve más o menos lo que la media quitó, no más. La
 * luminosidad sólo se pone un suelo, por encima del negro puro, que no es tanto
 * una elección de color como un sitio donde el blur encuentre un borde. Ninguno
 * de los dos toca las *proporciones*, que es todo el punto de este fondo: una
 * carátula que es mayormente negra sigue siendo mayormente negra.
 */
private fun Int.lifted(): Int {
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(this, it) }
    hsl[1] = (hsl[1] * MESH_VIBRANCE).coerceAtMost(1f)
    hsl[2] = hsl[2].coerceAtLeast(MESH_FLOOR)
    return ColorUtils.HSLToColor(hsl)
}

private const val MESH_VIBRANCE = 1.12f
private const val MESH_FLOOR = 0.045f
