package com.soundly.ui.componentes.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

class SoundlyOrbTest {
    private fun OrbPose.run(mood: OrbMood, seconds: Float, speaksAlone: Boolean = true, onFrame: (OrbPose) -> Unit = {}) {
        repeat((seconds * 60).toInt()) {
            advance(mood, 1f / 60f, speaksAlone)
            onFrame(this)
        }
    }

    @Test
    fun withoutBendingItIsACircle() {
        val rim = OrbRim().apply { trace(radius = 0.7f, from = 0f, to = 0.7f, curl = 0f) }
        for (i in 0 until OrbRim.POINTS) assertEquals(0.7f, sqrt(rim.x[i] * rim.x[i] + rim.y[i] * rim.y[i]), 0.001f)
        assertTrue(edgeOn(0f).isInfinite())
    }

    @Test
    fun theLightSideShowsOnlyPastTheEdge() {
        assertTrue(edgeOn(1f).isInfinite())
        val edge = edgeOn(2.6f)
        assertTrue(edge in 0.1f..0.99f)
        val back = OrbRim().apply { trace(1f, edge, 1f, 2.6f) }
        assertEquals(PI.toFloat() / 2, back.slope.first(), 0.001f)
        assertTrue(back.slope.last() > back.slope.first())
        // Pasado el canto vuelve hacia el doblez: por eso el aro se hunde de ese lado.
        assertTrue(back.x.last() < back.x.first())
    }

    @Test
    fun atRestItStopsMovingSoItCostsNothing() {
        val pose = OrbPose()
        assertTrue(pose.isSettled)
        pose.run(OrbMood.SPEAKING, 3f)
        assertTrue(!pose.isSettled)
        pose.run(OrbMood.THINKING, 5f)
        pose.run(OrbMood.REST, 2.5f)
        assertTrue(pose.isSettled)
        assertEquals(OrbPose.REST_CURL, pose.curl, 0.02f)
    }

    @Test
    fun speakingBendsItAndBringsItBack() {
        val curls = ArrayList<Float>()
        OrbPose().run(OrbMood.SPEAKING, 4f) { curls += it.curl }
        assertTrue("enseña el revés: ${curls.max()}", curls.max() > 2.2f)
        assertTrue("se vuelve a abrir: ${curls.min()}", curls.min() < 1.3f)
    }

    @Test
    fun withAVoiceItOnlyBendsWhenAWordStarts() {
        val pose = OrbPose()
        pose.run(OrbMood.SPEAKING, 2f, speaksAlone = false)
        val before = pose.curl
        pose.run(OrbMood.SPEAKING, 0.5f, speaksAlone = false)
        assertEquals(before, pose.curl, 0.02f)
        pose.sayWord()
        pose.run(OrbMood.SPEAKING, 0.1f, speaksAlone = false)
        assertTrue(pose.curl > before + 0.5f)
    }

    @Test
    fun aLongPauseDoesNotMakeItJump() {
        val pose = OrbPose()
        pose.advance(OrbMood.SPEAKING, 60f, speaksAlone = true)
        assertTrue(pose.curl in 0.1f..3.1f && pose.turn.isFinite())
    }

    @Test
    fun wordsKeepTheirPlaceInTheText() {
        val text = "¿Te acuerdas? Volvemos a Zoé."
        assertEquals(listOf("¿Te", "acuerdas?", "Volvemos", "a", "Zoé."), wordsOf(text).map { text.substring(it) })
        assertTrue(wordsOf("  ").isEmpty())
    }

    @Test
    fun evenALongIntroIsReadBeforeItLeaves() {
        val long = wordsOf("palabra ".repeat(60))
        assertTrue(readingPace(long).sum() <= 4_200L)
        assertTrue(readingPace(wordsOf("Hola")).single() in 150L..400L)
    }
}
