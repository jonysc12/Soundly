package com.soundly.player.lyrics

import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/**
 * El formato de letras con tiempo por palabra de Apple Music.
 *
 * Un documento es un `<p>` por línea cantada, cada uno con un `<span>` por
 * sílaba con su propio `begin`/`end`:
 *
 * ```xml
 * <p begin="27.395" end="28.960" ttm:agent="v1">
 *   <span begin="27.395" end="27.549">I</span>
 *   <span begin="27.549" end="27.740">been</span>
 * </p>
 * ```
 *
 * Las sílabas de una palabra se escriben como spans adyacentes sin espacio
 * entre ellos ("e" + "nough"), así que el espacio — no el límite del span — es
 * lo que separa palabras. Ese es todo el truco para leer este formato.
 *
 * Se parsea con DOM en vez de un pull parser para que esto siga siendo código
 * JVM plano.
 */
object TtmlLyrics {

    /**
     * Roles que no son esta línea: traducciones y romanizaciones son lecturas
     * alternas de las mismas palabras y duplicarían la línea.
     */
    private val SKIPPED_ROLES = setOf("x-translation", "x-roman")

    /**
     * La voz que responde. Es esta línea, cantada por una segunda voz sobre la
     * principal y a menudo más allá de la marca de la línea *siguiente*, así que
     * se recoge aparte y se lleva como [LyricLine.background] — metida en las
     * palabras de la principal arrastraba el barrido y se saltaba el final.
     */
    private const val BACKGROUND_ROLE = "x-bg"

