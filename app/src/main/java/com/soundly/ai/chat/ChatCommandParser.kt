package com.soundly.ai.chat

import com.soundly.ai.FollowUpDetector
import com.soundly.ai.PlaylistCommandParser
import com.soundly.ai.SessionRefinement
import com.soundly.ai.SmartLocalIntentParser

/**
 * Entiende lo que se pide en el chat (español e inglés) al momento y sin conexión.
 *
 * Va de lo más concreto a lo más abierto: controles, temporizador y cola primero; lo que no encaja en
 * nada de eso es música que buscar. Una frase puede traer dos cosas: "pon rock y apágala en 30 minutos".
 */
object ChatCommandParser {

    // ── Piezas ───────────────────────────────────────────────────────────────

    private const val PUT =
        """(?:(?:me\s+)?pones|(?:(?:y\s+)?si\s+)?pon(?:me|er|erme|ga|gas|nos|le|lo|la|los|las|te|es|emos)?|ech(?:a|ame|ate|ale)|avient(?:a|ame|ate)|reproduc(?:e|eme|ir|irme|elo|ela)|toc(?:a|ame|ar|arme)|play(?:\s+me)?|put\s+on|""" +
            """escuch(?:ar|emos)|(?:quiero|quisiera|me\s+gustaria|vamos\s+a)\s+(?:escuchar|oir|poner)|coloca(?:me|r)?|i\s+want\s+to\s+(?:hear|listen\s+to))"""
    private const val ADD =
        """(?:agreg(?:a|ar|ame|ale|ue|arle|alos|alas|ala|alo)|anad(?:e|ir|eme|ele|irle|elos|elas|ela|elo)|met(?:e|er|eme|ele|erle|elos|elas|ela|elo)|""" +
            """sum(?:a|ar|ale|ame)|encol(?:a|ar|ame|ala)|inclu(?:ye|ir)|muev(?:e|eme|ela)|copi(?:a|ala)|add|queue(?:\s+up)?)"""
    private const val ASK =
        """(?:busca(?:me|r|rme)?|recomienda(?:me)?|recomendar(?:me)?|dame|muestra(?:me)?|ensena(?:me)?|sugiere(?:me)?|encuentra(?:me)?|""" +
            """tienes(?=\s+(?:algo|canciones|musica|algun\w*|una)\b)|do\s+you\s+have|quiero|prefiero|necesito|quisiera|find(?:\s+me)?|show(?:\s+me)?|recommend(?:\s+me)?|suggest|give\s+me|search(?:\s+for)?|i\s+want)"""
    private const val CLEAR = """(?:limpi(?:a|ar|ame|ala|e)|vaci(?:a|ar|ame|ala|e)|borr(?:a|ar|ame|ala|e)|elimin(?:a|ar|ame|e)|quit(?:a|ar|ame|e)|resete(?:a|ar)|clear|empty|remove|delete)"""
    private const val REMOVE = """(?:quit(?:a|ar|ame|ale|es)|sac(?:a|ar|ame|ale)|elimin(?:a|ar|ame)|borr(?:a|ar|ame)|remove|delete|take\s+out)"""
    private const val QUEUE =
        """(?:(?:la|las|el|lo|mi|esa|esta|the|my)\s+)?(?:cola(?:\s+de\s+reproduccion)?|fila|lista\s+(?:de\s+)?(?:lo\s+)?(?:siguientes?|proximas?|espera|reproduccion|next)|""" +
            """siguientes?|proximas(?:\s+canciones)?|(?:lo\s+)?que\s+(?:sigue|viene)|queue|up\s+next|next(?:\s+list)?|lista)"""
    private const val TRACK = """(?:cancion|rola|tema|pista|song|track)"""
    private const val CURRENT =
        """(?:est?[aeo]s?(?:\s+$TRACK)?|la\s+(?:$TRACK\s+)?(?:actual|que\s+(?:esta\s+)?(?:suena|sonando|escucho))|(?:lo|las|los)\s+que\s+(?:esta[n]?\s+)?(?:suenan?|sonando)|""" +
            """this(?:\s+(?:one|song))?|what'?s\s+playing|the\s+current\s+song)"""
    private const val TAIL = """(?:\s+(?:(?:la|el|esta?|esto|the|this|it)\s*)?(?:musica|cancion|rola|tema|reproduccion|reproductor|audio|music|song|playback|todo)?)?"""

    /** La IA se llama Elise; al dictar en español suele escribirse "Elisa", y también contesta al nombre de la app. */
    private const val ME = """(?:elise|elisa|soundly)"""

    /**
     * Su nombre al final de una orden. No lo es en "Für Elise", "pon Para Elisa" o "algo de Elise";
     * "Para Elise", dicho solo, es pedirle que pare: lo resuelve [pause].
     */
    private const val CALLED =
        """(?<!\b(?:fur|for|to|de|by|con|a|y|and|with|para|pon|ponme|reproduce|toca|tocame)\s)$ME"""

    private val opening = Regex(
        """^(?:[\s¿¡,.!?]+|(?:me\s+(?:gusto|encanto)(?:\s+mucho)?(?:\s+est?a)?[,\s]+(?=(?:pon|dame|quiero|agrega|mas)\b)|oye|hey|hola(?!\s+de\b)|buenas(?:\s+(?:tardes|noches))?|buenos\s+dias|gracias(?=[,.!]|\s+(?:ahora|y|pero|por)\b)|thanks(?=[,.!]|\s+(?:now|and|but|for)\b)|ok|okay|$ME(?!\s+(?:de|by)\b)|por\s+favor|porfa(?:vor)?|porfis|please|(?:me\s+)?(?:puedes|podrias|puede)|quiero\s+que|necesito\s+que|""" +
            """can\s+you|could\s+you|i\s+want\s+you\s+to|ahora|entonces|bueno|now|then)\b(?=.*\S))+""",
    )
    private val closing = Regex("""(?:[\s¿¡,.!?]+|(?<=\s)(?:por\s+favor|porfa(?:vor)?|porfis|please|gracias|thanks|$CALLED|va|ok))+$""")

    /** Tras "llamada Noche Soundly" todo es nombre: solo sobran los signos y la cortesía. */
    private val closingOfName = Regex("""(?:[\s¿¡,.!?]+|(?<=\s)(?:por\s+favor|porfa(?:vor)?|porfis|please|gracias|thanks))+$""")

    // ── Dirigir ──────────────────────────────────────────────────────────────

    private const val DJ_MODE = """(?:modo\s+(?:de\s+)?(?:dirigir|dirigido|director|direccion|dj)|dj\s+mode|direct(?:ing|or)?\s+mode)"""
    private const val MUSIC = """(?:la\s+musica|las\s+canciones)"""
    private val direct = Regex(
        """^(?:(?:(?:empieza|comienza|ponte|activa|inicia|pon|vuelve|start)\s+(?:a\s+)?)?(?:que\s+)?(?:(?:tu|$ME)\s+)?(?:dirige(?:me|la|lo)?|dirija(?:s)?|dirigir(?:me)?|directing)""" +
            """(?:\s+(?:tu|$ME|todo|un\s+rato|(?:de\s+)?la\s+(?:musica|fiesta|cola|lista)|mi\s+musica|por\s+mi))*|""" +
            """(?:(?:activa|activar|pon(?:te)?|inicia|empieza|enciende|abre|entra|quiero|start|turn\s+on)\s+)?(?:(?:en|a|al|el|the)\s+)*$DJ_MODE|(?:(?:activa|pon|enciende|inicia|quiero)\s+)?(?:al|el|mi)\s+dj|dj|""" +
            """(?:se|seas|haz(?:la|me)?|trabaja|actua|ponte)\s+(?:tu\s+)?(?:de\s+|como\s+)?(?:mi\s+|un\s+|el\s+)?dj|(?:tu\s+)?(?:encargate|ocupate|hazte\s+cargo)(?:\s+tu)?(?:\s+de\s+la\s+musica)?|""" +
            """(?:pon(?:me)?|elige|escoge)\s+tu\s+$MUSIC|tu\s+(?:pon(?:es)?|eliges?|escoges?)\s+$MUSIC|you\s+(?:pick|choose|play)\s+(?:the\s+)?(?:music|songs)|""" +
            """you\s+(?:direct|dj)|let\s+$ME\s+(?:direct|dj)|(?:direct|dj)(?:\s+(?:the\s+music|for\s+me|it|this))?|(?:you\s+)?be\s+(?:my|the)\s+dj|take\s+over(?:\s+the\s+music)?)(?:\s+(?:ya|now))?$""",
    )
    private val stopDirecting = Regex(
        """^(?:(?:ya\s+)?(?:deja|para|termina|acaba|quita|apaga|desactiva|cancela|sal(?:te|ir)?|cierra|stop|quit|end|exit|leave|turn\s+off)\s+(?:(?:de|del|el|the)\s+)*(?:dirigir|dirigiendo|directing|dj|$DJ_MODE)|""" +
            """(?:ya\s+)?no\s+(?:quiero\s+que\s+)?dirijas(?:\s+mas)?|don'?t\s+direct(?:\s+anymore)?)(?:\s+(?:ya|now))?$""",
    )
    private val endIt = Regex(
        """^(?:(?:ya\s+)?(?:termina(?:r|lo)?|acaba(?:lo)?|finaliza(?:r)?|sal(?:ir|te)?)(?:\s+ya)?|end(?:\s+it)?|exit|finish|i'?m\s+done|i'?ll\s+(?:take\s+over|pick|choose)|""" +
            """(?:ya\s+)?(?:sigo\s+yo|yo\s+(?:sigo|elijo|pongo\s+la\s+musica)|(?:quiero\s+)?elegir\s+yo))$""",
    )
    private const val THEME = """(?:tema|cosa|onda|vibra|seccion|rollo)"""
    private val otherTheme = Regex(
        """^(?:(?:(?:$PUT|$ASK|pas(?:a|ale)|cambia(?:me|le|r)?|vamos|salta|switch(?:\s+to)?|change(?:\s+to)?)\s+)?(?:(?:a|al|de|con|to)\s+)?""" +
            """(?:(?:otr[oa]|(?:el\s+)?(?:siguiente|proximo))\s+$THEME|otro|algo\s+(?:distinto|diferente)|(?:another|(?:the\s+)?(?:next|new))\s+(?:theme|vibe|section)|something\s+(?:else|different))|""" +
            """cambia(?:me|le|r)?\s+(?:(?:el|la|al?|del?)\s+)*$THEME|(?:change|switch)\s+(?:it|(?:the\s+)?(?:theme|vibe|section))|(?:que\s+)?aburrido|(?:ya\s+)?me\s+aburr(?:e|o|io)|boring)$""",
    )
    private val whatTheme = Regex("""^de\s+que\s+(?:va|trata)(?:\s+(?:est[eoa]|el|la))?(?:\s+(?:tema|seccion))?$|^what(?:'?s|\s+is)\s+th(?:is|e)(?:\s+(?:theme|section))?(?:\s+about)?$""")
    private val speak = Regex("""^(?:hablame|habla|(?:usa|activa|pon|enciende|quiero(?:\s+(?:oir|escuchar))?)\s+tu\s+voz|(?:activa|enciende)\s+la\s+voz|que\s+hables|quiero\s+(?:oirte|escucharte)(?:\s+hablar)?|talk\s+to\s+me|speak(?:\s+to\s+me)?|(?:use|turn\s+on)\s+your\s+voice)$""")
    private val hush = Regex("""^(?:(?:ya\s+)?callate(?:\s+ya)?|(?:ya\s+)?no\s+(?:me\s+)?hables(?:\s+mas)?|deja\s+de\s+hablar(?:me)?|(?:apaga|quita|desactiva)\s+tu\s+voz|sin\s+hablar|be\s+quiet|stop\s+talking|shut\s+up|mute\s+yourself|turn\s+off\s+your\s+voice)$""")

    private fun directing(phrase: ChatPhrase, context: ChatContext): ChatCommand? = when {
        phrase.matches(direct) -> ChatCommand.Direct
        phrase.matches(stopDirecting) -> ChatCommand.StopDirecting
        !context.isDirecting -> null
        phrase.matches(endIt) -> ChatCommand.StopDirecting
        phrase.matches(otherTheme) -> ChatCommand.ChangeTheme
        phrase.matches(whatTheme) -> ChatCommand.Why
        phrase.matches(speak) -> ChatCommand.Speak(true)
        phrase.matches(hush) -> ChatCommand.Speak(false)
        else -> null
    }

    // ── Charla ───────────────────────────────────────────────────────────────

    private val yes = Regex(
        """^(?:si+|sip|simon|claro(?:\s+que\s+si)?|dale|va(?:le|mos)?|sale|orale|ok(?:ay)?|por\s+supuesto|obvio|seguro|bueno|de\s+una|perfecto|me\s+parece(?:\s+bien)?|hazlo|adelante|por\s+favor|sigamos|seguimos|esta\s+bien|""" +
            """yes|yeah|yep|sure|go\s+ahead|do\s+it|please(?:\s+do)?|sounds\s+good)(?:[,\s]+(?:por\s+favor|porfa|$ME|claro|please|dale|gracias|hazlo|borrala|creala|go\s+ahead|do\s+it|si))*$""",
    )
    private val no = Regex(
        """^(?:no+|nop|nel|nah|nope|mejor\s+no|ahora\s+no|otro\s+dia|dejal[ao](?:\s+asi)?|cancela(?:r|lo)?|not\s+now)(?:[,\s]+(?:gracias|thanks|asi\s+(?:esta\s+bien|dejal[ao])|otra\s+cosa|something\s+else|$ME|mejor\s+no))*$""",
    )

