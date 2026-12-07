package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.PastelBentoCard
import com.example.ui.components.PastelCardTone
import com.example.ui.components.SegmentedTickProgressBar
import com.example.ui.components.StatusDotPill
import com.example.ui.components.Tactile2026Button
import com.example.ui.components.TactileButtonStyle
import com.example.ui.components.ThemeModeQuickPill
import com.example.ui.theme.LocalAcasTheme

/**
 * Clean 2026 Soft Bento Fair-Play Disclaimer & Onboarding Screen.
 * Features airy pastel bento cards, white status pills, custom SVG vector icons,
 * a live segmented vertical-tick progress bar, and tactile spring confirmation controls.
 */
@Composable
fun OnboardingScreen(
    onAcceptAndEnter: () -> Unit,
    onToggleTheme: () -> Unit = {}
) {
    val palette = LocalAcasTheme.current
    val cs = MaterialTheme.colorScheme
    var acknowledged by rememberSaveable { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Minimal Editorial Header Bar (Logo emblem + Short name + Light/Dark toggle)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = androidx.compose.ui.graphics.Color.White,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (palette.isDark) palette.outlineSubtle else androidx.compose.ui.graphics.Color(0x180F172A)
                        ),
                        shadowElevation = if (palette.isDark) 0.dp else 3.dp,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_acas_brand_mark),
                            contentDescription = "Acas App Logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(5.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = cs.onBackground
                        )
                        Text(
                            text = "Multi-Engine & AI Coach Suite",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
                ThemeModeQuickPill(
                    isDark = palette.isDark,
                    onToggle = onToggleTheme
                )
            }

            // Card 1 — Soft Peach Fair-Play Commitment Card with Segmented Vertical-Tick Bar
            PastelBentoCard(
                tone = PastelCardTone.PEACH,
                contentPadding = PaddingValues(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusDotPill(
                        label = "Fair Play",
                        dotColor = cs.secondary
                    )
                    Icon(
                        painter = painterResource(id = R.drawable.ic_svg_shield_check),
                        contentDescription = "Fair Play Policy",
                        tint = palette.tickActiveWarm,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.onboarding_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface
                    )
                    Text(
                        text = stringResource(R.string.onboarding_fair_play_notice),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant
                    )
                }

                SegmentedTickProgressBar(
                    progress = if (acknowledged) 1f else 0.50f,
                    label = if (acknowledged) "Ready to enter Acas" else "Setup Progress",
                    activeColor = if (acknowledged) cs.primary else palette.tickActiveWarm,
                    showDividerAbove = true
                )
            }

            // Card 2 — Soft Periwinkle Hybrid Engine & Any-LLM Card
            PastelBentoCard(
                tone = PastelCardTone.PERIWINKLE,
                contentPadding = PaddingValues(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusDotPill(
                        label = "Hybrid AI",
                        dotColor = cs.primary
                    )
                    Icon(
                        painter = painterResource(id = R.drawable.ic_svg_cpu_spark),
                        contentDescription = "Local Engines & Custom LLMs",
                        tint = cs.secondary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Local UCI Engines & Any LLM Coach",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface
                    )
                    Text(
                        text = "Analyze with local chess search or an external engine. Run supported GGUF coach models on-device or connect an OpenAI-compatible endpoint.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant
                    )
                }
            }

            // Card 3 — Soft Lavender Open-Source Attribution Card
            PastelBentoCard(
                tone = PastelCardTone.LAVENDER,
                contentPadding = PaddingValues(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusDotPill(
                        label = "Open Source",
                        dotColor = cs.primary
                    )
                    Icon(
                        painter = painterResource(id = R.drawable.ic_svg_book_open),
                        contentDescription = "Open Source Licenses",
                        tint = cs.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Text(
                    text = stringResource(R.string.onboarding_licenses_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }

            // Interactive Ceramic Tactile Consent Toggle Card
            val consentInteraction = remember { MutableInteractionSource() }
            val consentPressed by consentInteraction.collectIsPressedAsState()
            val consentScale by animateFloatAsState(
                targetValue = if (consentPressed) 0.98f else 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                label = "consent_card_scale"
            )
            val consentBorder by animateColorAsState(
                targetValue = if (acknowledged) cs.primary.copy(alpha = 0.72f) else cs.outlineVariant.copy(alpha = 0.75f),
                label = "consent_border"
            )
            val consentShape = RoundedCornerShape(22.dp)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .scale(consentScale)
                    .shadow(if (palette.isDark) 0.dp else 2.dp, consentShape, spotColor = Color(0x10342566))
                    .clip(consentShape)
                    .background(palette.cardCeramic)
                    .border(if (acknowledged) 1.5.dp else 1.dp, consentBorder, consentShape)
                    .clickable(
                        interactionSource = consentInteraction,
                        indication = ripple(color = cs.primary),
                        role = Role.Checkbox,
                        onClick = { acknowledged = !acknowledged }
                    )
                    .semantics(mergeDescendants = true) {}
                    .testTag("fair_play_checkbox")
                    .padding(horizontal = 16.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(28.dp)
                ) {
                    if (acknowledged) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_svg_check_circle),
                            contentDescription = "Accepted",
                            tint = Color.Unspecified,
                            modifier = Modifier.size(26.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .border(2.dp, cs.outline, CircleShape)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.onboarding_confirm_checkbox),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (acknowledged) FontWeight.SemiBold else FontWeight.Normal,
                    color = cs.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }

            // Primary Iris-Violet Tactile Pill Action Button
            Tactile2026Button(
                text = stringResource(R.string.onboarding_enter_arena),
                onClick = onAcceptAndEnter,
                enabled = acknowledged,
                style = TactileButtonStyle.PRIMARY_VIOLET,
                trailingIconRes = R.drawable.ic_svg_arrow_right,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("accept_fair_play_button")
            )

            Spacer(Modifier.height(12.dp))
        }
    }
}