    fun parse(ttml: String): List<LyricLine> = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            // El documento declara cuatro namespaces y nosotros leemos atributos
            // por su nombre cualificado (ttm:agent), así que se dejan los
            // prefijos intactos.
            isNamespaceAware = false
            // Las letras llegan de un host de terceros; se rechaza resolver
            // cualquier cosa que el documento pida ir a buscar.
            //
            // Cada uno de estos es opcional, y pedirle a un parser una
            // característica que no tiene es una excepción en vez de un no: la
            // fábrica respaldada por Expat de Android rechaza el nombre de
            // Apache de plano, lo que abortaba todo el parseo y dejaba a cada
            // fuente de Apple del dispositivo devolviendo nada. Así que cada uno
            // se intenta por su cuenta, y el endurecimiento es lo que el parser
            // en mano acepte.
            harden("http://apache.org/xml/features/disallow-doctype-decl")
            harden("http://xml.org/sax/features/external-general-entities", false)
            harden("http://xml.org/sax/features/external-parameter-entities", false)
            harden(XMLConstants.FEATURE_SECURE_PROCESSING)
            runCatching { isExpandEntityReferences = false }
        }
        val document = factory.newDocumentBuilder().parse(InputSource(StringReader(ttml)))
        val paragraphs = document.getElementsByTagName("p")

        // La línea y la voz que la cantó, juntas: de qué lado del panel va una
        // línea sólo se puede resolver cuando están todas.
        val sung = ArrayList<Pair<LyricLine, String?>>(paragraphs.length)
        for (i in 0 until paragraphs.length) {
            val paragraph = paragraphs.item(i) as? Element ?: continue
            val line = lineFrom(paragraph) ?: continue
            sung += line to paragraph.qualified("ttm:agent").takeIf { it.isNotEmpty() }
        }
        sung.sortBy { it.first.timeMs }

        val sides = lineAlignments(sung.map { it.second }, agentTypes(document))
        sung.mapIndexed { index, (line, _) -> line.copy(alignment = sides[index]) }
            .withInstrumentalGaps()
    }.getOrDefault(emptyList())

    /** Una característica opcional del parser, puesta si este parser la tiene. */
    private fun DocumentBuilderFactory.harden(feature: String, value: Boolean = true) {
        runCatching { setFeature(feature, value) }
    }

    /**
     * Las declaraciones `<ttm:agent>` de la cabecera, como id a tipo — `person`,
     * `group`, `other`. Un documento que nombra sus voces sin describirlas es
     * suficientemente común como para que [lineAlignments] adivine en vez de
     * darse por vencido.
     */
    private fun agentTypes(document: org.w3c.dom.Document): Map<String, String> {
        val agents = document.getElementsByTagName("ttm:agent")
            .takeIf { it.length > 0 }
            ?: document.getElementsByTagName("agent")
        val types = HashMap<String, String>(agents.length)
        for (i in 0 until agents.length) {
            val agent = agents.item(i) as? Element ?: continue
            val id = agent.qualified("xml:id")
            val type = agent.getAttribute("type")
            if (id.isNotEmpty() && type.isNotEmpty()) types[id] = type
        }
        return types
    }

    /**
     * Un atributo nombrado con prefijo, leído igual en ambas implementaciones
     * DOM sobre las que corre esto.
     *
     * El parser de arriba es deliberadamente no-namespace-aware, y las dos
     * implementaciones no coinciden en cómo se llama un atributo. La del JVM
     * mantiene `ttm:agent` entero, así que [Element.getAttribute] lo encuentra.
     * La de Android, construida sobre Expat, lo archiva con su nombre local —
     * así que la misma llamada devuelve `""` en un teléfono.
     *
     * Esa diferencia es invisible desde un test unitario, que corre en el JVM: el
     * layout de dueto pasaba cada test y se enviaba con cada línea dibujada a la
     * izquierda, porque en el dispositivo ningún párrafo parecía nombrar una voz.
     * Lo mismo vale para `ttm:role`, que es cómo se distingue la voz que responde
     * de la principal, y para `xml:id`.
     *
     * Así que: pídase el nombre entero, y si no vuelve nada, búsquese entre los
     * atributos uno que termine en él.
     */
    private fun Element.qualified(name: String): String {
        getAttribute(name).takeIf { it.isNotEmpty() }?.let { return it }
        val local = name.substringAfter(':')
        val found = attributes ?: return ""
        for (i in 0 until found.length) {
            val attribute = found.item(i) ?: continue
            if (attribute.nodeName == name ||
                attribute.nodeName == local ||
                attribute.localName == local
            ) {
                return attribute.nodeValue.orEmpty()
            }
        }
        return ""
    }

    private fun lineFrom(paragraph: Element): LyricLine? {
        val pieces = mutableListOf<Piece>()
        val backingPieces = mutableListOf<Piece>()
        collect(paragraph, pieces, backingPieces)
        val words = mergeIntoWords(pieces)
        val backing = mergeIntoWords(backingPieces).takeIf { it.isNotEmpty() }?.let {
            LyricLine(
                timeMs = it.first().startMs,
                text = it.joinToString(" ") { word -> word.text },
                words = it,
            )
        }

        if (words.isEmpty()) {
            // TTML sincronizado por línea: un <p> con una marca y texto pelado,
            // sin spans. textContent es todo el párrafo, voz de fondo incluida,
            // así que no hay nada que colgar debajo — el paréntesis en el texto es
            // toda la separación que dio el documento.
            val text = paragraph.textContent?.trim().orEmpty()
            val begin = time(paragraph.getAttribute("begin")) ?: return null
            if (text.isEmpty()) return null
            // El fin propio del párrafo es lo único que dice cuándo para el canto,
            // así que se lleva — no se puede hallar un silencio sin él.
            val end = time(paragraph.getAttribute("end"))?.takeIf { it > begin }
            return LyricLine(timeMs = begin, text = text, sungUntilMs = end)
        }

        // Se prefiere la marca propia del párrafo: Apple la pone un pelo antes de
        // la primera sílaba en las líneas que abren con una consonante suave, y
        // esa entrada es cuando la línea debe aparecer.
        val begin = time(paragraph.getAttribute("begin")) ?: words.first().startMs
        return LyricLine(
            timeMs = minOf(begin, words.first().startMs),
            text = words.joinToString(" ") { it.text },
            words = words,
            background = backing,
        )
    }

    /**
     * Aplana un párrafo en spans con tiempo y el espacio entre ellos. Los spans
     * anidados (Apple envuelve las voces de fondo, y a veces frases enteras, en un
     * span exterior con tiempo) recursan a sus hojas, así que sólo sobreviven los
     * tiempos más internos — los que de verdad son por sílaba.
     *
     * Los spans marcados [BACKGROUND_ROLE] y todo lo que cuelga de ellos van a
     * [backing] en vez de [out], que es lo que mantiene las dos voces separadas.
     */
    private fun collect(node: Node, out: MutableList<Piece>, backing: MutableList<Piece>) {
        val children = node.childNodes
        for (i in 0 until children.length) {
            when (val child = children.item(i)) {
                is Element -> {
                    val role = child.qualified("ttm:role")
                    if (role in SKIPPED_ROLES) continue
                    // Dentro de un span de fondo toda hoja es fondo, así que el
                    // sumidero cambia para todo el subárbol — ya tenga sus propias
                    // sílabas o sea una única hoja con tiempo.
                    val sink = if (role == BACKGROUND_ROLE) backing else out
                    val begin = time(child.getAttribute("begin"))
                    val end = time(child.getAttribute("end"))
                    if (begin != null && end != null && !hasTimedChild(child)) {
                        sink += Piece.Timed(child.textContent.orEmpty(), begin, end)
                    } else {
                        collect(child, sink, backing)
                    }
                }
                else -> if (child.nodeType == Node.TEXT_NODE) {
                    val text = child.textContent.orEmpty()
                    if (text.isNotEmpty()) out += Piece.Text(text)
                }
            }
        }
    }

    private fun hasTimedChild(element: Element): Boolean {
        val children = element.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i) as? Element ?: continue
            if (child.getAttribute("begin").isNotEmpty() || hasTimedChild(child)) return true
        }
        return false
    }

    /**
     * Pega las sílabas de vuelta en palabras. Una palabra termina en el primer
     * espacio tras ella — ya sea ese espacio un nodo de texto entre dos spans o
     * parte del texto de un span — y su tramo va del inicio de la primera sílaba
     * al fin de la última. El tiempo propio de cada span se conserva en la palabra
     * como [LyricSyllable], que es lo que sigue el barrido.
     */
    private fun mergeIntoWords(pieces: List<Piece>): List<LyricWord> {
        val words = mutableListOf<LyricWord>()
        val current = StringBuilder()
        val syllables = mutableListOf<LyricSyllable>()
        var start = 0L
        var end = 0L
        // El texto sin tiempo es puntuación colgando de un span, o una línea que
        // nunca tuvo tiempo por palabra. En cualquier caso no puede cargar una
        // palabra propia — una palabra necesita un span del que tomar su tiempo.
        var timed = false

        fun flush() {
            val text = current.toString().trim()
            current.setLength(0)
            if (text.isNotEmpty() && timed) {
                words += LyricWord(start, end, text, LyricSyllable.normalized(syllables, text.length))
            }
            syllables.clear()
            timed = false
        }

        pieces.forEach { piece ->
            when (piece) {
                is Piece.Text -> when {
                    piece.text.isBlank() -> flush()
                    // La puntuación final pertenece a la palabra que sigue;
                    // cualquier cosa antes del primer span no tiene tiempo que unir.
                    timed -> current.append(piece.text)
                    else -> Unit
                }
                is Piece.Timed -> {
                    if (piece.text.isBlank()) return@forEach
                    // El espacio inicial cierra lo que viniera antes.
                    if (piece.text.first().isWhitespace()) flush()
                    if (current.isEmpty()) start = piece.start
                    val from = current.length
                    current.append(piece.text.trim())
                    syllables += LyricSyllable(piece.start, piece.end, from, current.length)
                    end = piece.end
                    timed = true
                    if (piece.text.last().isWhitespace()) flush()
                }
            }
        }
        flush()
        return words
    }

    /**
     * Valores de reloj TTML: `27.395`, `1:05.20`, `1:02:03.4`, o un número pelado
     * con unidad `s`/`ms`. Devueltos en milisegundos.
     */
    fun time(value: String?): Long? {
        val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (raw.endsWith("ms")) return raw.dropLast(2).toDoubleOrNull()?.toLong()
        val stripped = raw.removeSuffix("s")
        val parts = stripped.split(':')
        val seconds = when (parts.size) {
            1 -> parts[0].toDoubleOrNull()
            2 -> parts[0].toDoubleOrNull()?.let { m -> parts[1].toDoubleOrNull()?.let { m * 60 + it } }
            3 -> parts[0].toDoubleOrNull()?.let { h ->
                parts[1].toDoubleOrNull()?.let { m ->
                    parts[2].toDoubleOrNull()?.let { h * 3600 + m * 60 + it }
                }
            }
            else -> null
        } ?: return null
        return (seconds * 1000).toLong()
    }

    private sealed interface Piece {
        data class Text(val text: String) : Piece
        data class Timed(val text: String, val start: Long, val end: Long) : Piece
    }
}
