package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalAcasTheme

/** An opt-in, softly raised action; navigation and ordinary filters stay flat. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    val palette = LocalAcasTheme.current
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.98f else 1f, label = "studio_action_press")
    val fill = when {
        !enabled -> colors.surfaceContainerHigh.copy(alpha = 0.55f)
        primary -> colors.primary
        palette.isDark -> colors.surfaceContainerHigh
        else -> colors.surface
    }
    val contentColor = when {
        !enabled -> colors.onSurfaceVariant.copy(alpha = 0.6f)
        primary -> colors.onPrimary
        else -> colors.onSurface
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier
            .scale(scale)
            .heightIn(min = 48.dp)
            .semantics { role = Role.Button },
        shape = shape,
        color = fill,
        contentColor = contentColor,
        border = BorderStroke(1.dp, if (primary) contentColor.copy(alpha = 0.14f) else colors.outlineVariant.copy(alpha = 0.8f)),
        shadowElevation = if (!enabled || pressed) 0.dp else if (palette.isDark) 1.dp else 2.dp,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(PaddingValues(horizontal = 14.dp, vertical = 11.dp)),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}
