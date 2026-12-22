package com.stormsignal.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stormsignal.app.data.ai.configureAppCheck
import com.stormsignal.app.ui.StormViewModel
import com.stormsignal.app.ui.components.StormNeonBackdrop
import com.stormsignal.app.ui.screens.AnalyzeScreen
import com.stormsignal.app.ui.screens.DashboardScreen
import com.stormsignal.app.ui.screens.GenesisScreen
import com.stormsignal.app.ui.screens.LabToolsScreen
import com.stormsignal.app.ui.screens.RadarScreen
import com.stormsignal.app.ui.theme.AccentCyanSoft
import com.stormsignal.app.ui.theme.NeonCyan
import com.stormsignal.app.ui.theme.NeonPurple
import com.stormsignal.app.ui.theme.StormBgDeep
import com.stormsignal.app.ui.theme.StormSignalTheme
import com.stormsignal.app.ui.theme.StormSurface
import com.stormsignal.app.ui.theme.StormTextSecondary
import com.stormsignal.app.ui.theme.withNeonGlow

private enum class StormTab(val labelRes: Int, val icon: ImageVector, val testTag: String) {
    DASHBOARD(R.string.nav_dashboard, Icons.Rounded.Dashboard, "nav_dashboard"),
    ANALYZE(R.string.nav_analyze, Icons.Rounded.AutoGraph, "nav_analyze"),
    RADAR(R.string.nav_radar, Icons.Rounded.Radar, "nav_radar"),
    GENESIS(R.string.nav_genesis, Icons.Rounded.Hub, "nav_genesis"),
    LAB(R.string.nav_lab, Icons.Rounded.Psychology, "nav_lab")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1 (MANDATORY): Configure Firebase App Check with launch intent BEFORE any UI/ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            StormSignalTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = StormBgDeep
                ) {
                    StormSignalApp()
                }
            }
        }
    }
}

