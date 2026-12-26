package lk.fade.tempobreath.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import lk.fade.tempobreath.engine.model.PauseReason
import lk.fade.tempobreath.engine.session.LifecyclePhase
import lk.fade.tempobreath.engine.session.NavigationCommand
import lk.fade.tempobreath.ui.SessionViewModel
import lk.fade.tempobreath.ui.screens.HomeScreen
import lk.fade.tempobreath.ui.screens.PausedScreen
import lk.fade.tempobreath.ui.screens.RunSetupScreen
import lk.fade.tempobreath.ui.screens.RunWorkoutScreen
import lk.fade.tempobreath.ui.screens.SummaryScreen
import lk.fade.tempobreath.ui.screens.WelcomeScreen

/** Route contracts matching app-flow.md (S01-S04, S07, S08). */
object Routes {
    const val WELCOME = "welcome"
    const val HOME = "home"
    const val SETUP_RUN = "setup/run"
    const val RUN_PATTERN = "run/{id}"
    const val PAUSED_PATTERN = "paused/{id}"
    const val SUMMARY_PATTERN = "summary/{id}"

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
            )
        }

        // S03 Run/Walk Setup
        composable(Routes.SETUP_RUN) {
            BackHandler {
                viewModel.resetDraftOnBack()
                navController.popBackStack(Routes.HOME, inclusive = false)
            }
            RunSetupScreen(
                draft = uiState.draft,
                isStartDisabled = uiState.session.isStartDisabled,
                attentionReason = uiState.activeAttention,
                onSelectRatio = viewModel::updateRatio,
                onSelectChannel = viewModel::updateCueChannel,
                onToggleGhostCue = viewModel::updateGhostCue,
                onStart = viewModel::startRunWalk,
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
                        popUpTo(Routes.HOME) { inclusive = true }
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

            LaunchedEffect(routeId, ownerId, uiState.session.phase) {
                if (!ownerMatches && uiState.session.phase == LifecyclePhase.IDLE) {
                    viewModel.reportMissingOwner()
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.HOME) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }

            // Back on S07 remains paused per app-flow.md.
            BackHandler(enabled = ownerMatches) {
                // Intentionally keep user on S07 Paused until Resume, Finish, or confirmed Discard.
            }

            if (ownerMatches) {
                PausedScreen(
                    state = uiState.session,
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
    }
}
