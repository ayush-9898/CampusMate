package com.campusmate.ai.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campusmate.ai.data.*
import com.campusmate.ai.ui.components.*
import com.campusmate.ai.ui.theme.*

private fun greeting(): String {
    val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when { h < 12 -> "Good morning"; h < 17 -> "Good afternoon"; else -> "Good evening" }
}

fun companyColor(name: String): Color {
    val palette = listOf(Color(0xFF4285F4), Color(0xFF00A4EF), Color(0xFFEA4335), Color(0xFF34A853), Color(0xFF7B4DFF), Color(0xFFF59A1B))
    return palette[(name.firstOrNull()?.code ?: 0) % palette.size]
}

@Composable
fun CompanyLogo(name: String, size: Int = 36) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(companyColor(name).copy(alpha = .14f)), Alignment.Center) {
        Text(name.take(1).uppercase(), color = companyColor(name), fontWeight = FontWeight.Bold, fontSize = (size / 2).sp)
    }
}

@Composable
fun NotificationBell(count: Int, onClick: () -> Unit) {
    Box(Modifier.bounceClick(onClick = onClick).padding(6.dp)) {
        Icon(Icons.Default.Notifications, "Notifications", tint = Blue, modifier = Modifier.size(28.dp))
        if (count > 0) Box(Modifier.align(Alignment.TopEnd).size(16.dp).pulse().clip(CircleShape).background(Red), Alignment.Center) {
            Text("$count", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun HomeScreen(vm: AppViewModel, st: UiState, go: (String) -> Unit) {
    val h = st.home
    LazyColumn(Modifier.fillMaxSize().background(BgGradient), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 90.dp)) {
        item {
            Row(Modifier.statusBarsPadding().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.campusmate.ai.R.drawable.app_logo), null, Modifier.size(30.dp).clip(CircleShape)); Spacer(Modifier.width(8.dp))
                Text("CampusMate AI", color = Blue, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                NotificationBell(st.notifs?.unread ?: 0) { go("notifications") }
            }
        }
        item {
            StaggerIn(0) {
                Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(Network.photoUrl(st.user?.photoUrl), 60.dp); Spacer(Modifier.width(12.dp))
                    Column {
                        Text("${greeting()},", color = Muted)
                        Text("${(h?.name ?: st.user?.fullName ?: "").substringBefore(" ")} 👋", style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }
        if (h == null) {
            item { Shimmer(Modifier.fillMaxWidth().height(110.dp)); Spacer(Modifier.height(12.dp)); Shimmer(Modifier.fillMaxWidth().height(160.dp)) }
        } else {
            item {
                AnimatedVisibility(h.banner != null) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(PrimaryGradient).bounceClick { go("placements") }
                        .padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Campaign, null, tint = Color.White, modifier = Modifier.pulse(1f, 1.15f))
                        Spacer(Modifier.width(10.dp))
                        Text(h.banner ?: "", color = Color.White, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Icon(Icons.Default.ChevronRight, null, tint = Color.White)
                    }
                }
            }
            val nextMeeting = st.meetings.filter { it.status == "Accepted" && (daysUntil(it.date) ?: -1) >= 0 }.minWithOrNull(compareBy({ it.date }, { it.time }))
            nextMeeting?.let { m ->
                item {
                    StaggerIn(0) {
                        Spacer(Modifier.height(10.dp))
                        GlassCard(Modifier.fillMaxWidth(), onClick = { go("meetings") }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(GreenSoft), Alignment.Center) { Icon(Icons.Default.EventAvailable, null, tint = Green) }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Next meeting · ${m.teacherName}", fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text("${prettyDate(m.date)} at ${prettyTime(m.time)}${m.cabin?.takeIf { it.isNotBlank() }?.let { " · Cabin $it" } ?: ""}", color = Muted, fontSize = 12.sp)
                                }
                                Icon(Icons.Default.ChevronRight, null, tint = Muted)
                            }
                        }
                    }
                }
            }
            item { SectionTitle("YOUR STATUS") }
            item {
                StaggerIn(1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatTile(Icons.Default.BusinessCenter, Blue, BlueSoft, h.drives, "Drives", Modifier.weight(1f)) { go("placements") }
                        StatTile(Icons.Default.CheckCircle, Purple, PurpleSoft, h.tasks, "Tasks", Modifier.weight(1f)) { go("tasks") }
                        StatTile(Icons.Default.CalendarMonth, Orange, OrangeSoft, h.deadlines, "Deadlines", Modifier.weight(1f)) { go("deadlines") }
                    }
                }
            }
            item {
                StaggerIn(2) {
                    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        QuickAction(Icons.Default.Checklist, "Tasks", Purple, PurpleSoft) { go("tasks") }
                        QuickAction(Icons.Default.PersonSearch, "Faculty", Blue, BlueSoft) { go("faculty") }
                        QuickAction(Icons.Default.FolderOpen, "Library", Orange, OrangeSoft) { go("documents") }
                        QuickAction(Icons.Default.EventAvailable, "Meetings", Green, GreenSoft) { go("meetings") }
                    }
                }
            }
            item { SectionTitle("LATEST NOTICES", if (st.notices.isNotEmpty()) "See all" else null) { go("notices") } }
            if (st.notices.isEmpty()) item { Text("No notices yet.", color = Muted, fontSize = 13.sp) }
            if (st.notices.isNotEmpty()) item { NoticePager(st.notices) { go("notices") } }
            item { SectionTitle("AI STUDY LAB") }
            item {
                StaggerIn(3) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LabTile(Icons.Default.Code, Purple, PurpleSoft, "Practice Zone", Modifier.weight(1f)) { go("practice") }
                        LabTile(Icons.Default.AutoAwesome, Green, GreenSoft, "Ask AI", Modifier.weight(1f)) { go("chat") }
                    }
                }
            }
            item { SectionTitle("DOCUMENT LIBRARY", if (st.docs.isNotEmpty()) "View all" else null) { go("documents") } }
            if (st.docs.isEmpty()) item { Text("No documents yet. Faculty can upload handbooks, slides and syllabi.", color = Muted, fontSize = 13.sp) }
            itemsIndexed(st.docs.take(3), key = { _, d -> "d" + d.id }) { i, d ->
                StaggerIn(i) { DocRow(d) { go("doc/${d.id}") } }
            }
        }
    }
}

