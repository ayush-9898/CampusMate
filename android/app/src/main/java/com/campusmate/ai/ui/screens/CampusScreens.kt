package com.campusmate.ai.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campusmate.ai.data.*
import com.campusmate.ai.ui.components.*
import com.campusmate.ai.ui.theme.*

// ===================================================================== rooms
@Composable
fun RoomsScreen(vm: AppViewModel, st: UiState) {
    val room = st.rooms.firstOrNull()
    var text by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(room?.id) {
        while (room != null) { vm.loadRoom(room.id); kotlinx.coroutines.delay(5000) }
    }
    LaunchedEffect(st.roomMessages.size) { if (st.roomMessages.isNotEmpty()) list.animateScrollToItem(st.roomMessages.lastIndex) }
    Column(Modifier.fillMaxSize().background(BgGradient).imePadding()) {
        TopBar(room?.title ?: "Rooms")
        if (room == null) { EmptyState(Icons.Default.Forum, "Loading your campus room..."); return@Column }
        Text(if (room.role == "student") "Private space for verified students" else "Private forum for verified faculty",
            color = Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp))
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (st.roomMessages.isEmpty()) item { EmptyState(Icons.Default.Forum, "No messages yet. Say hello!") }
            itemsIndexed(st.roomMessages, key = { _, m -> m.id }) { _, m ->
                val mine = m.sender == (st.user?.fullName ?: st.user?.email)
                StaggerIn {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                        Column(Modifier.widthIn(max = 290.dp).clip(RoundedCornerShape(16.dp)).background(if (mine) Blue else Color.White).padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(m.sender, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = if (mine) Color.White else Ink)
                                Spacer(Modifier.width(6.dp))
                                Chip(if (m.role == "teacher") "Faculty" else "Student", bg = if (m.role == "teacher") PurpleSoft else BlueSoft,
                                    fg = if (m.role == "teacher") Purple else Blue)
                            }
                            Text(m.text, color = if (mine) Color.White else Ink, modifier = Modifier.padding(top = 4.dp))
                            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                                Text(m.createdAt.substring(11, 16), fontSize = 10.sp, color = if (mine) Color.White.copy(.8f) else Muted)
                                if (mine) Icon(Icons.Default.DoneAll, null, tint = Color.White.copy(.9f), modifier = Modifier.size(14.dp).padding(start = 3.dp))
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text("Message...") }, shape = RoundedCornerShape(26.dp), maxLines = 3)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(52.dp).clip(CircleShape).background(PrimaryGradient).bounceClick(text.isNotBlank()) { vm.send(room.id, text.trim()); text = "" }, Alignment.Center) {
                Icon(Icons.Default.Send, "Send", tint = Color.White)
            }
        }
    }
}

