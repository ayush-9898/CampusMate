package com.campusmate.ai.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campusmate.ai.data.*
import com.campusmate.ai.ui.components.*
import com.campusmate.ai.ui.theme.*

// ===================================================================== faculty directory (student tab)
@Composable
fun FacultyDirectoryScreen(vm: AppViewModel, st: UiState, onBack: () -> Unit, openMeetings: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var booking by remember { mutableStateOf<Teacher?>(null) }
    LaunchedEffect(q) { if (q.isNotBlank()) kotlinx.coroutines.delay(350); vm.loadTeachers(q) }  // debounce typing
    val pending = st.meetings.count { it.status == "Pending" }
    Column(Modifier.fillMaxSize().background(BgGradient)) {
        TopBar("Faculty", onBack) {
            Box(Modifier.bounceClick(onClick = openMeetings).padding(6.dp)) {
                Icon(Icons.Default.EventAvailable, "My meetings", tint = Blue, modifier = Modifier.size(28.dp))
                if (pending > 0) Box(Modifier.align(Alignment.TopEnd).size(16.dp).pulse().clip(RoundedCornerShape(50)).background(Orange), Alignment.Center) {
                    Text("$pending", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true,
            placeholder = { Text("Search by name, subject, department or cabin") },
            leadingIcon = { Icon(Icons.Default.Search, null) }, shape = RoundedCornerShape(26.dp))
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (st.teachers.isEmpty()) item {
                EmptyState(Icons.Default.PersonSearch, if (q.isBlank()) "No faculty profiles yet." else "No teacher matches \"$q\".")
            }
            itemsIndexed(st.teachers, key = { _, t -> t.id }) { i, t ->
                StaggerIn(i.coerceAtMost(6)) { TeacherCard(t) { booking = t } }
            }
        }
        Box { ErrorBanner(st.error) { vm.clearMessages() }; InfoBanner(st.info) { vm.clearMessages() } }
    }
    booking?.let { t -> RequestMeetingDialog(t, st.busy, { booking = null }) { d, time, why -> vm.requestMeeting(t.id, d, time, why) { booking = null } } }
}

@Composable
private fun TeacherCard(t: Teacher, onMeet: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(Network.photoUrl(t.photoUrl), 56.dp); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.fullName ?: "Faculty", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(t.designation, t.department).joinToString(" · "), color = Muted, fontSize = 12.sp)
                t.experienceYears?.let { Text("$it ${if (it == 1) "year" else "years"} experience", color = Muted, fontSize = 11.sp) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(BlueSoft).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Place, null, tint = Blue); Spacer(Modifier.width(8.dp))
            Column {
                Text("Seating / cabin", color = Muted, fontSize = 10.sp)
                Text(t.cabin?.takeIf { it.isNotBlank() } ?: "Not added yet", color = if (t.cabin.isNullOrBlank()) Muted else Blue, fontWeight = FontWeight.Bold)
            }
        }
        if (!t.subjects.isNullOrEmpty()) Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            t.subjects.forEach { Chip(it, bg = PurpleSoft, fg = Purple) }
        }
        Spacer(Modifier.height(10.dp))
        GradientButton("Request a meeting", icon = Icons.Default.Event) { onMeet() }
    }
}


