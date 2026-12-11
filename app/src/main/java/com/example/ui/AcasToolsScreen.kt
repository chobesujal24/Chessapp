package com.example.ui


import android.text.TextPaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.Button
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.chess.GameStyleLearner
import com.example.chess.LearnedGameStyle
import com.example.chess.StylePlayerSide
import com.example.chess.Piece
import com.example.chess.PieceColor
import com.example.chess.PieceType
import com.example.chess.SoundPackPreset
import com.example.coach.CoachDetailLevel
import com.example.ui.ChessPieceRenderer.drawChessComPiece
import com.example.ui.components.FloatingDockReservedHeight
import com.example.ui.components.floatingDockBottomClearance
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassTextField
import com.example.ui.components.NeumorphicButton
import com.example.ui.components.NeumorphicIconButton
import com.example.ui.components.NeumorphicPill
import com.example.ui.components.NeumorphicSliderRow
import com.example.ui.components.NeumorphicToggle
import com.example.ui.components.NeumorphicWell
import com.example.ui.components.StudioActionButton
import com.example.ui.components.ThemeModeQuickPill
import com.example.ui.debug.recompositionDebugger
import com.example.ui.theme.AcasAppThemePalette
import com.example.ui.theme.AcasAppThemes
import com.example.ui.theme.AcasArrowPalettes
import com.example.ui.theme.AcasBoardThemes
import com.example.ui.theme.AcasFontChoice
import com.example.ui.theme.AcasI18n
import com.example.ui.theme.ArrowShapeStyle
import com.example.ui.theme.BoardSurfaceStyle
import com.example.ui.theme.BoardThemeColors
import com.example.ui.theme.LocalAcasTheme
import com.example.ui.theme.MotionSpeedPreset
import com.example.ui.theme.PieceVisualStyle
import com.example.viewmodel.AcasMainViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class AcasToolTab(val id: String, val label: String) {
    THEMES_SETTINGS("settings", "Themes & UI"),
    ADVANCED("advanced", "Advanced"),
    COACH_PROFILES("coaches", "Coaches"),
    ELO_EYE("eloeye", "EloEye"),
    DOPPEL_MAIA("doppelmaia", "DoppelMaia"),
    BOOK_SMITH("booksmith", "BookSmith"),
    ARCHIVE("archive", "Archive")
}

@Composable
fun AcasToolsScreen(
    viewModel: AcasMainViewModel,
    onOpenLoadedPositionInStudio: () -> Unit
) {
    val theme = LocalAcasTheme.current
    var selectedTab by rememberSaveable { mutableStateOf(AcasToolTab.THEMES_SETTINGS) }
    val pendingSubTab by viewModel.pendingToolsSubTab.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    LaunchedEffect(pendingSubTab) {
        val requested = pendingSubTab ?: return@LaunchedEffect
        AcasToolTab.entries.firstOrNull {
            it.name.equals(requested, ignoreCase = true) || it.id.equals(requested, ignoreCase = true)
        }?.let { target ->
            selectedTab = target
        }
        viewModel.consumePendingToolsSubTab()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .recompositionDebugger("Tools"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Settings Header + Two-Tier Update Button with Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Settings & Tactical Tools",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = theme.textPrimary
                    )
                    Text(
                        text = "v${updateState.currentVersionName} • ${if (updateState.installedOtaVersion > 0) "Hot-Patch #${updateState.installedOtaVersion}" else "Core Build"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.textSecondary
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeModeQuickPill(
                        isDark = theme.isDark,
                        onToggle = { viewModel.toggleLightDarkTheme() }
                    )
                    Box {
                        NeumorphicIconButton(
                            icon = Icons.Filled.SystemUpdate,
                            contentDescription = "Check App & OTA Updates",
                            active = updateState.hasUpdateBadge,
                            activeAccent = theme.accentBright,
                            tint = theme.textPrimary,
                            size = 48.dp,
                            onClick = { viewModel.openUpdateDialog() },
                            modifier = Modifier.testTag("tools_update_button")
                        )
                        if (updateState.hasUpdateBadge) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(theme.accentBright)
                                    .border(1.5.dp, theme.surface, CircleShape)
                            )
                        }
                    }
                }
            }

            // A quiet segmented tray: the active tab is raised, inactive tabs remain flat.
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .selectableGroup()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    AcasToolTab.entries.forEach { tab ->
                        ToolsSegment(
                            label = tab.label,
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            modifier = Modifier.testTag("tool_subtab_${tab.id}")
                        )
                    }
                }
            }

            key(selectedTab) {
                if (selectedTab == AcasToolTab.DOPPEL_MAIA) {
                    DoppelMaiaTab(viewModel, Modifier.weight(1f))
                } else Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (selectedTab) {
                        AcasToolTab.THEMES_SETTINGS -> ThemesAndCustomizationModule(viewModel)
                        AcasToolTab.ADVANCED -> AdvancedSettingsHub(viewModel)
                        AcasToolTab.COACH_PROFILES -> CoachProfilesGalleryModule(viewModel)
                        AcasToolTab.ELO_EYE -> EloEyeModule(viewModel)
                        AcasToolTab.DOPPEL_MAIA -> Unit
                        AcasToolTab.BOOK_SMITH -> BookSmithModule(viewModel)
                        AcasToolTab.ARCHIVE -> MatchArchiveModule(viewModel, onOpenLoadedPositionInStudio)
                    }
                    Spacer(Modifier.floatingDockBottomClearance(32.dp))
                }
            }
        }
    }
}

@Composable
private fun ToolsSegment(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    Surface(
        modifier = modifier.heightIn(min = 48.dp)
            .selectable(selected = selected, onClick = onClick, role = Role.Tab),
        shape = shape,
        color = if (selected) colors.surfaceContainerHigh else Color.Transparent,
        shadowElevation = if (selected) 1.dp else 0.dp,
        tonalElevation = 0.dp
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 17.dp, vertical = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                maxLines = 1)
        }
    }
}

