package com.campusmate.ai

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import com.campusmate.ai.data.*
import com.campusmate.ai.ui.components.*
import com.campusmate.ai.ui.screens.*
import com.campusmate.ai.ui.theme.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CampusMateTheme {
                val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
                LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) perm.launch(Manifest.permission.POST_NOTIFICATIONS) }
                Root()
            }
        }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

@Composable
fun Root(vm: AppViewModel = viewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AnimatedContent(st.gate, label = "gate", transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(200)) }) { gate ->
            when (gate) {
                Gate.Loading -> Box(Modifier.fillMaxSize().background(BgGradient), Alignment.Center) {
                    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.app_logo), "CampusMate AI",
                        Modifier.size(96.dp).clip(androidx.compose.foundation.shape.CircleShape).pulse(1f, 1.12f))
                }
                Gate.SignedOut -> AuthScreen(vm, st)
                Gate.Onboarding -> ProfileCreationScreen(vm, st)
                Gate.Main -> MainShell(vm, st)
            }
        }
    }
}

@Composable
private fun MainShell(vm: AppViewModel, st: UiState) {
    val nav = rememberNavController()
    val student = st.user?.role == "student"
    val tabs = buildList {
        add(Tab("home", "Home", Icons.Default.Home))
        add(Tab("placements", "Placements", Icons.Default.EmojiEvents))
        add(Tab("ailab", "AI Lab", Icons.Default.AutoAwesome))
        add(Tab("rooms", "Rooms", Icons.Default.Forum))
        add(Tab("profile", "Profile", Icons.Default.Person))
    }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBar = route in tabs.map { it.route }
    fun go(r: String) = nav.navigate(r) { launchSingleTop = true; if (r in tabs.map { it.route }) { popUpTo("home"); restoreState = true } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            AnimatedVisibility(showBar, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    tabs.forEach { t ->
                        val sel = route == t.route
                        NavigationBarItem(sel, { go(t.route) }, alwaysShowLabel = true,
                            label = { Text(t.label, maxLines = 1, softWrap = false, fontSize = 10.5.sp, overflow = androidx.compose.ui.text.style.TextOverflow.Visible) },
                            icon = {
                                BadgedBox({ if (t.route == "home" && (st.notifs?.unread ?: 0) > 0) Badge { Text("${st.notifs?.unread}") } }) {
                                    val sc by animateFloatAsState(if (sel) 1.2f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow), label = "tab")
                                    Icon(t.icon, t.label, Modifier.scale(sc))
                                }
                            })
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(bottom = pad.calculateBottomPadding())) {
            NavHost(nav, "home",
                enterTransition = { slideInHorizontally(spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow)) { it / 5 } + fadeIn(tween(320)) + scaleIn(tween(320), 0.96f) },
                exitTransition = { fadeOut(tween(180)) },
                popEnterTransition = { fadeIn(tween(250)) },
                popExitTransition = { slideOutHorizontally(tween(280)) { it / 6 } + fadeOut(tween(250)) }) {
                composable("home") { if (student) HomeScreen(vm, st, ::go) else FacultyHome(st, ::go) }
                composable("placements") { PlacementsScreen(vm, st) { id -> nav.navigate("plan/$id") } }
                composable("ailab") { AiLabScreen(st, ::go) }
                composable("notices") { NoticesScreen(vm, st) { nav.popBackStack() } }
                composable("faculty") { FacultyDirectoryScreen(vm, st, { nav.popBackStack() }) { nav.navigate("meetings") } }
                composable("meetings") { MeetingsScreen(vm, st) { nav.popBackStack() } }
                composable("deadlines") { DeadlinesScreen(vm, st, { nav.popBackStack() }, ::go) }
                composable("doc/{id}") { e -> DocReaderScreen(vm, st, e.arguments?.getString("id") ?: "") { nav.popBackStack() } }
                composable("rooms") { RoomsScreen(vm, st) }
                composable("profile") { ProfileScreen(vm, st) { nav.navigate("editprofile") } }
                composable("chat") { ChatScreen(vm, st) { nav.popBackStack() } }
                composable("practice") { PracticeScreen(vm, st) { nav.popBackStack() } }
                composable("documents") { DocumentsScreen(st, { nav.popBackStack() }) { id -> nav.navigate("doc/$id") } }
                composable("tasks") { TasksScreen(vm, st, { nav.popBackStack() }) { nav.navigate("notifications") } }
                composable("notifications") { NotificationsScreen(vm, st) { nav.popBackStack() } }
                composable("publish") { FacultyPublishScreen(vm, st) { nav.popBackStack() } }
                composable("editprofile") { EditProfileScreen(vm, st) { nav.popBackStack() } }
                composable("plan/{id}") { e -> PrepPlanScreen(vm, st, e.arguments?.getString("id") ?: "") { nav.popBackStack() } }
            }
            Box(Modifier.align(Alignment.TopCenter)) {
                ErrorBanner(st.error) { vm.clearMessages() }; InfoBanner(st.info) { vm.clearMessages() }
            }
        }
    }
}

@Composable
private fun FacultyHome(st: UiState, go: (String) -> Unit) {
    Column(Modifier.fillMaxSize().background(BgGradient).padding(16.dp)) {
        TopBar("Faculty dashboard") { NotificationBell(st.notifs?.unread ?: 0) { go("notifications") } }
        StaggerIn(0) { GlassCard(Modifier.fillMaxWidth()) {
            Text("Welcome, ${st.user?.fullName ?: "Professor"}", style = MaterialTheme.typography.titleMedium)
            Text("Publish documents, notices and placement drives. Students are notified instantly.", color = Muted)
            Spacer(Modifier.height(10.dp))
            GradientButton("Publish something", icon = Icons.Default.Upload) { go("publish") }
        } }
        Spacer(Modifier.height(12.dp))
        StaggerIn(1) { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile(Icons.Default.Description, Blue, BlueSoft, st.docs.size, "Documents", Modifier.weight(1f)) { go("documents") }
            StatTile(Icons.Default.BusinessCenter, Purple, PurpleSoft, st.drives.size, "Drives", Modifier.weight(1f)) { go("placements") }
            StatTile(Icons.Default.Campaign, Green, GreenSoft, st.notices.size, "Notices", Modifier.weight(1f)) { go("notices") }
        } }
        Spacer(Modifier.height(12.dp))
        StaggerIn(2) {
            val waiting = st.meetings.count { it.status == "Pending" }
            GlassCard(Modifier.fillMaxWidth(), onClick = { go("meetings") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.EventAvailable, null, tint = Orange); Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Meeting requests", style = MaterialTheme.typography.titleMedium)
                        Text(if (waiting > 0) "$waiting waiting for your reply" else "Students can request time from the Faculty tab", color = Muted)
                    }
                    if (waiting > 0) Chip("$waiting", bg = OrangeSoft, fg = Orange)
                }
            }
        }
    }
}
