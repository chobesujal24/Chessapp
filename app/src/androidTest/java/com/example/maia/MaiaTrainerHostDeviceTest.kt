package com.example.maia

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class MaiaTrainerHostDeviceTest {
    @Test fun exportPickerResultReachesEmbeddedBridgeAndWritesSelectedFile() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val output = context.cacheDir.resolve("maia-host-export-test.json")
        output.delete()
        val done = CountDownLatch(1)
        val result = AtomicReference<String>()
        lateinit var host: MaiaTrainerHost
        instrumentation.runOnMainSync {
            host = MaiaTrainerHost(context, launchChooser = {}, launchExport = {
                if (it.action != Intent.ACTION_CREATE_DOCUMENT) {
                    result.set("Wrong picker intent"); done.countDown()
                } else {
                    host.onExportResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(output)))
                }
            }, onModelChanged = {}, onRendererGone = { result.set("Renderer stopped"); done.countDown() })
            val web = host.create()
            web.addJavascriptInterface(object {
                @JavascriptInterface fun done(message: String) { result.set(message); done.countDown() }
            }, "HostTest")
            val handler = Handler(Looper.getMainLooper())
            val poll = object : Runnable {
                var attempts = 0
                override fun run() {
                    if (done.count == 0L) return
                    web.evaluateJavascript("typeof window.maiaExportReady === 'function'") { ready ->
                        if (ready == "true") {
                            web.evaluateJavascript("""
                                window.maiaExportReady = (id, selected) => {
                                  if (!selected) { HostTest.done('Picker cancelled'); return; }
                                  const error = MaiaAndroid.writeExport(id, btoa('hello')) || MaiaAndroid.finishExport(id);
                                  HostTest.done(error || 'OK');
                                };
                                if (!MaiaAndroid.beginExport(7, 'test.json', 'application/json')) HostTest.done('Export refused');
                            """.trimIndent(), null)
                        } else if (++attempts < 80) handler.postDelayed(this, 250)
                        else { result.set("Trainer page did not initialize"); done.countDown() }
                    }
                }
            }
            handler.post(poll)
        }
        try {
            assertTrue("Export test timed out", done.await(30, TimeUnit.SECONDS))
            assertEquals("OK", result.get())
            assertEquals("hello", output.readText())
        } finally {
            instrumentation.runOnMainSync { host.dispose(); host.dispose() }
            output.delete()
        }
    }
}
