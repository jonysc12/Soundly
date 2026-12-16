package com.soundly.player

/**
 * De dónde salió un renglón de la cola, siguiendo el modelo de dos niveles de
 * BitChord (`QueueTier`):
 *
 * - [CONTEXT] — lo que el usuario puso a sonar (álbum, playlist, búsqueda). Es
 *   lo que se repite con REPEAT_MODE_ALL.
 * - [USER_QUEUE] — lo que pidió "Reproducir a continuación" o "Añadir a la
 *   cola" mientras sonaba otra cosa.
 * - [AUTOPLAY] — la radio de similares que la app encadena sola.
 *
 * La distinción deja aplicar la regla que más se nota: lo que el usuario ya
 * escuchó de su cola manual se retira del timeline, así la repetición circular
 * no vuelve a pasar por esos renglones.
 */
enum class QueueTier {
    CONTEXT,
    USER_QUEUE,
    AUTOPLAY,
}
