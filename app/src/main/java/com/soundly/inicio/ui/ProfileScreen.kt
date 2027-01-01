package com.soundly.inicio.ui

import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.layout
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.inicio.viewmodel.EditableProfileTarget
import com.soundly.inicio.viewmodel.ProfilePreviewCardData
import com.soundly.inicio.viewmodel.ProfilePreviewKind
import com.soundly.inicio.viewmodel.ProfileUiState
import com.soundly.inicio.viewmodel.ProfileViewModel
import com.soundly.ui.screens.settings.SettingsLayout
import com.soundly.ui.theme.LocalIsDarkTheme
import com.soundly.ui.theme.SoundlyTheme
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.navigation.MochiTitleBarDefaults
import ui.feice.mochi.utils.rememberMochiHaptics

@Composable
fun ProfileScreen(
    onProfileCreated: () -> Unit,
    onBack: (() -> Unit)? = null,
    profileTarget: EditableProfileTarget = EditableProfileTarget.OFFLINE,
    isEditMode: Boolean = false,
    viewModel: ProfileViewModel = hiltViewModel()
) {
    LaunchedEffect(profileTarget, isEditMode) {
        if (isEditMode) {
            viewModel.prepareForTarget(profileTarget, isEditMode = true)
        }
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val handleBackClick: () -> Unit = {
        when {
            uiState.step == 1 && onBack != null -> {
                viewModel.resetEditSession()
                onBack()
            }
            else -> viewModel.onBackClick()
        }
    }

    ProfileScreenContent(
        uiState = uiState,
        onBackClick = handleBackClick,
        onBottomSheetDismiss = { viewModel.onBottomSheetDismiss() },
        onExitConfirm = {
            viewModel.resetEditSession()
            if (onBack != null) onBack()
            else viewModel.onExitConfirm()
        },
        onImageSelected = { viewModel.onImageSelected(it) },
        onUsernameChanged = { viewModel.onUsernameChanged(it) },
        onContinueClick = { viewModel.onContinueClick() },
        onEditClick = { viewModel.onEditClick() },
        onEditImage = { viewModel.onEditImage() },
        onProfileCreationConfirmed = { viewModel.onProfileCreationConfirmed(onProfileCreated) }
    )
}

@Composable
fun ProfileScreenContent(
    uiState: ProfileUiState,
    onBackClick: () -> Unit,
    onBottomSheetDismiss: () -> Unit,
    onExitConfirm: () -> Unit,
    onImageSelected: (Uri?) -> Unit,
    onUsernameChanged: (String) -> Unit,
    onContinueClick: () -> Unit,
    onEditClick: () -> Unit,
    onEditImage: () -> Unit,
    onProfileCreationConfirmed: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = rememberMochiHaptics()
    val flowStep = LocalInicioFlowStep.current
    val inOnboarding = flowStep != null

    val draftKind = remember(uiState.target) {
        when (uiState.target) {
            EditableProfileTarget.OFFLINE -> ProfilePreviewKind.OFFLINE
            EditableProfileTarget.GUEST -> ProfilePreviewKind.GUEST
        }
    }
    val draftPalette = rememberProfileShaderPalette(
        avatarModel = uiState.imageUri,
        kind = draftKind,
        isDark = isDark,
    )
    val draftCard = remember(uiState.imageUri, uiState.username, draftKind) {
        ProfilePreviewCardData(
            id = "draft_${draftKind.name}",
            kind = draftKind,
            displayName = uiState.username.trim(),
            subtitle = null,
            avatarModel = uiState.imageUri,
            isActive = false,
            isCurrentDraft = true,
        )
    }

    // Keep top banner transparent when no photo is picked (identical to original Steps 1 & 2).
    val bannerC1State = animateColorAsState(
        targetValue = if (uiState.imageUri != null && draftPalette.hasExtractedPhoto) draftPalette.bannerC1 else Color.Transparent,
        animationSpec = tween(1000),
        label = "bannerColor1",
    )
    val bannerC2State = animateColorAsState(
        targetValue = if (uiState.imageUri != null && draftPalette.hasExtractedPhoto) draftPalette.bannerC2 else Color.Transparent,
        animationSpec = tween(1000),
        label = "bannerColor2",
    )
    val bannerC3State = animateColorAsState(
        targetValue = if (uiState.imageUri != null && draftPalette.hasExtractedPhoto) draftPalette.bannerC3 else Color.Transparent,
        animationSpec = tween(1000),
        label = "bannerColor3",
    )

    val cardC1State = animateColorAsState(
        targetValue = draftPalette.cardC1,
        animationSpec = tween(700),
        label = "cardColor1",
    )
    val cardC2State = animateColorAsState(
        targetValue = draftPalette.cardC2,
        animationSpec = tween(700),
        label = "cardColor2",
    )
    val cardC3State = animateColorAsState(
        targetValue = draftPalette.cardC3,
        animationSpec = tween(700),
        label = "cardColor3",
    )

    var frontCardPalette by remember { mutableStateOf(draftPalette) }
    LaunchedEffect(draftPalette, uiState.step) {
        if (uiState.step != 3) {
            frontCardPalette = draftPalette
        }
    }
    val haloC1State = animateColorAsState(
        targetValue = if (uiState.step == 3) frontCardPalette.cardC1 else draftPalette.cardC1,
        animationSpec = tween(650),
        label = "haloColor1",
    )
    val haloC2State = animateColorAsState(
        targetValue = if (uiState.step == 3) frontCardPalette.cardC2 else draftPalette.cardC2,
        animationSpec = tween(650),
        label = "haloColor2",
    )

    val timeState = rememberProfileFluidTime()
    val morphProgress = remember { Animatable(if (uiState.step == 3) 1f else 0f) }
    val shimmerProgress = remember { Animatable(0f) }
    var morphHandoffComplete by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.step) {
        if (uiState.step == 3) {
            morphHandoffComplete = false
            launch {
                morphProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = PROFILE_CARD_MORPH_MS,
                        easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f),
                    ),
                )
            }
            launch {
                shimmerProgress.snapTo(0f)
                delay(560L)
                shimmerProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 740, easing = FastOutSlowInEasing),
                )
                shimmerProgress.snapTo(0f)
            }
        } else {
            morphHandoffComplete = false
            shimmerProgress.snapTo(0f)
            morphProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = PROFILE_CARD_EXIT_MORPH_MS,
                    easing = CubicBezierEasing(0.32f, 0f, 0.2f, 1f),
                ),
            )
        }
    }

    var backdropRootOffset by remember { mutableStateOf(Offset.Zero) }
    var cardSlotRootRect by remember { mutableStateOf(Rect.Zero) }
    val targetCardRect = remember(backdropRootOffset, cardSlotRootRect) {
        if (cardSlotRootRect != Rect.Zero) cardSlotRootRect.translate(-backdropRootOffset) else Rect.Zero
    }
    val cardCornerRadiusPx = with(density) { ProfileCardCornerRadius.toPx() }

    BackHandler { onBackClick() }

    val imageScaleState = animateFloatAsState(
        targetValue = when (uiState.step) {
            1 -> 1f
            2 -> 0.88f
            else -> 0.82f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "imageScale"
    )

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> onImageSelected(uri) }
    )

    val showMorphBackdrop = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU || uiState.step == 3 || uiState.imageUri != null

    Box(modifier = Modifier.fillMaxSize()) {
        MochiDialog(
            visible = uiState.showBottomSheet,
            onDismissRequest = { onBottomSheetDismiss() },
            title = stringResource(R.string.profile_exit_dialog_title),
            message = stringResource(R.string.profile_exit_dialog_text),
            actions = persistentListOf(
                MochiDialogAction(
                    label = stringResource(R.string.exit_dialog_confirm),
                    role = MochiDialogActionRole.Destructive,
                    onClick = { onExitConfirm() },
                ),
                MochiDialogAction(
                    label = stringResource(R.string.exit_dialog_cancel),
                    role = MochiDialogActionRole.Cancel,
                    onClick = { onBottomSheetDismiss() },
                ),
            ),
        )

        SettingsLayout(
            title = if (inOnboarding) "" else stringResource(R.string.profile_screen_title),
            onBack = { onBackClick() },
            scrollable = uiState.step != 3,
            containerColor = MaterialTheme.colorScheme.background,
            backdropContent = if (showMorphBackdrop) {
                {
                    ProfileMorphBackdrop(
                        timeState = timeState,
                        morphProgress = morphProgress.asState(),
                        shimmerProgress = shimmerProgress.asState(),
                        targetCardRect = targetCardRect,
                        cardCornerRadiusPx = cardCornerRadiusPx,
                        showFullMorph = !(uiState.step == 3 && morphHandoffComplete),
                        bannerC1 = bannerC1State,
                        bannerC2 = bannerC2State,
                        bannerC3 = bannerC3State,
                        cardC1 = cardC1State,
                        cardC2 = cardC2State,
                        cardC3 = cardC3State,
                        haloC1 = haloC1State,
                        haloC2 = haloC2State,
                        onRootPositioned = { backdropRootOffset = it },
                    )
                }
            } else {
                null
            },
        ) {
            if (uiState.step == 3) {
                Spacer(modifier = Modifier.statusBarsPadding())
                Spacer(modifier = Modifier.height(MochiTitleBarDefaults.Height + 12.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (inOnboarding) 24.dp else 12.dp),
                horizontalAlignment = if (inOnboarding) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                if (inOnboarding) {
                    Text(
                        text = stringResource(R.string.profile_screen_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .inicioStaggeredEnter(0)
                            .padding(horizontal = 24.dp),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                AnimatedContent(
                    targetState = uiState.step,
                    transitionSpec = {
                        val forward = targetState > initialState
                        val enterTransition = slideInHorizontally(
                            animationSpec = tween(360, easing = InicioMotion.PageEase),
                            initialOffsetX = { if (forward) it / 3 else -it / 3 },
                        ) + fadeIn(animationSpec = tween(280))

                        val exitTransition = slideOutHorizontally(
                            animationSpec = tween(280, easing = InicioMotion.PageEase),
                            targetOffsetX = { if (forward) -it / 4 else it / 4 },
                        ) + fadeOut(animationSpec = tween(200))

                        enterTransition togetherWith exitTransition
                    },
                    label = "stepTransition"
                ) { currentStep ->
                    val subtitle = when (currentStep) {
                        1 -> stringResource(R.string.profile_screen_subtitle)
                        2 -> stringResource(R.string.profile_add_username)
                        else -> stringResource(R.string.profile_completed_subtitle)
                    }
                    Text(
                        text = subtitle,
                        style = if (inOnboarding) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = if (inOnboarding) TextAlign.Center else TextAlign.Start,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = if (inOnboarding) 28.dp else 8.dp)
                            .alpha(0.86f)
                    )
                }
            }

            if (uiState.step == 3) {
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .navigationBarsPadding()
                        .padding(bottom = 112.dp)
                        .ignoreHorizontalPadding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ProfilePreviewDeck(
                        draftCard = draftCard,
                        draftPalette = draftPalette,
                        otherProfiles = uiState.otherProfiles,
                        timeState = timeState,
                        isActiveStep = true,
                        morphProgress = morphProgress.asState(),
                        shimmerProgress = shimmerProgress.asState(),
                        onCardSlotMeasured = { cardSlotRootRect = it },
                        onFrontPaletteChanged = { frontCardPalette = it },
                        onMorphHandoffChanged = { morphHandoffComplete = it },
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(32.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .inicioStaggeredEnter(1),
                    contentAlignment = Alignment.Center
                ) {
                    val containerShape = when (uiState.step) {
                        1 -> CircleShape
                        else -> RoundedCornerShape(40.dp)
                    }
                    val imageShape = if (uiState.step == 2) RoundedCornerShape(40.dp) else CircleShape

                    if (uiState.imageUri == null || (uiState.step == 1 && uiState.isEditingImage)) {
                        val placeholderIcon = when {
                            uiState.step == 1 -> Icons.Filled.CameraAlt
                            uiState.target == EditableProfileTarget.GUEST -> Icons.Rounded.AutoAwesome
                            else -> Icons.Rounded.Person
                        }
                        Box(
                            modifier = Modifier
                                .size(252.dp)
                                .graphicsLayer {
                                    val s = imageScaleState.value
                                    scaleX = s
                                    scaleY = s
                                }
                                .mochiPressDeform(scale = 0.95f)
                                .clip(containerShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .clickable(enabled = uiState.step == 1) {
                                    haptics.tick()
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = placeholderIcon,
                                contentDescription = null,
                                modifier = Modifier.size(58.dp),
                                tint = if (uiState.step == 1) LocalContentColor.current else MaterialTheme.colorScheme.primary
                            )
                        }
                    } else {
                        val avatarRequest = remember(context, uiState.imageUri) {
                            ImageRequest.Builder(context)
                                .data(uiState.imageUri)
                                .size(640)
                                .allowHardware(true)
                                .crossfade(true)
                                .build()
                        }
                        Box(
                            modifier = Modifier
                                .size(252.dp)
                                .graphicsLayer {
                                    val s = imageScaleState.value
                                    scaleX = s
                                    scaleY = s
                                }
                                .mochiPressDeform(scale = 0.96f)
                                .clip(containerShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerLow),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = avatarRequest,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(252.dp)
                                    .clip(imageShape),
                                contentScale = ContentScale.Crop
                            )
                        }

                        if (uiState.step == 1) {
                            Box(
                                modifier = Modifier
                                    .size(252.dp)
                                    .clip(containerShape)
                                    .clickable {
                                        haptics.tick()
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                AnimatedVisibility(
                    visible = uiState.step == 2 && !uiState.isUsernameConfirmed,
                    enter = fadeIn(tween(260)) + expandVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)),
                    exit = fadeOut(tween(180)) + shrinkVertically(tween(200)),
                ) {
                    MochiTextField(
                        value = uiState.username,
                        onValueChange = { onUsernameChanged(it) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        placeholder = stringResource(R.string.profile_screen_username_label),
                        singleLine = true,
                    )
                }

                Spacer(modifier = Modifier.height(140.dp))
            }
        }

        val showFab = when (uiState.step) {
            1 -> uiState.imageUri != null || uiState.isEditMode
            2 -> uiState.username.isNotBlank() && !uiState.isUsernameConfirmed
            3 -> true
            else -> false
        }

        AnimatedVisibility(
            visible = showFab,
            enter = fadeIn(tween(220)) + scaleIn(
                initialScale = 0.82f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
            ),
            exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.84f, animationSpec = tween(160)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .imePadding()
                .padding(end = 24.dp, bottom = 28.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                AnimatedVisibility(
                    visible = uiState.step == 3,
                    enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.82f),
                    exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.84f),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InicioContinueButton(
                            onClick = { onEditClick() },
                            icon = Icons.Default.Edit,
                            size = 60.dp,
                            iconSize = 24.dp,
                            applyNavBarPadding = false,
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                    }
                }

                InicioContinueButton(
                    onClick = {
                        if (uiState.step < 3) onContinueClick()
                        else onProfileCreationConfirmed()
                    },
                    icon = if (uiState.step == 3) Icons.Default.Check else Icons.AutoMirrored.Rounded.ArrowForward,
                    emphasized = uiState.step == 3,
                    applyNavBarPadding = false,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun ProfileScreenPreview() {
    SoundlyTheme {
        ProfileScreenContent(
            uiState = ProfileUiState(
                step = 1,
                username = "Usuario de Prueba"
            ),
            onBackClick = {},
            onBottomSheetDismiss = {},
            onExitConfirm = {},
            onImageSelected = {},
            onUsernameChanged = {},
            onContinueClick = {},
            onEditClick = {},
            onEditImage = {},
            onProfileCreationConfirmed = {}
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
fun ProfileScreenStep3Preview() {
    SoundlyTheme(darkTheme = true) {
        ProfileScreenContent(
            uiState = ProfileUiState(
                step = 3,
                username = "Jnys",
                otherProfiles = listOf(
                    ProfilePreviewCardData(
                        id = "preview_yt",
                        kind = ProfilePreviewKind.YOUTUBE,
                        displayName = "Jonathan",
                        subtitle = "jonathan@example.com",
                        isActive = true,
                    ),
                    ProfilePreviewCardData(
                        id = "preview_guest",
                        kind = ProfilePreviewKind.GUEST,
                        displayName = "Invitado",
                    ),
                ),
            ),
            onBackClick = {},
            onBottomSheetDismiss = {},
            onExitConfirm = {},
            onImageSelected = {},
            onUsernameChanged = {},
            onContinueClick = {},
            onEditClick = {},
            onEditImage = {},
            onProfileCreationConfirmed = {}
        )
    }
}

/** Recupera el margen lateral de la página, para que el carrusel llegue a los bordes de la pantalla. */
private fun Modifier.ignoreHorizontalPadding(padding: Dp): Modifier = layout { measurable, constraints ->
    val extra = padding.roundToPx()
    val placeable = measurable.measure(constraints.offset(horizontal = extra * 2))
    layout(placeable.width - extra * 2, placeable.height) { placeable.place(-extra, 0) }
}
