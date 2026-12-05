package com.example.ui.debug

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/**
 * CompositionLocal controlling whether the Compose Recomposition Debugger overlay is active.
 * Defaults to false so production runs incur zero rendering or tracking overhead.
 */
val LocalRecompositionDebugEnabled = compositionLocalOf { false }

@Immutable
data class RecompositionNodeSnapshot(
    val tag: String,
    val totalCount: Int,
    val recentPerSec: Int,
    val isHotspot: Boolean
)

@Immutable
data class RecompositionSummary(
    val totalCount: Int = 0,
    val totalPerSec: Int = 0,
    val hotspotCount: Int = 0,
    val nodes: List<RecompositionNodeSnapshot> = emptyList()
)

private class NodeTracker {
    var totalCount: Int = 0
    private val timestamps = LongArray(64)
    private var cursor: Int = 0

    @Synchronized
    fun hit(nowMs: Long): Pair<Int, Int> {
        totalCount++
        timestamps[cursor] = nowMs
        cursor = (cursor + 1) % timestamps.size
        return totalCount to countRecentLocked(nowMs)
    }

    @Synchronized
    fun snapshot(tag: String, nowMs: Long): RecompositionNodeSnapshot {
        val recent = countRecentLocked(nowMs)
        return RecompositionNodeSnapshot(
            tag = tag,
            totalCount = totalCount,
            recentPerSec = recent,
            isHotspot = recent >= 4 || totalCount >= 12
        )
    }

    private fun countRecentLocked(nowMs: Long): Int {
        val cutoff = nowMs - 1000L
        var c = 0
        for (ts in timestamps) {
            if (ts >= cutoff && ts > 0L) c++
        }
        return c
    }
}

/**
 * Thread-safe non-reactive telemetry registry for Compose recomposition debugging.
 * Never mutates Compose Snapshot state directly during composition, preventing self-induced loops.
 */
object RecompositionDebugRegistry {
    private val nodes = ConcurrentHashMap<String, NodeTracker>()
    private val resetGeneration = AtomicInteger(0)

    fun currentGeneration(): Int = resetGeneration.get()

    fun record(tag: String): Pair<Int, Int> {
        val now = System.currentTimeMillis()
        val tracker = nodes.computeIfAbsent(tag) { NodeTracker() }
        return tracker.hit(now)
    }

    fun reset() {
        nodes.clear()
        resetGeneration.incrementAndGet()
    }

    fun snapshot(): RecompositionSummary {
        val now = System.currentTimeMillis()
        val list = nodes.entries
            .map { (tag, tracker) -> tracker.snapshot(tag, now) }
            .sortedWith(compareByDescending<RecompositionNodeSnapshot> { it.recentPerSec }.thenByDescending { it.totalCount })
        val total = list.sumOf { it.totalCount }
        val perSec = list.sumOf { it.recentPerSec }
        val hotspots = list.count { it.isHotspot }
        return RecompositionSummary(
            totalCount = total,
            totalPerSec = perSec,
            hotspotCount = hotspots,
            nodes = list.take(10)
        )
    }
}

private class LocalRecompRef {
    var count: Int = 0
    var recentPerSec: Int = 0
    var generation: Int = -1
}

private val HeatEmerald = Color(0xFF10B981)
private val HeatAmber = Color(0xFFF59E0B)
private val HeatCoral = Color(0xFFEF4444)

/**
 * Draw-phase non-reactive recomposition heat visualizer.
 * Increments a plain object counter inside SideEffect (zero Snapshot state mutations)
 * and renders a subtle heat-coded border + corner count badge only when [LocalRecompositionDebugEnabled] is true.
 */
fun Modifier.recompositionDebugger(
    tag: String,
    showBadge: Boolean = true
): Modifier = composed {
    if (!LocalRecompositionDebugEnabled.current) return@composed this

    val ref = remember(tag) { LocalRecompRef() }
    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }
    val pillPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
    }

    SideEffect {
        val gen = RecompositionDebugRegistry.currentGeneration()
        if (ref.generation != gen) {
            ref.generation = gen
            ref.count = 0
            ref.recentPerSec = 0
        }
        val (total, recent) = RecompositionDebugRegistry.record(tag)
        ref.count = total
        ref.recentPerSec = recent
    }

    this.drawWithContent {
        drawContent()
        val count = ref.count
        if (count <= 0) return@drawWithContent

        val isHot = ref.recentPerSec >= 4 || count >= 10
        val isWarm = !isHot && count >= 3
        val heatColor = when {
            isHot -> HeatCoral
            isWarm -> HeatAmber
            else -> HeatEmerald
        }
        val strokePx = (if (isHot) 2.2.dp else if (isWarm) 1.6.dp else 1.2.dp).toPx()
        val cornerPx = 12.dp.toPx()

        drawRoundRect(
            color = heatColor.copy(alpha = if (isHot) 0.85f else 0.62f),
            topLeft = Offset(strokePx / 2f, strokePx / 2f),
            size = Size(
                (size.width - strokePx).coerceAtLeast(1f),
                (size.height - strokePx).coerceAtLeast(1f)
            ),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
            style = Stroke(width = strokePx)
        )

        if (showBadge && size.width > 72.dp.toPx() && size.height > 28.dp.toPx()) {
            val label = if (ref.recentPerSec >= 2) "$tag ×$count (${ref.recentPerSec}/s)" else "$tag ×$count"
            textPaint.textSize = 9.5.sp.toPx()
            val textWidth = textPaint.measureText(label)
            val padH = 6.dp.toPx()
            val padV = 3.dp.toPx()
            val pillH = textPaint.textSize + padV * 2f
            val pillW = (textWidth + padH * 2f).coerceAtMost(size.width - 8.dp.toPx())
            val right = size.width - 4.dp.toPx()
            val left = (right - pillW).coerceAtLeast(4.dp.toPx())
            val top = 4.dp.toPx()
            val bottom = top + pillH

            drawIntoCanvas { canvas ->
                pillPaint.color = Color(0xD90E131D).toArgb()
                val rect = RectF(left, top, right, bottom)
                canvas.nativeCanvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, pillPaint)

                pillPaint.color = heatColor.toArgb()
                val dotR = 2.6.dp.toPx()
                canvas.nativeCanvas.drawCircle(left + padH * 0.7f, (top + bottom) / 2f, dotR, pillPaint)

                val baseline = top + padV - textPaint.ascent() * 0.86f
                canvas.nativeCanvas.drawText(
                    label,
                    left + padH + dotR * 2f,
                    baseline,
                    textPaint
                )
            }
        }
    }
}

