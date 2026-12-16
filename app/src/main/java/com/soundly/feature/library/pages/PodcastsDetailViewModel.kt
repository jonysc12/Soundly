package com.soundly.feature.library.pages

import com.soundly.cloud.CloudRepository
import com.soundly.data.repository.MusicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Detalle de "Podcast": episodios y programas de YouTube Music. El soporte depende de la
 * región/cuenta; si YouTube Music no devuelve contenido se muestra un estado vacío.
 */
@HiltViewModel
class PodcastsDetailViewModel @Inject constructor(
    musicRepository: MusicRepository,
    cloudRepository: CloudRepository
) : BaseCloudDetailViewModel(musicRepository, cloudRepository) {

    override val browseId: String = "FEmusic_podcasts"
    override val pageLabel: String = "PODCASTS"
}
