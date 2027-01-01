package com.soundly.inicio.ui

import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.soundly.data.repository.MusicRepository
import com.soundly.home.ui.HomeScreen
import com.soundly.inicio.data.MediaScannerPreferences
import com.soundly.inicio.data.OnboardingPreferences
import com.soundly.inicio.data.ProfilePreferences
import com.soundly.inicio.viewmodel.LauncherViewModel
import com.soundly.ui.screens.settings.pages.InterfaceViewModel
import kotlinx.coroutines.launch
import ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll

sealed class InicioRoute(val route: String) {
    object Launcher : InicioRoute("inicio_launcher")
    object Onboarding : InicioRoute("inicio_onboarding")
    object LanguageSelection : InicioRoute("inicio_language")
    object NewFeatures : InicioRoute("inicio_new_features")
    object FontSelection : InicioRoute("inicio_font")
    object Profile : InicioRoute("inicio_profile")
    object AppModeSelection : InicioRoute("inicio_app_mode")
    object Permissions : InicioRoute("inicio_permissions/{requireStorage}") {
        const val ARG_REQUIRE_STORAGE = "requireStorage"
        fun createRoute(requireStorage: Boolean): String = "inicio_permissions/$requireStorage"
    }
    object MediaScanner : InicioRoute("inicio_media_scanner")
    object Home : InicioRoute("home")
}

private const val TOTAL_INICIO_STEPS = 7

private fun mochiPushEnter(): EnterTransition =
    slideInHorizontally(
        animationSpec = tween(InicioMotion.PagePushDurationMs, easing = InicioMotion.PageEase),
        initialOffsetX = { it },
    ) + fadeIn(tween(240, easing = InicioMotion.PageEase))

private fun mochiPushExit(): ExitTransition =
    slideOutHorizontally(
        animationSpec = tween(InicioMotion.PagePushDurationMs, easing = InicioMotion.PageEase),
        targetOffsetX = { -(it * 0.28f).toInt() },
    ) + scaleOut(
        targetScale = 0.96f,
        animationSpec = tween(InicioMotion.PagePushDurationMs, easing = InicioMotion.PageEase),
    ) + fadeOut(tween(320, easing = InicioMotion.PageEase))

private fun mochiPopEnter(): EnterTransition =
    slideInHorizontally(
        animationSpec = tween(InicioMotion.PagePopDurationMs, easing = InicioMotion.PageEase),
        initialOffsetX = { -(it * 0.28f).toInt() },
    ) + scaleIn(
        initialScale = 0.96f,
        animationSpec = tween(InicioMotion.PagePopDurationMs, easing = InicioMotion.PageEase),
    ) + fadeIn(tween(260, easing = InicioMotion.PageEase))

private fun mochiPopExit(): ExitTransition =
    slideOutHorizontally(
        animationSpec = tween(InicioMotion.PagePopDurationMs, easing = InicioMotion.PageEase),
        targetOffsetX = { it },
    ) + fadeOut(tween(220, easing = InicioMotion.PageEase))

private fun liquidRevealEnter(): EnterTransition =
    fadeIn(tween(InicioMotion.LiquidRevealDurationMs, easing = InicioMotion.PageEase)) +
        scaleIn(
            initialScale = 0.96f,
            animationSpec = tween(InicioMotion.LiquidRevealDurationMs, easing = InicioMotion.PageEase),
        ) +
        slideInVertically(
            animationSpec = tween(InicioMotion.LiquidRevealDurationMs, easing = InicioMotion.PageEase),
            initialOffsetY = { it / 24 },
        )

private fun setupFinishExitToHome(): ExitTransition =
    scaleOut(
        targetScale = 1.04f,
        animationSpec = tween(380, easing = InicioMotion.PageEase),
    ) + fadeOut(tween(300, easing = InicioMotion.PageEase))

private fun homeBloomEnter(): EnterTransition =
    scaleIn(
        initialScale = 0.94f,
        animationSpec = tween(InicioMotion.HomeBloomDurationMs, easing = InicioMotion.PageEase),
    ) + fadeIn(tween(380, easing = InicioMotion.PageEase))

private fun resolveFlowStep(
    route: String?,
    hasPreviousEntry: Boolean,
    requireStorage: Boolean = true,
): InicioFlowStep? = when (route) {
    InicioRoute.LanguageSelection.route -> InicioFlowStep(0, TOTAL_INICIO_STEPS, canGoBack = hasPreviousEntry)
    InicioRoute.NewFeatures.route -> if (hasPreviousEntry) {
        InicioFlowStep(1, TOTAL_INICIO_STEPS, canGoBack = true)
    } else {
        // Standalone "What's New" shown to already-configured users on upgrade: no onboarding progress bar
        InicioFlowStep(0, 1, canGoBack = false)
    }
    InicioRoute.FontSelection.route -> InicioFlowStep(2, TOTAL_INICIO_STEPS, canGoBack = hasPreviousEntry)
    InicioRoute.Profile.route -> InicioFlowStep(3, TOTAL_INICIO_STEPS, canGoBack = hasPreviousEntry)
    InicioRoute.AppModeSelection.route -> InicioFlowStep(4, TOTAL_INICIO_STEPS, canGoBack = hasPreviousEntry)
    InicioRoute.Permissions.route -> InicioFlowStep(
        stepIndex = if (requireStorage) 5 else 6,
        totalSteps = TOTAL_INICIO_STEPS,
        canGoBack = hasPreviousEntry,
    )
    InicioRoute.MediaScanner.route -> InicioFlowStep(6, TOTAL_INICIO_STEPS, canGoBack = hasPreviousEntry)
    else -> null
}

