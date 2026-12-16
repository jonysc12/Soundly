package com.soundly.ui.theme

import android.content.Context
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.soundly.R

import com.soundly.data.repository.FontMode
import java.io.File

private val SoundlyFont = FontFamily(
    Font(R.font.handwriting, FontWeight.Normal),
    Font(R.font.handwriting, FontWeight.Bold)
)

// Las fuentes de carpetas hijas no se mapean directamente en R.font.sub_folder sino planas
private val NunitoFont = FontFamily(
    Font(R.font.nunito_regular, FontWeight.Normal),
    Font(R.font.nunito_semibold, FontWeight.Medium),
    Font(R.font.nunito_bold, FontWeight.Bold),
    Font(R.font.nunito_light, FontWeight.Light)
)

fun getTypographyForMode(context: Context?, fontMode: FontMode): Typography {
    val family = when (fontMode) {
        FontMode.SOUNDLY -> SoundlyFont
        FontMode.NUNITO -> NunitoFont
        FontMode.SYSTEM -> FontFamily.Default
        FontMode.CUSTOM -> {
            val fontFile = File(context?.filesDir, "fonts/custom_font.ttf")
            if (context != null && fontFile.exists()) {
                try {
                    FontFamily(Font(fontFile))
                } catch (e: Exception) {
                    SoundlyFont
                }
            } else {
                SoundlyFont
            }
        }
    }

    return Typography(
        displayLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 57.sp,
            fontSynthesis = FontSynthesis.Weight
        ),
        displayMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 45.sp,
            fontSynthesis = FontSynthesis.Weight
        ),
        displaySmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 36.sp,
            fontSynthesis = FontSynthesis.Weight
        ),
        headlineLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 32.sp,
            fontSynthesis = FontSynthesis.Weight
        ),
        headlineMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 28.sp,
            fontSynthesis = FontSynthesis.Weight
        ),
        headlineSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 24.sp,
            fontSynthesis = FontSynthesis.Weight
        ),
        titleLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            fontSynthesis = FontSynthesis.Weight
        ),
        titleMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            fontSynthesis = FontSynthesis.Weight
        ),
        titleSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            fontSynthesis = FontSynthesis.Weight
        ),
        bodyLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 16.sp,
            fontSynthesis = FontSynthesis.Weight
        ),
        bodyMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            fontSynthesis = FontSynthesis.Weight
        ),
        bodySmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            fontSynthesis = FontSynthesis.Weight
        ),
        labelLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            fontSynthesis = FontSynthesis.Weight
        ),
        labelMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            fontSynthesis = FontSynthesis.Weight
        ),
        labelSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            fontSynthesis = FontSynthesis.Weight
        )
    )
}

val SoundlyTypography = getTypographyForMode(null, FontMode.SOUNDLY)
