package com.nixpix.visage.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nixpix.visage.model.ChatMessage
import com.nixpix.visage.model.Sender
import com.nixpix.visage.model.UiState
import com.nixpix.visage.vm.VisageViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SheetHeader(
    title: String,
    subtitle: String? = null,
    onClose: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = VisageColors.TextPrimary)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = VisageColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            trailing()
            Spacer(Modifier.width(8.dp))
        }
        GlassIconButton(Icons.Rounded.Close, "Close", onClose, size = 38.dp, iconSize = 18.dp)
    }
}

@Composable
fun ChatPanel(state: UiState, vm: VisageViewModel, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    val messages = state.messages

    LaunchedEffect(messages.size, messages.lastOrNull()?.text) {
        if (messages.isNotEmpty()) {
            try { listState.animateScrollToItem(messages.size - 1) } catch (_: Throwable) { }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
            .padding(top = 18.dp, bottom = 14.dp)
    ) {
        SheetHeader(
            title = "Chat",
            subtitle = "On-device · private · never leaves your phone",
            onClose = { vm.closeOverlay() }
        )
        Spacer(Modifier.height(12.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty()) {
                EmptyChat(vm)
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(messages, key = { it.id }) { msg -> MessageBubble(msg) }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        ChatComposer(state, vm, keyboard)
    }
}

@Composable
private fun EmptyChat(vm: VisageViewModel) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xFF253B6E), Color(0xFF141E36)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.ChatBubbleOutline, null, tint = VisageColors.BlueLight, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text("Say hi to Visage", style = MaterialTheme.typography.titleMedium, color = VisageColors.TextPrimary)
        Spacer(Modifier.height(4.dp))
        Text(
            "Chat, snap a photo, ask about the weather, or tell me to open an app. Everything runs locally.",
            style = MaterialTheme.typography.bodySmall,
            color = VisageColors.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 10.dp)
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
            PillButton("What can you do?", { vm.sendQuick("What can you do?") })
            PillButton("Tell me a joke", { vm.sendQuick("Tell me a joke") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("What's the weather?", { vm.sendQuick("What's the weather?") })
            PillButton("Open YouTube", { vm.sendQuick("Open YouTube") })
        }
    }
}

@Composable
private fun VisageAvatar() {
    Canvas(Modifier.size(26.dp)) {
        drawCircle(VisageColors.Blue)
        val r = size.minDimension * 0.105f
        drawCircle(Color.White, radius = r, center = Offset(size.width * 0.34f, size.height * 0.44f))
        drawCircle(Color.White, radius = r, center = Offset(size.width * 0.66f, size.height * 0.44f))
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(size.width * 0.40f, size.height * 0.64f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.20f, size.height * 0.11f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width * 0.05f, size.width * 0.05f)
        )
    }
}

@Composable
private fun MessageBubble(msg: ChatMessage) {
    val isUser = msg.sender == Sender.USER
    val timeLabel = remember(msg.timestamp) {
        try { SimpleDateFormat("h:mm a", Locale.US).format(Date(msg.timestamp)) } catch (_: Throwable) { "" }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!isUser) {
            VisageAvatar()
            Spacer(Modifier.width(8.dp))
        }
        Column(
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = if (isUser) 18.dp else 6.dp,
                    topEnd = if (isUser) 6.dp else 18.dp,
                    bottomStart = 18.dp,
                    bottomEnd = 18.dp
                ),
                color = if (isUser) VisageColors.UserBubble else VisageColors.VisageBubble,
                border = BorderStroke(1.dp, if (isUser) Color(0x334D86FF) else VisageColors.GlassBorder)
            ) {
                Column(Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
                    val path = msg.imagePath
                    if (path != null) {
                        val bitmap = remember(path) {
                            try { BitmapFactory.decodeFile(path)?.asImageBitmap() } catch (_: Throwable) { null }
                        }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = "Attached photo",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = VisageColors.TextPrimary)
                }
            }
            if (timeLabel.isNotEmpty()) {
                Text(
                    timeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.2.sp, fontSize = 9.sp),
                    color = VisageColors.TextDim,
                    modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ChatComposer(state: UiState, vm: VisageViewModel, keyboard: SoftwareKeyboardController?) {
    val canSend = state.inputText.isNotBlank() && state.engineReady
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = Color(0xF0141C30),
        border = BorderStroke(1.dp, VisageColors.GlassBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicTextField(
                value = state.inputText,
                onValueChange = vm::onInputChange,
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = VisageColors.TextPrimary),
                cursorBrush = SolidColor(VisageColors.BlueLight),
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (canSend) {
                        vm.sendInput()
                        keyboard?.hide()
                    }
                }),
                decorationBox = { inner ->
                    Box {
                        if (state.inputText.isEmpty()) {
                            Text("Message Visage…", style = MaterialTheme.typography.bodyLarge, color = VisageColors.TextDim)
                        }
                        inner()
                    }
                }
            )
            Spacer(Modifier.width(8.dp))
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
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}
