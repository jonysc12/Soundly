package com.soundly.ui.componentes

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StagedContentTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var visible by mutableStateOf(false)
    private var input by mutableStateOf("uno")
    private var mounts = 0
    private var disposals = 0
    private var compositions = 0
    private var tapsBelow = 0

    private fun show(prepare: Boolean, late: Boolean = false, pieces: Int = 0) {
        rule.setContent {
            Box(Modifier.fillMaxSize().clickable { tapsBelow++ }.testTag("debajo"))
            StagedContent(
                visible = { visible },
                input = input,
                prepare = { prepare },
                modifier = Modifier.fillMaxSize(),
                arrivesLate = late,
            ) { text ->
                // Relleno caro: obliga a repartir la preparación entre varios fotogramas.
                repeat(pieces) { Box(Modifier.size(1.dp)) { Thread.sleep(1) } }
                var count by remember { mutableIntStateOf(0) }
                DisposableEffect(Unit) {
                    mounts++
                    onDispose { disposals++ }
                }
                SideEffect { compositions++ }
                Box(Modifier.fillMaxSize().clickable { count++ }.testTag("contenido")) { Text("$text $count") }
            }
        }
    }

    private fun settle() {
        repeat(3) {
            rule.mainClock.advanceTimeBy(700)
            rule.waitForIdle()
        }
    }

    @Test
    fun abiertoAntesDeTiempoAcabaLlegandoSinRepetirse() {
        show(prepare = false, late = true, pieces = 60)
        rule.waitForIdle()
        rule.runOnIdle { visible = true }
        rule.waitUntil(8_000) { mounts == 1 }
        settle()
        rule.onNodeWithText("uno 0").assertIsDisplayed().performClick()
        rule.onNodeWithText("uno 1").assertIsDisplayed()
        rule.runOnIdle { input = "dos" }
        rule.onNodeWithText("dos 1").assertIsDisplayed()
        assertEquals(1, mounts)
        assertEquals(0, disposals)
    }

    @Test
    fun siPuedeLlegarTardePeroYaEstabaListoSeEnsenaIgual() {
        show(prepare = true, late = true, pieces = 20)
        waitPrepared()
        settle()
        val before = compositions
        rule.runOnIdle { visible = true }
        rule.onNodeWithText("uno 0").assertIsDisplayed()
        assertEquals(before, compositions)
        rule.runOnIdle { visible = false }
        rule.waitUntil(8_000) { disposals == 1 && mounts == 2 }
        settle()
        rule.runOnIdle { visible = true }
        rule.onNodeWithText("uno 0").assertIsDisplayed()
        assertEquals(2, mounts)
    }

    @Test
    fun cerrarloMientrasLlegaNoDejaNadaColgado() {
        show(prepare = true, late = true, pieces = 60)
        repeat(6) {
            rule.runOnIdle { visible = true }
            rule.mainClock.advanceTimeBy(48)
            rule.runOnIdle { visible = false }
            rule.mainClock.advanceTimeBy(80)
        }
        rule.runOnIdle { visible = true }
        rule.waitUntil(8_000) { mounts - disposals == 1 }
        settle()
        rule.onNodeWithText("uno 0").assertIsDisplayed()
        assertEquals(1, mounts - disposals)
    }

    private fun waitPrepared(mount: Int = 1) = rule.waitUntil(8_000) { mounts == mount }

    @Test
    fun preparadoSeEnsenaSinVolverAComponerse() {
        show(prepare = true)
        waitPrepared()
        settle()
        rule.onNodeWithTag("contenido").assertIsNotDisplayed()
        val before = compositions

        rule.runOnUiThread { visible = true }
        rule.waitForIdle()

        rule.onNodeWithText("uno 0").assertIsDisplayed()
        assertEquals("se compuso otra vez al enseñarse", before, compositions)
        assertEquals(1, mounts)
        assertEquals(0, disposals)
    }

    @Test
    fun sinPermisoParaPrepararSoloSeComponeAlEnsenarse() {
        show(prepare = false)
        settle()
        assertEquals(0, mounts)

        rule.runOnUiThread { visible = true }
        rule.waitForIdle()
        rule.onNodeWithText("uno 0").assertIsDisplayed()
        assertEquals(1, mounts)
    }

    @Test
    fun cadaAperturaEmpiezaEnElEstadoInicial() {
        show(prepare = true)
        waitPrepared()
        rule.runOnUiThread { visible = true }
        rule.onNodeWithTag("contenido").performClick()
        rule.onNodeWithText("uno 1").assertIsDisplayed()

        rule.runOnUiThread { visible = false }
        settle()
        waitPrepared(mount = 2)
        assertEquals(1, disposals)
        rule.onNodeWithTag("contenido").assertIsNotDisplayed()

        rule.runOnUiThread { visible = true }
        rule.onNodeWithText("uno 0").assertIsDisplayed()
    }

    @Test
    fun ocultoDejaPasarLosToques() {
        show(prepare = true)
        waitPrepared()
        settle()
        rule.onRoot().performTouchInput { click(center) }
        rule.waitForIdle()
        assertEquals(1, tapsBelow)
    }

    @Test
    fun ensenaLosUltimosDatosAunqueCambienOculto() {
        show(prepare = true)
        waitPrepared()
        rule.runOnUiThread { input = "dos" }
        rule.waitForIdle()
        rule.runOnUiThread { visible = true }
        rule.onNodeWithText("dos 0").assertIsDisplayed()

        rule.runOnUiThread { input = "tres" }
        rule.onNodeWithText("tres 0").assertIsDisplayed()
    }

    /** Lo que se prepara puede leer algo que cambia en cada fotograma, como un fundido de color. */
    @Test
    fun seTerminaDePrepararAunqueSuContenidoNoDejeDeCambiar() {
        val ticks = mutableIntStateOf(0)
        rule.setContent {
            LaunchedEffect(Unit) { while (mounts == 0) withFrameNanos { ticks.intValue++ } }
            StagedContent(visible = { visible }, input = input, modifier = Modifier.fillMaxSize()) {
                val now = ticks.intValue
                DisposableEffect(Unit) {
                    mounts++
                    onDispose { disposals++ }
                }
                Text(if (now >= 0) "listo" else "")
            }
        }
        waitPrepared()
        rule.runOnUiThread { visible = true }
        rule.onNodeWithText("listo").assertIsDisplayed()
        assertEquals(1, mounts)
    }

    @Test
    fun abrirYCerrarDeprisaNoDejaNadaColgado() {
        show(prepare = true)
        repeat(6) { turn ->
            rule.runOnUiThread { visible = turn % 2 == 0 }
            rule.mainClock.advanceTimeBy(40)
        }
        rule.runOnUiThread { visible = true }
        rule.waitForIdle()
        rule.onNodeWithText("uno 0").assertIsDisplayed()
        assertEquals("queda más de una copia viva", 1, mounts - disposals)
    }

    @Test
    fun elTamanoConocidoCedeAnteElMedido() {
        val seen = ArrayList<IntSize>()
        rule.setContent {
            Box(Modifier.size(120.dp, 80.dp)) {
                KnownSizeBox(IntSize(10, 10), Modifier.fillMaxSize()) {
                    val now = IntSize(constraints.maxWidth, constraints.maxHeight)
                    SideEffect { seen += now }
                }
            }
        }
        rule.waitForIdle()
        val density = rule.density
        val real = with(density) { IntSize(120.dp.roundToPx(), 80.dp.roundToPx()) }
        assertEquals(IntSize(10, 10), seen.first())
        assertEquals(real, seen.last())
    }
}
