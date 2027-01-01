package com.soundly.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Genera el perfil de arranque y el de uso de la app. Lo que recorren estos tests se instala ya compilado;
 * lo demás se interpreta las primeras veces, y ahí es donde aparecen los tirones de una instalación nueva.
 *
 * ```
 * ./gradlew :app:generateReleaseBaselineProfile
 * ```
 *
 * Requiere API 33+ (o API 28+ con root) y conexión, para que el Home tenga contenido que abrir.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    private val targetAppId: String
        get() = InstrumentationRegistry.getArguments().getString("targetAppId") ?: "com.soundly"

    /** Solo el arranque: este perfil también ordena el dex, y meter de más ahí lo hace menos eficaz. */
    @Test
    fun startup() = rule.collect(
        packageName = targetAppId,
        includeInStartupProfile = true,
        maxIterations = 3,
    ) {
        openHome()
    }

    /** Scroll del Home, detalles, reproductor y pestañas. */
    @Test
    fun homeJourneys() = rule.collect(
        packageName = targetAppId,
        includeInStartupProfile = false,
        maxIterations = 3,
    ) {
        if (!openHome()) return@collect
        resumeMusic()
        repeat(4) { fling(HOME_LIST, Direction.DOWN) }
        repeat(4) { fling(HOME_LIST, Direction.UP) }
        swipeRows()
        repeat(DETAILS_TO_OPEN) { step ->
            openDetail(step)
            fling(HOME_LIST, Direction.DOWN)
        }
        visitTabs()
        openPlayer()
    }

    /** Abre la app, pasa la bienvenida si aparece y espera a la lista del Home. */
    private fun MacrobenchmarkScope.openHome(): Boolean {
        pressHome()
        try {
            startActivityAndWait()
        } catch (_: Exception) {
            device.executeShellCommand("am start -n $targetAppId/com.soundly.MainActivity")
            device.wait(Until.hasObject(By.pkg(targetAppId)), 15_000)
        }
        repeat(15) {
            if (device.hasObject(By.res(HOME_LIST))) return@repeat
            val button = ONBOARDING_BUTTONS.firstNotNullOfOrNull { label ->
                device.findObject(By.textContains(label)) ?: device.findObject(By.descContains(label))
            }
            if (button != null) {
                runCatching { button.click() }
                settle()
            } else {
                device.wait(Until.hasObject(By.res(HOME_LIST)), 1_000)
            }
        }
        return device.wait(Until.hasObject(By.res(HOME_LIST)), 10_000) == true
    }

    /** Con música o adornos en marcha la pantalla nunca queda quieta: se espera un tiempo acotado. */
    private fun MacrobenchmarkScope.settle(timeoutMs: Long = 1_200) {
        device.waitForIdle(timeoutMs)
    }

    private fun MacrobenchmarkScope.fling(tag: String, direction: Direction) {
        repeat(2) {
            val list = device.findObject(By.res(tag)) ?: return
            list.setGestureMargin(device.displayWidth / 5)
            try {
                list.fling(direction)
                settle()
                return
            } catch (_: StaleObjectException) {
                settle()
            }
        }
    }

    /** Desliza en horizontal a dos alturas, donde caen filas y carruseles. */
    private fun MacrobenchmarkScope.swipeRows() {
        for (fraction in listOf(0.40f, 0.65f)) {
            val y = (device.displayHeight * fraction).toInt()
            val right = (device.displayWidth * 0.85f).toInt()
            val left = (device.displayWidth * 0.15f).toInt()
            repeat(2) { device.swipe(right, y, left, y, 12); settle() }
            device.swipe(left, y, right, y, 12)
            settle()
        }
    }

    /**
     * Toca una tarjeta grande del Home. Si abre un detalle (aparece el botón de volver) lo recorre y vuelve;
     * si era una canción, empieza a sonar y deja listo el mini reproductor.
     */
    private fun MacrobenchmarkScope.openDetail(step: Int) {
        val minSide = device.displayWidth / 4
        val bottomLimit = device.displayHeight * 3 / 4
        val cards = runCatching {
            device.findObject(By.res(HOME_LIST))?.findObjects(By.clickable(true)).orEmpty().filter { card ->
                val bounds = card.visibleBounds
                bounds.width() >= minSide && bounds.height() >= minSide && bounds.centerY() < bottomLimit
            }
        }.getOrDefault(emptyList())
        if (cards.isEmpty()) return
        runCatching { cards[step % cards.size].click() }.onFailure { return }

        if (device.wait(Until.hasObject(By.desc(BACK_LABEL)), 2_500) != true) return
        settle(2_500)
        scrollPage()
        device.pressBack()
        device.wait(Until.hasObject(By.res(HOME_LIST)), 3_000)
        settle()
    }

    private fun MacrobenchmarkScope.scrollPage() {
        val x = device.displayWidth / 2
        val low = (device.displayHeight * 0.72f).toInt()
        val high = (device.displayHeight * 0.28f).toInt()
        repeat(3) { device.swipe(x, low, x, high, 10); settle() }
        repeat(3) { device.swipe(x, high, x, low, 10); settle() }
    }

    /** Botón de reproducir o pausar del mini reproductor, reconocido por su altura en la pantalla. */
    private fun MacrobenchmarkScope.miniPlayerButton(label: Pattern): UiObject2? {
        val heights = (device.displayHeight * 0.75f).toInt()..(device.displayHeight * 0.95f).toInt()
        return runCatching {
            device.findObjects(By.desc(label)).firstOrNull { it.visibleBounds.centerY() in heights }
        }.getOrNull()
    }

    /** Si quedó una canción de otra vez, la reanuda: con música se activan los adornos y el servicio. */
    private fun MacrobenchmarkScope.resumeMusic() {
        runCatching { miniPlayerButton(PLAY_LABEL)?.click() }
        settle()
    }

    private fun MacrobenchmarkScope.visitTabs() {
        for (labels in TABS) {
            val tab: UiObject2 = labels.firstNotNullOfOrNull { label ->
                device.findObject(By.text(label)) ?: device.findObject(By.desc(label))
            } ?: continue
            runCatching { tab.click() }
            settle(2_000)
            scrollPage()
        }
    }

    /** Abre el reproductor, sus letras a pantalla completa (tocando la línea que suena) y vuelve. */
    private fun MacrobenchmarkScope.openPlayer() {
        val button = miniPlayerButton(PLAY_OR_PAUSE_LABEL)?.visibleBounds ?: return
        device.click(button.left - button.width() * 3, button.centerY())
        settle(2_500)
        device.click((device.displayWidth * 0.36f).toInt(), (device.displayHeight * 0.65f).toInt())
        settle(2_500)
        scrollPage()
        repeat(2) {
            device.pressBack()
            settle()
        }
    }

    private companion object {
        const val HOME_LIST = "home_page_list"
        const val DETAILS_TO_OPEN = 5

        val BACK_LABEL: Pattern = Pattern.compile("Back|Go back|Atrás|Volver", Pattern.CASE_INSENSITIVE)

        val PLAY_LABEL: Pattern = Pattern.compile("Play|Reproducir", Pattern.CASE_INSENSITIVE)

        val PLAY_OR_PAUSE_LABEL: Pattern =
            Pattern.compile("Play|Reproducir|Pause|Pausar", Pattern.CASE_INSENSITIVE)

        val ONBOARDING_BUTTONS = listOf(
            "Continuar", "Siguiente", "Empezar", "Omitir", "Aceptar", "Permitir",
            "Mientras", "Continue", "Next", "Get started", "Skip", "Allow", "Grant", "While using",
        )

        val TABS = listOf(
            listOf("Música", "Music"),
            listOf("Biblioteca", "Library"),
            listOf("Buscar", "Search"),
            listOf("Inicio", "Home"),
        )
    }
}
