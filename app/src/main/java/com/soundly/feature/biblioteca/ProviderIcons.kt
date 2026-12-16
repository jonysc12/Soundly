package com.soundly.feature.biblioteca

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.data.importer.ImportProvider
import kotlin.math.cos
import kotlin.math.sin

/**
 * Iconos vectoriales propios y nítidos de cada servicio musical soportado por el importador
 * (Spotify, Apple Music, YouTube Music, Tidal, Deezer y SoundCloud), listos para usarse
 * tanto en la tarjeta de Biblioteca como en la hoja Mochi de selección de proveedor.
 */
@Composable
fun ProviderBrandIcon(
    provider: ImportProvider,
    size: Dp = 44.dp,
    cornerRadius: Dp = 12.dp,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val bgBrush = when (provider) {
        ImportProvider.SPOTIFY -> Brush.linearGradient(listOf(Color(0xFF1ED760), Color(0xFF149E46)))
        ImportProvider.APPLE_MUSIC -> Brush.linearGradient(listOf(Color(0xFFFC5C7D), Color(0xFFFA233B)))
        ImportProvider.YOUTUBE_MUSIC -> Brush.linearGradient(listOf(Color(0xFFFF1A1A), Color(0xFFD9001B)))
        ImportProvider.TIDAL -> Brush.linearGradient(listOf(Color(0xFF1A1C22), Color(0xFF0A0B0E)))
        ImportProvider.DEEZER -> Brush.linearGradient(listOf(Color(0xFFA238FF), Color(0xFF6B1CE8)))
        ImportProvider.SOUNDCLOUD -> Brush.linearGradient(listOf(Color(0xFFFF7700), Color(0xFFFF3A00)))
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(bgBrush)
            .border(
                width = 0.75.dp,
                color = Color.White.copy(alpha = if (provider == ImportProvider.TIDAL) 0.22f else 0.14f),
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        when (provider) {
            ImportProvider.SPOTIFY -> {
                Image(
                    painter = painterResource(R.drawable.spotify_logo),
                    contentDescription = provider.displayName,
                    modifier = Modifier.size(size * 0.68f),
                )
            }
            ImportProvider.APPLE_MUSIC -> AppleMusicGlyph(Modifier.size(size * 0.56f))
            ImportProvider.YOUTUBE_MUSIC -> YouTubeMusicGlyph(Modifier.size(size * 0.62f))
            ImportProvider.TIDAL -> TidalDiamondsGlyph(Modifier.size(size * 0.58f))
            ImportProvider.DEEZER -> DeezerHeartGlyph(Modifier.size(size * 0.54f))
            ImportProvider.SOUNDCLOUD -> SoundCloudGlyph(Modifier.size(size * 0.64f))
        }
    }
}

/**
 * Composición visual de los 6 proveedores soportados para la tarjeta **"Importar playlists"**
 * en la Biblioteca de Soundly (reemplazando el único icono verde de Spotify).
 */
@Composable
fun MultiProviderLibraryArt(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val topProviders = listOf(
        ImportProvider.SPOTIFY,
        ImportProvider.APPLE_MUSIC,
        ImportProvider.YOUTUBE_MUSIC,
    )
    val bottomProviders = listOf(
        ImportProvider.TIDAL,
        ImportProvider.DEEZER,
        ImportProvider.SOUNDCLOUD,
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.18f),
                        Color(0xFF171620),
                        Color(0xFF111319),
                    ),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                topProviders.forEach { provider ->
                    ProviderBrandIcon(provider = provider, size = 38.dp, cornerRadius = 11.dp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                bottomProviders.forEach { provider ->
                    ProviderBrandIcon(provider = provider, size = 38.dp, cornerRadius = 11.dp)
                }
            }
        }
    }
}

