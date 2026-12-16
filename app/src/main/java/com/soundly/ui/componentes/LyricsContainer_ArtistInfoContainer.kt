@file:OptIn(ExperimentalSharedTransitionApi::class)
package com.soundly.ui.componentes

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.carousel.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import androidx.compose.ui.res.stringResource
import com.soundly.R
import com.soundly.data.repository.LyricsStyle
import com.soundly.player.ArtistUiState
import com.soundly.ui.componentes.lyrics_constellation.SoundlyConstellationAdapter
import com.soundly.ui.componentes.lyrics_constellation.SoundlyConstellationStage
import com.soundly.ui.componentes.lyrics_line.SoundlyContinuousLineStage
import com.soundly.ui.componentes.lyrics_line.SoundlyLineScriptAdapter
import com.soundly.ui.screens.settings.pages.LyricsViewModel
import com.soundly.player.LyricsUiState
import com.soundly.ui.componentes.Lyrics_fullscreen.LyricAnchorMode
import com.soundly.ui.componentes.Lyrics_fullscreen.LyricLineItem
import com.soundly.ui.componentes.Lyrics_fullscreen.computeLyricScrollLead
import com.soundly.ui.componentes.Lyrics_fullscreen.lyricJumpStagger
import com.soundly.ui.componentes.Lyrics_fullscreen.rememberLyricClock
import com.soundly.ui.componentes.Lyrics_fullscreen.rememberLyricJumpController
import com.soundly.ui.componentes.Lyrics_fullscreen.resolveActiveLine
import com.soundly.ui.componentes.Lyrics_fullscreen.toStructuredFallback
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ArtistInfoContainer(
    modifier: Modifier = Modifier,
    artistName: String,
    artistDescription: String,
    imageUrl: String,
    onColor: Color,
    isLoading: Boolean = false,
    onClick: () -> Unit = {}
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(260.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(onColor.copy(alpha = 0.05f))
            .clickable(onClick = onClick)
            .animateContentSize(),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = isLoading,
            transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(400)) },
            label = "artistInfoLoading"
        ) { loading ->
            if (loading) {
                LoadingIndicator(
                    color = onColor.copy(alpha = 0.7f)
                )
            } else {
                ArtistCardContent(
                    artistName = artistName,
                    artistDescription = artistDescription,
                    imageUrl = imageUrl
                )
            }
        }
    }
}