// ===================================================================== tasks
@Composable
fun TasksScreen(vm: AppViewModel, st: UiState, onBack: () -> Unit, openNotifs: () -> Unit) {
    val t = st.tasks
    var adding by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("All") }
    val visible = t?.items.orEmpty().filter { filter == "All" || it.priority == filter }
    val doneCount = t?.items.orEmpty().count { it.status == "Completed" }
    Box(Modifier.fillMaxSize().background(BgGradient)) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 100.dp)) {
            item { TopBar("Tasks", onBack) { NotificationBell(st.notifs?.unread ?: 0, openNotifs) } }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile(Icons.Default.Schedule, Orange, OrangeSoft, t?.pending ?: 0, "Pending", Modifier.weight(1f))
                    StatTile(Icons.Default.CheckCircle, Green, GreenSoft, t?.completed ?: 0, "Completed", Modifier.weight(1f))
                }
            }
            if (st.proposals.isNotEmpty()) item {
                StaggerIn {
                    Spacer(Modifier.height(12.dp))
                    GlassCard(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Description, null, tint = Blue, modifier = Modifier.pulse(1f, 1.12f)); Spacer(Modifier.width(8.dp))
                            Column { Text("New notice detected", fontWeight = FontWeight.Bold); Text("${st.proposals.size} suggested tasks", color = Muted, fontSize = 12.sp) }
                        }
                        st.proposals.forEach { p ->
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) { Text(p.title, fontSize = 13.sp, fontWeight = FontWeight.Medium); Text("Due: ${p.due ?: "-"} · ${p.priority}", color = Muted, fontSize = 11.sp) }
                                IconButton({ vm.resolveProposal(p.id, true) }) { Icon(Icons.Default.Check, "Accept", tint = Green) }
                                IconButton({ vm.resolveProposal(p.id, false) }) { Icon(Icons.Default.Close, "Reject", tint = Red) }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.weight(1f)) { GradientButton("Approve all") { vm.resolveAll(true) } }
                            OutlineButton("Reject", Modifier.weight(1f)) { vm.resolveAll(false) }
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tasks", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    AnimatedVisibility(doneCount > 0) {
                        Text("Clear completed ($doneCount)", color = Red, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.clip(RoundedCornerShape(50)).clickable { vm.clearCompleted() }.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("All", "High", "Medium", "Low").forEach { f -> Chip(f, selected = filter == f) { filter = f } }
                }
            }
            if (t == null) item { Shimmer(Modifier.padding(top = 12.dp).fillMaxWidth().height(80.dp)) }
            else if (t.items.isEmpty()) item { EmptyState(Icons.Default.TaskAlt, "No tasks yet.\nAdd one, or approve suggestions from notices.") }
            else if (visible.isEmpty()) item { EmptyState(Icons.Default.FilterList, "No $filter priority tasks.") }
            itemsIndexed(visible, key = { _, x -> x.id }) { i, task ->
                StaggerIn(i) {
                    val done = task.status == "Completed"
                    val pc = when (task.priority) { "High" -> Red; "Medium" -> Orange; else -> Green }
                    GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(done, { vm.setTaskStatus(task.id, it) })
                            Column(Modifier.weight(1f)) {
                                Text(task.title, fontWeight = FontWeight.Medium, color = if (done) Muted else Ink,
                                    textDecoration = if (done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Due: ${task.due ?: "No date"}", color = Muted, fontSize = 12.sp)
                                    if (!done) dueLabel(daysUntil(task.due))?.takeIf { it.second != Muted && it.second != Blue }
                                        ?.let { (txt, c) -> Text(txt, color = c, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                                }
                            }
                            Chip(task.priority, bg = pc.copy(alpha = .14f), fg = pc)
                            if (done) IconButton({ vm.deleteTask(task.id) }) { Icon(Icons.Default.Delete, "Delete completed task", tint = Red) }
                        }
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(20.dp).size(58.dp).clip(CircleShape).background(PrimaryGradient).bounceClick { adding = true }, Alignment.Center) {
            Icon(Icons.Default.Add, "Add task", tint = Color.White)
        }
        Box(Modifier.align(Alignment.TopCenter)) { ErrorBanner(st.error) { vm.clearMessages() }; InfoBanner(st.info) { vm.clearMessages() } }
    }
    if (adding) AddTaskDialog({ adding = false }) { title, due, pr -> vm.addTask(title, due, pr); adding = false }
}

@Composable
private fun AddTaskDialog(onDismiss: () -> Unit, onAdd: (String, String?, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var due by remember { mutableStateOf("") }
    var pr by remember { mutableStateOf("Medium") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("New task") },
        text = { Column {
            Field(title, { title = it }, "Title")
            DateField(due, { due = it }, "Due date (optional)", clearable = true)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("High", "Medium", "Low").forEach { Chip(it, selected = pr == it) { pr = it } } }
        } },
        confirmButton = { TextButton({ if (title.isNotBlank()) onAdd(title.trim(), due.ifBlank { null }, pr) }) { Text("Add") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } })
}

// ===================================================================== notifications
@Composable
fun NotificationsScreen(vm: AppViewModel, st: UiState, onBack: () -> Unit) {
    LaunchedEffect(Unit) { vm.openNotifs() }
    Column(Modifier.fillMaxSize().background(BgGradient)) {
        TopBar("Notifications", onBack)
        val items = st.notifs?.items.orEmpty()
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (items.isEmpty()) item { EmptyState(Icons.Default.NotificationsNone, "You're all caught up.") }
            itemsIndexed(items, key = { _, n -> n.id }) { i, n ->
                StaggerIn(i) {
                    val (icon, tint) = when (n.kind) {
                        "drive" -> Icons.Default.BusinessCenter to Blue
                        "document" -> Icons.Default.Description to Purple
                        "deadline" -> Icons.Default.AlarmOn to Orange
                        "meeting" -> Icons.Default.Event to Orange
                        else -> Icons.Default.Campaign to Green
                    }
                    GlassCard(Modifier.fillMaxWidth(), onClick = { vm.markRead(n.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(icon, null, tint = tint); Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(n.title, fontWeight = if (n.read) FontWeight.Normal else FontWeight.Bold)
                                Text(n.body, color = Muted, fontSize = 12.sp)
                                n.by?.takeIf { it.isNotBlank() }?.let { Text(if (n.kind == "meeting") "From $it" else "Posted by $it", color = Blue, fontSize = 11.sp, fontWeight = FontWeight.Medium) }
                            }
                            if (!n.read) Box(Modifier.size(9.dp).pulse().clip(CircleShape).background(Blue))
                        }
                    }
                }
            }
        }
    }
}

