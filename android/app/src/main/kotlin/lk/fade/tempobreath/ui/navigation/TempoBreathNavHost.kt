package lk.fade.tempobreath.ui.navigation

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import lk.fade.tempobreath.BuildFlags
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.SessionMode
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.NavigationCommand
import lk.fade.tempobreath.ui.SessionViewModel
import lk.fade.tempobreath.ui.screens.DemoScreen
import lk.fade.tempobreath.ui.screens.GymSetupScreen
import lk.fade.tempobreath.ui.screens.GymTimerScreen
import lk.fade.tempobreath.ui.screens.HistoryScreen
import lk.fade.tempobreath.ui.screens.HomeScreen
import lk.fade.tempobreath.ui.screens.PausedScreen
import lk.fade.tempobreath.ui.screens.RecoverySetupScreen
import lk.fade.tempobreath.ui.screens.RecoveryTimerScreen
import lk.fade.tempobreath.ui.screens.RunSetupScreen
import lk.fade.tempobreath.ui.screens.RunWorkoutScreen
import lk.fade.tempobreath.ui.screens.SensorDiagnosticsScreen
import lk.fade.tempobreath.ui.screens.SettingsScreen
import lk.fade.tempobreath.ui.screens.SharePreviewScreen
import lk.fade.tempobreath.ui.screens.SummaryScreen
import lk.fade.tempobreath.ui.screens.WelcomeScreen

/** Route contracts matching app-flow.md (S01-S09, S11, S13) plus debug-only diagnostics. */
object Routes {
    const val WELCOME = "welcome"
    const val HOME = "home"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val SETUP_RUN = "setup/run"
    const val RUN_PATTERN = "run/{id}"
    const val GYM_SETUP = "gym/setup"
    const val GYM_PATTERN = "gym/{id}"
    const val RECOVERY_SETUP_PATTERN = "recovery/setup?origin={origin}"
    const val RECOVERY_PATTERN = "recovery/{id}"
    const val PAUSED_PATTERN = "paused/{id}"
    const val SUMMARY_PATTERN = "summary/{id}?origin={origin}"
    const val SHARE_PATTERN = "share/{id}"
    const val DEMO = "demo"
    const val DEBUG_SENSOR_DIAGNOSTICS = "debug/sensor-diagnostics"

    fun run(id: String): String = "run/$id"
    fun gym(id: String): String = "gym/$id"
    fun recoverySetup(origin: String = "home"): String = "recovery/setup?origin=$origin"
    fun recovery(id: String): String = "recovery/$id"
    fun paused(id: String): String = "paused/$id"
    fun summary(id: String, origin: String = "home"): String = "summary/$id?origin=$origin"
    fun share(id: String): String = "share/$id"

    fun activeRouteFor(mode: SessionMode, id: String): String = when (mode) {
        SessionMode.GYM -> gym(id)
        SessionMode.RECOVERY -> recovery(id)
        else -> run(id)
    }
}