    /** Frases literales, para no confundirlas con títulos: aquí no se contesta con canciones. */
    private val inDanger = Regex(
        """^(?:ya\s+|a\s+veces\s+|solo\s+)*(?:me\s+quiero\s+morir|quiero\s+morir(?:me)?|me\s+quiero\s+matar|quiero\s+matarme|(?:me\s+)?quiero\s+suicidar(?:me)?|voy\s+a\s+(?:matarme|suicidarme)|pienso\s+en\s+(?:matarme|suicidarme|morir(?:me)?)|""" +
            """no\s+quiero\s+(?:seguir\s+viviendo|vivir(?:\s+mas)?)|quiero\s+(?:hacerme\s+dano|quitarme\s+la\s+vida)|i\s+(?:want|wanna)(?:\s+to)?\s+(?:die|kill\s+myself|end\s+my\s+life)|i\s+don'?t\s+want\s+to\s+live(?:\s+anymore)?)$""",
    )
    private val howAreYou = Regex("""^como\s+(?:estas(?:\s+hoy)?|te\s+va|andas|vas|te\s+sientes|amaneciste)$|^how\s+are\s+you(?:\s+(?:doing|today))*$""")
    private val fine = Regex("""^(?:(?:muy\s+|todo\s+|yo\s+)?bien|todo\s+tranquilo|(?:i'?m\s+)?(?:fine|good))(?:[,\s]+(?:gracias|thanks|y\s+tu|and\s+you))*$""")
    private val notFine = Regex("""^(?:(?:muy\s+|yo\s+)?mal|fatal|triste|no\s+(?:muy|tan)\s+bien|mas\s+o\s+menos|not\s+(?:so\s+)?(?:good|great))$""")
    private val whoAreYou = Regex(
        """^(?:quien|que)\s+eres$|^eres\s+(?:un[ao]?\s+)?(?:robot|ia|inteligencia\s+artificial|humano|persona|real|bot|maquina)$|^(?:como\s+te\s+llamas|cual\s+es\s+tu\s+nombre)$|""" +
            """^who\s+are\s+you$|^are\s+you\s+(?:an?\s+)?(?:robot|human|real|ai|bot)$|^what'?s\s+your\s+name$""",
    )
    private val praise = Regex(
        """^(?:te\s+(?:quiero|amo|adoro)|eres\s+(?:(?:el|la|lo)\s+(?:mejor|maximo)|mejor\s+que\s+\S+(?:\s+music)?|genial|increible|muy\s+buen[oa]|un[oa]?\s+(?:crack|genio))|que\s+(?:buen[oa]|gran|chid[oa]|padre)(?:\s+(?:onda|seleccion|gusto|playlist|mezcla|musica|lista))?|""" +
            """(?:muy\s+)?buen[oa]\s+(?:eleccion|seleccion|esa|gusto|musica)|me\s+encant(?:a|o)\s+(?:(?:la|tu|esta)\s+(?:seleccion|playlist|mezcla)|lo\s+que\s+(?:pusiste|elegiste))|bien\s+hecho|te\s+luciste|(?:estuvo|estuvieron|quedo|quedaron)\s+(?:(?:muy|super|bien)\s+)?(?:increibles?|genial(?:es)?|buenisim[oa]s?|buen[oa]s?|perfect[oa]s?|excelentes?|chid[oa]s?|padres?)|""" +
            """you'?re\s+(?:the\s+best|great|awesome|amazing)|i\s+love\s+you|(?:good|great|nice)\s+(?:one|choice|pick|job))(?:\s+$ME)?$""",
    )
    private val complaint = Regex(
        """^(?:no,?\s+)?(?:no\s+(?:me\s+)?(?:entiendes|entendiste|sirves?)(?:\s+nada)?|(?:eso|asi)\s+no(?:\s+(?:era|es))?|eso\s+no\s+(?:es|era)\s+lo\s+que\s+(?:te\s+)?(?:pedi|queria|dije)|no\s+(?:es|era)\s+(?:es[ao]|lo\s+que\s+(?:te\s+)?(?:pedi|queria|dije))|""" +
            """eres\s+(?:mal[oa]|tont[oa]|inutil|un\s+(?:tonto|inutil))|te\s+equivocaste|no\s+te\s+pedi\s+eso|that'?s\s+(?:wrong|not\s+(?:it|right|what\s+i\s+(?:asked(?:\s+for)?|wanted)))|you'?re\s+(?:dumb|useless)|you\s+don'?t\s+(?:get|understand)(?:\s+(?:me|it))?|wtf|que\s+(?:es\s+esto|rayos)|es[ao]\s+no\s+es(?:\s+la\s+original)?|(?:eso\s+)?esta\s+mal)$""",
    )
    private val lovesThis = Regex(
        """^(?:est[ae]\s+(?:$TRACK\s+)?(?:esta|es)\s+(?:(?:muy|bien|super|tan|re)\s+)?(?:una\s+)?(?:buenisim[oa]|buen[oa]|increible|genial|hermos[oa]|precios[oa]|padrisim[oa]|chid[oa]|padre|brutal|joya|linda|bonita)|""" +
            """que\s+(?:buen[ao]?|gran|linda|bonita|chida|rica)\s+$TRACK|temazo|temon|rolon|que\s+(?:temazo|rolon)|(?:amo|adoro)\s+est[ae]\s+$TRACK|this(?:\s+song)?\s+(?:slaps|is\s+(?:so\s+)?(?:great|amazing|good|fire|beautiful)))$""",
    )
    private val joke = Regex("""^(?:(?:cuenta(?:me)?|dime|sabes|sabe|tell\s+me)\s+)?(?:un\s+|algun\s+|otro\s+|a\s+)?(?:chiste|joke)s?$|^hazme\s+reir$|^make\s+me\s+laugh$""")
    private val aboutSong = Regex("""^(?:de\s+)?que\s+(?:trata|habla|significa|quiere\s+decir)\s+(?:$CURRENT|la\s+letra)$|^(?:what\s+is|what'?s)\s+this\s+song\s+about$|^what\s+does\s+(?:it|this(?:\s+song)?)\s+mean$""")
    private val laugh = Regex("""^(?:(?:a?j[aeiou]){2,}j?|(?:ha){2,}h?|x+d+|lol|lmao)$""")
    private val goodNight = Regex("""^(?:(?:ya\s+)?me\s+voy\s+a\s+(?:dormir|acostar)|(?:hasta|nos\s+vemos)\s+manana|que\s+descanses|good\s?night|i'?m\s+going\s+to\s+(?:sleep|bed)|(?:ya\s+)?a\s+dormir)(?:[,\s]+(?:$ME|buenas\s+noches))?$""")
    private val bye = Regex("""^(?:adios|chao|chau|bye(?:\s+bye)?|hasta\s+(?:luego|pronto|la\s+proxima)|nos\s+vemos|me\s+voy|goodbye|see\s+you(?:\s+later)?)(?:\s+$ME)?$""")
    private val callMe = Regex("""^(?:me\s+llamo|mi\s+nombre\s+es|(?:puedes\s+)?(?:llamame|decirme)|my\s+name\s+is|call\s+me)\s+(\p{L}[\p{L}.'-]{1,20}(?:\s+\p{L}[\p{L}.'-]{1,20}){0,2})$""")
    private val forgetName = Regex("""^(?:olvida|borra|forget)\s+(?:mi\s+nombre|como\s+me\s+llamo|my\s+name)$""")
    private val myName = Regex("""^(?:(?:sabes\s+)?como\s+me\s+llamo|(?:sabes|cual\s+es|recuerdas)\s+mi\s+nombre|quien\s+soy|(?:do\s+you\s+know|what'?s|what\s+is)\s+my\s+name|who\s+am\s+i)$""")

    // ── Cómo se siente ───────────────────────────────────────────────────────

    private const val VERY = """(?:(?:muy|bien|re|super|tan|un\s+(?:poco|poquito)|algo|medio|bastante|todo|toda|como|demasiado|mega|so|very|really|a\s+bit|kind\s+of|feeling)\s+)*"""
    private const val I_AM = """^(?:(?:hoy|ahora|es\s+que|la\s+verdad(?:\s+es\s+que)?|today|creo\s+que|uf+|ay)[,\s]+)*(?:estoy|me\s+siento|ando|me\s+encuentro|sigo|toy|i'?m|i\s+am|i\s+feel)\s+$VERY"""
    private const val I_HAVE = """^(?:(?:hoy|ahora|es\s+que|la\s+verdad|today)[,\s]+)*"""
    private val feelings = listOf(
        FeelingKind.HEARTBROKEN to Regex(
            """$I_HAVE(?:(?:me\s+)?(?:termine|corte|cortamos|terminamos|rompi|rompimos|troname|trone)(?:\s+con\s+(?:mi|el|ella)(?:\s+(?:novi[oa]|ex|pareja|espos[oa]|chic[oa]))?)?|me\s+(?:dejo|dejaron|corto|cortaron|termino|engano|enganaron|botaron)(?:\s+mi\s+(?:novi[oa]|pareja|espos[oa]))?|""" +
                """tengo\s+el\s+corazon\s+roto|me\s+rompieron\s+el\s+corazon|extrano\s+a\s+mi\s+(?:ex|novi[oa]|pareja)|(?:i\s+just\s+)?(?:got\s+dumped|broke\s+up)(?:\s+with\s+my\s+\w+)?|my\s+heart\s+is\s+broken|i\s+miss\s+my\s+ex)\b""",
        ),
        FeelingKind.SAD to Regex("""$I_AM(?:triste|mal|deprimid[oa]|depre|bajonead[oa]|agüitad[oa]|aguitad[oa]|decaid[oa]|sol[oa]|llorando|desanimad[oa]|melancolic[oa]|nostalgic[oa]|fatal|sad|down|lonely|depressed|blue)\b|$I_HAVE(?:tengo\s+ganas\s+de\s+llorar|tuve\s+un\s+(?:mal|pesimo)\s+dia|me\s+(?:corrieron|despidieron|echaron)(?:\s+de(?:l|\s+la)?\s+(?:trabajo|chamba|empleo))?|me\s+fue\s+(?:muy\s+|super\s+)?mal(?:\s+(?:en|con)\s+(?:(?:el|la|mi)\s+)?\w+)?|reprobe(?:\s+(?:el\s+|la\s+|mi\s+)?\w+)?|perdi\s+(?:mi|el)\s+(?:trabajo|empleo|partido)|(?:se\s+)?murio\s+mi\s+\w+|extrano\s+(?:mucho\s+)?a\s+mis?\s+\w+|(?:quiero|necesito)\s+llorar|fue\s+un\s+mal\s+dia|i\s+had\s+a\s+(?:bad|rough)\s+day)\b"""),
        FeelingKind.STRESSED to Regex("""$I_AM(?:estresad[oa]|ansios[oa]|nervios[oa]|agobiad[oa]|abrumad[oa]|preocupad[oa]|tens[oa]|stressed|anxious|nervous|overwhelmed|worried)\b|$I_HAVE(?:tengo\s+(?:ansiedad|estres|mucho\s+estres|los\s+nervios)|(?:quiero|necesito|ayudame\s+a)\s+(?:relajar(?:me)?|calmar(?:me)?|desestresar(?:me)?))\b"""),
        FeelingKind.ANGRY to Regex("""$I_AM(?:enojad[oa]|molest[oa]|furios[oa]|encabronad[oa]|enfadad[oa]|hart[oa]|frustrad[oa]|angry|mad|furious|frustrated|pissed)\b"""),
        FeelingKind.TIRED to Regex("""$I_AM(?:cansad[oa]|agotad[oa]|muert[oa]\s+de\s+(?:sueno|cansancio)|tired|exhausted|sleepy)\b|$I_HAVE(?:son\s+las\s+\d+(?:\s+de\s+la\s+\w+)?(?:\s+y|,)\s+)?(?:tengo\s+(?:mucho\s+)?sueno|me\s+quiero\s+dormir|(?:quiero|necesito|ayudame\s+a)\s+dormir(?:me)?|no\s+(?:me\s+)?puedo\s+dormir(?:me)?|no\s+logro\s+dormir|i\s+can'?t\s+sleep)\b"""),
        FeelingKind.IN_LOVE to Regex("""$I_AM(?:enamorad[oa]|in\s+love)\b|$I_HAVE(?:me\s+enamore|tengo\s+novi[oa])\b"""),
        FeelingKind.HAPPY to Regex("""$I_AM(?:feliz|content[oa]|alegre|emocionad[oa]|de\s+buenas|genial|happy|excited|great)\b|$I_HAVE(?:tuve\s+un\s+(?:gran|buen)\s+dia|me\s+fue\s+(?:muy\s+|super\s+)?(?:bien|genial)(?:\s+(?:en|con)\s+(?:(?:el|la|mi)\s+)?\w+)?|(?:pase|aprobe)\s+(?:el|la|mi|todas?\s+las)\s+\w+|me\s+(?:gradue|ascendieron)|consegui\s+(?:el\s+)?(?:trabajo|empleo)|(?:por\s+fin(?:\s+es)?|ya\s+es|es)\s+(?:viernes|sabado|vacaciones)|(?:it'?s|finally)\s+friday|i\s+passed\s+my\s+\w+)\b"""),
        FeelingKind.BORED to Regex("""$I_AM(?:aburrid[oa]|bored)\b|$I_HAVE(?:me\s+aburro|que\s+aburrimiento)\b"""),
        FeelingKind.BIRTHDAY to Regex("""^(?:hoy\s+)?(?:es\s+mi\s+cumple(?:anos)?|cumplo\s+(?:\d+\s+)?anos)(?:\s+hoy)?\b|^(?:it'?s|today\s+is)\s+my\s+birthday\b"""),
        FeelingKind.SICK to Regex("""$I_AM(?:enferm[oa]|malit[oa]|resfriad[oa]|crud[oa]|sick)\b|$I_HAVE(?:me\s+duelen?\s+(?:mucho\s+)?(?:la|el|los|las)\s+(?:cabeza|panza|estomago|garganta|espalda|cuerpo|pies)|tengo\s+(?:gripe|gripa|fiebre|migrana|resaca|cruda|dolor\s+de\s+\w+)|i\s+have\s+a\s+(?:headache|cold|fever))\b"""),
        FeelingKind.RAINY to Regex("""$I_HAVE(?:(?:ya\s+)?(?:esta\s+(?:lloviendo|nublado)|llueve|empezo\s+a\s+llover)|que\s+lluvia|it'?s\s+raining)\b"""),
        FeelingKind.COLD to Regex("""$I_HAVE(?:(?:hace|tengo|que)\s+(?:mucho\s+|un\s+)?frio|it'?s\s+(?:so\s+)?cold)\b"""),
        FeelingKind.HOT to Regex("""$I_HAVE(?:(?:hace|tengo|que)\s+(?:mucho\s+|un\s+)?calor|it'?s\s+(?:so\s+)?hot)\b"""),
        FeelingKind.HUNGRY to Regex("""$I_HAVE(?:tengo\s+(?:mucha\s+)?hambre|i'?m\s+(?:so\s+)?hungry)\b"""),
        FeelingKind.BUSY to Regex(
            """^(?:(?:hoy|ahora|ya)\s+)*(?:(?:hoy\s+)?(?:vienen?\s+(?:mis?|unos)\s+\w+|mis?\s+\w+\s+vienen?|tengo\s+visitas)|(?:quiero|necesito|ayudame\s+a)\s+(?:concentrar(?:me)?|estudiar|bailar|entrenar|limpiar(?!\s+la\s+(?:cola|lista)))|(?:(?:voy|vamos)(?:\s+a)?|estoy|estamos|ando|me\s+toca|tengo\s+que|i'?m(?:\s+going\s+to)?|i\s+have\s+to)\s+(?:(?:ponerme\s+a|punto\s+de|haciendo(?:\s+una)?|con\s+mi|en\s+el|en\s+la|en\s+una?|de|la|in\s+the|at\s+the|at\s+a)\s+)?""" +
                """(?:cocin\w+|limpi(?:ar|ando)\b(?!\s+la\s+(?:cola|lista))|estudi\w+|trabaj\w+|entren\w+|corr(?:er|iendo)|manej\w+|conduc\w+|program(?:ar|ando)|le(?:er|yendo)|viaj\w+|gym|gimnasio|oficina|carretera|ducha|playa|fiesta|reunion|boda|carne\s+asada|asado|party|bañ\w+|ban(?:ar|and)\w+|camin(?:ar|ando)|cen(?:ar|ando)|desayun\w+|metro|camion|autobus|tren|avion|novi[oa]|pareja|espos[oa]|""" +
                """cook\w*|clean\w*|study\w*|work\w*|driv\w+|run(?:ning)?|read(?:ing)?))\b(?:\s+(?:la\s+cena|la\s+casa|la\s+comida|un\s+rato|dinner|the\s+house))?""",
        ),
    )

    private val greeting = Regex("""^(?:hola+|buenas|buenos\s+dias|buenas\s+(?:tardes|noches)|que\s+tal|que\s+onda|hey|hello|hi)(?:\s+(?:$ME|que\s+tal|como\s+estas))*$""")
    private val thanks = Regex("""^(?:(?:muchas\s+|mil\s+)?gracias|thanks|thank\s+you|genial|perfecto|excelente|buenisim[oa]|me\s+encanto|ok|okay|vale|va|listo|cool|great|si|no|nada|ya|asi\s+esta\s+bien|no,?\s+gracias)(?:\s+$ME)?$""")
    /** Cosas que hace el teléfono, no el chat. */
    private val outOfReach = Regex("""^(?:llama(?:le)?\s+a|marca(?:le)?\s+a|recuerdame\s+(?:manana|que|a\s+las|en)|abre\s+(?:youtube|whatsapp|facebook|instagram|tiktok|google|spotify|la\s+camara|el\s+navegador)|escribe(?:le)?\s+a|manda\s+un\s+mensaje|busca\s+en\s+(?:google|internet)|\S+\s+(?:el\s+|la\s+)?(?:brillo|wifi|bluetooth|linterna|modo\s+(?:offline|online|local|avion|oscuro|claro))$|call\s+my|remind\s+me|open\s+(?:youtube|whatsapp|google|spotify))\b""")
    private val help = Regex("""^(?:ayuda(?:me)?|help|que\s+(?:mas\s+)?(?:puedes|sabes)\s+hacer|que\s+haces|como\s+(?:funcionas?|te\s+uso)|(?:no\s+entiendo|como\s+(?:le\s+)?(?:hago|creo|agrego|descargo|guardo|edito|pongo|borro)|how\s+do\s+i)(?:\s+.+)?|what\s+can\s+you\s+do)$""")
    private val question = Regex("""^(?:quien|cuando|donde|por\s?que|cuant[oa]s?|cual(?:es)?|que\s+(?:es|significa|hora|dia|paso)|como\s+(?:es|se|hago|puedo)|what|who|when|where|why|how)\b|^(?:en\s+)?que\s+(?:genero|estilo|playlist)\b|^que\s+(?:clima|tiempo\s+hace|fecha|opinas|piensas|edad)\b|^(?:de|en)\s+que\s+ano\b""")
    private val askForIdeas = Regex("""^que\s+(?:me\s+)?(?:pones|recomiendas|recomendarias|sugieres|pongo|escucho|ponemos|puedo\s+escuchar)\b(?:\s+(?:hoy|ahora))?|^what\s+should\s+i\s+(?:play|listen)""")