// ===================================================================== profile
@Composable
fun ProfileScreen(vm: AppViewModel, st: UiState, onEdit: () -> Unit) {
    val u = st.user ?: return
    val uri = LocalUriHandler.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { it?.let(vm::uploadPhoto) }
    LaunchedEffect(Unit) { vm.refreshMe() }  // always show the server's current completion %
    Column(Modifier.fillMaxSize().background(BgGradient).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 90.dp)) {
        TopBar("My profile")
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(Network.photoUrl(u.photoUrl), 104.dp, badge = true) { picker.launch("image/*") }
            Spacer(Modifier.height(8.dp))
            Text(u.fullName ?: u.email, style = MaterialTheme.typography.titleLarge)
            Chip(if (u.role == "student") "Student" else "Faculty")
            Spacer(Modifier.height(4.dp))
            Text(if (u.role == "student") listOfNotNull(u.degree, u.graduationYear?.toString(), u.cgpa?.let { "CGPA $it" }).joinToString(" · ")
            else listOfNotNull(u.designation, u.department).joinToString(" · "), color = Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.height(14.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Row { Text("Profile completion", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); Text("${u.completion}%", color = Blue, fontWeight = FontWeight.Bold) }
            ProgressBar(u.completion / 100f, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            InfoRow(Icons.Default.Person, "Personal information", listOfNotNull(u.email, u.phone).joinToString(" · "))
            if (u.role == "student") {
                InfoRow(Icons.Default.School, "Academic details", listOfNotNull(u.university, u.department, u.regNo).joinToString(" · "))
                InfoRow(Icons.Default.Psychology, "Skills & career preferences", u.skills?.joinToString(", ") ?: "Add your skills")
                u.github?.takeIf { it.isNotBlank() }?.let { InfoRow(Icons.Default.Code, "GitHub", it) { uri.openUri("https://github.com/$it") } }
                u.linkedin?.takeIf { it.isNotBlank() }?.let { InfoRow(Icons.Default.Link, "LinkedIn", it) { uri.openUri(if (it.startsWith("http")) it else "https://linkedin.com/in/$it") } }
            } else {
                InfoRow(Icons.Default.Badge, "Professional record", listOfNotNull(u.employeeId, u.qualification,
                    u.experienceYears?.let { "$it ${if (it == 1) "yr" else "yrs"} experience" }).joinToString(" · "))
                InfoRow(Icons.Default.MenuBook, "Subjects taught", u.subjects?.joinToString(", ") ?: "Add subjects")
                InfoRow(Icons.Default.Place, "Cabin / seating", u.cabin?.takeIf { it.isNotBlank() } ?: "Add your cabin so students can find you")
            }
        }
        Spacer(Modifier.height(14.dp))
        GradientButton("Edit profile", icon = Icons.Default.Edit) { onEdit() }
        Spacer(Modifier.height(10.dp))
        Text("Sign out", color = Red, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterHorizontally).padding(12.dp).clickable { vm.logout() })
    }
}

