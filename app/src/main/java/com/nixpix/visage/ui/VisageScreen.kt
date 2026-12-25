package com.nixpix.visage.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nixpix.visage.model.BootPhase
import com.nixpix.visage.model.Overlay
import com.nixpix.visage.model.UiState
import com.nixpix.visage.model.VisageMode
import com.nixpix.visage.model.WeatherKind
import com.nixpix.visage.vm.VisageViewModel

@Composable
fun VisageScreen(
    vm: VisageViewModel,
    onPickGallery: () -> Unit,
    onTakePhoto: () -> Unit
) {
    val state by vm.state.collectAsStateWithLifecycle()
    BoxWithConstraints(Modifier.fillMaxSize().background(VisageColors.Ink)) {
        val isLandscape = maxWidth > maxHeight
        if (state.bootPhase != BootPhase.READY) {
            BootScreen(state, onRetry = { vm.startBoot() })
        } else {
            BackHandler(enabled = state.overlay != Overlay.NONE) { vm.closeOverlay() }

            FaceCanvas(
                mode = state.mode,
                expression = state.expression,
                event = state.faceEvent,
                palette = facePalette(state.settings.faceColor),
                onTap = vm::onFaceTapped,
                onPet = vm::onFacePetted,
                onCheekSwipe = vm::onCheekSwipe,
                onHeadSwipe = vm::onHeadSwipe,
                modifier = Modifier.fillMaxSize()
            )

            TopBar(
                state = state,
                vm = vm,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )

            CaptionPill(
                state = state,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 18.dp, end = 18.dp, bottom = 86.dp)
            )

            ChatDock(
                state = state,
                vm = vm,
                onPickGallery = onPickGallery,
                onTakePhoto = onTakePhoto,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )

            MicButton(
                state = state,
                vm = vm,
                modifier = if (isLandscape) {
                    Modifier.align(Alignment.CenterEnd).padding(end = 22.dp).padding(top = 24.dp)
                } else {
                    Modifier.align(Alignment.BottomEnd).padding(end = 18.dp).padding(bottom = 152.dp)
                }
            )

            Banner(
                state = state,
                vm = vm,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 66.dp, start = 16.dp, end = 16.dp)
            )

            OverlayHost(state, vm, isLandscape)
        }
    }
}

// ---------------------------------------------------------------------------------------
// Top bar
// ---------------------------------------------------------------------------------------

