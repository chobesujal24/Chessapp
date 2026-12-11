package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.live.LiveChessSite
import com.example.ui.components.NeumorphicPill
import com.example.ui.components.PastelBentoCard
import com.example.ui.components.PastelCardTone
import com.example.ui.components.StatusDotPill
import com.example.ui.components.Tactile2026Button
import com.example.ui.components.TactileButtonStyle
import com.example.ui.theme.LocalAcasTheme

/**
 * On-demand 2026 Soft Bento Live Arena Launcher shown before any Chromium WebView is instantiated,
 * eliminating cold-start renderer crashes and keeping RAM usage near zero until connected.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveArenaLauncherCard(
    activeSite: LiveChessSite,
    liteShieldEnabled: Boolean,
    onSelectSite: (LiveChessSite) -> Unit,
    onToggleLiteShield: (Boolean) -> Unit,
    onConnect: () -> Unit,
    onOpenOfflineBoard: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val palette = LocalAcasTheme.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            PastelBentoCard(
                tone = PastelCardTone.PERIWINKLE,
                contentPadding = PaddingValues(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusDotPill(
                        label = "Live Bridge",
                        dotColor = cs.secondary
                    )
                    Surface(
                        shape = CircleShape,
                        color = if (palette.isDark) palette.surfaceHigh else Color.White,
                        shadowElevation = if (palette.isDark) 0.dp else 2.dp,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_svg_nav_arena_filled),
                                contentDescription = "Live Chess Arena",
                                tint = cs.primary,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Live Chess Arena",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface
                    )
                    Text(
                        text = "On-demand live board bridge with real-time eval arrows and post-game Review.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant
                    )
                }

                Text(
                    text = "Select Platform",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurfaceVariant
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LiveChessSite.entries.forEach { site ->
                        val label = if (site == LiveChessSite.LICHESS) "${site.displayName} • Fast" else site.displayName
                        NeumorphicPill(
                            label = label,
                            selected = activeSite == site,
                            onClick = { onSelectSite(site) },
                            accent = cs.primary,
                            modifier = Modifier.testTag("live_launcher_site_${site.id}")
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (palette.isDark) palette.surfaceHigh else Color.White,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_svg_shield_check),
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Memory & Ad Shield",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface
                            )
                            Text(
                                text = "Blocks heavy browser engines & promo media",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = liteShieldEnabled,
                            onCheckedChange = onToggleLiteShield,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = cs.onPrimary,
                                checkedTrackColor = cs.primary,
                                uncheckedThumbColor = cs.onSurfaceVariant,
                                uncheckedTrackColor = cs.surfaceContainerHighest
                            )
                        )
                    }
                }

                Tactile2026Button(
                    text = "Connect to ${activeSite.displayName}",
                    onClick = onConnect,
                    style = TactileButtonStyle.PRIMARY_VIOLET,
                    trailingIconRes = R.drawable.ic_svg_arrow_right,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("live_connect_button")
                )

                Tactile2026Button(
                    text = "Open Offline Board & Review",
                    onClick = onOpenOfflineBoard,
                    style = TactileButtonStyle.CERAMIC_WHITE,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("live_open_offline_board_button")
                )
            }

            Spacer(Modifier.height(108.dp).navigationBarsPadding())
        }
    }
}

