package com.stormsignal.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stormsignal.app.data.alerts.OpportunityAlertNotifier
import com.stormsignal.app.data.alerts.OpportunityAlertScheduler
import com.stormsignal.app.ui.StormViewModel
import com.stormsignal.app.ui.components.OpportunityAlertBanner
import com.stormsignal.app.ui.components.StormNeonBackdrop
import com.stormsignal.app.ui.screens.AnalyzeScreen
import com.stormsignal.app.ui.screens.DashboardScreen
import com.stormsignal.app.ui.screens.GenesisScreen
import com.stormsignal.app.ui.screens.LabToolsScreen
import com.stormsignal.app.ui.screens.RadarScreen
import com.stormsignal.app.ui.screens.SettingsScreen
import com.stormsignal.app.ui.theme.StormSignalTheme
import com.stormsignal.app.ui.theme.StormTheme

private enum class StormTab(val labelRes: Int, val icon: ImageVector, val testTag: String) {
    DASHBOARD(R.string.nav_dashboard, Icons.Rounded.Dashboard, "nav_dashboard"),
    RADAR(R.string.nav_radar, Icons.Rounded.Radar, "nav_radar"),
    ANALYZE(R.string.nav_analyze, Icons.Rounded.AutoGraph, "nav_analyze"),
    SETTINGS(R.string.nav_settings, Icons.Rounded.Settings, "nav_settings")
}

private enum class SubScreen {
    NONE,
    GENESIS,
    LAB
}

class MainActivity : ComponentActivity() {
    private val pendingAlertSymbol = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pendingAlertSymbol.value = intent?.getStringExtra(OpportunityAlertNotifier.EXTRA_ALERT_SYMBOL)
        OpportunityAlertNotifier.ensureChannel(this)

        enableEdgeToEdge()

