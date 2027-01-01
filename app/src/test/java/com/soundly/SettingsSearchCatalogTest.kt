package com.soundly

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import com.soundly.ui.screens.settings.SettingsCategory
import com.soundly.ui.screens.settings.SettingsFeatureEntry
import com.soundly.ui.screens.settings.filterSettingsFeatures
import com.soundly.ui.screens.settings.normalizeSearchText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchCatalogTest {

    private fun sampleCatalog(): List<SettingsFeatureEntry> = listOf(
        SettingsFeatureEntry(
            id = "app_mode",
            category = SettingsCategory.ACCOUNT,
            icon = Icons.Rounded.Tune,
            title = "Modo de uso",
            description = "Elige cómo quieres escuchar",
            keywords = listOf("online", "offline", "invitado", "guest"),
            isMainEntry = true,
            onClick = {},
        ),
        SettingsFeatureEntry(
            id = "general",
            category = SettingsCategory.GENERAL,
            icon = Icons.Rounded.Android,
            title = "General",
            description = "Idiomas, tema y colores",
            keywords = listOf("idioma", "actualizaciones"),
            isMainEntry = true,
            onClick = {},
        ),
        SettingsFeatureEntry(
            id = "audio",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.Headphones,
            title = "Audio",
            description = "Ajusta tu experiencia de audio",
            keywords = listOf("sonido", "reproduccion"),
            isMainEntry = true,
            onClick = {},
        ),
        SettingsFeatureEntry(
            id = "equalizer",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.GraphicEq,
            title = "Ecualizador",
            description = "Ajusta las frecuencias del audio",
            keywords = listOf("eq", "bajos", "bandas"),
            isMainEntry = false,
            onClick = {},
        ),
        SettingsFeatureEntry(
            id = "interface",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.Palette,
            title = "Interfaz",
            description = "Personaliza la apariencia de Soundly",
            keywords = listOf("tema", "oscuro"),
            isMainEntry = true,
            onClick = {},
        ),
    )

    @Test
    fun blankQuery_returnsOnlyMainEntriesGroupedByCategory() {
        val groups = filterSettingsFeatures(sampleCatalog(), "   ")
        assertEquals(4, groups.size)
        assertEquals(listOf("app_mode"), groups[0].map { it.id })
        assertEquals(listOf("general"), groups[1].map { it.id })
        assertEquals(listOf("audio"), groups[2].map { it.id })
        assertEquals(listOf("interface"), groups[3].map { it.id })
    }

    @Test
    fun accentInsensitiveAndMultiTokenSearch_matchesSubfeatures() {
        assertEquals("ecualizacion rapida", normalizeSearchText("  Ecualización Rápida  "))

        val eqByKeyword = filterSettingsFeatures(sampleCatalog(), "EQ")
        assertEquals(listOf("equalizer"), eqByKeyword.flatten().map { it.id })

        val eqByTitle = filterSettingsFeatures(sampleCatalog(), "ecualizador")
        assertEquals(listOf("equalizer"), eqByTitle.flatten().map { it.id })

        val multiToken = filterSettingsFeatures(sampleCatalog(), "frecuencias audio")
        assertEquals(listOf("equalizer"), multiToken.flatten().map { it.id })
    }

    @Test
    fun unknownQuery_returnsEmpty() {
        val groups = filterSettingsFeatures(sampleCatalog(), "zzzzzznotfound")
        assertTrue(groups.isEmpty())
    }

    @Test
    fun soundlyHub_matchesSoundlyCloudAndEliseKeywords() {
        val soundlyCatalog = listOf(
            SettingsFeatureEntry(
                id = "soundly",
                category = SettingsCategory.MEDIA_AUDIO,
                icon = Icons.Rounded.Headphones,
                title = "Soundly",
                description = "Soundly Cloud y Elise",
                keywords = listOf("soundly", "soundly cloud", "elise", "ia", "gemini nano"),
                isMainEntry = true,
                onClick = {},
            ),
            SettingsFeatureEntry(
                id = "soundcloud_settings",
                category = SettingsCategory.MEDIA_AUDIO,
                icon = Icons.Rounded.Headphones,
                title = "Soundly Cloud",
                description = "Calidad y contenido en la nube",
                keywords = listOf("soundly cloud", "youtube music", "calidad"),
                isMainEntry = false,
                onClick = {},
            ),
            SettingsFeatureEntry(
                id = "soundly_core_ai",
                category = SettingsCategory.MEDIA_AUDIO,
                icon = Icons.Rounded.Tune,
                title = "Elise",
                description = "Sesiones locales y curvas Crossmix",
                keywords = listOf("elise", "ia", "gemini nano", "curva", "cola"),
                isMainEntry = false,
                onClick = {},
            ),
        )

        val defaultVisible = filterSettingsFeatures(soundlyCatalog, "")
        assertEquals(listOf("soundly"), defaultVisible.flatten().map { it.id })

        val aiSearch = filterSettingsFeatures(soundlyCatalog, "Elise")
        assertTrue(aiSearch.flatten().any { it.id == "soundly_core_ai" })

        val cloudSearch = filterSettingsFeatures(soundlyCatalog, "Soundly Cloud")
        assertTrue(cloudSearch.flatten().any { it.id == "soundcloud_settings" })
    }
}