    /** Deja la elección en manos del chat: nada que buscar, solo sus gustos. */
    private val youChoose = Regex(
        """^(?:(?:$PUT|$ASK)\s+)?(?:(?:algo|musica|canciones|cualquier\s+cosa|lo\s+que\s+(?:sea|quieras|tu\s+quieras)|lo\s+de\s+siempre|something|anything)(?:\s+(?:chid[oa]|padre|buen[oa]|bonit[oa]|ric[oa]|chingon|perron|cool|nice|good))?)""" +
            """(?:[,\s]+(?:tu\s+)?(?:decide|elige|escoge)(?:\s+tu)?|[,\s]+you\s+(?:choose|pick))?$|^(?:tu\s+)?(?:decide|elige|escoge)(?:\s+tu)?$|^(?:ayudame\s+a\s+(?:elegir|decidir|escoger)|(?:la\s+verdad\s+)?no\s+se\s+que\s+(?:escuchar|poner|oir|quiero(?:\s+(?:escuchar|oir))?)|i\s+don'?t\s+know\s+what\s+to\s+(?:play|listen\s+to)|you\s+(?:choose|pick))$|^(?:haz(?:me)?|arma(?:me)?|crea(?:me)?)\s+(?:una?\s+)?(?:mezcla|mix|seleccion)$""",
    )
    private val trending = Regex("""^(?:(?:$PUT|$ASK)\s+)?(?:que\s+(?:esta\s+de\s+moda|se\s+escucha\s+(?:ahora|hoy))|lo\s+(?:mas\s+)?(?:sonado|popular|que\s+(?:esta\s+de\s+moda|se\s+escucha))(?:\s+(?:ahora|hoy|del\s+momento|(?:de|en)\s+este\s+ano))?|what'?s\s+(?:trending|popular))$""")
    private val releases = Regex("""^(?:(?:$PUT|$ASK)\s+)?(?:(?:las\s+)?novedades|que\s+hay\s+de\s+nuevo|(?:los\s+)?(?:estrenos|lanzamientos)|new\s+releases)$""")
    private val bestAlbumOf = Regex("""^(?:(?:$PUT|$ASK)\s+)?(?:los\s+|que\s+|algun\s+|un\s+)?(?:discos|albumes|albums)\s+(?:de|del|tiene|by)\s+(.+)$""")
    private val onlyBy = Regex("""^(?:deja\s+)?(?:solo|solamente|only)\s+(?:(?:las|canciones|songs)\s+)?(?:de|del|by|from)\s+(.+)$""")
    private val enoughOf = Regex("""^(?:ya\s+)?basta\s+de\s+(.+)$|^enough\s+(?:of\s+)?(.+)$""")
    private val startsSoft = Regex("""^(?:que\s+)?(?:empiec?[ez]a?|empiece|arran(?:ca|que)|comien(?:ce|za))\s+(?:suave|tranquil[oa]|lent[oa]|fuerte|con\s+calma)\b""")
    private val somethingUnknown = Regex("""^(?:(?:$PUT|$ASK)\s+)?(?:algo|musica|canciones|artistas|something|music|songs)\s+(?:nuevos|que\s+(?:yo\s+)?no\s+(?:conozca|haya\s+(?:escuchado|oido))|(?:that\s+)?i\s+(?:don'?t\s+know|haven'?t\s+heard))$""")
    private val aboutTopic = Regex("""^(?:(?:$PUT|$ASK)\s+)?(?:una?\s+|unas\s+|a\s+)?(?:$TRACK|canciones|rolas|songs|musica)\s+(?:que\s+hablen?\s+(?:de|sobre)|que\s+hablan?\s+(?:de|sobre)|sobre|acerca\s+de|about)\s+(.+)$""")
    private val fromFilm = Regex(
        """^(?:(?:$PUT|$ASK)\s+)?(?:(?:la|una|el|the|a)\s+)?(?:(?:$TRACK|musica)\s+)?(?:(?:de|from)\s+(?:la\s+|the\s+)?(?:pelicula|serie|novela|movie|show)(?:\s+de)?|que\s+(?:suena|sale|aparece|ponen)\s+en)\s+(?:la\s+(?:pelicula|serie|novela)\s+(?:de\s+)?)?(.{2,})$""",
    )
    private val mixOf = Regex("""^(?:junta|mezcla|combina|une|mix|combine)(?:me)?\s+(?:a\s+)?(?=.+\s(?:y|con|and|with)\s)""")
    private val inShuffle = Regex("""\s+(?:en\s+(?:modo\s+)?|al\s+|on\s+)?(?:aleatorio|shuffle|azar|revuelt[ao]s?|desordenad[ao]s?)$""")
    private val videoOn = Regex("""^(?:(?:$PUT|$ASK|ver|activa|quiero\s+ver)\s+)?(?:el\s+|un\s+|the\s+)?(?:video(?:\s?clip)?|music\s+video)(?:\s+(?:de|of)\s+$CURRENT)?$""")
    private val videoOff = Regex("""^(?:quita|desactiva|apaga|cierra|turn\s+off|hide)\s+(?:el\s+|the\s+)?(?:video(?:\s?clip)?|music\s+video)$""")

    private val newChat = Regex(
        """^(?:(?:abre|abrir|empieza|empezar|inicia|iniciar|crea|haz|quiero|start|open)\s+)?(?:un\s+|una\s+|a\s+)?(?:nuevo\s+chat|chat\s+nuevo|nueva\s+conversacion|conversacion\s+nueva|otro\s+chat|new\s+(?:chat|conversation))$|""" +
            """^$CLEAR\s+(?:(?:la|el|esta|este|los|toda\s+la|todo\s+el|the|this)\s+)?(?:conversacion|chat|mensajes|conversation|messages)$""",
    )

    /** "No, mejor Zoé", "me refería a Queen": lo que sigue es la petición buena. */
    private val correction = Regex(
        """^(?:no+[,.]?\s+)?(?:(?:quise|queria)\s+decir|me\s+referia\s+a|me\s+refiero\s+a|digo|mejor(?:\s+(?:pon(?:me)?|algo|a))?|en\s+vez\s+de\s+eso|i\s+meant?|actually|instead)[,:]?\s+(?!no\b)(?=\S)""",
    )

    /** "¿Y de Zoé?", "¿y qué tal Queen?": lo mismo que antes con otro nombre. */
    private val alsoAbout = Regex("""^y\s+(?:(?:algo\s+)?de|que\s+tal(?:\s+(?:algo\s+de|con))?|si\s+pones(?:\s+a)?|and\s+|what\s+about)\s+(.+)$|^(?:and|what)\s+(?:about|some)\s+(.+)$""")
    private val inOrder = Regex("""\s*(?:,\s*)?(?:\by\s+|\band\s+)?\b(?:luego|despues|then|after\s+that)\s+(?:pon(?:me)?\s+|play\s+)?(?!de\b)""")

    // ── Preguntas del chat ───────────────────────────────────────────────────

    private const val SOMEONE = """(?:\s+(?:de|by|from)\s+(?:un|una|algun|alguna|an?)\s+(?:artista|cantante|banda|grupo|artist|band|singer)(?:\s+en\s+(?:especifico|especial|particular))?)"""
    private val vagueSong = Regex("""^(?:(?:$PUT|$ASK)\s+)?(?:(?:una|alguna|an?|some)\s+$TRACK$SOMEONE?|(?:canciones|musica|algo|songs|music)$SOMEONE)$""")
    private val vagueAlbum = Regex("""^(?:(?:$PUT|$ASK)\s+)?(?:un|algun|an?|some)\s+(?:album|disco)$SOMEONE?$""")
    private val anyone = Regex(
        """^(?:(?:la\s+)?(?:que\s+(?:sea|quieras|tu\s+quieras)|original|primera|mas\s+(?:famosa|conocida|popular|escuchada))|cualquiera|lo\s+que\s+(?:sea|quieras)|(?:me\s+)?da\s+igual|no\s+(?:lo\s+)?se|""" +
            """(?:tu\s+)?(?:elige|decide|escoge)(?:\s+tu)?|sorprendeme|surprise\s+me|any(?:one|thing)?|whatever|the\s+(?:original|first|most\s+popular)(?:\s+one)?|you\s+(?:choose|pick)|i\s+don'?t\s+(?:know|care))$""",
    )
    private val fromArtist = Regex("""^(?:no,?\s+)?(?:(?:la|el|una|esa|es|version|cancion|the|one|it's)\s+)*(?:de|del|by|from)\s+(.+)$""")

    // ── Temporizador ─────────────────────────────────────────────────────────

    private val timerNoun = Regex("""\b(?:temporizador|timer|sleep\s+timer|cuenta\s+atras)\b""")
    private val turnOff = Regex(
        """^(?:que\s+)?(?:se\s+)?(?:apag(?:a|ar|ue|ues|ala|alo|ate|arla|arlo)|deten(?:er|la|lo|te|ga|gas)?|paus(?:a|ar|e|ala|alo|arla)|quita(?:r|la)?\s+la\s+musica|""" +
            """para(?:r|la|lo|rla)?(?:\s+(?:la\s+musica|todo|la\s+cancion|de\s+(?:sonar|tocar))|(?=\s+(?:en|cuando|al)\b))|(?:la|lo)\s+apagas|dejar?\s+de\s+(?:sonar|tocar|reproducir)|(?:quiero|voy\s+a|me\s+voy\s+a)\s+dormir(?:me)?(?=\s+en\b)|stop|pause|turn\s+(?:it\s+)?off|shut\s+(?:it\s+)?off)\b""",
    )
    private val asksToTurnOff = Regex("""^(?:que\s+)?(?:se\s+)?apag""")
    private val timerCancel = Regex("""\b(?:cancel\w*|quit\w+|apag\w+|desactiv\w+|elimin\w+|borr\w+|deten\w*|par(?:a|ar)|remove|stop|turn\s+off|sin)\b.*\b(?:temporizador|timer|cuenta\s+atras)\b""")
    private val timerStatus = Regex("""^(?:cuant\w+|how\s+(?:much|long)).*\b(?:qued\w+|falt\w+|left|temporizador|timer|apag\w+)\b""")
    private val endOfSong = Regex("""\b(?:al|cuando|when|at|hasta\s+que|after)\b.*\b(?:termin\w+|acab\w+|final(?:ice|izar)?|ends?|over|finish\w*|this\s+song)\b""")

    // ── Reproductor ──────────────────────────────────────────────────────────