@Composable
private fun QuickAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color, bg: Color, onClick: () -> Unit) {
    Column(Modifier.bounceClick(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(bg), Alignment.Center) { Icon(icon, label, tint = tint, modifier = Modifier.size(26.dp)) }
        Spacer(Modifier.height(6.dp)); Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun LabTile(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, bg: Color, text: String, modifier: Modifier, onClick: () -> Unit) {
    GlassCard(modifier, onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(bg), Alignment.Center) { Icon(icon, null, tint = tint) }
            Spacer(Modifier.width(8.dp)); Text(text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), fontSize = 13.sp)
            Icon(Icons.Default.ChevronRight, null, tint = Muted)
        }
    }
}

// ===================================================================== placements
@Composable
fun PlacementsScreen(vm: AppViewModel, st: UiState, openPlan: (String) -> Unit) {
    val student = st.user?.role == "student"
    var q by remember { mutableStateOf("") }
    var tab by remember { mutableIntStateOf(0) }
    val registered = st.drives.filter { it.registered }
    LazyColumn(Modifier.fillMaxSize().background(BgGradient), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 90.dp)) {
        item { TopBar("Placement drives") }
        if (student) item {
            SegmentedTabs(listOf("Drives", "Registered", "Prep plans"), tab, Modifier.padding(bottom = 14.dp)) { tab = it }
        }
        when (if (student) tab else 0) {
            0 -> {
                item {
                    OutlinedTextField(q, { q = it; vm.loadDrives(null, it) }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search drives...") },
                        leadingIcon = { Icon(Icons.Default.Search, null) }, shape = RoundedCornerShape(26.dp))
                    Spacer(Modifier.height(14.dp))
                }
                if (st.drives.isEmpty()) item { EmptyState(Icons.Default.BusinessCenter, "No drives found yet.\nNew drives from faculty will appear here.") }
                itemsIndexed(st.drives, key = { _, d -> d.id }) { i, d ->
                    StaggerIn(i) { DriveCard(vm, d, student, openPlan); Spacer(Modifier.height(14.dp)) }
                }
            }
            1 -> {
                if (registered.isEmpty()) item { EmptyState(Icons.Default.AssignmentTurnedIn, "You haven't registered for any drive yet.\nOpen the Drives tab to register.") }
                itemsIndexed(registered, key = { _, d -> "r" + d.id }) { i, d ->
                    val reg = st.registrations.firstOrNull { it.driveId == d.id }
                    StaggerIn(i) {
                        GlassCard(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CompanyLogo(d.company, 42); Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("${d.company} ${d.title}", fontWeight = FontWeight.Bold)
                                    Text(listOfNotNull(d.category, d.pkg?.let { "₹$it" }).joinToString(" · "), color = Muted, fontSize = 12.sp)
                                }
                                Chip(reg?.status ?: "Confirmed", bg = GreenSoft, fg = Green)
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column { Text("Applied on", color = Muted, fontSize = 11.sp); Text(reg?.appliedOn?.let(::prettyDate) ?: "-", fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
                                Column(horizontalAlignment = Alignment.End) { Text("Registration deadline", color = Muted, fontSize = 11.sp); Text(prettyDate(d.deadline), fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
                            }
                        }
                    }
                }
            }
            else -> {
                if (registered.isEmpty()) item { EmptyState(Icons.Default.TaskAlt, "Register for a drive and its preparation plan will appear here.") }
                itemsIndexed(registered, key = { _, d -> "p" + d.id }) { i, d ->
                    StaggerIn(i) {
                        GlassCard(Modifier.fillMaxWidth().padding(bottom = 12.dp), onClick = { openPlan(d.id) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CompanyLogo(d.company, 42); Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("${d.company} ${d.title}", fontWeight = FontWeight.Bold)
                                    Text(if (d.readiness >= 100) "Fully prepared" else "Preparation in progress", color = Muted, fontSize = 12.sp)
                                }
                                ProgressRing(d.readiness, 60.dp, 7.dp)
                            }
                            Spacer(Modifier.height(12.dp))
                            ProgressBar(d.readiness / 100f, Modifier.fillMaxWidth(), color = if (d.readiness >= 100) Green else Blue)
                            Spacer(Modifier.height(12.dp))
                            OutlineButton("Open prep plan", Modifier.fillMaxWidth()) { openPlan(d.id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DriveCard(vm: AppViewModel, d: Drive, student: Boolean, openPlan: (String) -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CompanyLogo(d.company, 42); Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("${d.company} ${d.title}", fontWeight = FontWeight.Bold)
                Text(listOfNotNull(d.category, d.by?.let { "Posted by $it" }).joinToString(" · "), color = Muted, fontSize = 12.sp)
            }
            if (student && d.eligible != null) Chip(if (d.eligible) "Eligible" else "Not eligible",
                bg = if (d.eligible) GreenSoft else Color(0xFFFFE8E8), fg = if (d.eligible) Green else Red)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column {
                Text("Package", color = Muted, fontSize = 11.sp); Text("₹${d.pkg ?: "-"}", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Deadline", color = Muted, fontSize = 11.sp); Text(d.deadline, fontWeight = FontWeight.SemiBold, color = if (d.open) Ink else Red)
            }
            if (student && d.registered) ProgressRing(d.readiness, 70.dp, 7.dp, "Readiness")
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("CGPA ${d.minCgpa}+"); if (d.departments.isNotEmpty()) Chip(d.departments.take(3).joinToString(" / "))
        }
        if (d.maxBacklogs != null || d.maxReappears != null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
            d.maxBacklogs?.let { Chip("Max backlogs $it", bg = OrangeSoft, fg = Orange) }
            d.maxReappears?.let { Chip("Max reappears $it", bg = OrangeSoft, fg = Orange) }
        }
        if (d.description.isNotBlank()) {
            var more by remember { mutableStateOf(false) }
            Text(d.description, color = Muted, fontSize = 12.sp, maxLines = if (more) 20 else 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp).clickable { more = !more }.animateContentSize())
        }
        if (student) {
            AnimatedVisibility(d.eligible == false && d.reasons.isNotEmpty()) {
                Column(Modifier.padding(top = 8.dp)) { d.reasons.forEach { Text("• $it", color = Red, fontSize = 12.sp) } }
            }
            Spacer(Modifier.height(10.dp))
            when {
                d.registered -> OutlineButton("Open prep plan", Modifier.fillMaxWidth()) { openPlan(d.id) }
                !d.open -> Text("Registration closed", color = Red, fontWeight = FontWeight.SemiBold)
                else -> GradientButton("Register", icon = Icons.Default.ArrowForward, enabled = d.eligible == true) { vm.registerDrive(d.id) }
            }
        }
    }
}

@Composable
fun PrepPlanScreen(vm: AppViewModel, st: UiState, driveId: String, onBack: () -> Unit) {
    LaunchedEffect(driveId) { vm.loadPlan(driveId) }
    val plan = st.plan
    Column(Modifier.fillMaxSize().background(BgGradient)) {
        TopBar("Preparation plan", onBack)
        if (plan == null) Shimmer(Modifier.padding(16.dp).fillMaxWidth().height(200.dp))
        else Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProgressRing(plan.readiness, 84.dp, 9.dp, "Readiness")
                    Spacer(Modifier.width(16.dp))
                    Column { Text("Tick topics as you finish them", fontWeight = FontWeight.SemiBold)
                        Text("${plan.topics.count { it.done }} of ${plan.topics.size} done", color = Muted, fontSize = 13.sp) }
                }
            }
            plan.topics.groupBy { it.week }.forEach { (week, topics) ->
                SectionTitle("Week $week")
                topics.forEachIndexed { i, t ->
                    StaggerIn(i) {
                        GlassCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = { vm.togglePlan(driveId, t.id) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(t.done, { vm.togglePlan(driveId, t.id) })
                                Text(t.topic, modifier = Modifier.weight(1f), color = if (t.done) Muted else Ink,
                                    textDecoration = if (t.done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)
                            }
                        }
                    }
                }
            }
        }
    }
}
