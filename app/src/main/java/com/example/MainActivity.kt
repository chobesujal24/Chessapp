package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import android.os.Build
import android.Manifest
import android.content.Intent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.coach.configureAppCheck
import com.example.data.AcasSettings
import com.example.ui.AcasToolsScreen
import com.example.ui.AnalysisStudioScreen
import com.example.ui.EnginesModelsScreen
import com.example.ui.LiveArenaScreen
import com.example.ui.components.AmbientObsidianBackdrop
import com.example.ui.components.FloatingPillBottomDock
import com.example.ui.components.FloatingSvgDockItem
import com.example.ui.components.UpdatePopupDialog
import com.example.ui.debug.FloatingRecompositionHud
import com.example.ui.debug.LocalRecompositionDebugEnabled
import com.example.ui.debug.recompositionDebugger
import com.example.ui.theme.AcasFontChoice
import com.example.ui.theme.AcasI18n
import com.example.ui.theme.AcasMobileTheme
import com.example.ui.theme.LocalAcasTheme
import com.example.viewmodel.AcasMainViewModel
import com.example.viewmodel.BoardWorkspaceMode

object AcasRoutes {
    const val LIVE_ARENA = "live_arena"
    const val ANALYSIS_STUDIO = "analysis_studio"
    const val ENGINES_MODELS = "engines_models"
    const val ACAS_TOOLS = "acas_tools"
}

class MainActivity : ComponentActivity() {
    private var notificationTarget by mutableStateOf<String?>(null)