    private const val A_BIT = """(?:un\s+(?:poco|poquito|cacho|pedazo)|tantito|a\s+(?:bit|little))"""
    private const val SONG_ITSELF = """(?:(?:la|esta|this|the)\s+(?:$TRACK)|it)"""
    private val forward = Regex("""^(?:adelant(?:a|ar|ala|alo|ale|arla|arle)|avanz(?:a|ar|ala|ale)|fast\s+forward|(?:skip|go)\s+(?:ahead|forward))\b(?:\s+$SONG_ITSELF)?""")
    private val backward = Regex("""^(?:regres(?:a|ar|ala|ale)|retroced(?:e|er|ela)|atras(?:a|ala)|rewind|go\s+back)\b(?:\s+$SONG_ITSELF)?""")
    private val aBit = Regex("""\b$A_BIT$""")
    private val fromStart = Regex(
        """^(?:(?:$PUT|empieza|empiezala|repit(?:e|ela)|regresa(?:la)?|vuelve(?:la)?(?:\s+a\s+(?:poner|empezar))?|play\s+it|start(?:\s+it)?)(?:\s+$SONG_ITSELF)?\s+)?(?:desde|al|del?|from)\s+(?:el\s+|the\s+)?(?:principio|inicio|comienzo|beginning|start|cero)$|^reinici(?:a|ar|ala)(?:\s+$SONG_ITSELF)?$|^(?:start\s+over|restart(?:\s+$SONG_ITSELF)?)$""",
    )
    private val toMinute = Regex("""^(?:ve(?:te)?|salta|brinca|llevame|pon(?:la|lo|me)?|adelanta(?:la)?|avanza|regresa(?:la)?|go|jump|skip)\b.{0,18}?\b(?:(?:el\s+)?minuto\s+(\d{1,2})(?:\s*[:.]\s*(\d{2})|\s+(?:con|y)\s+(\d{1,2}))?|(\d{1,2}):(\d{2}))\b""")
    private val karaokeOn = Regex("""^(?:(?:activa|pon|quiero|modo|ponla\s+en|pon(?:la)?\s+en\s+modo|turn\s+on|start)\s+)*(?:el\s+|modo\s+|un\s+)*karaoke(?:\s+mode)?$|^(?:quita(?:le)?|baja(?:le)?|elimina|silencia|remove|mute)\s+(?:a\s+)?(?:la\s+|las\s+|the\s+)?(?:voz|voces|vocals?|voice)(?:\s+(?:a|de|del|from)\s+.+)?$|^quiero\s+cantar(?:la)?(?:\s+(?:yo|esta(?:\s+$TRACK)?))?$|^i\s+want\s+to\s+sing$""")
    private val karaokeOff = Regex("""^(?:quita|desactiva|apaga|sal(?:te)?\s+del|deja|turn\s+off|stop)\s+(?:el\s+|del\s+|modo\s+)*karaoke$|^(?:regresa(?:le)?|devuelve(?:le)?|pon(?:le)?|vuelve\s+a\s+poner(?:le)?|bring\s+back)\s+(?:la\s+|las\s+|the\s+)?(?:voz|voces|vocals?|voice)$""")
    private const val AUTOPLAY = """(?:el\s+|la\s+)?(?:autoplay|auto\s?play|reproduccion\s+automatica|musica\s+automatica)"""
    private val autoplayOn = Regex("""^(?:activ\w+|pon(?:er)?|encien\w+|prend\w+|turn\s+on)\s+$AUTOPLAY$|^(?:que\s+no\s+(?:pare|se\s+acabe)|no\s+pares)(?:\s+(?:la\s+)?musica)?$""")
    private val autoplayOff = Regex("""^(?:quit\w+|desactiv\w+|apag\w+|turn\s+off|stop)\s+$AUTOPLAY$""")
    private val alarm = Regex("""^(?:despiert(?:a|ame|eme)|despertarme|levantame|(?:(?:pon(?:me|er)?|crea(?:me)?|configura|programa|quiero|necesito|set|create)\s+)?(?:(?:una|la|an?|el)\s+)?(?:alarma|despertador|alarm)|wake\s+me(?:\s+up)?)\b""")
    private val why = Regex("""^(?:y\s+)?(?:por\s?que|why)\s+(?:me\s+|did\s+you\s+|do\s+you\s+|is\s+|this\b|est[aeo]s?\b|elegiste|escogiste|pusiste|pones|suena|salio|sale|recomend\w+|recomiend\w+)(?:\s*(?:me\s+)?(?:pusiste|elegiste|escogiste|recomend\w+|recomiend\w+|pones|toca|salio|sale|suena|pick\w*|play\w*|recommend\w*|choose|chose|this|est[aeo]s?|es[ao]s?|la|lo|$TRACK|canciones|songs?))*$""")
    private val albumOfThis = Regex("""^(?:(?:$PUT|$ASK)\s+)?(?:(?:el|the)\s+)?(?:resto\s+del\s+)?(?:album|disco)\s+(?:completo\s+)?(?:(?:de|donde\s+(?:viene|sale|esta)|al\s+que\s+pertenece|al\s+que\s+va|of|from)\s+)$CURRENT$|^(?:the\s+)?rest\s+of\s+(?:this|the)\s+album$|^(?:pon(?:me)?\s+)?(?:este|el\s+resto\s+del)\s+(?:album|disco)$""")
    private val whichAlbum = Regex("""^(?:de|en)\s+que\s+(?:album|disco)\s+(?:es|viene|sale|esta)\b.*$|^(?:que|cual)\s+(?:es\s+(?:el\s+)?)?(?:album|disco)\s+(?:es|de\s+est[ae])\b.*$|^(?:what|which)\s+album\s+is\s+(?:this|it)\b.*$""")
    private val lyrics = Regex("""^(?:(?:muestra(?:me)?|ensena(?:me)?|pon(?:me)?|abre|ver|dame|traduce(?:me)?|translate|(?:quiero|dejame)\s+(?:ver|leer)|show(?:\s+me)?|open|see)\s+)?(?:la\s+|the\s+)?(?:letra|lyrics)(?:\s+(?:de|of|to|for)\s+$CURRENT)?$|^(?:que\s+dice\s+(?:$CURRENT|la\s+letra))$""")
    private val share = Regex("""^(?:compart(?:e|ir|ela|elo|eme|irla|amos)|(?:envia|manda)(?:la|le|me|r|rla|sela)?|share|send)(?:\s+(?:$CURRENT|it|(?:el\s+|the\s+)?(?:link|enlace)))?(?:\s+(?:a|con|por|to|with|via)\s+(?!(?:la\s+)?(?:cola|lista|playlist)\b).+)?$|^(?:pasame|dame|copia(?:me)?)\s+(?:el\s+)?(?:link|enlace)(?:\s+de\s+$CURRENT)?$""")
    private val download = Regex("""^(?:descarg(?:a|ar|ala|alo|alas|alos|ame|arla|arlas|amela|amelas)|bajame(?:la|las)?|download|guarda(?:la|las|r)?\s+(?:sin\s+conexion|offline))\b""")
    private val pause = Regex(
        """^(?:paus(?:a|ar|ala|alo|arla|e)|pon(?:le|lo|la|er)?\s+(?:en\s+)?pausa|haz(?:le)?\s+(?:una\s+)?pausa|para(?:la|lo|le|r|rla|rle)?|""" +
            """deten(?:la|lo|te|er|erla)?|stop|silencio|callate|apag(?:a|ar|ala|alo)(?:\s+(?:ya|todo))?|deja\s+de\s+(?:sonar|tocar|reproducir))$TAIL$|^(?:(?:ya\s+)?(?:basta|suficiente|puedes\s+parar)|ya\s+(?:estuvo|para(?:le)?)|(?:ya\s+)?para\s+(?:elise|soundly)|sh+|that'?s\s+enough)$""",
    )
    private val resume = Regex(
        """^(?:play|reproduce|reproducir|continu(?:a|ar)|sigue|seguir|reanud(?:a|ar|ala|alo)|resume|continue|dale(?:\s+(?:a\s+)?play)?|ponle\s+play|pon(?:er)?\s+(?:(?:en\s+)?play|la\s+musica)|""" +
            """quita(?:le)?\s+(?:la\s+)?pausa|despaus\w+)$TAIL$""",
    )
    private val playThat = Regex("""^(?:(?:ponl|reproducel|tocal|escucharl)[ao]s?|play\s+(?:it|them|that))(?:\s+(?:ya|ahora|now|todas?))?$""")
    private val next = Regex(
        """^(?:pasa|salta|brinca|cambia|adelanta|skip)(?:la|le|r|rla|me|te)?(?:\s+(?:a|de|to))?(?:\s+(?:la|el|the|esta|this|otra))?(?:\s+(?:que\s+sigue|siguiente|next|otra))?(?:\s+(?:$TRACK|one))?$|""" +
            """^(?:(?:pon(?:me)?|ve\s+a|vamos\s+a|quiero|play)\s+)?(?:la\s+|el\s+|the\s+)?(?:siguiente|proxima|que\s+sigue|next)(?:\s+(?:$TRACK|one))?$|^(?:pon(?:me)?\s+)?otra(?:\s+$TRACK)?$|""" +
            """^(?:ya\s+)?me\s+(?:aburrio|canso|harto)\s+est[ae](?:\s+$TRACK)?$""",
    )
    private val removeCurrent = Regex("""^(?:$REMOVE)\s+(?:est[ae](?:\s+$TRACK)?|es[oa]|esto|la\s+$TRACK(?:\s+actual)?|this(?:\s+song)?)$|^quitala$""")
    private val length = Regex("""^cuanto\s+(?:dura|le\s+(?:falta|queda))(?:\s+(?:a\s+)?(?:la\s+$TRACK|$CURRENT))?(?:\s+para\s+(?:acabar|terminar))?$|^how\s+long\s+is\s+(?:this|it)(?:\s+song)?$""")
    private val whatsNext = Regex(
        """^(?:que|cual|quien)\s+(?:$TRACK\s+)?(?:sigue|viene|(?:va|toca|suena)\s+(?:despues|luego))(?:\s+(?:despues|luego|ahora|de\s+est[ae]))*$|^que\s+(?:canciones\s+)?(?:hay|tengo|tienes|siguen|vienen)(?:\s+(?:en|de)\s+$QUEUE)$|^que\s+canciones\s+(?:siguen|vienen)$|^cuantas(?:\s+canciones)?\s+(?:hay|faltan|quedan)(?:\s+en\s+$QUEUE)?$|""" +
            """^(?:muestra(?:me)?|ver|ensena(?:me)?|show(?:\s+me)?)\s+$QUEUE$|^what(?:'?s|\s+is)\s+(?:up\s+)?next$|^what(?:'?s|\s+is)\s+in\s+the\s+queue$""",
    )
    private val previous = Regex(
        """^(?:(?:pon(?:me)?|ve\s+a|vuelve\s+a|regresa\s+a|play|go(?:\s+to)?)\s+)?(?:la\s+|el\s+|the\s+)?(?:$TRACK\s+)?(?:anterior|previous|back|de\s+antes|pasada)(?:\s+(?:$TRACK|one))?$|""" +
            """^(?:regresa(?:la|le|r|te)?|la\s+de\s+antes\s+estaba\s+mejor|atras|vuelve(?:\s+atras)?|retrocede)(?:\s+(?:la\s+|de\s+|a\s+la\s+)?$TRACK)?$""",
    )
    private val shuffleOff = Regex("""^(?:quit\w+|desactiv\w+|apag\w+|sin|turn\s+off|stop)\s+(?:el\s+|modo\s+|orden\s+)*(?:aleatorio|shuffle|azar|mezclar)$|^en\s+orden$""")
    private val shuffleOn = Regex(
        """^(?:(?:activ\w+|pon(?:lo|la|las|er)?|encien\w+|turn\s+on)\s+)?(?:el\s+|en\s+|modo\s+|orden\s+|al\s+)*(?:aleatorio|shuffle|azar)$|""" +
            """^(?:mezcl|revuelv|revolv|baraj)\w+(?:\s+(?:la\s+cola|la\s+lista|las\s+canciones|todo))?$|^shuffle(?:\s+(?:the\s+queue|it|everything))$""",
    )
    private val repeatOff = Regex("""^(?:no\s+repit\w+|deja\s+de\s+repetir|(?:quit\w+|desactiv\w+|apag\w+|turn\s+off|stop)\s+(?:el\s+|la\s+)?(?:repetir|repeticion|bucle|loop|repeat(?:ing)?))$""")
    private val repeatAll = Regex("""^(?:repit\w+|repetir|repeat|pon\s+en\s+bucle|loop)\s+(?:la\s+cola|la\s+lista|todo|toda|todas|the\s+queue|all|everything|el\s+(?:album|disco))$""")
    private val onceMore = Regex("""^(?:(?:$PUT|vuelve\s+a\s+poner(?:la)?|escuch\w+)(?:\s+(?:la\s+misma|est[ae](?:\s+$TRACK)?|esa))?|la\s+misma|est[ae](?:\s+$TRACK)?)\s+(?:otra\s+vez|de\s+nuevo)$|^(?:$PUT\s+)?la\s+misma$|^play\s+(?:it|that)\s+again$""")
    private val repeatOne = Regex("""^(?:repit\w+|repetir|repeat|loop|(?:pon(?:la)?\s+)?en\s+bucle|otra\s+vez|de\s+nuevo)$TAIL$""")
    private val louder = Regex("""^(?:sube(?:le)?|subir(?:le)?|mas)\s+(?:un\s+poco\s+)?(?:(?:el|al|de)\s+)?volumen$|^subele(?:\s+(?:mas|tantito|un\s+(?:poco|poquito)))*$|^mas\s+(?:fuerte|alto|recio)$|^(?:no\s+(?:se\s+)?(?:oye|escucha|oigo)(?:\s+(?:nada|bien))?)$|^(?:volume\s+up|louder|turn\s+it\s+up|raise\s+the\s+volume)$""")
    private val quieter = Regex("""^(?:baja(?:le)?|bajar(?:le)?|menos)\s+(?:un\s+poco\s+)?(?:(?:el|al|de)\s+)?volumen$|^bajale(?:\s+(?:mas|tantito|un\s+(?:poco|poquito)))*$|^mas\s+(?:baj(?:o|ito)|qued(?:o|ito))$|^(?:esta\s+)?(?:muy|demasiado)\s+(?:fuerte|alto|recio)$|^(?:volume\s+down|quieter|turn\s+it\s+down|lower\s+the\s+volume)$""")
    private val nowPlaying = Regex(
        """^(?:que\s+(?:(?:$TRACK|grupo|banda|artista|cantante)\s+)?(?:es\s+est[ae]|esta\s+sonando|suena|se\s+escucha|estoy\s+escuchando)|como\s+se\s+llama(?:\s+est[ae])?|quien\s+(?:canta|toca)(?:\s+est[aeo])?|quien\s+es\s+(?:el|la)\s+(?:artista|cantante|grupo|banda)|""" +
            """de\s+quien\s+es(?:\s+est[ae])?|cual\s+es\s+est[ae]|what(?:'?s|\s+is)\s+(?:playing|this)|who\s+sings\s+this)(?:\s+(?:$TRACK|ahora|now))?$""",
    )
    private val like = Regex(
        """^(?:me\s+(?:gusta|encanta|fascina)(?:\s+mucho)?(?:\s+(?:est[ae]|la)(?:\s+(?:$TRACK|que\s+(?:esta\s+)?(?:suena|sonando)))?)?|""" +
            """(?:dale|ponle|dar|darle|da|pon)\s+(?:un\s+)?(?:me\s+gusta|like|corazon)(?:\s+a\s+(?:est[ae]|la)(?:\s+$TRACK)?)?|like(?:\s+(?:this|it))?(?:\s+song)?|i\s+(?:like|love)\s+this(?:\s+song)?|""" +
            """(?:guarda(?:me)?|save)\s+(?:est[ae]|this)(?:\s+$TRACK)?|(?:$ADD|guard(?:a|ar|ala)|pon(?:la)?|marca(?:la)?)(?:\s+(?:est[ae]|la)(?:\s+$TRACK)?)?\s+(?:a|en|como|to|as)\s+(?:mis\s+|my\s+|los\s+|las\s+)?(?:favorit\w+|me\s+gusta|likes))$""",
    )
    private val unlike = Regex(
        """^(?:ya\s+no\s+me\s+gusta\s+(?:est[ae]|la)(?:\s+$TRACK)?|quita(?:le)?\s+(?:el\s+)?(?:me\s+gusta|like|corazon)(?:\s+a\s+est[ae].*)?|""" +
            """(?:quita(?:la)?|saca(?:la)?|remove(?:\s+it)?)(?:\s+est[ae](?:\s+$TRACK)?)?\s+(?:de|from)\s+(?:mis\s+|my\s+)?(?:favorit\w+|me\s+gusta|likes)|unlike(?:\s+(?:this|it))?)$""",
    )
    private val dislike = Regex("""^(?:no\s+me\s+(?:gusta|late|encanta)(?:\s+nada)?|odio|que\s+(?:fea|mala)|no\s+quiero(?:\s+(?:escuchar|oir))?|i\s+(?:don'?t\s+like|hate))(?:\s+(?:est[ae]|la)(?:\s+$TRACK)?|\s+this(?:\s+song)?)?$|""" +
            """^est[ae](?:\s+$TRACK)?\s+no\s+me\s+(?:gusta|late|encanta)(?:\s+nada)?(?:[,\s]+(?:y\s+)?(?:cambiala|quitala|saltala|pasala|cambia|otra))?$|""" +
            """^(?:ya\s+)?(?:no|nunca)\s+(?:mas\s+)?(?:me\s+)?la\s+(?:pongas|vuelvas\s+a\s+poner|repitas)(?:\s+(?:nunca|mas|jamas|otra\s+vez))*$""")
    private val undo = Regex("""^(?:deshaz(?:lo|la)?|deshacer|undo|revierte(?:lo)?|(?:dejal[ao]|como)\s+(?:como\s+)?estaba(?:\s+antes)?|no,?\s+deshazlo)(?:\s+(?:eso|esto|that|el\s+cambio))?$|^$REMOVE\s+(?:l[ao]s?\s+)?(?:ultim[ao]s?\s+)?que\s+(?:agregaste|pusiste|anadiste|metiste)$""")

    // ── Cola ─────────────────────────────────────────────────────────────────

    private val clearQueue = Regex(
        """^$CLEAR\s+(?:tod[oa]s?\s+)?(?:(?:las?\s+)?canciones\s+(?:de\s+|en\s+)?)?$QUEUE(?:\s+(?:complet[oa]|enter[oa]|actual|por\s+completo))*(?:\s+(?:menos|excepto|except)\s+$CURRENT)?$|^(?:limpia|vacia|limpiar|vaciar)(?:lo|la)?\s+todo$""",
    )
    private val removeNext = Regex("""^$REMOVE\s+(?:la\s+|the\s+)?(?:$TRACK\s+)?(?:siguiente|proxima|que\s+sigue|next)(?:\s+$TRACK)?$""")
    private val laterStart = Regex("""^(?:$PUT|$ADD)\s+(?:despues(?:\s+de\s+est[ae](?:\s+$TRACK)?)?|luego|a\s+continuacion|next(?!\s+to\b))\s+(?:a\s+)?|^(?:en\s+cuanto|cuando|al)\s+(?:se\s+)?(?:termin\w+|acab\w+)(?:\s+(?:est[ae]|la)(?:\s+$TRACK)?)?[,\s]+(?:$PUT|$ADD)\s+(?:a\s+)?|^when\s+(?:this|it)(?:\s+(?:song|one))?\s+ends?[,\s]+play\s+""")
    private val toQueueEnd = Regex("""\s+(?:a|al|en|to|in)\s+$QUEUE$""")
    private val laterEnd = Regex("""\s+(?:despues(?:\s+de\s+est[ae](?:\s+$TRACK)?)?|a\s+continuacion|en\s?seguida|al\s+terminar\s+est[ae]|after\s+this(?:\s+(?:one|song))?)$""")
    private val addLead = Regex("""^$ADD\s+""")
    private val removeFrom = Regex("""^$REMOVE\s+(?:(?:todo\s+)?(?:lo|las|los|(?:las\s+|todas\s+las\s+)?canciones|(?:la\s+)?musica)\s+de\s+|a\s+|all\s+(?:the\s+)?)?(.+?)(\s+(?:de|from)\s+$QUEUE)?$""")

    // ── Playlists ────────────────────────────────────────────────────────────

    private val saveQueue = Regex("""^(?:guard\w+|haz(?:me)?|convierte|save)\s+(?:(?:una\s+)?(?:playlist|lista)\s+(?:con|de)\s+)?(?:(?:la|esta|mi|the)\s+(?:cola|fila|queue)|lo\s+que\s+(?:esta\s+)?(?:suena|sonando|viene|sigue))\b""")
    private val saveAs = Regex("""^(?:guarda(?:la|las|lo|r)?|save)(?:\s+(?:est[ae]|la|this|it))?(?:\s+(?:$PLAYLIST|mezcla|seleccion|mix))?\s+(?:como|con\s+el\s+nombre(?:\s+de)?|as)\s+(?!(?:favorit|like|(?:una?\s+|a\s+)?(?:playlist|lista)\b))(.+)$""")
    private val nameIt = Regex(
        """^(?:llamal[ao]|ponle\s+(?:de\s+|el\s+)?(?:nombre|titulo)(?:\s+de)?|cambia(?:le)?\s+(?:el\s+)?nombre\s+(?:a|por)|renombral[ao](?:\s+(?:a|como))?|que\s+se\s+llame|name\s+it|call\s+it|rename\s+it(?:\s+to)?)\s+(.+)$""",
    )
    private const val PLAYLIST = """(?:playlist|lista(?:\s+de\s+reproduccion)?)"""
    private const val OWNER = """(?:(?:mi|la|una|my|the)\s+)?"""
    private val renamePlaylist = Regex("""^(?:renombra|cambia(?:le)?|ponle|rename)\s+(?:(?:el\s+)?(?:nombre|titulo)\s+(?:a|de)\s+)?$OWNER$PLAYLIST\s+(?:llamada\s+)?(.+?)\s+(?:a|por|como|to)\s+(.+)$""")
    private val deletePlaylist = Regex("""^(?:borra(?:r|me)?|elimina(?:r|me)?|delete)\s+$OWNER$PLAYLIST\s+(?:de\s+|llamada\s+|called\s+)?(?!(?:siguientes?|proximas?|espera)\b)(.+)$""")
    private val myPlaylists = Regex("""^(?:que|cuales|cuantas|dime|muestra(?:me)?|ensena(?:me)?|ver|show(?:\s+me)?|what|list)?\s*(?:(?:son|are)\s+)?(?:(?:mis|my)\s+(?:playlists?|listas)|(?:playlists?|listas)\s+(?:tengo|hay|do\s+i\s+have))$""")
    private val addToPlaylist = Regex("""^$ADD\s+(.+?)\s+(?:a|en|to|in)\s+$OWNER$PLAYLIST\s+(?:de\s+|llamada\s+)?(?!(?:siguientes?|proximas?|espera|reproduccion)\b)(.+)$""")
    private val removeFromPlaylist = Regex("""^$REMOVE\s+(.+?)\s+(?:de|from)\s+$OWNER$PLAYLIST\s+(?:llamada\s+)?(?!(?:siguientes?|proximas?|espera|reproduccion)\b)(.+)$""")
    private val theseSongs = Regex("""^(?:est[ao]s|es[ao]s|todas?(?:\s+(?:est[ao]s|es[ao]s|las\s+canciones))?|them|these|all(?:\s+of\s+them)?|la\s+(?:lista|seleccion|mezcla))(?:\s+(?:canciones|songs))?$""")
    private val addsThem = Regex("""^(?:agregal[ao]s|anadel[ao]s|metel[ao]s|sumal[ao]s|guardal[ao]s|ponl[ao]s)$""")
    private val addsIt = Regex("""^(?:agregal[ao]|anadel[ao]|metel[ao]|sumal[ao]|guardal[ao]|ponl[ao])$""")