@Composable
private fun RequestMeetingDialog(t: Teacher, busy: Boolean, onDismiss: () -> Unit, onSend: (String, String, String) -> Unit) {
    var date by remember { mutableStateOf("") }
    var time by remember { mutableStateOf("") }
    var why by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Meet ${t.fullName ?: "teacher"}") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            t.cabin?.takeIf { it.isNotBlank() }?.let { Text("Cabin: $it", color = Blue, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp)) }
            DateField(date, { date = it }, "Preferred date")
            TimeField(time, { time = it }, "Preferred time")
            Field(why, { why = it }, "What is it about? (optional)", lines = 3)
        } },
        confirmButton = { TextButton({ if (date.isNotBlank() && time.isNotBlank()) onSend(date, time, why.trim()) }, enabled = date.isNotBlank() && time.isNotBlank() && !busy) { Text(if (busy) "Sending..." else "Send request") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

// ===================================================================== meetings (student + teacher)
@Composable
fun MeetingsScreen(vm: AppViewModel, st: UiState, onBack: () -> Unit) {
    val teacher = st.user?.role == "teacher"
    LaunchedEffect(Unit) { vm.loadMeetings() }
    var accepting by remember { mutableStateOf<Meeting?>(null) }
    var declining by remember { mutableStateOf<Meeting?>(null) }
    val pending = st.meetings.filter { it.status == "Pending" }
    val accepted = st.meetings.filter { it.status == "Accepted" }
    val past = st.meetings.filter { it.status == "Declined" || it.status == "Cancelled" }
    Column(Modifier.fillMaxSize().background(BgGradient)) {
        TopBar(if (teacher) "Meeting requests" else "My meetings", onBack)
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (st.meetings.isEmpty()) item {
                EmptyState(Icons.Default.EventAvailable, if (teacher) "No meeting requests yet." else "No meetings yet.\nOpen the Faculty tab to request one.")
            }
            if (pending.isNotEmpty()) item { SectionTitle(if (teacher) "Waiting for you" else "Awaiting reply") }
            itemsIndexed(pending, key = { _, m -> m.id }) { i, m ->
                StaggerIn(i) { MeetingCard(m, teacher, { accepting = m }, { declining = m }, { vm.respondMeeting(m.id, "Cancelled") }) }
            }
            if (accepted.isNotEmpty()) item { SectionTitle("Scheduled") }
            itemsIndexed(accepted, key = { _, m -> m.id }) { i, m ->
                StaggerIn(i) { MeetingCard(m, teacher, {}, {}, { vm.respondMeeting(m.id, "Cancelled") }) }
            }
            if (past.isNotEmpty()) item { SectionTitle("Closed") }
            itemsIndexed(past, key = { _, m -> m.id }) { i, m -> StaggerIn(i) { MeetingCard(m, teacher, {}, {}, {}) } }
        }
        Box { ErrorBanner(st.error) { vm.clearMessages() }; InfoBanner(st.info) { vm.clearMessages() } }
    }
    accepting?.let { m -> AcceptDialog(m, { accepting = null }) { d, t, note -> vm.respondMeeting(m.id, "Accepted", d, t, note); accepting = null } }
    declining?.let { m -> DeclineDialog({ declining = null }) { note -> vm.respondMeeting(m.id, "Declined", note = note); declining = null } }
}

@Composable
private fun MeetingCard(m: Meeting, teacher: Boolean, onAccept: () -> Unit, onDecline: () -> Unit, onCancel: () -> Unit) {
    val (c, soft) = when (m.status) {
        "Accepted" -> Green to GreenSoft; "Pending" -> Orange to OrangeSoft; else -> Red to Color(0xFFFFE8E8)
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(soft), Alignment.Center) { Icon(Icons.Default.Event, null, tint = c) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (teacher) m.studentName else m.teacherName, fontWeight = FontWeight.Bold)
                Text("${prettyDate(m.date)} · ${prettyTime(m.time)}", color = Muted, fontSize = 12.sp)
            }
            Chip(m.status, bg = soft, fg = c)
        }
        if (!teacher && !m.cabin.isNullOrBlank()) Text("Cabin: ${m.cabin}", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
        if (m.purpose.isNotBlank()) Text("Topic: ${m.purpose}", fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        if (m.note.isNotBlank()) Text("Note: ${m.note}", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        if (m.status == "Pending" && teacher) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { GradientButton("Accept", icon = Icons.Default.Check) { onAccept() } }
            OutlineButton("Decline", Modifier.weight(1f)) { onDecline() }
        }
        if (!teacher && (m.status == "Pending" || m.status == "Accepted")) Text("Cancel meeting", color = Red, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(50)).bounceClick { onCancel() }.padding(vertical = 4.dp))
        if (teacher && m.status == "Accepted") Text("Cancel meeting", color = Red, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(50)).bounceClick { onDecline() }.padding(vertical = 4.dp))
    }
}

@Composable
private fun AcceptDialog(m: Meeting, onDismiss: () -> Unit, onOk: (String?, String?, String) -> Unit) {
    var date by remember { mutableStateOf(m.date) }
    var time by remember { mutableStateOf(m.time) }
    var note by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Accept ${m.studentName}'s request") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Keep the requested slot or change it. The student is notified with the final time.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
            DateField(date, { date = it }, "Date"); TimeField(time, { time = it }, "Time")
            Field(note, { note = it }, "Note for the student (optional)", lines = 2)
        } },
        confirmButton = { TextButton({ onOk(date.takeIf { it != m.date }, time.takeIf { it != m.time }, note.trim()) }) { Text("Confirm") } },
        dismissButton = { TextButton(onDismiss) { Text("Back") } })
}

@Composable
private fun DeclineDialog(onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var note by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Decline request") },
        text = { Field(note, { note = it }, "Reason (optional)", lines = 2) },
        confirmButton = { TextButton({ onOk(note.trim()) }) { Text("Decline", color = Red) } },
        dismissButton = { TextButton(onDismiss) { Text("Back") } })
}

// ===================================================================== deadlines (next 2 days)
@Composable
fun DeadlinesScreen(vm: AppViewModel, st: UiState, onBack: () -> Unit, go: (String) -> Unit) {
    LaunchedEffect(Unit) { vm.refreshDeadlines(); vm.loadMeetings() }
    val groups = listOf(0 to "Today", 1 to "Tomorrow", 2 to "In 2 days")
    Column(Modifier.fillMaxSize().background(BgGradient)) {
        TopBar("Deadlines", onBack)
        Text("Everything due in the next 2 days", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp))
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (st.deadlines.isEmpty()) item { EmptyState(Icons.Default.EventAvailable, "Nothing is due in the next 2 days.\nEnjoy the breathing room!") }
            groups.forEach { (days, label) ->
                val rows = st.deadlines.filter { it.daysLeft == days }
                if (rows.isNotEmpty()) {
                    item { SectionTitle(label) }
                    itemsIndexed(rows, key = { _, d -> d.kind + d.id }) { i, d ->
                        val (icon, tint) = when (d.kind) {
                            "task" -> Icons.Default.CheckCircle to Purple
                            "notice" -> Icons.Default.Campaign to Green
                            "drive" -> Icons.Default.BusinessCenter to Blue
                            else -> Icons.Default.Event to Orange
                        }
                        val route = when (d.kind) { "task" -> "tasks"; "notice" -> "notices"; "drive" -> "placements"; else -> "meetings" }
                        StaggerIn(i) {
                            GlassCard(Modifier.fillMaxWidth(), onClick = { go(route) }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = .12f)), Alignment.Center) { Icon(icon, null, tint = tint) }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(d.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text("${d.kind.replaceFirstChar { it.uppercase() }} · ${d.detail}", color = Muted, fontSize = 12.sp)
                                    }
                                    Chip(if (days == 0) "Today" else if (days == 1) "Tomorrow" else "2 days", bg = (if (days == 0) Red else if (days == 1) Orange else Blue).copy(alpha = .14f),
                                        fg = if (days == 0) Red else if (days == 1) Orange else Blue)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
