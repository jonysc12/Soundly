package com.soundly.data.canvas

import java.text.Normalizer
import java.util.Locale

/**
 * Un vídeo en bucle que sustituye a la carátula estática de un tema — lo que
 * Spotify llama Canvas y Apple "motion artwork".
 *
 * [url] es lo que monta el reproductor; [fallbackUrl] se intenta una vez si esa
 * falla, que es como el proveedor de Apple entrega una segunda codificación del
 * mismo clip. Los tres campos de metadatos no son decoración: los proveedores
 * buscan por texto libre y devolverán encantados el clip del álbum equivocado,
 * así que [matches] vuelve a comprobar la respuesta contra lo que suena.
 */
data class CanvasArtwork(
    val url: String,
    val fallbackUrl: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
) {
    /**
     * Si este clip pertenece de verdad al tema por el que preguntamos.
     *
     * El título y los artistas tienen que coincidir una vez quitada la
     * puntuación, las mayúsculas y los acentos — un casi-acierto aquí es otra
     * canción del mismo artista, el único fallo que los usuarios notan. El
     * título se admite también por contención porque el índice comunitario
     * escribe "Song (Official Video)" donde YouTube Music escribe "Song"; Apple
     * y Tidal ya vienen filtrados de origen, así que aquí sólo se descartan
     * desajustes claros.
     *
     * El álbum sólo se exige cuando ambas partes lo conocen, y de forma laxa
     * (contención): Soundly resuelve el álbum de forma asíncrona y las ediciones
     * cambian el nombre ("Deluxe", "Remastered"), así que la igualdad estricta
     * dejaría sin carátula animada a la mayoría de la sesión.
     */
    fun matches(wantTitle: String, wantArtist: String, wantAlbum: String?): Boolean {
        val titleOk = title == null || wantTitle.isBlank() || containsMatch(title, wantTitle)

        val wantedArtists = splitArtists(wantArtist)
        val ourArtists = splitArtists(artist.orEmpty())
        val artistOk = artist == null || wantArtist.isBlank() ||
            (wantedArtists.isNotEmpty() && ourArtists.isNotEmpty() &&
                wantedArtists.all { want -> ourArtists.any { it == want } })

        val albumOk = album.isNullOrBlank() || wantAlbum.isNullOrBlank() ||
            containsMatch(album, wantAlbum)

        return titleOk && artistOk && albumOk
    }

    /** Igualdad o contención, tras plegar mayúsculas, acentos y puntuación. */
    private fun containsMatch(ours: String, theirs: String): Boolean {
        val a = ours.normalizeForMatch()
        val b = theirs.normalizeForMatch()
        return a == b || a.contains(b) || b.contains(a)
    }
}

/**
 * Entre YouTube Music, Apple y Tidal las mayúsculas, los acentos y la puntuación
 * difieren para el mismo lanzamiento — "Beyoncé - CRAZY IN LOVE (feat. JAY-Z)"
 * frente a "Beyonce Crazy in Love feat Jay Z". Se pliegan las tres antes de
 * comparar.
 */
fun String.normalizeForMatch(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        .lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

/**
 * Un crédito de artistas en sus nombres individuales. Cada servicio elige su
 * separador — comas, ampersands, "feat.", una "x" suelta entre colaboradores —
 * así que comparar las cadenas unidas fallaría sólo por el formato.
 */
fun splitArtists(raw: String): List<String> =
    raw.split(ARTIST_SEPARATORS)
        .map { it.normalizeForMatch() }
        .filter { it.isNotBlank() }

private val ARTIST_SEPARATORS = Regex(
    "(?:\\s*,\\s*|\\s*&\\s*|\\s+×\\s+|\\s+x\\s+|\\bfeat\\.?\\b|\\bft\\.?\\b|\\bfeaturing\\b|\\bwith\\b)",
    RegexOption.IGNORE_CASE,
)