@Composable
private fun ArtistCardContent(
    artistName: String,
    artistDescription: String,
    imageUrl: String,
    showText: Boolean = true
) {
    Box(modifier = Modifier.fillMaxSize()) {
        AsyncImage(
            model = coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                .data(imageUrl)
                .crossfade(true)
                .allowHardware(true)
                .build(),
            contentDescription = artistName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to Color.Black.copy(alpha = 0.05f),
                            0.5f to Color.Black.copy(alpha = 0.45f),
                            1f to Color.Black.copy(alpha = 0.85f)
                        )
                    )
                )
        )

        AnimatedVisibility(
            visible = showText,
            enter = fadeIn(tween(400)) + expandVertically(tween(400)),
            exit = fadeOut(tween(300)) + shrinkVertically(tween(300)),
            modifier = Modifier.align(Alignment.BottomStart)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
            ) {
                Text(
                    text = artistName,
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White
                )

                Spacer(Modifier.height(6.dp))

                Text(
                    text = artistDescription,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistsCarouselContainer(
    artists: List<ArtistUiState>,
    onColor: Color,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    onArtistClick: (String) -> Unit = {}
) {
    if (isLoading) {
        val fallbackName = artists.firstOrNull()?.name.orEmpty()
        ArtistInfoContainer(
            artistName = fallbackName.ifBlank { stringResource(R.string.loading) },
            artistDescription = "",
            imageUrl = artists.firstOrNull()?.imageUrl.orEmpty(),
            onColor = onColor,
            isLoading = true,
            onClick = {
                if (fallbackName.isNotBlank()) onArtistClick(fallbackName)
            },
            modifier = modifier
        )
        return
    }

    if (artists.isEmpty()) return

    if (artists.size == 1) {
        val artist = artists[0]
        ArtistInfoContainer(
            artistName = artist.name,
            artistDescription = artist.description,
            imageUrl = artist.imageUrl,
            onColor = onColor,
            onClick = { onArtistClick(artist.name) },
            modifier = modifier
        )
    } else {
        val carouselState = rememberSoundlyCarouselState { artists.size }
        
        SoundlyMultiBrowseCarousel(
            state = carouselState,
            preferredItemWidth = 240.dp,
            itemSpacing = 12.dp,
            contentPadding = PaddingValues(horizontal = 0.dp),
            modifier = modifier
                .fillMaxWidth()
                .height(260.dp)
        ) { index ->
            val artist = artists[index]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(24.dp))
                    .background(onColor.copy(alpha = 0.05f))
                    .clickable { onArtistClick(artist.name) },
                contentAlignment = Alignment.Center
            ) {
                val isFocused = index == carouselState.currentItem
                ArtistCardContent(
                    artistName = artist.name,
                    artistDescription = artist.description,
                    imageUrl = artist.imageUrl,
                    showText = isFocused
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LyricsContainer(
    lyrics: LyricsUiState,
    positionMs: Long,
    onColor: Color,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    durationMs: Long = 0L,
    trackKey: String = "",
    title: String = "",
    positionNow: (() -> Long)? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    onExpand: () -> Unit = {}
) {
    val lines = remember(lyrics) { lyrics.structuredLines.ifEmpty { lyrics.toStructuredFallback() } }
    val lyricsViewModel = if (androidx.compose.ui.platform.LocalInspectionMode.current) {
        null
    } else {
        hiltViewModel<LyricsViewModel>()
    }
    val lyricsStyle = lyricsViewModel?.lyricsStyle?.collectAsStateWithLifecycle()?.value ?: LyricsStyle.STANDARD
    val allowTranslation = lyricsViewModel?.lyricsTranslationEnabled?.collectAsStateWithLifecycle()?.value ?: true
    val useContinuousLine = remember(lyricsStyle, lyrics, lines) {
        lyricsStyle == LyricsStyle.MOCHI_WRITING && SoundlyLineScriptAdapter.canRender(lyrics, lines)
    }
    val useConstellations = remember(lyricsStyle, lyrics, lines) {
        lyricsStyle == LyricsStyle.CONSTELLATION && SoundlyConstellationAdapter.canRender(lyrics, lines)
    }
    val lyricsContentKey = remember(lyrics.rawContent, lyrics.plainText) {
        lyrics.rawContent ?: lyrics.plainText.orEmpty()
    }
    val listState = rememberLazyListState()
    val activeIndex = remember(lines, positionMs) { resolveActiveLine(lines, positionMs) }

    // Un reloj por fotograma para el barrido de las palabras: las lecturas del
    // reproductor llegan cada medio segundo y no alcanzan para animar. Ver
    // `LyricsClock`.
    val clock = rememberLyricClock(
        key = lines,
        positionMs = positionMs,
        isPlaying = isPlaying,
    )

    val room = 0.55f
    val viewportHeight = lerp(170.dp, 320.dp, room)
    val horizontalPadding = lerp(16.dp, 24.dp, room)
    val verticalPadding = lerp(14.dp, 20.dp, room)
    val lineSpacing = lerp(12.dp, 18.dp, room)

    val topPaddingDp = 16.dp
    
    LaunchedEffect(lyricsContentKey) {
        if (activeIndex < 0) {
            listState.scrollToItem(0)
        }
    }

    val leadIndex by remember(lines) {
        derivedStateOf {
            val now = clock.longValue
            val lead = computeLyricScrollLead(lines, now)
            resolveActiveLine(lines, now + lead).takeIf { it >= 0 } ?: activeIndex
        }
    }
    val jumpController = rememberLyricJumpController(
        listState = listState,
        lines = lines,
        trackKey = lyricsContentKey,
        targetIndex = leadIndex,
        enabled = lines.isNotEmpty() && leadIndex >= 0,
        anchorMode = LyricAnchorMode.CENTER,
        positionMsProvider = { clock.longValue },
    )

    val sharedModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                rememberSharedContentState(key = "lyrics_container"),
                animatedVisibilityScope = animatedVisibilityScope
            )
        }
    } else Modifier

    Box(
        modifier = modifier
            .then(sharedModifier)
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(onColor.copy(alpha = 0.07f))
            .clickable { onExpand() }
            .animateContentSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = verticalPadding)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.lyrics_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = onColor,
                    modifier = Modifier.align(Alignment.CenterStart)
                )

                Button(
                    onClick = onExpand,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = onColor.copy(alpha = 0.12f),
                        contentColor = onColor
                    ),
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .height(28.dp)
                ) {
                    Text(text = stringResource(R.string.button_show_more))
                }
            }

            Spacer(Modifier.height(20.dp))

            AnimatedContent(
                targetState = lyrics.isLoading,
                transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(400)) },
                label = "lyricsContentTransition"
            ) { loading ->
                if (loading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(viewportHeight),
                        contentAlignment = Alignment.Center
                    ) {
                        LoadingIndicator(color = onColor.copy(alpha = 0.7f))
                    }
                } else if (useContinuousLine || useConstellations || lines.isNotEmpty()) {
                    val isTransitioning = animatedVisibilityScope?.transition?.let {
                        it.currentState != it.targetState
                    } ?: false

                    val contentAlpha by animateFloatAsState(
                        targetValue = if (isTransitioning) 0f else 1f,
                        animationSpec = tween(durationMillis = 400),
                        label = "lyricsFade"
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(viewportHeight)
                            .graphicsLayer { alpha = contentAlpha }
                    ) {
                        if (contentAlpha > 0f || !isTransitioning) {
                            if (useContinuousLine) {
                                SoundlyContinuousLineStage(
                                    lyrics = lyrics,
                                    lines = lines,
                                    allowTranslations = allowTranslation,
                                    trackKey = trackKey.ifBlank { lyricsContentKey },
                                    title = title,
                                    durationMs = durationMs,
                                    positionMs = positionMs,
                                    isPlaying = isPlaying,
                                    inkColor = onColor,
                                    accentColor = onColor,
                                    positionNow = positionNow,
                                    compact = true,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                        .drawWithContent {
                                            drawContent()
                                            drawRect(
                                                brush = Brush.verticalGradient(
                                                    0f to Color.Transparent,
                                                    0.12f to Color.Black,
                                                    0.88f to Color.Black,
                                                    1f to Color.Transparent,
                                                ),
                                                blendMode = BlendMode.DstIn,
                                            )
                                        },
                                )
                            } else if (useConstellations) {
                                SoundlyConstellationStage(
                                    lyrics = lyrics,
                                    lines = lines,
                                    allowTranslations = allowTranslation,
                                    trackKey = trackKey.ifBlank { lyricsContentKey },
                                    title = title,
                                    durationMs = durationMs,
                                    positionMs = positionMs,
                                    isPlaying = isPlaying,
                                    inkColor = onColor,
                                    accentColor = onColor,
                                    positionNow = positionNow,
                                    compact = true,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                        .drawWithContent {
                                            drawContent()
                                            drawRect(
                                                brush = Brush.verticalGradient(
                                                    0f to Color.Transparent,
                                                    0.12f to Color.Black,
                                                    0.88f to Color.Black,
                                                    1f to Color.Transparent,
                                                ),
                                                blendMode = BlendMode.DstIn,
                                            )
                                        },
                                )
                            } else {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(top = topPaddingDp, bottom = viewportHeight / 2),
                                    verticalArrangement = Arrangement.spacedBy(lineSpacing),
                                    userScrollEnabled = false
                                ) {
                                    itemsIndexed(
                                        items = lines,
                                        key = { index, line -> "${index}_${line.startMs}" },
                                        contentType = { _, _ -> "lyric_line" },
                                    ) { index, line ->
                                        val distanceFromActive = if (activeIndex >= 0) abs(index - activeIndex) else Int.MAX_VALUE
                                        LyricLineItem(
                                            line = line,
                                            positionMs = positionMs,
                                            clock = clock,
                                            distanceFromActive = distanceFromActive,
                                            onColor = onColor,
                                            room = room,
                                            allowTranslation = allowTranslation,
                                            sharedTransitionScope = sharedTransitionScope,
                                            animatedVisibilityScope = animatedVisibilityScope,
                                            modifier = Modifier.lyricJumpStagger(jumpController, index),
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.height(viewportHeight))
                }
            }
        }
    }
}
