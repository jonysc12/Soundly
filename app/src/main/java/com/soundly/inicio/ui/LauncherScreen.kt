package com.soundly.inicio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.soundly.inicio.viewmodel.LauncherViewModel
import com.soundly.ui.utils.LocaleManager

@Composable
fun LauncherScreen(
    navController: NavController,
    onDestinationResolved: () -> Unit = {},
    viewModel: LauncherViewModel = hiltViewModel()
) {
    val latestOnResolved by rememberUpdatedState(onDestinationResolved)
    LaunchedEffect(Unit) {
        val snap = viewModel.loadLaunchSnapshot()

        if (!snap.languageCode.isNullOrEmpty()) {
            LocaleManager.applyLanguage(snap.languageCode)
        }

        val flags = snap.flags
        val isExistingSetupComplete = flags.onboardingSeen &&
            snap.profileCreated &&
            (snap.appModeConfigured || snap.mediaScanConfirmed)

        val targetRoute = when {
            !flags.onboardingSeen -> InicioRoute.Onboarding.route
            !flags.languageStepSeen && !isExistingSetupComplete -> InicioRoute.LanguageSelection.route
            !flags.newFeaturesSeen -> InicioRoute.NewFeatures.route
            !flags.fontStepSeen && !isExistingSetupComplete -> InicioRoute.FontSelection.route
            !snap.profileCreated -> InicioRoute.Profile.route
            !snap.appModeConfigured && !snap.mediaScanConfirmed -> InicioRoute.AppModeSelection.route
            snap.requiresLocalScan && !snap.permissionsGranted -> InicioRoute.Permissions.createRoute(requireStorage = true)
            !snap.requiresLocalScan && !flags.permissionsStepSeen && !isExistingSetupComplete -> InicioRoute.Permissions.createRoute(requireStorage = false)
            snap.requiresLocalScan && !snap.mediaScanConfirmed -> InicioRoute.MediaScanner.route
            else -> InicioRoute.Home.route
        }

        navController.navigate(targetRoute) {
            popUpTo(InicioRoute.Launcher.route) {
                inclusive = true
            }
        }
        latestOnResolved()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    )
}
