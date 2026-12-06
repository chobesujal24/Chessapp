package com.example.maia

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.Toast

class MaiaTrainerActivity : Activity() {
    private lateinit var web: WebView
    private var chooser: ValueCallback<Array<Uri>>? = null
    private val prefs by lazy { getSharedPreferences("neural_maia", MODE_PRIVATE) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = MaiaWebView.create(this)
        web.addJavascriptInterface(object {
            @JavascriptInterface fun useModel(id: String, elo: Int) {
                if ((id != "base" && !id.matches(Regex("maia3-[a-f0-9-]{36}"))) || elo !in 600..2600) return
                prefs.edit().putString("model", id).putInt("elo", elo).apply()
                runOnUiThread { Toast.makeText(this@MaiaTrainerActivity, "Neural Maia selected. Enable Human prediction overlay.", Toast.LENGTH_LONG).show() }
            }
            @JavascriptInterface fun selectedModel(): String = prefs.getString("model", "") ?: ""
            @JavascriptInterface fun clearModel() { prefs.edit().remove("model").apply() }
        }, "MaiaAndroid")
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                chooser?.onReceiveValue(null); chooser = callback
                return try { @Suppress("DEPRECATION") startActivityForResult(params.createIntent(), 41); true }
                catch (_: Exception) { chooser = null; callback.onReceiveValue(null); false }
            }
        }
        setContentView(web)
        web.loadUrl(MaiaWebView.TRAINER)
    }
    @Deprecated("Activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 41) { chooser?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data)); chooser = null }
    }
    override fun onDestroy() { chooser?.onReceiveValue(null); web.destroy(); super.onDestroy() }
}
