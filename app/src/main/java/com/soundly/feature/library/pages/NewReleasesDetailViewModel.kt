package com.soundly.feature.library.pages

import com.soundly.cloud.CloudRepository
import com.soundly.data.repository.MusicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Detalle de "Nuevos lanzamientos": álbumes y sencillos recién publicados en YouTube Music.
 */
@HiltViewModel
class NewReleasesDetailViewModel @Inject constructor(
    musicRepository: MusicRepository,
    cloudRepository: CloudRepository
) : BaseCloudDetailViewModel(musicRepository, cloudRepository) {

    override val browseId: String = "FEmusic_new_releases"
    override val pageLabel: String = "NUEVOS_LANZAMIENTOS"
}