        setContent {
            val vm: StormViewModel = viewModel()
            val prefsLoaded by vm.appPreferencesLoaded.collectAsStateWithLifecycle()
            StormSignalTheme(darkTheme = prefsLoaded?.isDarkTheme ?: true) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val loaded = prefsLoaded
                    when {
                        loaded == null -> {
                            // Wait silently for DataStore so the first-launch gate never flashes on subsequent launches.
                        }
                        !loaded.termsAccepted -> {
                            com.stormsignal.app.ui.screens.TermsAcceptanceGateScreen(
                                onAccept = { vm.setTermsAccepted(true) }
                            )
                        }
                        else -> {
                            StormSignalApp(
                                viewModel = vm,
                                initialAlertSymbol = pendingAlertSymbol.value,
                                onConsumeAlertSymbol = { pendingAlertSymbol.value = null }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(OpportunityAlertNotifier.EXTRA_ALERT_SYMBOL)?.let { sym ->
            pendingAlertSymbol.value = sym
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StormSignalApp(
    viewModel: StormViewModel,
    initialAlertSymbol: String? = null,
    onConsumeAlertSymbol: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val history by viewModel.signalHistory.collectAsStateWithLifecycle()
    val episodes by viewModel.radarEpisodes.collectAsStateWithLifecycle()
    val prefs by viewModel.appPreferences.collectAsStateWithLifecycle()
    val inAppAlert by viewModel.inAppOpportunityAlert.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(StormTab.DASHBOARD) }
    var subScreen by rememberSaveable { mutableStateOf(SubScreen.NONE) }
    var radarInitialFilter by rememberSaveable { mutableStateOf("ALL") }
    val snackbarHostState = remember { SnackbarHostState() }

    var hasNotifPermission by remember {
        mutableStateOf(OpportunityAlertNotifier.hasNotificationPermission(context))
    }
    var showPermissionRationaleDialog by rememberSaveable { mutableStateOf(false) }

    // Refresh permission flag whenever user returns from system notification settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotifPermission = OpportunityAlertNotifier.hasNotificationPermission(context)
                if (hasNotifPermission && prefs.alertsEnabled) {
                    OpportunityAlertScheduler.schedule(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
        if (granted) {
            viewModel.setPermissionDeniedOnce(false)
            viewModel.setAlertsEnabled(true)
            OpportunityAlertScheduler.schedule(context)
        } else {
            viewModel.setPermissionDeniedOnce(true)
            viewModel.setAlertsEnabled(false)
        }
    }

    val openSystemNotificationSettings: () -> Unit = {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.fromParts("package", context.packageName, null)
            }
        }
        runCatching { context.startActivity(intent) }
    }

    val handleToggleAlerts: (Boolean) -> Unit = { enable ->
        if (!enable) {
            viewModel.setAlertsEnabled(false)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !OpportunityAlertNotifier.hasNotificationPermission(context)
        ) {
            showPermissionRationaleDialog = true
        } else {
            hasNotifPermission = OpportunityAlertNotifier.hasNotificationPermission(context)
            if (hasNotifPermission) {
                viewModel.setAlertsEnabled(true)
            } else {
                openSystemNotificationSettings()
            }
        }
    }

    // Schedule periodic background checks cleanly when permitted & enabled
    LaunchedEffect(prefs.alertsEnabled, hasNotifPermission) {
        if (prefs.alertsEnabled && hasNotifPermission) {
            OpportunityAlertScheduler.schedule(context)
        }
    }

    // Handle deep link from Opportunity Alert notification tap
    LaunchedEffect(initialAlertSymbol) {
        if (!initialAlertSymbol.isNullOrBlank()) {
            subScreen = SubScreen.NONE
            currentTab = StormTab.ANALYZE
            viewModel.analyzeSymbol(initialAlertSymbol, state.selectedInterval, state.selectedSource, forceRefresh = true)
            onConsumeAlertSymbol()
        }
    }

    LaunchedEffect(state.statusBannerFa) {
        val msg = state.statusBannerFa
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    // Handle Android Back button for sub-screens and secondary tabs
    BackHandler(enabled = subScreen != SubScreen.NONE || currentTab != StormTab.DASHBOARD) {
        if (subScreen != SubScreen.NONE) {
            subScreen = SubScreen.NONE
        } else {
            currentTab = StormTab.DASHBOARD
        }
    }

    val openSymbolAndAnalyze: (String) -> Unit = { sym ->
        viewModel.dismissInAppAlert()
        subScreen = SubScreen.NONE
        currentTab = StormTab.ANALYZE
        viewModel.analyzeSymbol(sym, state.selectedInterval, state.selectedSource, forceRefresh = true)
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val c = StormTheme.colors
    val headerTitle = when (subScreen) {
        SubScreen.GENESIS -> stringResource(R.string.nav_genesis)
        SubScreen.LAB -> stringResource(R.string.nav_lab)
        SubScreen.NONE -> when (currentTab) {
            StormTab.DASHBOARD -> stringResource(R.string.app_name)
            StormTab.RADAR -> stringResource(R.string.nav_radar)
            StormTab.ANALYZE -> stringResource(R.string.nav_analyze)
            StormTab.SETTINGS -> stringResource(R.string.nav_settings)
        }
    }

    if (showPermissionRationaleDialog) {
        AlertDialog(
            onDismissRequest = { showPermissionRationaleDialog = false },
            title = { Text("اجازه ارسال هشدار فرصت") },
            text = { Text(stringResource(R.string.alert_permission_rationale)) },
            confirmButton = {
                Button(
                    onClick = {
                        showPermissionRationaleDialog = false
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                ) {
                    Text("فعال‌سازی")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPermissionRationaleDialog = false
                        viewModel.setAlertsEnabled(false)
                    }
                ) {
                    Text("فعلاً نه")
                }
            }
        )
    }

    StormNeonBackdrop(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    LargeTopAppBar(
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(end = 8.dp)
                            ) {
                                Text(
                                    text = headerTitle,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (prefs.isProMode) {
                                    Surface(
                                        modifier = Modifier.padding(start = 8.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        color = c.infoSoft
                                    ) {
                                        Text(
                                            text = "حرفه‌ای",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = c.infoOnSoft,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        },
                        navigationIcon = {
                            if (subScreen != SubScreen.NONE) {
                                IconButton(
                                    onClick = { subScreen = SubScreen.NONE },
                                    modifier = Modifier.testTag("topbar_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "بازگشت"
                                    )
                                }
                            }
                        },
                        actions = {
                            if (subScreen == SubScreen.NONE && currentTab != StormTab.SETTINGS) {
                                IconButton(
                                    onClick = { handleToggleAlerts(!(prefs.alertsEnabled && hasNotifPermission)) },
                                    modifier = Modifier.testTag("topbar_alerts_button")
                                ) {
                                    Icon(
                                        imageVector = if (prefs.alertsEnabled && hasNotifPermission) {
                                            Icons.Rounded.NotificationsActive
                                        } else {
                                            Icons.Rounded.NotificationsOff
                                        },
                                        contentDescription = stringResource(R.string.cd_toggle_alerts),
                                        tint = if (prefs.alertsEnabled && hasNotifPermission) c.bull else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.largeTopAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            scrolledContainerColor = MaterialTheme.colorScheme.surface
                        ),
                        scrollBehavior = scrollBehavior
                    )
                },
                bottomBar = {
                    if (!useRail && subScreen == SubScreen.NONE) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                                StormTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                                        label = {
                                            Text(
                                                text = stringResource(tab.labelRes),
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                ),
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier.testTag(tab.testTag),
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = c.bullSoft,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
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
                    if (useRail && subScreen == SubScreen.NONE) {
                        NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                            StormTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1
                                        )
                                    },
                                    modifier = Modifier.testTag(tab.testTag),
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = c.bullSoft,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                    ) {
                        OpportunityAlertBanner(
                            alert = inAppAlert,
                            onOpenSymbol = openSymbolAndAnalyze,
                            onDismiss = { viewModel.dismissInAppAlert() }
                        )

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            AnimatedContent(
                                targetState = Pair(subScreen, currentTab),
                                transitionSpec = {
                                    fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(160))
                                },
                                label = "main_nav_transition"
                            ) { (activeSub, activeTab) ->
                                when (activeSub) {
                                    SubScreen.GENESIS -> GenesisScreen(state = state)

                                    SubScreen.LAB -> LabToolsScreen(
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

                                    SubScreen.NONE -> when (activeTab) {
                                        StormTab.DASHBOARD -> DashboardScreen(
                                            state = state,
                                            episodes = episodes,
                                            isProMode = prefs.isProMode,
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
                                            onGoToLab = { subScreen = SubScreen.LAB }
                                        )

                                        StormTab.RADAR -> RadarScreen(
                                            state = state,
                                            episodes = episodes,
                                            initialFilter = radarInitialFilter,
                                            alertsEnabled = prefs.alertsEnabled && hasNotifPermission,
                                            onToggleAlerts = { handleToggleAlerts(!(prefs.alertsEnabled && hasNotifPermission)) },
                                            isProMode = prefs.isProMode,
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

                                        StormTab.ANALYZE -> AnalyzeScreen(
                                            state = state,
                                            isProMode = prefs.isProMode,
                                            onAnalyze = { sym, tf, src ->
                                                viewModel.analyzeSymbol(sym, tf, src, forceRefresh = true)
                                            },
                                            onSearchQueryChange = { q -> viewModel.updateSymbolSearch(q) },
                                            onRunDeepAudit = { viewModel.runGeminiDeepAudit() },
                                            onOpenGenesis = { subScreen = SubScreen.GENESIS },
                                            onTrackSignal = { viewModel.trackCurrentAnalysis() },
                                            onCancelDeepAudit = { viewModel.cancelDeepAudit() }
                                        )

                                        StormTab.SETTINGS -> SettingsScreen(
                                            prefs = prefs,
                                            hasNotificationPermission = hasNotifPermission,
                                            onToggleDarkTheme = { viewModel.setDarkTheme(it) },
                                            onToggleProMode = { viewModel.setProMode(it) },
                                            onToggleAlerts = handleToggleAlerts,
                                            onOpenSystemNotificationSettings = openSystemNotificationSettings,
                                            onOpenGenesis = { subScreen = SubScreen.GENESIS },
                                            onOpenLab = { subScreen = SubScreen.LAB }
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
