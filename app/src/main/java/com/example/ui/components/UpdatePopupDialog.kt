package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.UpdatePreferencesConfig
import com.example.ui.theme.LocalAcasTheme
import com.example.update.AppUpdateState
import com.example.update.UpdateUiState
import com.example.update.isUserFacingReleaseNote
import java.util.Locale

@Composable
fun UpdatePopupDialog(
    updateState: UpdateUiState,
    updatePrefs: UpdatePreferencesConfig,
    onDismiss: () -> Unit,
    onCheckNow: () -> Unit,
    onApplyOta: () -> Unit,
    onDownloadApk: () -> Unit,
    onCancelDownload: () -> Unit,
    canInstallPackages: () -> Boolean,
    buildInstallIntent: () -> Intent?,
    buildUnknownSourcesIntent: () -> Intent
) {
    val theme = LocalAcasTheme.current
    val context = LocalContext.current
    val manifest = updateState.latestManifest
    val mandatory = manifest?.mandatory == true && (updateState.hasApkUpdate || updateState.isVerifiedReady)
    val busy = updateState.isChecking || updateState.isDownloading
    val title = when {
        updateState.errorMessage != null -> "Update unavailable"
        updateState.status is AppUpdateState.Verifying -> "Verifying update"
        updateState.isDownloading -> "Downloading update"
        updateState.isChecking -> "Checking for updates"
        updateState.isVerifiedReady -> "Ready to install"
        updateState.hasApkUpdate -> "Update available"
        updateState.hasOtaUpdate -> "Quick update available"
        updateState.status is AppUpdateState.UpToDate -> "You're up to date"
        updateState.status is AppUpdateState.HotPatchApplied -> "Quick update applied"
        else -> "App updates"
    }
    Dialog(onDismissRequest = { if (!mandatory) onDismiss() }, properties = DialogProperties(
        dismissOnBackPress = !mandatory, dismissOnClickOutside = !mandatory, usePlatformDefaultWidth = false
    )) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(max = 720.dp)
                .clip(RoundedCornerShape(26.dp)).background(theme.surfaceHigh)
                .border(1.dp, theme.outlineSubtle, RoundedCornerShape(26.dp))
                .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(theme.accentContainer), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = theme.accentBright)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("APP UPDATES", style = MaterialTheme.typography.labelSmall, letterSpacing = 1.4.sp, color = theme.accentBright, fontWeight = FontWeight.Bold)
                    Text(title, style = MaterialTheme.typography.titleLarge, color = theme.textPrimary, fontWeight = FontWeight.Bold)
                }
                if (!mandatory) NeumorphicIconButton(icon = Icons.Filled.Close, contentDescription = "Close update dialog", onClick = onDismiss, modifier = Modifier.testTag("update_dialog_close"))
            }
            Text("${updatePrefs.updateChannel.uppercase(Locale.ROOT)} CHANNEL  ·  OTA ${updateState.installedOtaVersion}", style = MaterialTheme.typography.labelSmall, color = theme.textSecondary, letterSpacing = 0.8.sp)

            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(theme.neuWellFill)
                .border(1.dp, theme.outlineSubtle, RoundedCornerShape(16.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("INSTALLED", style = MaterialTheme.typography.labelSmall, color = theme.textSecondary)
                        Text(updateState.currentVersionName, style = MaterialTheme.typography.titleMedium, color = theme.textPrimary, fontWeight = FontWeight.SemiBold)
                        Text("Build ${updateState.currentVersionCode}", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
                    }
                    if (manifest != null && (updateState.hasApkUpdate || updateState.isVerifiedReady)) {
                        Text("→", color = theme.accentBright, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("AVAILABLE", style = MaterialTheme.typography.labelSmall, color = theme.accentBright)
                            Text(manifest.appVersionName, style = MaterialTheme.typography.titleMedium, color = theme.textPrimary, fontWeight = FontWeight.SemiBold)
                            Text("Build ${manifest.appVersionCode}", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
                        }
                    }
                }
                if (manifest != null && manifest.apkSizeBytes > 0 && (updateState.hasApkUpdate || updateState.isVerifiedReady)) {
                    Text("Download size  ·  ${String.format(Locale.ROOT, "%.1f", manifest.apkSizeBytes / (1024.0 * 1024.0))} MiB", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
                }
            }
            if (manifest != null && (updateState.hasApkUpdate || updateState.isVerifiedReady)) {
                val notes = manifest.changelog.filter(::isUserFacingReleaseNote).take(6)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("What's new", style = MaterialTheme.typography.titleSmall, color = theme.textPrimary, fontWeight = FontWeight.Bold)
                    if (notes.isEmpty()) Text("Release notes aren't available for this update.", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
                    notes.forEach { Text("•  $it", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary) }
                }
            }
            if (updateState.hasOtaUpdate && manifest != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Quick update  ·  ${manifest.hotPatchVersion}", style = MaterialTheme.typography.titleSmall, color = theme.textPrimary, fontWeight = FontWeight.Bold)
                    Text(manifest.hotPatchNotes.takeIf(::isUserFacingReleaseNote) ?: "Updates app resources without reinstalling.", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
                    NeumorphicButton(onClick = onApplyOta, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("update_apply_ota_button")) {
                        Text("Apply quick update", color = theme.textPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = theme.accentBright)
                Text(updateState.statusMessage.takeIf(::isUserFacingReleaseNote) ?: title, style = MaterialTheme.typography.bodySmall, color = if (updateState.errorMessage != null) theme.danger else theme.textSecondary)
            }
            if (updateState.isDownloading && updateState.status is AppUpdateState.Downloading) {
                if (updateState.downloadProgressKnown) {
                    LinearProgressIndicator(progress = { updateState.downloadProgress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = theme.accentBright, trackColor = theme.neuWellFill)
                    Text("${(updateState.downloadProgress.coerceIn(0f, 1f) * 100).toInt()}% downloaded", style = MaterialTheme.typography.labelSmall, color = theme.textSecondary)
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = theme.accentBright, trackColor = theme.neuWellFill)
                    Text("Downloading…", style = MaterialTheme.typography.labelSmall, color = theme.textSecondary)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Security, contentDescription = null, tint = theme.accentBright, modifier = Modifier.size(16.dp))
                Text(if (updateState.isVerifiedReady) "Download verified with SHA-256" else "APK checksum is checked before installation", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
            }
            if (manifest != null && (updateState.hasApkUpdate || updateState.isVerifiedReady)) {
                NeumorphicButton(onClick = {
                    if (updateState.isVerifiedReady) {
                        if (!canInstallPackages()) runCatching { context.startActivity(buildUnknownSourcesIntent()) }
                        else buildInstallIntent()?.let { runCatching { context.startActivity(it) } }
                    } else onDownloadApk()
                }, enabled = !busy, isPrimary = true, modifier = Modifier.fillMaxWidth().testTag(if (updateState.isVerifiedReady) "update_install_apk_button" else "update_download_apk_button")) {
                    Text(if (updateState.isVerifiedReady) { if (canInstallPackages()) "Install update" else "Allow installs in settings" } else "Download update", color = theme.onAccent, fontWeight = FontWeight.Bold)
                }
            }
            NeumorphicButton(onClick = if (updateState.isDownloading) onCancelDownload else onCheckNow, enabled = !updateState.isChecking, modifier = Modifier.fillMaxWidth().testTag(if (updateState.isDownloading) "update_cancel_download_button" else "update_check_now_button")) {
                Text(if (updateState.isDownloading) "Cancel download" else "Check for updates", color = theme.textPrimary, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
