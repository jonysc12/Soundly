package com.soundly.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import coil.memory.MemoryCache
import coil.request.ImageRequest
import com.soundly.cloud.CircleCornerRadius as CloudCircleCornerRadius
import com.soundly.cloud.DefaultCardCornerRadius as CloudDefaultCardCornerRadius
import com.soundly.cloud.LocalActiveContainerCacheKey as CloudLocalActiveContainerCacheKey
import com.soundly.cloud.LocalActiveContainerCover as CloudLocalActiveContainerCover
import com.soundly.cloud.LocalActiveContainerKey as CloudLocalActiveContainerKey
import com.soundly.cloud.LocalContainerTransformScope as CloudLocalContainerTransformScope
import com.soundly.cloud.LocalContainerTransformVisibility as CloudLocalContainerTransformVisibility
import com.soundly.cloud.consumePendingContainerTransformKey as cloudConsumePendingKey
import com.soundly.cloud.containerTransformCacheKey as cloudContainerTransformCacheKey
import com.soundly.cloud.containerTransformCover as cloudContainerTransformCover
import com.soundly.cloud.containerTransformSource as cloudContainerTransformSource
import com.soundly.cloud.containerTransformTarget as cloudContainerTransformTarget
import com.soundly.cloud.hasCachedCover as cloudHasCachedCover
import com.soundly.cloud.isContainerTransitionActive as cloudIsContainerTransitionActive
import com.soundly.cloud.markContainerTransformTap as cloudMarkTap
import com.soundly.cloud.recordContainerCacheKey as cloudRecordCacheKey
import com.soundly.cloud.recordContainerCover as cloudRecordCover
import com.soundly.cloud.recordCoverModelCacheKey as cloudRecordCoverModelCacheKey
import com.soundly.cloud.rememberStableCoverRequest as cloudRememberStableCoverRequest
import com.soundly.cloud.resolveCachedCoverKey as cloudResolveCachedCoverKey

val DefaultCardCornerRadius: Dp = CloudDefaultCardCornerRadius
val CircleCornerRadius: Dp = CloudCircleCornerRadius

val LocalContainerTransformScope = CloudLocalContainerTransformScope
val LocalContainerTransformVisibility = CloudLocalContainerTransformVisibility
val LocalActiveContainerKey = CloudLocalActiveContainerKey
val LocalActiveContainerCover = CloudLocalActiveContainerCover
val LocalActiveContainerCacheKey = CloudLocalActiveContainerCacheKey

/**
 * Prefijo contextual de sección/estante para garantizar claves únicas incluso cuando el mismo
 * álbum, artista o playlist aparece en varios carruseles visibles en la misma pantalla.
 */
val LocalContainerSectionPrefix = staticCompositionLocalOf<String?> { null }

/**
 * Prefijo específico para bloques donde componentes mixtos como `HomeItemCancion` abren una vista de
 * detalle (álbum/playlist/artista) en lugar de reproducir una pista directamente.
 */
val LocalContainerForceCardMorph = staticCompositionLocalOf<String?> { null }

@Composable
fun WithContainerSection(
    prefix: String,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalContainerSectionPrefix provides prefix) {
        content()
    }
}

@Composable
fun WithCardMorphSection(
    prefix: String,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalContainerSectionPrefix provides prefix,
        LocalContainerForceCardMorph provides prefix,
    ) {
        content()
    }
}

@Composable
fun rememberScopedContainerKey(
    explicitKey: String?,
    defaultEntityKey: String?,
): String? {
    if (!explicitKey.isNullOrBlank()) return explicitKey
    if (defaultEntityKey.isNullOrBlank()) return null
    val prefix = LocalContainerSectionPrefix.current
    return remember(prefix, defaultEntityKey) {
        if (prefix.isNullOrBlank()) defaultEntityKey else "$prefix:$defaultEntityKey"
    }
}

fun markContainerTransformTap(
    key: String?,
    coverModel: Any? = null,
    cacheKey: MemoryCache.Key? = null,
) = cloudMarkTap(key, coverModel, cacheKey)

fun consumePendingContainerTransformKey(): String? = cloudConsumePendingKey()

fun recordContainerCacheKey(
    key: String?,
    cacheKey: MemoryCache.Key?,
    coverModel: Any? = null,
) = cloudRecordCacheKey(key, cacheKey, coverModel)

fun recordCoverModelCacheKey(
    coverModel: Any?,
    cacheKey: MemoryCache.Key?,
) = cloudRecordCoverModelCacheKey(coverModel, cacheKey)

fun recordContainerCover(key: String?, coverModel: Any?) =
    cloudRecordCover(key, coverModel)

fun containerTransformCover(key: String?): Any? = cloudContainerTransformCover(key)

fun containerTransformCacheKey(key: String?): MemoryCache.Key? =
    cloudContainerTransformCacheKey(key)

fun resolveCachedCoverKey(
    coverModel: Any? = null,
    transitionKey: String? = null,
): MemoryCache.Key? = cloudResolveCachedCoverKey(coverModel, transitionKey)

fun hasCachedCover(
    coverModel: Any? = null,
    transitionKey: String? = null,
): Boolean = cloudHasCachedCover(coverModel, transitionKey)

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
): ImageRequest = cloudRememberStableCoverRequest(
    data = model ?: data,
    transitionKey = containerKey ?: transitionKey,
    sizePx = targetSizePx ?: sizePx,
    allowHardware = allowHardware,
    diskCacheKey = diskCacheKey,
    memoryCacheKey = memoryCacheKey,
)

@Composable
fun isContainerTransitionActive(): Boolean = cloudIsContainerTransitionActive()

@Composable
fun Modifier.containerTransformSource(
    key: String?,
    cornerRadius: Dp = DefaultCardCornerRadius,
    coverModel: Any? = null,
): Modifier = cloudContainerTransformSource(
    key = key,
    cornerRadius = cornerRadius,
    coverModel = coverModel,
)

@Composable
fun Modifier.containerTransformTarget(
    key: String?,
    sourceCornerRadius: Dp = DefaultCardCornerRadius,
): Modifier = cloudContainerTransformTarget(
    key = key,
    sourceCornerRadius = sourceCornerRadius,
)

/**
 * Envoltura universal para cualquier pantalla de detalle en Soundly.
 *
 * Aplica el container transform sobre la raíz de la pantalla (con fondo opaco dentro del recorte
 * dinámico para que nunca se transparente la pantalla anterior durante la expansión) y expone la
 * portada y clave de caché en RAM de la tarjeta pulsada para evitar parpadeos en el primer frame.
 */
@Composable
fun DetailContainerTarget(
    key: String?,
    isDarkContainer: Boolean = false,
    containerColor: Color = if (isDarkContainer) Color(0xFF0E0E10) else MaterialTheme.colorScheme.background,
    content: @Composable () -> Unit,
) {
    val handedCover = remember(key) { containerTransformCover(key) }
    val handedCacheKey = remember(key, handedCover) {
        resolveCachedCoverKey(coverModel = handedCover, transitionKey = key)
    }

    CompositionLocalProvider(
        LocalActiveContainerKey provides key,
        LocalActiveContainerCover provides handedCover,
        LocalActiveContainerCacheKey provides handedCacheKey,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .containerTransformTarget(key = key)
                .background(containerColor),
        ) {
            content()
        }
    }
}

/** Envoltura de compatibilidad para código existente que invocaba AlbumContainerTarget. */
@Composable
fun AlbumContainerTarget(
    albumId: Long,
    transitionKey: String? = "album-$albumId",
    content: @Composable () -> Unit,
) {
    DetailContainerTarget(key = transitionKey, content = content)
}
