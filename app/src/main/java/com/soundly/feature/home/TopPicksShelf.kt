package com.soundly.feature.home

import com.soundly.ui.componentes.rememberAmbientClock
import com.soundly.ui.componentes.ambientPhase
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.soundly.R
import com.soundly.data.repository.HomeSectionStyle
import com.soundly.ui.componentes.LocalDetailHeaderHostActive
import com.soundly.ui.componentes.rememberBackdropRequest
import com.soundly.ui.componentes.rememberMonoLogoWatermarkPainter
import com.soundly.ui.navigation.LocalBackStackCoordinator
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.recordCoverModelCacheKey
import com.soundly.ui.navigation.rememberStableCoverRequest
import kotlinx.collections.immutable.ImmutableList
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

private val TopPickCardWidth = 236.dp
private val TopPickCardShape = RoundedCornerShape(16.dp)
private val TopPickSquareCardShape = RoundedCornerShape(18.dp)
private val TopPickCompactThumbShape = RoundedCornerShape(12.dp)
private val GOOGLE_SIZE_SUFFIX = Regex("""=w\d+-h\d+[^/?]*$""")

/** Oscurece de forma continua toda la tarjeta: sin un segundo degradado que termine en un corte. */
private val ReleaseScrimBrush = Brush.verticalGradient(
    0.40f to Color.Transparent,
    0.52f to Color.Black.copy(alpha = 0.14f),
    0.66f to Color.Black.copy(alpha = 0.42f),
    0.82f to Color.Black.copy(alpha = 0.64f),
    1.0f to Color.Black.copy(alpha = 0.78f),
)
private val ReleaseCoverFadeMask = Brush.verticalGradient(
    0.56f to Color.Black,
    0.72f to Color.Black.copy(alpha = 0.72f),
    0.88f to Color.Black.copy(alpha = 0.22f),
    1.0f to Color.Transparent,
)
private val LocalTopPicksVisible = compositionLocalOf { true }
private val FeaturedArtistScrimBrush = Brush.verticalGradient(
    0.40f to Color.Transparent,
    0.76f to Color.Black.copy(alpha = 0.56f),
    1.0f to Color.Black.copy(alpha = 0.88f),
)
private val CollageBottomScrimBrush = Brush.verticalGradient(
    0.62f to Color.Transparent,
    1.0f to Color.Black.copy(alpha = 0.44f),
)
private val PersonalBottomScrimBrush = Brush.verticalGradient(
    0.55f to Color.Transparent,
    1.0f to Color.Black.copy(alpha = 0.52f),
)
private val PersonalBgColors = listOf(Color(0xFFFA2D48), Color(0xFFFF6D2E), Color(0xFFAA1E4A))
private val DiscoveryBgColors = listOf(Color(0xFF2A869F), Color(0xFF3477BA))
private val DiscoveryArrowBrush = Brush.horizontalGradient(
    0f to Color(0xFF502798),
    0.55f to Color(0xFF421C88),
    1f to Color(0xFF4A2292),
)

/**
 * Estantería editorial **"Top Picks for You" / "Lo mejor para ti"** trasplantada de BitChord:
 * tarjetas verticales 3:4 de alto impacto (último lanzamiento con desenfoque inferior,
 * estados de ánimo con emblemas animados, emisora personal, collage de artista y similares,
 * artista destacado y emisora de descubrimiento).
 */
