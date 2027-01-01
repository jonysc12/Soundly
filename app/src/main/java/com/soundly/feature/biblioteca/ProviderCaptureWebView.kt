package com.soundly.feature.biblioteca

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.ContextThemeWrapper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import com.soundly.data.importer.DESKTOP_USER_AGENT
import com.soundly.data.importer.ImportProvider
import com.soundly.data.importer.WEB_PLAYER_QUERY_HEADER
import kotlinx.coroutines.delay

private const val BRIDGE_NAME = "SoundlyCapture"

private val SESSION_HEADERS = setOf(
    "authorization",
    "media-user-token",
    "client-token",
    "app-platform",
    "spotify-app-version",
)

private val HOOK_JS = """
(function() {
  if (window.__soundlyHooked) return;
  window.__soundlyHooked = true;
  var wanted = { 'authorization': 1, 'media-user-token': 1, 'client-token': 1, 'app-platform': 1, 'spotify-app-version': 1 };
  var seen = {};
  var seenCount = 0;
  function report(name, value, url) {
    try {
      name = String(name).toLowerCase();
      if (!wanted[name] || !value) return;
      var key = name + '|' + value;
      if (seen[key]) return;
      if (seenCount > 200) { seen = {}; seenCount = 0; }
      seen[key] = 1; seenCount++;
      window.$BRIDGE_NAME.onHeader(name, String(value), String(url || location.href));
    } catch (e) {}
  }
  function reportQuery(url, body) {
    try {
      url = String(url || '');
      if (url.indexOf('/pathfinder/') < 0) return;
      var address = new URL(url, location.href);
      var name, hash, variables, post;
      if (typeof body === 'string' && body.charAt(0) === '{') {
        var parsed = JSON.parse(body);
        name = parsed.operationName;
        variables = parsed.variables || {};
        hash = parsed.extensions && parsed.extensions.persistedQuery && parsed.extensions.persistedQuery.sha256Hash;
        post = true;
      } else {
        name = address.searchParams.get('operationName');
        variables = JSON.parse(address.searchParams.get('variables') || '{}');
        var extensions = JSON.parse(address.searchParams.get('extensions') || '{}');
        hash = extensions.persistedQuery && extensions.persistedQuery.sha256Hash;
        post = false;
      }
      if (!name || !hash) return;
      address.search = '';
      var key = 'query|' + name + '|' + hash;
      if (seen[key]) return;
      seen[key] = 1; seenCount++;
      var query = { name: name, hash: hash, variables: variables, url: address.toString(), post: post };
      window.$BRIDGE_NAME.onHeader('$WEB_PLAYER_QUERY_HEADER', JSON.stringify(query), address.toString());
    } catch (e) {}
  }
  function scan(headers, url) {
    try {
      if (!headers) return;
      if (typeof Headers !== 'undefined' && headers instanceof Headers) {
        headers.forEach(function(v, k) { report(k, v, url); });
      } else if (Array.isArray(headers)) {
        headers.forEach(function(pair) { report(pair[0], pair[1], url); });
      } else if (typeof headers === 'object') {
        Object.keys(headers).forEach(function(k) { report(k, headers[k], url); });
      }
    } catch (e) {}
  }
  try {
    var originalFetch = window.fetch;
    if (originalFetch) {
      window.fetch = function(input, init) {
        try {
          var url = (typeof input === 'string') ? input : (input && input.url);
          if (input && typeof input === 'object' && input.headers) scan(input.headers, url);
          if (init && init.headers) scan(init.headers, url);
          reportQuery(url, init && init.body);
        } catch (e) {}
        return originalFetch.apply(this, arguments);
      };
    }
  } catch (e) {}
  try {
    var originalOpen = XMLHttpRequest.prototype.open;
    var originalSet = XMLHttpRequest.prototype.setRequestHeader;
    XMLHttpRequest.prototype.open = function(method, url) {
      try { this.__soundlyUrl = url; } catch (e) {}
      return originalOpen.apply(this, arguments);
    };
    XMLHttpRequest.prototype.setRequestHeader = function(name, value) {
      report(name, value, this.__soundlyUrl);
      return originalSet.apply(this, arguments);
    };
    var originalSend = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.send = function(body) {
      reportQuery(this.__soundlyUrl, body);
      return originalSend.apply(this, arguments);
    };
  } catch (e) {}
  try {
    var originalAccess = navigator.requestMediaKeySystemAccess;
    if (originalAccess) {
      navigator.requestMediaKeySystemAccess = function(keySystem, configs) {
        return originalAccess.apply(navigator, arguments).catch(function(error) {
          if (!configs || !configs.length) throw error;
          return {
            keySystem: keySystem,
            getConfiguration: function() { return configs[0]; },
            createMediaKeys: function() { return Promise.reject(error); }
          };
        });
      };
    }
  } catch (e) {}
})();
""".trimIndent()