@Composable
private fun StormSignalApp(
    viewModel: StormViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val history by viewModel.signalHistory.collectAsStateWithLifecycle()
    val episodes by viewModel.radarEpisodes.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(StormTab.DASHBOARD) }
    var radarInitialFilter by rememberSaveable { mutableStateOf("ALL") }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusBannerFa) {
        val msg = state.statusBannerFa
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    // Properly handle Android system Back button on secondary tabs
    BackHandler(enabled = currentTab != StormTab.DASHBOARD) {
        currentTab = StormTab.DASHBOARD
    }

    val openSymbolAndAnalyze: (String) -> Unit = { sym ->
        currentTab = StormTab.ANALYZE
        viewModel.analyzeSymbol(sym, state.selectedInterval, state.selectedSource, forceRefresh = true)
    }

    StormNeonBackdrop(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.2.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color.Transparent,
                                                NeonCyan.copy(alpha = 0.65f),
                                                NeonPurple.copy(alpha = 0.65f),
                                                Color.Transparent
                                            )
                                        )
                                    )
                            )
                            NavigationBar(containerColor = StormSurface.copy(alpha = 0.94f)) {
                                StormTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                                        label = {
                                            Text(
                                                text = stringResource(tab.labelRes),
                                                style = if (selected) {
                                                    MaterialTheme.typography.labelSmall.withNeonGlow(NeonCyan, 9f, 0.65f)
                                                } else {
                                                    MaterialTheme.typography.labelSmall
                                                },
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier.testTag(tab.testTag),
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = NeonCyan,
                                            selectedTextColor = NeonCyan,
                                            indicatorColor = AccentCyanSoft.copy(alpha = 0.85f),
                                            unselectedIconColor = StormTextSecondary,
                                            unselectedTextColor = StormTextSecondary
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(containerColor = StormSurface.copy(alpha = 0.94f)) {
                            StormTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                                    label = {
                                        Text(
                                            stringResource(tab.labelRes),
                                            style = if (selected) {
                                                MaterialTheme.typography.labelSmall.withNeonGlow(NeonCyan, 9f, 0.65f)
                                            } else {
                                                MaterialTheme.typography.labelSmall
                                            }
                                        )
                                    },
                                    modifier = Modifier.testTag(tab.testTag),
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = NeonCyan,
                                        selectedTextColor = NeonCyan,
                                        indicatorColor = AccentCyanSoft.copy(alpha = 0.85f),
                                        unselectedIconColor = StormTextSecondary,
                                        unselectedTextColor = StormTextSecondary
                                    )
                                )
                            }
                        }
                    }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (currentTab) {
                        StormTab.DASHBOARD -> DashboardScreen(
                            state = state,
                            episodes = episodes,
                            onRefreshAll = {
                                viewModel.refreshGlance()
                                viewModel.analyzeSymbol(forceRefresh = true)
                            },
                            onOpenSymbol = openSymbolAndAnalyze,
                            onGoToRadar = {
                                radarInitialFilter = "ALL"
                                currentTab = StormTab.RADAR
                            },
                            onGoToTracking = {
                                radarInitialFilter = "TRACKING"
                                currentTab = StormTab.RADAR
                            },
                            onGoToLab = { currentTab = StormTab.LAB }
                        )

                        StormTab.ANALYZE -> AnalyzeScreen(
                            state = state,
                            onAnalyze = { sym, tf, src ->
                                viewModel.analyzeSymbol(sym, tf, src, forceRefresh = true)
                            },
                            onSearchQueryChange = { q -> viewModel.updateSymbolSearch(q) },
                            onRunDeepAudit = { viewModel.runGeminiDeepAudit() },
                            onOpenGenesis = { currentTab = StormTab.GENESIS },
                            onTrackSignal = { viewModel.trackCurrentAnalysis() },
                            onCancelDeepAudit = { viewModel.cancelDeepAudit() }
                        )

                        StormTab.RADAR -> RadarScreen(
                            state = state,
                            episodes = episodes,
                            initialFilter = radarInitialFilter,
                            onRunScan = { viewModel.runRadarScan() },
                            onCancelScan = { viewModel.cancelRadarScan() },
                            onTrainRadarLive = { viewModel.trainRadarModelLive() },
                            onSelectRadarInterval = { viewModel.setRadarInterval(it) },
                            onToggleExcludeMajors = { viewModel.toggleExcludeMajorCoins() },
                            onRefreshTracking = { viewModel.refreshTrackedCoins() },
                            onEnsureTrackingFresh = { viewModel.ensureTrackingFresh() },
                            onClearTracking = { viewModel.clearRadarEpisodes() },
                            onSelectSymbol = openSymbolAndAnalyze
                        )

                        StormTab.GENESIS -> GenesisScreen(state = state)

                        StormTab.LAB -> LabToolsScreen(
                            state = state,
                            episodes = episodes,
                            signalHistory = history,
                            onTrainHistoricalLive = { viewModel.trainHistoricalBrainLive() },
                            onSelectHistoricalTimeframe = { tf -> viewModel.selectHistoricalTrainTimeframe(tf) },
                            onTrainRadarLive = { viewModel.trainRadarModelLive() },
                            onDailySelfLearn = { viewModel.runDailySelfLearning() },
                            onImportHistoryText = { text, name -> viewModel.importAndTrainCustomHistory(text, name) },
                            onResetModels = { viewModel.resetModelsToCalibratedDefault() },
                            onRollbackHistorical = { viewModel.rollbackHistoricalToPreviousChampion() },
                            onRollbackRadar = { viewModel.rollbackRadarToPreviousChampion() },
                            onClearHistory = { viewModel.clearSignalHistory() },
                            onBuildAuditJson = { viewModel.buildAuditBundleJson() },
                            onOpenSymbol = openSymbolAndAnalyze
                        )
                    }
                }
            }
        }
    }
    }
}
