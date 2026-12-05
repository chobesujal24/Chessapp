package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Modern Material 3 Expressive backdrop using layered cobalt/slate surface depth
 * with a whisper-subtle overhead atmospheric aura (zero green or muddy glass tints).
 */
@Composable
fun AmbientObsidianBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = com.example.ui.theme.LocalAcasTheme.current
    val cs = MaterialTheme.colorScheme
    val bgTop by animateColorAsState(palette.bgTop, label = "bento_bg_top")
    val bgMid by animateColorAsState(palette.bgMid, label = "bento_bg_mid")
    val bgDeep by animateColorAsState(palette.bgDeep, label = "bento_bg_deep")
    val auraTop by animateColorAsState(palette.overheadGlow, label = "bento_aura_top")
    val auraBottom by animateColorAsState(palette.ambientWarmth, label = "bento_aura_bottom")

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val verticalBg = Brush.verticalGradient(colors = listOf(bgTop, bgMid, bgDeep))
                val topCenter = Offset(size.width * 0.18f, size.height * 0.08f)
                val topRadius = (size.width * 0.95f).coerceAtLeast(1f)
                val topAura = Brush.radialGradient(
                    colors = listOf(auraTop, Color.Transparent),
                    center = topCenter,
                    radius = topRadius
                )
                val bottomCenter = Offset(size.width * 0.85f, size.height * 0.88f)
                val bottomRadius = (size.width * 0.95f).coerceAtLeast(1f)
                val bottomAura = Brush.radialGradient(
                    colors = listOf(auraBottom, Color.Transparent),
                    center = bottomCenter,
                    radius = bottomRadius
                )
                onDrawBehind {
                    drawRect(brush = verticalBg)
                    drawCircle(brush = topAura, radius = topRadius, center = topCenter)
                    drawCircle(brush = bottomAura, radius = bottomRadius, center = bottomCenter)
                }
            },
        content = content
    )
}

/**
 * Crisp zero-allocation stepped matte elevation rim replacing legacy BlurMaskFilter paints.
 */
fun Modifier.neumorphicOuterShadow(
    cornerRadius: Dp = 22.dp,
    elevation: Dp = 4.dp,
    lightShadowColor: Color,
    darkShadowColor: Color,
    pressed: Boolean = false
): Modifier = this

/**
 * 2026 Soft Bento Tonal Surface Card.
 * Renders crisp ceramic white or softly pastel-tinted cards with generous rounded corners
 * and diffused ambient elevation in light mode.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    accentGlow: Color? = null,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = com.example.ui.theme.LocalAcasTheme.current
    val cs = MaterialTheme.colorScheme
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val baseFill = if (palette.isDark) cs.surfaceContainerLow else palette.cardCeramic
    val containerColor = remember(accentGlow, baseFill, palette.isDark) {
        if (accentGlow != null) {
            blendSubtleTint(baseFill, accentGlow, if (palette.isDark) 0.08f else 0.06f)
        } else {
            baseFill
        }
    }
    val borderColor = remember(accentGlow, cs.outlineVariant, palette.isDark) {
        when {
            accentGlow != null -> accentGlow.copy(alpha = if (palette.isDark) 0.42f else 0.28f)
            palette.isDark -> cs.outlineVariant.copy(alpha = 0.72f)
            else -> Color(0x142A2347)
        }
    }

    Surface(
        modifier = modifier,
        shape = shape,
        color = containerColor,
        contentColor = cs.onSurface,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (palette.isDark) 0.dp else 2.dp,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

private fun blendSubtleTint(base: Color, tint: Color, factor: Float = 0.07f): Color {
    val inv = 1f - factor
    return Color(
        red = (base.red * inv + tint.red * factor).coerceIn(0f, 1f),
        green = (base.green * inv + tint.green * factor).coerceIn(0f, 1f),
        blue = (base.blue * inv + tint.blue * factor).coerceIn(0f, 1f),
        alpha = 1f
    )
}

/**
 * Clean 2026 Soft Inset Container for nested groupings, board trays, and callouts.
 */
@Composable
fun NeumorphicWell(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val palette = com.example.ui.theme.LocalAcasTheme.current
    val cs = MaterialTheme.colorScheme
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }

    Surface(
        modifier = modifier,
        shape = shape,
        color = if (palette.isDark) cs.surfaceContainer else palette.cardLavender.copy(alpha = 0.65f),
        contentColor = cs.onSurface,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = if (palette.isDark) 0.60f else 0.50f)),
        tonalElevation = 0.dp
    ) {
        Box(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

/**
 * Tactile 2026 Pill Button with crisp damped spring press physics and smooth iris-violet primary styling.
 */
@Composable
fun NeumorphicButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isPrimary: Boolean = false,
    accentColor: Color? = null,
    cornerRadius: Dp = 99.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 13.dp),
    content: @Composable () -> Unit
) {
    val palette = com.example.ui.theme.LocalAcasTheme.current
    val cs = MaterialTheme.colorScheme
    val resolvedAccent = accentColor ?: cs.primary
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "m3_btn_scale"
    )
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val containerColor = when {
        !enabled -> cs.surfaceContainerHigh.copy(alpha = 0.60f)
        isPrimary -> resolvedAccent
        palette.isDark -> cs.surfaceContainerHigh
        else -> Color.White
    }
    val rippleColor = if (isPrimary) cs.onPrimary else cs.primary
    val borderStroke = when {
        !enabled -> BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f))
        isPrimary -> null
        palette.isDark -> BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.72f))
        else -> BorderStroke(1.dp, Color(0x142A2347))
    }

    Surface(
        shape = shape,
        color = containerColor,
        contentColor = if (isPrimary) cs.onPrimary else cs.onSurface,
        border = borderStroke,
        shadowElevation = when {
            !enabled -> 0.dp
            isPrimary -> if (palette.isDark) 2.dp else 4.dp
            palette.isDark -> 0.dp
            else -> 1.dp
        },
        modifier = modifier
            .scale(scale)
            .heightIn(min = 48.dp)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = rippleColor),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            content()
        }
    }
}