private const val APPLE_PAGE_PROBE_JS = """
(function() {
  try {
    if (!window.MusicKit || !MusicKit.getInstance) return null;
    var m = MusicKit.getInstance();
    if (!m) return null;
    return { dev: m.developerToken || null, user: m.musicUserToken || null };
  } catch (e) { return null; }
})();
"""

private const val APPLE_AUTO_SIGNIN_JS = """
(function() {
  try {
    if (window.__soundlySignInPressed) return 'pressed';
    var m = window.MusicKit && MusicKit.getInstance && MusicKit.getInstance();
    if (m && m.isAuthorized) return 'authorized';
    var btn = document.querySelector('[data-testid="sign-in-button"]');
    if (!btn) return 'waiting';
    window.__soundlySignInPressed = true;
    btn.click();
    return 'pressed';
  } catch (e) { return 'error'; }
})();
"""

private val SPOTIFY_FIND_QUERIES_JS = """
(function() {
  try {
    if (window.__soundlyQueriesFound) return 'done';
    if (window.__soundlyFinding) return 'finding';
    var scanned = window.__soundlyScanned = window.__soundlyScanned || {};
    var sources = [];
    [].forEach.call(document.scripts, function(s) { if (s.src) sources.push(s.src); });
    (performance.getEntriesByType('resource') || []).forEach(function(e) { sources.push(e.name); });
    sources = sources.filter(function(src, i) {
      return /spotifycdn\.com\/cdn\/build\/web-player\/.*\.js/.test(src) && !scanned[src] && sources.indexOf(src) === i;
    });
    if (!sources.length) return 'waiting';
    window.__soundlyFinding = true;
    var found = {};
    Promise.all(sources.map(function(src) {
      scanned[src] = true;
      return fetch(src).then(function(r) { return r.text(); }).then(function(text) {
        var wanted = /"(libraryV\d+|fetchLibraryTracks|fetchPlaylistContents|fetchPlaylist)","query","([0-9a-f]{64})"/g;
        var m;
        while ((m = wanted.exec(text))) found[m[1]] = m[2];
      }).catch(function() {});
    })).then(function() {
      Object.keys(found).forEach(function(name) {
        var query = { name: name, hash: found[name], url: 'https://api-partner.spotify.com/pathfinder/v2/query', post: true, guessed: true };
        window.$BRIDGE_NAME.onHeader('$WEB_PLAYER_QUERY_HEADER', JSON.stringify(query), location.href);
      });
      if (found.fetchLibraryTracks) window.__soundlyQueriesFound = true;
      window.__soundlyFinding = false;
    });
    return 'finding';
  } catch (e) { return 'error'; }
})();
""".trimIndent()

private class SoundlyCaptureBridge(
    private val isAuthorized: (requestUrl: String) -> Boolean,
    private val report: (String, String, String) -> Unit,
) {
    @JavascriptInterface
    fun onHeader(name: String?, value: String?, url: String?) {
        if (name.isNullOrBlank() || value.isNullOrBlank()) return
        val targetUrl = url.orEmpty()
        if (!isAuthorized(targetUrl)) return
        report(name, value, targetUrl)
    }
}

/**
 * WebView integrado de captura de sesión para Spotify, Apple Music y Tidal (portado de
 * `CaptureWebView.kt` de Mochy-Music 8.4.6 sin dependencias externas adicionales).
 */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
