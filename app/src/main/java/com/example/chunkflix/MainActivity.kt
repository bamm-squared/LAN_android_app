package com.example.chunkflix

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.*
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.appcompat.app.AlertDialog
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

class MainActivity : ComponentActivity() {

    private lateinit var web: WebView
    private lateinit var fullContainer: FrameLayout
    private var customView: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null

    private val prefs by lazy { getSharedPreferences("chunkflix", Context.MODE_PRIVATE) }

    private var serverBase: String
        get() = prefs.getString("server_base", "http://192.168.10.159:8008")!!
        set(v) { prefs.edit().putString("server_base", v.trim().trimEnd('/')).apply() }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()

        super.onCreate(savedInstanceState)
        window.navigationBarColor = Color.BLACK
        setContentView(R.layout.activity_main)

        web = findViewById(R.id.web)
        fullContainer = findViewById(R.id.full_container)

        // Basic WebView setup
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.mediaPlaybackRequiresUserGesture = false     // allow click-to-play HTML5 video
        s.allowFileAccess = false
        s.allowContentAccess = true
        s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        if (Build.VERSION.SDK_INT >= 26) s.safeBrowsingEnabled = true

        web.setBackgroundColor(Color.BLACK)

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                // Stay inside WebView for same-origin navigations
                return false
            }

            override fun onReceivedError(
                view: WebView, request: WebResourceRequest, error: WebResourceError
            ) {
                if (request.isForMainFrame) {
                    Toast.makeText(this@MainActivity, "Load error — set server address", Toast.LENGTH_SHORT).show()
                    promptServer()
                }
            }

            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                // We expect http not https; but if https with self-signed is used, cancel.
                handler?.cancel()
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                // HTML5 <video> fullscreen support
                if (customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customCallback = callback
                fullContainer.visibility = View.VISIBLE
                fullContainer.addView(
                    view,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                web.visibility = View.GONE
                enterImmersive()
            }

            override fun onHideCustomView() {
                exitFullscreen()
            }
        }

        // Long press context menu off (optional)
        web.setOnLongClickListener { true }
        web.isHapticFeedbackEnabled = false

        hideStatusBarPersistent()
        loadHome()

    }

    private fun hideStatusBarPersistent() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                (View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
        }
    }

    private fun loadHome() {
        val base = serverBase.trim().trimEnd('/')
        web.loadUrl("$base/web/")
    }

    private fun exitFullscreen() {
        try {
            fullContainer.removeAllViews()
        } catch (_: Throwable) {}
        fullContainer.visibility = View.GONE
        web.visibility = View.VISIBLE
        customCallback?.onCustomViewHidden()
        customCallback = null
        customView = null
        exitImmersive()
    }

    private fun enterImmersive() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                (View.SYSTEM_UI_FLAG_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
        }
    }

    private fun exitImmersive() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.show(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        }
    }

    override fun onBackPressed() {
        when {
            customView != null -> exitFullscreen()
            web.canGoBack()    -> web.goBack()
            else               -> super.onBackPressed()
        }
    }

    // ---- simple in-app "Settings" to change the server base URL ----
    private fun promptServer() {
        val et = EditText(this).apply {
            setText(serverBase)
            hint = "http://192.168.10.63:8000"
        }
        AlertDialog.Builder(this)
            .setTitle("Server")
            .setMessage("Enter your media server base URL")
            .setView(et)
            .setPositiveButton("Save") { _, _ ->
                var v = et.text.toString().trim()
                if (!v.startsWith("http://") && !v.startsWith("https://")) v = "http://$v"
                v = v.trimEnd('/')
                serverBase = v
                loadHome()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // Optional: menu to change server anytime (press 3-dot in overflow)
    override fun onCreateOptionsMenu(menu: android.view.Menu): Boolean {
        menu.add("Server…").setOnMenuItemClickListener {
            promptServer(); true
        }
        return super.onCreateOptionsMenu(menu)
    }

    override fun onResume() {
        super.onResume()
        hideStatusBarPersistent()    // <— re-assert when coming back to foreground
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideStatusBarPersistent() // <— re-assert on focus gain
    }


}