@Composable
private fun TopBar(state: UiState, vm: VisageViewModel, modifier: Modifier = Modifier) {
    Box(modifier.pointerInput(Unit) { detectTapGestures { } }) {
        GlassIconButton(
            icon = Icons.Rounded.Settings,
            contentDescription = "Settings",
            onClick = { vm.openOverlay(Overlay.SETTINGS) },
            modifier = Modifier.align(Alignment.CenterStart),
            size = 44.dp,
            iconSize = 20.dp,
            tint = VisageColors.TextSecondary
        )

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "VISAGE",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 4.6.sp, fontSize = 11.sp),
                color = VisageColors.TextPrimary.copy(alpha = 0.92f)
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(statusColor(state.mode))
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    statusLabel(state.mode),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.0.sp, fontSize = 8.sp),
                    color = VisageColors.TextDim,
                    maxLines = 1
                )
            }
        }

        WeatherChip(
            state = state,
            onClick = { vm.openOverlay(Overlay.FORECAST) },
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

private fun statusLabel(mode: VisageMode): String = when (mode) {
    VisageMode.BOOTING -> "WAKING UP"
    VisageMode.IDLE -> "LOCAL · READY"
    VisageMode.LISTENING -> "LISTENING"
    VisageMode.THINKING -> "THINKING LOCALLY"
    VisageMode.VISION -> "LOOKING CLOSELY"
    VisageMode.EUREKA -> "EUREKA!"
    VisageMode.SPEAKING -> "SPEAKING"
}

private fun statusColor(mode: VisageMode): Color = when (mode) {
    VisageMode.BOOTING -> VisageColors.TextDim
    VisageMode.IDLE -> VisageColors.Mint
    VisageMode.LISTENING -> VisageColors.Coral
    VisageMode.THINKING -> VisageColors.BlueLight
    VisageMode.VISION -> VisageColors.Lavender
    VisageMode.EUREKA -> VisageColors.Sunny
    VisageMode.SPEAKING -> VisageColors.Blue
}

@Composable
private fun WeatherChip(state: UiState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(40.dp),
        shape = RoundedCornerShape(50),
        color = Color(0xD9141B2C),
        border = BorderStroke(1.dp, VisageColors.GlassBorder)
    ) {
        Row(
            modifier = Modifier.padding(start = 7.dp, end = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val w = state.weather
            when {
                w != null -> {
                    WeatherGlyph(w.kind, Modifier.size(24.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "${w.temperature}${w.unitSymbol}",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                        color = VisageColors.TextPrimary,
                        maxLines = 1
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        w.location,
                        style = MaterialTheme.typography.bodySmall,
                        color = VisageColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 68.dp)
                    )
                }
                state.weatherLoading -> {
                    CircularProgressIndicator(
                        color = VisageColors.BlueLight,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Forecast", style = MaterialTheme.typography.labelMedium, color = VisageColors.TextSecondary)
                }
                else -> {
                    WeatherGlyph(WeatherKind.PARTLY, Modifier.size(24.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Forecast", style = MaterialTheme.typography.labelMedium, color = VisageColors.TextSecondary)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------
// Caption pill
// ---------------------------------------------------------------------------------------

@Composable
private fun CaptionPill(state: UiState, modifier: Modifier = Modifier) {
    val active = state.captionVisible && state.caption.isNotBlank()
    AnimatedVisibility(
        visible = active,
        enter = fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 3 },
        exit = fadeOut(tween(260)) + slideOutVertically(tween(220)) { it / 3 },
        modifier = modifier
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            GlassSurface(
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.widthIn(max = 520.dp).pointerInput(Unit) { detectTapGestures { } }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (state.mode) {
                        VisageMode.LISTENING -> {
                            ListeningBars(Modifier.width(24.dp).height(15.dp), color = VisageColors.Coral)
                            Spacer(Modifier.width(9.dp))
                        }
                        VisageMode.SPEAKING -> {
                            ListeningBars(Modifier.width(24.dp).height(15.dp), color = VisageColors.BlueLight)
                            Spacer(Modifier.width(9.dp))
                        }
                        VisageMode.THINKING, VisageMode.VISION -> {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(VisageColors.BlueLight)
                            )
                            Spacer(Modifier.width(9.dp))
                        }
                        VisageMode.EUREKA -> {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(VisageColors.Sunny)
                            )
                            Spacer(Modifier.width(9.dp))
                        }
                        else -> Unit
                    }
                    Text(
                        if (state.languageWarning) "LANGUAGE DETECTED!" else state.caption,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.languageWarning) Color(0xFFFF704F) else VisageColors.TextPrimary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------
// Chat dock
// ---------------------------------------------------------------------------------------

@Composable
private fun ChatDock(
    state: UiState,
    vm: VisageViewModel,
    onPickGallery: () -> Unit,
    onTakePhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        GlassSurface(
            shape = RoundedCornerShape(30.dp),
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .pointerInput(Unit) { detectTapGestures { } }
        ) {
            Row(
                modifier = Modifier.padding(start = 7.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DockIcon(Icons.Rounded.PhotoLibrary, "Send a photo", onPickGallery)
                DockIcon(Icons.Rounded.PhotoCamera, "Take a photo", onTakePhoto)
                Spacer(Modifier.width(4.dp))
                BasicTextField(
                    value = state.inputText,
                    onValueChange = vm::onInputChange,
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = VisageColors.TextPrimary),
                    cursorBrush = SolidColor(VisageColors.BlueLight),
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { vm.sendInput() }),
                    decorationBox = { inner ->
                        Box {
                            if (state.inputText.isEmpty()) {
                                Text("Talk to Visage…", style = MaterialTheme.typography.bodyLarge, color = VisageColors.TextDim)
                            }
                            inner()
                        }
                    }
                )
                val canSend = state.inputText.isNotBlank() && state.engineReady
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(if (canSend) VisageColors.Blue else Color(0xFF24304C))
                        .clickable(enabled = canSend) { vm.sendInput() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Send, "Send",
                        tint = if (canSend) Color.White else VisageColors.TextDim,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DockIcon(icon: ImageVector, contentDescription: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription, tint = VisageColors.TextSecondary, modifier = Modifier.size(21.dp))
    }
}

// ---------------------------------------------------------------------------------------
// Mic button
// ---------------------------------------------------------------------------------------

@Composable
private fun MicButton(state: UiState, vm: VisageViewModel, modifier: Modifier = Modifier) {
    val listening = state.mode == VisageMode.LISTENING
    val speaking = state.mode == VisageMode.SPEAKING
    val transition = rememberInfiniteTransition(label = "mic")
    val pulse by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse"
    )
    val scale by animateFloatAsState(
        targetValue = if (listening) 1.07f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "micScale"
    )
    val micSize = 84.dp

    Box(modifier.size(micSize + 36.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val baseR = micSize.toPx() / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(VisageColors.Coral.copy(alpha = 0.30f), Color.Transparent),
                    center = c, radius = baseR * 1.62f
                ),
                radius = baseR * 1.62f, center = c
            )
            if (listening || speaking) {
                val ringColor = if (listening) VisageColors.Coral else VisageColors.BlueLight
                for (i in 0 until 2) {
                    val ph = (pulse + i * 0.5f) % 1f
                    drawCircle(
                        color = ringColor.copy(alpha = (1f - ph) * 0.40f),
                        radius = baseR * (1.05f + ph * 0.62f),
                        center = c,
                        style = Stroke(width = 2.4.dp.toPx())
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .size(micSize)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .shadow(16.dp, CircleShape, ambientColor = VisageColors.CoralDeep, spotColor = VisageColors.CoralDeep)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFFFFA892), VisageColors.Coral, VisageColors.CoralDeep)
                    )
                )
                .clickable { vm.onMicPressed() },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(micSize * 0.65f)
                    .clip(CircleShape)
                    .background(Color(0xF5191926))
                    .border(1.dp, Color(0x22FFFFFF), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Mic,
                    if (listening) "Stop listening" else "Talk to Visage",
                    tint = Color.White,
                    modifier = Modifier.size(micSize * 0.30f)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------
// Banner
// ---------------------------------------------------------------------------------------

@Composable
private fun Banner(state: UiState, vm: VisageViewModel, modifier: Modifier = Modifier) {
    val text = state.banner
    AnimatedVisibility(
        visible = text != null,
        enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { -it / 2 },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { -it / 2 },
        modifier = modifier
    ) {
        if (text != null) {
            Surface(
                onClick = { vm.dismissBanner() },
                shape = RoundedCornerShape(18.dp),
                color = Color(0xF21A2238),
                border = BorderStroke(1.dp, Color(0x55FF8A73)),
                shadowElevation = 10.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Info, null, tint = VisageColors.Coral, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text,
                        style = MaterialTheme.typography.bodySmall,
                        color = VisageColors.TextPrimary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------
// Overlay host: scrim + animated glass sheets
// ---------------------------------------------------------------------------------------

@Composable
private fun OverlayHost(state: UiState, vm: VisageViewModel, isLandscape: Boolean) {
    val overlay = state.overlay
    val visible = overlay != Overlay.NONE
    var contentOverlay by remember { mutableStateOf(Overlay.NONE) }
    LaunchedEffect(overlay) {
        if (overlay != Overlay.NONE) contentOverlay = overlay
    }
    val scrimInteraction = remember { MutableInteractionSource() }

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(220))
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(VisageColors.Scrim)
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = { vm.closeOverlay() }
                    )
            )
        }

        if (isLandscape) {
            Box(
                Modifier.fillMaxSize().imePadding(),
                contentAlignment = Alignment.CenterEnd
            ) {
                AnimatedVisibility(
                    visible = visible,
                    enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(220)),
                    exit = slideOutHorizontally(tween(260, easing = FastOutLinearInEasing)) { it } + fadeOut(tween(180))
                ) {
                    SheetSurface(isLandscape = true) {
                        OverlayContent(contentOverlay, state, vm)
                    }
                }
            }
        } else {
            Box(
                Modifier.fillMaxSize().imePadding(),
                contentAlignment = Alignment.BottomCenter
            ) {
                AnimatedVisibility(
                    visible = visible,
                    enter = slideInVertically(tween(340, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(220)),
                    exit = slideOutVertically(tween(280, easing = FastOutLinearInEasing)) { it } + fadeOut(tween(180))
                ) {
                    SheetSurface(isLandscape = false) {
                        OverlayContent(contentOverlay, state, vm)
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayContent(overlay: Overlay, state: UiState, vm: VisageViewModel) {
    when (overlay) {
        Overlay.CHAT -> ChatPanel(state, vm)
        Overlay.FORECAST -> ForecastPanel(state, vm)
        Overlay.SETTINGS -> SettingsPanel(state, vm)
        Overlay.NONE -> Unit
    }
}

@Composable
private fun SheetSurface(isLandscape: Boolean, content: @Composable () -> Unit) {
    val sheetInteraction = remember { MutableInteractionSource() }
    val shape = if (isLandscape) {
        RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)
    } else {
        RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    }
    val sizeModifier = if (isLandscape) {
        Modifier.fillMaxHeight().width(396.dp)
    } else {
        Modifier.fillMaxWidth().fillMaxHeight(0.66f)
    }
    val insetModifier = if (isLandscape) {
        Modifier.statusBarsPadding().navigationBarsPadding()
    } else {
        Modifier.navigationBarsPadding()
    }
    Box(
        modifier = sizeModifier
            .shadow(24.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFC141C2E), Color(0xFC090E1A))))
            .border(1.dp, Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x10FFFFFF))), shape)
            .clickable(
                interactionSource = sheetInteraction,
                indication = null,
                onClick = { }
            )
            .then(insetModifier)
    ) {
        content()
    }
}
