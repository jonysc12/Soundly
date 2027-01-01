package com.soundly.ai.director

/** Distingue pasar de una canción que no apetece de escucharla o de elegir otra en la lista. */
internal class SkipWatcher {
    private var songId: Long? = null
    private var index = -1
    private var listenedMs = 0L
    private var playingSince: Long? = null

    private var isForgiven = false

    /** Canciones quitadas seguidas sin que ninguna gustara entre medias. */
    var skipsInARow = 0
        private set

    /** Devuelve `true` si se acaba de saltar una canción. */
    fun onPlayer(songId: Long?, index: Int, isPlaying: Boolean, now: Long): Boolean {
        playingSince?.let { listenedMs += (now - it).coerceAtLeast(0L) }
        playingSince = now.takeIf { isPlaying }
        if (songId == this.songId) {
            this.index = index
            return false
        }
        val isNextOne = this.songId != null && index == this.index + 1 && !isForgiven
        isForgiven = false
        val wasSkipped = isNextOne && listenedMs < LISTENED_MS
        if (wasSkipped) skipsInARow++ else if (listenedMs >= LISTENED_MS) skipsInARow = 0
        this.songId = songId
        this.index = index
        listenedMs = 0L
        return wasSkipped
    }

    fun isSettled(now: Long): Boolean = listenedMs + (playingSince?.let { now - it } ?: 0L) >= LISTENED_MS

    /** El próximo cambio de canción lo hace Soundly al pasar de tema: no cuenta. */
    fun forgive() {
        skipsInARow = 0
        isForgiven = true
    }

    companion object {
        /** A partir de aquí ya no se quitó por no apetecer. */
        const val LISTENED_MS = 30_000L
    }
}
