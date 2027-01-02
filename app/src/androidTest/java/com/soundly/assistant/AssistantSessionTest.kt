package com.soundly.assistant

import android.content.ComponentName
import android.content.Intent
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.soundly.R
import com.soundly.player.PlaybackService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.sin

/** El camino del asistente del teléfono: se conecta sin que haya ninguna pantalla abierta y pide que suene algo. */
@RunWith(AndroidJUnit4::class)
class AssistantSessionTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val main = Handler(Looper.getMainLooper())
    private var browser: MediaBrowser? = null
    private val file = File(context.externalCacheDir, "tono_de_prueba.wav")

    @After
    fun close() {
        main.post { browser?.disconnect() }
        file.delete()
    }

    @Test
    fun aColdAssistantCanConnectAndPlayAFile() {
        writeTone()
        val controller = connect()
        controller.transportControls.playFromUri(Uri.fromFile(file), null)
        waitFor("que suene") { controller.playbackState?.state == PlaybackState.STATE_PLAYING }
        assertEquals("tono de prueba", controller.metadata?.description?.title)

        controller.transportControls.pause()
        waitFor("que se pare") { controller.playbackState?.state == PlaybackState.STATE_PAUSED }
        controller.transportControls.play()
        waitFor("que siga") { controller.playbackState?.state == PlaybackState.STATE_PLAYING }
        controller.transportControls.pause()
    }

    /** Lo que no se puede abrir se dice; nunca se queda en "abriendo" ni pone otra cosa. */
    @Test
    fun whatCannotBeOpenedSaysSo() {
        assertEquals(R.string.outside_link_unknown, failureOf("https://www.youtube.com/about"))
        assertEquals(R.string.outside_file_failed, failureOf("content://media/external/audio/media/999999999"))
        assertEquals(R.string.outside_file_failed, failureOf("content://media/external/audio/media"))
        assertEquals(R.string.outside_link_failed, failureOf("https://youtu.be/xxxxxxxxxxx"))
    }

    private fun failureOf(link: String): Int = runBlocking {
        OutsideRequests.notice.value = null
        val notice = async(Dispatchers.Default) { withTimeoutOrNull(15_000) { OutsideRequests.notice.first { it?.isError == true } } }
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(link)).setClass(context, OpenMusicActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        checkNotNull(notice.await()) { "No avisó de $link" }.text
    }

    private fun connect(): MediaController {
        val connected = CountDownLatch(1)
        var isRefused = false
        main.post {
            browser = MediaBrowser(
                context,
                ComponentName(context, PlaybackService::class.java),
                object : MediaBrowser.ConnectionCallback() {
                    override fun onConnected() = connected.countDown()
                    override fun onConnectionFailed() {
                        isRefused = true
                        connected.countDown()
                    }
                },
                null,
            ).apply { connect() }
        }
        assertTrue("No contestó", connected.await(10, TimeUnit.SECONDS))
        assertTrue("Rechazó la conexión", !isRefused)
        return MediaController(context, checkNotNull(browser).sessionToken)
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        repeat(100) {
            if (condition()) return
            Thread.sleep(100)
        }
        throw AssertionError("No pasó: $what")
    }

    /** Ocho segundos de un tono muy bajito. */
    private fun writeTone() {
        val rate = 44_100
        val samples = rate * 8
        val data = ByteBuffer.allocate(44 + samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray()).putInt(16)
        data.putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        data.put("data".toByteArray()).putInt(samples * 2)
        for (i in 0 until samples) data.putShort((sin(2 * PI * 440 * i / rate) * 300).toInt().toShort())
        file.writeBytes(data.array())
    }
}