// =========================================================================
// 1. FULL APP THEMES, CHESS.COM BOARDS, PRO ARROWS, MOTION & SOUND SETTINGS
// =========================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemesAndCustomizationModule(viewModel: AcasMainViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val theme = LocalAcasTheme.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var restoreJsonInput by remember { mutableStateOf("") }
    val boardImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.importCustomBoardImage(uri)
    }
    val pickBoardImage = { boardImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    // A. Full App Theme Gallery (5 Dark Architectural Themes + Alabaster Daylight Light Theme)
    GlassCard(
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Palette, contentDescription = null, tint = theme.accentBright, modifier = Modifier.size(20.dp))
            Column {
                Text("App Theme", style = MaterialTheme.typography.titleMedium, color = theme.textPrimary)
                Text("Adjust color and light or dark appearance across the app", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AcasAppThemes.forEach { appTheme ->
                AppThemeSwatchCard(
                    palette = appTheme,
                    selected = settings.selectedAppThemeId == appTheme.id,
                    onClick = { viewModel.selectAppTheme(appTheme.id) }
                )
            }
        }

        // Android Dynamic Color (moved from Board Overlays & Options — app theming
        // does not belong in gameplay overlays).
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Filled.Palette, contentDescription = null, tint = theme.accentBright, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Android Dynamic Color",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = theme.textPrimary
                )
                Text(
                    text = "Adapt Material 3 tones from system wallpaper (Android 12+)",
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.textSecondary
                )
            }
            Switch(
                checked = settings.useDynamicColor,
                onCheckedChange = { viewModel.setUseDynamicColor(it) },
                modifier = Modifier.testTag("studio_dynamic_color_switch")
            )
        }
    }

    // B. Board theme gallery, piece styles and sound packs
    GlassCard(
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.GridOn, contentDescription = null, tint = theme.accentBright, modifier = Modifier.size(20.dp))
            Column {
                Text("Board Themes", style = MaterialTheme.typography.titleMedium, color = theme.textPrimary)
                Text(
                    "${AcasBoardThemes.size} finishes · flat and textured styles",
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.textSecondary
                )
            }
        }

        val activeBoard = remember(settings.selectedBoardThemeId) {
            AcasBoardThemes.firstOrNull { it.id == settings.selectedBoardThemeId } ?: AcasBoardThemes.first()
        }
        val activePieceStyle = remember(settings.selectedPieceStyleId) {
            PieceVisualStyle.fromId(settings.selectedPieceStyleId)
        }

        // Keep a compact preview on phones and usable swatches at every width.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 560.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    BoardThemePreviewCard(
                        boardTheme = activeBoard,
                        customBoardFile = settings.customBoardFile,
                        pieceStyle = activePieceStyle,
                        spriteCache = viewModel.pieceSpriteCache,
                        onlineSpritesEnabled = settings.engineBoardTweaks.enableOnlineSprites,
                        modifier = Modifier.width(260.dp)
                    )
                    BoardThemeGallery(
                        selectedId = settings.selectedBoardThemeId,
                        customBoardFile = settings.customBoardFile,
                        onSelect = { if (it == "custom_image" && settings.customBoardFile.isBlank()) pickBoardImage() else viewModel.selectBoardTheme(it) },
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    BoardThemePreviewCard(
                        boardTheme = activeBoard,
                        customBoardFile = settings.customBoardFile,
                        pieceStyle = activePieceStyle,
                        spriteCache = viewModel.pieceSpriteCache,
                        onlineSpritesEnabled = settings.engineBoardTweaks.enableOnlineSprites,
                        modifier = Modifier.widthIn(max = 240.dp).fillMaxWidth()
                    )
                    BoardThemeGallery(
                        selectedId = settings.selectedBoardThemeId,
                        customBoardFile = settings.customBoardFile,
                        onSelect = { if (it == "custom_image" && settings.customBoardFile.isBlank()) pickBoardImage() else viewModel.selectBoardTheme(it) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NeumorphicButton(onClick = pickBoardImage, modifier = Modifier.weight(1f)) { Text("Choose board image") }
            if (settings.customBoardFile.isNotBlank()) {
                NeumorphicButton(onClick = { viewModel.resetCustomBoardImage() }) { Text("Reset") }
            }
        }
        Text("PNG, JPEG or WebP, up to 20 MB. The image is copied into private app storage and stretched to the board.",
            style = MaterialTheme.typography.bodySmall, color = theme.textMuted)

        Text("Piece Sets (${PieceVisualStyle.entries.size})", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
        Text(
            "Marble, chrome, gold leaf, carbon, neon, resin, stone & HD online sets",
            style = MaterialTheme.typography.bodySmall,
            color = theme.textMuted
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth().testTag("piece_style_carousel"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp)
        ) {
            items(PieceVisualStyle.entries.toList(), key = { it.id }) { ps ->
                PieceStyleSwatchCard(
                    pieceStyle = ps,
                    boardTheme = activeBoard,
                    spriteCache = viewModel.pieceSpriteCache,
                    onlineSpritesEnabled = settings.engineBoardTweaks.enableOnlineSprites,
                    selected = settings.selectedPieceStyleId == ps.id,
                    onClick = { viewModel.selectPieceStyle(ps.id) }
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = theme.secondary, modifier = Modifier.size(16.dp))
            Text("Move Sound Effects", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoundPackPreset.entries.forEach { sp ->
                NeumorphicPill(
                    label = sp.displayName,
                    selected = settings.selectedSoundPackId == sp.id,
                    accent = theme.secondary,
                    onClick = { viewModel.selectSoundPack(sp.id) }
                )
            }
        }
    }

    // C. Pro Arrow & Motion Customization Studio
    GlassCard(
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.NearMe, contentDescription = null, tint = theme.accentBright, modifier = Modifier.size(20.dp))
            Column {
                Text("Arrows & Board Motion Studio", style = MaterialTheme.typography.titleMedium, color = theme.textPrimary)
                Text("Unified Chessground/A.C.A.S vectors, spring piece glide & visual aids", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
            }
        }

        Text("Arrow Vector Shape", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ArrowShapeStyle.entries.forEach { st ->
                NeumorphicPill(
                    label = st.displayName,
                    selected = settings.selectedArrowStyleId == st.id,
                    onClick = { viewModel.selectArrowStyle(st.id) }
                )
            }
        }

        Text("Arrow Color Palette", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AcasArrowPalettes.forEach { pal ->
                NeumorphicPill(
                    label = pal.displayName,
                    selected = settings.selectedArrowPaletteId == pal.id,
                    accent = pal.pv1.copy(alpha = 1f),
                    onClick = { viewModel.selectArrowPalette(pal.id) }
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Filled.Animation, contentDescription = null, tint = theme.tertiary, modifier = Modifier.size(16.dp))
            Text("Piece & Arrow Motion Speed", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MotionSpeedPreset.entries.forEach { ms ->
                NeumorphicPill(
                    label = ms.displayName,
                    selected = settings.selectedMotionSpeedId == ms.id,
                    accent = theme.tertiary,
                    onClick = { viewModel.selectMotionSpeed(ms.id) }
                )
            }
        }

        Text("Max Engine Arrows Shown", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(1, 2, 3).forEach { count ->
                NeumorphicPill(
                    label = "$count PV ${if (count == 1) "Arrow" else "Arrows"}",
                    selected = settings.maxPvArrows == count,
                    onClick = { viewModel.setMaxPvArrows(count) }
                )
            }
        }

        Text("Future moves on connected board", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 1, 2, 4, 8, 16).forEach { count ->
                NeumorphicPill(label = if (count == 0) "Off" else "$count ply",
                    selected = settings.liveFutureMoveCount == count,
                    onClick = { viewModel.setLiveFutureMoveCount(count) })
            }
        }
        NeumorphicSliderRow(label = "Future plies", valueText = "${settings.liveFutureMoveCount}",
            value = settings.liveFutureMoveCount.toFloat(), range = 0f..100f,
            onValueChange = { viewModel.setLiveFutureMoveCount(it.roundToInt()) })
        SettingToggleRow("Future moves on hover", "On a mouse or stylus, show continuations while pointing at the suggested piece; touch can use the replay viewer.", settings.liveFutureMovesOnHover) {
            viewModel.setLiveFutureMovesOnHover(!settings.liveFutureMovesOnHover)
        }
        NeumorphicSliderRow(
            label = "Arrow Opacity",
            valueText = "${(settings.arrowOpacity * 100).roundToInt()}%",
            value = settings.arrowOpacity,
            range = 0.35f..1.0f,
            onValueChange = { viewModel.setArrowOpacity(it) }
        )
        NeumorphicSliderRow(
            label = "Arrow Thickness",
            valueText = "${(settings.arrowThicknessScale * 100).roundToInt()}%",
            value = settings.arrowThicknessScale,
            range = 0.65f..1.45f,
            onValueChange = { viewModel.setArrowThickness(it) }
        )

        NeumorphicButton(onClick = { viewModel.applyLowLatencyPreset() }, modifier = Modifier.fillMaxWidth()) {
            Text(if (settings.hasCustomBulletPreset) "Apply saved Bullet preset" else "Apply default Bullet preset")
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NeumorphicPill(label = "Save current as Bullet", selected = false, onClick = { viewModel.saveBulletPreset() })
            if (settings.hasCustomBulletPreset) NeumorphicPill(label = "Reset preset", selected = false, onClick = { viewModel.resetBulletPreset() })
        }
        Text(
            "Save your current engine and live controls for one-tap recall, or reset to the default: Lite when available, one thread, 32 MB, 50k nodes, 50 ms, own-turn only and instant reveal. Engine profile changes also affect Studio; other enabled engines can take priority.",
            style = MaterialTheme.typography.bodySmall, color = theme.textMuted
        )
        Text("Hint reveal delay", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
        Text(
            "The delay starts when a position is detected; analysis runs during the wait. 0 ms adds no display delay, but detection, engine and network time still apply. Engine assistance during online games may violate the site's fair-play rules.",
            style = MaterialTheme.typography.bodySmall, color = theme.textMuted
        )
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 250, 1000, 3000).forEach { ms ->
                NeumorphicPill(
                    label = if (ms == 0) "No added delay" else "$ms ms",
                    selected = settings.moveDisplayDelayMs == ms,
                    accent = theme.tertiary,
                    onClick = { viewModel.setMoveDisplayDelayMs(ms) }
                )
            }
        }
        NeumorphicSliderRow(
            label = "Custom reveal delay",
            valueText = "${settings.moveDisplayDelayMs} ms",
            value = settings.moveDisplayDelayMs.toFloat().coerceIn(0f, 3000f),
            range = 0f..3000f,
            onValueChange = { viewModel.setMoveDisplayDelayMs((it / 50f).roundToInt() * 50) }
        )

        SettingToggleRow("Render on external board", "Show overlays on the connected board. Turning this off hides drawings but does not pause analysis.", settings.liveRenderExternal) {
            viewModel.setLiveRenderExternal(!settings.liveRenderExternal)
        }
        SettingToggleRow("Only final live moves", "Wait for the engine's final result instead of showing progressive updates; book and Maia behavior can differ.", settings.liveOnlyTopMoves) {
            viewModel.setLiveOnlyTopMoves(!settings.liveOnlyTopMoves)
        }
        SettingToggleRow("A.C.A.S Premove Arrow (⚡ PM)", "Compute & display verified next-turn premove in magenta", settings.showPremoveArrow) {
            viewModel.setShowPremoveArrow(!settings.showPremoveArrow)
        }
        SettingToggleRow("Opponent Move Guess (OPP)", "Dashed arrow showing opponent's expected reply", settings.showOpponentMoveGuess) {
            viewModel.setShowOpponentMoveGuess(!settings.showOpponentMoveGuess)
        }
        SettingToggleRow("Eval Labels on Top Arrow", "Show live centipawn / mate score pill on PV #1", settings.showArrowEvalLabels) {
            viewModel.setShowArrowEvalLabels(!settings.showArrowEvalLabels)
        }
        SettingToggleRow("Render Moves as Colored Squares", "A.C.A.S square highlight mode instead of arrow shafts", settings.renderMoveAsSquare) {
            viewModel.setRenderMoveAsSquare(!settings.renderMoveAsSquare)
        }
        SettingToggleRow("Moves on Demand", "Tap a piece to analyze only its legal moves with UCI, Maia or Fusion. The live evaluation bar is hidden for restricted searches.", settings.movesOnDemand) {
            viewModel.setMovesOnDemand(!settings.movesOnDemand)
        }
        SettingToggleRow("Only Calculate Own Turn", "A.C.A.S focus mode: skip engine search during enemy turn", settings.onlyCalculateOwnTurn) {
            viewModel.setOnlyCalculateOwnTurn(!settings.onlyCalculateOwnTurn)
        }
        SettingToggleRow("Always My Turn", "Analyze your side hypothetically when it is the opponent's turn; Only Calculate Own Turn still takes priority. Hypothetical scores are not used for the live evaluation bar.", settings.liveAlwaysMyTurn) {
            viewModel.setLiveAlwaysMyTurn(!settings.liveAlwaysMyTurn)
        }
        SettingToggleRow("Reverse Side Perspective", "Flip hint perspective (own-turn filter, Maia framing, hanging markers) to the opposite color", settings.reverseSideMode) {
            viewModel.setReverseSideMode(!settings.reverseSideMode)
        }
        SettingToggleRow("TTS Announce Premoves", "Speak verified premoves aloud with tactical alerts", (settings.ttsAnnouncePremove || settings.voiceAdvanced.autoSpeakPremove)) {
            val enabled = !(settings.ttsAnnouncePremove || settings.voiceAdvanced.autoSpeakPremove)
            viewModel.setTtsAnnouncePremove(enabled)
            viewModel.updateVoiceAdvancedConfig(settings.voiceAdvanced.copy(autoSpeakPremove = enabled))
        }
        SettingToggleRow("90° Elbow Knight L-Arrows", "A.C.A.S crisp rounded L-bend for knight jumps", settings.curvedKnightArrows) {
            viewModel.toggleCurvedKnightArrows()
        }
        SettingToggleRow("Arrow Rank Badges (1, 2, 3)", "Show priority pills on multi-PV arrows", settings.showArrowRankBadges) {
            viewModel.toggleShowArrowRankBadges()
        }
        SettingToggleRow("Move Quality Badges (!! / ★ / ??)", "Chess.com-style badge on destination square", settings.showMoveQualityBadges) {
            viewModel.toggleShowMoveQualityBadges()
        }
        SettingToggleRow("Opponent Threat Arrow", "Highlight enemy's sharpest threat in crimson", settings.showThreatArrow) {
            viewModel.toggleShowThreatArrow()
        }
        SettingToggleRow("Square Control Heatmap", "Overlay friendly vs contested vs enemy squares", settings.showSquareHeatmap) {
            viewModel.toggleShowHeatmap()
        }
        SettingToggleRow("Board Coordinates (a–h, 1–8)", "Show rank and file edge labels", settings.showBoardCoordinates) {
            viewModel.toggleShowBoardCoordinates()
        }
        SettingToggleRow("Legal Move Target Dots", "Highlight valid destination squares and captures", settings.showLegalMoveDots) {
            viewModel.toggleShowLegalMoveDots()
        }
        SettingToggleRow("Last Move Highlight", "Tint origin and destination squares", settings.showLastMoveHighlight) {
            viewModel.toggleShowLastMoveHighlight()
        }
        SettingToggleRow("Haptic Tactile Feedback", "Subtle vibration when picking and placing pieces", settings.hapticFeedbackEnabled) {
            viewModel.toggleHapticFeedback()
        }
    }

    // D. Typography & Localization
    GlassCard(
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("UI Typography (Local Bundled Fonts)", style = MaterialTheme.typography.titleSmall, color = theme.textPrimary)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AcasFontChoice.entries.forEach { f ->
                NeumorphicPill(
                    label = f.displayName,
                    selected = settings.selectedFontId == f.id,
                    onClick = { viewModel.selectFont(f.id) },
                    modifier = Modifier.testTag("font_chip_${f.id}")
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Language, contentDescription = null, tint = theme.secondary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Navigation labels & system voice language (${AcasI18n.supportedLocales.size} options; UI translation is partial)", style = MaterialTheme.typography.labelMedium, color = theme.secondary)
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AcasI18n.supportedLocales.forEach { loc ->
                NeumorphicPill(
                    label = "${loc.nativeName} (${loc.code.uppercase()})",
                    selected = settings.selectedLocaleCode == loc.code,
                    accent = theme.secondary,
                    onClick = { viewModel.selectLocale(loc.code) }
                )
            }
        }
    }

    // E. JSON Config Backup & Restore
    GlassCard(
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("JSON Config Backup & Restore", style = MaterialTheme.typography.titleSmall, color = theme.textPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StudioActionButton(
                onClick = {
                    scope.launch {
                        val json = viewModel.exportConfigJson()
                        clipboard.setText(AnnotatedString(json))
                        restoreJsonInput = json
                    }
                },
                primary = true,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.SaveAlt, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export JSON", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val restoreColor = if (restoreJsonInput.isNotBlank()) theme.secondary else theme.textMuted
            StudioActionButton(
                onClick = { viewModel.importConfigJson(restoreJsonInput) },
                enabled = restoreJsonInput.isNotBlank(),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.Restore, contentDescription = null, tint = restoreColor, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Restore JSON", color = restoreColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        GlassTextField(
            value = restoreJsonInput,
            onValueChange = { restoreJsonInput = it },
            placeholder = "Paste backup JSON payload here...",
            singleLine = false,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun AppThemeSwatchCard(
    palette: AcasAppThemePalette,
    selected: Boolean,
    onClick: () -> Unit
) {
    val activeTheme = LocalAcasTheme.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .width(142.dp)
            .clip(shape)
            .background(palette.surface)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) activeTheme.accentBright else palette.outline,
                shape = shape
            )
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(12.dp)
            .testTag("app_theme_card_${palette.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(palette.bgMid).border(0.6.dp, palette.outline, CircleShape))
                Box(Modifier.size(14.dp).clip(CircleShape).background(palette.accentPrimary))
                Box(Modifier.size(14.dp).clip(CircleShape).background(palette.secondary))
            }
            if (selected) {
                Icon(Icons.Filled.Check, contentDescription = "Selected", tint = palette.accentBright, modifier = Modifier.size(16.dp))
            }
        }
        Column {
            Text(
                text = palette.displayName,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
                maxLines = 1
            )
            Text(
                text = palette.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Compact visual gallery; the selected preview shows its name and all swatches have accessible labels. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BoardThemeGallery(
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    customBoardFile: String = ""
) {
    var category by rememberSaveable { mutableStateOf("All") }
    val categories = remember { listOf("All") + AcasBoardThemes.map { it.category }.distinct() }
    val filtered = remember(category) { AcasBoardThemes.filter { category == "All" || it.category == category } }
    val listState = rememberLazyListState()
    // Keep the active theme in view: centre the carousel on it whenever the
    // selection or the category filter changes.
    LaunchedEffect(selectedId, category) {
        val idx = filtered.indexOfFirst { it.id == selectedId }
        if (idx >= 0) listState.animateScrollToItem(idx)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categories.forEach { item ->
                NeumorphicPill(label = item, selected = category == item, accent = LocalAcasTheme.current.accentBright,
                    onClick = { category = item })
            }
            NeumorphicPill(label = "Surprise me", selected = false, accent = LocalAcasTheme.current.accentBright,
                onClick = { onSelect(AcasBoardThemes.filter { category == "All" || it.category == category }.random().id) })
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            state = listState,
            contentPadding = PaddingValues(horizontal = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.id }) { bt ->
                BoardThemeSwatchCard(
                    boardTheme = bt,
                    customBoardFile = customBoardFile,
                    selected = selectedId == bt.id,
                    onClick = { onSelect(bt.id) },
                    width = 104.dp
                )
            }
        }
    }
}

/** Full live preview with the selected pieces and coordinates. */
@Composable
private fun BoardThemePreviewCard(
    boardTheme: BoardThemeColors,
    customBoardFile: String,
    pieceStyle: PieceVisualStyle,
    spriteCache: ChessComPieceSpriteCache,
    onlineSpritesEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val activeTheme = LocalAcasTheme.current
    val shape = RoundedCornerShape(16.dp)
    val texBrush = rememberBoardTextureBrush(boardTheme.surfaceStyle)
    val fullBoardImage = rememberFullBoardImage(boardTheme.id, customBoardFile)
    // Redraws when an online sprite batch lands in the cache.
    val spriteRevision by spriteCache.cacheRevision.collectAsStateWithLifecycle()
    val rankPaint = remember(boardTheme.id) {
        TextPaint().apply {
            isAntiAlias = true
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
    }
    Column(
        modifier = modifier
            .clip(shape)
            .background(activeTheme.neuWellFill)
            .border(0.9.dp, activeTheme.outline, shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(10.dp))
                .border(0.8.dp, activeTheme.outline, RoundedCornerShape(10.dp))
        ) {
            val cell = size.width / 8f
            if (fullBoardImage != null) {
                drawImage(fullBoardImage, dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)))
            } else if (texBrush != null) {
                drawRect(brush = texBrush, topLeft = Offset.Zero, size = size)
            }
            for (row in 0 until 8) {
                for (col in 0 until 8) {
                    val rank = 7 - row
                    val isLight = (col + rank) % 2 == 1
                    val color = if (isLight) boardTheme.lightSquare else boardTheme.darkSquare
                    val topLeft = Offset(col * cell, row * cell)
                    if (fullBoardImage == null) drawRect(
                        color = if (texBrush != null) {
                            color.copy(
                                alpha = if (isLight) {
                                    BoardTextureAtlas.TEXTURE_LIGHT_TINT_ALPHA
                                } else {
                                    BoardTextureAtlas.TEXTURE_DARK_TINT_ALPHA
                                }
                            )
                        } else {
                            color
                        },
                        topLeft = topLeft,
                        size = Size(cell, cell)
                    )
                    if (fullBoardImage == null && texBrush == null) {
                        drawBoardSquareSurface(
                            style = boardTheme.surfaceStyle,
                            topLeft = topLeft,
                            squareSize = cell,
                            isLight = isLight,
                            finish = boardTheme.finish,
                            bevelStroke = Stroke(0.7f),
                            seed = rank * 8 + col
                        )
                    }
                }
            }
            // Rank coordinates in the theme's coordinate colours (green club palette etc.).
            for (row in 0 until 8) {
                val rank = 7 - row
                val onLightFile = rank % 2 == 1 // the a-file square of this row
                rankPaint.textSize = cell * 0.15f
                rankPaint.color =
                    (if (onLightFile) boardTheme.coordLight else boardTheme.coordDark).toArgb()
                drawContext.canvas.nativeCanvas.drawText(
                    (rank + 1).toString(),
                    cell * 0.10f,
                    row * cell + cell * 0.76f,
                    rankPaint
                )
            }
            // Starting position, so both sides and the entire board can be judged together.
            val backRank = listOf(PieceType.ROOK, PieceType.KNIGHT, PieceType.BISHOP,
                PieceType.QUEEN, PieceType.KING, PieceType.BISHOP, PieceType.KNIGHT, PieceType.ROOK)
            val showcase = buildList {
                backRank.forEachIndexed { col, type ->
                    add(Piece(PieceColor.BLACK, type) to Offset(col + 0.5f, 0.5f))
                    add(Piece(PieceColor.BLACK, PieceType.PAWN) to Offset(col + 0.5f, 1.5f))
                    add(Piece(PieceColor.WHITE, PieceType.PAWN) to Offset(col + 0.5f, 6.5f))
                    add(Piece(PieceColor.WHITE, type) to Offset(col + 0.5f, 7.5f))
                }
            }
            for ((piece, cellCenter) in showcase) {
                val sprite = spriteCache.getSprite(pieceStyle, piece, onlineSpritesEnabled)
                val center = Offset(cellCenter.x * cell, cellCenter.y * cell)
                if (sprite != null) {
                    val pad = cell * 0.06f
                    val dim = (cell - 2 * pad).toInt()
                    drawImage(
                        sprite,
                        dstOffset = IntOffset(
                            (center.x - dim / 2f).roundToInt(),
                            (center.y - dim / 2f).roundToInt()
                        ),
                        dstSize = IntSize(dim, dim)
                    )
                } else {
                    drawChessComPiece(piece = piece, center = center, sqSize = cell, style = pieceStyle)
                }
            }
            @Suppress("UNUSED_EXPRESSION")
            spriteRevision // trigger redraw when async sprites land
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                boardTheme.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = activeTheme.textPrimary,
                maxLines = 2
            )
            Text(
                "${boardTheme.category} · ${pieceStyle.displayName}",
                style = MaterialTheme.typography.labelSmall,
                color = activeTheme.textSecondary,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun BoardThemeSwatchCard(
    boardTheme: BoardThemeColors,
    customBoardFile: String,
    selected: Boolean,
    onClick: () -> Unit,
    width: Dp
) {
    val activeTheme = LocalAcasTheme.current
    val shape = RoundedCornerShape(12.dp)
    val texBrush = rememberBoardTextureBrush(boardTheme.surfaceStyle)
    val fullBoardImage = rememberFullBoardImage(boardTheme.id, customBoardFile)
    Column(
        modifier = Modifier
            .width(width)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .semantics { contentDescription = boardTheme.displayName }
            .testTag("board_theme_swatch_${boardTheme.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(if (selected) activeTheme.accentPrimary.copy(alpha = 0.16f) else activeTheme.neuWellFill)
                .border(
                    width = if (selected) 2.dp else 0.8.dp,
                    color = if (selected) activeTheme.accentBright else activeTheme.outline,
                    shape = shape
                )
                .padding(4.dp)
        ) {
            // Preview uses the same texture and tint as the board.
            Canvas(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(8.dp))
            ) {
                if (fullBoardImage != null) {
                    drawImage(fullBoardImage, dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)))
                } else if (texBrush != null) {
                    drawRect(brush = texBrush, topLeft = Offset.Zero, size = size)
                }
                val cell = size.minDimension / 8f
                for (row in 0 until 8) {
                    for (col in 0 until 8) {
                        val isLight = (row + col) % 2 == 0
                        val color = if (isLight) boardTheme.lightSquare else boardTheme.darkSquare
                        val topLeft = Offset(col * cell, row * cell)
                        if (fullBoardImage == null) drawRect(
                            color = if (texBrush != null) {
                                color.copy(
                                    alpha = if (isLight) {
                                        BoardTextureAtlas.TEXTURE_LIGHT_TINT_ALPHA
                                    } else {
                                        BoardTextureAtlas.TEXTURE_DARK_TINT_ALPHA
                                    }
                                )
                            } else {
                                color
                            },
                            topLeft = topLeft,
                            size = Size(cell, cell)
                        )
                        if (fullBoardImage == null && texBrush == null) {
                            drawBoardSquareSurface(
                                style = boardTheme.surfaceStyle,
                                topLeft = topLeft,
                                squareSize = cell,
                                isLight = isLight,
                                finish = boardTheme.finish,
                                bevelStroke = Stroke(0.4f),
                                seed = row * 8 + col
                            )
                        }
                    }
                }
            }
            if (selected) {
                // Green circular checkmark badge on the selected swatch (target design).
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF22C55E))
                        .border(1.5.dp, Color.White.copy(alpha = 0.9f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                }
            }
        }
        Text(
            text = boardTheme.displayName,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) activeTheme.accentBright else activeTheme.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PieceStyleSwatchCard(
    pieceStyle: PieceVisualStyle,
    boardTheme: BoardThemeColors,
    spriteCache: ChessComPieceSpriteCache,
    onlineSpritesEnabled: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    val activeTheme = LocalAcasTheme.current
    val spriteRevision by spriteCache.cacheRevision.collectAsStateWithLifecycle()
    val shape = RoundedCornerShape(18.dp)
    val texBrush = rememberBoardTextureBrush(boardTheme.surfaceStyle)
    Box(
        modifier = Modifier
            .width(104.dp)
            .clip(shape)
            .background(if (selected) activeTheme.accentPrimary.copy(alpha = 0.16f) else activeTheme.neuWellFill)
            .border(
                width = if (selected) 1.8.dp else 0.9.dp,
                color = if (selected) activeTheme.accentBright else activeTheme.outline,
                shape = shape
            )
            .clickable(onClick = onClick)
            .testTag("piece_style_swatch_${pieceStyle.id}")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(8.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .width(84.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(0.8.dp, activeTheme.outline, RoundedCornerShape(10.dp))
            ) {
                @Suppress("UNUSED_VARIABLE")
                val revTick = spriteRevision
                val sq = size.height
                val previewBevel = Stroke(width = 0.6f)
                // Same photographic material pipeline as the board: tile first, tint the
                // two squares over it, procedural finish only as a fallback.
                if (texBrush != null) {
                    drawRect(brush = texBrush, topLeft = Offset.Zero, size = size)
                }
                drawRect(
                    color = if (texBrush != null) {
                        boardTheme.lightSquare.copy(alpha = BoardTextureAtlas.TEXTURE_LIGHT_TINT_ALPHA)
                    } else {
                        boardTheme.lightSquare
                    },
                    topLeft = Offset(0f, 0f),
                    size = Size(sq, sq)
                )
                drawRect(
                    color = if (texBrush != null) {
                        boardTheme.darkSquare.copy(alpha = BoardTextureAtlas.TEXTURE_DARK_TINT_ALPHA)
                    } else {
                        boardTheme.darkSquare
                    },
                    topLeft = Offset(sq, 0f),
                    size = Size(size.width - sq, sq)
                )
                if (texBrush == null) {
                    drawBoardSquareSurface(
                        style = boardTheme.surfaceStyle,
                        topLeft = Offset(0f, 0f),
                        squareSize = sq,
                        isLight = true,
                        finish = boardTheme.finish,
                        bevelStroke = previewBevel,
                        seed = 7
                    )
                    drawBoardSquareSurface(
                        style = boardTheme.surfaceStyle,
                        topLeft = Offset(sq, 0f),
                        squareSize = sq,
                        isLight = false,
                        finish = boardTheme.finish,
                        bevelStroke = previewBevel,
                        seed = 9
                    )
                }

                val whiteKnight = Piece(PieceColor.WHITE, PieceType.KNIGHT)
                val blackQueen = Piece(PieceColor.BLACK, PieceType.QUEEN)
                val pad = (sq * 0.06f).roundToInt()
                val drawDim = (sq * 0.88f).roundToInt().coerceAtLeast(1)

                val wnSprite = spriteCache.getSprite(pieceStyle, whiteKnight, onlineSpritesEnabled)
                if (wnSprite != null) {
                    drawImage(
                        image = wnSprite,
                        dstOffset = IntOffset(pad, pad),
                        dstSize = IntSize(drawDim, drawDim)
                    )
                } else {
                    drawChessComPiece(
                        piece = whiteKnight,
                        center = Offset(sq * 0.5f, sq * 0.5f),
                        sqSize = sq,
                        style = pieceStyle
                    )
                }

                val bqSprite = spriteCache.getSprite(pieceStyle, blackQueen, onlineSpritesEnabled)
                if (bqSprite != null) {
                    drawImage(
                        image = bqSprite,
                        dstOffset = IntOffset((sq + pad).roundToInt(), pad),
                        dstSize = IntSize(drawDim, drawDim)
                    )
                } else {
                    // Center the vector piece at the same x as the sprite path (1.5·sq, not
                    // 1.48·sq) so switching sprite batches never nudges the queen sideways.
                    drawChessComPiece(
                        piece = blackQueen,
                        center = Offset(sq * 1.5f, sq * 0.5f),
                        sqSize = sq,
                        style = pieceStyle
                    )
                }
            }
            Text(
                text = pieceStyle.displayName,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = activeTheme.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            // Green circular checkmark badge on the selected piece style (target design).
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF22C55E))
                    .border(1.5.dp, Color.White.copy(alpha = 0.9f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    val theme = LocalAcasTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = theme.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = theme.textSecondary)
        }
        NeumorphicToggle(checked = checked, onCheckedChange = { onToggle() })
    }
}

// =========================================================================
// 2. CHESS.COM-STYLE COACH PROFILES GALLERY & VOICE PERSONALIZATION
// =========================================================================
@Composable
private fun CoachProfilesGalleryModule(viewModel: AcasMainViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val voiceStatus by viewModel.voiceBackendLabel.collectAsStateWithLifecycle()
    val theme = LocalAcasTheme.current

    // Coach Behavior & Voice Customization Card
    GlassCard(
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, tint = theme.accentBright, modifier = Modifier.size(20.dp))
            Column {
                Text("Chess Coach Customization", style = MaterialTheme.typography.titleMedium, color = theme.textPrimary)
                Text("Tune your virtual coach's voice pace, detail depth & live alerts", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
            }
        }

        SettingToggleRow(
            title = "Auto-Speak Tactical Alerts",
            subtitle = "Voice commentary automatically after moves",
            checked = settings.autoSpeakCoach
        ) { viewModel.toggleAutoSpeakCoach() }

        Text("Coaching Detail Level", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CoachDetailLevel.entries.forEach { lvl ->
                NeumorphicPill(
                    label = lvl.displayName,
                    selected = settings.coachDetailLevelId == lvl.id,
                    onClick = { viewModel.selectCoachDetailLevel(lvl.id) }
                )
            }
        }

        NeumorphicSliderRow(
            label = "Coach Voice Speed",
            valueText = "${"%.2f".format(java.util.Locale.US, settings.coachVoiceSpeedMultiplier)}x",
            value = settings.coachVoiceSpeedMultiplier,
            range = 0.75f..1.45f,
            onValueChange = { viewModel.setCoachVoiceSpeed(it) }
        )
    }

    Text("Choose Your Coach Profile (${viewModel.coachEngine.personas.size})", style = MaterialTheme.typography.titleSmall, color = theme.textPrimary)
    Text("Fictional coaches, titles and ratings · synthesized voices, not impersonations.", style = MaterialTheme.typography.labelSmall, color = theme.textSecondary)
    Text(voiceStatus, style = MaterialTheme.typography.labelSmall, color = theme.textSecondary)

    viewModel.coachEngine.personas.forEach { npc ->
        val isActive = settings.selectedPersonaId == npc.id
        GlassCard(
            cornerRadius = 22.dp,
            accentGlow = if (isActive) theme.accentPrimary else null,
            contentPadding = PaddingValues(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("coach_profile_card_${npc.id}")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Image(
                    painter = painterResource(id = npc.avatarRes),
                    contentDescription = npc.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(
                            width = if (isActive) 2.dp else 1.dp,
                            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(10.dp)
                        )
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(theme.accentPrimary)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = npc.titleBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = theme.onAccent
                            )
                        }
                        Text(
                            text = npc.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = theme.textPrimary
                        )
                        Text(
                            text = "${npc.rating}",
                            style = MaterialTheme.typography.labelMedium,
                            color = theme.accentBright
                        )
                    }
                    Text(
                        text = "${npc.title} • ${npc.playStyle}",
                        style = MaterialTheme.typography.labelMedium,
                        color = theme.textSecondary
                    )
                }
            }

            Text(
                text = npc.tagline,
                style = MaterialTheme.typography.bodySmall,
                color = theme.textSecondary
            )

            // Specialty Badges
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                npc.specialties.forEach { spec ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(theme.neuWellFill)
                            .border(0.8.dp, theme.outline, RoundedCornerShape(99.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(spec, style = MaterialTheme.typography.labelSmall, color = theme.textSecondary)
                    }
                }
            }

            // Sample Quote
            NeumorphicWell(
                cornerRadius = 14.dp,
                contentPadding = PaddingValues(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "\"${npc.sampleQuote}\"",
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.textPrimary
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StudioActionButton(
                    onClick = { viewModel.previewCoachVoice(npc) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = theme.secondary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Test Voice", color = theme.secondary, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                StudioActionButton(
                    onClick = { viewModel.selectPersona(npc.id) },
                    primary = !isActive,
                    modifier = Modifier.weight(1.2f)
                ) {
                    if (isActive) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = theme.accentBright, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Active Coach", color = theme.accentBright, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Text("Select Coach", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

// =========================================================================
// 3. ELOEYE, DOPPELMAIA, BOOKSMITH & ARCHIVE MODULES
// =========================================================================
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EloEyeModule(viewModel: AcasMainViewModel) {
    val runState by viewModel.eloEyeState.collectAsStateWithLifecycle()
    val sessions by viewModel.eloEyeSessions.collectAsStateWithLifecycle()
    val theme = LocalAcasTheme.current
    var selectedTier by remember { mutableIntStateOf(1500) }
    val tiers = listOf(1100, 1300, 1500, 1700, 1900)

    GlassCard(
        cornerRadius = 24.dp,
        accentGlow = theme.accentPrimary,
        contentPadding = PaddingValues(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Speed, contentDescription = null, tint = theme.accentBright, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("EloEye Engine Sparring Simulation", style = MaterialTheme.typography.titleMedium, color = theme.textPrimary)
                Text(
                    "Simulates engine and heuristic moves; it does not measure your play or rating.",
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.textSecondary
                )
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tiers.forEach { tier ->
                NeumorphicPill(
                    label = "Heuristic $tier",
                    selected = selectedTier == tier,
                    accent = theme.accentBright,
                    onClick = { selectedTier = tier }
                )
            }
        }

        NeumorphicWell(
            cornerRadius = 18.dp,
            contentPadding = PaddingValues(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Simulation score (not a rating)", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
                    Text(
                        if (runState.isRunning || runState.hasResult) "${runState.liveEstimatedElo}" else "\u2014",
                        style = MaterialTheme.typography.headlineSmall,
                        color = if (runState.isRunning || runState.hasResult) theme.accentBright else theme.textMuted
                    )
                }
                if (runState.isRunning) {
                    LinearProgressIndicator(
                        progress = { runState.progressMoves.toFloat() / runState.totalMoves.coerceAtLeast(1) },
                        color = theme.accentPrimary,
                        trackColor = theme.neuWellFill,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape)
                    )
                }
                Text(runState.statusLine, style = MaterialTheme.typography.bodySmall, color = theme.secondary)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val runTint = if (!runState.isRunning) theme.onAccent else theme.textMuted
            NeumorphicButton(
                onClick = { viewModel.runEloEyeBenchmark(selectedTier) },
                enabled = !runState.isRunning,
                isPrimary = !runState.isRunning,
                modifier = Modifier
                    .weight(1f)
                    .testTag("run_eloeye_button")
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = runTint)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (runState.isRunning) "Benchmarking..." else "Run heuristic benchmark ($selectedTier)",
                    color = runTint,
                    fontWeight = FontWeight.Bold
                )
            }
            if (runState.isRunning) {
                NeumorphicButton(
                    onClick = { viewModel.cancelEloEyeBenchmark() },
                    modifier = Modifier.testTag("cancel_eloeye_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Cancel Benchmark", tint = theme.danger)
                    Spacer(Modifier.width(4.dp))
                    Text("Cancel", color = theme.danger, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    Text("Saved EloEye History (Room Local DB)", style = MaterialTheme.typography.titleSmall, color = theme.textPrimary)
    if (sessions.isEmpty()) {
        EmptyGlassCard("No EloEye simulations yet. Run one above to log a heuristic score.")
    } else {
        sessions.forEach { s ->
            GlassCard(
                cornerRadius = 18.dp,
                contentPadding = PaddingValues(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Heuristic score ${s.estimatedElo} (tier ${s.benchmarkTierElo}; not a rating)", style = MaterialTheme.typography.titleSmall, color = theme.accentBright)
                Text("Accuracy ${s.accuracyPct}% • ${s.movesTested} moves • ${s.blunderCount} blunders", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
            }
        }
    }
}

@Composable
private fun DoppelMaiaTab(viewModel: AcasMainViewModel, modifier: Modifier = Modifier) {
    val theme = LocalAcasTheme.current
    var showHeuristic by rememberSaveable { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NeumorphicPill(label = "Maia 3 trainer", selected = !showHeuristic, accent = theme.accentBright,
                onClick = { showHeuristic = false }, modifier = Modifier.testTag("doppelmaia_neural_tab"))
            NeumorphicPill(label = "Heuristic profiles", selected = showHeuristic, accent = theme.accentBright,
                onClick = { showHeuristic = true }, modifier = Modifier.testTag("doppelmaia_heuristic_tab"))
        }
        if (showHeuristic) {
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DoppelMaiaHeuristicModule(viewModel)
                Spacer(Modifier.floatingDockBottomClearance(32.dp))
            }
        } else {
            MaiaTrainerPane(viewModel, Modifier.weight(1f).floatingDockBottomClearance(8.dp))
        }
    }
}

@Composable
private fun DoppelMaiaHeuristicModule(viewModel: AcasMainViewModel) {
    val profiles by viewModel.doppelMaiaProfiles.collectAsStateWithLifecycle()
    val theme = LocalAcasTheme.current
    var name by remember { mutableStateOf("") }
    var targetElo by remember { mutableFloatStateOf(1600f) }
    var aggression by remember { mutableFloatStateOf(0.65f) }
    var sharpness by remember { mutableFloatStateOf(0.70f) }
    var risk by remember { mutableFloatStateOf(0.50f) }
    var blunderRealism by remember { mutableFloatStateOf(0.30f) }
    var openingStyle by remember { mutableStateOf("Balanced") }
    val openingStyles = listOf("Balanced", "Gambit", "Solid", "Hypermodern")

    GameStyleImportCard { learned ->
        learned.aggression?.let { aggression = it }
        learned.sharpness?.let { sharpness = it }
        if (name.isBlank()) name = "Learned game style"
    }

    GlassCard(
        cornerRadius = 24.dp,
        accentGlow = theme.tertiary,
        contentPadding = PaddingValues(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Psychology, contentDescription = null, tint = theme.tertiary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("DoppelMaia Style Personalizer", style = MaterialTheme.typography.titleMedium, color = theme.textPrimary)
                Text("Heuristic prediction, not a Maia neural model. Enable Human-style predictor in AI Lab and the Human prediction overlay to see it. Ratings are not calibrated.", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
            }
        }

        GlassTextField(
            value = name,
            onValueChange = { name = it },
            placeholder = "Profile Name (e.g. Club Blitz Rival 1600)",
            modifier = Modifier.fillMaxWidth()
        )

        NeumorphicSliderRow("Heuristic target", "${targetElo.roundToInt()}", targetElo, 1100f..1900f, { targetElo = it }, accent = theme.tertiary)
        NeumorphicSliderRow("Aggression", "${(aggression * 100).roundToInt()}%", aggression, 0f..1f, { aggression = it }, accent = theme.tertiary)
        NeumorphicSliderRow("Tactical Sharpness", "${(sharpness * 100).roundToInt()}%", sharpness, 0f..1f, { sharpness = it }, accent = theme.tertiary)
        NeumorphicSliderRow("Risk Appetite", "${(risk * 100).roundToInt()}%", risk, 0f..1f, { risk = it }, accent = theme.tertiary)
        NeumorphicSliderRow("Human Blunder Realism", "${(blunderRealism * 100).roundToInt()}%", blunderRealism, 0f..1f, { blunderRealism = it }, accent = theme.tertiary)

        Text("Opening Style Bias", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            openingStyles.forEach { styleLabel ->
                NeumorphicPill(
                    label = styleLabel,
                    selected = openingStyle == styleLabel,
                    accent = theme.tertiary,
                    onClick = { openingStyle = styleLabel },
                    modifier = Modifier.testTag("doppelmaia_style_${styleLabel.lowercase()}")
                )
            }
        }

        NeumorphicButton(
            onClick = {
                viewModel.saveDoppelMaiaProfile(
                    name = name,
                    targetElo = targetElo.roundToInt(),
                    aggression = aggression,
                    sharpness = sharpness,
                    risk = risk,
                    blunderRealism = blunderRealism,
                    openingStyle = openingStyle
                )
                name = ""
            },
            isPrimary = true,
            accentColor = theme.tertiary,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("save_doppelmaia_button")
        ) {
            Icon(Icons.Filled.AutoFixHigh, contentDescription = null, tint = theme.onAccent)
            Spacer(Modifier.width(8.dp))
            Text("Save & Activate DoppelMaia Profile", color = theme.onAccent, fontWeight = FontWeight.Bold)
        }
    }

    Text("Stored DoppelMaia Personalities", style = MaterialTheme.typography.titleSmall, color = theme.textPrimary)
    profiles.forEach { p ->
        GlassCard(
            cornerRadius = 18.dp,
            accentGlow = if (p.isActive) theme.accentPrimary else null,
            contentPadding = PaddingValues(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleSmall, color = if (p.isActive) theme.accentBright else theme.textPrimary)
                    Text(
                        "Heuristic ${p.targetElo} • Aggr ${(p.aggression * 100).toInt()}% • Sharp ${(p.tacticalSharpness * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.textSecondary
                    )
                }
                if (!p.isActive) {
                    NeumorphicPill(
                        label = "Use",
                        selected = false,
                        accent = theme.accentBright,
                        onClick = { viewModel.activateDoppelMaia(p.id) }
                    )
                } else {
                    Icon(Icons.Filled.Check, contentDescription = "Active", tint = theme.accentBright)
                }
                NeumorphicIconButton(
                    icon = Icons.Filled.Delete,
                    contentDescription = "Delete Profile",
                    tint = theme.textSecondary,
                    size = 48.dp,
                    onClick = { viewModel.deleteDoppelMaia(p.id) }
                )
            }
        }
    }
}

@Composable
private fun GameStyleImportCard(onApply: (LearnedGameStyle) -> Unit) {
    val theme = LocalAcasTheme.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pgn by remember { mutableStateOf("") }
    var pasted by remember { mutableStateOf("") }
    var sourceLabel by remember { mutableStateOf("") }
    var player by remember { mutableStateOf("") }
    var side by remember { mutableStateOf(StylePlayerSide.AUTO) }
    var report by remember { mutableStateOf<LearnedGameStyle?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var generation by remember { mutableIntStateOf(0) }

    fun invalidate() {
        generation++
        job?.cancel()
        job = null
        working = false
        report = null
        error = null
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            invalidate()
            pgn = ""
            pasted = ""
            sourceLabel = ""
            working = true
            val ticket = generation
            job = scope.launch {
                try {
                    val text = withContext(Dispatchers.IO) {
                        val input = context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Could not open file.")
                        input.use {
                            val output = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = it.read(buffer)
                                if (n < 0) break
                                require(output.size() + n <= GameStyleLearner.MAX_PGN_CHARS) { "PGN file must be under 2 MB." }
                                output.write(buffer, 0, n)
                            }
                            output.toString("UTF-8").removePrefix("\uFEFF")
                        }
                    }
                    pgn = text
                    pasted = ""
                    sourceLabel = "PGN file selected"
                } catch (cancelled: CancellationException) { throw cancelled
                } catch (e: Exception) { error = e.message ?: "Could not read the PGN file."
                } finally { if (ticket == generation) working = false }
            }
        }
    }
    GlassCard(cornerRadius = 24.dp, accentGlow = theme.accentPrimary,
        contentPadding = PaddingValues(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Learn from your games", style = MaterialTheme.typography.titleMedium, color = theme.textPrimary, fontWeight = FontWeight.Bold)
            Text("Build a local heuristic style profile from standard-chess PGN. This does not train or export a Maia neural network.", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
            NeumorphicButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !working,
                modifier = Modifier.fillMaxWidth().testTag("style_choose_pgn")) {
                Text("Choose PGN file", color = theme.textPrimary, fontWeight = FontWeight.SemiBold)
            }
            if (sourceLabel.isNotEmpty()) Text(sourceLabel, color = theme.accentBright, style = MaterialTheme.typography.labelSmall)
            GlassTextField(value = pasted, onValueChange = {
                invalidate(); pasted = it.take(GameStyleLearner.MAX_PGN_CHARS); pgn = pasted; sourceLabel = if (pasted.isBlank()) "" else "Pasted PGN"
            }, placeholder = "Or paste PGN here", singleLine = false, maxLines = 4, modifier = Modifier.fillMaxWidth().testTag("style_paste_pgn"))
            GlassTextField(value = player, onValueChange = { invalidate(); player = it }, placeholder = "Player name (required for Auto)", modifier = Modifier.fillMaxWidth().testTag("style_player_name"))
            Text("Moves to learn", style = MaterialTheme.typography.labelMedium, color = theme.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StylePlayerSide.entries.forEach { option ->
                    NeumorphicPill(label = when (option) { StylePlayerSide.AUTO -> "Auto"; StylePlayerSide.WHITE -> "White"; StylePlayerSide.BLACK -> "Black" },
                        selected = side == option, accent = theme.accentBright,
                        onClick = { invalidate(); side = option })
                }
            }
            Text("Auto matches player names in PGN headers. White/Black can be used for unnamed games. Two distinct games and 20 player moves minimum; up to 200 games.", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
            NeumorphicButton(onClick = {
                invalidate()
                working = true
                val input = pgn
                val name = player
                val playerSide = side
                val ticket = generation
                job = scope.launch {
                    try {
                        report = withContext(Dispatchers.Default) {
                            val coroutine = currentCoroutineContext()
                            GameStyleLearner.learn(input, name, playerSide) { coroutine.ensureActive() }
                        }
                    } catch (cancelled: CancellationException) { throw cancelled
                    } catch (e: Exception) { error = e.message ?: "Could not analyze those games."
                    } finally { if (ticket == generation) working = false }
                }
            }, enabled = !working && pgn.isNotBlank(), isPrimary = true, accentColor = theme.accentPrimary,
                modifier = Modifier.fillMaxWidth().testTag("style_analyze_games")) {
                Text(if (working) "Processing…" else "Analyze games", color = theme.onAccent, fontWeight = FontWeight.Bold)
            }
            if (working) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = theme.accentBright)
                NeumorphicButton(onClick = { invalidate() }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = theme.textPrimary) }
            }
            error?.let { Text(it, color = theme.danger, style = MaterialTheme.typography.bodySmall) }
            report?.let { result ->
                NeumorphicWell(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp, contentPadding = PaddingValues(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${result.games} games  ·  ${result.moves} player moves", color = theme.textPrimary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("Captures ${result.captures} / ${result.captureOpportunities} opportunities  ·  Checks ${result.checks} / ${result.checkOpportunities} opportunities", color = theme.textSecondary, style = MaterialTheme.typography.bodySmall)
                        Text("Castled in ${result.castledGames} of ${result.games} games  ·  Skipped ${result.skippedGames}  ·  Duplicates ${result.duplicates}", color = theme.textSecondary, style = MaterialTheme.typography.bodySmall)
                        Text("Applies smoothed capture and check preferences only. Other controls stay unchanged; no prediction accuracy is claimed.", color = theme.textSecondary, style = MaterialTheme.typography.bodySmall)
                        NeumorphicButton(onClick = { onApply(result) }, modifier = Modifier.fillMaxWidth().testTag("style_apply_profile")) {
                            Text("Apply to profile below", color = theme.textPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookSmithModule(viewModel: AcasMainViewModel) {
    val entries by viewModel.bookSmithEntries.collectAsStateWithLifecycle()
    val studio by viewModel.studioState.collectAsStateWithLifecycle()
    val theme = LocalAcasTheme.current
    var bookName by remember { mutableStateOf("A.C.A.S Custom Book") }
    var uciMove by remember { mutableStateOf(studio.evaluation?.pvLines?.firstOrNull()?.movesUci?.firstOrNull() ?: "e2e4") }
    var weight by remember { mutableFloatStateOf(95f) }
    var commentary by remember { mutableStateOf("") }

    LaunchedEffect(studio.position, studio.evaluation) {
        val suggested = studio.evaluation?.pvLines?.firstOrNull()?.movesUci?.firstOrNull()
        if (!suggested.isNullOrBlank()) {
            uciMove = suggested
        }
    }

    GlassCard(
        cornerRadius = 24.dp,
        accentGlow = theme.secondary,
        contentPadding = PaddingValues(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Book, contentDescription = null, tint = theme.secondary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("BookSmith Opening Repertoire Builder", style = MaterialTheme.typography.titleMedium, color = theme.textPrimary)
                Text(
                    "Bind moves to the active Studio board FEN — prioritized before search",
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.textSecondary
                )
            }
        }

        GlassTextField(
            value = bookName,
            onValueChange = { bookName = it },
            placeholder = "Book Name",
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassTextField(
                value = uciMove,
                onValueChange = { uciMove = it },
                placeholder = "UCI (e2e4)",
                modifier = Modifier.weight(1f)
            )
            GlassTextField(
                value = commentary,
                onValueChange = { commentary = it },
                placeholder = "Commentary note",
                modifier = Modifier.weight(1.3f)
            )
        }
        NeumorphicSliderRow("Priority Weight", "${weight.roundToInt()}", weight, 10f..100f, { weight = it }, accent = theme.secondary)

        NeumorphicButton(
            onClick = {
                viewModel.addBookSmithEntry(bookName, uciMove, weight.roundToInt(), commentary)
                commentary = ""
            },
            isPrimary = true,
            accentColor = theme.secondary,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("add_booksmith_button")
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = theme.onAccent)
            Spacer(Modifier.width(6.dp))
            Text("Add Move to Active Position Book", color = theme.onAccent, fontWeight = FontWeight.Bold)
        }
    }

    Text("Active BookSmith Entries (${entries.size})", style = MaterialTheme.typography.titleSmall, color = theme.textPrimary)
    if (entries.isEmpty()) {
        EmptyGlassCard("No opening book moves stored yet.")
    } else {
        entries.forEach { entry ->
            GlassCard(
                cornerRadius = 18.dp,
                contentPadding = PaddingValues(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${entry.sanMove} (${entry.uciMove}) • Weight ${entry.weight}", style = MaterialTheme.typography.titleSmall, color = theme.secondary)
                        Text("${entry.bookName} — ${entry.commentary.ifBlank { entry.fenKey.take(32) }}", style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
                    }
                    NeumorphicIconButton(
                        icon = Icons.Filled.Delete,
                        contentDescription = "Remove Book Entry",
                        tint = theme.textSecondary,
                        size = 48.dp,
                        onClick = { viewModel.deleteBookSmithEntry(entry.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MatchArchiveModule(
    viewModel: AcasMainViewModel,
    onOpenLoadedPositionInStudio: () -> Unit
) {
    val games by viewModel.archivedGames.collectAsStateWithLifecycle()
    val theme = LocalAcasTheme.current
    val clipboard = LocalClipboardManager.current

    Text("Saved Match Archive (${games.size})", style = MaterialTheme.typography.titleSmall, color = theme.textPrimary)
    if (games.isEmpty()) {
        EmptyGlassCard("No archived matches yet. Tap 'Save' on the Analysis Board to store games locally.")
    } else {
        games.forEach { g ->
            GlassCard(
                cornerRadius = 18.dp,
                contentPadding = PaddingValues(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(g.title, style = MaterialTheme.typography.titleSmall, color = theme.accentBright)
                        Text(if (g.source == "Analysis Studio") {
                            if (g.accuracyPct < 0) "${g.source} • Move-quality score unavailable"
                            else "${g.source} • Move-quality score ${g.accuracyPct}% (analyzed moves only)"
                        } else "${g.source} • Accuracy ${g.accuracyPct}%",
                            style = MaterialTheme.typography.bodySmall, color = theme.textSecondary)
                    }
                    NeumorphicIconButton(
                        icon = Icons.Filled.ContentCopy,
                        contentDescription = "Copy PGN",
                        tint = theme.secondary,
                        size = 48.dp,
                        onClick = { clipboard.setText(AnnotatedString(g.pgn)) }
                    )
                    NeumorphicPill(
                        label = "Load",
                        selected = false,
                        accent = theme.accentBright,
                        onClick = {
                            if (viewModel.loadFenIntoStudio(g.finalFen)) onOpenLoadedPositionInStudio()
                        }
                    )
                    NeumorphicIconButton(
                        icon = Icons.Filled.Delete,
                        contentDescription = "Delete Match",
                        tint = theme.textSecondary,
                        size = 48.dp,
                        onClick = { viewModel.deleteArchivedGame(g.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyGlassCard(message: String) {
    val theme = LocalAcasTheme.current
    GlassCard(
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = theme.textSecondary
        )
    }
}
