package com.soundly.feature.library.pages

import com.soundly.cloud.CloudRepository
import com.soundly.data.repository.MusicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Detalle de "Rankings": listas de éxitos y tendencias de YouTube Music.
 */
@HiltViewModel
class RankingsDetailViewModel @Inject constructor(
    musicRepository: MusicRepository,
    cloudRepository: CloudRepository
) : BaseCloudDetailViewModel(musicRepository, cloudRepository) {

    override val browseId: String = "FEmusic_charts"
    override val pageLabel: String = "EXITOS"
}
