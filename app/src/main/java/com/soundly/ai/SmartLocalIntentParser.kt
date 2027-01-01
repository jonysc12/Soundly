package com.soundly.ai

import com.soundly.data.repository.LocalTasteProfile
import com.soundly.data.repository.MoodFilterKind
import com.soundly.data.model.Song
import java.util.Locale

/**
 * Analizador local bilingüe (ES/EN) 100 % determinista, sin descargas (0 MB) y < 5 ms.
 *
 * Cumple dos funciones:
 * 1. Motor instantáneo en dispositivos sin Gemini Nano / AICore o en segundo plano.
 * 2. Fallback y saneador garantizado cuando el modelo generativo falla o devuelve salida parcial.
 */
object SmartLocalIntentParser {

    private data class GenreMatch(
        val label: String,
        val searchTerm: String,
        val keywords: List<String>,
        val defaultMood: MoodFilterKind,
        val baseEnergy: Float,
    )

    private val genres = listOf(
        GenreMatch("Rock", "rock", listOf("rock", "indie rock", "alt rock", "rock alternativo", "metal", "punk", "grunge"), MoodFilterKind.ENERGIZE, 0.72f),
        GenreMatch("Indie", "indie", listOf("indie", "alternativo", "alternative", "dream pop", "shoegaze"), MoodFilterKind.COMMUTE, 0.52f),
        GenreMatch("Pop", "pop", listOf("pop", "synthpop", "electropop", "kpop", "k-pop", "jpop"), MoodFilterKind.FEEL_GOOD, 0.66f),
        GenreMatch("Electrónica", "electronic", listOf("electronica", "electronic", "edm", "house", "techno", "synthwave", "retrowave", "trance", "dnb", "drum and bass", "dubstep"), MoodFilterKind.PARTY, 0.80f),
        GenreMatch("Lo-Fi", "lofi", listOf("lofi", "lo-fi", "chillhop", "beats", "ambient"), MoodFilterKind.FOCUS, 0.32f),
        GenreMatch("Jazz / Soul", "jazz soul", listOf("jazz", "soul", "bossa", "r&b", "rnb", "funk", "blues"), MoodFilterKind.RELAX, 0.44f),
        GenreMatch("Hip-Hop / Rap", "hip hop rap", listOf("rap", "hip hop", "hip-hop", "trap", "boom bap"), MoodFilterKind.ENERGIZE, 0.74f),
        GenreMatch("Reggaetón / Urbano", "reggaeton", listOf("reggaeton", "regueton", "perreo", "urbano", "dembow"), MoodFilterKind.PARTY, 0.84f),
        GenreMatch("Acústico / Folk", "acoustic", listOf("acustico", "acustica", "acoustic", "folk", "piano", "guitarra", "clasica", "classical"), MoodFilterKind.RELAX, 0.30f),
        GenreMatch("Cumbia / Salsa / Latino", "latino", listOf("salsa", "cumbia", "bachata", "regional", "corridos", "boleros", "baladas", "balada"), MoodFilterKind.ROMANCE, 0.58f),
    )

    private val excludePhraseRegex = Regex(
        """\b(?:sin|excepto|menos|nada de|without|except|no)\s+(.+?)(?=(?:[,;.\n]|\b(?:sin|excepto|menos|nada de|without|except|tipo|parecido|parecida|similar|como|estilo|para|con|pero|que|donde|mientras|for|with|but)\b|$))""",
        RegexOption.IGNORE_CASE,
    )

    private val referenceArtistRegex = Regex(
        """\b(?:tipo|parecido a|parecida a|similar a|como|estilo|similar to|(?<!\bi )like|style of)\s+(.+?)(?=(?:[,;.\n]|\b(?:sin|excepto|menos|nada de|without|except|para|con|pero|que|donde|mientras|for|with|but|de noche|de dia)\b|$))""",
        RegexOption.IGNORE_CASE,
    )

    private val combiningMarks = Regex("\\p{Mn}+")