    private fun receiveNotificationIntent(intent: Intent?) {
        val target = intent?.getStringExtra(com.example.notifications.AppNotifications.EXTRA_DESTINATION)
        if (target in setOf(com.example.notifications.AppNotifications.UPDATE,
                com.example.notifications.AppNotifications.REVIEW, com.example.notifications.AppNotifications.SYNC)) {
            notificationTarget = target
            intent?.removeExtra(com.example.notifications.AppNotifications.EXTRA_DESTINATION)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveNotificationIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        receiveNotificationIntent(intent)
        // CRITICAL: Configure Firebase App Check FIRST in MainActivity.onCreate before any Firebase.ai call
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        setContent {
            val viewModel: AcasMainViewModel = viewModel()
            val notificationRequests by viewModel.notificationPermissionRequest.collectAsStateWithLifecycle()
            val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
            LaunchedEffect(notificationRequests) {
                val preferences = getSharedPreferences("acas_notification_permission", MODE_PRIVATE)
                if (notificationRequests > 0 && Build.VERSION.SDK_INT >= 33 &&
                    !preferences.getBoolean("requested", false) &&
                    ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    preferences.edit().putBoolean("requested", true).apply()
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val fontChoice = remember(settings.selectedFontId) {
                AcasFontChoice.fromId(settings.selectedFontId)
            }
            AcasMobileTheme(
                appThemeId = settings.selectedAppThemeId,
                fontChoice = fontChoice,
                useDynamicColor = settings.useDynamicColor
            ) {
                val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                LaunchedEffect(isDarkSurface) {
                    val style = if (isDarkSurface) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }

                CompositionLocalProvider(
                    LocalRecompositionDebugEnabled provides settings.showRecompositionOverlay
                ) {
                    AmbientObsidianBackdrop {
                        AcasMainShell(
                            viewModel = viewModel,
                            settings = settings,
                            notificationTarget = notificationTarget,
                            onNotificationHandled = { notificationTarget = null }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AcasMainShell(
    viewModel: AcasMainViewModel,
    settings: AcasSettings,
    notificationTarget: String?,
    onNotificationHandled: () -> Unit
) {
    val navController = rememberNavController()
    val banner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val isFullscreen by viewModel.isFullscreen.collectAsStateWithLifecycle()
    val isLiveMatchActive by viewModel.isLiveMatchActive.collectAsStateWithLifecycle()
    val workspaceMode by viewModel.boardWorkspaceMode.collectAsStateWithLifecycle()
    val reviewState by viewModel.gameReviewState.collectAsStateWithLifecycle()
    val showUpdateDialog by viewModel.showUpdateDialog.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val locale = remember(settings.selectedLocaleCode) {
        AcasI18n.bundleFor(settings.selectedLocaleCode)
    }
    val cs = MaterialTheme.colorScheme
    val palette = LocalAcasTheme.current

    LaunchedEffect(banner) {
        if (!banner.isNullOrBlank()) {
            snackbarHostState.showSnackbar(banner!!)
            viewModel.clearBanner()
        }
    }

    val leftDockItems = remember(locale) {
        listOf(
            FloatingSvgDockItem(
                route = AcasRoutes.ANALYSIS_STUDIO,
                label = locale.boardTab,
                selectedSvgRes = R.drawable.ic_svg_nav_home_filled,
                unselectedSvgRes = R.drawable.ic_svg_nav_home_outline,
                testTag = "nav_tab_board"
            ),
            FloatingSvgDockItem(
                route = AcasRoutes.LIVE_ARENA,
                label = locale.liveTab,
                selectedSvgRes = R.drawable.ic_svg_nav_arena_filled,
                unselectedSvgRes = R.drawable.ic_svg_nav_arena_outline,
                testTag = "nav_tab_live",
                preserveSelectedColors = true
            )
        )
    }

    val rightDockItems = remember(locale) {
        listOf(
            FloatingSvgDockItem(
                route = AcasRoutes.ENGINES_MODELS,
                label = locale.enginesTab,
                selectedSvgRes = R.drawable.ic_svg_nav_models_filled,
                unselectedSvgRes = R.drawable.ic_svg_nav_models_outline,
                testTag = "nav_tab_engines",
                preserveSelectedColors = true
            ),
            FloatingSvgDockItem(
                route = AcasRoutes.ACAS_TOOLS,
                label = locale.toolsTab,
                selectedSvgRes = R.drawable.ic_svg_nav_settings_filled,
                unselectedSvgRes = R.drawable.ic_svg_nav_settings_outline,
                testTag = "nav_tab_tools"
            )
        )
    }

    val allDestinations = remember(leftDockItems, rightDockItems) {
        leftDockItems + rightDockItems
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: AcasRoutes.ANALYSIS_STUDIO
    val isMoveByMoveReview = currentRoute == AcasRoutes.ANALYSIS_STUDIO &&
        workspaceMode == BoardWorkspaceMode.REVIEW &&
        reviewState.isActive &&
        reviewState.selectedTabIndex == 0
    val hideNavigationChrome = isFullscreen || isLiveMatchActive || isMoveByMoveReview

    fun navigateTo(route: String) {
        viewModel.setFullscreen(false)
        navController.navigate(route) {
            popUpTo(navController.graph.startDestinationId) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(notificationTarget) {
        when (notificationTarget) {
            com.example.notifications.AppNotifications.UPDATE -> {
                viewModel.openUpdateDialog()
                if (viewModel.updateState.value.latestManifest == null) viewModel.checkForAppUpdates()
            }
            com.example.notifications.AppNotifications.REVIEW -> {
                navigateTo(AcasRoutes.ANALYSIS_STUDIO)
                viewModel.setBoardWorkspaceMode(BoardWorkspaceMode.REVIEW)
                if (!viewModel.gameReviewState.value.isActive) viewModel.requestChessComImport()
            }
            com.example.notifications.AppNotifications.SYNC -> {
                navigateTo(AcasRoutes.ANALYSIS_STUDIO)
                viewModel.setBoardWorkspaceMode(BoardWorkspaceMode.REVIEW)
                viewModel.requestChessComImport()
            }
        }
        if (notificationTarget != null) onNotificationHandled()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(bottom = if (!useRail && !hideNavigationChrome) 90.dp else 14.dp)
                ) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = cs.inverseSurface,
                        contentColor = cs.inverseOnSurface,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                ) {
                    AnimatedVisibility(
                        visible = useRail && !hideNavigationChrome,
                        enter = slideInHorizontally(tween(180)) { -it } + fadeIn(tween(150)),
                        exit = slideOutHorizontally(tween(150)) { -it } + fadeOut(tween(110))
                    ) {
                        Row {
                            NavigationRail(
                                containerColor = palette.dockSurface,
                                contentColor = cs.onSurface,
                                modifier = Modifier.navigationBarsPadding()
                            ) {
                                allDestinations.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateTo(dest.route) },
                                        modifier = Modifier.testTag(dest.testTag),
                                        icon = {
                                            Icon(
                                                painter = painterResource(
                                                    id = if (selected) dest.selectedSvgRes else dest.unselectedSvgRes
                                                ),
                                                contentDescription = dest.label,
                                                tint = when {
                                                    selected && dest.preserveSelectedColors -> Color.Unspecified
                                                    selected -> cs.primary
                                                    else -> palette.dockIconInactive
                                                },
                                                modifier = Modifier.size(24.dp)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = dest.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = cs.primary,
                                            selectedTextColor = cs.primary,
                                            indicatorColor = cs.primaryContainer,
                                            unselectedIconColor = palette.dockIconInactive,
                                            unselectedTextColor = cs.onSurfaceVariant
                                        )
                                    )
                                }
                            }
                            VerticalDivider(
                                thickness = 1.dp,
                                color = cs.outlineVariant.copy(alpha = 0.55f)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = AcasRoutes.ANALYSIS_STUDIO,
                            enterTransition = { fadeIn(tween(180)) },
                            exitTransition = { fadeOut(tween(120)) }
                        ) {
                            composable(AcasRoutes.ANALYSIS_STUDIO) {
                                AnalysisStudioScreen(
                                    viewModel = viewModel,
                                    locale = locale
                                )
                            }
                            composable(AcasRoutes.LIVE_ARENA) {
                                LiveArenaScreen(
                                    viewModel = viewModel,
                                    locale = locale,
                                    onOpenInStudio = { navigateTo(AcasRoutes.ANALYSIS_STUDIO) }
                                )
                            }
                            composable(AcasRoutes.ENGINES_MODELS) {
                                EnginesModelsScreen(
                                    viewModel = viewModel,
                                    onOpenAdvancedHub = {
                                        viewModel.requestToolsSubTab("ADVANCED")
                                        navigateTo(AcasRoutes.ACAS_TOOLS)
                                    },
                                    onOpenDoppelMaia = {
                                        viewModel.requestToolsSubTab("DOPPEL_MAIA")
                                        navigateTo(AcasRoutes.ACAS_TOOLS)
                                    }
                                )
                            }
                            composable(AcasRoutes.ACAS_TOOLS) {
                                AcasToolsScreen(
                                    viewModel = viewModel,
                                    onOpenLoadedPositionInStudio = { navigateTo(AcasRoutes.ANALYSIS_STUDIO) }
                                )
                            }
                        }
                    }
                }

                // Compact 4-Tab Soft Glassmorphism Floating Dock (auto-hidden in Live Match, Fullscreen & Move Review)
                AnimatedVisibility(
                    visible = !useRail && !hideNavigationChrome,
                    enter = slideInVertically(tween(220)) { it } + fadeIn(tween(180)),
                    exit = slideOutVertically(tween(160)) { it } + fadeOut(tween(120)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    FloatingPillBottomDock(
                        items = allDestinations,
                        currentRoute = currentRoute,
                        onSelectRoute = { navigateTo(it) },
                        modifier = Modifier.recompositionDebugger("BottomDock", showBadge = false)
                    )
                }

                if (settings.showRecompositionOverlay) {
                    FloatingRecompositionHud(
                        onClose = { viewModel.setShowRecompositionOverlay(false) }
                    )
                }
            }
        }
    }

    if (showUpdateDialog) {
        UpdatePopupDialog(
            updateState = updateState,
            updatePrefs = settings.updatePrefs,
            onDismiss = { viewModel.dismissUpdateDialog() },
            onCheckNow = { viewModel.checkForAppUpdates(silent = false) },
            onApplyOta = { viewModel.applyOtaHotPatch() },
            onDownloadApk = { viewModel.downloadApkUpdate() },
            onCancelDownload = { viewModel.cancelUpdateDownload() },
            canInstallPackages = { viewModel.canInstallApkPackages() },
            buildInstallIntent = { viewModel.buildApkInstallIntent() },
            buildUnknownSourcesIntent = { viewModel.buildUnknownSourcesSettingsIntent() }
        )
    }
}
