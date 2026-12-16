package com.soundly.feature.biblioteca.pages

import androidx.compose.ui.geometry.Rect
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.data.model.Artist
import com.soundly.feature.biblioteca.ShimmerBibliotecaListRows
import com.soundly.feature.home.ShimmerItemOverlay
import com.soundly.player.ArtistUiState
import com.soundly.ui.componentes.MochiRefreshLazyColumn
import com.soundly.ui.componentes.SoundlyStaggeredReveal
import com.soundly.ui.componentes.listas.ItemBibliotecaArtistList
import com.soundly.ui.componentes.rememberSoundlyRevealTracker
import com.soundly.ui.componentes.soundlyAnimateItem
import com.soundly.ui.navigation.WithContainerSection

private val ArtistBioCardShape = RoundedCornerShape(24.dp)

@Composable
fun ArtistsListPage(
    artists: List<Artist>,
    artistArtProvider: (Long) -> Uri?,
    onArtistClick: (Long) -> Unit,
    onArtistLongClick: (Artist, Rect?) -> Unit = { _, _ -> },
    pinnedArtists: Set<String> = emptySet(),
    featuredArtistInfo: ArtistUiState = ArtistUiState(),
    isLoading: Boolean = false,
    onRefresh: (suspend () -> Unit)? = null,
    headerContent: @Composable () -> Unit = {}
) {
    val navStackHeight = com.soundly.ui.componentes.LocalNavStackHeight.current
    val pinnedArtistLongs = remember(pinnedArtists) {
        pinnedArtists.mapNotNullTo(HashSet(pinnedArtists.size)) { it.toLongOrNull() }
    }
    val revealTracker = rememberSoundlyRevealTracker("bib_artists_ready_${artists.isNotEmpty()}")

    WithContainerSection("bib_artists_tab") {
        MochiRefreshLazyColumn(
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = navStackHeight + 24.dp),
            indicatorModifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp),
        ) {
            item(key = "header_content", contentType = "header") {
                headerContent()
            }

            if (isLoading && artists.isEmpty()) {
                item(key = "artists_shimmer", contentType = "shimmer") {
                    ShimmerBibliotecaListRows(
                        count = 6,
                        circularThumb = true,
                        modifier = soundlyAnimateItem()
                    )
                }
            } else if (artists.isEmpty()) {
                item(key = "empty_state", contentType = "empty") {
                    Box(modifier = soundlyAnimateItem()) {
                        BibliotecaInlineEmptyState(
                            title = stringResource(R.string.artists_empty_title),
                            message = stringResource(R.string.artists_empty_message)
                        )
                    }
                }
            } else {
                itemsIndexed(artists, key = { _, it -> it.id }, contentType = { _, _ -> "artist" }) { index, artist ->
                    SoundlyStaggeredReveal(
                        index = index,
                        itemKey = "local_artist_${artist.id}",
                        tracker = revealTracker,
                        modifier = soundlyAnimateItem(),
                    ) {
                        ItemBibliotecaArtistList(
                            artist = artist,
                            caratulaUri = artistArtProvider(artist.id),
                            onClick = { onArtistClick(artist.id) },
                            onLongClick = { origin -> onArtistLongClick(artist, origin) },
                            isPinned = artist.id in pinnedArtistLongs
                        )
                    }
                }
            }

            if (featuredArtistInfo.name.isNotBlank() && !featuredArtistInfo.isLoading) {
                item(key = "featured_artist_bio", contentType = "artist_bio") {
                    Spacer(Modifier.height(32.dp))
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    Spacer(Modifier.height(24.dp))
                    
                    FullArtistBioView(info = featuredArtistInfo)
                    
                    Spacer(Modifier.height(48.dp))
                }
            }
        }
    }
}

@Composable
fun FullArtistBioView(
    info: ArtistUiState,
    fallbackImage: Any? = null
) {
    val context = LocalContext.current
    var isExpanded by remember { mutableStateOf(false) }
    val imageModel = info.imageUrl.takeIf { it.isNotBlank() } ?: fallbackImage
    val bioImageRequest = remember(context, imageModel) {
        ImageRequest.Builder(context)
            .data(imageModel)
            .size(168)
            .crossfade(true)
            .allowHardware(true)
            .build()
    }
    
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .clip(ArtistBioCardShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .padding(16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            val hasBioCache = bioImageRequest.placeholderMemoryCacheKey != null
            var isBioAvatarLoading by remember(bioImageRequest) {
                mutableStateOf(!hasBioCache && imageModel != null)
            }
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                AsyncImage(
                    model = bioImageRequest,
                    contentDescription = info.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onLoading = { if (!hasBioCache && imageModel != null) isBioAvatarLoading = true },
                    onError = { isBioAvatarLoading = false },
                    onSuccess = { isBioAvatarLoading = false }
                )
                ShimmerItemOverlay(
                    visible = isBioAvatarLoading,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxSize()
                )
            }
            
            Spacer(Modifier.width(16.dp))
            
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.info_bio_prefix),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = info.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        }
        
        Spacer(Modifier.height(16.dp))
        
        Text(
            text = info.description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (isExpanded) Int.MAX_VALUE else 5,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 20.sp
        )
        
        if (info.description.length > 200) {
            Text(
                text = if (isExpanded) stringResource(R.string.button_see_less) else stringResource(R.string.button_see_more_bio),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .clickable { isExpanded = !isExpanded }
            )
        }
    }
}
