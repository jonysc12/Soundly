package com.soundly

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.platform.app.InstrumentationRegistry
import com.soundly.feature.update.AppUpdateRepository
import com.soundly.feature.update.AppUpdateSheet
import com.soundly.feature.update.AppUpdateViewModel
import com.soundly.feature.update.UpdateCheck
import com.soundly.feature.update.readLatestRelease
import com.soundly.feature.update.rememberAppUpdateSheetState
import com.soundly.ui.theme.SoundlyTheme
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AppUpdateInstrumentedTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun releaseUsesTheApkVersionCodeAndOnlyOffersStableUpgrades() {
        val release = (readLatestRelease(releaseJson(), installedVersion = 2) as UpdateCheck.Available).release
        assertEquals(3, release.versionCode)
        assertEquals("v2.1", release.tag)
        assertEquals(UpdateCheck.Current, readLatestRelease(releaseJson(), installedVersion = 3))
        assertEquals(UpdateCheck.Current, readLatestRelease(releaseJson(), installedVersion = 4))
        assertEquals(UpdateCheck.Current, readLatestRelease(releaseJson().put("prerelease", true), 2))
        assertEquals(UpdateCheck.Current, readLatestRelease(releaseJson().put("draft", true), 2))
    }

    @Test
    fun releaseRejectsAnUnverifiedOrUnofficialAsset() {
        assertEquals(UpdateCheck.MissingApk, readLatestRelease(releaseJson().put("assets", JSONArray()), 2))
        val invalidDigest = releaseJson()
        invalidDigest.getJSONArray("assets").getJSONObject(0).remove("digest")
        assertEquals(UpdateCheck.MissingApk, readLatestRelease(invalidDigest, 2))
        val wrongUrl = releaseJson()
        wrongUrl.getJSONArray("assets").getJSONObject(0)
            .put("browser_download_url", "https://github.com/another-owner/Soundly/releases/download/v2.1/Soundly-3.apk")
        assertEquals(UpdateCheck.MissingApk, readLatestRelease(wrongUrl, 2))
    }

    @Test
    fun releasePrefersTheApkForThisDeviceAndFallsBackToTheUniversalOne() {
        val universal = "Soundly-3.apk"
        val arm64 = "Soundly-3-arm64-v8a.apk"
        val arm32 = "Soundly-3-armeabi-v7a.apk"
        val phone = listOf("arm64-v8a", "armeabi-v7a")

        fun chosen(names: List<String>, abis: List<String>): String? {
            val check = readLatestRelease(releaseJson(*names.toTypedArray()), installedVersion = 2, supportedAbis = abis)
            return (check as? UpdateCheck.Available)?.release?.downloadUrl?.pathSegments?.last()
        }

        assertEquals(arm64, chosen(listOf(universal, arm32, arm64), phone))
        assertEquals(arm32, chosen(listOf(universal, arm32, arm64), listOf("armeabi-v7a")))
        assertEquals(universal, chosen(listOf(universal), phone))
        assertEquals(universal, chosen(listOf(universal, arm64), listOf("x86_64")))
        assertEquals(null, chosen(listOf(arm64), listOf("x86_64")))
        assertEquals(null, chosen(listOf(universal, "Soundly-4-arm64-v8a.apk"), phone))
        assertEquals(null, chosen(listOf(universal, "Soundly-3.apk"), phone))
    }

    @Test
    fun releaseNotesKeepFormattingAndDropExternalContent() {
        val json = releaseJson().put(
            "body",
            "- **Reproducción** mejorada.\n\n" +
                "[Más información](https://example.com/notes)\n\n" +
                "![Imagen](https://example.com/image.png)\n\n<script>alert(1)</script>",
        )
        val notes = (readLatestRelease(json, 2) as UpdateCheck.Available).release.notesHtml.orEmpty()
        assertTrue(notes.contains("<strong>Reproducción</strong>"))
        assertTrue(notes.contains("Más información"))
        assertTrue("https://example.com" !in notes && "<script" !in notes)
    }

    @Test
    fun mochiSheetOffersInstallAndSnoozesOnlyTheDisplayedVersion() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = target.getSharedPreferences("app_update_test", Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
        val repository = AppUpdateRepository(object : ContextWrapper(target) {
            override fun getSharedPreferences(name: String, mode: Int) = preferences
        })
        val viewModel = AppUpdateViewModel(repository)
        val description = "Transiciones más suaves entre canciones."
        val moreNotes = List(24) { "- Mejoras en la navegación de la biblioteca." }.joinToString("\n")
        val json = releaseJson().put("body", "- $description\n$moreNotes")
        val release = (readLatestRelease(json, 2) as UpdateCheck.Available).release
        val dismissed = AtomicBoolean(false)
        compose.setContent {
            SoundlyTheme {
                val sheet = rememberAppUpdateSheetState()
                LaunchedEffect(Unit) { sheet.show() }
                AppUpdateSheet(sheet, UpdateCheck.Available(release), viewModel) { dismissed.set(true) }
            }
        }
        compose.onNodeWithText("2.1").assertIsDisplayed()
        compose.onNodeWithText(description, substring = true).assertIsDisplayed()
        compose.onNodeWithText(target.getString(R.string.app_update_install)).assertIsDisplayed()
        val reminderLabel = hasText(target.getString(R.string.app_update_remind_later))
        compose.onNode(hasClickAction() and (reminderLabel or hasAnyDescendant(reminderLabel)))
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(timeoutMillis = 12_000) { dismissed.get() }
        assertTrue(repository.reminderDelayMillis(release) > 0)
        assertEquals(0L, repository.reminderDelayMillis(release.copy(versionCode = 4)))
    }

    @Test
    fun mochiSheetShowsTheCheckResultWithoutReopening() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val viewModel = AppUpdateViewModel(AppUpdateRepository(context))
        val check = mutableStateOf<UpdateCheck>(UpdateCheck.Checking)
        compose.setContent {
            SoundlyTheme {
                val sheet = rememberAppUpdateSheetState()
                LaunchedEffect(Unit) { sheet.show() }
                AppUpdateSheet(sheet, check.value, viewModel)
            }
        }

        compose.onNodeWithText(context.getString(R.string.app_update_checking)).assertIsDisplayed()
        compose.runOnIdle { check.value = UpdateCheck.Current }
        compose.onNodeWithText(BuildConfig.VERSION_NAME).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.app_update_current)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.button_close)).assertIsDisplayed()
        compose.runOnIdle { check.value = UpdateCheck.Failed }
        compose.onNodeWithText(context.getString(R.string.app_update_retry)).assertIsDisplayed()
        compose.runOnIdle { check.value = UpdateCheck.MissingApk }
        compose.onNodeWithText(context.getString(R.string.app_update_unavailable)).assertIsDisplayed()
    }

    private fun releaseJson(vararg apks: String = arrayOf("Soundly-3.apk")) = JSONObject()
        .put("tag_name", "v2.1")
        .put("assets", JSONArray().apply {
            apks.forEach { name ->
                put(JSONObject()
                    .put("name", name)
                    .put("state", "uploaded")
                    .put("size", 12_000_000)
                    .put("digest", "sha256:${"a".repeat(64)}")
                    .put("browser_download_url", "https://github.com/jonysc12/Soundly/releases/download/v2.1/$name"))
            }
        })
}
