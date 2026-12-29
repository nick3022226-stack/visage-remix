package com.nixpix.visage.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nixpix.visage.model.FaceColor
import com.nixpix.visage.model.UiState
import com.nixpix.visage.vm.VisageViewModel
import java.time.LocalTime

@Composable
fun SettingsPanel(state: UiState, vm: VisageViewModel, modifier: Modifier = Modifier) {
    val keyboard = LocalSoftwareKeyboardController.current
    val settings = state.settings
    val voiceSamplePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importVoiceSample(uri)
    }
    var cityText by rememberSaveable { mutableStateOf(settings.cityOverride.orEmpty()) }
    var sampleTranscript by rememberSaveable { mutableStateOf(settings.voiceSampleTranscript) }
    var preferredName by rememberSaveable { mutableStateOf(settings.userName) }
    var memoryText by rememberSaveable { mutableStateOf("") }
    var morningTimeText by rememberSaveable {
        mutableStateOf("${settings.morningAnnouncementHour.toString().padStart(2, '0')}:${settings.morningAnnouncementMinute.toString().padStart(2, '0')}")
    }
    var morningTimeError by rememberSaveable { mutableStateOf("") }
    var bedtimeTimeText by rememberSaveable {
        mutableStateOf("${settings.bedtimeSleepHour.toString().padStart(2, '0')}:${settings.bedtimeSleepMinute.toString().padStart(2, '0')}")
    }
    var bedtimeTimeError by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(settings.cityOverride) {
        cityText = settings.cityOverride.orEmpty()
    }
    LaunchedEffect(settings.voiceSampleTranscript) {
        sampleTranscript = settings.voiceSampleTranscript
    }
    LaunchedEffect(settings.userName) {
        preferredName = settings.userName
    }
    LaunchedEffect(settings.morningAnnouncementHour, settings.morningAnnouncementMinute) {
        morningTimeText = "${settings.morningAnnouncementHour.toString().padStart(2, '0')}:${settings.morningAnnouncementMinute.toString().padStart(2, '0')}"
    }
    LaunchedEffect(settings.bedtimeSleepHour, settings.bedtimeSleepMinute) {
        bedtimeTimeText = "${settings.bedtimeSleepHour.toString().padStart(2, '0')}:${settings.bedtimeSleepMinute.toString().padStart(2, '0')}"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp)
            .padding(top = 18.dp)
    ) {
        SheetHeader(
            title = "Settings",
            subtitle = "Private by default · local-first",
            onClose = { vm.closeOverlay() }
        )
        Spacer(Modifier.height(10.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 22.dp)
        ) {
            SectionLabel("Face color")
            Spacer(Modifier.height(6.dp))
            SettingsCard {
                Column(Modifier.padding(vertical = 10.dp)) {
                    Text("Choose Visage's glow", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = VisageColors.TextPrimary)
                    Spacer(Modifier.height(9.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        FaceColor.values().forEach { faceColor ->
                            val selected = settings.faceColor == faceColor
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(facePalette(faceColor).core)
                                        .border(2.dp, if (selected) Color.White else VisageColors.GlassBorder, CircleShape)
                                        .clickable { vm.setFaceColor(faceColor) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) Text("✓", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(faceColorLabel(faceColor), style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), color = VisageColors.TextSecondary)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            SectionLabel("Voice & sound")
            Spacer(Modifier.height(6.dp))
            SettingsCard {
                ToggleRow(
                    title = "Spoken replies",
                    subtitle = "Read answers aloud with on-device text-to-speech",
                    checked = settings.ttsEnabled,
                    onCheckedChange = vm::setTtsEnabled
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    PillButton("Test voice", vm::testVoiceOutput, accent = VisageColors.Mint)
                }
                Hairline()
                ToggleRow(
                    title = "Robotic voice",
                    subtitle = "Lower, synth-style TTS pitch",
                    checked = settings.droidVoice,
                    onCheckedChange = vm::setDroidVoice,
                    enabled = settings.ttsEnabled
                )
                Hairline()
                ToggleRow(
                    title = "Robotic sound effects",
                    subtitle = "Chirps, blips, eurekas and reaction sounds",
                    checked = settings.sfxEnabled,
                    onCheckedChange = vm::setSfxEnabled
                )
                Hairline()
                ToggleRow(
                    title = "Hands-free conversation",
                    subtitle = "Keep listening after Visage answers by voice",
                    checked = settings.handsFree,
                    onCheckedChange = vm::setHandsFree
                )
                Hairline()
                ToggleRow(
                    title = "Hey Visage wake word",
                    subtitle = "Say “Hey Visage” to hear a greeting and start talking",
                    checked = settings.wakeWordEnabled,
                    onCheckedChange = vm::setWakeWordEnabled
                )
                Column(Modifier.padding(bottom = 10.dp)) {
                    Text(
                        "Wake listening runs only while this app is open and the switch is on. Visage prefers Android's on-device recognizer when available; otherwise the phone's speech service may process audio. Visage does not save microphone audio.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VisageColors.TextSecondary
                    )
                    Spacer(Modifier.height(7.dp))
                    Text(
                        if (state.isWakeWordListening) "Wake word is active — say “Hey Visage.”" else "Wake listening resumes when this panel closes; microphone permission is required.",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.isWakeWordListening) VisageColors.Mint else VisageColors.TextDim
                    )
                }
                Hairline()
                Column(Modifier.padding(vertical = 10.dp)) {
                    Text(
                        "Your name",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = VisageColors.TextPrimary
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "Saved only on this phone. Visage uses it for “I'm here, [name]” and remembers it after restart.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VisageColors.TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(
                            value = preferredName,
                            onValueChange = { preferredName = it.take(40) },
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0x9910182B))
                                .border(1.dp, VisageColors.GlassBorder, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = VisageColors.TextPrimary),
                            cursorBrush = SolidColor(VisageColors.BlueLight),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                vm.setUserName(preferredName)
                                keyboard?.hide()
                            }),
                            decorationBox = { inner ->
                                Box {
                                    if (preferredName.isEmpty()) Text("Your name", style = MaterialTheme.typography.bodyMedium, color = VisageColors.TextDim)
                                    inner()
                                }
                            }
                        )
                        Spacer(Modifier.width(8.dp))
                        PillButton(
                            "Save name",
                            {
                                vm.setUserName(preferredName)
                                keyboard?.hide()
                            },
                            filled = true,
                            accent = VisageColors.Mint
                        )
                    }
                }
                Hairline()
                Column(Modifier.padding(vertical = 10.dp)) {
                    Text(
                        "Voice cloning sample",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = VisageColors.TextPrimary
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "Visage's reference voice is selected by default. You can replace it with a clear 2–30 second WAV recording; an exact transcript improves cloning. Audio stays on this phone. Only clone a voice you own or have permission to use.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VisageColors.TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton(
                            text = if (settings.voiceSamplePath == null) "Choose audio" else "Change audio",
                            onClick = { voiceSamplePicker.launch(arrayOf("audio/*")) },
                            filled = true,
                            accent = VisageColors.Mint
                        )
                        if (!settings.voiceSampleIsDefault) {
                            PillButton("Use Visage voice", vm::useVisageVoiceSample, accent = VisageColors.Mint)
                        }
                    }
                    if (settings.voiceSamplePath != null) {
                        Spacer(Modifier.height(5.dp))
                        Text(
                            if (settings.voiceSampleIsDefault) {
                                "Visage reference voice selected · cloned by Qwen3-TTS"
                            } else {
                                "Custom reference audio selected · cloned by Qwen3-TTS"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = VisageColors.Mint
                        )
                        Spacer(Modifier.height(7.dp))
                        Text("Reference transcript (optional)", style = MaterialTheme.typography.labelSmall, color = VisageColors.TextSecondary)
                        Spacer(Modifier.height(4.dp))
                        BasicTextField(
                            value = sampleTranscript,
                            onValueChange = {
                                sampleTranscript = it.take(1000)
                                vm.setVoiceSampleTranscript(sampleTranscript)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x9910182B))
                                .border(1.dp, VisageColors.GlassBorder, RoundedCornerShape(12.dp))
                                .padding(horizontal = 11.dp, vertical = 9.dp),
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = VisageColors.TextPrimary),
                            cursorBrush = SolidColor(VisageColors.BlueLight),
                            minLines = 2,
                            maxLines = 4,
                            decorationBox = { inner ->
                                Box {
                                    if (sampleTranscript.isEmpty()) {
                                        Text("Type the words spoken in the reference clip", style = MaterialTheme.typography.bodySmall, color = VisageColors.TextDim)
                                    }
                                    inner()
                                }
                            }
                        )
                    }
                    state.voiceSampleStatus?.takeIf { it.isNotBlank() }?.let { status ->
                        Spacer(Modifier.height(5.dp))
                        Text(
                            status,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (status.contains("could not", true) || status.contains("choose", true) || status.contains("unsupported", true)) VisageColors.Coral else VisageColors.TextDim
                        )
                    }
                }
            }
            if (!state.ttsAvailable) {
                Spacer(Modifier.height(8.dp))
                InfoNote("No usable offline text-to-speech voice was found. Replies still appear in chat; install an offline voice in Android's text-to-speech settings and reopen Visage.", VisageColors.Warning)
            }
            if (!state.speechAvailable) {
                Spacer(Modifier.height(8.dp))
                InfoNote("No speech recognizer is available on this phone. You can still type; install a recognition service or offline language pack to talk.", VisageColors.Warning)
            }

            Spacer(Modifier.height(16.dp))
            SectionLabel("Schedule & reminders")
            Spacer(Modifier.height(6.dp))
            SettingsCard {
                ToggleRow(
                    title = "Event reminders",
                    subtitle = "Notify me before events saved on this phone",
                    checked = settings.scheduleRemindersEnabled,
                    onCheckedChange = vm::setScheduleRemindersEnabled
                )
                if (settings.scheduleRemindersEnabled) {
                    Column(Modifier.padding(bottom = 10.dp)) {
                        Text("Reminder lead time", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = VisageColors.TextPrimary)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf(5, 10, 15, 30, 60).forEach { minutes ->
                                PillButton(
                                    text = if (minutes == 60) "1 hr" else "$minutes min",
                                    onClick = { vm.setScheduleReminderLeadMinutes(minutes) },
                                    filled = settings.scheduleReminderLeadMinutes == minutes,
                                    accent = VisageColors.Mint
                                )
                            }
                        }
                    }
                }
                Hairline()
                ToggleRow(
                    title = "Morning spoken schedule",
                    subtitle = "Use Android text-to-speech to read today's events",
                    checked = settings.morningAnnouncementEnabled,
                    onCheckedChange = vm::setMorningAnnouncementEnabled
                )
                if (settings.morningAnnouncementEnabled) {
                    Column(Modifier.padding(bottom = 10.dp)) {
                        Text("Announcement time · device local time", style = MaterialTheme.typography.bodySmall, color = VisageColors.TextSecondary)
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicTextField(
                                value = morningTimeText,
                                onValueChange = { morningTimeText = it.take(5); morningTimeError = "" },
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(13.dp))
                                    .background(Color(0x9910182B)).border(1.dp, VisageColors.GlassBorder, RoundedCornerShape(13.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = VisageColors.TextPrimary),
                                cursorBrush = SolidColor(VisageColors.BlueLight),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = {
                                    val parsed = runCatching { LocalTime.parse(morningTimeText) }.getOrNull()
                                    if (parsed == null) morningTimeError = "Use 24-hour HH:mm, for example 08:00 or 17:30."
                                    else { vm.setMorningAnnouncementTime(parsed.hour, parsed.minute); morningTimeError = "" }
                                    keyboard?.hide()
                                }),
                                decorationBox = { inner ->
                                    Box {
                                        if (morningTimeText.isEmpty()) Text("HH:mm", style = MaterialTheme.typography.bodyMedium, color = VisageColors.TextDim)
                                        inner()
                                    }
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            PillButton("Save time", {
                                val parsed = runCatching { LocalTime.parse(morningTimeText) }.getOrNull()
                                if (parsed == null) morningTimeError = "Use 24-hour HH:mm, for example 08:00 or 17:30."
                                else {
                                    vm.setMorningAnnouncementTime(parsed.hour, parsed.minute)
                                    morningTimeError = ""
                                    keyboard?.hide()
                                }
                            }, filled = true, accent = VisageColors.Mint)
                        }
                        if (morningTimeError.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(morningTimeError, style = MaterialTheme.typography.bodySmall, color = VisageColors.Coral)
                        }
                    }
                }
                Hairline()
                ToggleRow(
                    title = "Automatic bedtime",
                    subtitle = "Ease Visage into sleep at ${settings.bedtimeSleepHour.toString().padStart(2, '0')}:${settings.bedtimeSleepMinute.toString().padStart(2, '0')}",
                    checked = settings.bedtimeSleepEnabled,
                    onCheckedChange = vm::setBedtimeSleepEnabled
                )
                if (settings.bedtimeSleepEnabled) {
                    Column(Modifier.padding(bottom = 10.dp)) {
                        Text("Bedtime · device local time", style = MaterialTheme.typography.bodySmall, color = VisageColors.TextSecondary)
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicTextField(
                                value = bedtimeTimeText,
                                onValueChange = { bedtimeTimeText = it.take(5); bedtimeTimeError = "" },
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(13.dp))
                                    .background(Color(0x9910182B)).border(1.dp, VisageColors.GlassBorder, RoundedCornerShape(13.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = VisageColors.TextPrimary),
                                cursorBrush = SolidColor(VisageColors.BlueLight),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = {
                                    val parsed = runCatching { LocalTime.parse(bedtimeTimeText) }.getOrNull()
                                    if (parsed == null) bedtimeTimeError = "Use 24-hour HH:mm, for example 22:00 or 23:30."
                                    else { vm.setBedtimeSleepTime(parsed.hour, parsed.minute); bedtimeTimeError = "" }
                                    keyboard?.hide()
                                }),
                                decorationBox = { inner ->
                                    Box {
                                        if (bedtimeTimeText.isEmpty()) Text("HH:mm", style = MaterialTheme.typography.bodyMedium, color = VisageColors.TextDim)
                                        inner()
                                    }
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            PillButton("Save time", {
                                val parsed = runCatching { LocalTime.parse(bedtimeTimeText) }.getOrNull()
                                if (parsed == null) bedtimeTimeError = "Use 24-hour HH:mm, for example 22:00 or 23:30."
                                else {
                                    vm.setBedtimeSleepTime(parsed.hour, parsed.minute)
                                    bedtimeTimeError = ""
                                    keyboard?.hide()
                                }
                            }, filled = true, accent = VisageColors.Mint)
                        }
                        if (bedtimeTimeError.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(bedtimeTimeError, style = MaterialTheme.typography.bodySmall, color = VisageColors.Coral)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Automatic bedtime checks only while Visage is open in the foreground. When wake word is enabled and microphone permission is allowed, say “Hey Visage”; tap the face or microphone to wake Visage.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VisageColors.TextSecondary
                        )
                    }
                }
                Column(Modifier.padding(vertical = 8.dp)) {
                    Text(
                        "Reminders use Android alarms and notifications. If exact-alarm access or Android 13+ notification permission is off, reminders may be delayed or hidden. Morning speech uses the phone's system TTS; battery restrictions can affect background delivery.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VisageColors.TextSecondary
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Spacer(Modifier.height(6.dp))
                        PillButton("Allow exact alarms in Android", vm::requestExactAlarmAccess, accent = VisageColors.BlueLight)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            SectionLabel("Forecast")
            Spacer(Modifier.height(6.dp))
            SettingsCard {
                ToggleRow(
                    title = "Use Fahrenheit",
                    subtitle = "°F for temperatures and mph for wind",
                    checked = settings.useFahrenheit,
                    onCheckedChange = vm::setUseFahrenheit
                )
                Hairline()
                Column(Modifier.padding(vertical = 10.dp)) {
                    Text("Location", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = VisageColors.TextPrimary)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Auto-detects roughly via IP address. Set a city to pin the forecast.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VisageColors.TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(
                            value = cityText,
                            onValueChange = { cityText = it.take(40) },
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0x9910182B))
                                .border(1.dp, VisageColors.GlassBorder, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = VisageColors.TextPrimary),
                            cursorBrush = SolidColor(VisageColors.BlueLight),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                vm.setCityOverride(cityText.trim())
                                keyboard?.hide()
                            }),
                            decorationBox = { inner ->
                                Box {
                                    if (cityText.isEmpty()) {
                                        Text("Auto-detect (e.g. London)", style = MaterialTheme.typography.bodyMedium, color = VisageColors.TextDim)
                                    }
                                    inner()
                                }
                            }
                        )
                        Spacer(Modifier.width(8.dp))
                        PillButton(
                            "Save",
                            {
                                vm.setCityOverride(cityText.trim())
                                keyboard?.hide()
                            },
                            filled = true
                        )
                    }
                    if (!settings.cityOverride.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Pinned to ${settings.cityOverride}",
                                style = MaterialTheme.typography.bodySmall,
                                color = VisageColors.Mint,
                                modifier = Modifier.weight(1f)
                            )
                            PillButton("Auto", {
                                cityText = ""
                                vm.setCityOverride(null)
                                keyboard?.hide()
                            })
                        }
                    }
                    val w = state.weather
                    if (w != null) {
                        Spacer(Modifier.height(6.dp))
                        Text("Current forecast location: ${w.location}", style = MaterialTheme.typography.bodySmall, color = VisageColors.TextDim)
                    }
                    if (state.weatherError != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(state.weatherError, style = MaterialTheme.typography.bodySmall, color = VisageColors.Coral)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            SectionLabel("Memory")
            Spacer(Modifier.height(6.dp))
            SettingsCard {
                Column(Modifier.padding(vertical = 10.dp)) {
                    Text(
                        "Saved facts · ${state.memories.size}/12",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = VisageColors.TextPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Visage only saves facts when you ask it to remember them. Say “Remember that…” in chat or add one here. They stay on this phone and personalize replies.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VisageColors.TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(
                            value = memoryText,
                            onValueChange = { memoryText = it.take(180) },
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0x9910182B))
                                .border(1.dp, VisageColors.GlassBorder, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = VisageColors.TextPrimary),
                            cursorBrush = SolidColor(VisageColors.BlueLight),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                vm.addMemory(memoryText.trim())
                                memoryText = ""
                                keyboard?.hide()
                            }),
                            decorationBox = { inner ->
                                Box {
                                    if (memoryText.isEmpty()) {
                                        Text("A fact Visage should remember", style = MaterialTheme.typography.bodyMedium, color = VisageColors.TextDim)
                                    }
                                    inner()
                                }
                            }
                        )
                        Spacer(Modifier.width(8.dp))
                        PillButton(
                            "Remember",
                            {
                                vm.addMemory(memoryText.trim())
                                memoryText = ""
                                keyboard?.hide()
                            },
                            filled = true
                        )
                    }
                    if (state.memories.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        state.memories.forEach { memory ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    memory,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VisageColors.TextPrimary,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(6.dp))
                                PillButton("Forget", { vm.removeMemory(memory) }, accent = VisageColors.Coral)
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                        PillButton("Clear saved memories", { vm.clearMemories() }, accent = VisageColors.Coral)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            SettingsCard {
                Column(Modifier.padding(vertical = 10.dp)) {
                    Text(
                        "Chat history",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = VisageColors.TextPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "${state.messages.size} messages saved on this phone. Clearing removes the chat and short-term context; saved facts stay until you remove them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VisageColors.TextSecondary
                    )
                    Spacer(Modifier.height(9.dp))
                    PillButton("Clear chat history", { vm.clearChat() }, accent = VisageColors.Coral)
                }
            }

            Spacer(Modifier.height(16.dp))
            SectionLabel("Local models")
            Spacer(Modifier.height(6.dp))
            SettingsCard {
                Column(Modifier.padding(vertical = 10.dp)) {
                    ModelRow("Chat", "Qwen2.5-0.5B-Instruct · Q4_K_M · ~469 MB")
                    Spacer(Modifier.height(7.dp))
                    ModelRow("Vision", "SmolVLM-500M-Instruct · Q4_K_M + Q8 projector · ~380 MB")
                    Spacer(Modifier.height(7.dp))
                    ModelRow("Speech", "Qwen3-TTS Base · phone-optimized Q4 + codec · ~1.0 GiB")
                    Spacer(Modifier.height(7.dp))
                    ModelRow("Runtime", "llama.cpp + libmtmd · arm64-v8a · ${Runtime.getRuntime().availableProcessors()} CPU cores")
                    Spacer(Modifier.height(7.dp))
                    ModelRow("Device", "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
                    Spacer(Modifier.height(9.dp))
                    Hairline()
                    Spacer(Modifier.height(7.dp))
                    if (state.ttsModelInstalled) {
                        ToggleRow(
                            title = "Use Qwen3-TTS voice cloning",
                            subtitle = "Clones the selected reference audio locally; Android TTS remains the fallback",
                            checked = settings.useQwenTts,
                            enabled = !state.ttsModelDownloading,
                            onCheckedChange = vm::setQwenTtsEnabled
                        )
                    } else {
                        Text(
                            "Download the matching phone-optimized model and codec (~1.1 GB total). Visage's built-in reference voice is already selected; after download, Qwen3-TTS cloning turns on automatically and runs offline. Android offline TTS remains available as fallback.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VisageColors.TextSecondary
                        )
                    }
                    Spacer(Modifier.height(7.dp))
                    if (state.ttsModelDownloading) {
                        LinearProgressIndicator(
                            progress = { state.ttsModelProgress },
                            modifier = Modifier.fillMaxWidth(),
                            color = VisageColors.Mint,
                            trackColor = Color(0xFF202A42)
                        )
                        Spacer(Modifier.height(5.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${(state.ttsModelProgress * 100).toInt().coerceIn(0, 100)}% · ${state.ttsModelStatus.orEmpty()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = VisageColors.TextDim,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            PillButton("Pause", vm::cancelQwenDownload, accent = VisageColors.Coral)
                        }
                    } else if (!state.ttsModelInstalled) {
                        PillButton("Download Qwen3-TTS pair · 1.1 GB", vm::downloadQwenModels, filled = true)
                    }
                    val ttsStatus = state.ttsModelStatus
                    if (!ttsStatus.isNullOrBlank() && !state.ttsModelDownloading) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            ttsStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ttsStatus.contains("failed", true) || ttsStatus.contains("needs", true)) VisageColors.Coral else VisageColors.TextDim
                        )
                    }
                    Spacer(Modifier.height(9.dp))
                    Hairline()
                    Spacer(Modifier.height(9.dp))
                    Text(
                        "No account, API keys or telemetry. Chat, vision and speech synthesis run on your phone. Forecast lookups, rough IP-based location and the optional first-time Qwen3-TTS model download use the internet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VisageColors.TextSecondary
                    )
                    val diag = state.engineDiagnostic
                    if (!diag.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            diag.take(220),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.2.sp,
                                fontSize = 9.sp
                            ),
                            color = VisageColors.TextDim,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                "Visage 3.4.0 · Remastered local AI companion",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.5.sp, fontSize = 9.sp),
                color = VisageColors.TextDim,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0x88131B2E))
            .border(1.dp, Color(0x14FFFFFF), shape)
            .padding(horizontal = 14.dp, vertical = 4.dp),
        content = content
    )
}

@Composable
private fun Hairline() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x14FFFFFF)))
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp)
            .alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = VisageColors.TextPrimary
            )
            Spacer(Modifier.height(1.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = VisageColors.TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = VisageColors.Blue,
                checkedBorderColor = VisageColors.Blue,
                uncheckedThumbColor = VisageColors.TextSecondary,
                uncheckedTrackColor = Color(0xFF202A42),
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

@Composable
private fun InfoNote(text: String, accent: Color) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.Info, null, tint = accent, modifier = Modifier.size(16.dp).padding(top = 1.dp))
            Spacer(Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, color = VisageColors.TextPrimary, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun ModelRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp, fontSize = 8.5.sp),
            color = VisageColors.TextDim,
            modifier = Modifier.width(56.dp).padding(top = 2.dp)
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = VisageColors.TextPrimary,
            modifier = Modifier.weight(1f)
        )
    }
}
