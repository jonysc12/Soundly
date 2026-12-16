package com.soundly.player.lyrics

/** Tipos de `ttm:agent`, tal como los nombran TTML y LyricsPlus. */
private const val PERSON = "person"
private const val GROUP = "group"
private const val OTHER = "other"

/** Las dos voces reservadas de Apple: todos a la vez, y el otro cantante. */
private const val GROUP_AGENT = "v1000"
private const val OTHER_AGENT = "v2000"

/**
 * Pasada esta fracción de líneas a la derecha, se voltea toda la canción — ver
 * [lineAlignments]. No el 100%: un estribillo o dos cantados por el grupo caen a
 * la izquierda y bastarían para que se creyera un dueto genuino.
 */
private const val MOSTLY_RIGHT = 0.85f

/**
 * De qué lado del panel se canta cada línea, dada la voz que la cantó.
 *
 * No un lado por voz: los lados alternan cada vez que cambia la voz, que es lo
 * que mantiene una canción a tres voces leyéndose como una conversación en vez
 * de poner a dos de los tres encima. Una línea cantada por todos a la vez
 * ([GROUP]) no es de ningún lado y se queda a la izquierda sin alterar a quién
 * le toca.
 *
 * Al final todo se voltea si casi todas las líneas cayeron a la derecha. Eso
 * pasa cuando la canción abre con la voz de la que este recorrido arranca la
 * alternancia, y el resultado es una canción enteramente alineada por el lado
 * derecho — correcto según la regla, y evidentemente no lo que se quiso.
 *
 * Compartido por todos los proveedores que dicen quién canta, porque la
 * respuesta tiene que ser la misma: el lado en que se sienta una línea es una
 * propiedad de la canción, y quien cambia de proveedor a media pista no debería
 * ver el panel darse la vuelta. [types] mapea una voz a `person`, `group` u
 * `other`, y una voz sin declaración se toma por una persona.
 */
internal fun lineAlignments(
    singers: List<String?>,
    types: Map<String, String>,
): List<LyricAlignment> {
    var left = true
    var lastVoice: String? = null
    var rightward = 0
    var placed = 0

    val sides = singers.map { singer ->
        if (singer.isNullOrEmpty()) return@map LyricAlignment.Start
        // Los dos ids reservados de Apple no traen declaración propia.
        val type = types[singer] ?: when (singer) {
            GROUP_AGENT -> GROUP
            OTHER_AGENT -> OTHER
            else -> PERSON
        }
        placed += 1
        if (type == GROUP) return@map LyricAlignment.Start

        when {
            lastVoice == null -> left = type != OTHER
            singer != lastVoice -> left = !left
        }
        lastVoice = singer

        if (!left) rightward += 1
        if (left) LyricAlignment.Start else LyricAlignment.End
    }

    if (placed == 0 || rightward.toFloat() / placed < MOSTLY_RIGHT) return sides
    return sides.map {
        if (it == LyricAlignment.Start) LyricAlignment.End else LyricAlignment.Start
    }
}