    private val addCurrentTo = Regex(
        """^(?:$ADD|$PUT|guard(?:a|ar|ala|ame))(?:\s+(?:est[ae]|la)(?:\s+$TRACK)?|\s+this(?:\s+song)?)?\s+(?:a|en|to|in)\s+(?:(?:mi|la|my|the)\s+)?(?:playlist|lista)\s+(?:de\s+|llamada\s+)?(?!(?:siguientes?|proximas?|espera|reproduccion)\b)(.+)$""",
    )
    private val ownFavorites = Regex(
        """^(?:(?:$PUT|$ASK|abre|open)\s+)?(?:(?:musica\s+de\s+)?mis\s+(?:canciones\s+)?(?:favorit\w+|me\s+gusta|likes)|my\s+(?:likes|favou?rites|liked\s+songs)|(?:las\s+)?canciones\s+que\s+(?:me\s+gustan|tengo\s+en\s+(?:favorit\w+|me\s+gusta)))$""",
    )
    private val ownPlaylist = Regex("""^(?:(?:$PUT|abre|open)\s+)?(?:mi|my|la|the)\s+(?:playlist|lista(?:\s+de\s+reproduccion)?)\s+(?:de\s+|llamada\s+|called\s+)?(.+)$""")
    private val myEnglishPlaylist = Regex("""^(?:play|open|show(?:\s+me)?)\s+(?:my|the)\s+(.+?)\s+playlist$""")

    // ── Lo que suena, discos y canciones ─────────────────────────────────────

    private val likeCurrent = Regex("""\b(?:como|parecid[oa]s?\s+a|similar(?:es)?\s+a|igual(?:es)?\s+a|del\s+(?:mismo\s+)?estilo\s+(?:de|que)|tipo|like|similar\s+to)\s+(?:a\s+)?$CURRENT(?=\s*(?:$|[,.;]|y\b|and\b))""")
    private val moreOfThis = Regex("""^(?:(?:$PUT|$ASK|$ADD)\s+)?(?:mas\s+(?:asi|de\s+(?:est[aeo]|lo\s+mismo)|parecid[oa]s|similares)|(?:canciones\s+)?(?:parecidas|similares)|artistas\s+(?:asi|parecidos|similares)|quien\s+mas\s+(?:canta|suena|toca)\s+asi|a\s+quien\s+se\s+parece|more\s+(?:like\s+this|of\s+this))$""")
    private val sameArtist = Regex(
        """\bmas\s+(?:(?:canciones|musica|temas|rolas|cosas)\s+)?(?:de|del)\s+(?:(?:est?[ae]|el\s+mismo|la\s+misma|mismo)\s+(?:artista|cantante|grupo|banda)|ell[ao]s?|el)$|""" +
            """\bmore\s+(?:songs\s+)?(?:from|by)\s+(?:this\s+(?:artist|band)|them|him|her)$""",
    )
    private val moreSongs = Regex(
        """^(?:(?:$PUT|$ASK|$ADD)\s+)?(?:(?:otr[ao]s\s+|unas\s+|some\s+)?(?:\d{1,2}\s+)?(?:canciones\s+|songs\s+)?(?:mas|more)(?:\s+(?:canciones|musica|temas|rolas|songs|music))?|otras\s+\d{1,2}(?:\s+canciones)?)$""",
    )
    private val moreOf = Regex("""^(?:(?:$PUT|$ASK)\s+)?(?:algo\s+)?(?:mas|more)\s+(?:(?:canciones|musica|temas|songs|music)\s+)?(?:de|del|by|from)\s+""")
    private val sameBut = Regex("""^(?:algo\s+)?(?:parecid[oa]s?|igual(?:es)?|lo\s+mismo|similar(?:es)?|the\s+same)\s+(?:pero|but)\s+(.+)$""")
    private val another = Regex("""^(?:regener\w+|(?:dame\s+|pon(?:me)?\s+|quiero\s+)?otr[ao]s(?:\s+(?:canciones|distintas|diferentes|opciones))?|otra\s+(?:seleccion|version|playlist|cosa)|otro\s+(?:genero|estilo)|cambia\s+de\s+(?:genero|estilo)|algo\s+(?:diferente|distinto)|cambial[ao]s?|(?:try\s+)?(?:again|others))$""")
    private val album = Regex(
        """^(?:(?:$PUT|$ASK)\s+)?(?:(?:el|un|una|algun|the|an?|mi|todo\s+el)\s+)?((?:ultimo|nuevo|latest|new|last)\s+)?(?:album|disco|cd|lp|ep)(\s+(?:nuevo|mas\s+(?:reciente|nuevo)))?(?:\s+(?:completo|entero))?""" +
            """\s+((?:de|del|by|from)\s+)?(?:llamado\s+|que\s+se\s+llama\s+|titulado\s+|called\s+)?(.+)$""",
    )
    private val song = Regex(
        """^(?:(?:$PUT|$ASK)\s+)?(?:(?:la|una|el|the)\s+)?$TRACK\s+(?:llamad[ao]\s+|que\s+se\s+llama\s+|titulad[ao]\s+|called\s+)?(?!(?:como|parecid|similar|triste|alegre|romantic|tranquil|movid|like)\b)(.+)$""",
    )

    private val byLyrics = Regex(
        """^(?:(?:$PUT|$ASK|como\s+se\s+llama|cual\s+es|what'?s)\s+)?(?:(?:la|una|es[ao]|el|the|a)\s+)?(?:(?:$TRACK|one)\s+)?(?:de\s+\S+\s+)?(?:que|donde|en\s+la\s+que|that|where)\s+(?:(?:en\s+)?(?:la|su)\s+letra\s+)?(?:dicen?|cantan?|va|hace|empieza|comienza|goes|says?|sings?)\s+""" +
            """(?:(?:asi|algo(?:\s+(?:asi|como))*|como|con|like|something\s+like)\s*[:,]?\s+)*(.{4,})$|^(?:(?:$PUT|$ASK)\s+)?(?:(?:la|una|the|a)\s+)?$TRACK\s+(?:con\s+la\s+letra|with\s+the\s+lyrics)\s*[:,]?\s+(.{4,})$""",
    )
    private val ordinals = mapOf(
        "primera" to 1, "primer" to 1, "segunda" to 2, "tercera" to 3, "tercer" to 3, "cuarta" to 4, "quinta" to 5, "sexta" to 6, "septima" to 7, "octava" to 8,
        "novena" to 9, "decima" to 10, "ultima" to -1, "first" to 1, "second" to 2, "third" to 3, "fourth" to 4, "fifth" to 5, "last" to -1,
    )
    private val pick = Regex(
        """^(?:($PUT|$ADD|$REMOVE)\s+)?(?:(?:la|the|esa|a\s+la)\s+)(?:(?:numero|number|cancion|opcion|option)\s+)?(${ordinals.keys.joinToString("|")}|\d{1,2})(?:\s+(?:$TRACK|one|opcion|option))?(?:\s+(?:a|en|to)\s+$QUEUE)?$""",
    )
    private const val HEARD = """(?:escuche|oi|puse|he\s+escuchado|he\s+oido|estuve\s+(?:escuchando|oyendo)|estaba\s+(?:escuchando|oyendo|sonando)|escuchaba|sono|i\s+(?:listened\s+to|played|heard|was\s+(?:listening\s+to|playing)))"""
    private const val WHEN = """(?:\s+(?:hoy|ayer|anoche|hace\s+rato|antes|(?:(?:en|durante)\s+)?(?:est[ae]|la|el)\s+(?:semana|mes)(?:\s+pasad[ao])?|today|yesterday|last\s+(?:night|week|month)|this\s+(?:week|month)|before|earlier))"""
    private val heardQuestion = Regex("""^(?:que|cual(?:es)?|what)\s+(?:(?:musica|canciones|cosas|songs|music)\s+)?(?:(?:fue\s+)?(?:lo\s+ultimo\s+que\s+)?)$HEARD$WHEN?$|^what\s+did\s+i\s+(?:listen\s+to|play|hear)$WHEN?$|^(?:mi\s+)?historial$WHEN?$|^(?:my\s+)?history$""")
    private val replayHeard = Regex(
        """^(?:(?:$PUT|$ASK|sigue\s+con|repite)\s+)?(?:(?:lo(?:\s+(?:mismo|ultimo))?|la\s+musica|(?:las\s+)?canciones|what)\s+(?:que\s+)?$HEARD$WHEN?|lo(?:\s+mismo)?\s+de(?:$WHEN)|(?:donde\s+(?:me\s+)?(?:quede|quedamos)|lo\s+que\s+deje\s+a\s+medias)|where\s+i\s+left\s+off)$|^(?:sigue|seguir|continua)\s+(?:donde|en\s+lo\s+que)\s+(?:me\s+)?(?:quede|quedamos|estaba)$""",
    )
    private val mostPlayed = Regex(
        """^(?:(?:$PUT|$ASK|cual(?:es)?\s+son|que\s+es|what\s+are)\s+)?(?:(?:mis?|las|my|the)\s+)?(?:(?:canciones|rolas|temas|top|songs)\s+)?(?:mas\s+(?:escuchad[ao]s?|sonad[ao]s?|reproducid[ao]s?|oid[ao]s?)|most\s+played(?:\s+songs)?|que\s+mas\s+(?:escucho|he\s+escuchado|oigo|escuche)|(?:lo\s+)?que\s+mas\s+(?:escucho|he\s+escuchado|oigo|escuche)|top)(?:\s+(?:canciones|songs))?(?:\s+del?(?=\s))?$WHEN?$|""" +
            """^(?:(?:$PUT|$ASK)\s+)?(?:lo\s+)?que\s+mas\s+(?:escucho|he\s+escuchado|oigo|escuche)$WHEN?$""",
    )
    private val topArtists = Regex("""^(?:cual(?:es)?\s+(?:es|son)\s+)?(?:mis?\s+)?(?:artistas?|cantantes?|bandas?|grupos?)\s+(?:mas\s+(?:escuchad[ao]s?|oid[ao]s?)|favorit[ao]s?)$|^(?:a\s+)?quien(?:es)?\s+(?:escucho|he\s+escuchado|oigo)\s+mas$|^(?:who\s+are\s+)?my\s+(?:top|favou?rite)\s+artists?$""")

    // ── Gustos ───────────────────────────────────────────────────────────────

    private val avoid = Regex(
        """^(?:ya\s+)?(?:no|nunca|jamas)\s+(?:mas\s+)?me\s+(?:vuelvas\s+a\s+)?(?:pon(?:er|gas)|recomiend\w+|recomendar|agregu\w+|met\w+|sugier\w+|toqu\w+|gustan?)\s+(?:mucho\s+|nada\s+(?!de\b))?(.+)$|""" +
            """^(?:nunca|jamas|never)\s+(?:mas\s+)?(?:pongas|agregues|metas|recomiendes|play(?:\s+me)?)\s+(.+)$|^(?:odio|detesto|no\s+soporto|i\s+hate|i\s+don'?t\s+like|don'?t\s+play\s+me)\s+(.+)$|""" +
            """^(?:ya\s+)?no\s+quiero\s+(?:escuchar|oir)\s+(.+)$|^(?:bloquea|veta|block)\s+(?:a\s+)?(.+)$|^(?:deja\s+de\s+poner(?:me)?|stop\s+playing)\s+(.+)$|""" +
            """^ya\s+no\s+quiero\s+(?:mas\s+)?(?!est?[ae]\b|nada\b|mas\b)(.+)$""",
    )
    private val noMore = Regex("""^(?:(?:pero\s+)?nada\s+de|no\s+more)\s+(.+)$""")
    private val love = Regex(
        """^(?:a\s+mi\s+)?(?:me\s+(?:encantan?|gustan?|fascinan?)(?:\s+mucho)?|amo|adoro|i\s+(?:love|like)|soy\s+(?:muy\s+)?fan\s+del?|mi\s+(?:artista|banda|grupo|cantante|genero)\s+favorit[oa]\s+es)\s+(?:escuchar\s+|oir\s+)?(.+)$""",
    )
    private val forgetAll = Regex("""^(?:olvida|borra|forget|resetea)\s+(?:todo|mis\s+gustos|lo\s+que\s+(?:te\s+dije|sabes)(?:\s+de\s+mi)?|everything|my\s+taste)$""")
    private val forget = Regex(
        """^(?:olvida(?:te)?\s+(?:de\s+)?(?:que\s+(?:no\s+)?me\s+gustan?|lo\s+de)|ya\s+(?:si\s+)?me\s+gustan?|(?:si|ya)\s+(?:me\s+)?puedes\s+poner(?:me)?|vuelve\s+a\s+poner(?:me)?|forget(?:\s+about)?)\s+(.+)$""",
    )
    private val tasteSummary = Regex("""^(?:que\s+(?:sabes|conoces|recuerdas)\s+(?:de|sobre)\s+(?:mi|mis\s+gustos)|(?:cuales\s+son\s+)?mis\s+gustos|que\s+(?:musica\s+)?me\s+gusta|what\s+do\s+you\s+know\s+about\s+me|my\s+taste)$""")
    private val filler = Regex("""^(?:nada\s+de\s+|mas\s+|(?:la\s+)?(?:musica|canciones)\s+(?:de\s+)?|a\s+|any\s+|music\s+(?:by|from)\s+)+""")

    // ── Música ───────────────────────────────────────────────────────────────

    private val putLead = Regex("""^$PUT\s+(?:a\s+(?!la\b))?""")
    private val oneOf = Regex("""^(?:una|otra|(?:un|otro)(?=\s+tema)|one|another|la\s+(?:mejor|mas\s+\w+)|the\s+best)\s+(?:$TRACK\s+)?(?:de|del|by|from)\s+""")
    private val someOf = Regex("""^(?:unas|algunas|varias|las|some)\s+(?:de|del|by|from)\s+""")
    private val genericNoun = Regex("""^(?:musica|canciones|rolas|temas|sonidos?|music|songs|sounds?)\b""")
    private val askLead = Regex("""^$ASK\s+""")
    private val startNow = Regex("""\s+(?:y|and)\s+(?:ponl[ao]s?|reproducel[ao]s?|tocal[ao]s?|play\s+(?:it|them)|que\s+(?:suene|empiece))$""")
    private val subjectHead = Regex(
        """^(?:(?:las?|los|unas?|unos|algunas?|mas|muchas|varias|puras?|solo|solamente|buenas|mejores|nuevas|grandes|el|some|more|only|the|best|top|a|\d{1,2})\s+)*""" +
            """(?:canciones|musica|temas|rolas|exitos|hits|algo|mezcla|mix|playlist|lista|discografia|mejores|top\s+\d{1,2}|lo\s+(?:mejor|nuevo|ultimo|mas\s+\w+)|songs|music|tracks|something)\s+""" +
            """(?:(?!(?:de|del|con|entre|by|from|of|with|para|sin|que)\b)\S+\s+){0,3}?(?:de|del|con|entre|by|from|of|with)\s+|^(?:algo\s+)?(?:mas|more)\s+(?:de|del|by|from)\s+""",
    )
    private val subjectTail = Regex(
        """(?:(?<!\sy)(?<!,)\s+(?:sin|menos|excepto|without)|\s+(?:para|pero|que|mezclad\w+|combinad\w+|intercalad\w+|juntos|juntas|for|but|that|mixed)|\s+y\s+(?:que|hazl\w+|crea\w*|arma\w*|mezcl\w*|haz\w*|guard\w*)|""" +
            """\s+(?:en|in)\s+(?:una?|la|mi|a|one)\s+(?:sola\s+)?(?:playlist|lista|mezcla|mix))\b.*$""",
    )
    private val pronoun = Regex("""^(?:tu|yo|el|ella|nada|si|no|ya|solo|otra|dime|ni)$""")
    private val nameLink = Regex("""\s*[,;+&]\s*(?:(?:y|e|and)\s+)?|\s+(?:y|e|and|con|with|junto\s+a|mezclado\s+con|vs\.?|ft\.?|feat\.?)\s+""")
    private val nameFiller = Regex("""^(?:(?:de|del|a|tambien|canciones\s+de|musica\s+de|the\s+band|la\s+banda|el\s+grupo)\s+)+""")
    private val comparison = Regex("""\b(?:parecid\w+|similar\w*|estilo|tipo|como|like)\b""")
    private val count = Regex("""\b(\d{1,2})\s+(?:canciones|temas|pistas|rolas|songs|tracks|mas|mejores|best)\b""")
    private val oneMore = Regex("""\b(?:una|one)\s+(?:$TRACK\s+)?(?:mas|more)\b|\bone\s+more\b""")

