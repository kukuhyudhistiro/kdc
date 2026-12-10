package com.kukuh.kdc

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout

/**
 * KDC Android: shell tipis di atas WebView.
 *
 * Seluruh isi diambil langsung dari [BuildConfig.KDC_URL], jadi setiap deploy
 * baru di Vercel otomatis tampil di app tanpa perlu update APK. Vercel mengirim
 * `Cache-Control: max-age=0, must-revalidate`, sehingga WebView selalu
 * memeriksa versi terbaru saat online dan memakai salinan tersimpan saat offline.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var progress: ProgressBar
    private lateinit var errorView: View

    private val homeUri: Uri by lazy { Uri.parse(BuildConfig.KDC_URL) }

    /** Diisi dari JavaScript: apakah kontainer scroll yang sedang disentuh belum di posisi paling atas. */
    @Volatile
    private var pageCanScrollUp = false

    private var keepSplash = true
    private var lastBackgroundAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { keepSplash }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContentView(R.layout.activity_main)

        val root = findViewById<View>(R.id.root)
        webView = findViewById(R.id.webview)
        swipe = findViewById(R.id.swipe)
        progress = findViewById(R.id.progress)
        errorView = findViewById(R.id.error_view)

        // Konten tidak tertutup status bar, navigation bar, notch, atau keyboard.
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        setupWebView()
        setupSwipeRefresh()
        findViewById<Button>(R.id.retry_button).setOnClickListener { retry() }

        onBackPressedDispatcher.addCallback(this) {
            if (webView.canGoBack()) {
                hideError()
                webView.goBack()
            } else {
                // Tidak ada riwayat lagi: perilaku back standar (keluar dari app).
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
                isEnabled = true
            }
        }

        val restored = savedInstanceState != null && webView.restoreState(savedInstanceState) != null
        if (!restored) {
            loadUrl(intent?.data?.takeIf { isKdcUrl(it) } ?: homeUri)
        }

        // Jangan menahan splash terlalu lama bila jaringan lambat.
        root.postDelayed({ keepSplash = false }, SPLASH_TIMEOUT_MS)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true // localStorage: tema gelap, checklist agenda, dll.
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false
            allowContentAccess = false
            // target="_blank" & window.open dibuka di WebView yang sama lalu
            // disaring oleh shouldOverrideUrlLoading.
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            userAgentString = "$userAgentString KDCAndroid/${BuildConfig.VERSION_NAME}"
        }

        webView.addJavascriptInterface(ScrollBridge(), "KDCAndroid")
        webView.webViewClient = KdcWebViewClient()
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.isVisible = newProgress < 100
            }
        }
        // File (PDF, dll.) diserahkan ke browser / app lain.
        webView.setDownloadListener { url, _, _, _, _ -> openExternally(Uri.parse(url)) }
    }

    private fun setupSwipeRefresh() {
        swipe.setColorSchemeResources(R.color.kdc_primary, R.color.kdc_accent)
        // Halaman KDC memakai kontainer scroll di dalam <body>, jadi posisi scroll
        // WebView selalu 0. Status sebenarnya dilaporkan oleh JavaScript.
        swipe.setOnChildScrollUpCallback { _, _ -> pageCanScrollUp || webView.scrollY > 0 }
        swipe.setOnRefreshListener {
            applyCacheMode()
            if (errorView.isVisible || webView.url == null) retry() else webView.reload()
        }
    }

    private fun loadUrl(uri: Uri) {
        hideError()
        applyCacheMode()
        if (!isOnline()) {
            Toast.makeText(this, R.string.offline_cached, Toast.LENGTH_SHORT).show()
        }
        webView.loadUrl(uri.toString())
    }

    private fun retry() {
        val current = webView.url?.let(Uri::parse)?.takeIf { isKdcUrl(it) }
        loadUrl(current ?: homeUri)
    }

    /** Online: selalu cek versi terbaru ke server. Offline: pakai cache terakhir. */
    private fun applyCacheMode() {
        webView.settings.cacheMode =
            if (isOnline()) WebSettings.LOAD_DEFAULT else WebSettings.LOAD_CACHE_ELSE_NETWORK
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isKdcUrl(uri: Uri): Boolean =
        uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals(homeUri.host, ignoreCase = true)

    private fun openExternally(uri: Uri) {
        try {
            val intent = if (uri.scheme == "intent") {
                Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    component = null
                    selector = null
                }
            } else {
                Intent(Intent.ACTION_VIEW, uri)
            }
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            // Link intent:// sering membawa fallback URL untuk browser.
            val fallback = runCatching {
                Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                    .getStringExtra("browser_fallback_url")
            }.getOrNull()
            if (fallback != null) {
                openExternally(Uri.parse(fallback))
            } else {
                Toast.makeText(this, R.string.no_app_to_open, Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, R.string.no_app_to_open, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showError() {
        errorView.isVisible = true
        webView.isVisible = false
        progress.isVisible = false
        swipe.isRefreshing = false
        keepSplash = false
    }

    private fun hideError() {
        errorView.isVisible = false
        webView.isVisible = true
    }

    private inner class KdcWebViewClient : WebViewClient() {

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val uri = request.url
            if (!request.isForMainFrame) return false
            if (isKdcUrl(uri)) return false
            // Google Drive, DOI, jurnal, Google Forms, mailto:, tel:, dll.
            openExternally(uri)
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            progress.isVisible = true
        }

        override fun onPageFinished(view: WebView, url: String?) {
            swipe.isRefreshing = false
            keepSplash = false
            view.evaluateJavascript(SCROLL_TRACKER_JS, null)
            CookieManager.getInstance().flush()
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError,
        ) {
            if (request.isForMainFrame) showError()
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // Renderer WebView mati (mis. kehabisan memori): buat ulang activity.
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
            recreate()
            return true
        }
    }

    /** Dipanggil dari JavaScript halaman (lihat [SCROLL_TRACKER_JS]). */
    private inner class ScrollBridge {
        @JavascriptInterface
        fun setCanScrollUp(value: Boolean) {
            pageCanScrollUp = value
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.takeIf { isKdcUrl(it) }?.let { loadUrl(it) }
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
        // Kembali setelah lama di background: muat ulang agar isi selalu yang terbaru.
        if (lastBackgroundAt != 0L &&
            SystemClock.elapsedRealtime() - lastBackgroundAt > AUTO_RELOAD_AFTER_MS &&
            isOnline()
        ) {
            retry()
        }
        lastBackgroundAt = 0L
    }

    override fun onPause() {
        webView.onPause()
        CookieManager.getInstance().flush()
        lastBackgroundAt = SystemClock.elapsedRealtime()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onDestroy() {
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
        super.onDestroy()
    }

    private companion object {
        const val SPLASH_TIMEOUT_MS = 4_000L
        const val AUTO_RELOAD_AFTER_MS = 30 * 60 * 1_000L

        /**
         * Melaporkan ke Android apakah kontainer scroll di bawah jari belum di
         * posisi atas, supaya tarik-untuk-refresh hanya aktif saat memang di atas.
         */
        const val SCROLL_TRACKER_JS = """
            (function () {
              if (window.__kdcScrollTracker) return;
              window.__kdcScrollTracker = true;
              var current = null;
              function scroller(el) {
                while (el && el !== document.body && el !== document.documentElement) {
                  if (el.scrollHeight > el.clientHeight + 1) {
                    var oy = getComputedStyle(el).overflowY;
                    if (oy === 'auto' || oy === 'scroll') return el;
                  }
                  el = el.parentElement;
                }
                return document.scrollingElement;
              }
              function report() {
                try { KDCAndroid.setCanScrollUp(!!current && current.scrollTop > 0); } catch (e) {}
              }
              document.addEventListener('touchstart', function (e) {
                current = scroller(e.target);
                report();
              }, { passive: true, capture: true });
              document.addEventListener('scroll', report, { passive: true, capture: true });
            })();
        """
    }
}
