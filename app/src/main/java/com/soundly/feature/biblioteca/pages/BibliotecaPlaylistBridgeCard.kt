package com.soundly.feature.biblioteca.pages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundly.R
import com.soundly.data.model.Playlist
import com.soundly.ui.componentes.CloudPaletteColorCache
import com.soundly.ui.componentes.MediaTypeBadge
import com.soundly.ui.componentes.SoundlyStaggeredReveal
import com.soundly.ui.componentes.SoundlyTiltedCoverDuo
import com.soundly.ui.componentes.createHalfFadeBorderBrush
import com.soundly.ui.componentes.extractVibrantColorCached
import com.soundly.ui.componentes.listas.ItemBibliotecaPlaylistList
import com.soundly.ui.componentes.rememberSoundlyRevealTracker
import com.soundly.ui.componentes.rememberSoundlyShowcasePalette
import kotlinx.coroutines.launch

private val BridgeCardShape = RoundedCornerShape(24.dp)

/**
 * Tarjeta editorial aireada para la Biblioteca local que agrupa y separa las playlists
 * de YouTube Music y Soundly Cloud respecto a las listas locales del dispositivo.
 */
@Composable
internal fun CloudPlaylistsSeparatorCard(
    youtubePlaylists: List<Playlist>,
    soundlyCloudPlaylists: List<Playlist>,
    pinnedPlaylists: Set<String>,
    isExpanded: Boolean,
    transitionScope: String,
    onToggleExpand: () -> Unit,
    onPlaylistClick: (String) -> Unit,
    onPlaylistLongClick: (Playlist, Rect?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val allRemote = remember(youtubePlaylists, soundlyCloudPlaylists) {
        youtubePlaylists + soundlyCloudPlaylists
    }
    if (allRemote.isEmpty()) return

    val hasYoutube = youtubePlaylists.isNotEmpty()
    val hasSoundlyCloud = soundlyCloudPlaylists.isNotEmpty()

    val coverModels = remember(allRemote) {
        allRemote.mapNotNull { it.artworkUri }.distinctBy { it.toString() }.take(2)
    }
    val leadCoverKey = coverModels.firstOrNull()?.toString()
    val fallbackAccent = remember(hasYoutube, hasSoundlyCloud) {
        when {
            hasYoutube && !hasSoundlyCloud -> Color(0xFFE05A47)
            !hasYoutube && hasSoundlyCloud -> Color(0xFF5B6CFA)
            else -> Color(0xFF5B6CFA)
        }
    }
    var dynamicAccent by remember(leadCoverKey, fallbackAccent) {
        mutableStateOf(leadCoverKey?.let { CloudPaletteColorCache.get(it) } ?: fallbackAccent)
    }
    val palette = rememberSoundlyShowcasePalette(
        accentColor = dynamicAccent,
        focusFraction = if (isExpanded) 0.88f else 0.70f,
    )
    val borderBrush = remember(palette.cardBorderStart, palette.cardBorderMid) {
        createHalfFadeBorderBrush(palette.cardBorderStart, palette.cardBorderMid)
    }
    val scope = rememberCoroutineScope()

    val badgeLabel = stringResource(
        when {
            hasYoutube && hasSoundlyCloud -> R.string.biblioteca_remote_playlists_badge_both
            hasYoutube -> R.string.biblioteca_remote_playlists_badge_yt
            else -> R.string.biblioteca_remote_playlists_badge_soundly
        }
    )
    val summaryText = buildList {
        if (hasYoutube) {
            add(pluralStringResource(R.plurals.biblioteca_remote_count_youtube, youtubePlaylists.size, youtubePlaylists.size))
        }
        if (hasSoundlyCloud) {
            add(pluralStringResource(R.plurals.biblioteca_remote_count_soundly, soundlyCloudPlaylists.size, soundlyCloudPlaylists.size))
        }
    }.joinToString(" · ")

    val expandRevealTracker = rememberSoundlyRevealTracker(
        "$transitionScope|${allRemote.size}|$isExpanded"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = BridgeCardShape,
        color = palette.cardBackground,
        border = BorderStroke(1.dp, borderBrush),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val center = Offset(size.width * 0.86f, size.height * 0.24f)
                    val radius = size.width * 0.62f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.accentGlow, Color.Transparent),
                            center = center,
                            radius = radius,
                        ),
                        center = center,
                        radius = radius,
                    )
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MediaTypeBadge(
                        label = badgeLabel,
                        icon = if (hasSoundlyCloud && !hasYoutube) {
                            Icons.Rounded.AutoAwesome
                        } else {
                            Icons.Rounded.CloudQueue
                        },
                        palette = palette,
                    )

                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                            lineHeight = 20.sp,
                        ),
                        color = palette.titleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = stringResource(
                                if (isExpanded) R.string.biblioteca_remote_playlists_cta_hide
                                else R.string.biblioteca_remote_playlists_cta_show
                            ),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.subtitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = palette.subtitleColor,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                SoundlyTiltedCoverDuo(
                    backModel = coverModels.getOrNull(1) ?: coverModels.firstOrNull() ?: R.drawable.playlist_favicon,
                    frontModel = coverModels.firstOrNull() ?: R.drawable.playlist_favicon,
                    transitionKey = "${transitionScope}_remote_preview",
                    palette = palette,
                    onFrontBitmap = { bitmap ->
                        leadCoverKey?.let { key ->
                            val cached = CloudPaletteColorCache.get(key)
                            if (cached != null) {
                                dynamicAccent = cached
                            } else {
                                scope.launch {
                                    extractVibrantColorCached(key, bitmap)?.let { dynamicAccent = it }
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .width(74.dp)
                        .height(60.dp),
                )
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = fadeIn(tween(240)) + expandVertically(tween(300, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(180)) + shrinkVertically(tween(220)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 6.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        color = palette.cardBorderStart.copy(alpha = 0.28f),
                    )
                    var stepIndex = 0

                    if (hasYoutube) {
                        if (hasSoundlyCloud) {
                            RemotePlaylistGroupLabel(text = stringResource(R.string.biblioteca_source_youtube))
                        }
                        youtubePlaylists.forEach { playlist ->
                            val idx = stepIndex++
                            SoundlyStaggeredReveal(
                                index = idx,
                                itemKey = "${transitionScope}_yt_${playlist.id}",
                                tracker = expandRevealTracker,
                            ) {
                                ItemBibliotecaPlaylistList(
                                    playlist = playlist,
                                    onClick = { onPlaylistClick(playlist.id) },
                                    onLongClick = { origin -> onPlaylistLongClick(playlist, origin) },
                                    isPinned = playlist.id in pinnedPlaylists,
                                    transitionKey = "${transitionScope}_yt_pl_${playlist.id}",
                                    horizontalPadding = 10.dp,
                                )
                            }
                        }
                    }

                    if (hasSoundlyCloud) {
                        if (hasYoutube) {
                            Spacer(modifier = Modifier.height(2.dp))
                            RemotePlaylistGroupLabel(text = stringResource(R.string.biblioteca_source_soundly_cloud))
                        }
                        soundlyCloudPlaylists.forEach { playlist ->
                            val idx = stepIndex++
                            SoundlyStaggeredReveal(
                                index = idx,
                                itemKey = "${transitionScope}_sc_${playlist.id}",
                                tracker = expandRevealTracker,
                            ) {
                                ItemBibliotecaPlaylistList(
                                    playlist = playlist,
                                    onClick = { onPlaylistClick(playlist.id) },
                                    onLongClick = { origin -> onPlaylistLongClick(playlist, origin) },
                                    isPinned = playlist.id in pinnedPlaylists,
                                    transitionKey = "${transitionScope}_sc_pl_${playlist.id}",
                                    horizontalPadding = 10.dp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemotePlaylistGroupLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 14.dp, top = 4.dp),
    )
}
