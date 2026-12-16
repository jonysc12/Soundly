package com.soundly.ui.screens.settings.pages

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import com.soundly.ui.theme.LocalVisualEffects
import kotlin.math.roundToInt
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ui.feice.mochi.navigation.rememberMochiNavSettled
import com.soundly.R
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import com.soundly.data.repository.AnimationSpeed
import com.soundly.data.repository.LyricsStyle
import com.soundly.player.StructuredLyricLine
import com.soundly.player.TimedWord
import com.soundly.player.lyrics.LyricsSource
import com.soundly.ui.componentes.Lyrics_fullscreen.resolveActiveLine
import com.soundly.ui.componentes.SweptLyricLine
import com.soundly.ui.componentes.lyrics_constellation.ConstellationPreview
import com.soundly.ui.componentes.lyrics_line.ContinuousLinePreview
import com.soundly.ui.screens.settings.SettingsLayout
import ui.feice.mochi.basic.MochiSegmentedBehavior
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSwitch
import kotlinx.collections.immutable.persistentListOf
import com.soundly.ui.theme.SoundlyTheme
import kotlinx.coroutines.isActive
import kotlin.math.abs

private const val LYRICS_WAVE_SHADER = """
    uniform float2 iResolution;
    uniform float iTime;
    layout(color) uniform half4 color1; // Normal
    layout(color) uniform half4 color2; // Vibrante
    layout(color) uniform half4 color3; // Claro
    layout(color) uniform half4 bgColor;

    float2 hash(float2 p) {
        p = float2(dot(p, float2(127.1, 311.7)), dot(p, float2(269.5, 183.3)));
        return -1.0 + 2.0 * fract(sin(p) * 43758.5453123);
    }

    float noise(float2 p) {
        float2 i = floor(p);
        float2 f = fract(p);
        float2 u = f * f * (3.0 - 2.0 * f);
        return mix(mix(dot(hash(i + float2(0.0, 0.0)), f - float2(0.0, 0.0)),
                       dot(hash(i + float2(1.0, 0.0)), f - float2(1.0, 0.0)), u.x),
                   mix(dot(hash(i + float2(0.0, 1.0)), f - float2(0.0, 1.0)),
                       dot(hash(i + float2(1.0, 1.0)), f - float2(1.0, 1.0)), u.x), u.y);
    }

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / iResolution.xy;
        float t = iTime * 0.12;
        
        float n = noise(uv * 1.0 + t * 0.15);
        float n2 = noise(uv * 1.8 - t * 0.25);
        float combined = (n + n2) * 0.5 + 0.5;
        float mixVal = smoothstep(0.3, 0.7, combined);
        half4 baseColor = mix(color1, color2, mixVal);
        
        float n3 = noise(uv * 2.0 + t * 0.3) * 0.5 + 0.5;
        float highlight = smoothstep(0.4, 0.8, n3);
        
        half4 finalColor = mix(baseColor, color3, highlight * 0.7);
        finalColor += color3 * highlight * 0.2;
        
        return mix(bgColor, finalColor, 0.95);
    }
"""

@Composable
fun LyricsPage(
    onBack: () -> Unit,
    viewModel: LyricsViewModel = hiltViewModel()
) {
    val expansionSpeed by viewModel.lyricsExpansionSpeed.collectAsStateWithLifecycle()
    val lyricsStyle by viewModel.lyricsStyle.collectAsStateWithLifecycle()
    val useAgsl by viewModel.useLyricsAgslAnimation.collectAsStateWithLifecycle()
    val translationEnabled by viewModel.lyricsTranslationEnabled.collectAsStateWithLifecycle()
    val translateCurrentLineOnly by viewModel.translateCurrentLineOnly.collectAsStateWithLifecycle()
    val sourceOrder by viewModel.sourceOrder.collectAsStateWithLifecycle()
    val sourcesEnabled by viewModel.sourcesEnabled.collectAsStateWithLifecycle()

    LyricsPageContent(
        expansionSpeed = expansionSpeed,
        lyricsStyle = lyricsStyle,
        useAgsl = useAgsl,
        translationEnabled = translationEnabled,
        translateCurrentLineOnly = translateCurrentLineOnly,
        sourceOrder = sourceOrder,
        sourcesEnabled = sourcesEnabled,
        onBack = onBack,
        onSpeedSelected = viewModel::setLyricsExpansionSpeed,
        onStyleSelected = viewModel::setLyricsStyle,
        onAgslToggle = viewModel::setUseLyricsAgslAnimation,
        onTranslationToggle = viewModel::setLyricsTranslationEnabled,
        onTranslateCurrentLineOnlyToggle = viewModel::setTranslateCurrentLineOnly,
        onSourceToggle = viewModel::toggleSource,
        onSourceMove = viewModel::moveSource
    )
}

