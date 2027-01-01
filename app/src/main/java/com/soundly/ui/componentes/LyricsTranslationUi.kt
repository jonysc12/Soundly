package com.soundly.ui.componentes

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.data.preferences.LanguagePreferences
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.player.StructuredLyricLine
import com.soundly.player.lyrics.LyricsTranslation
import com.soundly.player.lyrics.translationLanguageName
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private const val SUB_LYRIC_OPEN_MS = 460
private const val SUB_LYRIC_CLOSE_MS = 260
private val SmoothEasing = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1f)

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface LyricsSettingsEntryPoint {
    fun userSettingsRepository(): UserSettingsRepository
}

sealed interface LyricsTranslationUiState {
    data object Idle : LyricsTranslationUiState
    data object Loading : LyricsTranslationUiState
    data class Ready(val lines: List<StructuredLyricLine>) : LyricsTranslationUiState
    data class SameLanguage(val language: String) : LyricsTranslationUiState
}

enum class LyricsDisplayMode {
    Original, Translated, Romanized
}

class LyricsTranslationUi(
    val displayedLyrics: List<StructuredLyricLine>,
    val subLines: List<StructuredLyricLine>?,
    val translationState: LyricsTranslationUiState,
    val romanizationState: LyricsTranslationUiState,
    val showingTranslation: Boolean,
    val showingRomanization: Boolean,
    val transition: Int,
    val status: String,
    val toggleTranslation: () -> Unit,
    val toggleRomanization: () -> Unit,
    val translateCurrentLineOnly: Boolean = false,
    val translationEnabled: Boolean = true,
)

internal class SubLyricsReveal(
    val progress: State<Float>,
    val lines: State<List<StructuredLyricLine>?>,
)

@Composable
internal fun rememberSubLyricsReveal(
    target: List<StructuredLyricLine>?,
    trackKey: Any?,
): SubLyricsReveal {
    val shown = remember(trackKey) { mutableStateOf(target) }
    val progress = remember(trackKey) { Animatable(if (target != null) 1f else 0f) }

    LaunchedEffect(target, trackKey) {
        if (shown.value != null && shown.value !== target && progress.value > 0f) {
            progress.animateTo(0f, tween(SUB_LYRIC_CLOSE_MS, easing = FastOutSlowInEasing))
        }
        if (target != null) {
            shown.value = target
            progress.animateTo(1f, tween(SUB_LYRIC_OPEN_MS, easing = SmoothEasing))
        } else {
            shown.value = null
        }
    }
    return remember(trackKey) { SubLyricsReveal(progress.asState(), shown) }
}

internal fun Modifier.revealBelow(progress: State<Float>): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val open = progress.value
        val height = (placeable.height * open).roundToInt()
        layout(placeable.width, height) {
            placeable.placeWithLayer(0, 0) {
                alpha = open
                translationY = -placeable.height * (1f - open) * 0.4f
            }
        }
    }

