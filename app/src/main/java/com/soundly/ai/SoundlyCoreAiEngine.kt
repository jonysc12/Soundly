package com.soundly.ai

import com.soundly.data.model.Song
import com.soundly.data.repository.LocalTasteProfile
import com.soundly.data.repository.TasteProfileRepository
import com.soundly.data.repository.UserSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orquestador central de **Elise**.
 *
 * Combina el perfil local del usuario ([TasteProfileRepository]) con Gemini Nano on-device
 * ([GeminiNanoProvider]) y degrada automáticamente a [SmartLocalIntentParser] si AICore
 * no está disponible, supera el tiempo límite o produce salida no válida.
 */
@Singleton
class SoundlyCoreAiEngine @Inject constructor(
    private val geminiNanoProvider: GeminiNanoProvider,
    private val tasteProfileRepository: TasteProfileRepository,
    private val userSettingsRepository: UserSettingsRepository,
) {
    val engineStatus: StateFlow<AiEngineStatus> = geminiNanoProvider.status
    val settingsFlow: StateFlow<SoundlyAiSettings> = userSettingsRepository.soundlyAiSettingsFlow

    suspend fun refreshEngineStatus(): AiEngineStatus = geminiNanoProvider.refreshStatus()

    /** Cómo le fue la última vez que pensó algo. */
    val pulse: StateFlow<ModelPulse?> = geminiNanoProvider.pulse

    fun downloadGeminiNano() = geminiNanoProvider.startDownload()

    suspend fun warmupIfReady() {
        if (!settingsFlow.value.enabled) return
        geminiNanoProvider.warmup()
    }

    /** Entiende la petición al momento, sin esperar al modelo. */
    fun interpret(prompt: String, curveOverride: EnergyCurveKind = EnergyCurveKind.AUTO): SessionArcPlan =
        SmartLocalIntentParser.parseSessionPlan(
            prompt = prompt,
            tasteProfile = currentProfile(),
            settings = settingsFlow.value,
            curveOverride = curveOverride,
            spanish = speaksSpanish(),
        ).let { SmartLocalIntentParser.avoiding(it, settingsFlow.value.avoided) }

    /** Solo canciones de [artists]; [rest] es lo demás que se pidió ("canciones tristes de … para manejar"). */
    fun planArtists(prompt: String, artists: List<String>, rest: String): SessionArcPlan =
        SmartLocalIntentParser.parseSessionPlan(
            prompt = rest,
            tasteProfile = currentProfile(),
            settings = settingsFlow.value,
            spanish = speaksSpanish(),
            artists = artists,
        ).copy(originalPrompt = prompt).let { SmartLocalIntentParser.avoiding(it, settingsFlow.value.avoided) }

    /** Lo que se sabe de quien escucha, con lo que haya dicho en el chat por delante. */
    fun tasteProfile(): LocalTasteProfile = currentProfile()

    /**
     * Pide al modelo del teléfono que diga de otra forma una frase que no se entendió. Nulo si no está
     * disponible o no aporta nada: el chat debe funcionar igual sin él.
     */
    suspend fun rephrase(text: String, situation: Situation = Situation()): String? {
        val answer = geminiNanoProvider.generateText(
            prompt = buildString {
                appendLine("Rewrite a music app request as ONE short command. Reply with the command only, no quotes.")
                appendLine("Allowed commands: pon canciones de <artist> | canciones de <artist> y <artist> | pon la canción <title> de <artist> | " +
                    "pon el álbum <title> de <artist> | crea una playlist de <theme> | música <mood or genre> | agrega canciones de <artist> a la cola | " +
                    "más canciones como esta | la que dice <lyrics> | agrega esta a <playlist> | lo que escuché ayer | limpia la cola | " +
                    "temporizador de <n> minutos | pausa | siguiente | NONE")
                situation.playing?.let { appendLine("Playing now: $it") }
                situation.lastRequest?.let { appendLine("Previous request: \"${it.take(120)}\"") }
                appendLine("Request: \"${text.take(200)}\"")
            },
            maxOutputTokens = 40,
            temperature = 0.1f,
            timeoutMs = REPHRASE_TIMEOUT_MS,
        )
        return answer?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim(' ', '"', '.', '-')
            ?.takeIf { it.length in 3..120 && !it.equals("none", ignoreCase = true) && !it.equals(text, ignoreCase = true) }
    }

    /** Lo que da sentido a frases como "otra de ese" al preguntarle al modelo. */
    class Situation(val playing: String? = null, val lastRequest: String? = null)

    /**
     * Contesta a algo que no es una orden, con las palabras del modelo del teléfono. No se le piden datos
     * sobre artistas porque los inventa; nulo si no está disponible o se va por las ramas.
     */
    suspend fun converse(text: String): String? {
        val spanish = speaksSpanish()
        val answer = geminiNanoProvider.generateText(
            prompt = buildString {
                appendLine("You are Elise, the warm and brief assistant inside the music app Soundly. You are an AI, not a person.")
                appendLine("Answer in ${if (spanish) "Spanish, with feminine forms for yourself" else "English"}, one or two short sentences, at most 30 words. No lists, no emoji.")
                appendLine("Never state facts, dates or trivia about artists or songs, and never claim you did something. If asked for facts, say you don't know.")
                appendLine("If it fits, end by offering to play music.")
                appendLine("They say: \"${text.take(200)}\"")
            },
            maxOutputTokens = 70,
            temperature = 0.7f,
            timeoutMs = REPHRASE_TIMEOUT_MS,
        )
        return answer?.trim(' ', '"', '\n')?.takeIf { it.length in 2..MAX_TALK_LENGTH && '\n' !in it }
    }

    /** Plan completo: el motor local más lo que aporte Gemini Nano si está listo en el teléfono. */
    suspend fun planSession(
        prompt: String,
        curveOverride: EnergyCurveKind = EnergyCurveKind.AUTO,
    ): SessionArcPlan = withContext(Dispatchers.Default) {
        enrich(interpret(prompt, curveOverride))
    }

    /** El plan de algo para lo que el modelo ya dijo con quién cumplirlo: no hace falta volver a preguntarle. */
    fun planIdeas(prompt: String, artists: List<String>, title: String?): SessionArcPlan {
        val plan = interpret(prompt)
        return SoundlyAiJsonParser.applyIdeas(plan, artists, name = title) ?: plan
    }

    fun refine(plan: SessionArcPlan, refinement: SessionRefinement): SessionArcPlan =
        SmartLocalIntentParser.refine(plan, refinement, currentProfile(), speaksSpanish())

    suspend fun planQueueDirection(
        preset: QueueDirectionPreset,
        customPrompt: String,
        currentSong: Song?,
    ): SessionArcPlan = withContext(Dispatchers.Default) {
        val plan = SmartLocalIntentParser.buildQueueDirectionPlan(
            preset = preset,
            customPrompt = customPrompt,
            currentSong = currentSong,
            tasteProfile = currentProfile(),
            settings = settingsFlow.value,
            spanish = speaksSpanish(),
        )
        val allowed = SmartLocalIntentParser.avoiding(plan, settingsFlow.value.avoided)
        if (preset == QueueDirectionPreset.CUSTOM && customPrompt.isNotBlank()) enrich(allowed) else allowed
    }

    private suspend fun enrich(plan: SessionArcPlan): SessionArcPlan {
        // "Algo que me guste" y "canciones de X" no necesitan ideas: el historial y el catálogo las dan mejor.
        if (plan.isTasteOnly || plan.strictReference) return plan
        val answer = geminiNanoProvider.generateText(
            prompt = buildInsightPrompt(plan, currentProfile()),
            maxOutputTokens = 200,
            temperature = 0.4f,
        )
        if (answer.isNullOrBlank()) return plan
        return SoundlyAiJsonParser.applyInsight(answer, plan) ?: plan
    }

    private fun currentProfile(): LocalTasteProfile =
        if (settingsFlow.value.useTasteProfile) {
            tasteProfileRepository.tasteProfile.value.withLoved(settingsFlow.value.loved)
        } else {
            LocalTasteProfile()
        }

    fun speaksSpanish(): Boolean = Locale.getDefault().language == "es"

    private companion object {
        const val REPHRASE_TIMEOUT_MS = 4_000L
        const val MAX_TALK_LENGTH = 260
    }

    /** Corto a propósito: el modelo rinde mal con respuestas largas y cada palabra suma espera. */
    internal fun buildInsightPrompt(plan: SessionArcPlan, profile: LocalTasteProfile): String {
        val loved = profile.topArtistsRanked.take(8).joinToString(", ").ifBlank { "unknown" }
        val avoid = (plan.excludedArtists + plan.excludedKeywords).distinct().take(6)
        return buildString {
            appendLine("You choose music for one listener. Reply with ONE line of compact JSON and nothing else.")
            appendLine("Request: \"${plan.originalPrompt.trim().take(220)}\"")
            appendLine("Artists this listener loves: $loved")
            if (avoid.isNotEmpty()) appendLine("Never include: ${avoid.joinToString(", ")}")
            if (plan.audioScope == AudioScope.SONGS) appendLine("Real songs by real artists only. No background music, sounds or noise.")
            appendLine("""JSON: {"title":"2-4 words, same language as the request","mood":"RELAX|SAD|ROMANCE|FEEL_GOOD|ENERGIZE|WORKOUT|PARTY|COMMUTE|FOCUS|NONE","artists":["6 artists that fit the request and this listener"],"playlists":["2 short playlist searches"]}""")
        }
    }
}