@Composable
private fun AppleMusicGlyph(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            // Barra superior inclinada + dos mástiles de corchea doble
            moveTo(w * 0.34f, h * 0.22f)
            lineTo(w * 0.88f, h * 0.08f)
            lineTo(w * 0.88f, h * 0.25f)
            lineTo(w * 0.34f, h * 0.38f)
            close()
        }
        drawPath(path, Color.White)
        // Mástil izquierdo y derecho
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.34f, h * 0.24f),
            size = Size(w * 0.11f, h * 0.56f),
            cornerRadius = CornerRadius(w * 0.05f),
        )
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.77f, h * 0.12f),
            size = Size(w * 0.11f, h * 0.56f),
            cornerRadius = CornerRadius(w * 0.05f),
        )
        // Dos cabezas ovaladas
        drawOval(
            color = Color.White,
            topLeft = Offset(w * 0.14f, h * 0.68f),
            size = Size(w * 0.31f, h * 0.24f),
        )
        drawOval(
            color = Color.White,
            topLeft = Offset(w * 0.57f, h * 0.56f),
            size = Size(w * 0.31f, h * 0.24f),
        )
    }
}

@Composable
private fun YouTubeMusicGlyph(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val r = minOf(w, h) * 0.44f
        val center = Offset(w / 2f, h / 2f)
        drawCircle(
            color = Color.White,
            radius = r,
            center = center,
            style = Stroke(width = w * 0.085f),
        )
        val tri = Path().apply {
            moveTo(center.x - r * 0.28f, center.y - r * 0.38f)
            lineTo(center.x + r * 0.44f, center.y)
            lineTo(center.x - r * 0.28f, center.y + r * 0.38f)
            close()
        }
        drawPath(tri, Color.White)
    }
}

@Composable
private fun TidalDiamondsGlyph(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val r = minOf(w, h) * 0.165f
        fun diamond(cx: Float, cy: Float) {
            val p = Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + r, cy)
                lineTo(cx, cy + r)
                lineTo(cx - r, cy)
                close()
            }
            drawPath(p, Color.White)
        }
        val topY = h * 0.33f
        val botY = h * 0.67f
        diamond(w * 0.18f, topY)
        diamond(w * 0.50f, topY)
        diamond(w * 0.82f, topY)
        diamond(w * 0.50f, botY)
    }
}

@Composable
private fun DeezerHeartGlyph(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.50f, h * 0.88f)
            cubicTo(w * 0.12f, h * 0.62f, w * 0.05f, h * 0.34f, w * 0.24f, h * 0.18f)
            cubicTo(w * 0.36f, h * 0.08f, w * 0.47f, h * 0.17f, w * 0.50f, h * 0.28f)
            cubicTo(w * 0.53f, h * 0.17f, w * 0.64f, h * 0.08f, w * 0.76f, h * 0.18f)
            cubicTo(w * 0.95f, h * 0.34f, w * 0.88f, h * 0.62f, w * 0.50f, h * 0.88f)
            close()
        }
        drawPath(path, Color.White)
    }
}

@Composable
private fun SoundCloudGlyph(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val baseY = h * 0.74f
        // Barras de onda a la izquierda
        val strokeW = w * 0.068f
        val bars = listOf(
            0.12f to 0.52f,
            0.23f to 0.42f,
            0.34f to 0.48f,
        )
        bars.forEach { (xFrac, topFrac) ->
            drawLine(
                color = Color.White,
                start = Offset(w * xFrac, baseY - strokeW * 0.4f),
                end = Offset(w * xFrac, h * topFrac),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
        }
        // Nube sólida a la derecha
        drawCircle(color = Color.White, radius = h * 0.24f, center = Offset(w * 0.62f, h * 0.50f))
        drawCircle(color = Color.White, radius = h * 0.16f, center = Offset(w * 0.80f, h * 0.58f))
        drawCircle(color = Color.White, radius = h * 0.17f, center = Offset(w * 0.48f, h * 0.57f))
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(w * 0.42f, h * 0.52f),
            size = Size(w * 0.48f, h * 0.22f),
            cornerRadius = CornerRadius(h * 0.11f),
        )
    }
}
