package com.soundly.inicio.ui

import android.graphics.RuntimeShader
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
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.soundly.R
import com.soundly.inicio.viewmodel.EditableProfileTarget
import com.soundly.inicio.viewmodel.ProfileUiState
import com.soundly.inicio.viewmodel.ProfileViewModel
import com.soundly.ui.screens.settings.SettingsLayout
import com.soundly.ui.theme.LocalIsDarkTheme
import com.soundly.ui.theme.SoundlyTheme
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.utils.rememberMochiHaptics
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val FLUID_SHADER = """
    uniform float2 iResolution;
    uniform float iTime;
    layout(color) uniform half4 color1;
    layout(color) uniform half4 color2;
    layout(color) uniform half4 color3;

    float2 hash(float2 p) {
        p = float2(dot(p, float2(127.1, 311.7)), dot(p, float2(269.5, 183.3)));
        return -1.0 + 2.0 * fract(sin(p) * 43758.5453123);
    }

    float noise(float2 p) {
        float2 i = floor(p);
        float2 f = fract(p);
        float2 u = f * f * (3.0 - 2.0 * f);
        return mix(mix(dot(hash(i + float2(0.0, 0.0)), f - float2(0.0, 0.0)),
                       dot(hash(i + float2(1.0, 0.0)), f - float2(1.0, 0.0)), u.x),
                   mix(dot(hash(i + float2(0.0, 1.0)), f - float2(0.0, 1.0)),
                       dot(hash(i + float2(1.0, 1.0)), f - float2(1.0, 1.0)), u.x), u.y);
    }

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / iResolution.xy;
        float t = iTime * 0.2;

        float n = noise(uv * 1.5 + t);
        float n2 = noise(uv * 2.0 - t * 0.3);

        float mixVal = smoothstep(-0.3, 0.7, n + n2);
        half4 baseColor = mix(color1, color2, mixVal);

        float mixVal2 = smoothstep(-0.1, 0.9, noise(uv * 3.0 + t * 0.1));
        half4 finalColor = mix(baseColor, color3, mixVal2 * 0.3);

        float wave = sin(uv.x * 6.0 + t * 3.0) * 0.02;
        wave += sin(uv.x * 3.0 - t * 2.0) * 0.03;

        float heightLimit = 0.12 + wave;
        float mask = smoothstep(heightLimit + 0.08, heightLimit - 0.04, uv.y);

        return finalColor * mask;
    }
"""

