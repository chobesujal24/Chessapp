package com.example.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.maia.MaiaTrainerHost
import com.example.ui.theme.LocalAcasTheme
import com.example.viewmodel.AcasMainViewModel
import org.json.JSONObject
import java.util.Locale

private fun cssColor(color: Color) = String.format(Locale.ROOT, "#%06x", color.toArgb() and 0xffffff)

@Composable
fun MaiaTrainerPane(viewModel: AcasMainViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val theme = LocalAcasTheme.current
    val colors = remember(theme) {
        JSONObject().apply {
            put("--maia-bg", cssColor(theme.bgDeep)); put("--maia-surface", cssColor(theme.surfaceContainer))
            put("--maia-field", cssColor(theme.surfaceHigh)); put("--maia-outline", cssColor(theme.outline))
            put("--maia-text", cssColor(theme.textPrimary)); put("--maia-muted", cssColor(theme.textSecondary))
            put("--maia-accent", cssColor(theme.accentPrimary)); put("--maia-on-accent", cssColor(theme.onAccent))
            put("--maia-accent-bg", cssColor(theme.accentContainer)); put("--maia-danger", cssColor(theme.danger))
            put("--maia-danger-bg", cssColor(theme.dangerContainer))
        }.toString()
    }
    val themeScript = "(() => {const s=document.documentElement.style; Object.entries($colors).forEach(([k,v])=>s.setProperty(k,v)); s.colorScheme='${if (theme.isDark) "dark" else "light"}';})()"
    val currentTheme by rememberUpdatedState(themeScript)
    val holder = remember { arrayOfNulls<MaiaTrainerHost>(1) }
    val chooserOwner = remember { arrayOfNulls<MaiaTrainerHost>(1) }
    val exportOwner = remember { arrayOfNulls<MaiaTrainerHost>(1) }
    var rendererFailed by remember { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        chooserOwner[0]?.onChooserResult(result.resultCode, result.data)
        chooserOwner[0] = null
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        exportOwner[0]?.onExportResult(result.resultCode, result.data)
        exportOwner[0] = null
    }
    DisposableEffect(viewModel) {
        // Free the prediction WebView before the memory-heavy trainer starts.
        viewModel.prepareNeuralMaiaTraining()
        onDispose {
            holder[0]?.dispose(); holder[0] = null
            viewModel.refreshNeuralMaiaSelection()
        }
    }
    if (rendererFailed) {
        Column(
            modifier = modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
        ) {
            Text(
                text = "Maia stopped, possibly because the device ran out of memory. An unfinished run was not saved.",
                color = theme.textPrimary,
                textAlign = TextAlign.Center
            )
            Button(onClick = { generation++; rendererFailed = false }) { Text("Restart trainer") }
        }
    } else {
        key(generation) {
            AndroidView(modifier = modifier.fillMaxSize().testTag("doppelmaia_trainer"),
                factory = { ctx ->
                    val host = MaiaTrainerHost(ctx, launchChooser = { chooserOwner[0] = holder[0]; picker.launch(it) },
                        launchExport = { exportOwner[0] = holder[0]; exporter.launch(it) },
                        onModelChanged = { Toast.makeText(context, "Maia selection updated.", Toast.LENGTH_SHORT).show() },
                        onRendererGone = { rendererFailed = true })
                    holder[0] = host
                    host.create().also { host.setTheme(currentTheme) }
                },
                update = { holder[0]?.setTheme(currentTheme) },
                onRelease = { web ->
                    holder[0]?.let { host -> if (host.view === web) { host.dispose(); holder[0] = null } }
                })
        }
    }
}