    private val connector = Regex("""\s*(?:,\s*(?:y\s+|and\s+)?(?:luego\s+|despues\s+)?|;\s*|\s+(?:y|and)\s+(?:luego\s+|despues\s+|then\s+|tambien\s+)?|\s+(?:luego|then)\s+)""")

    // ── Entrada ──────────────────────────────────────────────────────────────

    fun parse(message: String, context: ChatContext = ChatContext()): List<ChatCommand> {
        val whole = ChatPhrase(ChatSpelling.fix(message.trim().replace(Regex("""\s+"""), " ")))
        val bare = ChatPhrase(whole.raw.trim(' ', '!', '¡', '?', '¿', '.', ','))
        (context.question as? ChatQuestion.Offer)?.let { offer ->
            if (bare.matches(yes)) return listOf(offer.accepted)
            if (bare.matches(no)) return listOf(ChatCommand.Declined)
        }
        directing(bare, context)?.let { return listOf(it) }
        smallTalk(bare)?.let { return listOf(it) }
        val phrase = strip(whole)
        if (phrase.key.isBlank()) return listOf(ChatCommand.Help)
        if (phrase.key != bare.key) smallTalk(phrase)?.takeIf { it !is ChatCommand.Thanks }?.let { return listOf(it) }
        directing(phrase, context)?.let { return listOf(it) }
        if (phrase.matches(newChat)) return listOf(ChatCommand.NewChat)
        context.question?.let { asked -> answerTo(asked, phrase, context)?.let { return listOf(it) } }
        feeling(phrase, context)?.let { return listOf(it) }
        followUp(phrase, context)?.let { return it }
        return shuffled(phrase, context) ?: inSequence(phrase, context) ?: splitInTwo(phrase, context) ?: listOf(single(phrase, context))
    }

    /** "Estoy triste" pide compañía; "estoy triste, pon rock" ya dice con qué. */
    private fun feeling(phrase: ChatPhrase, context: ChatContext): ChatCommand? {
        val (kind, match) = feelings.firstNotNullOfOrNull { (kind, regex) -> phrase.find(regex)?.let { kind to it } } ?: return null
        val said = phrase.until(match.range.last + 1)
        val after = phrase.from(match.range.last + 1)
        val link = after.find(Regex("""^(?:(?:y|asi\s+que|entonces|and|so|pero)\s+)?"""))?.range?.last?.plus(1) ?: 0
        val rest = strip(after.from(link))
        if (rest.matches(anything)) return ChatCommand.Feeling(kind, defaultRequest(kind, said))
        // "Voy a cenar con mis papás" solo cuenta más; no pide otra cosa.
        val isDetail = kind == FeelingKind.BUSY && after.matches(moreDetail)
        if (rest.key.isNotBlank() && !isDetail) {
            // "Estoy solo en la madrugada" puede ser un título: solo cuenta si lo que sigue es una petición.
            val wanted = single(rest, context.copy(question = null))
            val asksForMusic = rest.find(putLead) != null || rest.find(askLead) != null || rest.matches(genericRequest)
            if (wanted is ChatCommand.Instant) return wanted
            if (!asksForMusic) return null
            if (wanted !is ChatCommand.Music || wanted.names.isNotEmpty()) return wanted
            val request = wanted.request.takeUnless { it.isBlank() || ChatPhrase(it).matches(anything) }
            return ChatCommand.Feeling(kind, request ?: defaultRequest(kind, said))
        }
        return ChatCommand.Feeling(kind, defaultRequest(kind, said))
    }

    private val moreDetail = Regex("""^(?:a|al|con|por|en|de|del|para|hacia|mi|la|el|with|to|for)\s+[^,;]+$""")
    private val genericRequest = Regex("""^(?:algo|musica|canciones|una\s+playlist|something|music|songs)\b""")
    private val anything = Regex("""^(?:algo|musica|canciones|something|music)(?:\s+(?:para\s+(?:mi|eso|esto)|por\s+favor|buen[oa]|chid[oa]|cal(?:i)?entito|fresco|ric[oa]|bonit[oa]))?$""")

    private fun defaultRequest(kind: FeelingKind, said: ChatPhrase): String = when (kind) {
        FeelingKind.SAD -> "canciones tristes"
        FeelingKind.HEARTBROKEN -> "canciones de desamor"
        FeelingKind.STRESSED -> "música tranquila para relajarme"
        FeelingKind.ANGRY -> "música fuerte con energía"
        FeelingKind.TIRED -> "música tranquila para descansar"
        FeelingKind.HAPPY -> "canciones alegres"
        FeelingKind.BORED -> "música nueva para descubrir"
        FeelingKind.IN_LOVE -> "canciones de amor"
        FeelingKind.BIRTHDAY -> "música de fiesta"
        FeelingKind.RAINY -> "música para un día de lluvia"
        FeelingKind.COLD -> "música acústica y suave"
        FeelingKind.HOT -> "música de verano"
        FeelingKind.HUNGRY -> "música para cocinar"
        FeelingKind.SICK -> "música muy tranquila para descansar"
        FeelingKind.BUSY -> "música para " + activities.first { (word, _) -> word.containsMatchIn(said.key) }.second
    }

    private val activities = listOf(
        """cocin|cook""" to "cocinar", """limpi|clean""" to "limpiar", """estudi|study""" to "estudiar", """entren|gym|gimnasio""" to "entrenar",
        """corr|run""" to "correr", """concentr""" to "concentrarme", """bail""" to "bailar", """vien|visita""" to "una reunión en casa", """cen|desayun""" to "cenar", """novi|parej|espos""" to "una cita romántica", """manej|conduc|driv|carretera|viaj""" to "manejar", """program|trabaj|oficina|work""" to "trabajar", """le(?:er|yendo)|read""" to "leer",
        """fiesta|reunion|boda|asad|party""" to "una fiesta", """camin""" to "caminar", """.""" to "pasarla bien",
    ).map { (word, activity) -> Regex(word) to activity }

    /** Lo que solo se entiende por lo que se acaba de hablar. */
    private fun followUp(phrase: ChatPhrase, context: ChatContext): List<ChatCommand>? {
        val target = context.lastTarget?.takeIf { it != MusicTarget.SHOW }
        (phrase.capture(alsoAbout, 1) ?: phrase.capture(alsoAbout, 2))?.let { name ->
            val music = musicAbout(name, target ?: defaultTarget(context))
            if (music.names.isNotEmpty()) return listOf(music)
        }
        val start = phrase.find(correction)?.range?.last?.plus(1) ?: return null
        val said = phrase.from(start)
        if (said.key.isBlank()) return null
        // "Mejor más tranquila" retoca lo que hay; "mejor Zoé" es otra petición para el mismo sitio.
        return parse(said.raw, context.copy(question = null)).map { if (target != null && it is ChatCommand.Music && it.target == MusicTarget.SHOW) it.copy(target = target) else it }
    }

    /** "Pon la playlist Viaje en aleatorio" son dos órdenes. */
    private fun shuffled(phrase: ChatPhrase, context: ChatContext): List<ChatCommand>? {
        val end = phrase.find(inShuffle)?.range?.first ?: return null
        if (instant(phrase) != null) return null
        val first = single(phrase.until(end), context)
        val plays = (first as? ChatCommand.Music)?.target == MusicTarget.PLAY || (first as? ChatCommand.OwnPlaylist)?.target == MusicTarget.PLAY ||
            (first as? ChatCommand.Album)?.target == MusicTarget.PLAY || (first as? ChatCommand.History)?.target == MusicTarget.PLAY
        return if (plays) listOf(first, ChatCommand.Shuffle(true)) else null
    }

    /** "Pon Yellow, luego Clocks y luego Fix You": primero una cosa y las demás a la cola, en orden. */
    private fun inSequence(phrase: ChatPhrase, context: ChatContext): List<ChatCommand>? {
        val saysFirst = phrase.find(Regex("""^(?:primero|first)[,\s]+(?:$PUT\s+)?(?:a\s+)?"""))
        val said = if (saysFirst != null) phrase.from(saysFirst.range.last + 1) else phrase
        val links = inOrder.findAll(said.key).filter { it.range.first > 0 && it.range.last < said.key.lastIndex }.toList()
        if (links.isEmpty()) return null
        val left = strip(said.until(links.first().range.first))
        if (left.key.isBlank()) return null
        val queued = links.mapIndexed { i, link ->
            val end = links.getOrNull(i + 1)?.range?.first
            val piece = strip(if (end == null) said.from(link.range.last + 1) else said.until(end).from(link.range.last + 1))
            if (piece.key.isBlank() || instant(piece) != null) return null
            when (val then = single(piece, context.copy(question = null))) {
                is ChatCommand.Music -> then.takeIf { it.names.isNotEmpty() && it.playlist == null }?.copy(target = MusicTarget.QUEUE)
                is ChatCommand.SingleSong -> then.copy(target = MusicTarget.QUEUE)
                is ChatCommand.Album -> then.copy(target = MusicTarget.QUEUE)
                else -> null
            } ?: return null
        }
        val first = single(left, context).let { if (saysFirst != null && it is ChatCommand.Music) it.copy(target = MusicTarget.PLAY) else it }
        // "Algo de Queen y luego Zoé" sin decir que suene es una mezcla de los dos.
        val starts = first is ChatCommand.Instant || (first as? ChatCommand.Music)?.target == MusicTarget.PLAY || (first as? ChatCommand.SingleSong) != null ||
            (first as? ChatCommand.Album)?.target == MusicTarget.PLAY
        return if (starts) listOf(first) + queued else null
    }

    private fun strip(phrase: ChatPhrase): ChatPhrase {
        val start = phrase.find(opening)?.range?.last?.plus(1) ?: 0
        val rest = phrase.from(start)
        val tail = if (PlaylistCommandParser.nameIn(rest.raw) != null) closingOfName else closing
        val end = rest.find(tail)?.range?.first ?: return rest
        return if (end > 0) rest.until(end) else rest
    }

    /** "Limpia la cola y agrega rock": se separa solo si una de las partes es una orden inmediata. */
    private fun splitInTwo(phrase: ChatPhrase, context: ChatContext): List<ChatCommand>? {
        val quick = instant(phrase)
        if (quick != null) return null
        for (link in connector.findAll(phrase.key)) {
            if (link.range.first == 0 || link.range.last >= phrase.key.lastIndex) continue
            val left = strip(phrase.until(link.range.first))
            val right = strip(phrase.from(link.range.last + 1))
            if (left.key.isBlank() || right.key.isBlank()) continue
            val first = instant(left) ?: directing(left, context)
            val second = instant(right) ?: directing(right, context)
            // "Pon rock y ponla" no son dos órdenes: la segunda solo dice que empiece ya.
            if (second is ChatCommand.Resume || (first == null && second == null)) continue
            return (first?.let(::listOf) ?: listOf(single(left, context))) + (second?.let(::listOf) ?: parse(right.raw, context))
        }
        return null
    }

    private fun smallTalk(phrase: ChatPhrase): ChatCommand? = when {
        phrase.matches(inDanger) -> ChatCommand.Talk(TalkKind.IN_DANGER)
        phrase.matches(greeting) -> ChatCommand.Greeting
        phrase.matches(howAreYou) -> ChatCommand.Talk(TalkKind.HOW_ARE_YOU)
        phrase.matches(fine) -> ChatCommand.Talk(TalkKind.FINE)
        phrase.matches(notFine) -> ChatCommand.Feeling(FeelingKind.SAD, defaultRequest(FeelingKind.SAD, phrase))
        phrase.matches(whoAreYou) -> ChatCommand.Talk(TalkKind.WHO_ARE_YOU)
        phrase.matches(praise) -> ChatCommand.Talk(TalkKind.PRAISE)
        phrase.matches(lovesThis) -> ChatCommand.Talk(TalkKind.LOVES_THIS)
        phrase.matches(complaint) -> ChatCommand.Talk(TalkKind.COMPLAINT)
        phrase.matches(joke) -> ChatCommand.Talk(TalkKind.JOKE)
        phrase.matches(aboutSong) -> ChatCommand.Talk(TalkKind.ABOUT_SONG)
        phrase.matches(laugh) -> ChatCommand.Talk(TalkKind.LAUGH)
        phrase.matches(goodNight) -> ChatCommand.Talk(TalkKind.GOOD_NIGHT)
        phrase.matches(bye) -> ChatCommand.Talk(TalkKind.BYE)
        phrase.matches(myName) -> ChatCommand.MyName
        phrase.matches(thanks) -> ChatCommand.Thanks
        phrase.matches(help) -> ChatCommand.Help
        phrase.matches(outOfReach) -> ChatCommand.Question
        phrase.key.none(Char::isLetterOrDigit) -> reaction(phrase.raw)
        else -> null
    }

    /** Un mensaje que solo trae emojis. */
    private fun reaction(text: String): ChatCommand? = when {
        listOf("😂", "🤣", "😆", "😹").any { it in text } -> ChatCommand.Talk(TalkKind.LAUGH)
        listOf("😢", "😭", "😞", "😔").any { it in text } -> ChatCommand.Feeling(FeelingKind.SAD, "canciones tristes")
        "💔" in text -> ChatCommand.Feeling(FeelingKind.HEARTBROKEN, "canciones de desamor")
        listOf("👎", "😡", "🙄").any { it in text } -> ChatCommand.Talk(TalkKind.COMPLAINT)
        listOf("❤", "😍", "🔥", "🥰", "👏", "🙌", "💯").any { it in text } -> ChatCommand.Talk(TalkKind.PRAISE)
        text.any { it.isSurrogate() || it == '☺' } -> ChatCommand.Thanks
        else -> null
    }

    /** Nulo si en vez de contestar se pidió otra cosa: cambiar de tema siempre es posible. */
    private fun answerTo(question: ChatQuestion, phrase: ChatPhrase, context: ChatContext): ChatCommand? {
        if (question is ChatQuestion.Offer) return null
        if (question == ChatQuestion.Timer) return timerAnswer(phrase)
        if (question == ChatQuestion.Name) return Regex("""^\p{L}[\p{L}.'-]+(?:\s+\p{L}[\p{L}.'-]+)?$""").find(phrase.key)?.takeIf { instant(phrase) == null && !SmartLocalIntentParser.isDescriptive(phrase.raw) }
            ?.let { ChatCommand.CallMe(phrase.raw.split(' ').joinToString(" ") { word -> word.replaceFirstChar(Char::uppercase) }) }
        if (question == ChatQuestion.Alarm) return clockAnswer(phrase)?.let(ChatCommand::WakeUp)
        val isAny = phrase.matches(anyone)
        if (question is ChatQuestion.Artist) {
            val who = if (isAny) question.options.first().takeIf { question.isOpen } else artistIn(question, phrase, context)
            return who?.let { ChatCommand.SingleSong(question.title, question.target, artist = it) }
        }
        if (!isAny && instant(phrase) != null) return null
        val wanted = if (isAny) ChatCommand.Music("") else single(phrase, context.copy(question = null, hasResult = false))
        return when (question) {
            is ChatQuestion.Song -> (wanted as? ChatCommand.Music)?.copy(target = question.target)
            is ChatQuestion.Album -> (wanted as? ChatCommand.Music)?.takeIf { it.playlist == null && it.names.isNotEmpty() && it.rest.isBlank() }
                ?.let { ChatCommand.Album(it.subject, mayBeArtist = true, target = question.target) }
            is ChatQuestion.Playlist -> when (wanted) {
                is ChatCommand.Music -> wanted.copy(target = MusicTarget.SHOW, playlist = wanted.playlist ?: question.request, count = wanted.count ?: question.count)
                is ChatCommand.Album -> wanted.copy(target = MusicTarget.SHOW, playlist = wanted.playlist ?: question.request)
                is ChatCommand.MoreLikeCurrent -> wanted.copy(playlist = wanted.playlist ?: question.request, count = wanted.count ?: question.count)
                else -> null
            }
        }
    }