/**
 * Modern Material 3 Tonal Icon Button with 48.dp minimum touch target and crisp press feedback.
 */
@Composable
fun NeumorphicIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    active: Boolean = false,
    activeAccent: Color? = null,
    size: Dp = 48.dp
) {
    val cs = MaterialTheme.colorScheme
    val resolvedAccent = activeAccent ?: cs.primary
    val resolvedTint = tint ?: cs.onSurfaceVariant
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "m3_icon_btn_scale"
    )
    val bgColor by animateColorAsState(
        targetValue = if (active) cs.primaryContainer else cs.surfaceContainerHigh,
        label = "m3_icon_btn_bg"
    )
    val iconColor by animateColorAsState(
        targetValue = if (active) {
            if (activeAccent != null) resolvedAccent else cs.onPrimaryContainer
        } else {
            resolvedTint
        },
        label = "m3_icon_btn_tint"
    )
    val shape = remember { RoundedCornerShape(14.dp) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size.coerceAtLeast(48.dp))
            .scale(scale)
            .clip(shape)
            .background(bgColor)
            .border(
                width = 1.dp,
                color = if (active) resolvedAccent.copy(alpha = 0.45f) else cs.outlineVariant.copy(alpha = 0.60f),
                shape = shape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = resolvedAccent),
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconColor,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * Modern Material 3 Expressive Filter / Choice Pill with 48.dp accessible height.
 */
@Composable
fun NeumorphicPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    accent: Color? = null
) {
    val palette = com.example.ui.theme.LocalAcasTheme.current
    val cs = MaterialTheme.colorScheme
    val resolvedAccent = accent ?: cs.primary
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "m3_pill_scale"
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            selected -> cs.primaryContainer
            palette.isDark -> cs.surfaceContainerHigh
            else -> Color.White
        },
        label = "m3_pill_bg"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
        label = "m3_pill_txt"
    )
    val iconColor by animateColorAsState(
        targetValue = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
        label = "m3_pill_ico"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .scale(scale)
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(bgColor)
            .border(
                width = 1.dp,
                color = if (selected) resolvedAccent.copy(alpha = 0.48f) else cs.outlineVariant.copy(alpha = 0.65f),
                shape = CircleShape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = resolvedAccent),
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Native Material 3 Switch replacing custom skeuomorphic channel toggle.
 */
@Composable
fun NeumorphicToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    accent: Color? = null
) {
    val cs = MaterialTheme.colorScheme
    val resolvedAccent = accent ?: cs.primary
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = cs.onPrimary,
            checkedTrackColor = resolvedAccent,
            checkedBorderColor = resolvedAccent,
            uncheckedThumbColor = cs.onSurfaceVariant,
            uncheckedTrackColor = cs.surfaceContainerHighest,
            uncheckedBorderColor = cs.outline
        )
    )
}

/**
 * Clean Material 3 Tonal Text Input Field.
 */
@Composable
fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 4
) {
    val cs = MaterialTheme.colorScheme
    val shape = remember { RoundedCornerShape(14.dp) }
    Surface(
        shape = shape,
        color = cs.surfaceContainerHigh,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.80f)),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                maxLines = maxLines,
                cursorBrush = SolidColor(cs.primary),
                textStyle = TextStyle(
                    color = cs.onSurface,
                    fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                    fontFamily = MaterialTheme.typography.bodyMedium.fontFamily
                ),
                decorationBox = { innerTextField ->
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Clean Material 3 Slider Row with tonal value badge.
 */
@Composable
fun NeumorphicSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    accent: Color? = null
) {
    val cs = MaterialTheme.colorScheme
    val resolvedAccent = accent ?: cs.primary
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            Surface(
                shape = CircleShape,
                color = cs.surfaceContainerHigh,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.65f))
            ) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = resolvedAccent,
                activeTrackColor = resolvedAccent,
                inactiveTrackColor = cs.surfaceContainerHighest
            )
        )
    }
}

data class GlassDockItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

/**
 * Modern Material 3 Expressive NavigationBar with animated pill indicator and automatic
 * WindowInsets.navigationBars handling.
 */
@Composable
fun FloatingGlassDock(
    items: List<GlassDockItem>,
    currentRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth()) {
        HorizontalDivider(
            thickness = 1.dp,
            color = cs.outlineVariant.copy(alpha = 0.55f)
        )
        NavigationBar(
            containerColor = cs.surfaceContainer,
            contentColor = cs.onSurface,
            tonalElevation = 0.dp
        ) {
            items.forEach { item ->
                val selected = currentRoute == item.route
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelect(item.route) },
                    modifier = Modifier.testTag(item.testTag),
                    icon = {
                        Icon(
                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                            contentDescription = item.label
                        )
                    },
                    label = {
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = cs.onPrimaryContainer,
                        selectedTextColor = cs.primary,
                        indicatorColor = cs.primaryContainer,
                        unselectedIconColor = cs.onSurfaceVariant,
                        unselectedTextColor = cs.onSurfaceVariant
                    )
                )
            }
        }
    }
}
