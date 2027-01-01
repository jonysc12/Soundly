package com.soundly

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import com.soundly.ui.dynamicisland.DeviceGraphicsCapabilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.concurrent.thread

/** Lo que el arranque ya no hace en el hilo principal, o deja para cuando haga falta. */
@RunWith(AndroidJUnit4::class)
class StartupInitTest {

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext

    @Test
    fun workManagerSeIniciaAlPedirlo() {
        assertTrue(app is androidx.work.Configuration.Provider)
        // Sin la configuración bajo demanda lanza IllegalStateException, y con ella los widgets.
        assertFalse(WorkManager.getInstance(app).getWorkInfosByTag("nada").get().any())
    }

    @Test
    fun laGpuSePuedeSondearFueraDelHiloPrincipal() {
        // Un sondeo nuevo, no el que la app ya guardó al arrancar. Si va mal no falla: se cierra el proceso.
        val probe = DeviceGraphicsCapabilities::class.java.getDeclaredMethod("probe", android.content.Context::class.java)
            .apply { isAccessible = true }
        var fromThread: Any? = null
        thread { fromThread = probe.invoke(DeviceGraphicsCapabilities, app) }.join()
        val report = fromThread as DeviceGraphicsCapabilities.Report
        assertEquals(Build.VERSION.SDK_INT, report.sdkInt)
        assertTrue(report.gpuRenderer.isNotBlank())
    }
}
