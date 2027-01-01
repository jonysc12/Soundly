package com.soundly.ai.chat

import com.soundly.ai.PlaylistCommandParser

/**
 * Pasa a limpio cómo se escribe en un chat: "ponmeee la siguente xfa" es "ponme la siguiente por favor".
 *
 * Solo toca las palabras con las que se pide algo. Los nombres se dejan como vienen, porque "Sigur Rós"
 * o "Musiq" no son faltas de ortografía.
 */
internal object ChatSpelling {

    private val shorthand = mapOf(
        "q" to "que", "qe" to "que", "xq" to "por que", "pq" to "por que", "porq" to "por que",
        "xfa" to "por favor", "xfavor" to "por favor", "porfi" to "por favor", "plis" to "please", "pls" to "please", "plz" to "please",
        "tmb" to "tambien", "tb" to "tambien", "tambn" to "tambien", "dsp" to "despues", "dps" to "despues",
        "cancioncita" to "canción", "cancioncitas" to "canciones", "musiquita" to "música", "rolita" to "rola", "rolitas" to "rolas",
        "ratito" to "rato", "minutitos" to "minutos", "playlistcita" to "playlist", "discazo" to "disco", "pa" to "para",
        "ochentero" to "de los 80", "ochentera" to "de los 80", "ochenteras" to "de los 80", "noventero" to "de los 90", "noventera" to "de los 90",
        "noventeras" to "de los 90", "setentero" to "de los 70", "setentera" to "de los 70", "setenteras" to "de los 70",
    )

    /** Palabras de las peticiones, largas a propósito: con pocas letras, un cambio ya es otra palabra. */
    private val vocabulary = listOf(
        "reproduce", "reproducir", "escuchar", "siguiente", "anterior", "cancion", "canciones", "musica", "playlist", "limpia", "agrega",
        "guarda", "descarga", "comparte", "recomienda", "recomiendame", "temporizador", "aleatorio", "artista", "parecidas", "parecida",
        "deshacer", "favoritas", "tranquila", "tranquilo", "tristes", "volumen", "minutos", "reggaeton", "adelanta", "despues",
        "quiero", "alarma", "apagala", "ponmela",
    )
    private val byInitial = vocabulary.groupBy { it.first() }

    /** Se parecen a las de arriba y están bien escritas. */
    private val correct = setOf(
        "music", "artist", "artists", "artistas", "playlists", "agregar", "agregue", "limpiar", "limpie", "guardar", "guarde", "descargar", "descargo",
        "comparto", "parecido", "parecidos", "triste", "minuto", "favorita", "favoritos", "favorito", "tranquilos", "tranquilas", "aleatoria",
        "siguientes", "anteriores", "adelante", "quieto", "musical", "musico", "volumes", "favorites", "adelantar", "alarmas", "alarm",
    )
    private val stretchable = vocabulary.toSet() + setOf("ponme", "pon", "hola", "pausa", "quita", "otra", "mas", "esta", "gracias", "ponla", "dale", "sube", "baja", "por", "favor", "no", "si")
    private val word = Regex("""[\p{L}]+""")
    private val stretched = Regex("""(\p{L})\1{2,}""")

    fun fix(text: String): String {
        // Dentro del nombre que se le da a una playlist no hay nada que corregir.
        val nameStart = PlaylistCommandParser.nameIn(text)?.let { text.indexOf(it, ignoreCase = true) }?.takeIf { it >= 0 } ?: text.length
        return word.replace(text) { match -> if (match.range.first >= nameStart) match.value else fixWord(match.value) }
    }

    private fun fixWord(original: String): String {
        val key = ChatPhrase.fold(original)
        // Una mayúscula suelta es un nombre ("Q"); "Xfa" al empezar la frase, no.
        if (original.length > 1 || original[0].isLowerCase()) shorthand[key]?.let { return it }
        val short = stretched.replace(key) { it.groupValues[1] }
        if (short != key && short in stretchable) return short
        if (key.length < MIN_LENGTH || key in correct || key in stretchable) return original
        return byInitial[key[0]].orEmpty().firstOrNull { it.length > MIN_LENGTH && isOneSlipAway(key, it) && !isInflection(key, it) } ?: original
    }

    /** "Recomiendas" o "escuchas" no están mal escritas: solo cambia el final. */
    private fun isInflection(a: String, b: String) = a.commonPrefixWith(b).length >= minOf(a.length, b.length) - 1

    /** Una letra de más, de menos, cambiada o dos seguidas en desorden. */
    fun isOneSlipAway(a: String, b: String): Boolean {
        if (a == b) return true
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        val start = a.commonPrefixWith(b).length
        val end = a.substring(start).commonSuffixWith(b.substring(start)).length
        val left = a.substring(start, a.length - end)
        val right = b.substring(start, b.length - end)
        return (left.length <= 1 && right.length <= 1) || (left.length == 2 && right.length == 2 && left == right.reversed())
    }

    private const val MIN_LENGTH = 5
}
