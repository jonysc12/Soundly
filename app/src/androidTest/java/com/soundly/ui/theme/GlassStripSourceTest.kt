package com.soundly.ui.theme

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.PixelCopy
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ui.feice.mochi.effect.glass.MochiGlassSurface
import ui.feice.mochi.effect.glass.rememberMochiBackdrop
import ui.feice.mochi.theme.MochiGlassDefaults
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** La barra inferior lee la página en reposo y la pantalla al deslizar: el vidrio no puede perderse en el relevo. */
@SdkSuppress(minSdkVersion = 33)
class GlassStripSourceTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var readsPage by mutableStateOf(true)
    private var pageOffset by mutableIntStateOf(0)

    @Composable
    private fun Screen(page: @Composable BoxScope.() -> Unit) {
        val backdrop = rememberMochiBackdrop(background = Color.Black)
        val height = { 600 }
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassStripSource(backdrop, height, enabled = { !readsPage })) {
                // Como en la app: la fuente de la página se compone dentro del pager, aparte de la de la pantalla.
                HorizontalPager(rememberPagerState { 1 }) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .offset { IntOffset(pageOffset, 0) }
                            .glassStripSource(backdrop, height, enabled = { readsPage }),
                        content = page,
                    )
                }
            }
            MochiGlassSurface(
                modifier = Modifier.align(Alignment.BottomCenter).size(200.dp, 64.dp).testTag("glass"),
                material = MochiGlassDefaults.Regular.copy(adaptive = false),
                backdrop = backdrop,
                cornerRadius = 32.dp,
            ) { Box(Modifier.height(1.dp)) }
        }
    }

    private fun glassCenter(): Color {
        val image = rule.onNodeWithTag("glass").captureToImage().asAndroidBitmap()
        return Color(image.getPixel(image.width / 2, image.height / 2))
    }

    private fun Color.isRed() = red > 0.4f && red > blue * 1.5f

    private fun assertRed(moment: String) = glassCenter().let {
        assertTrue("$moment: el vidrio no muestra la página roja ($it)", it.isRed())
    }

    /**
     * Color del centro del vidrio en cada fotograma presentado durante [block]. No sirve `captureToImage`: fuerza un
     * redibujado que ya recupera el vidrio. Aquí el hilo principal espera a la copia, así que el fotograma siguiente no
     * puede taparla.
     */
    private fun presentedFrames(block: () -> Unit): List<Color> {
        val window = rule.activity.window
        val center = rule.onNodeWithTag("glass").fetchSemanticsNode().boundsInWindow.center
        val area = Rect(center.x.toInt(), center.y.toInt(), center.x.toInt() + 4, center.y.toInt() + 4)
        val copyThread = HandlerThread("copia").apply { start() }
        val copyHandler = Handler(copyThread.looper)
        val mainHandler = Handler(Looper.getMainLooper())
        val frames = CopyOnWriteArrayList<Color>()
        val copyFrame = Runnable {
            val bitmap = Bitmap.createBitmap(area.width(), area.height(), Bitmap.Config.ARGB_8888)
            val copied = CountDownLatch(1)
            PixelCopy.request(window, area, bitmap, { copied.countDown() }, copyHandler)
            if (copied.await(2, TimeUnit.SECONDS)) frames += Color(bitmap.getPixel(1, 1))
        }
        val onDraw = ViewTreeObserver.OnDrawListener { mainHandler.postAtFrontOfQueue(copyFrame) }
        rule.runOnUiThread { window.decorView.viewTreeObserver.addOnDrawListener(onDraw) }
        block()
        rule.runOnUiThread { window.decorView.viewTreeObserver.removeOnDrawListener(onDraw) }
        copyThread.quitSafely()
        return frames
    }

    @Test
    fun changingSourceKeepsTheGlassInEveryFrame() {
        rule.setContent { Screen { Box(Modifier.fillMaxSize().background(Color.Red)) } }
        rule.waitForIdle()
        assertRed("en reposo")
        val frames = presentedFrames {
            repeat(6) {
                readsPage = !readsPage
                rule.waitForIdle()
                Thread.sleep(150)
            }
        }
        assertTrue("cada relevo tiene que dibujar al menos un fotograma ($frames)", frames.size >= 6)
        val lost = frames.indices.filterNot { frames[it].isRed() }
        assertTrue("sin vidrio en los fotogramas $lost de ${frames.size}: ${lost.map { frames[it] }}", lost.isEmpty())
    }

    @Test
    fun aPausedPageDoesNotMoveTheGlass() {
        rule.setContent { Screen { Box(Modifier.fillMaxSize().background(Color.Red)) } }
        rule.waitForIdle()
        readsPage = false
        rule.waitForIdle()
        // La página se aparta un 30 %: en el centro sigue habiendo rojo. Si el vidrio midiera desde la página que se
        // mueve, y no desde la pantalla, leería un 30 % más a la izquierda, donde ya solo queda el fondo negro.
        pageOffset = (rule.activity.window.decorView.width * 0.3f).toInt()
        rule.waitForIdle()
        assertRed("con la página a medio camino")
        pageOffset = rule.activity.window.decorView.width
        rule.waitForIdle()
        glassCenter().let { assertTrue("la página ya no está detrás del vidrio ($it)", it.red < it.blue + 0.1f) }
    }
}