@Composable
fun rememberLyricsTranslation(
    trackId: String,
    lines: List<StructuredLyricLine>,
): LyricsTranslationUi {
    val context = LocalContext.current
    val currentLocale = Locale.getDefault()
    // El de la aplicación: crear uno por vista abría todos los flujos de ajustes otra vez y no los cerraba nunca.
    val userSettings = remember(context) {
        EntryPointAccessors.fromApplication(context.applicationContext, LyricsSettingsEntryPoint::class.java)
            .userSettingsRepository()
    }
    val lyricsTranslationEnabled by userSettings.lyricsTranslationEnabledFlow.collectAsState()
    val translateCurrentLineOnly by userSettings.translateCurrentLineOnlyFlow.collectAsState()
    val savedLang by LanguagePreferences.getLanguageCode(context).collectAsState(initial = null)

    val translationLanguage = remember(savedLang, currentLocale) {
        savedLang?.takeIf { it.isNotBlank() } ?: currentLocale.language.ifBlank { "es" }
    }
    val translationLanguageName = remember(currentLocale, translationLanguage) {
        translationLanguageName(translationLanguage, currentLocale)
    }

    val alreadyInLanguageMessage = stringResource(R.string.lyrics_already_in_language, translationLanguageName)
    val translationUnavailableMessage = stringResource(R.string.lyrics_translation_unavailable)
    val alreadyRomanizedMessage = stringResource(R.string.lyrics_already_romanized)
    val romanizationUnavailableMessage = stringResource(R.string.lyrics_romanization_unavailable)

    var translationState by remember(trackId, translationLanguage, lines) {
        mutableStateOf<LyricsTranslationUiState>(LyricsTranslationUiState.Idle)
    }
    var romanizationState by remember(trackId, translationLanguage, lines) {
        mutableStateOf<LyricsTranslationUiState>(LyricsTranslationUiState.Idle)
    }
    var lyricsDisplayMode by remember(trackId, translationLanguage, lines) {
        mutableStateOf(LyricsDisplayMode.Original)
    }

    val showingTranslation = lyricsTranslationEnabled && lyricsDisplayMode == LyricsDisplayMode.Translated
    val showingRomanization = lyricsDisplayMode == LyricsDisplayMode.Romanized
    var translationTransition by remember(trackId) { mutableIntStateOf(0) }

    var translationJob by remember(trackId, translationLanguage, lines) {
        mutableStateOf<Job?>(null)
    }
    var romanizationJob by remember(trackId, translationLanguage, lines) {
        mutableStateOf<Job?>(null)
    }

    LaunchedEffect(lyricsTranslationEnabled) {
        if (!lyricsTranslationEnabled) {
            translationJob?.cancel()
            if (translationState is LyricsTranslationUiState.Loading) {
                translationState = LyricsTranslationUiState.Idle
            }
            if (lyricsDisplayMode == LyricsDisplayMode.Translated) {
                lyricsDisplayMode = LyricsDisplayMode.Original
            }
        }
    }

    DisposableEffect(trackId, translationLanguage, lines) {
        onDispose {
            translationJob?.cancel()
            romanizationJob?.cancel()
        }
    }

    val displayedLyrics = when (lyricsDisplayMode) {
        LyricsDisplayMode.Translated ->
            if (lyricsTranslationEnabled) {
                (translationState as? LyricsTranslationUiState.Ready)?.lines ?: lines
            } else lines
        LyricsDisplayMode.Romanized ->
            (romanizationState as? LyricsTranslationUiState.Ready)?.lines ?: lines
        LyricsDisplayMode.Original -> lines
    }

    val lyricsSubLines = when (lyricsDisplayMode) {
        LyricsDisplayMode.Translated ->
            if (lyricsTranslationEnabled) (translationState as? LyricsTranslationUiState.Ready)?.lines else null
        LyricsDisplayMode.Romanized -> (romanizationState as? LyricsTranslationUiState.Ready)?.lines
        LyricsDisplayMode.Original -> null
    }

    val translationScope = rememberCoroutineScope()

    val toggleTranslation: () -> Unit = toggleTranslation@{
        if (!lyricsTranslationEnabled) return@toggleTranslation
        when (val state = translationState) {
            is LyricsTranslationUiState.Ready -> {
                lyricsDisplayMode = if (showingTranslation) {
                    LyricsDisplayMode.Original
                } else {
                    LyricsDisplayMode.Translated
                }
                translationTransition++
            }
            LyricsTranslationUiState.Loading -> Unit
            is LyricsTranslationUiState.SameLanguage -> {
                Toast.makeText(context, alreadyInLanguageMessage, Toast.LENGTH_SHORT).show()
            }
            LyricsTranslationUiState.Idle -> {
                if (lines.isEmpty()) return@toggleTranslation
                translationState = LyricsTranslationUiState.Loading
                romanizationJob?.cancel()
                if (romanizationState is LyricsTranslationUiState.Loading) {
                    romanizationState = LyricsTranslationUiState.Idle
                }
                translationJob?.cancel()
                translationJob = translationScope.launch {
                    when (
                        val result = LyricsTranslation.translate(
                            trackId = trackId,
                            lines = lines,
                            targetLanguageTag = translationLanguage,
                        )
                    ) {
                        is LyricsTranslation.Result.Translated -> {
                            translationState = LyricsTranslationUiState.Ready(result.lines)
                            lyricsDisplayMode = LyricsDisplayMode.Translated
                            translationTransition++
                        }
                        is LyricsTranslation.Result.SameLanguage -> {
                            translationState = LyricsTranslationUiState.SameLanguage(result.language)
                            Toast.makeText(context, alreadyInLanguageMessage, Toast.LENGTH_SHORT).show()
                        }
                        LyricsTranslation.Result.Unavailable -> {
                            translationState = LyricsTranslationUiState.Idle
                            Toast.makeText(context, translationUnavailableMessage, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    val toggleRomanization: () -> Unit = toggleRomanization@{
        when (val state = romanizationState) {
            is LyricsTranslationUiState.Ready -> {
                lyricsDisplayMode = if (showingRomanization) {
                    LyricsDisplayMode.Original
                } else {
                    LyricsDisplayMode.Romanized
                }
                translationTransition++
            }
            LyricsTranslationUiState.Loading -> Unit
            is LyricsTranslationUiState.SameLanguage -> {
                Toast.makeText(context, alreadyRomanizedMessage, Toast.LENGTH_SHORT).show()
            }
            LyricsTranslationUiState.Idle -> {
                if (lines.isEmpty()) return@toggleRomanization
                romanizationState = LyricsTranslationUiState.Loading
                translationJob?.cancel()
                if (translationState is LyricsTranslationUiState.Loading) {
                    translationState = LyricsTranslationUiState.Idle
                }
                romanizationJob?.cancel()
                romanizationJob = translationScope.launch {
                    when (
                        val result = LyricsTranslation.romanize(
                            trackId = trackId,
                            lines = lines,
                            targetLanguageTag = translationLanguage,
                        )
                    ) {
                        is LyricsTranslation.RomanizationResult.Romanized -> {
                            romanizationState = LyricsTranslationUiState.Ready(result.lines)
                            lyricsDisplayMode = LyricsDisplayMode.Romanized
                            translationTransition++
                        }
                        LyricsTranslation.RomanizationResult.AlreadyRomanized -> {
                            romanizationState = LyricsTranslationUiState.SameLanguage("Latn")
                            Toast.makeText(context, alreadyRomanizedMessage, Toast.LENGTH_SHORT).show()
                        }
                        LyricsTranslation.RomanizationResult.Unavailable -> {
                            romanizationState = LyricsTranslationUiState.Idle
                            Toast.makeText(context, romanizationUnavailableMessage, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    val status = when {
        lyricsTranslationEnabled && translationState is LyricsTranslationUiState.Loading ->
            stringResource(R.string.translating_lyrics_to, translationLanguageName)
        romanizationState is LyricsTranslationUiState.Loading ->
            stringResource(R.string.romanizing_lyrics)
        showingTranslation ->
            stringResource(R.string.lyrics_translated_to, translationLanguageName)
        showingRomanization ->
            stringResource(R.string.lyrics_romanized)
        lyricsTranslationEnabled && translationState is LyricsTranslationUiState.SameLanguage ->
            stringResource(R.string.lyrics_already_in_language, translationLanguageName)
        romanizationState is LyricsTranslationUiState.SameLanguage ->
            stringResource(R.string.lyrics_already_romanized)
        else -> ""
    }

    return LyricsTranslationUi(
        displayedLyrics = displayedLyrics,
        subLines = lyricsSubLines,
        translationState = translationState,
        romanizationState = romanizationState,
        showingTranslation = showingTranslation,
        showingRomanization = showingRomanization,
        transition = translationTransition,
        status = status,
        toggleTranslation = toggleTranslation,
        toggleRomanization = toggleRomanization,
        translateCurrentLineOnly = translateCurrentLineOnly,
        translationEnabled = lyricsTranslationEnabled,
    )
}

@Composable
fun TranslationToggleButton(
    state: LyricsTranslationUiState,
    showingTranslation: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
) {
    val active = showingTranslation || state is LyricsTranslationUiState.Loading
    val buttonTint = when {
        !enabled || state is LyricsTranslationUiState.SameLanguage -> tint.copy(alpha = 0.42f)
        active -> tint
        else -> tint.copy(alpha = 0.78f)
    }
    val discAlpha by animateFloatAsState(
        targetValue = if (active) 0.35f else 0.18f,
        label = "translateDisc",
    )
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(tint.copy(alpha = discAlpha))
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (state is LyricsTranslationUiState.Loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(17.dp),
                color = buttonTint,
                strokeWidth = 2.dp,
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Translate,
                contentDescription = stringResource(
                    if (showingTranslation) R.string.show_original_lyrics
                    else R.string.translate_lyrics,
                ),
                tint = buttonTint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
