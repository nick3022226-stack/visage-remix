package com.nixpix.visage.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nixpix.visage.model.UiState
import com.nixpix.visage.schedule.ScheduleEvent
import com.nixpix.visage.vm.VisageViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun SchedulePanel(state: UiState, vm: VisageViewModel, modifier: Modifier = Modifier) {
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    var whenText by rememberSaveable { mutableStateOf("") }
    val today = LocalDate.now()
    val todayEvents = state.scheduleEvents.filter { it.dateInDeviceZone() == today }
    val tomorrowEvents = state.scheduleEvents.filter { it.dateInDeviceZone() == today.plusDays(1) }
    val upcomingEvents = state.scheduleEvents.filter { it.dateInDeviceZone().isAfter(today.plusDays(1)) }

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 18.dp, bottom = 8.dp)
    ) {
        SheetHeader(
            title = "Schedule",
            subtitle = "Saved privately on this phone",
            onClose = { vm.closeOverlay() },
            trailing = { PillButton("+ Add event", { showAdd = true }, filled = true, accent = VisageColors.Mint) }
        )
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ScheduleSection("Today", todayEvents, "Nothing scheduled for today yet.", vm::deleteScheduleEvent)
            ScheduleSection("Tomorrow", tomorrowEvents, "Nothing scheduled for tomorrow yet.", vm::deleteScheduleEvent)
            ScheduleSection("Upcoming", upcomingEvents, "No later events yet.", vm::deleteScheduleEvent)
            Spacer(Modifier.height(4.dp))
            Text(
                "Voice: “Visage, schedule an event,” “What’s next on my schedule?” or “Cancel my scheduled event.”",
                style = MaterialTheme.typography.bodySmall,
                color = VisageColors.TextDim
            )
        }
    }

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            containerColor = Color(0xFF151D30),
            title = { Text("Add to schedule", color = VisageColors.TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ScheduleEntryField(title, { title = it.take(120) }, "Event title")
                    ScheduleEntryField(whenText, { whenText = it.take(100) }, "When? e.g. tomorrow at 4 PM")
                    Text("Please include a clear date and time. Times without AM/PM are clarified by voice; dates such as today, tomorrow, weekdays, and specific dates are supported.", style = MaterialTheme.typography.bodySmall, color = VisageColors.TextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (vm.addScheduleEvent(title, whenText)) {
                        title = ""
                        whenText = ""
                        showAdd = false
                    }
                }) { Text("Save", color = VisageColors.Mint) }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) { Text("Cancel", color = VisageColors.TextSecondary) }
            }
        )
    }
}

@Composable
private fun ScheduleSection(
    title: String,
    events: List<ScheduleEvent>,
    emptyText: String,
    onDelete: (String) -> Unit
) {
    Column {
        SectionLabel("$title · ${events.size}")
        Spacer(Modifier.height(5.dp))
        if (events.isEmpty()) {
            Text(emptyText, style = MaterialTheme.typography.bodySmall, color = VisageColors.TextDim, modifier = Modifier.padding(start = 3.dp, bottom = 5.dp))
        } else {
            events.forEach { event -> ScheduleEventRow(event, onDelete) }
        }
    }
}

@Composable
private fun ScheduleEventRow(event: ScheduleEvent, onDelete: (String) -> Unit) {
    val shape = RoundedCornerShape(17.dp)
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
            .clip(shape).background(Color(0xA8141D31))
            .border(1.dp, VisageColors.GlassBorder.copy(alpha = 0.65f), shape)
            .padding(start = 13.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(event.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = VisageColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(event.formatInDeviceZone(), style = MaterialTheme.typography.bodySmall, color = VisageColors.BlueLight)
            Spacer(Modifier.height(2.dp))
            Text(
                if (event.reminderMinutes > 0) "Reminder · ${event.reminderMinutes} min before" else "No reminder",
                style = MaterialTheme.typography.labelSmall,
                color = VisageColors.TextDim
            )
        }
        Spacer(Modifier.width(8.dp))
        PillButton("Delete", { onDelete(event.id) }, accent = VisageColors.Coral)
    }
}

@Composable
private fun ScheduleEntryField(value: String, onChange: (String) -> Unit, hint: String) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
            .background(Color(0xFF0D1424)).border(1.dp, VisageColors.GlassBorder, RoundedCornerShape(13.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = VisageColors.TextPrimary),
        cursorBrush = SolidColor(VisageColors.BlueLight),
        singleLine = true,
        decorationBox = { inner ->
            androidx.compose.foundation.layout.Box {
                if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyMedium, color = VisageColors.TextDim)
                inner()
            }
        }
    )
}

private fun ScheduleEvent.dateInDeviceZone(): LocalDate = Instant.ofEpochMilli(startAtMillis)
    .atZone(ZoneId.systemDefault()).toLocalDate()

private fun ScheduleEvent.formatInDeviceZone(): String = Instant.ofEpochMilli(startAtMillis)
    .atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("EEEE, MMM d · h:mm a", Locale.getDefault()))
