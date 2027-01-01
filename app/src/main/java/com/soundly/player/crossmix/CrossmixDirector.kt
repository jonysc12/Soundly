package com.soundly.player.crossmix

import android.content.ContentResolver
import android.net.Uri
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.soundly.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

data class CrossmixPreview(
    val outgoingTitle: String,
    val incomingTitle: String,
    val plan: CrossmixPlan,
    val outgoingArtworkUri: Uri? = null,
    val incomingArtworkUri: Uri? = null,
    val learnedLatencyMs: Double = 70.0,
    val beatLockErrorMs: Double = 0.0,
    val styleOverridden: Boolean = false,
)

/**
 * Orchestrates Crossmix transitions: analyses outgoing & incoming tracks (with dual-end neural
 * Beat This! support), plans the musical hand-over with LUFS loudness compensation and
 * meet-in-the-middle tempo sync, prepares the incoming player silently ahead of time,
 * synchronises beat phase via DSP delay before opening gain, and relaxes tempo cleanly.
 */
@UnstableApi
class CrossmixDirector(
    private val scope: CoroutineScope,
    private val host: Host,
    private val analyses: CrossmixAnalysisRepository,
) {
    interface Host {
        val currentPlayer: ExoPlayer
        fun processorFor(player: Player): CrossmixTransitionAudioProcessor?
        fun createIncoming(index: Int, positionMs: Long, parameters: PlaybackParameters): ExoPlayer?
        fun promote(incoming: ExoPlayer, outgoing: ExoPlayer)
        fun release(outgoing: ExoPlayer)
        fun discard(incoming: ExoPlayer)
        fun crossmixBlocker(): String?
        fun nextIndex(): Int
        fun durationOf(index: Int): Long = 0L
        fun artworkUriOf(index: Int): Uri? = null
        suspend fun resolveNextItem(index: Int, item: MediaItem): MediaItem = item
        suspend fun lyrics(item: MediaItem): String?
        fun baseParameters(): PlaybackParameters
        fun onMixingChanged(mixing: Boolean, activeStyle: CrossmixStyle? = null)
        fun onMixProgress(progress: Float, beatLockErrorMs: Double = 0.0) {}
        fun onStatus(status: String)
        fun onPreview(preview: CrossmixPreview?)
        fun message(resource: Int, vararg args: Any): String
        fun areConsecutiveAlbumTracks(outIndex: Int, inIndex: Int): Boolean
        fun settings(): CrossmixSettings
        fun isCleanAutoMode(): Boolean = false
        fun learnedStartLatencyMs(): Double?
        fun onStartLatencyLearned(ms: Double)
    }

    private var planningJob: Job? = null
    private var abortReleaseJob: Job? = null
    private var abortRescheduleJob: Job? = null
    private var planningKey: String? = null
    private var planningGeneration = 0L
    private var pendingNext: Pair<Int, String>? = null
    private var pendingPreview: CrossmixPreview? = null
    private var terminalPlanningKey: String? = null
    private var lastFailedKey: String? = null
    private var lastFailedAtMs: Long = 0L
    private var armed: ExoPlayer? = null
    private var running: Running? = null
    private var lastStatus = ""
    private var selfSeeking = false
    private data class AudibleEntry(val player: ExoPlayer, val index: Int, val positionMs: Long)
    private var audibleEntry: AudibleEntry? = null

    // Session anti-repetition history (most recent at index 0)
    private val recentStyles = ArrayDeque<CrossmixStyle>(6)

    // Per-pair interactive overrides from Transition Studio 2.0
    private var pairOverrideKey: String? = null
    private var pairOverrideStyle: CrossmixStyle? = null
    private var pairBarNudge: Int = 0

    private var startLatencyMs = host.learnedStartLatencyMs() ?: DefaultStartLatencyMs

    private class SpeedRamp(val player: ExoPlayer, val base: PlaybackParameters) {
        var lastSet = base.speed
    }

    private var speedRamp: SpeedRamp? = null

    val isTransitioning: Boolean get() = running != null

    fun hasActiveOutgoing(player: ExoPlayer): Boolean =
        running?.let { !it.released && it.outgoing === player } == true

    private fun report(status: String) {
        if (status == lastStatus) return
        lastStatus = status
        host.onStatus(status)
        android.util.Log.i(Tag, status)
    }

    private fun voiceSource(lyrics: String?, analysis: CrossmixTrackAnalysis?): String = when {
        lyrics != null && Regex("""\[\d{1,2}:\d{2}""").containsMatchIn(lyrics) -> "synced lyrics"
        analysis?.vocal?.isNotEmpty() == true -> "the sound"
        else -> "a guess"
    }

    private fun clock(ms: Double): String {
        val total = (ms / 1_000).toLong().coerceAtLeast(0L)
        return "%d:%02d".format(total / 60, total % 60)
    }

    private fun playbackParamsFor(base: PlaybackParameters, speedRatio: Float, pitchLock: Boolean): PlaybackParameters {
        val speed = (base.speed * speedRatio).coerceIn(0.25f, 4f)
        val pitch = if (pitchLock) base.pitch else (base.pitch * speedRatio).coerceIn(0.5f, 2f)
        return PlaybackParameters(speed, pitch)
    }

    private class Running(
        val plan: CrossmixPlan,
        val outgoing: ExoPlayer,
        val incoming: ExoPlayer,
        val outProcessor: CrossmixTransitionAudioProcessor,
        val inProcessor: CrossmixTransitionAudioProcessor,
        val base: PlaybackParameters,
        val pitchLock: Boolean,
        val preview: CrossmixPreview?,
    ) {
        val jobs = ArrayList<Job>()
        var released = false
        var tempoSettled = false
        var lastSetSpeed = 0f
    }

    fun schedule(jumpToMix: Boolean = false, immediateNow: Boolean = false) {
        if (running != null) return
        host.crossmixBlocker()?.let { reason ->
            report(reason)
            return cancelPending()
        }
        val player = host.currentPlayer
        if (Looper.myLooper() != player.applicationLooper) return
        val item = player.currentMediaItem ?: return cancelPending()
        if (!CrossmixNative.available) {
            report(host.message(R.string.automix_state_format))
            return cancelPending()
        }
        val duration = player.duration
        if (duration == C.TIME_UNSET) return cancelPending()
        val minTrackMs = if (host.settings().timing == CrossmixTiming.DJ_FLOW) MinDjTrackMs else MinTrackMs
        if (duration < minTrackMs && !immediateNow) {
            report(host.message(R.string.automix_state_short))
            return cancelPending()
        }
        val nextIndex = host.nextIndex()
        if (nextIndex == C.INDEX_UNSET || nextIndex == player.currentMediaItemIndex) {
            report(host.message(R.string.automix_state_no_next))
            return cancelPending()
        }
        val next = player.getMediaItemAt(nextIndex)
        val itemUri = item.localConfiguration?.uri?.toString().orEmpty()
        val key = "${item.mediaId}@${player.currentMediaItemIndex}#${itemUri}->${next.mediaId}@$nextIndex"
        if (pairOverrideKey != null && pairOverrideKey != key) {
            pairOverrideKey = null
            pairOverrideStyle = null
            pairBarNudge = 0
        }
        if (!jumpToMix && !immediateNow && (key == planningKey || key == terminalPlanningKey)) return
        if (!jumpToMix && !immediateNow && key == lastFailedKey && System.currentTimeMillis() - lastFailedAtMs < 6_000L) return
        val testPlan = pendingPreview?.plan.takeIf { jumpToMix && !immediateNow && planningKey == key }
        cancelPending()
        planningKey = key
        pendingNext = nextIndex to next.mediaId
        val generation = planningGeneration
        planningJob = scope.launch {
            prepareTransition(
                outgoing = player,
                item = item,
                rawNext = next,
                nextIndex = nextIndex,
                durationMs = duration,
                testJump = jumpToMix,
                immediateNow = immediateNow,
                planKey = key,
                generation = generation,
                testPlan = testPlan,
            )
        }
    }

    fun overrideNextStyle(style: CrossmixStyle?) {
        val key = planningKey ?: currentPairKey()
        pairOverrideKey = key
        pairOverrideStyle = style
        terminalPlanningKey = null
        lastFailedKey = null
        if (running != null) return
        cancelPending()
        schedule()
    }

    fun nudgeNextMixBars(deltaBars: Int) {
        val key = planningKey ?: currentPairKey()
        pairOverrideKey = key
        pairBarNudge = (pairBarNudge + deltaBars).coerceIn(-8, 8)
        terminalPlanningKey = null
        lastFailedKey = null
        if (running != null) return
        cancelPending()
        schedule()
    }

    fun mixNow() {
        terminalPlanningKey = null
        lastFailedKey = null
        if (running != null) return
        schedule(jumpToMix = false, immediateNow = true)
    }

    private fun currentPairKey(): String? {
        val player = host.currentPlayer
        if (Looper.myLooper() != player.applicationLooper) return null
        val item = player.currentMediaItem ?: return null
        val nextIndex = host.nextIndex()
        if (nextIndex == C.INDEX_UNSET) return null
        val next = player.getMediaItemAt(nextIndex)
        val itemUri = item.localConfiguration?.uri?.toString().orEmpty()
        return "${item.mediaId}@${player.currentMediaItemIndex}#${itemUri}->${next.mediaId}@$nextIndex"
    }

    fun onUserSeek() {
        if (selfSeeking) return
        terminalPlanningKey = null
        lastFailedKey = null
        if (running != null) abortRunning("seek") else { cancelPending(); schedule() }
    }

    fun testMix() {
        terminalPlanningKey = null
        lastFailedKey = null
        if (running != null) abortRunning("test")
        schedule(jumpToMix = true)
    }

    fun onItemChanged() {
        audibleEntry = null
        terminalPlanningKey = null
        lastFailedKey = null
        pairOverrideKey = null
        pairOverrideStyle = null
        pairBarNudge = 0
        if (running != null) abortRunning("item changed") else cancelPending()
    }

    fun onSettingsChanged() {
        terminalPlanningKey = null
        lastFailedKey = null
        if (running != null) return
        cancelPending()
        schedule()
    }

    fun release() {
        audibleEntry = null
        cancelPending()
        running?.let { abortRunning("service released") }
    }

    private fun cancelPending() {
        val hadPending = planningKey != null || armed != null || speedRamp != null
        planningGeneration++
        planningJob?.cancel()
        planningJob = null
        planningKey = null
        pendingNext = null
        pendingPreview = null
        restoreSpeed()
        armed?.let { incoming ->
            host.processorFor(incoming)?.clear()
            host.discard(incoming)
        }
        armed = null
        if (hadPending && running == null) {
            val player = host.currentPlayer
            if (Looper.myLooper() == player.applicationLooper) {
                runCatching { player.pauseAtEndOfMediaItems = false }
                host.processorFor(player)?.clear()
            }
            host.onPreview(null)
        }
    }

    private suspend fun prepareTransition(
        outgoing: ExoPlayer,
        item: MediaItem,
        rawNext: MediaItem,
        nextIndex: Int,
        durationMs: Long,
        testJump: Boolean,
        immediateNow: Boolean,
        planKey: String,
        generation: Long,
        testPlan: CrossmixPlan?,
    ): Unit = coroutineScope {
        var markTerminal = false
        try {
            if (!CrossmixNative.available) {
                markTerminal = true
                report(host.message(R.string.automix_state_format))
                return@coroutineScope
            }
            report(host.message(R.string.automix_state_analyzing))
            val next = host.resolveNextItem(nextIndex, rawNext)
            if (!stillCurrent(outgoing, item)) return@coroutineScope

            val startedAt = System.currentTimeMillis()
            val remainingBeforeAnalysis = (durationMs - outgoing.currentPosition).coerceAtLeast(0L)
            val analysisBudgetMs = when {
                immediateNow -> 12_000L
                testJump -> 25_000L
                else -> (remainingBeforeAnalysis - 16_000L).coerceIn(4_000L, 28_000L)
            }
            val settings = host.settings()
            val djFlow = !immediateNow && settings.timing == CrossmixTiming.DJ_FLOW
            val outLyrics = async { if (settings.effectiveVocalProtection) withTimeoutOrNull(2_000L) { host.lyrics(item) } else null }
            val inLyrics = async { if (settings.effectiveVocalProtection) withTimeoutOrNull(2_000L) { host.lyrics(next) } else null }
            var outCompleted: CrossmixTrackAnalysis? = null
            var inCompleted: CrossmixTrackAnalysis? = null
            val incomingScheme = next.localConfiguration?.uri?.scheme
            val scanFullIncoming = djFlow &&
                (incomingScheme == ContentResolver.SCHEME_FILE || incomingScheme == ContentResolver.SCHEME_CONTENT)
            // Keep the bounded incoming pass for streams to avoid downloading another full track.
            val outAnalysisDeferred = async {
                analyses.analyze(item, wholeTrack = true, preferNeural = settings.neuralBeatAnalysis).also { outCompleted = it }
            }
            val inAnalysisDeferred = async {
                analyses.analyze(next, wholeTrack = scanFullIncoming, preferNeural = settings.neuralBeatAnalysis).also { inCompleted = it }
            }
            val analyzedPair = withTimeoutOrNull(analysisBudgetMs) {
                outAnalysisDeferred.await() to inAnalysisDeferred.await()
            }
            val (outAnalysis, inAnalysis) = analyzedPair ?: run {
                outAnalysisDeferred.cancel()
                inAnalysisDeferred.cancel()
                (outCompleted ?: analyses.cached(item.mediaId, settings.neuralBeatAnalysis)) to
                    (inCompleted ?: analyses.cached(next.mediaId, settings.neuralBeatAnalysis))
            }
            if (!stillCurrent(outgoing, item)) return@coroutineScope
            val took = (System.currentTimeMillis() - startedAt) / 1_000f
            android.util.Log.i(
                Tag,
                "analysed in %.1f s: this %s bpm (%.2f, key=%s, lufs=%.1f), next %s bpm (%.2f, key=%s, lufs=%.1f)".format(
                    took,
                    outAnalysis?.effectiveOutBpm?.let { "%.1f".format(it) } ?: "?", outAnalysis?.bpmConfidence ?: 0f,
                    CrossmixHarmony.camelotCode(outAnalysis?.key) ?: "?", outAnalysis?.integratedLufs ?: -14f,
                    inAnalysis?.effectiveInBpm?.let { "%.1f".format(it) } ?: "?", inAnalysis?.bpmConfidence ?: 0f,
                    CrossmixHarmony.camelotCode(inAnalysis?.key) ?: "?", inAnalysis?.integratedLufs ?: -14f,
                ) + (analyses.lastFailure(item.mediaId)?.let { " · this failed: $it" } ?: "") +
                    (analyses.lastFailure(next.mediaId)?.let { " · next failed: $it" } ?: ""),
            )

            val continuousBoundary = !immediateNow && outAnalysis != null && inAnalysis != null &&
                outAnalysis.complete &&
                outAnalysis.analyzedMs >= durationMs - 1_000L &&
                outAnalysis.trailingSilenceStartMs >= durationMs - SeamlessMs &&
                inAnalysis.leadingSilenceEndMs <= SeamlessMs &&
                outAnalysis.energyAround((durationMs - 1_500L).coerceAtLeast(0L), 2_000L) > 0.42f &&
                inAnalysis.energyAround(1_500L, 2_000L) > 0.42f
            if (settings.disableForGapless && host.areConsecutiveAlbumTracks(outgoing.currentMediaItemIndex, nextIndex) && continuousBoundary) {
                markTerminal = true
                report(host.message(R.string.automix_state_album))
                return@coroutineScope
            }

            val outText = withTimeoutOrNull(1_200L) { outLyrics.await() }
            val inText = withTimeoutOrNull(1_200L) { inLyrics.await() }
            val cleanAutoOnly = host.isCleanAutoMode()
            val incomingDurationMs = host.durationOf(nextIndex)
            val outTrack = CrossmixTrackInput(item.mediaId, durationMs, outAnalysis, outText)
            val inTrack = CrossmixTrackInput(next.mediaId, incomingDurationMs, inAnalysis, inText)
            val positionMs = outgoing.currentPosition
            val activeOverrideStyle = pairOverrideStyle.takeIf { pairOverrideKey == planKey }
            val activeBarNudge = if (pairOverrideKey == planKey) pairBarNudge else 0
            val playedFromMs = audibleEntry
                ?.takeIf { it.player === outgoing && it.index == outgoing.currentMediaItemIndex }
                ?.positionMs ?: 0L
            val previousStyles = recentStyles.toList()
            val immediateStartMs = if (immediateNow) (positionMs + ImmediateLeadMs).coerceAtLeast(0L) else null
            val minOutStartMs = when {
                immediateNow -> immediateStartMs ?: (positionMs + ImmediateLeadMs)
                !testJump -> positionMs + ArmLeadMs.toLong() + 1_500L
                else -> 0L
            }
            var plan = testPlan ?: withContext(Dispatchers.Default) {
                CrossmixPlanner.plan(
                    outgoing = outTrack,
                    incoming = inTrack,
                    settings = settings,
                    cleanAutoOnly = cleanAutoOnly,
                    minOutStartMs = minOutStartMs,
                    recentStyles = previousStyles,
                    styleOverride = activeOverrideStyle,
                    barNudge = activeBarNudge,
                    immediateFromMs = immediateStartMs,
                    playedFromMs = playedFromMs,
                ) ?: if (!testJump && !djFlow) {
                    CrossmixPlanner.fallback(outTrack, inTrack, settings, cleanAutoOnly, positionMs + 1_800L, late = true)
                } else null
            } ?: run {
                // The repository may still be analysing in the background after the wait expires.
                markTerminal = !djFlow || analyzedPair != null
                if (markTerminal) {
                    report(host.message(
                        if (djFlow) R.string.automix_state_no_dj_point else R.string.automix_state_too_late,
                    ))
                }
                return@coroutineScope
            }
            if (!stillCurrent(outgoing, item)) return@coroutineScope
            val base = host.baseParameters()
            android.util.Log.i(
                Tag,
                "voices from: this ${voiceSource(outText, outAnalysis)}, next ${voiceSource(inText, inAnalysis)}; settings $settings",
            )
            var firstMoveMs = plan.outMediaAt(min(plan.inStartBeat, 0f))
            var rampMs = if (abs(plan.outSpeed - 1f) > 0.0005f) {
                ceil(abs(plan.outSpeed - 1f) / RampStep) * plan.outBeatMs
            } else 0.0

            if (testJump) {
                val target = (firstMoveMs - ArmLeadMs - rampMs - TestRunUpMs).toLong().coerceAtLeast(0L)
                selfSeeking = true
                try {
                    outgoing.seekTo(target)
                } finally {
                    selfSeeking = false
                }
                if (!outgoing.playWhenReady) outgoing.play()
                android.util.Log.i(Tag, "test: jumped to ${clock(target.toDouble())}, the mix starts at ${clock(firstMoveMs)}")
            }
            if (!testJump && !immediateNow && outgoing.currentPosition > firstMoveMs - MinArmLeadMs) {
                if (djFlow) return@coroutineScope
                plan = CrossmixPlanner.fallback(outTrack, inTrack, settings, cleanAutoOnly, outgoing.currentPosition + 1_800L, late = true) ?: run {
                    markTerminal = true
                    report(host.message(R.string.automix_state_too_late))
                    return@coroutineScope
                }
                firstMoveMs = plan.outMediaAt(0f)
                rampMs = 0.0
            }
            val preview = CrossmixPreview(
                outgoingTitle = item.mediaMetadata.title?.toString().orEmpty(),
                incomingTitle = next.mediaMetadata.title?.toString().orEmpty(),
                plan = plan,
                outgoingArtworkUri = host.artworkUriOf(outgoing.currentMediaItemIndex),
                incomingArtworkUri = host.artworkUriOf(nextIndex),
                learnedLatencyMs = startLatencyMs,
                beatLockErrorMs = 0.0,
                styleOverridden = activeOverrideStyle != null,
            )
            pendingPreview = preview
            host.onPreview(preview)
            report(host.message(R.string.automix_state_planned))
            android.util.Log.i(
                Tag,
                "plan: %s %d beats from %d ms, swap on beat %d, beat %.1f ms, lands at %d ms, start beat %.1f, speed in %.4f out %.4f, trim %.2f (%+.1f dB), yield %.2f".format(
                    plan.style.name, plan.lengthBeats, plan.outStartMs, plan.swapBeat, plan.outBeatMs, plan.inCueMs,
                    plan.inStartBeat, plan.inSpeed, plan.outSpeed, plan.inGainTrim, plan.loudnessDeltaDb, plan.yieldAmount,
                ),
            )
            try {
                val armLead = if (immediateNow) 1_200.0 else ArmLeadMs
                if (rampMs > 0.0) {
                    if (!waitForOutgoing(outgoing, item, firstMoveMs - armLead - rampMs)) return@coroutineScope
                    host.crossmixBlocker()?.let { report(it); return@coroutineScope }
                    if (!rampOutgoing(outgoing, item, plan, base, firstMoveMs - armLead, settings.pitchLock)) return@coroutineScope
                }
                prepareAndStart(outgoing, item, nextIndex, plan, base, firstMoveMs, settings.pitchLock, preview, armLead)
                if (running?.outgoing === outgoing) {
                    markTerminal = true
                }
            } finally {
                if (planningGeneration == generation && running?.outgoing !== outgoing) restoreSpeed()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w(Tag, "Could not prepare transition", error)
            report(host.message(R.string.automix_state_load_failed))
        } finally {
            if (planningGeneration == generation && planningKey == planKey && running?.outgoing !== outgoing) {
                armed?.let { giveUp(it, outgoing) }
                host.processorFor(outgoing)?.clear()
                if (!markTerminal) host.onPreview(null)
                planningKey = null
                planningJob = null
                pendingNext = null
                pendingPreview = null
                if (markTerminal) {
                    terminalPlanningKey = planKey
                } else {
                    lastFailedKey = planKey
                    lastFailedAtMs = System.currentTimeMillis()
                }
            }
        }
    }

    private suspend fun rampOutgoing(
        outgoing: ExoPlayer,
        item: MediaItem,
        plan: CrossmixPlan,
        base: PlaybackParameters,
        untilMs: Double,
        pitchLock: Boolean,
    ): Boolean {
        val ramp = SpeedRamp(outgoing, base).also { speedRamp = it }
        val delta = plan.outSpeed - 1f
        val target = base.speed * plan.outSpeed
        val beatsLeft = ((untilMs - outgoing.currentPosition) / plan.outBeatMs).toInt()
        val steps = min(ceil(abs(delta) / RampStep).toInt(), beatsLeft).coerceAtLeast(1)
        for (index in 0 until steps) {
            if (!stillCurrent(outgoing, item)) return false
            if (abs(outgoing.playbackParameters.speed - ramp.lastSet) > 0.0005f) {
                speedRamp = null
                return false
            }
            val ratioNow = if (index == steps - 1) plan.outSpeed else 1f + delta * (index + 1) / steps
            val paramsNow = playbackParamsFor(base, ratioNow, pitchLock)
            outgoing.playbackParameters = paramsNow
            ramp.lastSet = paramsNow.speed
            if (index < steps - 1 && !waitForOutgoing(outgoing, item, outgoing.currentPosition + plan.outBeatMs)) return false
        }
        return true
    }

    private fun restoreSpeed() {
        val ramp = speedRamp ?: return
        speedRamp = null
        runCatching {
            if (abs(ramp.player.playbackParameters.speed - ramp.lastSet) < 0.0005f) ramp.player.playbackParameters = ramp.base
        }
    }

    private suspend fun prepareAndStart(
        outgoing: ExoPlayer,
        item: MediaItem,
        nextIndex: Int,
        plan: CrossmixPlan,
        base: PlaybackParameters,
        firstMoveMs: Double,
        pitchLock: Boolean,
        preview: CrossmixPreview,
        armLeadMs: Double,
    ) {
        if (!waitForOutgoing(outgoing, item, firstMoveMs - armLeadMs)) return
        host.crossmixBlocker()?.let { report(it); return }
        if (outgoing.currentPosition > firstMoveMs - GoMarginMs) {
            report(host.message(R.string.automix_state_too_late))
            return
        }
        report(host.message(R.string.automix_state_preparing))

        val outProcessor = host.processorFor(outgoing)
        if (!CrossmixNative.available || outProcessor == null || !outProcessor.canRender) {
            report(host.message(R.string.automix_state_format))
            return
        }

        // Re-ensure next item's stream URL is fresh right before opening the incoming player.
        host.resolveNextItem(nextIndex, outgoing.getMediaItemAt(nextIndex))
        if (!stillCurrent(outgoing, item)) return

        val overlapMediaMs = (plan.lengthBeats + 8) * plan.outBeatMs
        val inRate = plan.inMediaPerBeat / plan.outBeatMs
        val drift = (inRate - plan.inSpeed / plan.outSpeed) * overlapMediaMs
        val initialDelayMs = if (plan.beatMatched) (BaseDelayMs + max(0.0, drift)).coerceAtMost(400.0) else 0.0

        val parameters = playbackParamsFor(base, plan.inSpeed, pitchLock)
        val incoming = runCatching { host.createIncoming(nextIndex, plan.inStartMs, parameters) }.getOrNull()
        if (incoming == null) {
            report(host.message(R.string.automix_state_load_failed))
            return
        }
        armed = incoming
        val inProcessor = host.processorFor(incoming) ?: return giveUp(incoming, outgoing)
        inProcessor.arm(script(plan, CrossmixRole.Incoming, plan.inStartMs.toDouble(), 0L))
        inProcessor.setBeatLockDelay(initialDelayMs)
        var failed = false
        val errorListener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { failed = true }
        }
        incoming.addListener(errorListener)
        val goDeadline = firstMoveMs - GoMarginMs
        try {
            incoming.prepare()
            while (incoming.playbackState != Player.STATE_READY || !inProcessor.configured) {
                if (failed || !stillCurrent(outgoing, item) || outgoing.currentPosition > goDeadline) {
                    if (stillCurrent(outgoing, item)) report(host.message(R.string.automix_state_load_failed))
                    return
                }
                delay(40)
            }
        } finally {
            incoming.removeListener(errorListener)
        }
        if (inProcessor.unsupported) {
            report(host.message(R.string.automix_state_format))
            return
        }
        if (plan.isDjEarlyExit && (!incoming.isCurrentMediaItemSeekable ||
                abs(incoming.currentPosition - plan.inStartMs) > DjCueToleranceMs)
        ) {
            terminalPlanningKey = planningKey
            report(host.message(R.string.automix_state_no_dj_point))
            return
        }
        android.util.Log.i(Tag, "next song ready: ${inProcessor.format}, this song ${outProcessor.format}")

        val playAt = plan.outMediaAt(plan.inStartBeat) - initialDelayMs * plan.outSpeed / plan.inSpeed -
            startLatencyMs * base.speed * plan.outSpeed
        if (!waitForOutgoing(outgoing, item, playAt, precise = true)) return
        host.crossmixBlocker()?.let { report(it); return }
        if (incoming.playbackState != Player.STATE_READY || incoming.playerError != null) {
            report(host.message(R.string.automix_state_load_failed))
            return
        }

        outgoing.pauseAtEndOfMediaItems = true
        outProcessor.arm(script(plan, CrossmixRole.Outgoing, outgoing.currentPosition.toDouble(), System.nanoTime()))

        // Record style in anti-repetition history once transition launches
        if (plan.style != CrossmixStyle.EqualPower) {
            recentStyles.remove(plan.style)
            recentStyles.addFirst(plan.style)
            while (recentStyles.size > 5) recentStyles.removeLast()
        }

        armed = null
        val session = Running(plan, outgoing, incoming, outProcessor, inProcessor, base, pitchLock, preview)
        running = session
        speedRamp = null
        planningJob = null
        planningKey = null
        pendingNext = null
        pendingPreview = null
        pairOverrideKey = null
        pairOverrideStyle = null
        pairBarNudge = 0

        incoming.playWhenReady = true
        incoming.play()
        audibleEntry = AudibleEntry(incoming, nextIndex, plan.inAudibleStartMs)
        host.promote(incoming, outgoing)
        host.onMixingChanged(true, plan.style)
        host.onPreview(preview)
        report(host.message(R.string.automix_state_mixing))
        session.lastSetSpeed = incoming.playbackParameters.speed

        session.jobs += scope.launch { lockBeat(session) }
        session.jobs += scope.launch { releaseOutgoingWhenDone(session) }
    }

    private fun giveUp(incoming: ExoPlayer, outgoing: ExoPlayer? = null) {
        armed = null
        outgoing?.let { runCatching { it.pauseAtEndOfMediaItems = false } }
        host.processorFor(incoming)?.clear()
        host.discard(incoming)
    }

    private suspend fun lockBeat(session: Running) {
        val plan = session.plan
        val errors = ArrayList<Double>()
        var firstCorrection = true
        var lastErrorMs = 0.0
        delay(200)
        while (scope.isActive && running === session) {
            val outgoing = session.outgoing
            val incoming = session.incoming
            if (session.released) break
            if (outgoing.isPlaying && incoming.isPlaying) {
                val outPos = outgoing.currentPosition
                val inPos = incoming.currentPosition
                val beat = ((outPos - plan.outStartMs) / plan.outBeatMs).toFloat()
                val progress = (beat / plan.lengthBeats.coerceAtLeast(1)).coerceIn(0f, 1f)
                host.onMixProgress(progress, lastErrorMs)
                if (beat > plan.lengthBeats + 2f) break
                if (!plan.beatMatched) {
                    delay(LockIntervalMs)
                    continue
                }
                val expected = plan.inMediaAt(beat)
                val heard = inPos - session.inProcessor.currentDelayMs
                errors += heard - expected
                if (errors.size >= 5) {
                    val median = errors.sorted()[errors.size / 2]
                    errors.clear()
                    if (abs(median) < 600.0) {
                        lastErrorMs = median
                        if (firstCorrection) {
                            startLatencyMs = (startLatencyMs - median * 0.5 / (session.base.speed * plan.inSpeed)).coerceIn(20.0, 250.0)
                            host.onStartLatencyLearned(startLatencyMs)
                            firstCorrection = false
                        }
                        if (abs(median) > 2.0) {
                            session.inProcessor.setBeatLockDelay(session.inProcessor.currentDelayMs + median)
                        }
                        session.preview?.let { p ->
                            host.onPreview(p.copy(beatLockErrorMs = median, learnedLatencyMs = startLatencyMs))
                        }
                    }
                }
            } else {
                errors.clear()
            }
            delay(LockIntervalMs)
        }
        session.inProcessor.finish()
        relaxTempo(session)
    }

    private suspend fun relaxTempo(session: Running) {
        val incoming = session.incoming
        val base = session.base
        try {
            val deadline = System.currentTimeMillis() + 12_000L
            while (scope.isActive && running === session && !session.inProcessor.idle) {
                if (incoming.currentMediaItemIndex == C.INDEX_UNSET) break
                if (System.currentTimeMillis() > deadline) {
                    session.inProcessor.clear()
                    break
                }
                delay(250)
            }
            while (scope.isActive && running === session) {
                val current = incoming.playbackParameters
                if (abs(current.speed - session.lastSetSpeed) > 0.0005f) break
                val gap = base.speed - current.speed
                if (abs(gap) < 0.0005f) {
                    if (current.speed != base.speed || current.pitch != base.pitch) incoming.playbackParameters = base
                    break
                }
                val step = gap.coerceIn(-SpeedStep, SpeedStep)
                val nextSpeed = current.speed + step
                val ratio = nextSpeed / base.speed.coerceAtLeast(0.25f)
                incoming.playbackParameters = playbackParamsFor(base, ratio, session.pitchLock)
                session.lastSetSpeed = nextSpeed
                delay((8 * session.plan.inMediaPerBeat / max(0.25f, nextSpeed)).toLong().coerceIn(1_000L, 6_000L))
            }
        } finally {
            session.tempoSettled = true
            finishSession(session)
        }
    }

    private suspend fun releaseOutgoingWhenDone(session: Running) {
        val plan = session.plan
        val outgoing = session.outgoing
        while (scope.isActive && running === session && !session.released) {
            val ended = outgoing.playbackState == Player.STATE_ENDED ||
                outgoing.playbackState == Player.STATE_IDLE ||
                (!outgoing.playWhenReady && outgoing.currentPosition >= plan.outStartMs + plan.lengthBeats * plan.outBeatMs)
            if (ended || outgoing.currentPosition >= plan.outReleaseMs) break
            delay(200)
        }
        if (session.released) return
        session.outProcessor.fadeOutNow()
        delay(90)
        session.released = true
        host.release(outgoing)
        host.onMixingChanged(false, null)
        host.onMixProgress(0f, 0.0)
        host.onPreview(null)
        report(host.message(R.string.automix_state_completed))
        finishSession(session)
    }

    private fun finishSession(session: Running) {
        if (running !== session) return
        if (!session.released || !session.tempoSettled) return
        running = null
        host.onPreview(null)
        schedule()
    }

    private fun abortRunning(reason: String) {
        val session = running ?: return
        android.util.Log.i(Tag, "Mix stopped early ($reason)")
        report(host.message(R.string.automix_state_cancelled))
        host.onPreview(null)
        running = null
        session.jobs.forEach { it.cancel() }
        host.onMixingChanged(false, null)
        host.onMixProgress(0f, 0.0)
        session.inProcessor.finish()
        if (!session.released) {
            session.outProcessor.fadeOutNow()
            session.released = true
            abortReleaseJob?.cancel()
            abortReleaseJob = scope.launch {
                delay(90)
                host.release(session.outgoing)
            }
        }
        val current = session.incoming.playbackParameters
        if (current.speed != session.base.speed || current.pitch != session.base.pitch) {
            session.incoming.playbackParameters = session.base
        }
        abortRescheduleJob?.cancel()
        abortRescheduleJob = scope.launch { delay(150); schedule() }
    }

    private fun script(plan: CrossmixPlan, role: CrossmixRole, calibrationMs: Double, calibrationNanos: Long) =
        CrossmixTransitionAudioProcessor.Script(
            role = role,
            style = plan.style,
            variation = plan.variation,
            lengthBeats = plan.lengthBeats.toFloat(),
            anchorMs = if (role == CrossmixRole.Outgoing) plan.outStartMs.toDouble() else plan.inMediaAt(0f),
            mediaPerBeatMs = if (role == CrossmixRole.Outgoing) plan.outBeatMs else plan.inMediaPerBeat,
            musicalBeatMs = if (role == CrossmixRole.Outgoing) plan.outBeatMs else plan.inMediaPerBeat,
            endBeat = if (role == CrossmixRole.Outgoing) plan.lengthBeats + plan.style.tailBeats + 2f else plan.inSettledBeat,
            calibrationMs = calibrationMs,
            calibrationNanos = calibrationNanos,
            yieldAmount = plan.yieldAmount,
            swapBeat = plan.swapBeat.toFloat(),
            gainTrim = if (role == CrossmixRole.Incoming) plan.inGainTrim else 1f,
        )

    private fun stillCurrent(player: ExoPlayer, item: MediaItem): Boolean {
        val (index, mediaId) = pendingNext ?: return false
        return host.currentPlayer === player && player.currentMediaItem?.mediaId == item.mediaId &&
            host.nextIndex() == index && index in 0 until player.mediaItemCount && player.getMediaItemAt(index).mediaId == mediaId
    }

    private suspend fun waitForOutgoing(player: ExoPlayer, item: MediaItem, targetMs: Double, precise: Boolean = false): Boolean {
        while (scope.isActive) {
            if (!stillCurrent(player, item)) return false
            if (player.playbackState == Player.STATE_ENDED || player.playerError != null) return false
            val remaining = targetMs - player.currentPosition
            if (remaining <= 0 && player.isPlaying) return true
            val speed = player.playbackParameters.speed.coerceAtLeast(0.25f)
            val wall = remaining / speed
            delay(
                when {
                    !player.isPlaying -> 250L
                    wall > 3_000 -> min(1_000L, (wall - 2_000).toLong())
                    wall > 120 -> (wall / 3).toLong().coerceAtLeast(10L)
                    precise -> 2L
                    else -> wall.toLong().coerceAtLeast(1L)
                }
            )
        }
        return false
    }

    private companion object {
        const val Tag = "Crossmix"
        const val MinTrackMs = 45_000L
        const val MinDjTrackMs = 24_000L
        const val DjCueToleranceMs = 750L
        const val ArmLeadMs = 9_000.0
        const val ImmediateLeadMs = 1_800L
        const val MinArmLeadMs = 1_200.0
        const val GoMarginMs = 350.0
        const val BaseDelayMs = 60.0
        const val DefaultStartLatencyMs = 70.0
        const val LockIntervalMs = 80L
        const val SpeedStep = 0.004f
        const val RampStep = 0.005f
        const val SeamlessMs = 400L
        const val TestRunUpMs = 4_000.0
    }
}
