package com.soundly.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * This test class generates a basic startup baseline profile for the target package.
 *
 * We recommend you start with this but add important user flows to the profile to improve their performance.
 * Refer to the [baseline profile documentation](https://d.android.com/topic/performance/baselineprofiles)
 * for more information.
 *
 * You can run the generator with the "Generate Baseline Profile" run configuration in Android Studio or
 * the equivalent `generateBaselineProfile` gradle task:
 * ```
 * ./gradlew :app:generateReleaseBaselineProfile
 * ```
 * The run configuration runs the Gradle task and applies filtering to run only the generators.
 *
 * Check [documentation](https://d.android.com/topic/performance/benchmarking/macrobenchmark-instrumentation-args)
 * for more information about available instrumentation arguments.
 *
 * After you run the generator, you can verify the improvements running the [StartupBenchmarks] benchmark.
 *
 * When using this class to generate a baseline profile, only API 33+ or rooted API 28+ are supported.
 *
 * The minimum required version of androidx.benchmark to generate a baseline profile is 1.2.0.
 **/
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() {
        // Obtenemos el ID del paquete, asegurándonos de que no sea nulo
        val targetAppId = InstrumentationRegistry.getArguments().getString("targetAppId") ?: "com.soundly"

        rule.collect(
            packageName = targetAppId,
            includeInStartupProfile = true,
            maxIterations = 3
        ) {
            pressHome()
            
            // Intentamos iniciar la actividad principal de forma explícita
            // Esto ayuda si el benchmark tiene problemas para encontrar el launcher
            try {
                startActivityAndWait()
            } catch (e: Exception) {
                // Si falla el inicio estándar, intentamos forzarlo vía shell
                device.executeShellCommand("am start -n $targetAppId/com.soundly.MainActivity")
                // Esperamos un poco a que el proceso aparezca
                device.wait(Until.hasObject(By.pkg(targetAppId)), 15_000)
            }

            // --- Saltador de Onboarding / Permisos (ES / EN) ---
            val commonButtons = listOf(
                "Continuar", "Siguiente", "Empezar", "Omitir", "Aceptar", "Permitir",
                "Mientras", "Continue", "Next", "Get started", "Skip", "Allow", "Grant", "While using"
            )

            repeat(15) {
                if (device.hasObject(By.res("home_page_list"))) return@repeat
                var actionTaken = false
                for (btnText in commonButtons) {
                    val obj = device.findObject(By.textContains(btnText))
                        ?: device.findObject(By.descContains(btnText))
                    if (obj != null) {
                        runCatching {
                            obj.click()
                            device.waitForIdle()
                        }
                        actionTaken = true
                        break
                    }
                }
                if (!actionTaken) {
                    device.wait(Until.hasObject(By.res("home_page_list")), 1_000)
                }
            }

            fun flingHome(direction: Direction) {
                repeat(2) {
                    val list = device.findObject(By.res("home_page_list")) ?: return
                    list.setGestureMargin(device.displayWidth / 5)
                    try {
                        list.fling(direction)
                        device.waitForIdle()
                        return
                    } catch (_: StaleObjectException) {
                        device.waitForIdle()
                    }
                }
            }

            // Esperar a la lista de la Home y ejercitar flujos principales de scroll vertical y horizontal
            val homeReady = device.wait(Until.hasObject(By.res("home_page_list")), 10_000)
            if (homeReady) {
                flingHome(Direction.DOWN)
                flingHome(Direction.DOWN)
                flingHome(Direction.UP)
                flingHome(Direction.UP)

                // Deslizamiento horizontal suave sobre carruseles/filas del Home
                val yMid = (device.displayHeight * 0.45f).toInt()
                device.swipe((device.displayWidth * 0.8f).toInt(), yMid, (device.displayWidth * 0.2f).toInt(), yMid, 20)
                device.waitForIdle()
            }

            // Compilar transiciones de pestañas principales (Música, Biblioteca) y vuelta a Inicio
            val tabCandidates = listOf(
                listOf("Música", "Music"),
                listOf("Biblioteca", "Library"),
                listOf("Inicio", "Home")
            )
            for (variants in tabCandidates) {
                val tab = variants.firstNotNullOfOrNull { label ->
                    device.findObject(By.text(label)) ?: device.findObject(By.desc(label))
                }
                if (tab != null) {
                    runCatching {
                        tab.click()
                        device.waitForIdle()
                    }
                }
            }
        }
    }
}