@Composable
fun TopPicksShelf(
    picks: ImmutableList<TopPick>,
    loadingPickId: String?,
    isLoadingInitial: Boolean,
    userName: String?,
    onPickClick: (TopPick, String) -> Unit,
    modifier: Modifier = Modifier,
    sectionStyle: HomeSectionStyle = HomeSectionStyle.DEFAULT,
    subtitle: String? = null,
    isVisible: Boolean = true,
) {
    if (!isLoadingInitial && picks.isEmpty()) return

    val listState = rememberLazyListState()
    val picksSignature = remember(picks) { picks.joinToString("|") { it.id } }
    var lastSignature by remember { mutableStateOf(picksSignature) }
    LaunchedEffect(picksSignature) {
        if (picksSignature.isNotEmpty() && lastSignature.isNotEmpty() && picksSignature != lastSignature) {
            listState.animateScrollToItem(0)
        }
        lastSignature = picksSignature
    }

    CompositionLocalProvider(LocalTopPicksVisible provides isVisible) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 18.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp)) {
            Text(
                text = stringResource(R.string.top_picks_for_you),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                ),
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (isLoadingInitial && picks.isEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(
                    count = 3,
                    key = { idx -> "top_picks_shimmer_$idx" },
                    contentType = { "top_picks_shimmer" },
                ) {
                    val ratio = if (sectionStyle == HomeSectionStyle.CAROUSEL) 1f else 3f / 4f
                    val width = if (sectionStyle == HomeSectionStyle.CAROUSEL) 168.dp else TopPickCardWidth
                    Box(
                        modifier = Modifier
                            .width(width)
                            .aspectRatio(ratio)
                            .clip(TopPickCardShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                    ) {
                        ShimmerItemOverlay(
                            visible = true,
                            shape = TopPickCardShape,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            return@CompositionLocalProvider
        }

        when (sectionStyle) {
            HomeSectionStyle.LIST -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    picks.forEach { pick ->
                        val handlePickClick = remember(pick, onPickClick) {
                            { displayTitle: String ->
                                markContainerTransformTap(pick.transitionKey, pick.images.firstOrNull())
                                onPickClick(pick, displayTitle)
                            }
                        }
                        TopPickCompactRow(
                            pick = pick,
                            userName = userName,
                            isBusy = loadingPickId == pick.id,
                            onClick = handlePickClick,
                        )
                    }
                }
            }
            HomeSectionStyle.CAROUSEL -> {
                LazyRow(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(
                        items = picks,
                        key = { it.id },
                        contentType = { it.kind.name },
                    ) { pick ->
                        val handlePickClick = remember(pick, onPickClick) {
                            { displayTitle: String ->
                                markContainerTransformTap(pick.transitionKey, pick.images.firstOrNull())
                                onPickClick(pick, displayTitle)
                            }
                        }
                        TopPickSquareCard(
                            pick = pick,
                            userName = userName,
                            isBusy = loadingPickId == pick.id,
                            onClick = handlePickClick,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
            else -> {
                LazyRow(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(
                        items = picks,
                        key = { it.id },
                        contentType = { it.kind.name },
                    ) { pick ->
                        val handlePickClick = remember(pick, onPickClick) {
                            { displayTitle: String ->
                                markContainerTransformTap(pick.transitionKey, pick.images.firstOrNull())
                                onPickClick(pick, displayTitle)
                            }
                        }
                        TopPickCard(
                            pick = pick,
                            userName = userName,
                            isBusy = loadingPickId == pick.id,
                            onClick = handlePickClick,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
    }
}

/** Solo los álbumes abren un detalle; el resto de tarjetas reproduce su emisora. */
private val TopPick.transitionKey: String?
    get() = when (kind) {
        TopPickKind.LATEST_RELEASE, TopPickKind.RECOMMENDED_ALBUM -> "top_pick_$id".takeUnless { browseId.isNullOrBlank() }
        else -> null
    }

private data class TopPickCopy(
    val eyebrow: String,
    val title: String,
    val subtitle: String,
)

@Composable
private fun resolveTopPickCopy(pick: TopPick, userName: String?): TopPickCopy {
    val firstName = remember(userName) {
        userName?.trim()?.substringBefore(' ')?.takeIf { it.isNotBlank() }
    }
    val eyebrow = when (pick.kind) {
        TopPickKind.LATEST_RELEASE -> stringResource(R.string.top_picks_new_from, pick.artistName.orEmpty())
        TopPickKind.RECOMMENDED_ALBUM -> if (!pick.reasonArtist.isNullOrBlank()) {
            stringResource(R.string.top_picks_because_you_listen, pick.reasonArtist)
        } else {
            stringResource(R.string.top_picks_recommended_for_you)
        }
        TopPickKind.PERSONAL_MIX,
        TopPickKind.PERSONAL_STATION,
        TopPickKind.NEW_RELEASE_MIX,
        TopPickKind.DISCOVERY_STATION -> stringResource(R.string.top_picks_made_for_you)
        TopPickKind.MOOD -> stringResource(R.string.top_picks_mood_for_you)
        TopPickKind.ARTIST_AND_SIMILAR -> stringResource(R.string.top_picks_featuring, pick.artistName.orEmpty())
        TopPickKind.FEATURED_ARTIST -> if (!pick.reasonArtist.isNullOrBlank()) {
            stringResource(R.string.top_picks_because_you_listen, pick.reasonArtist)
        } else {
            stringResource(R.string.top_picks_featuring, pick.artistName.orEmpty())
        }
    }
    val title = when (pick.kind) {
        TopPickKind.LATEST_RELEASE,
        TopPickKind.RECOMMENDED_ALBUM,
        TopPickKind.PERSONAL_MIX -> pick.title
        TopPickKind.PERSONAL_STATION -> if (firstName != null) {
            stringResource(R.string.top_picks_personal_station, firstName)
        } else {
            stringResource(R.string.top_picks_your_station)
        }
        TopPickKind.MOOD -> pick.mood?.let { stringResource(it.titleRes()) }.orEmpty()
        TopPickKind.ARTIST_AND_SIMILAR -> stringResource(R.string.top_picks_artist_and_similar, pick.artistName.orEmpty())
        TopPickKind.FEATURED_ARTIST -> pick.artistName ?: pick.title
        TopPickKind.NEW_RELEASE_MIX -> pick.title.ifBlank { stringResource(R.string.top_picks_new_release_mix) }
        TopPickKind.DISCOVERY_STATION -> stringResource(R.string.top_picks_discovery_station)
    }
    val subtitle = when (pick.kind) {
        TopPickKind.LATEST_RELEASE -> pick.subtitle
        TopPickKind.RECOMMENDED_ALBUM -> pick.subtitle.ifBlank {
            pick.artistName ?: stringResource(R.string.top_picks_from_your_taste)
        }
        TopPickKind.PERSONAL_MIX -> pick.subtitle.ifBlank {
            stringResource(R.string.top_picks_personal_mix_fallback_line)
        }
        TopPickKind.PERSONAL_STATION -> if (pick.relatedArtistNames.isNotEmpty()) {
            stringResource(R.string.top_picks_with_artists_more, pick.relatedArtistNames.take(3).joinToString(", "))
        } else {
            stringResource(R.string.top_picks_personal_station_line)
        }
        TopPickKind.MOOD -> pick.mood?.let { stringResource(it.lineRes()) }.orEmpty()
        TopPickKind.ARTIST_AND_SIMILAR -> if (pick.relatedArtistNames.isNotEmpty()) {
            stringResource(R.string.top_picks_with_artists_more, pick.relatedArtistNames.take(2).joinToString(", "))
        } else {
            stringResource(R.string.top_picks_artist_and_similar_line, pick.artistName.orEmpty())
        }
        TopPickKind.FEATURED_ARTIST -> stringResource(R.string.top_picks_featured_artist_line, pick.artistName ?: pick.title)
        TopPickKind.NEW_RELEASE_MIX -> pick.subtitle.ifBlank {
            stringResource(R.string.top_picks_personal_mix_fallback_line)
        }
        TopPickKind.DISCOVERY_STATION -> stringResource(R.string.top_picks_discovery_station_line)
    }
    return TopPickCopy(eyebrow, title, subtitle)
}

@Composable
private fun BoxScope.TopPickArtworkBackground(
    pick: TopPick,
    collagePalette: CollagePalette,
    textOverArtwork: Boolean = false,
) {
    when (pick.kind) {
        TopPickKind.LATEST_RELEASE,
        TopPickKind.RECOMMENDED_ALBUM,
        TopPickKind.NEW_RELEASE_MIX -> {
            ReleaseCardArtwork(
                imageUrl = pick.images.firstOrNull(),
                textOverArtwork = textOverArtwork,
                modifier = Modifier.fillMaxSize(),
            )
        }
        TopPickKind.PERSONAL_MIX -> {
            val cover = pick.images.firstOrNull()
            if (!cover.isNullOrBlank()) {
                ReleaseCardArtwork(
                    imageUrl = cover,
                    textOverArtwork = textOverArtwork,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                PersonalStationArt(modifier = Modifier.fillMaxSize())
            }
        }
        TopPickKind.PERSONAL_STATION -> {
            PersonalStationArt(modifier = Modifier.fillMaxSize())
        }
        TopPickKind.DISCOVERY_STATION -> {
            DiscoveryStationArt(modifier = Modifier.fillMaxSize())
        }
        TopPickKind.MOOD -> {
            val mood = pick.mood ?: TopPickMood.FEEL_GOOD
            MoodArt(
                mood = mood,
                style = mood.style(),
                modifier = Modifier.fillMaxSize(),
            )
        }
        TopPickKind.ARTIST_AND_SIMILAR -> {
            ArtistCollageArt(
                pick = pick,
                palette = collagePalette,
                modifier = Modifier.fillMaxSize(),
            )
        }
        TopPickKind.FEATURED_ARTIST -> {
            FeaturedArtistArtwork(
                imageUrl = pick.images.firstOrNull(),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun TopPickSquareCard(
    pick: TopPick,
    userName: String?,
    isBusy: Boolean,
    onClick: (displayTitle: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val copy = resolveTopPickCopy(pick, userName)
    val collagePalette = remember(pick.artistName) { collagePalette(pick.artistName.orEmpty()) }

    Column(
        modifier = modifier
            .width(164.dp)
            .clip(TopPickSquareCardShape)
            .clickable(enabled = !isBusy) { onClick(copy.title) },
    ) {
        Box(
            modifier = Modifier
                .size(164.dp)
                .containerTransformSource(key = pick.transitionKey, cornerRadius = 18.dp)
                .clip(TopPickSquareCardShape)
                .border(0.8.dp, Color.White.copy(alpha = 0.14f), TopPickSquareCardShape),
        ) {
            TopPickArtworkBackground(pick = pick, collagePalette = collagePalette)
            if (isBusy) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.36f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = copy.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (copy.eyebrow.isNotBlank()) {
            Text(
                text = copy.eyebrow,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TopPickCompactRow(
    pick: TopPick,
    userName: String?,
    isBusy: Boolean,
    onClick: (displayTitle: String) -> Unit,
) {
    val copy = resolveTopPickCopy(pick, userName)
    val collagePalette = remember(pick.artistName) { collagePalette(pick.artistName.orEmpty()) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TopPickSquareCardShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(enabled = !isBusy) { onClick(copy.title) }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .containerTransformSource(key = pick.transitionKey, cornerRadius = 12.dp)
                .clip(TopPickCompactThumbShape),
        ) {
            TopPickArtworkBackground(pick = pick, collagePalette = collagePalette)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (copy.eyebrow.isNotBlank()) {
                Text(
                    text = copy.eyebrow,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = copy.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (copy.subtitle.isNotBlank()) {
                Text(
                    text = copy.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (isBusy) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        } else {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TopPickCard(
    pick: TopPick,
    userName: String?,
    isBusy: Boolean,
    onClick: (displayTitle: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val copy = resolveTopPickCopy(pick, userName)
    val eyebrow = copy.eyebrow
    val title = copy.title
    val subtitle = copy.subtitle
    val moodStyle = pick.mood?.style()
    val collagePalette = remember(pick.artistName) {
        collagePalette(pick.artistName.orEmpty())
    }

    val eyebrowColor = when (pick.kind) {
        TopPickKind.MOOD -> moodStyle?.eyebrow ?: Color.White.copy(alpha = 0.78f)
        TopPickKind.ARTIST_AND_SIMILAR -> collagePalette.eyebrow
        else -> Color.White.copy(alpha = 0.76f)
    }

    val showWatermark = when (pick.kind) {
        TopPickKind.PERSONAL_STATION,
        TopPickKind.DISCOVERY_STATION,
        TopPickKind.MOOD,
        TopPickKind.ARTIST_AND_SIMILAR -> true
        TopPickKind.PERSONAL_MIX -> pick.images.isEmpty()
        else -> false
    }

    Box(
        modifier = modifier
            .width(TopPickCardWidth)
            .aspectRatio(3f / 4f)
            .containerTransformSource(key = pick.transitionKey, cornerRadius = 16.dp)
            .clip(TopPickCardShape)
            .border(
                width = 0.8.dp,
                color = Color.White.copy(alpha = 0.14f),
                shape = TopPickCardShape,
            )
            .clickable(enabled = !isBusy) { onClick(title) },
    ) {
        TopPickArtworkBackground(pick = pick, collagePalette = collagePalette, textOverArtwork = true)

        if (showWatermark) {
            Image(
                painter = rememberMonoLogoWatermarkPainter(),
                contentDescription = null,
                colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.85f)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 12.dp)
                    .size(18.dp),
            )
        }

        // Pie editorial inferior (exactamente como la captura de BitChord)
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (eyebrow.isNotBlank()) {
                Text(
                    text = eyebrow,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                    ),
                    color = eyebrowColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    lineHeight = 23.sp,
                    letterSpacing = (-0.3).sp,
                ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                    ),
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (isBusy) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.36f)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
    }
}

// ---- Release / New Release Mix (portada cuadrada arriba + desenfoque abajo) ----

@Composable
private fun BoxScope.ReleaseCardArtwork(
    imageUrl: String?,
    textOverArtwork: Boolean,
    modifier: Modifier = Modifier,
) {
    val sizedUrl = remember(imageUrl) { imageUrl.croppedAt(540, 540) }
    val coverRequest = rememberStableCoverRequest(
        model = sizedUrl,
        targetSizePx = 512,
    )
    val cover: @Composable (Modifier) -> Unit = { coverModifier ->
        AsyncImage(
            model = coverRequest,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onSuccess = { state ->
                recordCoverModelCacheKey(sizedUrl, state.result.memoryCacheKey)
            },
            modifier = coverModifier,
        )
    }

    Box(modifier = modifier.background(Color(0xFF151419))) {
        if (!textOverArtwork) {
            cover(Modifier.fillMaxSize())
            return@Box
        }
        // Pre-difumina un backdrop de 72x72px UNA vez en hilo IO de Coil (idéntico visualmente a
        // Modifier.blur(26.dp) pero sin RenderEffect GPU en cada fotograma de scroll y compatible API 29+).
        AsyncImage(
            model = rememberBackdropRequest(sizedUrl),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1.25f
                    scaleY = 1.25f
                },
        )
        // La portada 1:1 se disuelve en su propio fondo difuminado. La capa offscreen se conserva entre
        // fotogramas mientras su contenido no cambia, así que el scroll no la vuelve a pintar.
        cover(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .align(Alignment.TopCenter)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(brush = ReleaseCoverFadeMask, blendMode = BlendMode.DstIn)
                },
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ReleaseScrimBrush),
        )
    }
}

@Composable
private fun FeaturedArtistArtwork(
    imageUrl: String?,
    modifier: Modifier = Modifier,
) {
    val portraitUrl = remember(imageUrl) { imageUrl.croppedAt(540, 720) }
    val request = rememberStableCoverRequest(
        model = portraitUrl,
        targetSizePx = 640,
    )
    Box(modifier = modifier.background(Color(0xFF1A1822))) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onSuccess = { state ->
                recordCoverModelCacheKey(portraitUrl, state.result.memoryCacheKey)
            },
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(FeaturedArtistScrimBrush),
        )
    }
}

// ---- Animación base compartida (pausada cuando el Home no está visible) ----

@Composable
private fun loopPhase(durationMs: Int): State<Float> {
    val hostVisible = LocalTopPicksVisible.current &&
        LocalDetailHeaderHostActive.current &&
        !LocalBackStackCoordinator.current.isOverlayActive
    if (!hostVisible) {
        return remember { mutableFloatStateOf(0f) }
    }
    val clock = rememberAmbientClock()
    return remember(clock, durationMs) { derivedStateOf { ambientPhase(clock.longValue, durationMs) } }
}

private const val TAU = (2.0 * PI).toFloat()

private fun wave(phase: Float, offset: Float): Float = sin(TAU * (phase + offset))

// ---- Personal Station (chevrones plegados animados) ----

private val PersonalStripBrushes = listOf(
    Brush.horizontalGradient(listOf(Color(0xFFFA4654), Color(0xFFC91E46))),
    Brush.horizontalGradient(listOf(Color(0xFFFF7A26), Color(0xFFE64729))),
    Brush.horizontalGradient(listOf(Color(0xFFFFC131), Color(0xFFD92B68))),
    Brush.horizontalGradient(listOf(Color(0xFFEB3F79), Color(0xFF8B1F54))),
)

@Composable
private fun PersonalStationArt(modifier: Modifier = Modifier) {
    val phaseState = loopPhase(9_000)
    val path = remember { Path() }
    Spacer(
        modifier = modifier.drawWithCache {
            val bgBrush = Brush.linearGradient(
                colors = PersonalBgColors,
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
            onDrawBehind {
                val phase = phaseState.value
                val w = size.width
                val h = size.height
                drawRect(bgBrush)
                for (i in 0 until PersonalStripBrushes.size) {
                    val drift = 0.045f * wave(phase, i * 0.22f)
                    val yTop = h * (0.12f + i * 0.22f + drift)
                    val yMid = yTop + h * 0.14f
                    path.reset()
                    path.moveTo(0f, yTop)
                    path.lineTo(w * 0.54f, yMid)
                    path.lineTo(w, yTop - h * 0.04f)
                    path.lineTo(w, yTop + h * 0.16f)
                    path.lineTo(w * 0.54f, yMid + h * 0.18f)
                    path.lineTo(0f, yTop + h * 0.18f)
                    path.close()
                    drawPath(
                        path = path,
                        brush = PersonalStripBrushes[i],
                        alpha = 0.62f,
                    )
                }
                drawRect(PersonalBottomScrimBrush)
            }
        }
    )
}

// ---- Discovery Station (abanico prismático animado de BitChord) ----

private val DiscoveryEdges = floatArrayOf(0f, 0.22f, 0.44f, 0.68f, 0.88f, 1f)
private val DiscoveryTopFlatColors = listOf(
    Color(0xFF42C7D8), Color(0xFF4F9BE8), Color(0xFF7B6EF2), Color(0xFF63D0B8), Color(0xFF3E8BD4),
)
private val DiscoveryBottomFlatColors = listOf(
    Color(0xFF2E6EC2), Color(0xFF6249D2), Color(0xFF3594C8), Color(0xFF7348C9), Color(0xFF287FA8),
)
private val DiscoveryInnerArrow = Color(0xFF3C1981).copy(alpha = 0.35f)

@Composable
private fun DiscoveryStationArt(modifier: Modifier = Modifier) {
    val phaseState = loopPhase(8_000)
    val path = remember { Path() }
    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val bgBrush = Brush.linearGradient(
                colors = DiscoveryBgColors,
                start = Offset.Zero,
                end = Offset(w, h),
            )
            // Un solo shader de brillo estático sobre todo el abanico (cero allocations por frame).
            val sheenBrush = Brush.horizontalGradient(
                0f to Color.White.copy(alpha = 0.12f),
                0.55f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.14f),
            )
            val mainArrowPath = Path().apply {
                moveTo(0f, 0f)
                lineTo(w, h / 2f)
                lineTo(0f, h)
                close()
            }
            val apex = Offset(w, h / 2f)
            onDrawBehind {
                val phase = phaseState.value
                drawRect(bgBrush)
                fun fan(edgeY: Float, colors: List<Color>, offset: Float) {
                    var previous = DiscoveryEdges[0]
                    for (i in 1..DiscoveryEdges.lastIndex) {
                        val rest = DiscoveryEdges[i]
                        val edge = if (i == DiscoveryEdges.lastIndex) rest else rest + 0.06f * wave(phase, offset + i * 0.11f)
                        path.reset()
                        path.moveTo(apex.x, apex.y)
                        path.lineTo(w * previous, edgeY)
                        path.lineTo(w * edge, edgeY)
                        path.close()
                        drawPath(path, colors[(i - 1) % colors.size])
                        previous = edge
                    }
                }
                fan(0f, DiscoveryTopFlatColors, 0f)
                fan(h, DiscoveryBottomFlatColors, 0.5f)
                drawRect(sheenBrush)

                drawPath(mainArrowPath, DiscoveryArrowBrush)
                val inner = 0.08f + 0.04f * wave(phase, 0.25f)
                path.reset()
                path.moveTo(0f, h * inner)
                path.lineTo(w * (0.9f - inner), h / 2f)
                path.lineTo(0f, h * (1f - inner))
                path.close()
                drawPath(path, DiscoveryInnerArrow)
            }
        }
    )
}

// ---- Mood for You (28 emblemas vectoriales animados de BitChord) ----

private class MoodStyle(
    val background: Color,
    val stroke: Color,
    val periodMs: Int,
    val eyebrow: Color = lerp(stroke, Color.White, 0.35f),
)

private fun TopPickMood.style(): MoodStyle = when (this) {
    TopPickMood.ENERGY -> MoodStyle(Color(0xFF1EBD38), Color(0xFFE2F6A2), 3_000, Color(0xFFE8FF9C))
    TopPickMood.RELAX -> MoodStyle(Color(0xFF31AFF3), Color(0xFFB4E9FF), 5_600, Color(0xFFD6F3FF))
    TopPickMood.FEELING_BLUE -> MoodStyle(Color(0xFF253AB2), Color(0xFF6CC4FF), 3_700, Color(0xFFA9DBFF))
    TopPickMood.FEEL_GOOD -> MoodStyle(Color(0xFFF2A900), Color(0xFFFFE8A0), 4_000, Color(0xFFFFF27A))
    TopPickMood.FOCUS -> MoodStyle(Color(0xFFF28400), Color(0xFFFFD6A4), 3_600, Color(0xFFFFE2B8))
    TopPickMood.HEARTBREAK -> MoodStyle(Color(0xFFEA3520), Color(0xFFFFA690), 2_700, Color(0xFFFFC9BC))
    TopPickMood.LOVE -> MoodStyle(Color(0xFFF34CA0), Color(0xFFFFB8DC), 1_700, Color(0xFFFFD0EA))
    TopPickMood.AFTER_HOURS -> MoodStyle(Color(0xFF3A1F78), Color(0xFFC9B6FF), 4_500)
    TopPickMood.ALONE_TIME -> MoodStyle(Color(0xFF2C6E8C), Color(0xFFA9E2F5), 4_000)
    TopPickMood.CHILL -> MoodStyle(Color(0xFF138A86), Color(0xFFA6F0E6), 5_000)
    TopPickMood.COMMUTING -> MoodStyle(Color(0xFF17855F), Color(0xFFA8EFD0), 2_400)
    TopPickMood.EATING_COOKING -> MoodStyle(Color(0xFFD9621A), Color(0xFFFFD3A8), 3_200)
    TopPickMood.EVENING -> MoodStyle(Color(0xFF2A3A8C), Color(0xFFB8C6FF), 6_000)
    TopPickMood.FITNESS -> MoodStyle(Color(0xFF8DB014), Color(0xFFEFFFA8), 2_000)
    TopPickMood.GAMING -> MoodStyle(Color(0xFF239A2A), Color(0xFFB8FFB0), 6_000)
    TopPickMood.HOME -> MoodStyle(Color(0xFF0E8A6C), Color(0xFFA8F2DB), 4_000)
    TopPickMood.MORNING -> MoodStyle(Color(0xFFF08C1A), Color(0xFFFFE2A6), 5_000)
    TopPickMood.MOTIVATION -> MoodStyle(Color(0xFFC01E4A), Color(0xFFFFB3C6), 1_800)
    TopPickMood.OUTDOORS -> MoodStyle(Color(0xFF4C8A1E), Color(0xFFD4F5A8), 6_000)
    TopPickMood.PARTY -> MoodStyle(Color(0xFFC2287A), Color(0xFFFFC0E0), 3_000)
    TopPickMood.SLEEP -> MoodStyle(Color(0xFF26266E), Color(0xFFC2C6FF), 4_500)
    TopPickMood.SOCIAL -> MoodStyle(Color(0xFFE0507A), Color(0xFFFFD0DE), 3_000)
    TopPickMood.SPORTS -> MoodStyle(Color(0xFF1C6CD0), Color(0xFFB8D8FF), 3_000)
    TopPickMood.SUMMERTIME -> MoodStyle(Color(0xFFFF8C00), Color(0xFFFFE6A8), 8_000)
    TopPickMood.HOLIDAY -> MoodStyle(Color(0xFFC62828), Color(0xFFFFC8C8), 8_000)
    TopPickMood.WEEKEND -> MoodStyle(Color(0xFF7A3CC2), Color(0xFFE2CCFF), 2_400)
    TopPickMood.WELLBEING -> MoodStyle(Color(0xFF36A98A), Color(0xFFC6F7E6), 5_000)
    TopPickMood.WORK -> MoodStyle(Color(0xFF3E63C9), Color(0xFFC4D2FF), 2_000)
}

internal fun TopPickMood.titleRes(): Int = when (this) {
    TopPickMood.ENERGY -> R.string.mood_energy
    TopPickMood.RELAX -> R.string.mood_relax
    TopPickMood.FEELING_BLUE -> R.string.mood_feeling_blue
    TopPickMood.FEEL_GOOD -> R.string.mood_feel_good
    TopPickMood.FOCUS -> R.string.mood_focus
    TopPickMood.HEARTBREAK -> R.string.mood_heartbreak
    TopPickMood.LOVE -> R.string.mood_love
    TopPickMood.AFTER_HOURS -> R.string.mood_after_hours
    TopPickMood.ALONE_TIME -> R.string.mood_alone_time
    TopPickMood.CHILL -> R.string.mood_chill
    TopPickMood.COMMUTING -> R.string.mood_commuting
    TopPickMood.EATING_COOKING -> R.string.mood_eating_cooking
    TopPickMood.EVENING -> R.string.mood_evening
    TopPickMood.FITNESS -> R.string.mood_fitness
    TopPickMood.GAMING -> R.string.mood_gaming
    TopPickMood.HOME -> R.string.mood_home
    TopPickMood.MORNING -> R.string.mood_morning
    TopPickMood.MOTIVATION -> R.string.mood_motivation
    TopPickMood.OUTDOORS -> R.string.mood_outdoors
    TopPickMood.PARTY -> R.string.mood_party
    TopPickMood.SLEEP -> R.string.mood_sleep
    TopPickMood.SOCIAL -> R.string.mood_social
    TopPickMood.SPORTS -> R.string.mood_sports
    TopPickMood.SUMMERTIME -> R.string.mood_summertime
    TopPickMood.HOLIDAY -> R.string.mood_holiday
    TopPickMood.WEEKEND -> R.string.mood_weekend
    TopPickMood.WELLBEING -> R.string.mood_wellbeing
    TopPickMood.WORK -> R.string.mood_work
}

private fun TopPickMood.lineRes(): Int = when (this) {
    TopPickMood.ENERGY -> R.string.mood_energy_line
    TopPickMood.RELAX -> R.string.mood_relax_line
    TopPickMood.FEELING_BLUE -> R.string.mood_feeling_blue_line
    TopPickMood.FEEL_GOOD -> R.string.mood_feel_good_line
    TopPickMood.FOCUS -> R.string.mood_focus_line
    TopPickMood.HEARTBREAK -> R.string.mood_heartbreak_line
    TopPickMood.LOVE -> R.string.mood_love_line
    TopPickMood.AFTER_HOURS -> R.string.mood_after_hours_line
    TopPickMood.ALONE_TIME -> R.string.mood_alone_time_line
    TopPickMood.CHILL -> R.string.mood_chill_line
    TopPickMood.COMMUTING -> R.string.mood_commuting_line
    TopPickMood.EATING_COOKING -> R.string.mood_eating_cooking_line
    TopPickMood.EVENING -> R.string.mood_evening_line
    TopPickMood.FITNESS -> R.string.mood_fitness_line
    TopPickMood.GAMING -> R.string.mood_gaming_line
    TopPickMood.HOME -> R.string.mood_home_line
    TopPickMood.MORNING -> R.string.mood_morning_line
    TopPickMood.MOTIVATION -> R.string.mood_motivation_line
    TopPickMood.OUTDOORS -> R.string.mood_outdoors_line
    TopPickMood.PARTY -> R.string.mood_party_line
    TopPickMood.SLEEP -> R.string.mood_sleep_line
    TopPickMood.SOCIAL -> R.string.mood_social_line
    TopPickMood.SPORTS -> R.string.mood_sports_line
    TopPickMood.SUMMERTIME -> R.string.mood_summertime_line
    TopPickMood.HOLIDAY -> R.string.mood_holiday_line
    TopPickMood.WEEKEND -> R.string.mood_weekend_line
    TopPickMood.WELLBEING -> R.string.mood_wellbeing_line
    TopPickMood.WORK -> R.string.mood_work_line
}

private class Frame(val left: Float, val top: Float, val side: Float) {
    fun x(f: Float) = left + side * f
    fun y(f: Float) = top + side * f
    fun at(x: Float, y: Float) = Offset(x(x), y(y))
    val center get() = Offset(x(0.5f), y(0.5f))
}

private class EmblemCache {
    private var builtFor = Size.Unspecified
    private val outline = Path()
    val scratch = Path()
    val segment = Path()
    val measure = PathMeasure()
    val dashIntervals = FloatArray(2)
    var length = 0f
        private set
    private var strokeWidth = -1f
    private var strokeStyle = Stroke()
    private var cachedDashStep = -1
    private var cachedDashWidth = -1f
    private var cachedDashStroke = Stroke()

    fun outline(size: Size, measured: Boolean = false, build: (Path) -> Unit): Path {
        if (size != builtFor) {
            outline.reset()
            build(outline)
            if (measured) {
                measure.setPath(outline, false)
                length = measure.length
            }
            builtFor = size
        }
        return outline
    }

    fun stroke(width: Float): Stroke {
        if (width != strokeWidth) {
            strokeWidth = width
            strokeStyle = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
        }
        return strokeStyle
    }

    fun dashedStroke(width: Float, dash: Float, gap: Float, phase: Float): Stroke {
        val step = (phase * 60f).toInt()
        if (step != cachedDashStep || width != cachedDashWidth) {
            cachedDashStep = step
            cachedDashWidth = width
            dashIntervals[0] = dash
            dashIntervals[1] = gap
            cachedDashStroke = Stroke(
                width = width,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = PathEffect.dashPathEffect(dashIntervals, -(step / 60f) * (dash + gap) * 2f),
            )
        }
        return cachedDashStroke
    }
}

private val RELAX_STONES = listOf(
    Triple(0.17f, 0.44f, 0.18f),
    Triple(0.38f, 0.68f, 0.28f),
    Triple(0.66f, 0.84f, 0.36f),
)
private val AFTER_HOURS_SPARKLES = listOf(
    Triple(0.80f, 0.22f, 0.07f),
    Triple(0.86f, 0.58f, 0.05f),
    Triple(0.68f, 0.82f, 0.04f),
)
private val CHILL_WAVE_ROWS = floatArrayOf(0.32f, 0.5f, 0.68f)
private val STEAM_COLUMNS = floatArrayOf(0.36f, 0.5f, 0.64f)
private val GAMING_SIZES = floatArrayOf(0.9f, 0.62f, 0.34f)
private val PARTY_STARS = listOf(
    Triple(0.24f, 0.24f, 0.14f), Triple(0.72f, 0.18f, 0.11f), Triple(0.52f, 0.5f, 0.17f),
    Triple(0.2f, 0.72f, 0.1f), Triple(0.8f, 0.66f, 0.13f), Triple(0.56f, 0.88f, 0.08f),
)
private val HOLIDAY_BRANCH_D = floatArrayOf(0.22f, 0.34f)
private val HOLIDAY_TURNS = floatArrayOf(-0.785f, 0.785f)
private val WEEKEND_RADII = floatArrayOf(0.36f, 0.27f)
private val WELLBEING_ANGLES = floatArrayOf(-62f, -31f, 0f, 31f, 62f)
private val BOLT_POINTS = listOf(
    0.486f to 0.123f, 0.886f to 0.123f, 0.532f to 0.509f, 0.877f to 0.509f,
    0.114f to 0.895f, 0.409f to 0.614f, 0.105f to 0.614f,
)
private val COLLAGE_SLOTS_1 = listOf(Triple(0.5f, 0.34f, 0.66f))
private val COLLAGE_SLOTS_2 = listOf(Triple(0.40f, 0.28f, 0.60f), Triple(0.72f, 0.52f, 0.36f))
private val COLLAGE_SLOTS_3 = listOf(
    // Todo por encima del 61 % del alto: ahí empieza el texto con título de dos líneas.
    Triple(0.37f, 0.225f, 0.56f),
    Triple(0.76f, 0.48f, 0.333f),
    Triple(0.40f, 0.52f, 0.24f),
)

@Composable
private fun MoodArt(
    mood: TopPickMood,
    style: MoodStyle,
    modifier: Modifier,
) {
    val loop = loopPhase(style.periodMs)
    val cache = remember(mood) { EmblemCache() }
    Canvas(modifier) {
        drawRect(style.background)
        val w = size.width
        val h = size.height
        val side = minOf(w * 0.84f, h * 0.62f)
        val f = Frame(left = (w - side) / 2f, top = h * 0.37f - side / 2f, side = side)
        val stroke = cache.stroke(2.5.dp.toPx())
        drawEmblem(mood, f, loop.value, style.stroke, stroke, cache)
    }
}

private fun DrawScope.drawEmblem(
    mood: TopPickMood,
    f: Frame,
    phase: Float,
    color: Color,
    stroke: Stroke,
    cache: EmblemCache,
) {
    val side = f.side
    val path = cache.scratch
    val segment = cache.segment
    when (mood) {
        TopPickMood.ENERGY -> {
            val boltPath = cache.outline(size) { bolt(it, f) }
            val t = (phase - 0.28f) / 0.26f
            val flash = if (t in 0f..1f) sin(PI.toFloat() * t) else 0f
            if (flash > 0f) {
                translate(left = side * 0.07f * flash) { drawPath(boltPath, color.copy(alpha = 0.55f * flash), style = stroke) }
                translate(left = -side * 0.05f * flash) { drawPath(boltPath, color.copy(alpha = 0.35f * flash), style = stroke) }
            }
            drawPath(boltPath, color, style = stroke)
        }
        TopPickMood.RELAX -> {
            RELAX_STONES.forEachIndexed { index, (cy, width, height) ->
                val sway = wave(phase, index * 0.22f)
                val center = Offset(f.x(0.5f + 0.015f * sway), f.y(cy))
                rotate(degrees = 4f * sway, pivot = center) {
                    drawOval(
                        color = color,
                        topLeft = Offset(center.x - side * width / 2f, center.y - side * height / 2f),
                        size = Size(side * width, side * height),
                        style = stroke,
                    )
                }
            }
        }
        TopPickMood.FEELING_BLUE -> {
            cache.outline(size, measured = true) { spiral(it, f) }
            val length = cache.length
            val from: Float
            val to: Float
            when {
                phase < 0.35f -> { from = 0f; to = length }
                phase < 0.8f -> { from = length * easeInOut((phase - 0.35f) / 0.45f); to = length }
                else -> { from = 0f; to = length * easeInOut((phase - 0.8f) / 0.2f) }
            }
            segment.reset()
            if (to > from) cache.measure.getSegment(from, to, segment, true)
            drawPath(segment, color, style = stroke)
        }
        TopPickMood.FEEL_GOOD -> {
            val starPath = cache.outline(size) { star(it, f) }
            val pulse = 0.9f + 0.1f * (0.5f + 0.5f * cos(TAU * phase))
            withTransform({
                rotate(8f * wave(phase, 0f), f.center)
                scale(pulse, pulse, f.center)
            }) { drawPath(starPath, color, style = stroke) }
        }
        TopPickMood.FOCUS -> {
            for (i in 0 until 4) {
                val share = (i + 1 - phase) / 4
                drawCircle(color.copy(alpha = edgeFade(share)), radius = side * 0.5f * share, center = f.center, style = stroke)
            }
        }
        TopPickMood.HEARTBREAK -> {
            val heartPath = cache.outline(size) { heart(it, f) }
            drawPath(
                heartPath,
                color,
                style = cache.dashedStroke(stroke.width, side * 0.075f, side * 0.055f, phase),
            )
        }
        TopPickMood.LOVE -> {
            val heartPath = cache.outline(size) { heart(it, f) }
            fun bump(at: Float): Float {
                val d = (phase - at) / 0.06f
                return exp(-d * d)
            }
            val beat = 1f + 0.07f * (bump(0.15f) + 0.7f * bump(0.38f))
            scale(beat, beat, f.center) { drawPath(heartPath, color, style = stroke) }
        }
        TopPickMood.AFTER_HOURS -> {
            drawPath(cache.outline(size) { crescent(it, f, 0.42f, 0.52f, 0.34f) }, color, style = stroke)
            AFTER_HOURS_SPARKLES.forEachIndexed { index, (x, y, r) ->
                val twinkle = 0.25f + 0.75f * (0.5f + 0.5f * wave(phase, index / 3f))
                sparkle(path, f.at(x, y), side * r)
                drawPath(path, color.copy(alpha = twinkle), style = stroke)
            }
        }
        TopPickMood.ALONE_TIME -> {
            val center = f.at(0.5f, 0.55f)
            for (i in 0 until 4) {
                val share = (i + phase) / 4
                val rx = side * 0.5f * share
                drawOval(
                    color.copy(alpha = edgeFade(share)),
                    topLeft = Offset(center.x - rx, center.y - rx * 0.42f),
                    size = Size(rx * 2f, rx * 0.84f),
                    style = stroke,
                )
            }
        }
        TopPickMood.CHILL -> {
            clipRect(f.left, f.top, f.x(1f), f.y(1f)) {
                for (row in CHILL_WAVE_ROWS.indices) {
                    val y = CHILL_WAVE_ROWS[row]
                    path.reset()
                    for (k in 0..40) {
                        val u = k / 40f
                        val py = y + 0.05f * sin(TAU * (u / 0.33f - phase - row * 0.15f))
                        if (k == 0) path.moveTo(f.x(u), f.y(py)) else path.lineTo(f.x(u), f.y(py))
                    }
                    drawPath(path, color, style = stroke)
                }
            }
        }
        TopPickMood.COMMUTING -> {
            drawLine(color, f.at(0.06f, 0.95f), f.at(0.44f, 0.14f), stroke.width, StrokeCap.Round)
            drawLine(color, f.at(0.94f, 0.95f), f.at(0.56f, 0.14f), stroke.width, StrokeCap.Round)
            drawLine(color, f.at(0.15f, 0.14f), f.at(0.85f, 0.14f), stroke.width, StrokeCap.Round)
            for (k in 0 until 5) {
                val u = (k / 5f + phase) % 1f
                val y0 = 0.18f + 0.77f * u * u
                val y1 = (y0 + 0.02f + 0.08f * u).coerceAtMost(0.95f)
                drawLine(color.copy(alpha = edgeFade(u)), f.at(0.5f, y0), f.at(0.5f, y1), stroke.width, StrokeCap.Round)
            }
        }
        TopPickMood.EATING_COOKING -> {
            path.reset()
            path.arcTo(Rect(f.x(0.12f), f.y(0.25f), f.x(0.88f), f.y(0.95f)), 0f, 180f, true)
            drawPath(path, color, style = stroke)
            drawLine(color, f.at(0.05f, 0.6f), f.at(0.95f, 0.6f), stroke.width, StrokeCap.Round)
            for (index in STEAM_COLUMNS.indices) {
                val x = STEAM_COLUMNS[index]
                val rise = (phase + index / 3f) % 1f
                path.reset()
                for (k in 0..16) {
                    val u = k / 16f
                    val px = x + 0.035f * sin(TAU * (u * 1.2f + rise))
                    val py = 0.5f - 0.3f * u - 0.1f * rise
                    if (k == 0) path.moveTo(f.x(px), f.y(py)) else path.lineTo(f.x(px), f.y(py))
                }
                drawPath(path, color.copy(alpha = sin(PI.toFloat() * rise)), style = stroke)
            }
        }
        TopPickMood.EVENING -> {
            val horizon = 0.62f
            val sink = 0.1f * (0.5f - 0.5f * cos(TAU * phase))
            clipRect(f.left - side, f.top - side, f.x(2f), f.y(horizon)) {
                drawCircle(color, radius = side * 0.26f, center = f.at(0.5f, horizon - 0.02f + sink), style = stroke)
            }
            drawLine(color, f.at(0.04f, horizon), f.at(0.96f, horizon), stroke.width, StrokeCap.Round)
            drawLine(color, f.at(0.2f, horizon + 0.11f), f.at(0.8f, horizon + 0.11f), stroke.width, StrokeCap.Round)
            drawLine(color, f.at(0.36f, horizon + 0.22f), f.at(0.64f, horizon + 0.22f), stroke.width, StrokeCap.Round)
        }
        TopPickMood.FITNESS -> {
            val trace = cache.outline(size, measured = true) { out ->
                listOf(0f to 0.55f, 0.28f to 0.55f, 0.36f to 0.42f, 0.44f to 0.76f, 0.52f to 0.18f, 0.6f to 0.84f, 0.67f to 0.55f, 1f to 0.55f)
                    .forEachIndexed { index, (x, y) -> if (index == 0) out.moveTo(f.x(x), f.y(y)) else out.lineTo(f.x(x), f.y(y)) }
            }
            drawPath(trace, color.copy(alpha = 0.3f), style = stroke)
            val length = cache.length
            val head = phase * 1.4f * length
            segment.reset()
            cache.measure.getSegment((head - 0.45f * length).coerceAtLeast(0f), head.coerceAtMost(length), segment, true)
            drawPath(segment, color, style = stroke)
        }
        TopPickMood.GAMING -> {
            for (index in GAMING_SIZES.indices) {
                val sqSize = GAMING_SIZES[index]
                val turn = (if (index % 2 == 0) 1f else -1f) * phase * 90f
                rotate(turn, f.center) {
                    drawRect(
                        color,
                        topLeft = f.at(0.5f - sqSize / 2f, 0.5f - sqSize / 2f),
                        size = Size(side * sqSize, side * sqSize),
                        style = stroke,
                    )
                }
            }
        }
        TopPickMood.HOME -> {
            val house = cache.outline(size) { out ->
                listOf(0.5f to 0.1f, 0.94f to 0.5f, 0.82f to 0.5f, 0.82f to 0.92f, 0.18f to 0.92f, 0.18f to 0.5f, 0.06f to 0.5f)
                    .forEachIndexed { index, (x, y) -> if (index == 0) out.moveTo(f.x(x), f.y(y)) else out.lineTo(f.x(x), f.y(y)) }
                out.close()
            }
            drawPath(house, color, style = stroke)
            drawRect(color, topLeft = f.at(0.41f, 0.66f), size = Size(side * 0.18f, side * 0.26f), style = stroke)
            val glow = 0.5f + 0.5f * wave(phase, 0f)
            drawRect(color.copy(alpha = 0.15f + 0.45f * glow), topLeft = f.at(0.27f, 0.56f), size = Size(side * 0.1f, side * 0.1f))
            drawRect(color, topLeft = f.at(0.27f, 0.56f), size = Size(side * 0.1f, side * 0.1f), style = stroke)
        }
        TopPickMood.MORNING -> {
            val horizon = 0.72f
            val sun = f.at(0.5f, horizon - 0.03f - 0.05f * (0.5f + 0.5f * wave(phase, 0f)))
            clipRect(f.left - side, f.top - side, f.x(2f), f.y(horizon)) {
                drawCircle(color, radius = side * 0.2f, center = sun, style = stroke)
                for (k in 0 until 9) {
                    val angle = PI.toFloat() + (k + 0.5f) * PI.toFloat() / 9f + phase * 0.35f
                    val a = Offset(sun.x + side * 0.28f * cos(angle), sun.y + side * 0.28f * sin(angle))
                    val b = Offset(sun.x + side * 0.38f * cos(angle), sun.y + side * 0.38f * sin(angle))
                    drawLine(color, a, b, stroke.width, StrokeCap.Round)
                }
            }
            drawLine(color, f.at(0.04f, horizon), f.at(0.96f, horizon), stroke.width, StrokeCap.Round)
        }
        TopPickMood.MOTIVATION -> {
            for (k in 0 until 3) {
                val u = (k / 3f + phase) % 1f
                val y = 0.82f - 0.66f * u
                path.reset()
                path.moveTo(f.x(0.22f), f.y(y + 0.17f))
                path.lineTo(f.x(0.5f), f.y(y))
                path.lineTo(f.x(0.78f), f.y(y + 0.17f))
                drawPath(path, color.copy(alpha = sin(PI.toFloat() * u)), style = stroke)
            }
        }
        TopPickMood.OUTDOORS -> {
            val ridge = cache.outline(size) { out ->
                listOf(0.02f to 0.86f, 0.36f to 0.36f, 0.55f to 0.62f, 0.7f to 0.44f, 0.98f to 0.86f)
                    .forEachIndexed { index, (x, y) -> if (index == 0) out.moveTo(f.x(x), f.y(y)) else out.lineTo(f.x(x), f.y(y)) }
            }
            drawPath(ridge, color, style = stroke)
            drawLine(color, f.at(0.02f, 0.86f), f.at(0.98f, 0.86f), stroke.width, StrokeCap.Round)
            drawCircle(color, radius = side * 0.09f, center = f.at(0.78f + 0.02f * wave(phase, 0.25f), 0.2f + 0.02f * wave(phase, 0f)), style = stroke)
        }
        TopPickMood.PARTY -> {
            PARTY_STARS.forEachIndexed { index, (x, y, r) ->
                val pop = 0.85f + 0.15f * wave(phase, index / 6f)
                val spin = (if (index % 2 == 0) 1f else -1f) * phase * 360f
                val center = f.at(x, y)
                fivePointStar(path, center, side * r)
                withTransform({
                    rotate(spin, center)
                    scale(pop, pop, center)
                }) { drawPath(path, color, style = stroke) }
            }
        }
        TopPickMood.SLEEP -> {
            val breath = 1f + 0.04f * wave(phase, 0f)
            scale(breath, breath, f.center) {
                path.reset()
                path.arcTo(Rect(f.x(0.12f), f.y(0.2f), f.x(0.88f), f.y(0.66f)), 10f, 160f, true)
                drawPath(path, color, style = stroke)
                for (k in 0 until 5) {
                    val angle = (30f + k * 30f) * PI.toFloat() / 180f
                    val base = Offset(f.x(0.5f + 0.38f * cos(angle)), f.y(0.43f + 0.23f * sin(angle)))
                    val tip = Offset(base.x + side * 0.08f * cos(angle), base.y + side * 0.1f * sin(angle))
                    drawLine(color, base, tip, stroke.width, StrokeCap.Round)
                }
            }
        }
        TopPickMood.SOCIAL -> {
            val gap = 0.12f + 0.07f * wave(phase, 0f)
            drawCircle(color, radius = side * 0.27f, center = f.at(0.5f - gap, 0.5f), style = stroke)
            drawCircle(color, radius = side * 0.27f, center = f.at(0.5f + gap, 0.5f), style = stroke)
        }
        TopPickMood.SPORTS -> {
            val r = side * 0.44f
            drawCircle(color, radius = r, center = f.center, style = stroke)
            path.reset()
            path.addOval(Rect(f.center, r))
            clipPath(path) {
                rotate(phase * 360f, f.center) {
                    drawCircle(color, radius = r * 0.95f, center = Offset(f.center.x - r * 1.25f, f.center.y), style = stroke)
                    drawCircle(color, radius = r * 0.95f, center = Offset(f.center.x + r * 1.25f, f.center.y), style = stroke)
                }
            }
        }
        TopPickMood.SUMMERTIME -> {
            drawCircle(color, radius = side * 0.22f, center = f.center, style = stroke)
            rotate(phase * 30f, f.center) {
                for (k in 0 until 12) {
                    val angle = k * TAU / 12f
                    drawLine(
                        color,
                        Offset(f.center.x + side * 0.31f * cos(angle), f.center.y + side * 0.31f * sin(angle)),
                        Offset(f.center.x + side * 0.46f * cos(angle), f.center.y + side * 0.46f * sin(angle)),
                        stroke.width,
                        StrokeCap.Round,
                    )
                }
            }
        }
        TopPickMood.HOLIDAY -> {
            rotate(phase * 60f, f.center) {
                for (k in 0 until 6) {
                    val angle = k * TAU / 6f
                    val dir = Offset(cos(angle), sin(angle))
                    fun point(d: Float) = Offset(f.center.x + side * d * dir.x, f.center.y + side * d * dir.y)
                    drawLine(color, f.center, point(0.46f), stroke.width, StrokeCap.Round)
                    for (d in HOLIDAY_BRANCH_D) {
                        val base = point(d)
                        for (turn in HOLIDAY_TURNS) {
                            val a = angle + turn
                            drawLine(color, base, Offset(base.x + side * 0.1f * cos(a), base.y + side * 0.1f * sin(a)), stroke.width, StrokeCap.Round)
                        }
                    }
                }
            }
        }
        TopPickMood.WEEKEND -> {
            drawCircle(color, radius = side * 0.46f, center = f.center, style = stroke)
            drawCircle(color, radius = side * 0.16f, center = f.center, style = stroke)
            drawCircle(color, radius = side * 0.025f, center = f.center)
            rotate(phase * 360f, f.center) {
                for (r in WEEKEND_RADII) {
                    val box = Rect(f.center, side * r)
                    drawArc(color, 200f, 70f, false, box.topLeft, box.size, style = stroke)
                    drawArc(color, 20f, 70f, false, box.topLeft, box.size, style = stroke)
                }
            }
        }
        TopPickMood.WELLBEING -> {
            val open = 0.85f + 0.15f * wave(phase, 0f)
            val base = f.at(0.5f, 0.84f)
            for (angle in WELLBEING_ANGLES) {
                rotate(angle * open, base) {
                    path.reset()
                    path.moveTo(base.x, base.y)
                    path.quadraticTo(f.x(0.66f), f.y(0.52f), f.x(0.5f), f.y(0.14f + (1f - open) * 0.3f))
                    path.quadraticTo(f.x(0.34f), f.y(0.52f), base.x, base.y)
                    drawPath(path, color, style = stroke)
                }
            }
        }
        TopPickMood.WORK -> {
            drawRoundRect(
                color,
                topLeft = f.at(0.16f, 0.18f),
                size = Size(side * 0.68f, side * 0.48f),
                cornerRadius = CornerRadius(side * 0.03f),
                style = stroke,
            )
            drawLine(color, f.at(0.04f, 0.78f), f.at(0.96f, 0.78f), stroke.width, StrokeCap.Round)
            drawLine(color, f.at(0.16f, 0.66f), f.at(0.04f, 0.78f), stroke.width, StrokeCap.Round)
            drawLine(color, f.at(0.84f, 0.66f), f.at(0.96f, 0.78f), stroke.width, StrokeCap.Round)
            val typed = 0.28f + 0.36f * (phase * 1.25f).coerceAtMost(1f)
            drawLine(color, f.at(0.28f, 0.36f), f.at(0.64f, 0.36f), stroke.width, StrokeCap.Round)
            drawLine(color, f.at(0.28f, 0.48f), f.at(typed, 0.48f), stroke.width, StrokeCap.Round)
            if ((phase * 4f).toInt() % 2 == 0) {
                drawLine(color, f.at(typed + 0.04f, 0.43f), f.at(typed + 0.04f, 0.53f), stroke.width, StrokeCap.Round)
            }
        }
    }
}

private fun edgeFade(share: Float): Float = when {
    share > 0.85f -> (1f - share) / 0.15f
    share < 0.15f -> share / 0.15f
    else -> 1f
}.coerceIn(0f, 1f)

private fun easeInOut(t: Float): Float = 0.5f - 0.5f * cos(PI.toFloat() * t.coerceIn(0f, 1f))

private fun bolt(path: Path, f: Frame) {
    path.reset()
    BOLT_POINTS.forEachIndexed { index, (x, y) ->
        if (index == 0) path.moveTo(f.x(x), f.y(y)) else path.lineTo(f.x(x), f.y(y))
    }
    path.close()
}

private fun star(path: Path, f: Frame) {
    path.reset()
    path.moveTo(f.x(0.5f), f.y(0.06f))
    path.quadraticTo(f.x(0.56f), f.y(0.44f), f.x(0.94f), f.y(0.5f))
    path.quadraticTo(f.x(0.56f), f.y(0.56f), f.x(0.5f), f.y(0.94f))
    path.quadraticTo(f.x(0.44f), f.y(0.56f), f.x(0.06f), f.y(0.5f))
    path.quadraticTo(f.x(0.44f), f.y(0.44f), f.x(0.5f), f.y(0.06f))
    path.close()
}

private fun sparkle(path: Path, center: Offset, r: Float) {
    path.reset()
    path.moveTo(center.x, center.y - r)
    path.quadraticTo(center.x + r * 0.12f, center.y - r * 0.12f, center.x + r, center.y)
    path.quadraticTo(center.x + r * 0.12f, center.y + r * 0.12f, center.x, center.y + r)
    path.quadraticTo(center.x - r * 0.12f, center.y + r * 0.12f, center.x - r, center.y)
    path.quadraticTo(center.x - r * 0.12f, center.y - r * 0.12f, center.x, center.y - r)
    path.close()
}

private fun fivePointStar(path: Path, center: Offset, r: Float) {
    path.reset()
    for (i in 0 until 10) {
        val radius = if (i % 2 == 0) r else r * 0.45f
        val angle = i * PI.toFloat() / 5f - PI.toFloat() / 2f
        val x = center.x + radius * cos(angle)
        val y = center.y + radius * sin(angle)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
}

private fun crescent(path: Path, f: Frame, cx: Float, cy: Float, r: Float) {
    val disc = Path().apply { addOval(Rect(f.at(cx, cy), f.side * r)) }
    val bite = Path().apply { addOval(Rect(f.at(cx + r * 0.5f, cy - r * 0.3f), f.side * r * 0.88f)) }
    path.reset()
    path.op(disc, bite, PathOperation.Difference)
}

private fun heart(path: Path, f: Frame) {
    val r = 0.24f
    path.reset()
    path.moveTo(f.x(0.5f), f.y(0.92f))
    path.lineTo(f.x(0.28f - r * 0.707f), f.y(0.30f + r * 0.707f))
    path.arcTo(Rect(f.x(0.28f - r), f.y(0.30f - r), f.x(0.28f + r), f.y(0.30f + r)), 135f, 195f, false)
    path.arcTo(Rect(f.x(0.72f - r), f.y(0.30f - r), f.x(0.72f + r), f.y(0.30f + r)), 210f, 195f, false)
    path.close()
}

private fun spiral(path: Path, f: Frame) {
    val turns = 5.5f
    val steps = 320
    path.reset()
    for (k in 0..steps) {
        val t = k.toFloat() / steps
        val angle = PI.toFloat() + t * turns * TAU
        val rx = 0.38f * (1f - 0.72f * t)
        val ry = 0.075f * (1f - 0.55f * t)
        val x = f.x(0.5f + rx * cos(angle))
        val y = f.y(0.10f + 0.78f * t + ry * sin(angle))
        if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
}

// ---- Collage circular "Artista y similares" ----

private class CollagePalette(val top: Color, val bottom: Color, val eyebrow: Color)

private val CollagePalettes = listOf(
    CollagePalette(Color(0xFF8F3F00), Color(0xFFFF6A0F), Color(0xFFFFC48A)),
    CollagePalette(Color(0xFF2D8A20), Color(0xFF4FD22C), Color(0xFFCBFFA3)),
    CollagePalette(Color(0xFF173E9E), Color(0xFF2F7BFF), Color(0xFFC0D8FF)),
    CollagePalette(Color(0xFF4A1E99), Color(0xFF8A4BFF), Color(0xFFDCC8FF)),
    CollagePalette(Color(0xFF0B6E6E), Color(0xFF14B8A6), Color(0xFFB5FFF3)),
    CollagePalette(Color(0xFF8E1426), Color(0xFFF0364F), Color(0xFFFFC4CC)),
)

private fun collagePalette(name: String): CollagePalette =
    CollagePalettes[abs(name.hashCode()) % CollagePalettes.size]

@Composable
private fun ArtistCollageArt(
    pick: TopPick,
    palette: CollagePalette,
    modifier: Modifier,
) {
    val images = pick.images
    val bgBrush = remember(palette) {
        Brush.verticalGradient(listOf(palette.top, palette.bottom))
    }
    BoxWithConstraints(
        modifier.background(bgBrush),
    ) {
        val w = maxWidth
        val h = maxHeight
        val slots = when (images.size) {
            0 -> emptyList()
            1 -> COLLAGE_SLOTS_1
            2 -> COLLAGE_SLOTS_2
            else -> COLLAGE_SLOTS_3
        }
        val count = minOf(slots.size, images.size)
        for (i in 0 until count) {
            val (cx, cy, d) = slots[i]
            val url = images[i]
            val diameter = w * d
            val targetPx = if (d > 0.5f) 360 else 220
            val sized = remember(url, targetPx) { url.croppedAt(targetPx) }
            val request = rememberStableCoverRequest(
                model = sized,
                targetSizePx = targetPx,
            )
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { state ->
                    recordCoverModelCacheKey(sized, state.result.memoryCacheKey)
                },
                modifier = Modifier
                    .offset(x = w * cx - diameter / 2, y = h * cy - diameter / 2)
                    .size(diameter)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.18f)),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CollageBottomScrimBrush),
        )
    }
}

private fun String?.croppedAt(width: Int, height: Int = width): String? {
    if (this.isNullOrBlank()) return null
    if ("mzstatic.com/image/thumb/" in this) {
        val side = maxOf(width, height)
        return substringBeforeLast('/') + "/${side}x${side}cc.jpg"
    }
    return if (GOOGLE_SIZE_SUFFIX.containsMatchIn(this)) {
        replace(GOOGLE_SIZE_SUFFIX, "=w$width-h$height-p-l90-rj")
    } else {
        this
    }
}