@Composable
private fun TopLevelBottomBar(
    currentRoute: String,
    navController: NavController,
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
    ) {
        val destinations = listOf(
            Routes.HOME to "Home",
            Routes.HISTORY to "History",
            Routes.SETTINGS to "Settings",
        )
        destinations.forEach { (route, label) ->
            val selected = currentRoute == route
            NavigationBarItem(
                selected = selected,
                onClick = {
                    if (currentRoute != route) {
                        navController.navigate(route) {
                            popUpTo(Routes.HOME) { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                },
                icon = {
                    NavGlyph(
                        route = route,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                },
                label = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        ),
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

/** Crisp geometric Canvas glyphs for the 3 top-level destinations (zero external icon dependencies). */
@Composable
private fun NavGlyph(
    route: String,
    color: Color,
) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val stroke = 2.3.dp.toPx()
        when (route) {
            Routes.HOME -> {
                // Signature segmented sports arc
                val pad = stroke
                val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
                var angle = 140f
                repeat(3) {
                    drawArc(
                        color = color,
                        startAngle = angle,
                        sweepAngle = 72f,
                        useCenter = false,
                        topLeft = Offset(pad, pad),
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                    angle += 94f
                }
            }

            Routes.HISTORY -> {
                // Three telemetry log bars
                val ys = listOf(0.24f, 0.50f, 0.76f)
                val ends = listOf(0.88f, 0.68f, 0.94f)
                ys.forEachIndexed { i, yFrac ->
                    val y = size.height * yFrac
                    drawLine(
                        color = color,
                        start = Offset(size.width * 0.12f, y),
                        end = Offset(size.width * ends[i], y),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
            }

            else -> {
                // Precision equalizer / slider controls
                val ys = listOf(0.25f, 0.50f, 0.75f)
                val knobs = listOf(0.32f, 0.68f, 0.45f)
                ys.forEachIndexed { i, yFrac ->
                    val y = size.height * yFrac
                    drawLine(
                        color = color.copy(alpha = 0.45f),
                        start = Offset(size.width * 0.12f, y),
                        end = Offset(size.width * 0.88f, y),
                        strokeWidth = stroke * 0.75f,
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        color = color,
                        radius = stroke * 1.15f,
                        center = Offset(size.width * knobs[i], y),
                    )
                }
            }
        }
    }
}

@Composable
fun TempoBreathNavHost(
    viewModel: SessionViewModel,
) {
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val systemReducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
    val effectiveReducedMotion = uiState.preferences.reducedMotion || systemReducedMotion

    // Start on a non-parameterized destination; reattach to an existing live owner if needed.
    val startDestination = remember {
        if (viewModel.uiState.value.onboardingCompleted) Routes.HOME else Routes.WELCOME
    }

    LaunchedEffect(Unit) {
        val current = viewModel.uiState.value
        val activeId = current.session.sessionId?.value
        val currentRoute = navController.currentBackStackEntry?.destination?.route
        if (current.session.hasLiveOwner && activeId != null) {
            val targetRoute = if (current.session.phase == LifecyclePhase.PAUSED) {
                Routes.paused(activeId)
            } else {
                Routes.activeRouteFor(current.session.draft.mode, activeId)
            }
            val alreadyOnSessionRoute =
                currentRoute == Routes.RUN_PATTERN ||
                    currentRoute == Routes.GYM_PATTERN ||
                    currentRoute == Routes.RECOVERY_PATTERN ||
                    currentRoute == Routes.PAUSED_PATTERN
            if (!alreadyOnSessionRoute) {
                navController.navigate(targetRoute) {
                    launchSingleTop = true
                }
            }
        }
    }

    // Collect controller-driven navigation commands (emitted strictly AFTER output cancellation).
    LaunchedEffect(viewModel, navController) {
        viewModel.navigationEvents.collect { command ->
            when (command) {
                is NavigationCommand.OpenActive -> {
                    val mode = viewModel.uiState.value.session.draft.mode
                    navController.navigate(Routes.activeRouteFor(mode, command.sessionId.value)) {
                        popUpTo(Routes.HOME) { inclusive = false }
                        launchSingleTop = true
                    }
                }

                is NavigationCommand.OpenPaused -> {
                    navController.navigate(Routes.paused(command.sessionId.value)) {
                        popUpTo(Routes.HOME) { inclusive = false }
                        launchSingleTop = true
                    }
                }

                is NavigationCommand.OpenSummary -> {
                    navController.navigate(Routes.summary(command.sessionId.value, origin = "home")) {
                        // Replace workout routes so Back never returns to a finished workout.
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }

                NavigationCommand.ReturnHome -> {
                    navController.navigate(Routes.HOME) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = startDestination,
    ) {
        // S01 Welcome
        composable(Routes.WELCOME) {
            WelcomeScreen(
                onContinue = {
                    viewModel.completeOnboarding()
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.WELCOME) { inclusive = true }
                        launchSingleTop = true
                    }
                },
            )
        }

        // S02 Home
        composable(Routes.HOME) {
            HomeScreen(
                sessionState = uiState.session,
                attentionReason = uiState.activeAttention,
                onStartRunWalk = {
                    navController.navigate(Routes.SETUP_RUN) {
                        launchSingleTop = true
                    }
                },
                onStartGym = {
                    viewModel.resetGymSetup()
                    navController.navigate(Routes.GYM_SETUP) {
                        launchSingleTop = true
                    }
                },
                onStartRecovery = {
                    viewModel.resetRecoverySetup()
                    navController.navigate(Routes.recoverySetup("home")) {
                        launchSingleTop = true
                    }
                },
                onReturnToSession = {
                    val activeId = uiState.session.sessionId?.value
                    if (activeId == null) {
                        viewModel.reportMissingOwner()
                    } else if (uiState.session.phase == LifecyclePhase.PAUSED) {
                        navController.navigate(Routes.paused(activeId)) { launchSingleTop = true }
                    } else {
                        val mode = uiState.session.draft.mode
                        navController.navigate(Routes.activeRouteFor(mode, activeId)) { launchSingleTop = true }
                    }
                },
                onOpenDemo = {
                    navController.navigate(Routes.DEMO) {
                        launchSingleTop = true
                    }
                },
                onDismissAttention = { viewModel.dismissAttention() },
                onOpenSensorDiagnostics = if (BuildFlags.IS_DEBUG_BUILD) {
                    {
                        navController.navigate(Routes.DEBUG_SENSOR_DIAGNOSTICS) {
                            launchSingleTop = true
                        }
                    }
                } else {
                    null
                },
                bottomBar = { TopLevelBottomBar(Routes.HOME, navController) },
            )
        }

        // S09 History
        composable(Routes.HISTORY) {
            val sessions by viewModel.history.collectAsStateWithLifecycle()

            BackHandler {
                navController.navigate(Routes.HOME) {
                    popUpTo(Routes.HOME) { inclusive = true }
                    launchSingleTop = true
                }
            }

            HistoryScreen(
                sessions = sessions,
                onOpenSummary = { id ->
                    navController.navigate(Routes.summary(id.value, origin = "history")) {
                        launchSingleTop = true
                    }
                },
                onDeleteSession = viewModel::deleteSession,
                bottomBar = { TopLevelBottomBar(Routes.HISTORY, navController) },
            )
        }

        // S11 Settings
        composable(Routes.SETTINGS) {
            val sessions by viewModel.history.collectAsStateWithLifecycle()

            LaunchedEffect(Unit) {
                viewModel.refreshOutputReadiness()
            }

            DisposableEffect(Unit) {
                onDispose {
                    viewModel.stopPreview()
                }
            }

            BackHandler {
                viewModel.stopPreview()
                navController.navigate(Routes.HOME) {
                    popUpTo(Routes.HOME) { inclusive = true }
                    launchSingleTop = true
                }
            }

            SettingsScreen(
                preferences = uiState.preferences,
                outputReadiness = uiState.outputReadiness,
                canClearHistory = uiState.canClearHistory,
                historyCount = sessions.size,
                onSelectDefaultRatio = viewModel::setDefaultRatio,
                onSelectDefaultChannel = viewModel::setDefaultCueChannel,
                onToggleDefaultGhostCue = viewModel::setDefaultGhostCue,
                onToggleReducedMotion = viewModel::setReducedMotion,
                onTogglePreview = viewModel::toggleSettingsPreview,
                onConfirmClearHistory = viewModel::clearAllHistory,
                bottomBar = { TopLevelBottomBar(Routes.SETTINGS, navController) },
            )
        }

        // S03 Run/Walk Setup
        composable(Routes.SETUP_RUN) {
            val context = LocalContext.current
            var allowWithoutNotifications by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                viewModel.refreshOutputReadiness()
            }

            DisposableEffect(Unit) {
                onDispose {
                    viewModel.stopPreview()
                }
            }

            val notificationLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { granted ->
                if (granted) {
                    viewModel.startRunWalk()
                } else {
                    viewModel.reportAttention(AttentionReason.NOTIFICATION_DENIED)
                }
            }

            fun checkNotificationAndStart() {
                val needsNotificationCheck = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !allowWithoutNotifications &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED
                if (needsNotificationCheck) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    viewModel.startRunWalk()
                }
            }

            val activityRecognitionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { granted ->
                if (granted) {
                    checkNotificationAndStart()
                } else {
                    viewModel.reportAttention(AttentionReason.PERMISSION_DENIED)
                }
            }

            val startWithPermissionChecks: () -> Unit = {
                viewModel.stopPreview()
                viewModel.refreshOutputReadiness()
                val localFailure = viewModel.validateLocalPrerequisites()
                if (localFailure != null) {
                    viewModel.reportAttention(localFailure)
                } else if (uiState.draft.sourceType != StepSourceType.LIVE_ACCELEROMETER) {
                    viewModel.startRunWalk()
                } else {
                    val needsActivityRecognition = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.ACTIVITY_RECOGNITION,
                        ) != PackageManager.PERMISSION_GRANTED
                    if (needsActivityRecognition) {
                        activityRecognitionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                    } else {
                        checkNotificationAndStart()
                    }
                }
            }

            val openAppSettings: () -> Unit = {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                )
                runCatching { context.startActivity(intent) }
            }

            BackHandler {
                viewModel.resetDraftOnBack()
                navController.popBackStack(Routes.HOME, inclusive = false)
            }

            RunSetupScreen(
                draft = uiState.draft,
                outputReadiness = uiState.outputReadiness,
                isStartDisabled = uiState.session.isStartDisabled,
                attentionReason = uiState.activeAttention,
                onSelectRatio = viewModel::updateRatio,
                onSelectChannel = viewModel::updateCueChannel,
                onToggleGhostCue = viewModel::updateGhostCue,
                onTogglePreview = viewModel::togglePreview,
                onStart = startWithPermissionChecks,
                onContinueWithoutNotifications = {
                    allowWithoutNotifications = true
                    viewModel.dismissAttention()
                    viewModel.startRunWalk()
                },
                onOpenSettings = openAppSettings,
                onBack = {
                    viewModel.resetDraftOnBack()
                    navController.popBackStack(Routes.HOME, inclusive = false)
                },
                onDismissAttention = viewModel::dismissAttention,
            )
        }

        // S04 Active Run/Walk (ID-based ownership lookup)
        composable(
            route = Routes.RUN_PATTERN,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
        ) { backStackEntry ->
            val routeId = backStackEntry.arguments?.getString("id")
            val ownerId = uiState.session.sessionId?.value
            val ownerMatches = routeId != null && ownerId == routeId

            LaunchedEffect(routeId, ownerId, uiState.session.phase) {
                if (!ownerMatches && uiState.session.phase == LifecyclePhase.IDLE) {
                    viewModel.reportMissingOwner()
                    navController.navigate(Routes.HOME) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }

            BackHandler(enabled = ownerMatches) {
                viewModel.pause(PauseReason.BACK_PRESSED)
            }

            if (ownerMatches) {
                RunWorkoutScreen(
                    state = uiState.session,
                    onSelectRatio = viewModel::requestMidSessionRatioChange,
                    onRequestFullCues = viewModel::requestFullCues,
                    onEnableGhostCue = viewModel::enableGhostCue,
                    onPause = { viewModel.pause(PauseReason.USER_PAUSED) },
                    onFinish = viewModel::finish,
                    onRetrySave = viewModel::retrySave,
                    onConfirmDiscard = viewModel::confirmDiscard,
                    reducedMotion = effectiveReducedMotion,
                )
            }
        }

        // S07 Paused (Back remains paused per app-flow.md)
        composable(
            route = Routes.PAUSED_PATTERN,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
        ) { backStackEntry ->
            val routeId = backStackEntry.arguments?.getString("id")
            val ownerId = uiState.session.sessionId?.value
            val ownerMatches = routeId != null && ownerId == routeId

            LaunchedEffect(Unit) {
                viewModel.refreshOutputReadiness()
            }

            LaunchedEffect(routeId, ownerId, uiState.session.phase) {
                if (!ownerMatches && uiState.session.phase == LifecyclePhase.IDLE) {
                    viewModel.reportMissingOwner()
                    navController.navigate(Routes.HOME) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }

            BackHandler(enabled = ownerMatches) {
                // Intentionally remain paused per app-flow.md.
            }

            if (ownerMatches) {
                PausedScreen(
                    state = uiState.session,
                    audioRouteLabel = uiState.outputReadiness.audioRouteLabel,
                    onResume = viewModel::resume,
                    onFinish = viewModel::finish,
                    onRetrySave = viewModel::retrySave,
                    onConfirmDiscard = viewModel::confirmDiscard,
                )
            }
        }

        // S08 Summary (loaded strictly by ID from SessionStore; returns to History or Home)
        composable(
            route = Routes.SUMMARY_PATTERN,
            arguments = listOf(
                navArgument("id") { type = NavType.StringType },
                navArgument("origin") {
                    type = NavType.StringType
                    defaultValue = "home"
                },
            ),
        ) { backStackEntry ->
            val summaryId = backStackEntry.arguments?.getString("id").orEmpty()
            val origin = backStackEntry.arguments?.getString("origin") ?: "home"
            LaunchedEffect(summaryId) {
                viewModel.loadSummary(summaryId)
            }

            val returnDestination: () -> Unit = {
                viewModel.clearLoadedSummary()
                if (origin == "history") {
                    navController.navigate(Routes.HISTORY) {
                        popUpTo(Routes.HOME) { inclusive = false }
                        launchSingleTop = true
                    }
                } else {
                    navController.navigate(Routes.HOME) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }

            BackHandler(onBack = returnDestination)

            SummaryScreen(
                summary = uiState.loadedSummary,
                loadFailed = uiState.summaryLoadFailed,
                onStartRecovery = {
                    viewModel.resetRecoverySetup()
                    navController.navigate(Routes.recoverySetup("summary")) {
                        launchSingleTop = true
                    }
                },
                onPreviewShare = { id ->
                    navController.navigate(Routes.share(id.value)) {
                        launchSingleTop = true
                    }
                },
                onDelete = { id ->
                    viewModel.deleteSession(id)
                    returnDestination()
                },
                onDone = returnDestination,
            )
        }

        // S10 Redacted Share Preview (saved finished summaries only; Cancel removes unused file)
        composable(
            route = Routes.SHARE_PATTERN,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
        ) { backStackEntry ->
            val shareId = backStackEntry.arguments?.getString("id").orEmpty()
            val shareState by viewModel.sharePreviewState.collectAsStateWithLifecycle()

            LaunchedEffect(shareId) {
                viewModel.loadSharePreview(shareId)
            }

            DisposableEffect(shareId) {
                onDispose {
                    viewModel.closeSharePreview(shareId)
                }
            }

            val closeShare: () -> Unit = {
                viewModel.closeSharePreview(shareId)
                navController.popBackStack()
            }

            BackHandler(onBack = closeShare)

            SharePreviewScreen(
                state = shareState,
                onRetry = { viewModel.loadSharePreview(shareId) },
                onBuildShareIntent = viewModel::buildShareIntent,
                onShareLaunched = viewModel::markShareLaunched,
                onCancel = closeShare,
            )
        }

        // S05 Gym setup (resets effort to Unsure / Tempo only every time)
        composable(Routes.GYM_SETUP) {
            val gymConfig by viewModel.gymConfigDraft.collectAsStateWithLifecycle()
            val timerChannel by viewModel.timerCueChannel.collectAsStateWithLifecycle()

            LaunchedEffect(Unit) {
                viewModel.refreshOutputReadiness()
            }

            DisposableEffect(Unit) {
                onDispose { viewModel.stopPreview() }
            }

            val closeGymSetup: () -> Unit = {
                viewModel.resetGymSetup()
                navController.popBackStack(Routes.HOME, inclusive = false)
            }

            BackHandler(onBack = closeGymSetup)

            GymSetupScreen(
                config = gymConfig,
                cueChannel = timerChannel,
                outputReadiness = uiState.outputReadiness,
                isStartDisabled = uiState.session.isStartDisabled,
                attentionReason = uiState.activeAttention,
                onSelectExercise = viewModel::updateGymExercise,
                onChangeLower = viewModel::updateGymLowerSeconds,
                onChangeLift = viewModel::updateGymLiftSeconds,
                onChangeIntervals = viewModel::updateGymIntervals,
                onSelectEffort = viewModel::updateGymEffort,
                onToggleBreathingOptIn = viewModel::updateGymBreathingOptIn,
                onSelectChannel = viewModel::updateTimerCueChannel,
                onTogglePreview = viewModel::toggleGymPreview,
                onStart = viewModel::startGym,
                onBack = closeGymSetup,
                onDismissAttention = viewModel::dismissAttention,
            )
        }

        // S05 Active Gym Timer
        composable(
            route = Routes.GYM_PATTERN,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
        ) { backStackEntry ->
            val routeId = backStackEntry.arguments?.getString("id")
            val ownerId = uiState.session.sessionId?.value
            val ownerMatches = routeId != null && ownerId == routeId

            LaunchedEffect(routeId, ownerId, uiState.session.phase) {
                if (!ownerMatches && uiState.session.phase == LifecyclePhase.IDLE) {
                    viewModel.reportMissingOwner()
                    navController.navigate(Routes.HOME) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }

            BackHandler(enabled = ownerMatches) {
                viewModel.pause(PauseReason.BACK_PRESSED)
            }

            if (ownerMatches) {
                GymTimerScreen(
                    state = uiState.session,
                    onSwitchToTempoOnly = viewModel::switchGymToTempoOnly,
                    onPause = viewModel::pause,
                    onFinish = viewModel::finish,
                    onRetrySave = viewModel::retrySave,
                    onConfirmDiscard = viewModel::confirmDiscard,
                    reducedMotion = effectiveReducedMotion,
                )
            }
        }

        // S06 Recovery setup (returns to origin: Home or Summary)
        composable(
            route = Routes.RECOVERY_SETUP_PATTERN,
            arguments = listOf(
                navArgument("origin") {
                    type = NavType.StringType
                    defaultValue = "home"
                },
            ),
        ) {
            val timerChannel by viewModel.timerCueChannel.collectAsStateWithLifecycle()

            LaunchedEffect(Unit) {
                viewModel.refreshOutputReadiness()
            }

            DisposableEffect(Unit) {
                onDispose { viewModel.stopPreview() }
            }

            val closeRecoverySetup: () -> Unit = {
                viewModel.stopPreview()
                navController.popBackStack()
            }

            BackHandler(onBack = closeRecoverySetup)

            RecoverySetupScreen(
                cueChannel = timerChannel,
                outputReadiness = uiState.outputReadiness,
                isStartDisabled = uiState.session.isStartDisabled,
                attentionReason = uiState.activeAttention,
                onSelectChannel = viewModel::updateTimerCueChannel,
                onTogglePreview = viewModel::toggleRecoveryPreview,
                onStart = viewModel::startRecovery,
                onBack = closeRecoverySetup,
                onDismissAttention = viewModel::dismissAttention,
            )
        }

        // S06 Active Recovery Timer
        composable(
            route = Routes.RECOVERY_PATTERN,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
        ) { backStackEntry ->
            val routeId = backStackEntry.arguments?.getString("id")
            val ownerId = uiState.session.sessionId?.value
            val ownerMatches = routeId != null && ownerId == routeId

            LaunchedEffect(routeId, ownerId, uiState.session.phase) {
                if (!ownerMatches && uiState.session.phase == LifecyclePhase.IDLE) {
                    viewModel.reportMissingOwner()
                    navController.navigate(Routes.HOME) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }

            BackHandler(enabled = ownerMatches) {
                viewModel.pause(PauseReason.BACK_PRESSED)
            }

            if (ownerMatches) {
                RecoveryTimerScreen(
                    state = uiState.session,
                    onPause = viewModel::pause,
                    onFinish = viewModel::finish,
                    onRetrySave = viewModel::retrySave,
                    onConfirmDiscard = viewModel::confirmDiscard,
                    reducedMotion = effectiveReducedMotion,
                )
            }
        }

        // S13 Isolated Stage Demo (always discards on exit, zero persistent trace)
        composable(Routes.DEMO) {
            val demoState by viewModel.demoState.collectAsStateWithLifecycle()

            DisposableEffect(Unit) {
                onDispose {
                    viewModel.exitDemo()
                }
            }

            val exitToHome: () -> Unit = {
                viewModel.exitDemo()
                navController.navigate(Routes.HOME) {
                    popUpTo(Routes.HOME) { inclusive = true }
                    launchSingleTop = true
                }
            }

            BackHandler(onBack = exitToHome)

            DemoScreen(
                state = demoState,
                onPlay = viewModel::playDemo,
                onPause = viewModel::pauseDemo,
                onRestart = viewModel::restartDemo,
                onExit = exitToHome,
                reducedMotion = uiState.preferences.reducedMotion,
            )
        }

        // Phase 2 Debug-only Sensor Diagnostics
        if (BuildFlags.IS_DEBUG_BUILD) {
            composable(Routes.DEBUG_SENSOR_DIAGNOSTICS) {
                val diagSnapshot by viewModel.sensorDiagnostics.collectAsStateWithLifecycle()

                DisposableEffect(Unit) {
                    onDispose {
                        viewModel.stopSensorDiagnostics()
                    }
                }

                val closeDiagnostics: () -> Unit = {
                    viewModel.stopSensorDiagnostics()
                    navController.popBackStack(Routes.HOME, inclusive = false)
                }

                BackHandler(onBack = closeDiagnostics)

                SensorDiagnosticsScreen(
                    snapshot = diagSnapshot,
                    onStartSensor = viewModel::startSensorDiagnostics,
                    onStopSensor = viewModel::stopSensorDiagnostics,
                    onReset = viewModel::resetSensorDiagnostics,
                    onBack = closeDiagnostics,
                )
            }
        }
    }
}
