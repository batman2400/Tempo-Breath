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
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import lk.fade.tempobreath.BuildFlags
import lk.fade.tempobreath.engine.model.AttentionReason
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.model.StepSourceType
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.NavigationCommand
import lk.fade.tempobreath.ui.SessionViewModel
import lk.fade.tempobreath.ui.screens.HomeScreen
import lk.fade.tempobreath.ui.screens.PausedScreen
import lk.fade.tempobreath.ui.screens.RunSetupScreen
import lk.fade.tempobreath.ui.screens.RunWorkoutScreen
import lk.fade.tempobreath.ui.screens.SensorDiagnosticsScreen
import lk.fade.tempobreath.ui.screens.SummaryScreen
import lk.fade.tempobreath.ui.screens.WelcomeScreen

/** Route contracts matching app-flow.md (S01-S04, S07, S08) plus debug-only diagnostics. */
object Routes {
    const val WELCOME = "welcome"
    const val HOME = "home"
    const val SETUP_RUN = "setup/run"
    const val RUN_PATTERN = "run/{id}"
    const val PAUSED_PATTERN = "paused/{id}"
    const val SUMMARY_PATTERN = "summary/{id}"
    const val DEBUG_SENSOR_DIAGNOSTICS = "debug/sensor-diagnostics"

    fun run(id: String): String = "run/$id"
    fun paused(id: String): String = "paused/$id"
    fun summary(id: String): String = "summary/$id"
}

@Composable
fun TempoBreathNavHost(
    viewModel: SessionViewModel,
) {
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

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
                Routes.run(activeId)
            }
            val alreadyOnSessionRoute =
                currentRoute == Routes.RUN_PATTERN || currentRoute == Routes.PAUSED_PATTERN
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
                    navController.navigate(Routes.run(command.sessionId.value)) {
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
                    navController.navigate(Routes.summary(command.sessionId.value)) {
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
                onReturnToSession = {
                    val activeId = uiState.session.sessionId?.value
                    if (activeId == null) {
                        viewModel.reportMissingOwner()
                    } else if (uiState.session.phase == LifecyclePhase.PAUSED) {
                        navController.navigate(Routes.paused(activeId)) { launchSingleTop = true }
                    } else {
                        navController.navigate(Routes.run(activeId)) { launchSingleTop = true }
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
                    // Distinct T05 path: explain hidden drawer actions, allow Continue in app.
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
                    // Distinct T05 path: hard stop for health FGS, no synthetic fallback.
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

        // S08 Summary (loaded strictly by ID from SessionStore)
        composable(
            route = Routes.SUMMARY_PATTERN,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
        ) { backStackEntry ->
            val summaryId = backStackEntry.arguments?.getString("id").orEmpty()
            LaunchedEffect(summaryId) {
                viewModel.loadSummary(summaryId)
            }

            val returnHome: () -> Unit = {
                viewModel.clearLoadedSummary()
                navController.navigate(Routes.HOME) {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
            }

            BackHandler(onBack = returnHome)

            SummaryScreen(
                summary = uiState.loadedSummary,
                loadFailed = uiState.summaryLoadFailed,
                onDone = returnHome,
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
