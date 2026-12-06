package com.example.maia

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import java.io.OutputStream

/** Owns the embedded trainer, its document-picker callbacks and its output stream. */
class MaiaTrainerHost(
    private val context: Context,
    private val launchChooser: (Intent) -> Unit,
    private val launchExport: (Intent) -> Unit,
    private val onModelChanged: () -> Unit,
    private val onRendererGone: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val prefs = context.getSharedPreferences("neural_maia", Context.MODE_PRIVATE)
    private val exportLock = Any()
    private var chooser: ValueCallback<Array<Uri>>? = null
    private var exportId: Int? = null
    private var exportUri: Uri? = null
    private var exportStream: OutputStream? = null
    private var exportSize = 0L
    @Volatile private var disposed = false
    private var rendererGone = false
    private var themeScript = ""
    lateinit var view: WebView
        private set

    fun create(): WebView {
        check(!disposed && !::view.isInitialized)
        view = MaiaWebView.create(context, onRendererGone = {
            rendererGone = true
            chooser?.onReceiveValue(null); chooser = null
            closeExport()
            if (!disposed) onRendererGone()
        }, onPageLoaded = { applyTheme(it) })
        view.addJavascriptInterface(Bridge(), "MaiaAndroid")
        view.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                chooser?.onReceiveValue(null)
                chooser = callback
                try { launchChooser(params.createIntent()) }
                catch (_: Exception) { chooser = null; callback.onReceiveValue(null) }
                return true
            }
        }
        view.loadUrl(MaiaWebView.TRAINER)
        return view
    }

    fun onChooserResult(resultCode: Int, data: Intent?) {
        val pending = chooser ?: return
        chooser = null
        pending.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
    }

    fun onExportResult(resultCode: Int, data: Intent?) {
        val id = synchronized(exportLock) { exportId } ?: return
        finishExportSelection(id, if (resultCode == Activity.RESULT_OK) data?.data else null)
    }

    /** Script is generated from app theme colors, never from page or network data. */
    fun setTheme(script: String) {
        if (themeScript == script) return
        themeScript = script
        if (::view.isInitialized && !disposed && !rendererGone) applyTheme(view)
    }
    private fun applyTheme(web: WebView) {
        if (!disposed && !rendererGone && themeScript.isNotEmpty()) web.evaluateJavascript(themeScript, null)
    }

    private fun finishExportSelection(id: Int, uri: Uri?) {
        synchronized(exportLock) {
            if (exportId != id) return
            exportUri = uri
            if (uri == null) exportId = null
        }
        if (!disposed && !rendererGone && ::view.isInitialized)
            view.evaluateJavascript("window.maiaExportReady($id,${uri != null})", null)
    }
    private fun closeExport() = synchronized(exportLock) {
        runCatching { exportStream?.close() }
        exportStream = null; exportId = null; exportUri = null; exportSize = 0
    }
    fun dispose() {
        if (disposed) return
        disposed = true
        chooser?.onReceiveValue(null); chooser = null
        closeExport()
        if (::view.isInitialized && !rendererGone) {
            view.stopLoading()
            view.removeJavascriptInterface("MaiaAndroid")
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
        }
    }

    private inner class Bridge {
        @JavascriptInterface fun useModel(id: String, elo: Int, opponentElo: Int, target: String) {
            if (disposed || (id != "base" && !id.matches(Regex("(?:(?:maia3|legacy)-[a-f0-9-]{36}|legacy-base-(?:1[1-9]00|2200))"))) || elo !in 600..2600 || opponentElo !in 600..2600 || target !in setOf("reply", "current")) return
            prefs.edit().putString("model", id).putInt("elo", elo).putInt("opponent_elo", opponentElo).putString("prediction_target", target).apply()
            handler.post { if (!disposed) onModelChanged() }
        }
        /**
         * The inference page reports model state here so a warm-up or a failure is
         * visible from the UI. The trainer page does not predict, so it only has to
         * accept the call and ignore it (the bridge stays identical on both pages).
         */
        @JavascriptInterface fun status(state: String, detail: String) { }
        @JavascriptInterface fun selectedModel(): String = prefs.getString("model", "") ?: ""
        @JavascriptInterface fun selfElo(): Int = prefs.getInt("elo", 1500)
        @JavascriptInterface fun opponentElo(): Int = prefs.getInt("opponent_elo", prefs.getInt("elo", 1500))
        @JavascriptInterface fun predictionTarget(): String = prefs.getString("prediction_target", "reply") ?: "reply"
        @JavascriptInterface fun clearModel() {
            if (disposed) return
            prefs.edit().remove("model").apply()
            handler.post { if (!disposed) onModelChanged() }
        }
        @JavascriptInterface fun beginExport(id: Int, name: String, mime: String): Boolean {
            if (disposed || id < 1 || name.length !in 1..100 || !name.matches(Regex("[a-zA-Z0-9._-]+")) || mime !in setOf("application/json", "application/octet-stream")) return false
            synchronized(exportLock) {
                if (exportId != null || disposed) return false
                exportId = id; exportUri = null; exportSize = 0
            }
            handler.post {
                if (!disposed) {
                    try { launchExport(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE, name)) }
                    catch (_: Exception) { finishExportSelection(id, null) }
                }
            }
            return true
        }
        @JavascriptInterface fun writeExport(id: Int, chunk: String): String = synchronized(exportLock) {
            try {
                check(!disposed && exportId == id && exportUri != null) { "No export file selected." }
                check(chunk.length <= 350_000) { "Export chunk too large." }
                val bytes = Base64.decode(chunk, Base64.NO_WRAP)
                check(exportSize + bytes.size <= 128L * 1024 * 1024) { "Export exceeds 128 MiB." }
                val stream = exportStream ?: (context.contentResolver.openOutputStream(exportUri!!, "wt")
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
    }
}