fun ProviderCaptureWebView(
    provider: ImportProvider,
    onHeader: (name: String, value: String, url: String) -> Unit,
    onAppleProbe: (String?) -> Unit,
    onAppleCookies: (String?) -> Unit,
    onExit: () -> Unit,
    onLoadingChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val startUrl = provider.loginUrl ?: return
    val currentOnHeader by rememberUpdatedState(onHeader)
    val currentOnAppleProbe by rememberUpdatedState(onAppleProbe)
    val currentOnAppleCookies by rememberUpdatedState(onAppleCookies)
    val currentOnLoadingChange by rememberUpdatedState(onLoadingChange)

    var mainWebView by remember { mutableStateOf<WebView?>(null) }
    var popupWebView by remember { mutableStateOf<WebView?>(null) }
    val currentPageHolder = remember { AtomicReference<String?>(null) }
    val bridge = remember(provider) {
        SoundlyCaptureBridge(
            isAuthorized = { targetUrl ->
                val pageUrl = currentPageHolder.get()
                isPlayerUrl(pageUrl, provider.playerOrigins) &&
                    targetUrl.isNotBlank() &&
                    isAllowedProviderHost(targetUrl, provider)
            },
            report = { n, v, u -> currentOnHeader(n, v, u) },
        )
    }

    fun handleTick(view: WebView) {
        val currentUrl = view.url
        when (provider) {
            ImportProvider.SPOTIFY -> {
                if (view.settings.userAgentString == DESKTOP_USER_AGENT) {
                    if (isPlayerUrl(currentUrl, provider.playerOrigins)) {
                        view.evaluateJavascript(HOOK_JS, null)
                        view.evaluateJavascript(SPOTIFY_FIND_QUERIES_JS, null)
                    }
                    return
                }
                if (!isAllowedProviderHost(currentUrl, ImportProvider.SPOTIFY)) return
                val host = runCatching { Uri.parse(currentUrl).host?.lowercase(Locale.ROOT) }.getOrNull() ?: return
                if (host == "accounts.spotify.com" || host == "challenge.spotify.com") return
                val cookies = CookieManager.getInstance().getCookie("https://open.spotify.com").orEmpty()
                if (cookies.split(';').none { it.substringBefore('=').trim() == "sp_dc" }) return
                view.settings.userAgentString = DESKTOP_USER_AGENT
                view.settings.loadWithOverviewMode = true
                view.loadUrl("https://open.spotify.com/collection/tracks")
            }
            ImportProvider.APPLE_MUSIC -> {
                if (!isPlayerUrl(currentUrl, provider.playerOrigins)) return
                view.evaluateJavascript(APPLE_AUTO_SIGNIN_JS, null)
                view.evaluateJavascript(APPLE_PAGE_PROBE_JS) { currentOnAppleProbe(it) }
                currentOnAppleCookies(CookieManager.getInstance().getCookie("https://music.apple.com"))
            }
            else -> Unit
        }
    }

    fun WebView.configure(isPopup: Boolean) {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(true)
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = provider.desktopSite
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.userAgentString = if (provider.desktopSite) {
            DESKTOP_USER_AGENT
        } else {
            settings.userAgentString.replace("; wv", "").replace(Regex("""\s?Version/\d+(\.\d+)*"""), "")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            isForceDarkAllowed = false
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        if (!isPopup) {
            addJavascriptInterface(bridge, BRIDGE_NAME)
        }

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return !isAllowedCaptureNavigation(request?.url, provider)
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                if (!isPopup) {
                    currentPageHolder.set(url)
                    currentOnLoadingChange(true)
                }
                if (isPlayerUrl(url, provider.playerOrigins)) {
                    view.evaluateJavascript(HOOK_JS, null)
                }
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (!isPopup) {
                    currentPageHolder.set(url)
                    currentOnLoadingChange(false)
                }
                if (isPlayerUrl(url, provider.playerOrigins)) {
                    view.evaluateJavascript(HOOK_JS, null)
                }
                handleTick(view)
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (!isPopup && url != null) {
                    currentPageHolder.set(url)
                }
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url?.toString().orEmpty()
                val pageUrl = currentPageHolder.get()
                if (isAllowedProviderHost(url, provider) &&
                    (isPlayerUrl(pageUrl, provider.playerOrigins) || isAllowedProviderHost(pageUrl, provider))
                ) {
                    request.requestHeaders?.forEach { (k, v) ->
                        if (k.lowercase(Locale.ROOT) in SESSION_HEADERS) currentOnHeader(k, v, url)
                    }
                }
                return null
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                if (view != null && view == popupWebView) {
                    popupWebView = null
                    destroyWebViewLater(view)
                } else {
                    mainWebView = null
                    view?.let(::destroyWebViewLater)
                    onExit()
                }
                return true
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                if (!isUserGesture) return false
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                popupWebView?.let(::destroyWebViewLater)
                val popup = WebView(view.context).apply { configure(isPopup = true) }
                popupWebView = popup
                transport.webView = popup
                resultMsg.sendToTarget()
                return true
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                val drm = arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)
                val originAllowed = isPlayerUrl(request.origin?.toString(), provider.playerOrigins)
                if (originAllowed && request.resources.any { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }) {
                    request.grant(drm)
                } else {
                    request.deny()
                }
            }

            override fun onCloseWindow(window: WebView) {
                if (window == popupWebView) {
                    popupWebView = null
                    destroyWebViewLater(window)
                }
            }
        }
    }

    BackHandler {
        val popup = popupWebView
        val main = mainWebView
        when {
            popup != null && popup.canGoBack() -> popup.goBack()
            popup != null -> {
                popupWebView = null
                destroyWebViewLater(popup)
            }
            main != null && main.canGoBack() -> main.goBack()
            else -> onExit()
        }
    }

    LaunchedEffect(mainWebView) {
        val view = mainWebView ?: return@LaunchedEffect
        while (true) {
            delay(2_000L)
            handleTick(view)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            popupWebView?.let(::destroyWebViewLater)
            popupWebView = null
            mainWebView?.let {
                it.stopLoading()
                destroyWebViewLater(it)
            }
            mainWebView = null
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(lightWebContext(ctx)).apply {
                    configure(isPopup = false)
                    loadUrl(startUrl)
                    mainWebView = this
                }
            },
        )
        popupWebView?.let { popup ->
            key(popup) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White),
                    factory = { popup },
                )
            }
        }
    }
}

