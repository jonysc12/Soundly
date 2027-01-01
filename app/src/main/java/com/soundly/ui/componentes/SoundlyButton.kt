package com.soundly.ui.componentes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.palette.graphics.Palette
import com.soundly.R
import com.soundly.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Objeto para manejar la extracción y adaptación de colores dinámicos
 * basados en el logo de Soundly.
 */
object SoundlyColors {

    /**
     * Adapta un color azul para que sea consistente en ambos temas.
     * Mismo azul en light y dark mode.
     */
    fun adaptBlueForTheme(color: Color): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color.toArgb(), hsv)
        hsv[1] = hsv[1].coerceIn(0.6f, 1.0f)
        hsv[2] = hsv[2].coerceIn(0.55f, 0.85f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }

    /**
     * Intensifica el color azul para el efecto glow.
     */
    fun boostBlueForGlow(color: Color, isDark: Boolean): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color.toArgb(), hsv)
        hsv[1] = 1.0f
        hsv[2] = if (isDark) 1.0f else 0.75f
        return Color(android.graphics.Color.HSVToColor(hsv))
    }

    /**
     * Extrae el azul más vibrante de un bitmap.
     */
    fun extractMostVibrantBlueFromBitmap(bitmap: Bitmap): Int? {
        val scaled = Bitmap.createScaledBitmap(bitmap, 64, 64, false)
        var bestSaturation = 0f
        var bestArgb: Int? = null
        val hsv = FloatArray(3)

        try {
            for (x in 0 until scaled.width) {
                for (y in 0 until scaled.height) {
                    val pixel = scaled.getPixel(x, y)
                    android.graphics.Color.colorToHSV(pixel, hsv)
                    val hue = hsv[0]
                    val sat = hsv[1]
                    val value = hsv[2]
                    if (hue in 180f..260f && sat > bestSaturation && value > 0.2f) {
                        bestSaturation = sat
                        bestArgb = pixel
                    }
                }
            }
        } finally {
            if (scaled !== bitmap) {
                scaled.recycle()
            }
        }
        return bestArgb
    }
}

/**
 * Modificador para aplicar efecto glow a un botón.
 */
fun Modifier.soundlyGlowEffect(
    glowColor: Color,
    glowAlpha: Float = 0.5f,
    glowRadius: Dp = 20.dp,
    cornerRadius: Dp = 12.dp,
): Modifier = this.drawBehind {
    drawIntoCanvas { canvas ->
        val paint = Paint()
        val frameworkPaint = paint.nativePaint
        frameworkPaint.color = android.graphics.Color.TRANSPARENT
        frameworkPaint.setShadowLayer(
            glowRadius.toPx(),
            0f,
            4.dp.toPx(),
            glowColor.copy(alpha = glowAlpha).toArgb(),
        )

        canvas.drawRoundRect(
            left = 0f,
            top = 0f,
            right = size.width,
            bottom = size.height,
            radiusX = cornerRadius.toPx(),
            radiusY = cornerRadius.toPx(),
            paint = paint,
        )
    }
}

/**
 * Botón primario de Soundly con efecto glow azul dinámico.
 *
 * @param extractedColor Color extraído del logo (null usa primary del tema)
 * @param onClick Callback al hacer click
 * @param modifier Modificadores opcionales
 * @param glowEnabled Si se aplica el efecto glow
 * @param content Contenido del botón
 */
@Composable
fun SoundlyPrimaryButton(
    extractedColor: Color?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glowEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val isDark = LocalIsDarkTheme.current

    val buttonColor = extractedColor?.let { color ->
        SoundlyColors.adaptBlueForTheme(color)
    } ?: MaterialTheme.colorScheme.primary

    val glowColor = extractedColor?.let { color ->
        SoundlyColors.boostBlueForGlow(color, isDark)
    } ?: MaterialTheme.colorScheme.primary

    Button(
        modifier = modifier
            .defaultMinSize(minHeight = 56.dp)
            .then(
                if (glowEnabled) {
                    Modifier.soundlyGlowEffect(
                        glowColor = glowColor,
                        glowAlpha = if (isDark) 0.55f else 0.35f,
                        glowRadius = if (isDark) 22.dp else 16.dp,
                        cornerRadius = 12.dp,
                    )
                } else {
                    Modifier
                },
            ),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = buttonColor,
            contentColor = Color.White,
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = if (isDark) 8.dp else 4.dp,
            pressedElevation = if (isDark) 12.dp else 6.dp,
        ),
        onClick = onClick,
    ) {
        content()
    }
}

/**
 * Botón secundario de Soundly con fondo translúcido del color del logo.
 *
 * @param extractedColor Color extraído del logo (null usa primary del tema)
 * @param onClick Callback al hacer click
 * @param modifier Modificadores opcionales
 * @param minHeight Altura mínima del botón
 * @param content Contenido del botón
 */
@Composable
fun SoundlySecondaryButton(
    extractedColor: Color?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Dp = 56.dp,
    content: @Composable () -> Unit,
) {
    val buttonColor = extractedColor?.let { color ->
        SoundlyColors.adaptBlueForTheme(color)
    } ?: MaterialTheme.colorScheme.primary

    Button(
        modifier = modifier
            .defaultMinSize(minHeight = minHeight),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = buttonColor.copy(alpha = 0.12f),
            contentColor = buttonColor,
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
        onClick = onClick,
    ) {
        content()
    }
}

@Volatile
private var cachedLogoBlueColor: Color? = null

private fun extractLogoBlueColor(context: Context): Color? {
    cachedLogoBlueColor?.let { return it }
    val bitmap = context.resources.openRawResource(R.drawable.logo_soundly).use { inputStream ->
        BitmapFactory.decodeStream(inputStream)
    } ?: return null

    return try {
        val palette = Palette.from(bitmap).generate()
        val allSwatches = listOfNotNull(
            palette.vibrantSwatch,
            palette.lightVibrantSwatch,
            palette.darkVibrantSwatch,
            palette.dominantSwatch,
            palette.mutedSwatch,
            palette.lightMutedSwatch,
            palette.darkMutedSwatch,
        )

        val blueSwatches = allSwatches.filter { swatch ->
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(swatch.rgb, hsv)
            val hue = hsv[0]
            val saturation = hsv[1]
            val value = hsv[2]
            hue in 180f..260f && saturation > 0.3f && value > 0.2f
        }

        val bestArgb: Int? = if (blueSwatches.isNotEmpty()) {
            blueSwatches.maxByOrNull { swatch ->
                val hsv = FloatArray(3)
                android.graphics.Color.colorToHSV(swatch.rgb, hsv)
                hsv[1]
            }?.rgb
        } else {
            SoundlyColors.extractMostVibrantBlueFromBitmap(bitmap)
        }

        bestArgb?.let { argb ->
            Color(argb).also { cachedLogoBlueColor = it }
        }
    } finally {
        bitmap.recycle()
    }
}

/**
 * Helper para cargar el color del logo desde recursos fuera del hilo principal.
 */
@Composable
fun rememberLogoColor(): Color? {
    val context = LocalContext.current.applicationContext
    var extractedColor by remember { mutableStateOf(cachedLogoBlueColor) }

    LaunchedEffect(context) {
        if (extractedColor == null) {
            extractedColor = withContext(Dispatchers.IO) {
                extractLogoBlueColor(context)
            }
        }
    }

    return extractedColor
}
