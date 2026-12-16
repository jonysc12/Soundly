package com.soundly.inicio.ui

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soundly.R
import com.soundly.inicio.viewmodel.PermissionViewModel
import com.soundly.ui.screens.settings.SettingsLayout
import com.soundly.ui.theme.SoundlyTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiSelectionCheck
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.utils.rememberMochiHaptics

@Composable
private fun PermissionGroupHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = modifier.padding(horizontal = 28.dp, vertical = 8.dp),
    )
}

@Composable
private fun PermissionCard(
    title: String,
    description: String,
    icon: ImageVector,
    isGranted: Boolean,
    isEnabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val haptics = rememberMochiHaptics()

    Surface(
        onClick = {
            haptics.tick()
            onClick()
        },
        enabled = isEnabled && !isGranted,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .then(if (isEnabled && !isGranted) Modifier.mochiPressDeform(scale = 0.98f) else Modifier),
        shape = InicioCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f),
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .mochiBounce(isGranted)
                    .clip(CircleShape)
                    .background(
                        if (isGranted) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.surfaceVariant,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isGranted) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isGranted) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (isGranted) {
                MochiSelectionCheck(true)
            } else {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
private fun SuccessCheckOverlay(visible: Boolean) {
    if (!visible) return

    val haptics = rememberMochiHaptics()
    val alpha = remember { Animatable(0f) }
    val scale = remember { Animatable(0.65f) }

    LaunchedEffect(Unit) {
        haptics.confirm()
        launch {
            alpha.animateTo(1f, animationSpec = tween(260, easing = InicioMotion.PageEase))
        }
        launch {
            scale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
            )
        }
        delay(560)
        alpha.animateTo(0f, animationSpec = tween(260))
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(108.dp)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    this.alpha = alpha.value
                }
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                        ),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionScreen(
    onPermissionsGranted: () -> Unit,
    onBack: (() -> Unit)? = null,
    requireStorage: Boolean = true,
    viewModel: PermissionViewModel = viewModel()
) {
    val context = LocalContext.current
    val flowStep = LocalInicioFlowStep.current
    val showBack = onBack != null && (flowStep == null || flowStep.canGoBack)

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val storagePermissionState = uiState.storagePermissionState
    val notificationPermissionState = uiState.notificationPermissionState
    val bluetoothPermissionState = uiState.bluetoothPermissionState

    var permissionToRequest by remember { mutableStateOf<String?>(null) }
    var hasPromptedMultiple by remember { mutableStateOf(false) }

    val singlePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        permissionToRequest?.let { permission ->
            viewModel.onPermissionResult(permission, isGranted)
        }
    }

    val multiplePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        hasPromptedMultiple = true
        val storageGranted = permissions.getOrDefault(storagePermissionState.permission, storagePermissionState.isGranted)
        val notificationGranted = permissions.getOrDefault(notificationPermissionState.permission, notificationPermissionState.isGranted)
        val bluetoothGranted = permissions.getOrDefault(bluetoothPermissionState.permission, bluetoothPermissionState.isGranted)
        viewModel.updateGrantedStatus(storageGranted, notificationGranted, bluetoothGranted)
    }

    var allPermissionsGranted by remember { mutableStateOf(false) }
    val listAlpha = remember { Animatable(1f) }

    val onStorageClick = {
        if (storagePermissionState.isAvailable && !storagePermissionState.isGranted) {
            permissionToRequest = storagePermissionState.permission
            singlePermissionLauncher.launch(storagePermissionState.permission)
        }
    }
    val onNotificationClick = {
        if (!notificationPermissionState.isGranted) {
            permissionToRequest = notificationPermissionState.permission
            singlePermissionLauncher.launch(notificationPermissionState.permission)
        }
    }
    val onBluetoothClick = {
        if (!bluetoothPermissionState.isGranted) {
            permissionToRequest = bluetoothPermissionState.permission
            singlePermissionLauncher.launch(bluetoothPermissionState.permission)
        }
    }
    val onGrantClick = {
        val permissionsToRequestList = mutableListOf<String>()
        if (requireStorage && !storagePermissionState.isGranted) permissionsToRequestList.add(storagePermissionState.permission)
        if (notificationPermissionState.isAvailable && !notificationPermissionState.isGranted) permissionsToRequestList.add(notificationPermissionState.permission)
        if (bluetoothPermissionState.isAvailable && !bluetoothPermissionState.isGranted) permissionsToRequestList.add(bluetoothPermissionState.permission)

        val storageSatisfied = !requireStorage || storagePermissionState.isGranted
        if (permissionsToRequestList.isNotEmpty() && (!hasPromptedMultiple || !storageSatisfied)) {
            multiplePermissionsLauncher.launch(permissionsToRequestList.toTypedArray())
        } else if (storageSatisfied) {
            onPermissionsGranted()
        } else {
            multiplePermissionsLauncher.launch(arrayOf(storagePermissionState.permission))
        }
    }

    LaunchedEffect(requireStorage) {
        val storageGranted = ContextCompat.checkSelfPermission(context, storagePermissionState.permission) == PackageManager.PERMISSION_GRANTED
        val notificationGranted = if (notificationPermissionState.isAvailable) {
            ContextCompat.checkSelfPermission(context, notificationPermissionState.permission) == PackageManager.PERMISSION_GRANTED
        } else true
        val bluetoothGranted = if (bluetoothPermissionState.isAvailable) {
            ContextCompat.checkSelfPermission(context, bluetoothPermissionState.permission) == PackageManager.PERMISSION_GRANTED
        } else true

        if ((!requireStorage || storageGranted) && notificationGranted && bluetoothGranted) {
            onPermissionsGranted()
        } else {
            viewModel.updateGrantedStatus(storageGranted, notificationGranted, bluetoothGranted)
        }
    }

    val areAllGranted by remember(requireStorage) {
        derivedStateOf {
            (!requireStorage || uiState.storagePermissionState.isGranted) &&
                (uiState.notificationPermissionState.isGranted || !uiState.notificationPermissionState.isAvailable) &&
                (uiState.bluetoothPermissionState.isGranted || !uiState.bluetoothPermissionState.isAvailable)
        }
    }

    LaunchedEffect(areAllGranted) {
        if (areAllGranted && !allPermissionsGranted) {
            allPermissionsGranted = true
            listAlpha.animateTo(0f, animationSpec = tween(durationMillis = 320, easing = InicioMotion.PageEase))
            delay(840)
            onPermissionsGranted()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SettingsLayout(
            title = "",
            onBack = { onBack?.invoke() },
            showBackButton = showBack,
        ) {
            InicioHeroHeader(
                icon = Icons.Rounded.Security,
                title = stringResource(R.string.permission_screen_title),
                subtitle = stringResource(R.string.permission_screen_explanation),
                bounceKey = areAllGranted,
            )

            Spacer(modifier = Modifier.height(20.dp))

            Column(modifier = Modifier.graphicsLayer { alpha = listAlpha.value }) {
                if (requireStorage) {
                    PermissionGroupHeader(
                        title = stringResource(R.string.permission_screen_section_scanning),
                        modifier = Modifier.inicioStaggeredEnter(0),
                    )

                    PermissionCard(
                        title = stringResource(R.string.permission_screen_storage_title),
                        description = stringResource(R.string.permission_screen_storage_description),
                        icon = storagePermissionState.iconProvider(),
                        isGranted = storagePermissionState.isGranted,
                        isEnabled = storagePermissionState.isAvailable,
                        modifier = Modifier.inicioStaggeredEnter(1),
                        onClick = onStorageClick,
                    )

                    Spacer(modifier = Modifier.height(20.dp))
                }

                if (notificationPermissionState.isAvailable || bluetoothPermissionState.isAvailable) {
                    PermissionGroupHeader(
                        title = stringResource(R.string.permission_screen_section_functions),
                        modifier = Modifier.inicioStaggeredEnter(2),
                    )

                    if (notificationPermissionState.isAvailable) {
                        PermissionCard(
                            title = stringResource(R.string.permission_screen_notifications_title),
                            description = stringResource(R.string.permission_screen_notifications_description),
                            icon = notificationPermissionState.iconProvider(),
                            isGranted = notificationPermissionState.isGranted,
                            modifier = Modifier.inicioStaggeredEnter(3),
                            onClick = onNotificationClick,
                        )
                    }

                    if (bluetoothPermissionState.isAvailable) {
                        PermissionCard(
                            title = stringResource(R.string.permission_screen_bluetooth_title),
                            description = stringResource(R.string.permission_screen_bluetooth_description),
                            icon = bluetoothPermissionState.iconProvider(),
                            isGranted = bluetoothPermissionState.isGranted,
                            modifier = Modifier.inicioStaggeredEnter(4),
                            onClick = onBluetoothClick,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = stringResource(R.string.permission_screen_note),
                style = MaterialTheme.typography.bodySmall.copy(
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                ),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .alpha(0.7f)
                    .inicioStaggeredEnter(5),
            )

            Spacer(modifier = Modifier.height(140.dp))
        }

        InicioContinueButton(
            onClick = onGrantClick,
            icon = if (areAllGranted) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.ArrowForward,
            emphasized = areAllGranted,
            contentDescription = stringResource(R.string.permission_screen_grant_permission_button),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = 28.dp),
        )

        SuccessCheckOverlay(visible = allPermissionsGranted)
    }
}

@Preview(showBackground = true)
@Composable
fun PermissionScreenPreview() {
    SoundlyTheme {
        PermissionScreen(
            onPermissionsGranted = {}
        )
    }
}