class RoundedPolygonShape(
    private val sides: Int,
    private val cornerRadiusPx: Float = 40f
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        return Outline.Generic(
            path = Path().apply {
                val radius = minOf(size.width, size.height) / 2f
                val centerX = size.width / 2f
                val centerY = size.height / 2f
                val angleStep = 2 * PI / sides
                val startAngle = -PI / 2

                val vertices = mutableListOf<Pair<Float, Float>>()
                for (i in 0 until sides) {
                    val angle = startAngle + angleStep * i
                    vertices.add(
                        Pair(
                            centerX + (radius * cos(angle)).toFloat(),
                            centerY + (radius * sin(angle)).toFloat()
                        )
                    )
                }

                for (i in vertices.indices) {
                    val current = vertices[i]
                    val next = vertices[(i + 1) % vertices.size]
                    val prev = vertices[(i - 1 + vertices.size) % vertices.size]

                    val toPrev = Pair(prev.first - current.first, prev.second - current.second)
                    val toNext = Pair(next.first - current.first, next.second - current.second)

                    val toPrevLen = sqrt(toPrev.first.pow(2) + toPrev.second.pow(2))
                    val toNextLen = sqrt(toNext.first.pow(2) + toNext.second.pow(2))
                    val toPrevNorm = Pair(toPrev.first / toPrevLen, toPrev.second / toPrevLen)
                    val toNextNorm = Pair(toNext.first / toNextLen, toNext.second / toNextLen)

                    val arcStart = Pair(
                        current.first + toPrevNorm.first * cornerRadiusPx,
                        current.second + toPrevNorm.second * cornerRadiusPx
                    )
                    val arcEnd = Pair(
                        current.first + toNextNorm.first * cornerRadiusPx,
                        current.second + toNextNorm.second * cornerRadiusPx
                    )

                    if (i == 0) {
                        moveTo(arcStart.first, arcStart.second)
                    } else {
                        lineTo(arcStart.first, arcStart.second)
                    }

                    quadraticTo(current.first, current.second, arcEnd.first, arcEnd.second)
                }
                close()
            }
        )
    }
}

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
    val haptics = rememberMochiHaptics()
    val flowStep = LocalInicioFlowStep.current
    val inOnboarding = flowStep != null

    var effectColors by remember { mutableStateOf<List<Color>>(emptyList()) }

    LaunchedEffect(uiState.imageUri, isDark) {
        val uri = uiState.imageUri
        if (uri != null) {
            val loader = context.imageLoader
            val request = ImageRequest.Builder(context)
                .data(uri)
                .size(128)
                .allowHardware(false)
                .crossfade(false)
                .build()

            val result = withContext(Dispatchers.IO) { loader.execute(request) }
            if (result is SuccessResult) {
                val (paletteColors) = withContext(Dispatchers.Default) {
                    val bitmap = result.drawable.toBitmap()
                    val palette = Palette.from(bitmap).generate()

                    val dominant = palette.getDominantColor(if (isDark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
                    val vibrant = palette.getVibrantColor(dominant)
                    val lightVibrant = palette.getLightVibrantColor(vibrant)
                    val darkVibrant = palette.getDarkVibrantColor(dominant)

                    val resolved = if (isDark) {
                        listOf(
                            Color(vibrant).copy(alpha = 0.7f),
                            Color(lightVibrant).copy(alpha = 0.4f),
                            Color(darkVibrant).copy(alpha = 0.2f)
                        )
                    } else {
                        listOf(
                            Color(vibrant).copy(alpha = 0.6f),
                            Color(lightVibrant).copy(alpha = 0.4f),
                            Color(dominant).copy(alpha = 0.2f)
                        )
                    }
                    resolved to Unit
                }
                effectColors = paletteColors
            }
        } else {
            effectColors = emptyList()
        }
    }

    val animatedC1State = animateColorAsState(
        targetValue = effectColors.getOrElse(0) { Color.Transparent },
        animationSpec = tween(1000),
        label = "color1"
    )
    val animatedC2State = animateColorAsState(
        targetValue = effectColors.getOrElse(1) { Color.Transparent },
        animationSpec = tween(1000),
        label = "color2"
    )
    val animatedC3State = animateColorAsState(
        targetValue = effectColors.getOrElse(2) { Color.Transparent },
        animationSpec = tween(1000),
        label = "color3"
    )

    BackHandler { onBackClick() }

    val rotation = remember { Animatable(0f) }
    LaunchedEffect(uiState.step) {
        if (uiState.step == 3) {
            rotation.animateTo(
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 4000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                )
            )
        } else {
            rotation.snapTo(0f)
        }
    }

    val imageScaleState = animateFloatAsState(
        targetValue = when (uiState.step) {
            1 -> 1f
            2 -> 0.88f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "imageScale"
    )

    val pulseScale = remember { Animatable(1f) }
    LaunchedEffect(uiState.step) {
        if (uiState.step == 3) {
            pulseScale.animateTo(
                targetValue = 1.05f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1000, easing = { fraction ->
                        sin(fraction * PI).toFloat() * 0.05f + 1f
                    }),
                    repeatMode = RepeatMode.Reverse
                )
            )
        } else {
            pulseScale.snapTo(1f)
        }
    }

    val elevation by animateDpAsState(
        targetValue = if (uiState.step == 3) 16.dp else 4.dp,
        label = "elevation"
    )

    val animatedRadius = remember { Animatable(72f) }
    LaunchedEffect(uiState.step) {
        if (uiState.step == 3) {
            animatedRadius.animateTo(96f, tween(800))
        } else {
            animatedRadius.snapTo(72f)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> onImageSelected(uri) }
    )

    val hasFluidBackground = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        uiState.imageUri != null &&
        effectColors.isNotEmpty()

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
            containerColor = MaterialTheme.colorScheme.background,
            backdropContent = if (hasFluidBackground) {
                {
                    FluidBackgroundEffect(
                        c1State = animatedC1State,
                        c2State = animatedC2State,
                        c3State = animatedC3State,
                    )
                }
            } else {
                null
            },
        ) {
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

            Spacer(modifier = Modifier.height(32.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .inicioStaggeredEnter(1),
                contentAlignment = Alignment.Center
            ) {
                val containerShape = when (uiState.step) {
                    1 -> CircleShape
                    2 -> RoundedCornerShape(40.dp)
                    else -> RoundedPolygonShape(7, animatedRadius.value)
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
                                val s = imageScaleState.value * if (uiState.step == 3) pulseScale.value else 1f
                                scaleX = s
                                scaleY = s
                                if (uiState.step == 3) rotationZ = rotation.value
                            }
                            .mochiPressDeform(scale = 0.95f)
                            .clip(containerShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .clickable(enabled = uiState.step == 1 || uiState.step == 3) {
                                haptics.tick()
                                if (uiState.step == 3) {
                                    onEditClick()
                                } else {
                                    photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = placeholderIcon,
                            contentDescription = null,
                            modifier = Modifier
                                .size(58.dp)
                                .graphicsLayer { if (uiState.step == 3) rotationZ = -rotation.value },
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
                                val s = imageScaleState.value * pulseScale.value
                                scaleX = s
                                scaleY = s
                                if (uiState.step == 3) rotationZ = rotation.value
                            }
                            .mochiPressDeform(scale = 0.96f)
                            .clip(containerShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .shadow(elevation = elevation, shape = containerShape),
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = avatarRequest,
                            contentDescription = null,
                            modifier = Modifier
                                .size(if (uiState.step == 3) 272.dp else 252.dp)
                                .graphicsLayer { if (uiState.step == 3) rotationZ = -rotation.value }
                                .clip(imageShape),
                            contentScale = ContentScale.Crop
                        )
                    }

                    if (uiState.step == 1 || uiState.step == 3) {
                        Box(
                            modifier = Modifier
                                .size(252.dp)
                                .clip(containerShape)
                                .clickable {
                                    haptics.tick()
                                    if (uiState.step == 3) {
                                        onEditClick()
                                    } else {
                                        photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    }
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

            if (uiState.step == 3 && uiState.username.isNotBlank()) {
                Text(
                    text = uiState.username.trim(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                )
            }

            Spacer(modifier = Modifier.height(140.dp))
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

@Composable
private fun FluidBackgroundEffect(
    c1State: State<Color>,
    c2State: State<Color>,
    c3State: State<Color>,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "fluid")
    val timeState = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 100f,
        animationSpec = infiniteRepeatable(tween(60000, easing = LinearEasing)),
        label = "time"
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { RuntimeShader(FLUID_SHADER) }
        val shaderBrush = remember(shader) { ShaderBrush(shader) }
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    shader.setFloatUniform("iResolution", size.width.toFloat(), size.height.toFloat())
                }
        ) {
            shader.setColorUniform("color1", c1State.value.toArgb())
            shader.setColorUniform("color2", c2State.value.toArgb())
            shader.setColorUniform("color3", c3State.value.toArgb())
            shader.setFloatUniform("iTime", timeState.value)
            drawRect(brush = shaderBrush)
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