    private fun normalizeKeepingDelimiters(text: String): String {
        val decomposed = java.text.Normalizer.normalize(text.trim(), java.text.Normalizer.Form.NFD)
        return combiningMarks.replace(decomposed, "")
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{N}\s,;.&\-'/]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private val durationMinutesRegex = Regex("""\b(\d{1,3})\s*(?:min|mins|minuto|minutos|minutes)\b""")
    private val durationHoursRegex = Regex("""\b(\d(?:[.,]\d)?)\s*(?:h|hr|hrs|hora|horas|hour|hours)\b""")

    private val knownGenreStopwords = setOf(
        "reggaeton", "regueton", "perreo", "trap", "rap", "rock", "pop", "metal", "jazz",
        "electronica", "electronic", "edm", "salsa", "cumbia", "bachata", "corridos",
        "baladas", "banda", "kpop", "k-pop", "country", "techno", "house", "indie",
        "triste", "tristes", "sad", "lento", "lenta", "lentos", "slow", "ruido",
        "letra", "letras", "voz", "voces", "cantar", "vocals", "lyrics", "singing",
    )

    fun parseSessionPlan(
        prompt: String,
        tasteProfile: LocalTasteProfile = LocalTasteProfile(),
        settings: SoundlyAiSettings = SoundlyAiSettings(),
        curveOverride: EnergyCurveKind = EnergyCurveKind.AUTO,
        spanish: Boolean = true,
        /** Artistas pedidos y ya comprobados en el catálogo: la sesión es solo de ellos. */
        artists: List<String> = emptyList(),
    ): SessionArcPlan {
        val command = PlaylistCommandParser.parse(prompt)
        val raw = command.musicRequest
        val norm = NaturalLanguageQueryDetector.normalize(raw)
        val normWithDelims = normalizeKeepingDelimiters(raw)

        val exclusions = extractExclusions(normWithDelims)
        val instrumentalOnly = detectInstrumentalOnly(norm, exclusions.keywords)
        // Lo que se pide quitar no describe lo que se quiere: "nada triste" no es una petición triste.
        val wanted = NaturalLanguageQueryDetector.normalize(excludePhraseRegex.replace(normWithDelims, " , "))
        val similarTo = if (artists.isEmpty()) extractReferenceArtists(raw, normWithDelims) else emptyList()
        val named = artists.ifEmpty { findNamedArtists(wanted, tasteProfile, exclusions.artists, similarTo) }
        val referenceArtists = (similarTo + named).distinctBy { it.lowercase(Locale.ROOT) }.take(if (artists.isEmpty()) 3 else artists.size)
        val strictReference = artists.isNotEmpty() ||
            similarTo.isEmpty() && named.isNotEmpty() && !containsAny(norm, "parecid", "similar", "tipo", "like")
        val languageHint = detectLanguageHint(norm)
        val detectedGenres = genres.filter { genre ->
            val excludedHit = genre.keywords.any { kw -> kw in exclusions.keywords }
            !excludedHit && genre.keywords.any { kw -> containsWordOrPhrase(wanted, kw) }
        }

        // Sin un ambiente explícito no se inventa ninguno: suponerlo por la hora llenaba la noche de "chill".
        val requestedMood = detectMood(wanted)
        val moodRequested = requestedMood != null || instrumentalOnly
        val detectedMood = requestedMood ?: detectedGenres.firstOrNull()?.defaultMood ?: MoodFilterKind.ALL
        val audioScope = FunctionalAudioFilter.scopeOf(norm, instrumentalOnly)
        val curve = if (curveOverride != EnergyCurveKind.AUTO) {
            curveOverride
        } else {
            detectEnergyCurve(norm, detectedMood)
        }
        val targetTrackCount = command.trackCount ?: estimateTrackCount(norm, curve, isPlaylist = command.playlist != null)
        val discoveryRatio = adjustDiscoveryRatio(norm, settings.discoveryBalance.discoveryRatio)

        val topProfileArtists = if (settings.useTasteProfile && tasteProfile.hasPersonalData) {
            tasteProfile.topArtistsRanked.filterNot { artist ->
                exclusions.artists.any { ex -> artist.contains(ex, ignoreCase = true) || ex.contains(artist, ignoreCase = true) }
            }.take(4)
        } else {
            emptyList()
        }

        val nothingElse = !moodRequested && detectedGenres.isEmpty() && referenceArtists.isEmpty() && languageHint == null
        val topic = if (nothingElse) extractTopic(normWithDelims, exclusions) else null
        val curveRequested = curve != EnergyCurveKind.STEADY && curve != EnergyCurveKind.AUTO

        val phases = buildPhases(
            request = PhaseRequest(
                spanish = spanish,
                topic = topic,
                // La propia frase es la mejor búsqueda si es corta y no pide quitar nada.
                phrase = norm.takeIf { artists.isEmpty() && !nothingElse && exclusions.isEmpty && it.split(' ').size in 2..7 && !asksForTaste(it) },
                tasteOnly = nothingElse && topic == null && !curveRequested,
                strictReference = strictReference,
            ),
            mood = detectedMood,
            curve = curve,
            totalTracks = targetTrackCount,
            detectedGenres = detectedGenres,
            referenceArtists = referenceArtists,
            profileArtists = topProfileArtists,
            instrumentalOnly = instrumentalOnly,
            languageHint = languageHint,
        )

        val title = buildSessionTitle(
            raw = raw,
            mood = detectedMood,
            curve = curve,
            detectedGenres = detectedGenres,
            referenceArtists = referenceArtists,
            instrumentalOnly = instrumentalOnly,
            topic = topic,
            strictReference = strictReference,
        )
        val subtitle = buildSessionSubtitle(
            curve = curve,
            exclusions = exclusions,
            instrumentalOnly = instrumentalOnly,
            languageHint = languageHint,
            referenceArtists = referenceArtists,
        )

        val shouldEnableCrossmix = settings.autoCrossmixArc || curve != EnergyCurveKind.STEADY

        return SessionArcPlan(
            title = title,
            subtitle = subtitle,
            curve = curve,
            phases = phases,
            excludedArtists = exclusions.artists,
            excludedKeywords = exclusions.keywords,
            referenceArtists = referenceArtists,
            instrumentalOnly = instrumentalOnly,
            languageHint = languageHint,
            discoveryRatio = discoveryRatio,
            enableCrossmix = shouldEnableCrossmix,
            engineSource = AiEngineSource.SMART_LOCAL,
            originalPrompt = prompt.trim(),
            moodRequested = moodRequested || curveRequested,
            audioScope = audioScope,
            playlist = command.playlist,
            strictReference = strictReference,
            topic = topic,
            excludedGenres = exclusions.genres,
        )
    }

    /**
     * Ajusta una sesión ya armada sin volver a interpretar la petición: cambia cuánto pesa lo
     * conocido o sube y baja la energía de todas las fases.
     */
    fun refine(
        plan: SessionArcPlan,
        refinement: SessionRefinement,
        tasteProfile: LocalTasteProfile,
        spanish: Boolean = true,
    ): SessionArcPlan = when (refinement) {
        SessionRefinement.MORE_FAMILIAR -> plan.copy(discoveryRatio = 0.10f)
        SessionRefinement.MORE_NEW -> plan.copy(discoveryRatio = 0.90f)
        SessionRefinement.MORE_ENERGY -> plan.shiftEnergy(0.22f, MoodFilterKind.ENERGIZE, tasteProfile, spanish)
        SessionRefinement.CALMER -> plan.shiftEnergy(-0.22f, MoodFilterKind.RELAX, tasteProfile, spanish)
    }

    private fun SessionArcPlan.shiftEnergy(
        delta: Float,
        mood: MoodFilterKind,
        profile: LocalTasteProfile,
        spanish: Boolean,
    ): SessionArcPlan {
        val word = moodQueryToken(mood, spanish)
        // Se busca en torno a lo que ya define la sesión; si no hay nada, en torno a sus artistas.
        val anchors = (referenceArtists + listOfNotNull(topic) + phases.flatMap { it.queries }.take(1))
            .ifEmpty { profile.topArtistsRanked.take(3) }
        val queries = (anchors.map { "$it $word" } + if (anchors.isEmpty()) listOf(moodSongsQuery(mood, "", spanish)) else emptyList())
            .distinct()
            .take(3)
        return copy(
            moodRequested = true,
            phases = phases.map { phase ->
                phase.copy(
                    mood = mood,
                    targetEnergy = (phase.targetEnergy + delta).coerceIn(0.15f, 0.95f),
                    minBpm = null,
                    maxBpm = null,
                    queries = queries,
                )
            },
        )
    }

    /** Construye un plan de ajuste para "Dirigir cola" a partir de la canción actual y la acción elegida. */
    fun buildQueueDirectionPlan(
        preset: QueueDirectionPreset,
        customPrompt: String,
        currentSong: Song?,
        tasteProfile: LocalTasteProfile,
        settings: SoundlyAiSettings,
        spanish: Boolean = true,
    ): SessionArcPlan {
        val currentArtist = currentSong?.artist?.trim().orEmpty()
        val currentTitle = currentSong?.title?.trim().orEmpty()

        if (preset == QueueDirectionPreset.CUSTOM && customPrompt.isNotBlank()) {
            val base = parseSessionPlan(
                prompt = customPrompt,
                tasteProfile = tasteProfile,
                settings = settings,
                spanish = spanish,
            )
            // Si el usuario no especificó referencia pero hay pista sonando, usar su contexto suave.
            return if (base.referenceArtists.isEmpty() && currentArtist.isNotBlank() &&
                !base.excludedArtists.any { currentArtist.contains(it, ignoreCase = true) }
            ) {
                base.copy(
                    phases = base.phases.mapIndexed { idx, phase ->
                        if (idx == 0 && phase.queries.size < 3) {
                            phase.copy(queries = (phase.queries + "$currentArtist ${moodQueryToken(phase.mood, spanish)}".trim()).distinct())
                        } else {
                            phase
                        }
                    }
                )
            } else {
                base
            }
        }

        return when (preset) {
            QueueDirectionPreset.CALM_DOWN -> SessionArcPlan(
                title = "Bajar revoluciones",
                subtitle = if (currentArtist.isNotBlank()) "Transición suave desde $currentArtist" else "Sesión tranquila y progresiva",
                curve = EnergyCurveKind.WIND_DOWN,
                phases = listOf(
                    SessionPhase(
                        name = "Transición suave",
                        mood = MoodFilterKind.RELAX,
                        targetEnergy = 0.45f,
                        minBpm = 80,
                        maxBpm = 108,
                        queries = listOfNotNull(
                            currentArtist.takeIf { it.isNotBlank() }?.let { "$it ${moodQueryToken(MoodFilterKind.RELAX, spanish)}" },
                            moodSongsQuery(MoodFilterKind.RELAX, "", spanish),
                        ),
                        trackCount = 5,
                    ),
                    SessionPhase(
                        name = "Calma profunda",
                        mood = MoodFilterKind.RELAX,
                        targetEnergy = 0.25f,
                        minBpm = 62,
                        maxBpm = 90,
                        queries = listOf(if (spanish) "baladas acústicas" else "acoustic ballads"),
                        trackCount = 5,
                    ),
                ),
                discoveryRatio = settings.discoveryBalance.discoveryRatio,
                enableCrossmix = settings.autoCrossmixArc,
                engineSource = AiEngineSource.SMART_LOCAL,
                originalPrompt = "Bajar intensidad",
            )

            QueueDirectionPreset.BOOST_ENERGY -> SessionArcPlan(
                title = "Subir la energía",
                subtitle = if (currentArtist.isNotBlank()) "Más ritmo siguiendo la línea de $currentArtist" else "Subida progresiva de ritmo",
                curve = EnergyCurveKind.BUILD_UP,
                phases = listOf(
                    SessionPhase(
                        name = "Impulso",
                        mood = MoodFilterKind.ENERGIZE,
                        targetEnergy = 0.72f,
                        minBpm = 112,
                        maxBpm = 128,
                        queries = listOfNotNull(
                            currentArtist.takeIf { it.isNotBlank() }?.let { "$it ${moodQueryToken(MoodFilterKind.ENERGIZE, spanish)}" },
                            moodSongsQuery(MoodFilterKind.ENERGIZE, "", spanish),
                        ),
                        trackCount = 5,
                    ),
                    SessionPhase(
                        name = "Máxima energía",
                        mood = MoodFilterKind.PARTY,
                        targetEnergy = 0.88f,
                        minBpm = 122,
                        maxBpm = 145,
                        queries = listOf(moodSongsQuery(MoodFilterKind.PARTY, "", spanish)),
                        trackCount = 5,
                    ),
                ),
                discoveryRatio = settings.discoveryBalance.discoveryRatio,
                enableCrossmix = settings.autoCrossmixArc,
                engineSource = AiEngineSource.SMART_LOCAL,
                originalPrompt = "Subir energía",
            )

            // Sin búsquedas: lo nuevo sale de la radio de lo que suena y de la de sus favoritas.
            QueueDirectionPreset.DISCOVER_NEW -> {
                SessionArcPlan(
                    title = "Descubrir joyas nuevas",
                    subtitle = if (currentTitle.isNotBlank()) "Misma vibra que $currentTitle, voces nuevas" else "Selección de descubrimiento",
                    curve = EnergyCurveKind.STEADY,
                    phases = listOf(
                        SessionPhase(
                            name = "Nuevos horizontes",
                            mood = MoodFilterKind.COMMUTE,
                            targetEnergy = tasteProfile.targetVibe?.energy ?: 0.58f,
                            queries = emptyList(),
                            trackCount = 12,
                        ),
                    ),
                    excludedArtists = listOfNotNull(currentArtist.takeIf { it.isNotBlank() }),
                    moodRequested = false,
                    discoveryRatio = 0.90f,
                    enableCrossmix = settings.autoCrossmixArc,
                    engineSource = AiEngineSource.SMART_LOCAL,
                    originalPrompt = "Descubrir artistas nuevos",
                )
            }

            QueueDirectionPreset.SKIP_ARTIST -> {
                val excluded = listOfNotNull(currentArtist.takeIf { it.isNotBlank() })
                SessionArcPlan(
                    title = if (currentArtist.isNotBlank()) "Sin $currentArtist" else "Cambiar de artistas",
                    subtitle = "Renovando las siguientes pistas sin repetir artista",
                    curve = EnergyCurveKind.STEADY,
                    phases = listOf(
                        SessionPhase(
                            name = "Cambio de aire",
                            mood = MoodFilterKind.FEEL_GOOD,
                            targetEnergy = tasteProfile.targetVibe?.energy ?: 0.60f,
                            queries = emptyList(),
                            trackCount = 12,
                        ),
                    ),
                    excludedArtists = excluded,
                    moodRequested = false,
                    discoveryRatio = maxOf(settings.discoveryBalance.discoveryRatio, 0.55f),
                    enableCrossmix = settings.autoCrossmixArc,
                    engineSource = AiEngineSource.SMART_LOCAL,
                    originalPrompt = if (currentArtist.isNotBlank()) "Sin $currentArtist" else "Cambiar de artistas",
                )
            }

            QueueDirectionPreset.CUSTOM -> parseSessionPlan(
                prompt = customPrompt,
                tasteProfile = tasteProfile,
                settings = settings,
                spanish = spanish,
            )
        }
    }

    /** Aplica lo que la persona dijo que no quiere oír, salvo que ahora mismo lo esté pidiendo. */
    fun avoiding(plan: SessionArcPlan, terms: List<String>): SessionArcPlan {
        val asked = NaturalLanguageQueryDetector.normalize((listOf(plan.originalPrompt) + plan.referenceArtists).joinToString(" "))
        val pending = terms.filterNot { containsWordOrPhrase(asked, it) }.map { extractExclusions("sin " + normalizeKeepingDelimiters(it)) }
        if (pending.isEmpty()) return plan
        return plan.copy(
            excludedArtists = (plan.excludedArtists + pending.flatMap { it.artists }).distinct(),
            excludedKeywords = (plan.excludedKeywords + pending.flatMap { it.keywords }).distinct(),
            excludedGenres = (plan.excludedGenres + pending.flatMap { it.genres }).distinct(),
        )
    }

    private data class ExtractedExclusions(
        val artists: List<String>,
        val keywords: List<String>,
        val genres: List<String>,
    ) {
        val isEmpty: Boolean get() = artists.isEmpty() && keywords.isEmpty()
    }

    private fun extractExclusions(normWithDelims: String): ExtractedExclusions {
        val artists = LinkedHashSet<String>()
        val keywords = LinkedHashSet<String>()
        val excludedGenres = LinkedHashSet<String>()
        for (match in excludePhraseRegex.findAll(normWithDelims)) {
            val rawChunk = match.groupValues[1].trim()
            val parts = rawChunk.split(Regex("""\s*,\s*|\s+(?:y|ni|and|or)\s+"""))
                .map { it.trim().trimEnd(',', ';', '.') }
                .filter { it.length >= 2 }
            for (part in parts) {
                val cleaned = part.removePrefix("el ").removePrefix("la ").removePrefix("los ").removePrefix("las ").trim()
                if (cleaned.length < 2) continue
                if (cleaned in knownGenreStopwords || genres.any { g -> g.keywords.any { it == cleaned } }) {
                    keywords += cleaned
                    if (genres.any { g -> cleaned in g.keywords }) excludedGenres += cleaned
                    if (cleaned == "regueton") keywords += "reggaeton"
                    if (cleaned == "reggaeton") keywords += "regueton"
                } else {
                    artists += cleaned
                    keywords += cleaned
                }
            }
        }
        return ExtractedExclusions(artists.toList(), keywords.toList(), excludedGenres.toList())
    }

    private fun detectInstrumentalOnly(norm: String, excludedKeywords: List<String>): Boolean {
        val markers = listOf("instrumental", "sin letra", "sin voz", "sin voces", "sin cantar", "no vocals", "without vocals", "no lyrics", "without lyrics")
        return markers.any { norm.contains(it) } || excludedKeywords.any { it in setOf("letra", "letras", "voz", "voces", "vocals", "lyrics") }
    }

    private fun extractReferenceArtists(raw: String, normWithDelims: String): List<String> {
        val found = LinkedHashSet<String>()
        for (match in referenceArtistRegex.findAll(normWithDelims)) {
            val candidate = match.groupValues[1]
                .trim()
                .trimEnd(',', ';', '.')
                .removePrefix("el ")
                .removePrefix("la ")
                .trim()
            if (candidate.length in 2..32 && candidate !in knownGenreStopwords && !candidate.split(' ').all { it in emptyWords }) {
                val startIdx = raw.lowercase(Locale.ROOT).indexOf(candidate)
                val display = if (startIdx >= 0 && startIdx + candidate.length <= raw.length) {
                    raw.substring(startIdx, startIdx + candidate.length).trim()
                } else {
                    candidate.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase(Locale.ROOT) } }
                }
                found += display
            }
        }
        return found.take(3).toList()
    }

    private fun detectLanguageHint(norm: String): String? = when {
        norm.contains("en espanol") || norm.contains("spanish") || norm.contains("latino") -> "español"
        norm.contains("en ingles") || norm.contains("english") -> "english"
        norm.contains("japones") || norm.contains("japanese") || norm.contains("anime") -> "japanese"
        norm.contains("coreano") || norm.contains("korean") || norm.contains("kpop") || norm.contains("k-pop") -> "korean"
        norm.contains("frances") || norm.contains("french") -> "french"
        norm.contains("portugues") || norm.contains("brazil") || norm.contains("brasil") -> "portuguese"
        else -> null
    }

    private fun detectMood(norm: String): MoodFilterKind? = when {
        containsAny(norm, "dormir", "sleep", "sueno", "insomnio", "lullaby", "meditar") -> MoodFilterKind.SLEEP
        containsAny(norm, "entrenar", "gym", "gimnasio", "correr", "running", "workout", "cardio", "pesas", "ejercicio") -> MoodFilterKind.WORKOUT
        containsAny(norm, "fiesta", "party", "previa", "antro", "club", "bailar", "dance", "perreo") -> MoodFilterKind.PARTY
        containsAny(norm, "estudiar", "study", "programar", "coding", "concentrar", "focus", "trabajar", "work", "leer", "lectura") -> MoodFilterKind.FOCUS
        containsAny(norm, "triste", "tristes", "sad", "llorar", "desamor", "melancol", "nostalg", "soledad", "alone", "heartbreak") -> MoodFilterKind.SAD
        containsAny(norm, "amor", "romance", "romantic", "enamor", "cena romantica", "pareja", "love songs", "in love") -> MoodFilterKind.ROMANCE
        containsAny(norm, "manejar", "conducir", "driving", "carretera", "road", "viaje", "camino", "commute", "noche", "late night") -> MoodFilterKind.COMMUTE
        containsAny(norm, "relaj", "chill", "tranquil", "suave", "calma", "descans", "cafe", "lluvia", "rain") -> MoodFilterKind.RELAX
        containsAny(norm, "energia", "energize", "motivar", "motivacion", "arriba", "fuerte", "epico", "epica", "power", "boost", "movid", "intens", "ritmo") -> MoodFilterKind.ENERGIZE
        containsAny(norm, "alegre", "feliz", "happy", "verano", "summer", "buen rollo", "feel good", "de buenas", "levant", "animad", "animar", "cheer me up") -> MoodFilterKind.FEEL_GOOD
        else -> null
    }

    private fun detectEnergyCurve(norm: String, mood: MoodFilterKind): EnergyCurveKind = when {
        containsAny(norm, "arranca suave", "empiece suave", "empieza suave", "de chill a", "sube progresiv", "subiendo", "build up", "ramp up", "previa") ->
            EnergyCurveKind.BUILD_UP
        containsAny(norm, "calentamiento", "enfriamiento", "a la mitad", "mitad y relaja", "sube fuerte y relaja", "warm up", "cooldown", "entrenar", "correr", "workout", "gym", "cardio") ->
            EnergyCurveKind.WORKOUT_ARC
        containsAny(norm, "bajando", "bajar intensidad", "bajar revoluciones", "de mas a menos", "relajar al final", "wind down", "para dormir", "desconectar") ->
            EnergyCurveKind.WIND_DOWN
        mood == MoodFilterKind.SLEEP -> EnergyCurveKind.WIND_DOWN
        mood == MoodFilterKind.WORKOUT -> EnergyCurveKind.WORKOUT_ARC
        else -> EnergyCurveKind.STEADY
    }

    private fun estimateTrackCount(norm: String, curve: EnergyCurveKind, isPlaylist: Boolean): Int {
        durationMinutesRegex.find(norm)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { mins ->
            return (mins / 3.2f).toInt().coerceIn(8, PlaylistCommandParser.MAX_TRACKS)
        }
        durationHoursRegex.find(norm)?.groupValues?.getOrNull(1)?.replace(',', '.')?.toFloatOrNull()?.let { hrs ->
            return ((hrs * 60f) / 3.3f).toInt().coerceIn(10, PlaylistCommandParser.MAX_TRACKS)
        }
        if (isPlaylist) return 30
        return if (curve == EnergyCurveKind.STEADY || curve == EnergyCurveKind.AUTO) 20 else 18
    }

    private fun adjustDiscoveryRatio(norm: String, baseRatio: Float): Float = when {
        containsAny(norm, "descubrir", "nuevos", "nuevas", "discover", "algo nuevo", "sin repetir", "desconocid") ->
            maxOf(baseRatio, 0.80f)
        containsAny(norm, "mis favorit", "favoritas", "lo que escucho", "lo que mas escucho", "de siempre", "lo mio") ->
            minOf(baseRatio, 0.20f)
        else -> baseRatio
    }

    private data class PhaseRequest(
        val spanish: Boolean,
        val topic: String?,
        val phrase: String?,
        val tasteOnly: Boolean,
        val strictReference: Boolean,
    )

    private fun buildPhases(
        request: PhaseRequest,
        mood: MoodFilterKind,
        curve: EnergyCurveKind,
        totalTracks: Int,
        detectedGenres: List<GenreMatch>,
        referenceArtists: List<String>,
        profileArtists: List<String>,
        instrumentalOnly: Boolean,
        languageHint: String?,
    ): List<SessionPhase> {
        val genreTerms = detectedGenres.map { it.searchTerm }
        val language = when (languageHint) {
            null -> ""
            "español" -> if (request.spanish) "en español" else "spanish"
            else -> languageHint
        }

        /**
         * Búsquedas de playlists hechas por personas: así salen canciones de verdad y no pistas que
         * repiten "chill" en el título. Con artistas suyos, la playlist ya viene inclinada a su gusto.
         */
        fun composeQueries(phaseMood: MoodFilterKind, usePhrase: Boolean = false): List<String> {
            if (request.tasteOnly) return emptyList()
            val moodToken = if (instrumentalOnly) "instrumental" else moodQueryToken(phaseMood, request.spanish)
            val out = LinkedHashSet<String>()
            if (usePhrase) request.phrase?.let { out += it }
            request.topic?.let { out += it }

            referenceArtists.take(if (request.strictReference) 4 else 2).forEach { artist -> out += "$artist $moodToken".trim() }
            if (genreTerms.isNotEmpty()) {
                out += listOf(genreTerms.first(), language, moodToken).filter { it.isNotBlank() }.joinToString(" ")
                genreTerms.getOrNull(1)?.let { second -> out += "$second $language".trim() }
            } else if (request.topic == null && referenceArtists.isEmpty()) {
                out += moodSongsQuery(phaseMood, listOf(if (instrumentalOnly) "instrumental" else "", language).filter { it.isNotBlank() }.joinToString(" "), request.spanish)
            }
            if (!instrumentalOnly && !request.strictReference && request.topic == null && genreTerms.isEmpty() && moodToken.isNotBlank()) {
                profileArtists.take(2).forEach { artist -> out += "$artist $moodToken" }
            }
            return out.take(4).toList()
        }

        return when (curve) {
            EnergyCurveKind.WORKOUT_ARC -> {
                val warm = (totalTracks * 0.25f).toInt().coerceAtLeast(3)
                val cool = (totalTracks * 0.25f).toInt().coerceAtLeast(3)
                val peak = (totalTracks - warm - cool).coerceAtLeast(4)
                listOf(
                    SessionPhase(
                        name = "Calentamiento",
                        mood = MoodFilterKind.COMMUTE,
                        targetEnergy = 0.56f,
                        minBpm = 104,
                        maxBpm = 120,
                        queries = composeQueries(MoodFilterKind.FEEL_GOOD),
                        trackCount = warm,
                    ),
                    SessionPhase(
                        name = "Pico de intensidad",
                        mood = MoodFilterKind.WORKOUT,
                        targetEnergy = 0.88f,
                        minBpm = 124,
                        maxBpm = 152,
                        queries = composeQueries(MoodFilterKind.WORKOUT, usePhrase = true),
                        trackCount = peak,
                    ),
                    SessionPhase(
                        name = "Enfriamiento",
                        mood = MoodFilterKind.RELAX,
                        targetEnergy = 0.36f,
                        minBpm = 78,
                        maxBpm = 104,
                        queries = composeQueries(MoodFilterKind.RELAX),
                        trackCount = cool,
                    ),
                )
            }

            EnergyCurveKind.BUILD_UP -> {
                val part1 = (totalTracks * 0.30f).toInt().coerceAtLeast(3)
                val part2 = (totalTracks * 0.35f).toInt().coerceAtLeast(4)
                val part3 = (totalTracks - part1 - part2).coerceAtLeast(4)
                listOf(
                    SessionPhase(
                        name = "Arranque suave",
                        mood = MoodFilterKind.RELAX,
                        targetEnergy = 0.44f,
                        minBpm = 90,
                        maxBpm = 110,
                        queries = composeQueries(MoodFilterKind.RELAX),
                        trackCount = part1,
                    ),
                    SessionPhase(
                        name = "Tomando ritmo",
                        mood = MoodFilterKind.ENERGIZE,
                        targetEnergy = 0.68f,
                        minBpm = 112,
                        maxBpm = 126,
                        queries = composeQueries(MoodFilterKind.ENERGIZE),
                        trackCount = part2,
                    ),
                    SessionPhase(
                        name = "Clímax",
                        mood = MoodFilterKind.PARTY,
                        targetEnergy = 0.88f,
                        minBpm = 124,
                        maxBpm = 144,
                        queries = composeQueries(MoodFilterKind.PARTY, usePhrase = true),
                        trackCount = part3,
                    ),
                )
            }

            EnergyCurveKind.WIND_DOWN -> {
                val part1 = (totalTracks * 0.40f).toInt().coerceAtLeast(4)
                val part2 = (totalTracks - part1).coerceAtLeast(4)
                listOf(
                    SessionPhase(
                        name = "Desconexión",
                        mood = MoodFilterKind.RELAX,
                        targetEnergy = 0.42f,
                        minBpm = 80,
                        maxBpm = 102,
                        queries = composeQueries(MoodFilterKind.RELAX, usePhrase = true),
                        trackCount = part1,
                    ),
                    SessionPhase(
                        name = "Calma total",
                        mood = MoodFilterKind.SLEEP,
                        targetEnergy = 0.22f,
                        minBpm = 60,
                        maxBpm = 86,
                        queries = composeQueries(MoodFilterKind.SLEEP),
                        trackCount = part2,
                    ),
                )
            }

            EnergyCurveKind.STEADY, EnergyCurveKind.AUTO -> {
                val targetEnergy = when (mood) {
                    MoodFilterKind.SLEEP -> 0.22f
                    MoodFilterKind.RELAX -> 0.36f
                    MoodFilterKind.SAD -> 0.34f
                    MoodFilterKind.FOCUS -> 0.42f
                    MoodFilterKind.ROMANCE -> 0.48f
                    MoodFilterKind.COMMUTE -> 0.60f
                    MoodFilterKind.FEEL_GOOD -> 0.68f
                    MoodFilterKind.ENERGIZE -> 0.78f
                    MoodFilterKind.WORKOUT -> 0.84f
                    MoodFilterKind.PARTY -> 0.86f
                    MoodFilterKind.ALL -> 0.58f
                }
                // Una energía constante es una sola fase: partirla en dos solo añadía un rótulo vacío.
                listOf(
                    SessionPhase(
                        name = if (request.tasteOnly) "Para ti" else "Tu selección",
                        mood = mood,
                        targetEnergy = targetEnergy,
                        queries = composeQueries(mood, usePhrase = true),
                        trackCount = totalTracks,
                    ),
                )
            }
        }
    }

    private fun buildSessionTitle(
        raw: String,
        mood: MoodFilterKind,
        curve: EnergyCurveKind,
        detectedGenres: List<GenreMatch>,
        referenceArtists: List<String>,
        instrumentalOnly: Boolean,
        topic: String?,
        strictReference: Boolean,
    ): String {
        if (referenceArtists.isNotEmpty()) {
            val names = if (referenceArtists.size <= 2) {
                referenceArtists.joinToString(" y ")
            } else {
                referenceArtists.dropLast(1).joinToString(", ") + " y " + referenceArtists.last()
            }
            return if (strictReference) names else "En la onda de $names"
        }
        if (topic != null && topic.length <= 40) return topic.replaceFirstChar { it.uppercase(Locale.ROOT) }
        val genrePrefix = detectedGenres.firstOrNull()?.label
        val curveLabel = when (curve) {
            EnergyCurveKind.WORKOUT_ARC -> "Arco de energía"
            EnergyCurveKind.BUILD_UP -> "Subida progresiva"
            EnergyCurveKind.WIND_DOWN -> "Desconexión nocturna"
            else -> null
        }
        if (curveLabel != null && genrePrefix != null) return "$genrePrefix · $curveLabel"
        if (curveLabel != null) return curveLabel
        if (instrumentalOnly && genrePrefix != null) return "$genrePrefix instrumental"
        if (instrumentalOnly) return "Sesión instrumental"
        val moodLabel = when (mood) {
            MoodFilterKind.RELAX -> "Sesión Chill"
            MoodFilterKind.SLEEP -> "Modo Descanso"
            MoodFilterKind.ENERGIZE -> "Impulso de Energía"
            MoodFilterKind.SAD -> "Noche Melancólica"
            MoodFilterKind.ROMANCE -> "Vibra Romántica"
            MoodFilterKind.FEEL_GOOD -> "Buen Ritmo"
            MoodFilterKind.WORKOUT -> "Sesión Entrenamiento"
            MoodFilterKind.PARTY -> "Modo Fiesta"
            MoodFilterKind.COMMUTE -> "Ruta Nocturna"
            MoodFilterKind.FOCUS -> "Enfoque Profundo"
            MoodFilterKind.ALL -> "Hecha para ti"
        }
        val words = raw.trim().split(' ').size
        return when {
            mood == MoodFilterKind.ALL && genrePrefix == null -> moodLabel
            // "Rock en español" ya es un buen título; una frase larga, no.
            raw.length in 4..34 && words in 1..5 && !asksForTaste(NaturalLanguageQueryDetector.normalize(raw)) ->
                raw.replaceFirstChar { it.uppercase(Locale.ROOT) }
            genrePrefix != null -> genrePrefix
            else -> moodLabel
        }
    }

    private fun buildSessionSubtitle(
        curve: EnergyCurveKind,
        exclusions: ExtractedExclusions,
        instrumentalOnly: Boolean,
        languageHint: String?,
        referenceArtists: List<String>,
    ): String {
        val parts = mutableListOf<String>()
        when (curve) {
            EnergyCurveKind.WORKOUT_ARC -> parts += "Calentamiento → Pico → Enfriamiento"
            EnergyCurveKind.BUILD_UP -> parts += "Arranque suave → Clímax"
            EnergyCurveKind.WIND_DOWN -> parts += "Energía descendente"
            else -> Unit
        }
        if (instrumentalOnly) parts += "Sin voces"
        if (languageHint != null) parts += languageHint.replaceFirstChar { it.uppercase(Locale.ROOT) }
        if (referenceArtists.isNotEmpty()) parts += "Tipo ${referenceArtists.first()}"
        if (exclusions.keywords.isNotEmpty()) parts += "Sin ${exclusions.keywords.take(2).joinToString(", ")}"
        return parts.joinToString(" · ").ifEmpty { "Según lo que escuchas" }
    }

    /** Cómo nombra la gente ese ambiente en sus playlists, no cómo se titulan las pistas de relleno. */
    internal fun moodQueryToken(mood: MoodFilterKind, spanish: Boolean = true): String = when (mood) {
        MoodFilterKind.RELAX -> if (spanish) "tranquilas" else "mellow"
        MoodFilterKind.SLEEP -> if (spanish) "suaves" else "soft"
        MoodFilterKind.ENERGIZE -> if (spanish) "con energía" else "upbeat"
        MoodFilterKind.SAD -> if (spanish) "tristes" else "sad"
        MoodFilterKind.ROMANCE -> if (spanish) "románticas" else "romantic"
        MoodFilterKind.FEEL_GOOD -> if (spanish) "alegres" else "feel good"
        MoodFilterKind.WORKOUT -> if (spanish) "para entrenar" else "workout"
        MoodFilterKind.PARTY -> if (spanish) "para fiesta" else "party"
        MoodFilterKind.COMMUTE -> if (spanish) "para manejar" else "driving"
        MoodFilterKind.FOCUS -> if (spanish) "tranquilas" else "mellow"
        MoodFilterKind.ALL -> ""
    }

    private fun moodSongsQuery(mood: MoodFilterKind, qualifier: String, spanish: Boolean): String {
        val token = moodQueryToken(mood, spanish)
        val parts = if (spanish) listOf("canciones", token, qualifier) else listOf(token, qualifier, "songs")
        return parts.filter { it.isNotBlank() }.joinToString(" ")
    }

    private val tasteWords = Regex(
        """\b(?:guste|gusten|gusta|gustan|gustaria|gustos?|favorit\w*|recomiend\w*|sorprend\w*|para mi|lo mio|taste|surprise|recommend\w*|i like|i love|for me)\b""",
    )

    private fun asksForTaste(norm: String): Boolean = tasteWords.containsMatchIn(norm)

    /** Palabras de la petición que no dicen qué música se quiere. */
    private val emptyWords = setOf(
        "a", "ahora", "al", "algo", "algun", "alguna", "algunas", "algunos", "arma", "armame", "asi", "ayer", "buen",
        "buena", "buenas", "bueno", "buenos", "cancion", "canciones", "chida", "chidas", "chido", "como", "con", "crea", "creame",
        "creas", "crees", "cual", "cualquier", "da", "dame", "de", "del", "descubra", "descubrir", "dia", "e", "el", "ella", "en",
        "encantar", "es", "escuchar", "escucho", "ese", "eso", "esta", "este", "esto", "estoy", "favor", "genial", "guste",
        "gusten", "gusta", "gustan", "gustar", "gustaria", "gusto", "gustos", "haz", "hazme", "hoy", "la", "las", "le", "les",
        "lista", "listas", "lo", "los", "mas", "me", "mezcla", "mi", "mis", "mix", "momento", "musica", "musical", "nada", "ni", "no",
        "nueva", "nuevas", "nuevo", "nuevos", "o", "oir", "oye", "para", "parecida", "parecidas", "parecido", "parecidos",
        "personalizada", "personalizado", "pero", "playlist", "podrias", "pon", "poner", "ponme", "por", "porfa", "puedes", "que",
        "quiera", "quiero", "recomienda", "recomiendame", "recomiendes", "reproduce", "reproducir", "sea", "sean", "segun", "ser",
        "sesion", "si", "solo", "solamente", "sorprendeme", "su", "sus", "suene", "tema", "temas", "tengo", "tiempo", "toca", "tu", "un", "una", "unas",
        "unos", "variada", "variadas", "variado", "varias", "varios", "y", "ya", "yo", "favorita", "favoritas", "favorito", "favoritos",
        "about", "an", "and", "any", "based", "build", "create", "discover", "enjoy", "favorite", "favorites", "favourite", "for",
        "from", "give", "good", "great", "i", "it", "like", "listen", "love", "make", "just", "music", "my", "new", "now", "of", "on", "only", "play",
        "please", "session", "some", "something", "song", "songs", "surprise", "taste", "that", "the", "think", "to", "today",
        "tracks", "want", "will", "with", "would", "you", "your", "min", "minutos", "minutes", "hora", "horas", "hours",
    )

    /** Épocas, lugares y momentos: acompañan a la música pero no son el nombre de nadie. */
    private val settingWords = setOf(
        "moda", "epoca", "ano", "anos", "decada", "ochentas", "noventas", "ochenteras", "noventeras", "viejitas", "clasicos", "clasicas",
        "villancico", "villancicos", "mujeres", "hombres", "vivo", "cuna", "anime", "novedades", "estrenos", "exitos", "variado", "women", "infantil", "infantiles", "vieja", "viejas", "viejo", "viejos", "viejita", "viejitos", "cumbias", "salsas", "ranchera", "rancheras", "corrido", "bolero", "norteno", "nortena",
        "nortenas", "merengue", "tango", "tangos", "padre", "padres", "chidos", "chingon", "chingona", "perron", "perrona",
        "retro", "actuales", "actual", "populares", "famosas", "casa", "playa", "coche", "carro", "auto", "trafico", "oficina", "navidad",
        "navidenas", "navidena", "halloween", "cumpleanos", "boda", "asado", "limpiar", "cocinar", "banarme", "desayunar", "cenar", "viajar",
        "vacaciones", "domingo", "lunes", "viernes", "sabado", "ingles", "espanol", "mexicana", "mexicano", "latina", "latinas",
        "eighties", "nineties", "christmas", "popular", "classics", "old", "oldies", "road", "trip", "cooking", "cleaning",
    )

    /** Lo que queda al quitar las palabras vacías de los extremos: "canciones de los 80" → "los 80". */
    private fun extractTopic(normWithDelims: String, exclusions: ExtractedExclusions): String? {
        var text = excludePhraseRegex.replace(normWithDelims, " ")
        text = durationMinutesRegex.replace(text, " ")
        text = durationHoursRegex.replace(text, " ")
        val words = text.split(Regex("""[\s,;.]+""")).filter { it.isNotEmpty() }
        val first = words.indexOfFirst { it !in emptyWords }
        if (first < 0) return null
        val last = words.indexOfLast { it !in emptyWords }
        // El artículo pegado forma parte de lo pedido ("los 80", "la oreja de van gogh").
        val start = if (first > 0 && words[first - 1] in setOf("los", "las", "el", "la", "the")) first - 1 else first
        return words.subList(start, last + 1).joinToString(" ").takeIf { it.length in 2..60 && it !in exclusions.artists }
    }

    /** Artistas del perfil nombrados tal cual en la petición. */
    private fun findNamedArtists(
        norm: String,
        profile: LocalTasteProfile,
        excluded: List<String>,
        alreadyFound: List<String>,
    ): List<String> = profile.artistScores.asSequence()
        .filter { it.value > 0f && it.key.length >= 4 }
        .map { it.key to NaturalLanguageQueryDetector.normalize(it.key) }
        .filter { (_, name) -> name.length >= 4 && name !in knownGenreStopwords && name !in emptyWords }
        .filter { (_, name) -> containsWordOrPhrase(norm, name) }
        .filterNot { (_, name) -> excluded.any { it.contains(name) || name.contains(it) } }
        .filterNot { (_, name) -> alreadyFound.any { NaturalLanguageQueryDetector.normalize(it) == name } }
        .sortedByDescending { (_, name) -> name.length }
        .map { (key, _) -> key.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase(Locale.ROOT) } } }
        .take(3)
        .toList()

    private val genreWords by lazy {
        genres.flatMap { it.keywords }.flatMap { it.split(' ') }.toSet() + knownGenreStopwords.flatMap { it.split(' ') }
    }
    private val decade = Regex("""\d{2,4}s?""")

    /** Verdadero si [text] describe música ("rock en español", "los 80", "amor") en vez de nombrar a alguien. */
    fun isDescriptive(text: String): Boolean {
        val words = NaturalLanguageQueryDetector.normalize(text).split(' ', '-').filter { it.isNotEmpty() }
        return words.all { word ->
            word in emptyWords || word in genreWords || word in settingWords || decade.matches(word) ||
                NaturalLanguageQueryDetector.isContextWord(word) || detectMood(word) != null
        }
    }

    private fun containsWordOrPhrase(text: String, target: String): Boolean {
        val normTarget = NaturalLanguageQueryDetector.normalize(target)
        if (normTarget.isBlank()) return false
        return Regex("""(?:\b|^)${Regex.escape(normTarget)}(?:\b|$)""").containsMatchIn(text)
    }

    /** Busca desde el inicio de palabra; las cortas, enteras: "sol" no debe aparecer en "solo" ni "rain" en "train". */
    private fun containsAny(text: String, vararg needles: String): Boolean = needles.any { needle ->
        var at = text.indexOf(needle)
        while (at >= 0) {
            val end = at + needle.length
            val startsWord = at == 0 || !text[at - 1].isLetterOrDigit()
            val endsWord = end == text.length || !text[end].isLetterOrDigit()
            if (startsWord && (endsWord || needle.length > 4)) return@any true
            at = text.indexOf(needle, at + 1)
        }
        false
    }
}