    private fun clockAnswer(phrase: ChatPhrase): ClockTime? = ChatDuration.clockIn(phrase.key) ?: ChatDuration.clockIn("a las ${phrase.key}")

    private fun artistIn(question: ChatQuestion.Artist, phrase: ChatPhrase, context: ChatContext): String? {
        val said = phrase.capture(fromArtist)
        val key = ChatPhrase.fold(said ?: phrase.raw)
        question.options.firstOrNull { option ->
            val name = ChatPhrase.fold(option)
            name == key || (key.length >= 3 && Regex("""\b${Regex.escape(key)}\b""").containsMatchIn(name))
        }?.let { return it }
        if (said != null) return said.takeUnless(SmartLocalIntentParser::isDescriptive)
        if (!question.isOpen || instant(phrase) != null) return null
        // Un nombre suelto ("Juanes") contesta; "pon rock" o "música triste" ya es otra petición.
        val other = single(phrase, context.copy(question = null)) as? ChatCommand.Music ?: return null
        return other.names.singleOrNull()?.takeIf { other.request == phrase.raw && other.rest.isBlank() && other.playlist == null }
    }

    private fun timerAnswer(phrase: ChatPhrase): ChatCommand? = when {
        phrase.matches(endOfSong) -> ChatCommand.SleepAtEndOfSong
        else -> ChatDuration.answerIn(phrase.key)?.let(ChatCommand::SleepTimer) ?: ChatDuration.clockIn(phrase.key)?.let(ChatCommand::SleepAt)
    }

    private fun instant(phrase: ChatPhrase): ChatCommand.Instant? {
        val key = phrase.key
        val mentionsTimer = phrase.matches(timerNoun)
        val turnsOff = phrase.matches(turnOff)
        return when {
            phrase.matches(length) -> ChatCommand.SongLength
            phrase.matches(timerCancel) && ChatDuration.minutesIn(key) == null -> ChatCommand.CancelSleepTimer
            (mentionsTimer || turnsOff) && !phrase.matches(timerStatus) && phrase.matches(endOfSong) -> ChatCommand.SleepAtEndOfSong
            (mentionsTimer || turnsOff) && !phrase.matches(timerStatus) && ChatDuration.minutesIn(key) != null ->
                ChatCommand.SleepTimer(checkNotNull(ChatDuration.minutesIn(key)))
            (mentionsTimer || turnsOff) && !phrase.matches(alarm) && ChatDuration.clockIn(key) != null -> ChatCommand.SleepAt(checkNotNull(ChatDuration.clockIn(key)))
            phrase.matches(karaokeOff) -> ChatCommand.Karaoke(false)
            phrase.matches(karaokeOn) -> ChatCommand.Karaoke(true)
            phrase.matches(autoplayOff) -> ChatCommand.Autoplay(false)
            phrase.matches(autoplayOn) -> ChatCommand.Autoplay(true)
            phrase.matches(fromStart) -> ChatCommand.SeekTo(0)
            seek(phrase) != null -> seek(phrase)
            phrase.matches(shuffleOff) -> ChatCommand.Shuffle(false)
            phrase.matches(shuffleOn) -> ChatCommand.Shuffle(true)
            phrase.matches(repeatOff) -> ChatCommand.Repeat(RepeatKind.OFF)
            phrase.matches(repeatAll) -> ChatCommand.Repeat(RepeatKind.ALL)
            phrase.matches(length) -> ChatCommand.SongLength
            phrase.matches(whatsNext) -> ChatCommand.WhatsNext
            phrase.matches(onceMore) -> ChatCommand.SeekTo(0)
            phrase.matches(repeatOne) -> ChatCommand.Repeat(RepeatKind.ONE)
            phrase.matches(removeNext) -> ChatCommand.RemoveNext
            phrase.matches(clearQueue) -> ChatCommand.ClearQueue
            phrase.matches(louder) -> ChatCommand.Volume(up = true)
            phrase.matches(quieter) -> ChatCommand.Volume(up = false)
            phrase.matches(unlike) -> ChatCommand.Like(false)
            phrase.matches(like) -> ChatCommand.Like(true)
            phrase.matches(dislike) -> ChatCommand.DislikeCurrent
            phrase.matches(pause) -> ChatCommand.Pause
            phrase.matches(playThat) -> ChatCommand.Resume(lastResult = true)
            phrase.matches(resume) -> ChatCommand.Resume()
            phrase.matches(removeCurrent) || phrase.matches(next) -> ChatCommand.Next
            phrase.matches(previous) -> ChatCommand.Previous
            else -> null
        }
    }

    private fun seek(phrase: ChatPhrase): ChatCommand.Instant? {
        phrase.find(toMinute)?.let { match ->
            val (minute, colon, spoken, clockMinute, clockSecond) = match.destructured
            val seconds = listOf(colon, spoken, clockSecond).firstOrNull { it.isNotEmpty() }?.toInt() ?: 0
            return ChatCommand.SeekTo(minute.ifEmpty { clockMinute }.toInt() * 60 + seconds)
        }
        val direction = if (phrase.matches(forward)) 1 else if (phrase.matches(backward)) -1 else return null
        val seconds = ChatDuration.secondsIn(phrase.key) ?: if (phrase.matches(aBit)) SEEK_A_BIT else return null
        return ChatCommand.SeekBy(direction * seconds)
    }

    private fun single(phrase: ChatPhrase, context: ChatContext): ChatCommand {
        instant(phrase)?.let { return it }
        when {
            phrase.matches(alarm) -> return ChatDuration.clockIn(phrase.key)?.let(ChatCommand::WakeUp) ?: ChatCommand.Ask(ChatQuestion.Alarm)
            phrase.matches(why) -> return ChatCommand.Why
            phrase.matches(lyrics) -> return ChatCommand.ShowLyrics
            phrase.matches(share) -> return ChatCommand.Share
            phrase.matches(videoOff) -> return ChatCommand.Video(false)
            phrase.matches(videoOn) -> return ChatCommand.Video(true)
            phrase.matches(whichAlbum) -> return ChatCommand.AlbumOfCurrent(MusicTarget.SHOW)
            phrase.matches(albumOfThis) -> return ChatCommand.AlbumOfCurrent(targetOf(phrase, context, orPlay = true))
            phrase.matches(topArtists) -> return ChatCommand.TasteSummary
            phrase.matches(mostPlayed) -> return ChatCommand.History(periodIn(phrase, Period.MONTH), isTop = true, targetOf(phrase, context))
            phrase.matches(heardQuestion) -> return ChatCommand.History(periodIn(phrase, Period.LAST), isTop = false, MusicTarget.SHOW)
            phrase.matches(replayHeard) -> return ChatCommand.History(periodIn(phrase, Period.LAST), isTop = false, targetOf(phrase, context, orPlay = true))
            phrase.matches(undo) -> return ChatCommand.Undo
            phrase.matches(timerStatus) -> return ChatCommand.SleepTimerStatus
            phrase.matches(timerNoun) || phrase.matches(asksToTurnOff) -> return ChatCommand.AskSleepTimer
            phrase.matches(nowPlaying) -> return ChatCommand.NowPlaying
            phrase.matches(tasteSummary) -> return ChatCommand.TasteSummary
            phrase.matches(forgetAll) -> return ChatCommand.Forget(null)
        }
        if (phrase.matches(forgetName)) return ChatCommand.CallMe("")
        phrase.capture(callMe)?.let { return ChatCommand.CallMe(it.split(' ').joinToString(" ") { word -> word.replaceFirstChar(Char::uppercase) }) }
        (phrase.capture(byLyrics, 1) ?: phrase.capture(byLyrics, 2))?.let {
            return ChatCommand.SongByLyrics(it, if (phrase.find(putLead) != null) targetOf(phrase, context) else MusicTarget.SHOW)
        }
        if (phrase.matches(youChoose)) return ChatCommand.Music("", target = targetOf(phrase, context))
        if (phrase.matches(somethingUnknown)) return ChatCommand.Music("música nueva para descubrir", target = targetOf(phrase, context))
        if (phrase.matches(trending)) return ChatCommand.Music("éxitos del momento", target = targetOf(phrase, context))
        if (phrase.matches(releases)) return ChatCommand.Music("estrenos de música", target = targetOf(phrase, context))
        phrase.capture(bestAlbumOf)?.let { return ChatCommand.Album(it, mayBeArtist = true, target = targetOf(phrase, context)) }
        (phrase.capture(enoughOf, 1) ?: phrase.capture(enoughOf, 2))?.let { return ChatCommand.Remove(it, fromQueue = false) }
        phrase.capture(onlyBy)?.let { return if (context.hasResult && SmartLocalIntentParser.isDescriptive(it)) ChatCommand.Refine(phrase.raw, null) else musicAbout(it, defaultTarget(context)) }
        phrase.capture(aboutTopic)?.let { return ChatCommand.Music("canciones sobre $it", target = targetOf(phrase, context), count = countIn(phrase)) }
        phrase.capture(fromFilm)?.let { return ChatCommand.SongByLyrics("$it soundtrack", if (phrase.find(putLead) != null) targetOf(phrase, context) else MusicTarget.SHOW) }
        phrase.find(mixOf)?.let { match ->
            val mix = musicAbout(phrase.from(match.range.last + 1).raw, defaultTarget(context))
            if (mix.names.size >= 2) return mix
        }
        phrase.find(download)?.let { return downloadOf(phrase.from(it.range.last + 1), phrase, context) }
        phrase.capture(saveAs)?.let { return ChatCommand.Save(it.replaceFirstChar(Char::uppercase)) }
        phrase.capture(myEnglishPlaylist)?.let { return ChatCommand.OwnPlaylist(it, targetOf(phrase, context, orPlay = true), fallback = musicAbout(it, MusicTarget.PLAY)) }
        if (context.hasResult) phrase.capture(sameBut)?.let { change ->
            return refinement(ChatPhrase(change), context) as? ChatCommand.Refine ?: ChatCommand.Refine(change, null)
        }
        if (context.hasResult) picked(phrase)?.let { return it }
        phrase.capture(forget)?.let { return ChatCommand.Forget(it) }
        preference(phrase)?.let { return it }
        playlistOrder(phrase, context)?.let { return it }

        val command = PlaylistCommandParser.parse(phrase.raw)
        val request = ChatPhrase(command.musicRequest)
        val howMany = countIn(phrase) ?: command.trackCount
        if (request.matches(likeCurrent) || request.matches(moreOfThis)) {
            return ChatCommand.MoreLikeCurrent(count = howMany, playlist = command.playlist)
        }
        if (request.matches(sameArtist)) {
            return ChatCommand.MoreLikeCurrent(sameArtist = true, count = howMany, playlist = command.playlist)
        }
        if (phrase.matches(another) && context.hasResult) return ChatCommand.Another
        if (command.playlist == null) {
            addToQueue(phrase, howMany)?.let { return it }
            if (context.hasResult || context.fromQueue) refinement(phrase, context)?.let { return it }
            removal(phrase)?.let { return it }
        }
        phrase.find(askForIdeas)?.let { match ->
            val purpose = strip(phrase.from(match.range.last + 1))
            return if (purpose.key.isBlank()) ChatCommand.Music("", target = defaultTarget(context)) else music(ChatPhrase("música ${purpose.raw}"), null, howMany, defaultTarget(context))
        }
        if (phrase.matches(question)) return ChatCommand.Question
        val target = targetOf(phrase, context, isPlaylist = command.playlist != null)
        if (command.playlist != null && request.key.isBlank()) return ChatCommand.Ask(ChatQuestion.Playlist(command.playlist, howMany))
        val toPlay = if (target == MusicTarget.SHOW) MusicTarget.PLAY else target
        if (phrase.matches(vagueSong)) return ChatCommand.Ask(ChatQuestion.Song(toPlay))
        if (phrase.matches(vagueAlbum)) return ChatCommand.Ask(ChatQuestion.Album(toPlay))
        return music(request, command.playlist, howMany, target)
    }

    private fun periodIn(phrase: ChatPhrase, orElse: Period): Period = when {
        phrase.matches(Regex("""\b(?:ayer|anoche|yesterday|last\s+night)\b""")) -> Period.YESTERDAY
        phrase.matches(Regex("""\b(?:hoy|today)\b""")) -> Period.TODAY
        phrase.matches(Regex("""\b(?:semana|week)\b""")) -> Period.WEEK
        phrase.matches(Regex("""\b(?:mes|month)\b""")) -> Period.MONTH
        else -> orElse
    }

    private fun downloadOf(wanted: ChatPhrase, phrase: ChatPhrase, context: ChatContext): ChatCommand {
        val what = strip(wanted)
        val isCurrent = (Regex("""^$CURRENT$""").containsMatchIn(what.key) && !what.matches(theseSongs)) || phrase.key.startsWith("descargala ") && what.key.isBlank()
        return when {
            isCurrent -> ChatCommand.Download(onlyCurrent = true)
            what.matches(Regex("""^(?:est[ea]|el|this|the\s+whole)\s+(?:album|disco)(?:\s+(?:completo|entero|de\s+$CURRENT))*$""")) -> ChatCommand.Download(ChatCommand.AlbumOfCurrent(MusicTarget.SHOW))
            what.capture(ownPlaylist) != null -> checkNotNull(what.capture(ownPlaylist)).let {
                ChatCommand.Download(ChatCommand.OwnPlaylist(it, MusicTarget.SHOW, fallback = musicAbout(it, MusicTarget.SHOW)))
            }
            what.key.isBlank() || what.matches(theseSongs) || what.key == "it" -> ChatCommand.Download()
            else -> ChatCommand.Download(shown(single(what, context.copy(question = null, fromQueue = false))))
        }
    }

    private fun shown(command: ChatCommand): ChatCommand = when (command) {
        is ChatCommand.Music -> command.copy(target = MusicTarget.SHOW)
        is ChatCommand.SingleSong -> command.copy(target = MusicTarget.SHOW)
        is ChatCommand.Album -> command.copy(target = MusicTarget.SHOW)
        is ChatCommand.OwnPlaylist -> command.copy(target = MusicTarget.SHOW)
        else -> command
    }

    private fun picked(phrase: ChatPhrase): ChatCommand? {
        val match = phrase.find(pick) ?: return null
        val position = ordinals[match.groupValues[2]] ?: match.groupValues[2].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val verb = match.groupValues[1]
        return ChatCommand.Pick(
            position,
            when {
                verb.isEmpty() -> PickAction.PLAY
                Regex("^$REMOVE$").matches(verb) -> PickAction.REMOVE
                Regex("^$ADD$").matches(verb) -> PickAction.QUEUE
                else -> PickAction.PLAY
            },
        )
    }

    // ── Gustos y playlists ───────────────────────────────────────────────────

    private fun preference(phrase: ChatPhrase): ChatCommand? {
        for (group in 1..7) {
            phrase.capture(avoid, group)?.let { return ChatCommand.Remember(cleanTaste(it), liked = false) }
        }
        phrase.capture(noMore)?.takeIf { SmartLocalIntentParser.isDescriptive(it) }?.let { return ChatCommand.Remember(cleanTaste(it), liked = false) }
        return phrase.capture(love)?.let { ChatCommand.Remember(cleanTaste(it), liked = true) }
    }

    private fun cleanTaste(text: String): String {
        val phrase = ChatPhrase(text)
        val start = phrase.find(filler)?.range?.last?.plus(1) ?: 0
        val rest = phrase.from(start)
        val article = Regex("""^(?:el|la|los|las)\s+""").find(rest.key) ?: return rest.raw
        // "La salsa" es la salsa; "Los Ángeles Azules" se llaman así.
        val bare = rest.from(article.range.last + 1)
        return if (SmartLocalIntentParser.isDescriptive(bare.raw)) bare.raw else rest.raw
    }