/** Limpia cookies y almacenamiento web de un proveedor para iniciar sesión con otra cuenta. */
fun clearProviderWebSession(origins: List<String>) {
    val cookies = CookieManager.getInstance()
    origins.forEach { origin ->
        val uri = runCatching { Uri.parse(origin) }.getOrNull()
        val host = uri?.host?.lowercase(Locale.ROOT)?.takeIf { uri.scheme.equals("https", ignoreCase = true) }
            ?: return@forEach
        val parentDomain = host.split('.').takeLast(2).joinToString(".")
        cookies.getCookie(origin)?.split(';')?.forEach { pair ->
            val name = pair.substringBefore('=').trim()
            if (name.isNotEmpty()) {
                cookies.setCookie(origin, "$name=; Max-Age=0; Path=/; Secure")
                cookies.setCookie(origin, "$name=; Max-Age=0; Path=/; Domain=.$parentDomain; Secure")
            }
        }
        WebStorage.getInstance().deleteOrigin(origin)
    }
    cookies.flush()
}

private fun parseHttpsOrigin(url: String?): String? {
    if (url.isNullOrBlank()) return null
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true)) return null
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.')?.takeIf { it.isNotEmpty() } ?: return null
    val port = uri.port
    return if (port == -1 || port == 443) "https://$host" else "https://$host:$port"
}

private fun isPlayerUrl(url: String?, origins: Set<String>): Boolean {
    val origin = parseHttpsOrigin(url) ?: return false
    return origins.any { allowed -> parseHttpsOrigin(allowed) == origin }
}

private fun isAllowedProviderHost(url: String?, provider: ImportProvider): Boolean {
    val uri = url?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
    val baseDomain = when (provider) {
        ImportProvider.SPOTIFY -> "spotify.com"
        ImportProvider.APPLE_MUSIC -> "apple.com"
        ImportProvider.TIDAL -> "tidal.com"
        else -> return false
    }
    return host == baseDomain || host.endsWith(".$baseDomain")
}

private val ALLOWED_SSO_BASE_DOMAINS = setOf(
    "google.com",
    "gstatic.com",
    "apple.com",
    "icloud.com",
    "facebook.com",
    "fbcdn.net",
    "live.com",
    "microsoftonline.com",
    "arkoselabs.com",
    "funcaptcha.com",
    "hcaptcha.com",
    "recaptcha.net",
    "cloudflare.com",
)

private val GOOGLE_REGIONAL_AUTH_HOST = Regex("""^accounts\.google\.[a-z]{2,3}(\.[a-z]{2})?$""")

private fun isAllowedCaptureNavigation(uri: Uri?, provider: ImportProvider): Boolean {
    if (uri == null) return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
    if (isAllowedProviderHost(uri.toString(), provider)) return true
    if (GOOGLE_REGIONAL_AUTH_HOST.matches(host)) return true
    return ALLOWED_SSO_BASE_DOMAINS.any { domain -> host == domain || host.endsWith(".$domain") }
}

private fun lightWebContext(context: Context): Context =
    ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault_Light_NoActionBar)

private fun destroyWebViewLater(webView: WebView) {
    Handler(Looper.getMainLooper()).postDelayed({
        runCatching {
            webView.removeJavascriptInterface(BRIDGE_NAME)
            webView.loadUrl("about:blank")
            webView.onPause()
            webView.removeAllViews()
            webView.destroy()
        }
    }, 500L)
}
