package com.soundly.feature.library.pages

import com.soundly.cloud.CloudRepository
import com.soundly.data.repository.MusicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Detalle de "Estados de ánimo y géneros": parrilla de moods/géneros de YouTube Music.
 * Al tocar un chip se abre [MoodDetailScreen] con las canciones de ese mood.
 */
@HiltViewModel
class MoodsGenresDetailViewModel @Inject constructor(
    musicRepository: MusicRepository,
    cloudRepository: CloudRepository
) : BaseCloudDetailViewModel(musicRepository, cloudRepository) {

    override val browseId: String = "FEmusic_moods_and_genres"
    override val pageLabel: String = "GENEROS"
}
