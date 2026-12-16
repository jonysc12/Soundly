package com.soundly.ui.screens.login

import android.annotation.SuppressLint
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.soundly.R
import com.soundly.cloud.CloudRepository
import com.soundly.data.repository.ThemeMode
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.ui.theme.SoundlyTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ui.feice.mochi.theme.MochiMaterials
import ui.feice.mochi.theme.MochiMaterialsScope
import ui.feice.mochi.utils.mochiEnableEdgeToEdge
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class YouTubeLoginActivity : ComponentActivity() {

    companion object {
        const val EXTRA_FORCE_NEW_LOGIN = "extra_force_new_login"
        private const val MUSIC_URL = "https://music.youtube.com/"
        private const val LOGIN_TARGET_URL = "https://accounts.google.com/ServiceLogin?service=youtube&continue=$MUSIC_URL"
        private val sessionCookieNames = setOf("SID", "SAPISID", "__Secure-1PAPISID", "__Secure-3PAPISID")
        private val GOOGLE_ACCOUNTS_REGIONAL_HOST = Regex("""^accounts\.google\.[a-z]{2,3}(\.[a-z]{2})?$""")
        private val COOKIE_CLEANUP_ORIGINS = listOf(
            "https://accounts.google.com" to ".google.com",
            "https://myaccount.google.com" to ".google.com",
            "https://www.google.com" to ".google.com",
            "https://google.com" to ".google.com",
            "https://accounts.youtube.com" to ".youtube.com",
            "https://music.youtube.com" to ".youtube.com",
            "https://www.youtube.com" to ".youtube.com",
            "https://youtube.com" to ".youtube.com",
        )

        internal fun isAllowedAuthUrl(uri: Uri?): Boolean {
            if (uri == null) return false
            return isAllowedAuthSchemeAndHost(uri.scheme, uri.host)
        }

        internal fun isAllowedAuthSchemeAndHost(scheme: String?, host: String?): Boolean {
            if (!scheme.equals("https", ignoreCase = true)) return false
            val normalizedHost = host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
            return normalizedHost == "youtube.com" ||
                normalizedHost.endsWith(".youtube.com") ||
                normalizedHost == "google.com" ||
                normalizedHost.endsWith(".google.com") ||
                GOOGLE_ACCOUNTS_REGIONAL_HOST.matches(normalizedHost)
        }
    }

    @Inject
    lateinit var userSettingsRepository: UserSettingsRepository

    @Inject
    lateinit var cloudRepository: CloudRepository

    private var activeWebView: WebView? = null
    private var isWebViewDestroyed = false

    @OptIn(ExperimentalMaterial3Api::class)
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.isNavigationBarContrastEnforced = false
        val forceNewLogin = intent.getBooleanExtra(EXTRA_FORCE_NEW_LOGIN, true)
        setContent {
            val themeState by userSettingsRepository.themeState.collectAsStateWithLifecycle()
            val isDark = when (themeState.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            LaunchedEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { isDark },
                    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { isDark }
                )
                window.isNavigationBarContrastEnforced = false
            }

            var webViewRef by remember { mutableStateOf<WebView?>(null) }

            BackHandler {
                val wv = webViewRef
                if (wv != null && wv.canGoBack()) {
                    wv.goBack()
                } else {
                    finish()
                }
            }

            DisposableEffect(Unit) {
                onDispose {
                    val toDestroy = webViewRef ?: activeWebView
                    webViewRef = null
                    destroyWebViewSafely(toDestroy)
                }
            }

            SoundlyTheme(
                themeMode = themeState.themeMode,
                dynamicColor = themeState.dynamicColorsEnabled,
                m3SeedColor = themeState.m3SeedColor,
                m3PaletteStyle = themeState.m3PaletteStyle,
                fontMode = themeState.fontMode,
                customFontVersion = themeState.customFontVersion,
                visualEffects = themeState.visualEffects,
            ) {
                // Evita grabar contenido WebView en capas de vidrio/backdrop (regla Mochi para Vulkan).
                MochiMaterialsScope(MochiMaterials()) {
                    Scaffold(
                        topBar = {
                            CenterAlignedTopAppBar(
                                title = { Text(stringResource(R.string.account_sign_in_yt)) },
                                navigationIcon = {
                                    IconButton(onClick = { finish() }) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = stringResource(R.string.cd_back),
                                        )
                                    }
                                }
                            )
                        }
                    ) { padding ->
                        AndroidView(
                            factory = { context ->
                                WebView(context).apply {
                                    activeWebView = this
                                    webViewRef = this
                                    isWebViewDestroyed = false
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.javaScriptCanOpenWindowsAutomatically = false
                                    settings.setSupportMultipleWindows(false)
                                    CookieManager.getInstance().setAcceptCookie(true)
                                    webViewClient = object : WebViewClient() {
                                        private var hasProcessed = false

                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                        ): Boolean {
                                            return !isAllowedAuthUrl(request?.url)
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            checkAndSaveSession(url)
                                        }

                                        override fun doUpdateVisitedHistory(
                                            view: WebView?,
                                            url: String?,
                                            isReload: Boolean,
                                        ) {
                                            super.doUpdateVisitedHistory(view, url, isReload)
                                            checkAndSaveSession(url)
                                        }

                                        override fun onRenderProcessGone(
                                            view: WebView?,
                                            detail: RenderProcessGoneDetail?,
                                        ): Boolean {
                                            webViewRef = null
                                            destroyWebViewSafely(view)
                                            if (!isFinishing && !isDestroyed) {
                                                finish()
                                            }
                                            return true
                                        }

                                        private fun checkAndSaveSession(url: String?) {
                                            if (hasProcessed || isFinishing || isDestroyed || url == null) return
                                            val page = runCatching { Uri.parse(url) }.getOrNull() ?: return
                                            if (!page.scheme.equals("https", ignoreCase = true) ||
                                                !page.host.equals("music.youtube.com", ignoreCase = true)
                                            ) {
                                                return
                                            }

                                            val cookies = CookieManager.getInstance().getCookie(MUSIC_URL) ?: return
                                            val hasSession = cookies.split(';').any { cookie ->
                                                cookie.substringBefore('=').trim() in sessionCookieNames &&
                                                    cookie.substringAfter('=', "").isNotBlank()
                                            }
                                            if (!hasSession) return

                                            hasProcessed = true
                                            lifecycleScope.launch {
                                                try {
                                                    val profile = cloudRepository.fetchYouTubeProfile(cookies)
                                                    userSettingsRepository.saveAndActivateYouTubeAccount(profile, cookies)
                                                    if (!isFinishing && !isDestroyed) {
                                                        setResult(RESULT_OK)
                                                        finish()
                                                    }
                                                } catch (e: CancellationException) {
                                                    throw e
                                                } catch (_: Exception) {
                                                    hasProcessed = false
                                                }
                                            }
                                        }
                                    }
                                    if (forceNewLogin) {
                                        clearGoogleYouTubeCookies(CookieManager.getInstance())
                                        post {
                                            if (!isFinishing && !isDestroyed && !isWebViewDestroyed) {
                                                loadUrl(LOGIN_TARGET_URL)
                                            }
                                        }
                                    } else {
                                        loadUrl(LOGIN_TARGET_URL)
                                    }
                                }
                            },
                            modifier = Modifier.padding(padding).fillMaxSize()
                        )
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        destroyWebViewSafely(activeWebView)
        super.onDestroy()
    }

    private fun destroyWebViewSafely(view: WebView?) {
        if (view == null || isWebViewDestroyed) return
        isWebViewDestroyed = true
        if (activeWebView === view) activeWebView = null
        runCatching {
            view.stopLoading()
            view.clearHistory()
            view.loadUrl("about:blank")
            (view.parent as? ViewGroup)?.removeView(view)
            view.onPause()
            view.removeAllViews()
            view.destroy()
        }
    }

    private fun clearGoogleYouTubeCookies(cm: CookieManager) {
        COOKIE_CLEANUP_ORIGINS.forEach { (origin, parentDomain) ->
            val host = Uri.parse(origin).host.orEmpty()
            cm.getCookie(origin)?.split(';')?.forEach { pair ->
                val name = pair.substringBefore('=').trim()
                if (name.isNotEmpty()) {
                    cm.setCookie(origin, "$name=; Max-Age=0; Path=/; Secure")
                    if (host.isNotEmpty()) {
                        cm.setCookie(origin, "$name=; Max-Age=0; Path=/; Domain=$host; Secure")
                    }
                    cm.setCookie(origin, "$name=; Max-Age=0; Path=/; Domain=$parentDomain; Secure")
                }
            }
        }
        cm.flush()
    }
}
