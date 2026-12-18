package com.juya.dmhelper

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import android.window.OnBackInvokedDispatcher
import androidx.webkit.WebViewAssetLoader

class MainActivity : Activity() {

    private lateinit var web: WebView
    private var startTab = ""
    private var startDM = ""

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)
        root.setBackgroundColor(0xFFFFFFFF.toInt())
        web = WebView(this)
        root.addView(web, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)

        // 상태바·버튼바·키보드에 글자가 가리지 않게
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                val ime = insets.getInsets(WindowInsets.Type.ime())
                v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }

        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.textZoom = 100
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)

            // 화면 안의 링크는 앱 밖(브라우저·인스타)에서 열기
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val u = request.url
                if (u.host == "appassets.androidplatform.net") return false
                openOutside(u)
                return true
            }
        }
        web.webChromeClient = WebChromeClient()
        web.overScrollMode = View.OVER_SCROLL_NEVER
        web.addJavascriptInterface(Bridge(), "Android")
        startTab = intent?.getStringExtra("tab") ?: ""
        startDM = intent?.getStringExtra("dm") ?: ""
        web.loadUrl("https://appassets.androidplatform.net/assets/index.html")

        // 알림 허락 받기 (안드로이드 13 이상)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        Notifier.ensureChannel(this)
        Notifier.scheduleNext(this)

        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { handleBack() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val d = (intent.getStringExtra("dm") ?: "").replace(Regex("[^A-Za-z0-9._]"), "")
        if (d.isNotEmpty()) {
            web.evaluateJavascript("window.quickReply&&window.quickReply('" + d + "')", null)
            return
        }
        val t = intent.getStringExtra("tab") ?: return
        web.evaluateJavascript("window.goTab&&window.goTab('" + t.replace(Regex("[^a-z]"), "") + "')", null)
    }

    private fun handleBack() {
        web.evaluateJavascript("(window.onBack&&window.onBack())?'y':'n'") { r ->
            if (r == null || !r.contains("y")) finish()
        }
    }

    @Deprecated("old devices")
    override fun onBackPressed() { handleBack() }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun copyText(text: String) {
        val cm = getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText("DM", text))
    }

    private fun openOutside(u: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            toast("열 수 있는 앱이 없어요")
        }
    }

    /** 인스타그램 앱에서 그 가게 DM 창 열기 (안 되면 프로필, 그래도 안 되면 브라우저) */
    private fun openInstagram(handle: String) {
        val h = handle.trim().removePrefix("@")
        val tries = listOf(
            Uri.parse("https://ig.me/m/$h"),
            Uri.parse("https://www.instagram.com/_u/$h/")
        )
        for (u in tries) {
            try {
                val i = Intent(Intent.ACTION_VIEW, u)
                    .setPackage("com.instagram.android")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(i)
                return
            } catch (e: ActivityNotFoundException) { /* 다음 방법 */ }
        }
        toast("인스타그램 앱이 없어서 브라우저로 열어요")
        openOutside(Uri.parse("https://www.instagram.com/$h/"))
    }

    inner class Bridge {
        /** 메시지를 복사하고 인스타 DM 열기 */
        @JavascriptInterface
        fun openDM(handle: String, text: String) {
            runOnUiThread {
                copyText(text)
                openInstagram(handle)
            }
        }

        @JavascriptInterface
        fun copy(text: String) {
            runOnUiThread { copyText(text) }
        }

        @JavascriptInterface
        fun openIG(handle: String) {
            val h = handle.replace(Regex("[^A-Za-z0-9._]"), "")
            if (h.isEmpty()) return
            runOnUiThread { openInstagram(h) }
        }

        @JavascriptInterface
        fun openUrl(url: String) {
            if (!url.startsWith("https://")) return
            runOnUiThread { openOutside(Uri.parse(url)) }
        }

        /** 아침 알림 시간 바꾸기 (on=false면 끔) */
        @JavascriptInterface
        fun setAlarm(hour: Int, minute: Int, on: Boolean) {
            Notifier.prefs(this@MainActivity).edit()
                .putInt("hour", hour.coerceIn(0, 23))
                .putInt("minute", minute.coerceIn(0, 59))
                .putBoolean("on", on)
                .apply()
            Notifier.scheduleNext(this@MainActivity)
        }

        @JavascriptInterface
        fun getAlarm(): String {
            val p = Notifier.prefs(this@MainActivity)
            return "${p.getInt("hour", 8)}:${p.getInt("minute", 40)}:${if (p.getBoolean("on", true)) 1 else 0}"
        }

        /** 답장을 감시할 가게 목록 [{"h":..,"n":..}] */
        @JavascriptInterface
        fun setWatch(json: String) { ReplyStore.setWatch(this@MainActivity, json) }

        /** 새로 잡힌 답장들을 가져가기 (가져가면 비움) */
        @JavascriptInterface
        fun takeReplies(): String = ReplyStore.take(this@MainActivity)

        /** 답장 자동 확인(알림 읽기)이 켜져 있는지 */
        @JavascriptInterface
        fun isListenerOn(): Boolean {
            val s = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
            return s.contains(packageName)
        }

        @JavascriptInterface
        fun openListenerSettings() {
            runOnUiThread {
                try { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                catch (e: Exception) { toast("설정 > 알림 > 기기 및 앱 알림(알림 접근)에서 'DM 영업'을 켜 주세요") }
            }
        }

        /** Claude 앱으로 분석 요청 보내기 (안 되면 공유 창) */
        @JavascriptInterface
        fun askClaude(text: String) {
            runOnUiThread {
                copyText(text)
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                try {
                    startActivity(Intent(send).setPackage("com.anthropic.claude").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: ActivityNotFoundException) {
                    startActivity(Intent.createChooser(send, "Claude에게 보내기").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }

        /** 알림을 눌러 열었을 때 보여 줄 탭 */
        @JavascriptInterface
        fun startTab(): String { val t = startTab; startTab = ""; return t }
        @JavascriptInterface
        fun startDM(): String { val t = startDM.replace(Regex("[^A-Za-z0-9._]"), ""); startDM = ""; return t }

        /** 오늘 보낼 가게 수를 알림 문장에 쓰려고 저장 */
        @JavascriptInterface
        fun setTodayCount(n: Int) {
            Notifier.prefs(this@MainActivity).edit().putInt("todo", n).apply()
        }
    }
}