@Composable
private fun InfoRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable { onClick() } else Modifier).padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Blue); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.Medium); if (sub.isNotBlank()) Text(sub, color = Muted, fontSize = 12.sp) }
        Icon(if (onClick != null) Icons.Default.OpenInNew else Icons.Default.ChevronRight, null, tint = Muted, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun EditProfileScreen(vm: AppViewModel, st: UiState, onBack: () -> Unit) {
    val u = st.user ?: return
    val student = u.role == "student"
    var name by remember { mutableStateOf(u.fullName ?: "") }
    var phone by remember { mutableStateOf(u.phone ?: "") }
    var dept by remember { mutableStateOf(u.department ?: "") }
    var cgpa by remember { mutableStateOf(u.cgpa?.toString() ?: "") }
    var backlogs by remember { mutableStateOf((u.backlogs ?: 0).toString()) }
    var reappears by remember { mutableStateOf((u.reappears ?: 0).toString()) }
    var experience by remember { mutableStateOf(u.experienceYears?.toString() ?: "") }
    var cabin by remember { mutableStateOf(u.cabin ?: "") }
    var skills by remember { mutableStateOf(u.skills?.joinToString(", ") ?: "") }
    var github by remember { mutableStateOf(u.github ?: "") }
    var linkedin by remember { mutableStateOf(u.linkedin ?: "") }
    var portfolio by remember { mutableStateOf(u.portfolio ?: "") }
    var designation by remember { mutableStateOf(u.designation ?: "") }
    var qualification by remember { mutableStateOf(u.qualification ?: "") }
    var subjects by remember { mutableStateOf(u.subjects?.joinToString(", ") ?: "") }
    fun list(s: String) = s.split(",").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { null }
    Column(Modifier.fillMaxSize().background(BgGradient).imePadding()) {
        TopBar("Edit profile", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Field(name, { name = it }, "Full name")
            Field(phone, { phone = it }, "Phone (10 digits)", error = if (phone.isNotBlank()) Validate.phone(phone) else null, keyboard = androidx.compose.ui.text.input.KeyboardType.Phone)
            Field(dept, { dept = it }, "Department")
            if (student) {
                Field(cgpa, { cgpa = it }, "CGPA", error = if (cgpa.isNotBlank() && cgpa.toDoubleOrNull()?.let { it in 0.0..10.0 } != true) "0 - 10" else null, keyboard = androidx.compose.ui.text.input.KeyboardType.Decimal)
                Field(backlogs, { backlogs = it.filter(Char::isDigit) }, "Active backlogs", keyboard = androidx.compose.ui.text.input.KeyboardType.Number)
                Field(reappears, { reappears = it.filter(Char::isDigit) }, "Reappears (papers to re-sit)", keyboard = androidx.compose.ui.text.input.KeyboardType.Number)
                Field(skills, { skills = it }, "Skills (comma separated)")
                Field(github, { github = it }, "GitHub username"); Field(linkedin, { linkedin = it }, "LinkedIn"); Field(portfolio, { portfolio = it }, "Portfolio URL")
            } else {
                Field(designation, { designation = it }, "Designation"); Field(qualification, { qualification = it }, "Highest qualification")
                Field(experience, { experience = it.filter(Char::isDigit).take(2) }, "Years of experience", keyboard = androidx.compose.ui.text.input.KeyboardType.Number)
                Field(cabin, { cabin = it }, "Cabin no. (e.g. 33-201 cabin 2)", leading = Icons.Default.Place)
                Field(subjects, { subjects = it }, "Subjects taught (comma separated)")
            }
            Spacer(Modifier.height(8.dp))
            GradientButton("Save changes", loading = st.busy) {
                if (phone.isNotBlank() && Validate.phone(phone) != null) return@GradientButton
                if (student && cgpa.isNotBlank() && cgpa.toDoubleOrNull()?.let { it in 0.0..10.0 } != true) return@GradientButton
                vm.saveProfile(
                    if (student) PatchBody(fullName = name.trim(), phone = phone.takeIf { it.isNotBlank() }?.let(Validate::normalizePhone), department = dept.trim(),
                        cgpa = cgpa.toDoubleOrNull(), backlogs = backlogs.toIntOrNull(), reappears = reappears.toIntOrNull(), skills = list(skills), github = github.ifBlank { null },
                        linkedin = linkedin.ifBlank { null }, portfolio = portfolio.ifBlank { null })
                    else PatchBody(fullName = name.trim(), phone = phone.takeIf { it.isNotBlank() }?.let(Validate::normalizePhone), department = dept.trim(),
                        designation = designation.ifBlank { null }, qualification = qualification.ifBlank { null }, subjects = list(subjects),
                        experienceYears = experience.toIntOrNull(), cabin = cabin.trim().ifBlank { null }),
                    onBack)
            }
        }
        Box { ErrorBanner(st.error) { vm.clearMessages() } }
    }
}