/**
 * Draggable, collapsible floating developer HUD visualizing real-time Compose recomposition
 * counts, recomps/sec velocity, and top hot composables. Uses layout-phase offset reads so
 * dragging triggers zero recompositions.
 */
@Composable
fun FloatingRecompositionHud(
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var summary by remember { mutableStateOf(RecompositionDebugRegistry.snapshot()) }
    var expanded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            summary = RecompositionDebugRegistry.snapshot()
            delay(320L)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        val density = LocalDensity.current
        val maxWpx = with(density) { maxWidth.toPx() }
        val maxHpx = with(density) { maxHeight.toPx() }
        val hudApproxW = with(density) { (if (expanded) 264.dp else 232.dp).toPx() }
        val hudApproxH = with(density) { (if (expanded) 260.dp else 56.dp).toPx() }

        var offsetX by remember { mutableFloatStateOf(with(density) { 12.dp.toPx() }) }
        var offsetY by remember { mutableFloatStateOf(with(density) { 8.dp.toPx() }) }

        val statusDotColor = when {
            summary.totalPerSec >= 6 || summary.hotspotCount > 0 -> HeatCoral
            summary.totalPerSec >= 3 -> HeatAmber
            else -> HeatEmerald
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xE8101622),
            border = BorderStroke(1.dp, statusDotColor.copy(alpha = 0.48f)),
            shadowElevation = 10.dp,
            modifier = Modifier
                .offset {
                    IntOffset(
                        offsetX.coerceIn(0f, (maxWpx - hudApproxW).coerceAtLeast(0f)).roundToInt(),
                        offsetY.coerceIn(0f, (maxHpx - hudApproxH).coerceAtLeast(0f)).roundToInt()
                    )
                }
                .widthIn(min = 216.dp, max = 276.dp)
                .pointerInput(maxWpx, maxHpx, expanded) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX = (offsetX + dragAmount.x)
                            .coerceIn(0f, (maxWpx - hudApproxW).coerceAtLeast(0f))
                        offsetY = (offsetY + dragAmount.y)
                            .coerceIn(0f, (maxHpx - hudApproxH).coerceAtLeast(0f))
                    }
                }
                .testTag("recomposition_debug_hud")
        ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(statusDotColor)
                    )
                    Spacer(Modifier.width(7.dp))
                    Icon(
                        imageVector = Icons.Rounded.BugReport,
                        contentDescription = "Composition Debugger",
                        tint = Color(0xFF93C5FD),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { expanded = !expanded }
                            .testTag("recomp_hud_expand_toggle")
                    ) {
                        Text(
                            text = "${summary.totalCount} recomps • ${summary.totalPerSec}/s",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF8FAFC),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (summary.hotspotCount > 0) {
                                "${summary.hotspotCount} hot • Drag or tap"
                            } else {
                                "Stable • Drag or tap"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = if (summary.hotspotCount > 0) HeatAmber else Color(0xFF94A3B8),
                            maxLines = 1
                        )
                    }
                    IconButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("recomp_hud_chevron_btn")
                    ) {
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (expanded) "Collapse diagnostics" else "Expand diagnostics",
                            tint = Color(0xFFCBD5E1),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            RecompositionDebugRegistry.reset()
                            summary = RecompositionDebugRegistry.snapshot()
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("recomp_hud_reset_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reset recomposition counters",
                            tint = Color(0xFF93C5FD),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("recomp_hud_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Disable recomposition overlay",
                            tint = Color(0xFFFCA5A5),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp)
                    ) {
                        Text(
                            text = "TOP COMPOSABLES (LIVE)",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF94A3B8)
                        )
                        if (summary.nodes.isEmpty()) {
                            Text(
                                text = "Interact with the UI to capture triggers.",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF94A3B8)
                            )
                        } else {
                            val maxCount = summary.nodes.maxOf { it.totalCount }.coerceAtLeast(1)
                            summary.nodes.take(7).forEach { node ->
                                val barColor = when {
                                    node.isHotspot -> HeatCoral
                                    node.totalCount >= 3 -> HeatAmber
                                    else -> HeatEmerald
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = node.tag,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = Color(0xFFE2E8F0),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "×${node.totalCount} (${node.recentPerSec}/s)",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold,
                                            color = barColor
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF1E293B))
                                    ) {
                                        val frac = (node.totalCount.toFloat() / maxCount.toFloat()).coerceIn(0.08f, 1f)
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(frac)
                                                .height(3.dp)
                                                .clip(CircleShape)
                                                .background(barColor)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
