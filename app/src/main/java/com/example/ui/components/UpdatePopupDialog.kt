package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
    val isMandatoryApk = (updateState.status as? AppUpdateState.ApkAvailable)?.mandatory == true

    Dialog(
        onDismissRequest = { if (!isMandatoryApk) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !isMandatoryApk,
            dismissOnClickOutside = !isMandatoryApk,
            usePlatformDefaultWidth = false
        )
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .heightIn(max = 720.dp),
            cornerRadius = 26.dp,
            accentGlow = when {
                updateState.errorMessage != null -> theme.danger
                updateState.isVerifiedReady || updateState.hasApkUpdate -> theme.accentBright
                updateState.hasOtaUpdate -> theme.tertiary
                else -> theme.secondary
            },
            contentPadding = PaddingValues(18.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(theme.accentContainer)
                                .border(1.dp, theme.accentPrimary.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SystemUpdate,
                                contentDescription = "In-App Updates",
                                tint = theme.accentBright,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "What's new",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = theme.textPrimary
                            )
                            Text(
                                text = "v${updateState.currentVersionName} (${updateState.currentVersionCode}) • OTA #${updateState.installedOtaVersion}",
                                style = MaterialTheme.typography.labelSmall,
                                color = theme.textSecondary
                            )
                        }
                    }

                    if (!isMandatoryApk) {
                        NeumorphicIconButton(
                            icon = Icons.Filled.Close,
                            contentDescription = "Close update dialog",
                            onClick = onDismiss,
                            modifier = Modifier.testTag("update_dialog_close")
                        )
                    }
                }

                // Channel + Security status pills
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(theme.neuWellFill)
                            .border(1.dp, theme.outlineSubtle, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "Channel: ${updatePrefs.updateChannel.uppercase()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.accentBright,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(theme.neuWellFill)
                            .border(1.dp, theme.outlineSubtle, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Security,
                                contentDescription = null,
                                tint = theme.secondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (updateState.isVerifiedReady) "SHA-256 verified" else "SHA-256 on download",
                                style = MaterialTheme.typography.labelSmall,
                                color = theme.textSecondary
                            )
                        }
                    }
                }

                // A release card, not a generic settings form: the installed build and the
                // next destination are visible before the user chooses an action.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(Brush.linearGradient(listOf(theme.accentContainer, theme.neuWellFill, theme.surfaceHigh)))
                        .border(1.dp, theme.accentPrimary.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = when {
                                updateState.isVerifiedReady -> "READY FOR TAKEOFF"
                                updateState.hasApkUpdate -> "A NEW CHAPTER"
                                updateState.hasOtaUpdate -> "A SMALL REFRESH"
                                updateState.isChecking -> "LOOKING AHEAD"
                                else -> "YOUR NEXT MOVE"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            letterSpacing = 1.6.sp,
                            color = theme.accentBright,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = when {
                                updateState.isVerifiedReady -> "Ready when you are."
                                updateState.hasApkUpdate -> "A better game awaits."
                                updateState.hasOtaUpdate -> "Fresh ideas, instantly."
                                else -> "Stay a move ahead."
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = theme.textPrimary
                        )
                        Text(
                            text = if (manifest != null && updateState.hasApkUpdate)
                                "Installed ${updateState.currentVersionName}  →  ${manifest.appVersionName}"
                            else "Your app, thoughtfully kept up to date.",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.textSecondary
                        )
                    }
                }

                // Status Well
                NeumorphicWell(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when {
                                updateState.isChecking || updateState.isDownloading -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = theme.accentBright
                                    )
                                }
                                updateState.errorMessage != null -> {
                                    Icon(
                                        imageVector = Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = theme.danger,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                updateState.status is AppUpdateState.UpToDate ||
                                    updateState.status is AppUpdateState.HotPatchApplied ||
                                    updateState.isVerifiedReady -> {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = theme.accentBright,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                else -> {
                                    Icon(
                                        imageVector = Icons.Filled.Bolt,
                                        contentDescription = null,
                                        tint = theme.tertiary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                text = updateState.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (updateState.errorMessage != null) theme.danger else theme.textPrimary
                            )
                        }

                        if (updateState.isDownloading) {
                            LinearProgressIndicator(
                                progress = { updateState.downloadProgress.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape),
                                color = theme.accentBright,
                                trackColor = theme.surfaceHigh
                            )
                            Text(
                                text = "${(updateState.downloadProgress * 100).toInt()}% downloaded",
                                style = MaterialTheme.typography.labelSmall,
                                color = theme.textSecondary
                            )
                        }
                    }
                }

                // Tier 1: Instant Hot-Patch OTA Card
                if (updateState.hasOtaUpdate && manifest != null) {
                    NeumorphicWell(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 16.dp,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "QUICK REFRESH  ·  v${manifest.hotPatchVersion}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = theme.tertiary
                            )
                            Text(
                                text = manifest.hotPatchNotes.ifBlank {
                                    "Live-updates WebView bridge scripts, opening repertoire, and coach prompts with zero reinstall."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.textSecondary
                            )
                            NeumorphicButton(
                                onClick = onApplyOta,
                                enabled = !updateState.isDownloading && !updateState.isChecking,
                                isPrimary = true,
                                accentColor = theme.tertiary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("update_apply_ota_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Bolt,
                                    contentDescription = null,
                                    tint = theme.onAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Apply Instant Hot-Patch",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = theme.onAccent
                                )
                            }
                        }
                    }
                }

                // Tier 2: Full APK Release + Changelog
                if (manifest != null && (updateState.hasApkUpdate || updateState.isVerifiedReady)) {
                    NeumorphicWell(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 16.dp,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val sizeMb = if (manifest.apkSizeBytes > 0L) {
                                " • ${"%.1f".format(manifest.apkSizeBytes / (1024.0 * 1024.0))} MB"
                            } else ""
                            Text(
                                text = "APP RELEASE  ·  ${manifest.appVersionName}  ·  build ${manifest.appVersionCode}$sizeMb",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = theme.accentBright
                            )
                            if (manifest.changelog.isNotEmpty()) {
                                manifest.changelog.take(6).forEach { note ->
                                    Text(
                                        text = "• $note",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = theme.textSecondary
                                    )
                                }
                            }
                            if (updateState.isVerifiedReady) {
                                NeumorphicButton(
                                    onClick = {
                                        if (!canInstallPackages()) {
                                            runCatching { context.startActivity(buildUnknownSourcesIntent()) }
                                        } else {
                                            buildInstallIntent()?.let { intent ->
                                                runCatching { context.startActivity(intent) }
                                            }
                                        }
                                    },
                                    isPrimary = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("update_install_apk_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.InstallMobile,
                                        contentDescription = null,
                                        tint = theme.onAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (canInstallPackages()) "Install Verified APK" else "Allow Unknown Apps & Install",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = theme.onAccent
                                    )
                                }
                            } else {
                                NeumorphicButton(
                                    onClick = onDownloadApk,
                                    enabled = !updateState.isDownloading && !updateState.isChecking,
                                    isPrimary = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("update_download_apk_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Download,
                                        contentDescription = null,
                                        tint = theme.onAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Download & Verify APK",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = theme.onAccent
                                    )
                                }
                            }
                        }
                    }
                }

                // Footer action row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (updateState.isDownloading) {
                        NeumorphicButton(
                            onClick = onCancelDownload,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("update_cancel_download_button")
                        ) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelLarge,
                                color = theme.danger,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        NeumorphicButton(
                            onClick = onCheckNow,
                            enabled = !updateState.isChecking,
                            isPrimary = !updateState.hasApkUpdate && !updateState.hasOtaUpdate && !updateState.isVerifiedReady,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("update_check_now_button")
                        ) {
                            val onBtn = if (!updateState.hasApkUpdate && !updateState.hasOtaUpdate && !updateState.isVerifiedReady) {
                                theme.onAccent
                            } else {
                                theme.textPrimary
                            }
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                tint = onBtn,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Check Now",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = onBtn
                            )
                        }
                    }
                }
            }
        }
    }
}