@Composable
fun LyricsPageContent(
    expansionSpeed: AnimationSpeed,
    lyricsStyle: LyricsStyle = LyricsStyle.STANDARD,
    useAgsl: Boolean,
    translationEnabled: Boolean = true,
    translateCurrentLineOnly: Boolean = false,
    sourceOrder: List<LyricsSource>,
    sourcesEnabled: Set<LyricsSource>,
    onBack: () -> Unit,
    onSpeedSelected: (AnimationSpeed) -> Unit,
    onStyleSelected: (LyricsStyle) -> Unit = {},
    onAgslToggle: (Boolean) -> Unit,
    onTranslationToggle: (Boolean) -> Unit = {},
    onTranslateCurrentLineOnlyToggle: (Boolean) -> Unit = {},
    onSourceToggle: (LyricsSource, Boolean) -> Unit,
    onSourceMove: (LyricsSource, Int) -> Unit
) {
    SettingsLayout(
        title = "",
        onBack = onBack
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 32.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // Hero Section
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.05f)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lyrics,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.lyrics_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Ajusta la velocidad y los efectos visuales avanzados de las letras de tus canciones",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 4.dp)
                    )
                }
            }

            // Preview Section
            LyricsPreview(useAgsl = useAgsl, lyricsStyle = lyricsStyle)

            // Animations Group
            LyricsGroupHeader(stringResource(R.string.lyrics_section_animations))

            LyricsStyleCard(
                lyricsStyle = lyricsStyle,
                onStyleSelected = onStyleSelected
            )

            LyricsSpeedCard(
                expansionSpeed = expansionSpeed,
                onSpeedSelected = onSpeedSelected
            )

            LyricsSwitchCard(
                useAgsl = useAgsl,
                onAgslToggle = onAgslToggle
            )

            // Translation Group
            LyricsGroupHeader(stringResource(R.string.translate_lyrics))

            LyricsTranslationEnabledCard(
                enabled = translationEnabled,
                onToggle = onTranslationToggle
            )

            AnimatedVisibility(visible = translationEnabled) {
                LyricsTranslateCurrentLineOnlyCard(
                    enabled = translateCurrentLineOnly,
                    onToggle = onTranslateCurrentLineOnlyToggle
                )
            }

            // Provider Group: la prioridad es el orden — arriba se consulta
            // primero, y una respuesta palabra a palabra de cualquiera gana.
            LyricsGroupHeader("Fuentes de letras")

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
            ) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    sourceOrder.forEachIndexed { index, source ->
                        LyricsSourceRow(
                            source = source,
                            index = index,
                            total = sourceOrder.size,
                            enabled = source in sourcesEnabled,
                            onToggle = { onSourceToggle(source, it) },
                            onMove = { delta -> onSourceMove(source, delta) }
                        )
                        if (index < sourceOrder.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                        }
                    }
                }
            }

            Text(
                text = "Una fuente desactivada nunca se contacta, ni siquiera para ayudar a las demás. Las que dicen \"palabra a palabra\" alimentan el barrido del karaoke.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 28.dp)
            )

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun LyricsSourceRow(
    source: LyricsSource,
    index: Int,
    total: Int,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onMove: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = source.label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (source.wordSynced) FontWeight.Bold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = source.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(
            onClick = { onMove(-1) },
            enabled = index > 0,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowUpward,
                contentDescription = "Subir ${source.label}",
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(
            onClick = { onMove(1) },
            enabled = index < total - 1,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowDownward,
                contentDescription = "Bajar ${source.label}",
                modifier = Modifier.size(18.dp)
            )
        }
        MochiSwitch(checked = enabled, onCheckedChange = onToggle)
    }
}