    /** Cambios a una playlist que ya existe, diga "playlist" o solo el nombre de una suya. */
    private fun playlistEdit(phrase: ChatPhrase, context: ChatContext): ChatCommand? {
        phrase.capture(renamePlaylist, 1)?.let { from ->
            return ChatCommand.RenamePlaylist(from, checkNotNull(phrase.capture(renamePlaylist, 2)).replaceFirstChar(Char::uppercase))
        }
        phrase.capture(deletePlaylist)?.let { return ChatCommand.DeletePlaylist(it) }
        if (phrase.matches(myPlaylists)) return ChatCommand.MyPlaylists
        context.playlists.sortedByDescending { it.length }.firstNotNullOfOrNull { aboutPlaylist(phrase, it, context) }?.let { return it }

        fun removeFrom(who: String, playlist: String): ChatCommand {
            val said = ChatPhrase(who)
            val isCurrent = Regex("""^$CURRENT$""").containsMatchIn(said.key)
            val name = phrase.capture(removeFrom) ?: who
            val artist = Regex("""^(?:(?:todo\s+)?(?:lo|las|los|(?:las\s+|todas\s+las\s+)?canciones|(?:la\s+)?musica|la\s+cancion)\s+de\s+|a\s+|la\s+cancion\s+|all\s+(?:the\s+)?)""").find(said.key)
            return ChatCommand.RemoveFromPlaylist(if (isCurrent) null else artist?.let { said.from(it.range.last + 1).raw } ?: who.ifBlank { name }, playlist)
        }
        val named = context.playlists.sortedByDescending { it.length }.firstOrNull { name ->
            val key = ChatPhrase.fold(name.trim())
            key.length >= 2 && Regex("""\s(?:a|en|de|to|from|in)\s+(?:(?:mi|la|my|the)\s+)?(?:$PLAYLIST\s+(?:de\s+)?)?${Regex.escape(key)}$""").containsMatchIn(phrase.key)
        }
        // "A la lista de siguiente" es la cola, no una playlist con ese nombre.
        if (named == null && phrase.find(toQueueEnd) != null) return null
        if (named == null) {
            phrase.capture(removeFromPlaylist, 1)?.let { return removeFrom(it, checkNotNull(phrase.capture(removeFromPlaylist, 2))) }
            if (phrase.matches(addCurrentTo)) return null
            phrase.capture(addToPlaylist, 1)?.let { return addTo(ChatPhrase(it), checkNotNull(phrase.capture(addToPlaylist, 2)), context) }
            return null
        }
        val key = Regex.escape(ChatPhrase.fold(named.trim()))
        val end = checkNotNull(phrase.find(Regex("""\s+(?:a|en|de|to|from|in)\s+(?:(?:mi|la|my|the)\s+)?(?:$PLAYLIST\s+(?:de\s+)?)?$key$"""))).range.first
        val body = phrase.until(end)
        if (body.matches(addsThem)) return ChatCommand.AddToPlaylist(null, named)
        if (body.matches(addsIt)) return ChatCommand.AddCurrentToPlaylist(named)
        body.find(addLead)?.let { return addTo(body.from(it.range.last + 1), named, context) }
        body.find(Regex("""^$REMOVE\s+"""))?.let { return removeFrom(body.from(it.range.last + 1).raw, named) }
        return null
    }

    /** Con su nombre basta: "borra Viaje", "qué hay en Viaje", "pon Gym". */
    private fun aboutPlaylist(phrase: ChatPhrase, name: String, context: ChatContext): ChatCommand? {
        val key = ChatPhrase.fold(name.trim())
        if (key.length < 2) return null
        val it = """(?:(?:mi|la|my|the)\s+)?(?:$PLAYLIST\s+(?:de\s+)?)?${Regex.escape(key)}"""
        phrase.capture(Regex("""^(?:renombra|rename|cambia(?:le)?\s+(?:el\s+)?nombre\s+(?:a|de))\s+$it\s+(?:a|por|como|to)\s+(.+)$"""))
            ?.let { return ChatCommand.RenamePlaylist(name, it.replaceFirstChar(Char::uppercase)) }
        return when {
            phrase.matches(Regex("""^(?:borra(?:r|me)?|elimina(?:r|me)?|delete)\s+$it$""")) -> ChatCommand.DeletePlaylist(name)
            phrase.matches(Regex("""^(?:(?:que|cuantas)\s+(?:canciones\s+)?(?:tengo|hay|tiene)\s+(?:en\s+)?|(?:muestra(?:me)?|ver|abre|open|ensena(?:me)?|show(?:\s+me)?|what'?s\s+in)\s+)$it$""")) ->
                ChatCommand.OwnPlaylist(name, MusicTarget.SHOW, fallback = null)
            // Una que se llama como un artista no se adelanta al artista.
            phrase.matches(Regex("""^$PUT\s+$it$""")) && SmartLocalIntentParser.isDescriptive(name) ->
                ChatCommand.OwnPlaylist(name, targetOf(phrase, context, orPlay = true), fallback = musicAbout(name, targetOf(phrase, context, orPlay = true)))
            else -> null
        }
    }

    private fun addTo(what: ChatPhrase, playlist: String, context: ChatContext): ChatCommand = when {
        Regex("""^$CURRENT$""").containsMatchIn(what.key) && !what.matches(theseSongs) -> ChatCommand.AddCurrentToPlaylist(playlist)
        what.matches(theseSongs) -> ChatCommand.AddToPlaylist(null, playlist)
        else -> {
            val few = Regex("""^(\d{1,2})\s+(?:canciones\s+|songs\s+)?(?:de|del|by|from)\s+""").find(what.key)
            val wanted = if (few != null) {
                musicAbout(what.raw.substring(few.range.last + 1), MusicTarget.SHOW).copy(count = few.groupValues[1].toInt().coerceIn(1, PlaylistCommandParser.MAX_TRACKS))
            } else {
                shown(single(what, context.copy(question = null, hasResult = false, fromQueue = false, playlists = emptyList())))
            }
            ChatCommand.AddToPlaylist(wanted, playlist)
        }
    }

    private fun playlistOrder(phrase: ChatPhrase, context: ChatContext): ChatCommand? {
        playlistEdit(phrase, context)?.let { return it }
        phrase.capture(nameIt)?.let { return ChatCommand.NameIt(it.replaceFirstChar(Char::uppercase)) }
        if (phrase.matches(saveQueue)) return ChatCommand.SaveQueue(PlaylistCommandParser.nameIn(phrase.raw))
        val command = PlaylistCommandParser.parse(phrase.raw)
        if (command.refersToCurrent) return ChatCommand.Save(command.playlist?.name)
        phrase.capture(addCurrentTo)?.let { return ChatCommand.AddCurrentToPlaylist(it) }
        if (phrase.matches(ownFavorites)) return ChatCommand.OwnPlaylist(null, targetOf(phrase, context, orPlay = true), fallback = null)
        return phrase.capture(ownPlaylist)?.takeUnless { SmartLocalIntentParser.isDescriptive(it) && !phrase.key.contains(" mi ") && !phrase.key.startsWith("mi ") }
            ?.let { name ->
                val target = targetOf(phrase, context, orPlay = true)
                ChatCommand.OwnPlaylist(name, target, fallback = musicAbout(name, target))
            }
    }

    // ── Cola ─────────────────────────────────────────────────────────────────

    private fun addToQueue(phrase: ChatPhrase, howMany: Int?): ChatCommand? {
        phrase.find(laterStart)?.let { return music(phrase.from(it.range.last + 1), playlist = null, howMany, MusicTarget.QUEUE) }
        val destination = phrase.find(toQueueEnd) ?: phrase.find(laterEnd)
        val adds = phrase.find(addLead)
        if (destination == null && adds == null) return null
        val body = if (destination != null) phrase.until(destination.range.first) else phrase
        if (body.matches(moreSongs)) return ChatCommand.More(howMany, toQueue = true)
        val lead = body.find(addLead) ?: body.find(putLead) ?: body.find(askLead)
        val request = if (lead != null) body.from(lead.range.last + 1) else body
        return music(request, playlist = null, howMany, MusicTarget.QUEUE)
    }

    private fun removal(phrase: ChatPhrase): ChatCommand? {
        val match = phrase.find(removeFrom) ?: return null
        val who = phrase.capture(removeFrom) ?: return null
        return ChatCommand.Remove(who, fromQueue = match.groups[2] != null)
    }

    private fun refinement(phrase: ChatPhrase, context: ChatContext): ChatCommand? {
        if (phrase.matches(moreSongs)) return ChatCommand.More(countIn(phrase), toQueue = false)
        val key = phrase.key
        val kind = quickRefinements.firstOrNull { it.second.matches(key) }?.first
        if (kind != null) return ChatCommand.Refine(phrase.raw, kind)
        if (phrase.matches(startsSoft)) return ChatCommand.Refine(phrase.raw, null)
        if (phrase.key.startsWith("solo ") && SmartLocalIntentParser.isDescriptive(phrase.raw)) return ChatCommand.Refine(phrase.raw, null)
        // "Más Queen": con mayúscula es alguien; "más variado", cómo.
        phrase.capture(Regex("""^(?:mas|more)\s+(.+)$"""))?.takeIf { it[0].isUpperCase() && namesIn(ChatPhrase(it)).isNotEmpty() }?.let { return musicAbout(it, defaultTarget(context)) }
        if (phrase.matches(tooSlow)) return ChatCommand.Refine(phrase.raw, SessionRefinement.MORE_ENERGY)
        if (phrase.matches(tooMuch)) return ChatCommand.Refine(phrase.raw, SessionRefinement.CALMER)
        // "Quita a Maná" se resuelve sacando sus canciones, sin rehacer lo demás.
        if (phrase.matches(removeFrom)) return null
        // "Más de Queen" ya dice a quién: es otra petición.
        phrase.find(moreOf)?.let { if (namesIn(phrase.from(it.range.last + 1)).isNotEmpty()) return null }
        return if (FollowUpDetector.isFollowUp(phrase.raw)) ChatCommand.Refine(phrase.raw, null) else null
    }

    private const val TOO = """^(?:(?:esta[ns]?|es|son|suenan?|its?|it'?s|they'?re)\s+)?(?:muy|demasiado|bien|too|so)\s+"""
    private val tooSlow = Regex("""$TOO(?:lent|trist|aburrid|tranquil|depre|slow|sad|boring)\w*$|^$REMOVE\s+(?:las|los)\s+(?:mas\s+|muy\s+)?(?:lent|trist|aburrid|tranquil)\w*$""")
    private val tooMuch = Regex("""$TOO(?:ruidos|movid|intens|rapid|acelerad|pesad|loud|fast|heavy|intense)\w*$|^$REMOVE\s+(?:las|los)\s+(?:mas\s+|muy\s+)?(?:ruidos|movid|intens|rapid|pesad)\w*$|^mas\s+despacio$""")
    private val quickRefinements = run {
        val lead = """^(?:(?:pon(?:me|la|las)?|hazl[ao]s?|que\s+sean?|quiero|algo|make\s+it)\s+)*(?:un\s+poco\s+)?"""
        val nouns = """(?:(?:canciones|musica|cosas|songs|music)\s+)?"""
        listOf(
            SessionRefinement.MORE_ENERGY to
                """(?:mas|con\s+mas|more|sube(?:le)?(?:\s+(?:a|el|la))?)\s+$nouns(?:movid[oa]s?|ritmo|energia|animad[oa]s?|intens[oa]s?|fuertes?|rapid[oa]s?|energy|upbeat|energetic)$""",
            SessionRefinement.CALMER to
                """(?:(?:mas|more)\s+$nouns(?:tranquil[oa]s?|calmad[oa]s?|suaves?|lent[oa]s?|relajad[oa]s?|chill|mellow)|(?:baja(?:le)?(?:\s+(?:a|el|la))?|menos|less)\s+(?:ritmo|energia|intensidad|intens[oa]s?|energy)|calmer)$""",
            SessionRefinement.MORE_NEW to
                """(?:(?:mas|algo|more)\s+$nouns(?:nuev[oa]s?|desconocid[oa]s?|new)|(?:mas\s+)?(?:para\s+)?descubrir(?:\s+(?:mas|algo\s+nuevo|musica\s+nueva))?|discover(?:\s+more)?|something\s+new)$""",
            SessionRefinement.MORE_FAMILIAR to
                """(?:mas\s+(?:de\s+lo\s+mio|a\s+mi\s+gusto|conocidas?|familiares?|de\s+mis\s+(?:gustos|artistas))|more\s+(?:familiar|of\s+my\s+taste))$""",
        ).map { (kind, body) -> kind to Regex(lead + body) }
    }

    // ── Música ───────────────────────────────────────────────────────────────

    private fun music(
        request: ChatPhrase,
        playlist: com.soundly.ai.PlaylistRequest?,
        howMany: Int?,
        target: MusicTarget,
    ): ChatCommand {
        request.find(album)?.let { match ->
            val text = checkNotNull(request.capture(album, 4))
            return ChatCommand.Album(
                text = text,
                mayBeArtist = match.groups[3] != null,
                latest = match.groups[1] != null || match.groups[2] != null,
                target = target,
                playlist = playlist,
            )
        }
        if (playlist == null) request.capture(song)?.let { text ->
            // "Una canción de Queen" pide algo suyo; "la canción Bohemian Rhapsody", esa.
            val byArtist = Regex("""^(?:de|del|by|from)\s+(.+)$""")
            val phrase = ChatPhrase(text)
            return phrase.capture(byArtist)?.let { musicAbout(it, target).copy(count = 1) } ?: ChatCommand.SingleSong(text, target)
        }
        val lead = request.find(putLead) ?: request.find(askLead)
        val wanted = strip(if (lead != null) request.from(lead.range.last + 1) else request)
        if (wanted.matches(comparison)) return ChatCommand.Music(wanted.raw, target = target, playlist = playlist, count = howMany)

        if (wanted.matches(startsSoft)) return ChatCommand.Music(wanted.raw, target = target, playlist = playlist, count = howMany)
        wanted.find(someOf)?.let { return musicAbout(wanted.from(it.range.last + 1).raw, target).copy(playlist = playlist, count = howMany) }
        wanted.find(oneOf)?.let { return musicAbout(wanted.from(it.range.last + 1).raw, target).copy(count = 1) }
        val start = wanted.find(subjectHead)?.range?.last?.plus(1) ?: 0
        val afterHead = ChatPhrase(wanted.raw.substring(start))
        val end = afterHead.find(subjectTail)?.range?.first ?: afterHead.raw.length
        val subject = afterHead.until(end)
        // "Tú sin mí" es un título: ahí "sin mí" no quita nada.
        if (start == 0 && end < afterHead.raw.length && subject.matches(pronoun)) {
            return ChatCommand.Music(wanted.raw, names = listOf(wanted.raw), subject = wanted.raw, target = target, playlist = playlist, count = howMany)
        }
        val rest = (wanted.raw.substring(0, start) + " " + afterHead.raw.substring(end)).trim()
        return ChatCommand.Music(
            request = ChatDuration.inDigits(wanted.raw),
            names = namesIn(subject),
            subject = subject.raw,
            rest = rest,
            target = target,
            playlist = playlist,
            count = howMany,
        )
    }

    private fun musicAbout(name: String, target: MusicTarget): ChatCommand.Music =
        ChatCommand.Music(request = name, names = namesIn(ChatPhrase(name)), subject = name, target = target)

    fun namesIn(text: String): List<String> = namesIn(ChatPhrase(text))

    /** Nombres propios que podrían ser artistas; "rock" o "los 80" no lo son. */
    private fun namesIn(subject: ChatPhrase): List<String> {
        // "Música en vivo" y "sonidos de lluvia" dicen qué se quiere, no quién lo hace.
        if (subject.matches(genericNoun)) return emptyList()
        val names = ArrayList<String>()
        var from = 0
        fun take(until: Int) {
            val piece = ChatPhrase(subject.raw.substring(from, until).trim())
            val start = piece.find(nameFiller)?.range?.last?.plus(1) ?: 0
            val name = piece.from(start).raw
            if (name.length in 2..60 && !ChatDuration.startsWithLength(ChatPhrase.fold(name)) && !SmartLocalIntentParser.isDescriptive(name)) names += name
        }
        for (link in nameLink.findAll(subject.key)) {
            take(link.range.first)
            from = link.range.last + 1
        }
        take(subject.raw.length)
        return names.distinctBy { ChatPhrase.fold(it) }.take(MAX_NAMES)
    }

    private fun countIn(phrase: ChatPhrase): Int? = when {
        phrase.matches(oneMore) -> 1
        else -> phrase.find(count)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, PlaylistCommandParser.MAX_TRACKS)
    }

    private fun defaultTarget(context: ChatContext) = if (context.fromQueue) MusicTarget.UP_NEXT else MusicTarget.SHOW

    private fun targetOf(phrase: ChatPhrase, context: ChatContext, isPlaylist: Boolean = false, orPlay: Boolean = false): MusicTarget = when {
        phrase.matches(startNow) -> MusicTarget.PLAY
        isPlaylist && phrase.find(putLead) == null -> MusicTarget.SHOW
        // Desde la cola, "pon algo de Queen" cambia lo que viene y deja acabar lo que suena.
        context.fromQueue -> MusicTarget.UP_NEXT
        orPlay || phrase.find(putLead) != null -> MusicTarget.PLAY
        else -> MusicTarget.SHOW
    }

    private const val MAX_NAMES = 6
    private const val SEEK_A_BIT = 15
}
