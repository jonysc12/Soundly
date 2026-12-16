package com.soundly.feature.library.pages

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.soundly.R
import com.soundly.cloud.CloudHomeItem

/**
 * Pantalla de detalle de "Nuevos lanzamientos" (álbumes y sencillos recientes de YouTube Music).
 */
@Composable
fun NewReleasesDetailScreen(
    viewModel: NewReleasesDetailViewModel = hiltViewModel(),
    onBack: () -> Unit = {},
    onItemClick: (CloudHomeItem) -> Unit = {},
    onMoodClick: (String, String, String) -> Unit = { _, _, _ -> }
) {
    CloudDetailPage(
        title = stringResource(R.string.explore_new_releases_title),
        viewModel = viewModel,
        kind = ExploreDetailKind.NEW_RELEASES,
        onBack = onBack,
        onItemClick = onItemClick,
        onMoodClick = onMoodClick,
        emptyMessage = stringResource(R.string.explore_new_releases_empty)
    )
}