@Composable
fun AppNavHost(navController: NavHostController, repository: MusicRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentEntry by navController.currentBackStackEntryAsState()
    var initialDestinationResolved by remember { mutableStateOf(false) }

    ReportDrawnWhen {
        val currentRoute = currentEntry?.destination?.route
        initialDestinationResolved && currentRoute != null && currentRoute != InicioRoute.Launcher.route
    }

    ProvideMochiOverscroll {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            NavHost(
                navController = navController,
                startDestination = InicioRoute.Launcher.route,
                modifier = Modifier.fillMaxSize(),
                enterTransition = {
                    if (initialState.destination.route == InicioRoute.Launcher.route) {
                        fadeIn(tween(240, easing = InicioMotion.PageEase))
                    } else {
                        mochiPushEnter()
                    }
                },
                exitTransition = {
                    if (targetState.destination.route == InicioRoute.Home.route) {
                        setupFinishExitToHome()
                    } else {
                        mochiPushExit()
                    }
                },
                popEnterTransition = { mochiPopEnter() },
                popExitTransition = { mochiPopExit() },
            ) {
                composable(
                    route = InicioRoute.Launcher.route,
                    enterTransition = { EnterTransition.None },
                    exitTransition = { fadeOut(tween(180)) },
                ) {
                    LauncherScreen(
                        navController = navController,
                        onDestinationResolved = { initialDestinationResolved = true },
                    )
                }

                composable(
                    route = InicioRoute.Onboarding.route,
                    enterTransition = { fadeIn(tween(300, easing = InicioMotion.PageEase)) },
                    exitTransition = { fadeOut(tween(360, easing = FastOutSlowInEasing)) },
                ) {
                    OnboardingScreen(
                        onFinished = {
                            navController.navigate(InicioRoute.LanguageSelection.route) {
                                popUpTo(InicioRoute.Onboarding.route) { inclusive = true }
                            }
                        },
                        upNext = { LanguageSelectionScreen(onLanguageSelected = {}) },
                    )
                }

                composable(
                    route = InicioRoute.LanguageSelection.route,
                    enterTransition = {
                        when (initialState.destination.route) {
                            InicioRoute.Onboarding.route -> liquidRevealEnter()
                            InicioRoute.Launcher.route -> fadeIn(tween(260, easing = InicioMotion.PageEase))
                            else -> mochiPushEnter()
                        }
                    },
                ) {
                    val step = remember(navController.previousBackStackEntry) {
                        resolveFlowStep(
                            InicioRoute.LanguageSelection.route,
                            hasPreviousEntry = navController.previousBackStackEntry != null,
                        )
                    }
                    CompositionLocalProvider(LocalInicioFlowStep provides step) {
                        LanguageSelectionScreen(
                            onBack = if (navController.previousBackStackEntry != null) {
                                { navController.popBackStack() }
                            } else {
                                null
                            },
                            onLanguageSelected = {
                                scope.launch {
                                    OnboardingPreferences.setLanguageStepSeen(context)
                                    navController.navigate(InicioRoute.NewFeatures.route)
                                }
                            },
                        )
                    }
                }

                composable(InicioRoute.NewFeatures.route) {
                    val launcherVm: LauncherViewModel = hiltViewModel()
                    val step = remember(navController.previousBackStackEntry) {
                        resolveFlowStep(
                            InicioRoute.NewFeatures.route,
                            hasPreviousEntry = navController.previousBackStackEntry != null,
                        )
                    }
                    CompositionLocalProvider(LocalInicioFlowStep provides step) {
                        NewFeaturesScreen(
                            onBack = { navController.popBackStack() },
                            onStartClick = {
                                scope.launch {
                                    OnboardingPreferences.setNewFeaturesSeen(context)
                                    val alreadySetup = ProfilePreferences.isProfileCreated(context) &&
                                        (launcherVm.isAppModeConfigured() || MediaScannerPreferences.isScanConfirmed(context))
                                    if (alreadySetup) {
                                        navController.navigate(InicioRoute.Home.route) {
                                            popUpTo(0) { inclusive = true }
                                        }
                                    } else {
                                        navController.navigate(InicioRoute.FontSelection.route)
                                    }
                                }
                            },
                        )
                    }
                }

                composable(InicioRoute.FontSelection.route) {
                    val interfaceViewModel: InterfaceViewModel = hiltViewModel()
                    val fontMode by interfaceViewModel.fontMode.collectAsStateWithLifecycle()
                    val step = remember(navController.previousBackStackEntry) {
                        resolveFlowStep(
                            InicioRoute.FontSelection.route,
                            hasPreviousEntry = navController.previousBackStackEntry != null,
                        )
                    }
                    CompositionLocalProvider(LocalInicioFlowStep provides step) {
                        FontSelectionScreen(
                            currentFont = fontMode,
                            onFontSelected = { interfaceViewModel.setFontMode(it) },
                            onBack = { navController.popBackStack() },
                            onContinue = {
                                scope.launch {
                                    OnboardingPreferences.setFontStepSeen(context)
                                    navController.navigate(InicioRoute.Profile.route)
                                }
                            },
                            onCustomFontImported = { interfaceViewModel.notifyCustomFontImported() },
                        )
                    }
                }

                composable(InicioRoute.Profile.route) {
                    val step = remember(navController.previousBackStackEntry) {
                        resolveFlowStep(
                            InicioRoute.Profile.route,
                            hasPreviousEntry = navController.previousBackStackEntry != null,
                        )
                    }
                    CompositionLocalProvider(LocalInicioFlowStep provides step) {
                        ProfileScreen(
                            onBack = if (navController.previousBackStackEntry != null) {
                                { navController.popBackStack() }
                            } else {
                                null
                            },
                            onProfileCreated = {
                                navController.navigate(InicioRoute.AppModeSelection.route)
                            },
                        )
                    }
                }

                composable(InicioRoute.AppModeSelection.route) {
                    val step = remember(navController.previousBackStackEntry) {
                        resolveFlowStep(
                            InicioRoute.AppModeSelection.route,
                            hasPreviousEntry = navController.previousBackStackEntry != null,
                        )
                    }
                    CompositionLocalProvider(LocalInicioFlowStep provides step) {
                        AppModeSelectionScreen(
                            onNavigateBack = if (navController.previousBackStackEntry != null) {
                                { navController.popBackStack() }
                            } else {
                                null
                            },
                            onNext = { requiresLocalScan ->
                                navController.navigate(InicioRoute.Permissions.createRoute(requireStorage = requiresLocalScan))
                            },
                        )
                    }
                }

                composable(
                    route = InicioRoute.Permissions.route,
                    arguments = listOf(
                        navArgument(InicioRoute.Permissions.ARG_REQUIRE_STORAGE) {
                            type = NavType.BoolType
                            defaultValue = true
                        },
                    ),
                ) { backStackEntry ->
                    val requireStorage = backStackEntry.arguments?.getBoolean(InicioRoute.Permissions.ARG_REQUIRE_STORAGE) ?: true
                    val step = remember(navController.previousBackStackEntry, requireStorage) {
                        resolveFlowStep(
                            InicioRoute.Permissions.route,
                            hasPreviousEntry = navController.previousBackStackEntry != null,
                            requireStorage = requireStorage,
                        )
                    }
                    CompositionLocalProvider(LocalInicioFlowStep provides step) {
                        PermissionScreen(
                            onBack = if (navController.previousBackStackEntry != null) {
                                { navController.popBackStack() }
                            } else {
                                null
                            },
                            requireStorage = requireStorage,
                            onPermissionsGranted = {
                                scope.launch {
                                    OnboardingPreferences.setPermissionsStepSeen(context)
                                    if (requireStorage) {
                                        navController.navigate(InicioRoute.MediaScanner.route)
                                    } else {
                                        navController.navigate(InicioRoute.Home.route) {
                                            popUpTo(0) { inclusive = true }
                                        }
                                    }
                                }
                            },
                        )
                    }
                }

                composable(InicioRoute.MediaScanner.route) {
                    val step = remember(navController.previousBackStackEntry) {
                        resolveFlowStep(
                            InicioRoute.MediaScanner.route,
                            hasPreviousEntry = navController.previousBackStackEntry != null,
                        )
                    }
                    CompositionLocalProvider(LocalInicioFlowStep provides step) {
                        MediaScannerScreen(
                            onBack = { navController.popBackStack() },
                            onScanConfirmed = {
                                navController.navigate(InicioRoute.Home.route) {
                                    popUpTo(0) { inclusive = true }
                                }
                            },
                            repository = repository,
                        )
                    }
                }

                composable(
                    route = InicioRoute.Home.route,
                    enterTransition = {
                        if (initialState.destination.route == InicioRoute.Launcher.route) {
                            fadeIn(tween(180, easing = InicioMotion.PageEase))
                        } else {
                            homeBloomEnter()
                        }
                    },
                    exitTransition = { ExitTransition.None },
                ) {
                    HomeScreen(repository)
                }
            }

            // Isolated observer so route changes only recompose the tiny top pill, never NavHost.
            InicioFlowProgressHost(
                navController = navController,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }
}

@Composable
private fun InicioFlowProgressHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    val currentEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentEntry?.destination?.route
    val hasPrev = navController.previousBackStackEntry != null
    val requireStorage = currentEntry?.arguments?.getBoolean(InicioRoute.Permissions.ARG_REQUIRE_STORAGE) ?: true
    val activeStep = remember(currentRoute, hasPrev, requireStorage) {
        resolveFlowStep(currentRoute, hasPreviousEntry = hasPrev, requireStorage = requireStorage)
    }
    InicioFlowProgressBar(step = activeStep, modifier = modifier)
}
