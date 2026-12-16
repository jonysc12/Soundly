package com.soundly.feature.library.pages

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.soundly.R
import com.soundly.cloud.CloudHomeItem

/**
 * Pantalla de detalle de "Estados de ánimo y géneros". Muestra la parrilla de moods/géneros;
 * al tocar uno se navega a [MoodDetailScreen] mediante [onMoodClick].
 */
@Composable
fun MoodsGenresDetailScreen(
    viewModel: MoodsGenresDetailViewModel = hiltViewModel(),
    onBack: () -> Unit = {},
    onItemClick: (CloudHomeItem) -> Unit = {},
    onMoodClick: (String, String, String) -> Unit = { _, _, _ -> }
) {
    CloudDetailPage(
        title = stringResource(R.string.explore_moods_genres_title),
        viewModel = viewModel,
        kind = ExploreDetailKind.MOODS_GENRES,
        onBack = onBack,
        onItemClick = onItemClick,
        onMoodClick = onMoodClick,
        emptyMessage = stringResource(R.string.explore_moods_genres_empty)
    )
}
