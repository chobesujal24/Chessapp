package com.example.maia

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.Toast
import java.io.OutputStream

class MaiaTrainerActivity : Activity() {
    private lateinit var web: WebView
    private var rendererGone = false
    private var chooser: ValueCallback<Array<Uri>>? = null
    private val prefs by lazy { getSharedPreferences("neural_maia", MODE_PRIVATE) }
    private val exportLock = Any()
    private var exportId: Int? = null
    private var exportUri: Uri? = null
    private var exportStream: OutputStream? = null
    private var exportSize = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = MaiaWebView.create(this) {
            rendererGone = true
            Toast.makeText(this, "Maia stopped, possibly due to low memory. Try a smaller training run.", Toast.LENGTH_LONG).show()
            finish()
        }
        web.addJavascriptInterface(object {
            @JavascriptInterface fun useModel(id: String, elo: Int, opponentElo: Int, target: String) {
                if ((id != "base" && !id.matches(Regex("(?:(?:maia3|legacy)-[a-f0-9-]{36}|legacy-base-(?:1[1-9]00|2200))"))) || elo !in 600..2600 || opponentElo !in 600..2600 || target !in setOf("reply", "current")) return
                prefs.edit().putString("model", id).putInt("elo", elo).putInt("opponent_elo", opponentElo).putString("prediction_target", target).apply()
                runOnUiThread { if (!isFinishing) Toast.makeText(this@MaiaTrainerActivity, "Neural Maia selected. Enable Human prediction overlay.", Toast.LENGTH_LONG).show() }
            }
            @JavascriptInterface fun selectedModel(): String = prefs.getString("model", "") ?: ""
            @JavascriptInterface fun selfElo(): Int = prefs.getInt("elo", 1500)
            @JavascriptInterface fun opponentElo(): Int = prefs.getInt("opponent_elo", prefs.getInt("elo", 1500))
            @JavascriptInterface fun predictionTarget(): String = prefs.getString("prediction_target", "reply") ?: "reply"
            @JavascriptInterface fun clearModel() { prefs.edit().remove("model").apply() }

            // Data is written only to the URI explicitly selected in Android's document picker.
            @JavascriptInterface fun beginExport(id: Int, name: String, mime: String): Boolean {
                if (id < 1 || name.length !in 1..100 || !name.matches(Regex("[a-zA-Z0-9._-]+")) ||
                    mime !in setOf("application/json", "application/octet-stream")) return false
                synchronized(exportLock) {
                    if (exportId != null) return false
                    exportId = id; exportUri = null; exportSize = 0
                }
                runOnUiThread {
                    try {
                        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType(mime).putExtra(Intent.EXTRA_TITLE, name)
                        @Suppress("DEPRECATION")
                        startActivityForResult(intent, 42)
                    } catch (_: Exception) { finishExportSelection(id, null) }
                }
                return true
            }
            @JavascriptInterface fun writeExport(id: Int, chunk: String): String = synchronized(exportLock) {
                try {
                    check(exportId == id && exportUri != null) { "No export file selected." }
                    check(chunk.length <= 350_000) { "Export chunk too large." }
                    val bytes = Base64.decode(chunk, Base64.NO_WRAP)
                    check(exportSize + bytes.size <= 128L * 1024 * 1024) { "Export exceeds 128 MiB." }
                    val stream = exportStream ?: (contentResolver.openOutputStream(exportUri!!, "wt")
                        ?: error("Could not open the chosen file.")).also { exportStream = it }
                    stream.write(bytes); exportSize += bytes.size
                    ""
                } catch (e: Exception) { e.message ?: "Could not write the chosen file." }
            }
            @JavascriptInterface fun finishExport(id: Int): String = synchronized(exportLock) {
                if (exportId != id) return@synchronized "No export in progress."
                val error = try { exportStream?.close(); "" } catch (e: Exception) { e.message ?: "Could not finish export." }
                exportStream = null; exportId = null; exportUri = null; exportSize = 0
                error
            }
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
    private fun finishExportSelection(id: Int, uri: Uri?) {
        synchronized(exportLock) {
            if (exportId != id) return
            exportUri = uri
            if (uri == null) exportId = null
        }
        if (!rendererGone && !isFinishing && !isDestroyed) web.evaluateJavascript("window.maiaExportReady($id,${uri != null})", null)
    }
    @Deprecated("Activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 41) { chooser?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data)); chooser = null }
        if (requestCode == 42) {
            val id = synchronized(exportLock) { exportId }
            if (id != null) finishExportSelection(id, if (resultCode == RESULT_OK) data?.data else null)
        }
    }
    override fun onDestroy() {
        chooser?.onReceiveValue(null)
        synchronized(exportLock) { runCatching { exportStream?.close() }; exportStream = null; exportId = null; exportUri = null }
        if (!rendererGone) web.destroy(); super.onDestroy()
    }
}