@Composable
private fun LyricsGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LyricsStyleCard(
    lyricsStyle: LyricsStyle,
    onStyleSelected: (LyricsStyle) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (lyricsStyle) {
                            LyricsStyle.STANDARD -> Icons.Rounded.Lyrics
                            LyricsStyle.MOCHI_WRITING -> Icons.Rounded.Draw
                            LyricsStyle.CONSTELLATION -> Icons.Rounded.AutoAwesome
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Column {
                    Text(
                        text = "Estilo de letras",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            val styleLabels = remember {
                persistentListOf(
                    LyricsStyle.STANDARD.label,
                    LyricsStyle.MOCHI_WRITING.label,
                    LyricsStyle.CONSTELLATION.label,
                )
            }
            MochiSegmentedControl(
                selectedIndex = LyricsStyle.entries.indexOf(lyricsStyle).coerceAtLeast(0),
                onSelect = { index -> onStyleSelected(LyricsStyle.entries[index]) },
                items = styleLabels,
                behavior = remember { MochiSegmentedBehavior(segmentPadding = 8.dp) },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = when (lyricsStyle) {
                    LyricsStyle.STANDARD -> "Muestra las letras en lista sincronizada palabra por palabra con desplazamiento suave y resplandor en notas sostenidas."
                    LyricsStyle.MOCHI_WRITING -> "Escribe la canción a mano con trazo caligráfico luminoso, uniendo cada frase con fluidez, dibujando motivos musicales en las pausas y permitiéndote tocar una frase para saltar a ella. Disponible en todos los estilos de reproducción."
                    LyricsStyle.CONSTELLATION -> "Convierte cada frase en una constelación de estrellas sobre tu fondo actual: cometas conectan cada verso, anillos astrolabio iluminan la palabra activa, puedes tocar cualquier estrella para saltar a ella y las pausas cobran vida con órbitas celestes."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LyricsSpeedCard(
    expansionSpeed: AnimationSpeed,
    onSpeedSelected: (AnimationSpeed) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.lyrics_expansion_speed_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            val normalLabel = stringResource(R.string.speed_normal)
            val slowLabel = stringResource(R.string.speed_slow)
            val speedLabels = remember(normalLabel, slowLabel) {
                persistentListOf(normalLabel, slowLabel)
            }
            MochiSegmentedControl(
                selectedIndex = AnimationSpeed.entries.indexOf(expansionSpeed).coerceAtLeast(0),
                onSelect = { index -> onSpeedSelected(AnimationSpeed.entries[index]) },
                items = speedLabels,
                modifier = Modifier.fillMaxWidth()
            )
            
            Spacer(modifier = Modifier.height(12.dp))
            
            Text(
                text = stringResource(R.string.lyrics_expansion_speed_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LyricsTranslationEnabledCard(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)

    Surface(
        onClick = { onToggle(!enabled) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        shape = RoundedCornerShape(24.dp),
        color = backgroundColor
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Translate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.lyrics_translation_enabled_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (enabled) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.lyrics_translation_enabled_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            MochiSwitch(
                checked = enabled,
                onCheckedChange = onToggle
            )
        }
    }
}

@Composable
private fun LyricsTranslateCurrentLineOnlyCard(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)

    Surface(
        onClick = { onToggle(!enabled) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        shape = RoundedCornerShape(24.dp),
        color = backgroundColor
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Subtitles,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.lyrics_translate_current_line_only_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (enabled) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.lyrics_translate_current_line_only_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            MochiSwitch(
                checked = enabled,
                onCheckedChange = onToggle
            )
        }
    }
}

@Composable
private fun LyricsSwitchCard(
    useAgsl: Boolean,
    onAgslToggle: (Boolean) -> Unit
) {
    val backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)

    Surface(
        onClick = { onAgslToggle(!useAgsl) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        shape = RoundedCornerShape(24.dp),
        color = backgroundColor
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.lyrics_agsl_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (useAgsl) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.lyrics_agsl_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            MochiSwitch(
                checked = useAgsl,
                onCheckedChange = onAgslToggle
            )
        }
    }
}

@Composable
private fun LyricsPreview(
    useAgsl: Boolean,
    lyricsStyle: LyricsStyle = LyricsStyle.STANDARD,
) {
    val containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val vibrantColor = remember(containerColor) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(containerColor.toArgb(), hsv)
        hsv[1] = (hsv[1] * 2.2f).coerceIn(0f, 1f)
        hsv[2] = (hsv[2] * 1.4f).coerceIn(0f, 1f)
        Color(android.graphics.Color.HSVToColor(hsv))
    }
    val lightColor = remember(containerColor) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(containerColor.toArgb(), hsv)
        hsv[2] = (hsv[2] * 2.5f).coerceIn(0f, 1f)
        hsv[1] = (hsv[1] * 0.35f).coerceIn(0f, 1f)
        Color(android.graphics.Color.HSVToColor(hsv))
    }

    val settled by rememberMochiNavSettled()
    val infiniteTransition = if (settled && useAgsl) {
        rememberInfiniteTransition(label = "agsl_preview")
    } else {
        null
    }
    val timeState = infiniteTransition?.animateFloat(
        initialValue = 0f,
        targetValue = 100f,
        animationSpec = infiniteRepeatable(
            animation = tween(60000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "time"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_preview_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .height(225.dp)
                .clip(MaterialTheme.shapes.extraLarge)
                .background(containerColor),
            contentAlignment = Alignment.Center
        ) {
            if (useAgsl && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val shader = remember { RuntimeShader(LYRICS_WAVE_SHADER) }
                val shaderBrush = remember(shader) { ShaderBrush(shader) }
                val c1 = containerColor.toArgb()
                val c2 = vibrantColor.toArgb()
                val c3 = lightColor.toArgb()
                LaunchedEffect(shader, c1, c2, c3) {
                    shader.setColorUniform("color1", c1)
                    shader.setColorUniform("color2", c2)
                    shader.setColorUniform("color3", c3)
                    shader.setColorUniform("bgColor", c1)
                }
                androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                    shader.setFloatUniform("iResolution", size.width, size.height)
                    shader.setFloatUniform("iTime", timeState?.value ?: 0f)
                    drawRect(brush = shaderBrush)
                }
            } else if (useAgsl) {
                val fallbackColors = remember(vibrantColor, lightColor) {
                    listOf(vibrantColor.copy(alpha = 0.4f), lightColor.copy(alpha = 0.4f), Color.Transparent)
                }
                androidx.compose.foundation.Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(80.dp)
                ) {
                    val t = timeState?.value ?: 0f
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = fallbackColors,
                            center = Offset(t * 5f, t * 2.5f),
                            radius = 600f
                        )
                    )
                }
            }

            AnimatedContent(
                targetState = lyricsStyle,
                transitionSpec = {
                    (fadeIn(tween(380, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(380, easing = FastOutSlowInEasing)) { it / 10 } +
                        scaleIn(initialScale = 0.96f, animationSpec = tween(380, easing = FastOutSlowInEasing)))
                        .togetherWith(
                            fadeOut(tween(240, easing = FastOutSlowInEasing)) +
                                slideOutVertically(tween(240, easing = FastOutSlowInEasing)) { -it / 12 } +
                                scaleOut(targetScale = 1.03f, animationSpec = tween(240, easing = FastOutSlowInEasing)),
                        )
                        .using(SizeTransform(clip = false))
                },
                modifier = Modifier.fillMaxSize(),
                label = "lyricsStylePreviewTransition",
            ) { style ->
                when (style) {
                    LyricsStyle.MOCHI_WRITING -> {
                        ContinuousLinePreview(
                            inkColor = MaterialTheme.colorScheme.onSurface,
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    LyricsStyle.CONSTELLATION -> {
                        ConstellationPreview(
                            inkColor = MaterialTheme.colorScheme.onSurface,
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    LyricsStyle.STANDARD -> {
                        StandardLyricsPreview(
                            inkColor = MaterialTheme.colorScheme.onSurface,
                            settled = settled,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

private const val STANDARD_PREVIEW_LOOP_MS = 13_200L
private val STANDARD_PREVIEW_ALPHA = floatArrayOf(1f, 0.8f, 0.7f, 0.58f, 0.46f)
private val STANDARD_PREVIEW_BLUR = arrayOf(0.dp, 1.dp, 1.dp, 1.7.dp, 2.4.dp)

private fun timedLine(startMs: Long, endMs: Long, vararg words: String): StructuredLyricLine {
    val span = (endMs - startMs).coerceAtLeast(words.size * 120L)
    val timedWords = words.mapIndexed { idx, w ->
        val wStart = startMs + span * idx / words.size
        val wEnd = startMs + span * (idx + 1) / words.size
        TimedWord(text = w, startMs = wStart, endMs = wEnd)
    }
    return StructuredLyricLine(
        text = words.joinToString(" "),
        startMs = startMs,
        endMs = endMs,
        words = timedWords,
    )
}

private val STANDARD_PREVIEW_LINES = listOf(
    timedLine(300L, 2_550L, "I", "remember", "when", "we", "used", "to", "sit"),
    timedLine(2_800L, 5_350L, "In", "the", "government", "yard", "in", "Trenchtown"),
    timedLine(5_600L, 7_950L, "Observing", "the", "hypocrites"),
    timedLine(8_200L, 10_650L, "Mingle", "with", "the", "good", "people", "we", "meet"),
    timedLine(10_900L, 13_000L, "Good", "friends", "we", "have,", "good", "friends", "we've", "lost"),
)

@Composable
private fun StandardLyricsPreview(
    inkColor: Color,
    settled: Boolean,
    modifier: Modifier = Modifier,
) {
    val lines = remember { STANDARD_PREVIEW_LINES }
    val clock = remember { mutableLongStateOf(950L) }
    val listState = rememberLazyListState()

    LaunchedEffect(settled) {
        if (!settled) return@LaunchedEffect
        val baseOffsetMs = clock.longValue
        val startNs = System.nanoTime() - baseOffsetMs * 1_000_000L
        while (isActive) {
            val frameNs = withFrameNanos { it }
            clock.longValue = ((frameNs - startNs) / 1_000_000L) % STANDARD_PREVIEW_LOOP_MS
        }
    }

    val activeIndex by remember {
        derivedStateOf { resolveActiveLine(lines, clock.longValue).coerceAtLeast(0) }
    }

    LaunchedEffect(activeIndex) {
        listState.animateScrollToItem(activeIndex)
    }

    val lineStyle = MaterialTheme.typography.titleLarge.copy(
        fontSize = 20.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.3).sp,
    )

    val density = LocalDensity.current
    val visualEffects = LocalVisualEffects.current
    val isBlurActive = visualEffects?.isBlurActive ?: (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
    val maxPreviewBlurPx = with(density) { STANDARD_PREVIEW_BLUR.last().toPx() }
    val blurSteps = 4
    val cachedPreviewBlurs = remember(maxPreviewBlurPx, isBlurActive) {
        if (isBlurActive && maxPreviewBlurPx > 0.5f) {
            Array<RenderEffect?>(blurSteps + 1) { step ->
                if (step == 0) {
                    null
                } else {
                    val radius = maxPreviewBlurPx * step / blurSteps
                    BlurEffect(radius, radius, TileMode.Decal)
                }
            }
        } else {
            null
        }
    }

    LazyColumn(
        state = listState,
        userScrollEnabled = false,
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 70.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.18f to Color.Black,
                        0.82f to Color.Black,
                        1f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        itemsIndexed(
            items = lines,
            key = { index, line -> "${index}_${line.startMs}" },
            contentType = { _, _ -> "std_lyric_preview" },
        ) { index, line ->
            val isActive = index == activeIndex
            val distance = abs(index - activeIndex)
            val lineAlphaState = animateFloatAsState(
                targetValue = STANDARD_PREVIEW_ALPHA[distance.coerceAtMost(STANDARD_PREVIEW_ALPHA.lastIndex)],
                animationSpec = tween(durationMillis = 420),
                label = "stdPreviewAlpha",
            )
            val scaleState = animateFloatAsState(
                targetValue = if (isActive) 1f else 0.96f,
                animationSpec = tween(durationMillis = 420),
                label = "stdPreviewScale",
            )
            val targetBlurPx = with(density) {
                STANDARD_PREVIEW_BLUR[distance.coerceAtMost(STANDARD_PREVIEW_BLUR.lastIndex)].toPx()
            }
            val blurPxState = animateFloatAsState(
                targetValue = if (cachedPreviewBlurs != null) targetBlurPx else 0f,
                animationSpec = tween(durationMillis = 420),
                label = "stdPreviewBlur",
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val s = scaleState.value
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        alpha = lineAlphaState.value
                        renderEffect = if (cachedPreviewBlurs != null && maxPreviewBlurPx > 0.5f) {
                            val step = ((blurPxState.value / maxPreviewBlurPx).coerceIn(0f, 1f) * blurSteps)
                                .roundToInt()
                                .coerceIn(0, blurSteps)
                            cachedPreviewBlurs[step]
                        } else {
                            null
                        }
                    },
            ) {
                SweptLyricLine(
                    line = line,
                    clock = clock,
                    style = lineStyle,
                    dimAlpha = 0.45f,
                    glowAlpha = if (isActive) 0.25f else 0f,
                    glowRoom = 4.dp,
                    feather = isActive,
                    rise = true,
                    color = inkColor,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun LyricsPagePreview() {
    SoundlyTheme {
        LyricsPageContent(
            expansionSpeed = AnimationSpeed.NORMAL,
            useAgsl = true,
            sourceOrder = LyricsSource.offered,
            sourcesEnabled = LyricsSource.offered.toSet(),
            onBack = {},
            onSpeedSelected = {},
            onAgslToggle = {},
            onSourceToggle = { _, _ -> },
            onSourceMove = { _, _ -> }
        )
    }
}
