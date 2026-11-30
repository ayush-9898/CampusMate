package com.campusmate.ai.ui.screens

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campusmate.ai.data.*
import com.campusmate.ai.ui.components.*
import com.campusmate.ai.ui.theme.*

/** "AI Lab" tab: entry cards for Ask AI, Practice Zone and the document library. */
@Composable
fun AiLabScreen(st: UiState, go: (String) -> Unit) {
    Column(Modifier.fillMaxSize().background(BgGradient).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 90.dp)) {
        TopBar("AI Lab")
        StaggerIn(0) { LabCard(Icons.Default.AutoAwesome, Green, GreenSoft, "Ask CampusMate AI",
            "Answers grounded in official university documents, with page citations.") { go("chat") } }
        Spacer(Modifier.height(12.dp))
        StaggerIn(1) { LabCard(Icons.Default.Code, Purple, PurpleSoft, "Practice zone",
            "Generate quizzes from your syllabus PDFs and find weak topics.") { go("practice") } }
        Spacer(Modifier.height(12.dp))
        StaggerIn(2) { LabCard(Icons.Default.FolderOpen, Blue, BlueSoft, "Document library",
            "${st.docs.size} official documents available to you.") { go("documents") } }
        SectionTitle("Recent documents")
        if (st.docs.isEmpty()) EmptyState(Icons.Default.Description, "No documents yet.\nFaculty can upload handbooks, notices and syllabi.")
        st.docs.take(4).forEach { DocRow(it) }
    }
}

@Composable
private fun LabCard(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, bg: Color, title: String, sub: String, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(bg).floating(3f), Alignment.Center) { Icon(icon, null, tint = tint, modifier = Modifier.size(28.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.Bold); Text(sub, color = Muted, fontSize = 12.sp) }
            Icon(Icons.Default.ChevronRight, null, tint = Muted)
        }
    }
}

@Composable
fun DocRow(d: Doc) {
    GlassCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Description, null, tint = Blue); Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) { Text(d.title, fontWeight = FontWeight.SemiBold); Text("${d.docType.replace('_', ' ')} · ${d.pages} pages", color = Muted, fontSize = 12.sp) }
        }
    }
}

@Composable
fun DocumentsScreen(st: UiState, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(BgGradient)) {
        TopBar("Documents", onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            if (st.docs.isEmpty()) item { EmptyState(Icons.Default.Description, "No documents yet.") }
            itemsIndexed(st.docs) { i, d -> StaggerIn(i) { DocRow(d) } }
        }
    }
}

// ===================================================================== chat
@Composable
fun ChatScreen(vm: AppViewModel, st: UiState, onBack: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(st.chat.size, st.thinking) { if (st.chat.isNotEmpty()) list.animateScrollToItem(st.chat.size + 1) }
    Column(Modifier.fillMaxSize().background(BgGradient).imePadding()) {
        TopBar("Ask CampusMate AI", onBack) { IconButton({ vm.newChat() }) { Icon(Icons.Default.AddComment, "New chat", tint = Blue) } }
        Row(Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(50)).background(GreenSoft).padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.VerifiedUser, null, tint = Green, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(5.dp))
            Text("Grounded in university documents", color = Green, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (st.chat.isEmpty()) item {
                EmptyState(Icons.Default.SmartToy, "Ask about placement rules, exams, fees or any campus policy.\nEvery answer cites its source page.")
            }
            itemsIndexed(st.chat) { _, m -> Bubble(m) }
            if (st.thinking) item { Row { Avatar(null, 30.dp); Spacer(Modifier.width(8.dp)); GlassCard { TypingDots() } } }
            if (st.followups.isNotEmpty() && !st.thinking) item {
                Text("Suggested follow-ups:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    st.followups.forEach { f -> Box(Modifier.clip(RoundedCornerShape(50)).background(Color.White).bounceClick { vm.ask(f) }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Text(f, color = Blue, fontSize = 12.sp) } }
                }
            }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text("Ask a question...") }, shape = RoundedCornerShape(26.dp), maxLines = 3)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(52.dp).clip(CircleShape).background(PrimaryGradient).bounceClick(text.isNotBlank() && !st.thinking) { vm.ask(text.trim()); text = "" }, Alignment.Center) {
                Icon(Icons.Default.Send, "Send", tint = Color.White)
            }
        }
    }
}

@Composable
private fun Bubble(m: ChatMsg) {
    val user = m.role == "user"
    StaggerIn {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Top) {
            if (!user) { Box(Modifier.size(30.dp).clip(CircleShape).background(BlueSoft), Alignment.Center) { Icon(Icons.Default.SmartToy, null, tint = Blue, modifier = Modifier.size(18.dp)) }; Spacer(Modifier.width(8.dp)) }
            Column(Modifier.widthIn(max = 290.dp).clip(RoundedCornerShape(18.dp)).background(if (user) Blue else Color.White).padding(12.dp)) {
                Text(m.text, color = if (user) Color.White else Ink, fontSize = 14.sp)
                m.sources?.forEach { s ->
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(BlueSoft).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Description, null, tint = Blue, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text("${s.title} - Page ${s.page}", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

// ===================================================================== practice
@Composable
fun PracticeScreen(vm: AppViewModel, st: UiState, onBack: () -> Unit) {
    val quiz = st.quiz
    Column(Modifier.fillMaxSize().background(BgGradient)) {
        TopBar("Practice zone", onBack = { if (quiz != null) vm.closeQuiz() else onBack() })
        AnimatedContent(Triple(quiz?.id, st.attempt != null, 0), label = "practice") { (_, graded, _) ->
            when {
                quiz == null -> PracticeHome(vm, st)
                graded -> ResultView(vm, st)
                else -> QuizView(vm, quiz)
            }
        }
    }
}

@Composable
private fun PracticeHome(vm: AppViewModel, st: UiState) {
    var diff by remember { mutableStateOf("Medium") }
    var n by remember { mutableIntStateOf(5) }
    var docId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(st.docs) { if (docId == null || st.docs.none { it.id == docId }) docId = st.docs.firstOrNull()?.id }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.uploadPersonalDoc(it) { doc -> docId = doc.id } }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = 80.dp)) {
        GlassCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(PurpleSoft).floating(3f), Alignment.Center) { Icon(Icons.Default.Code, null, tint = Purple) }
                Spacer(Modifier.width(12.dp))
                Column { Text("Document-grounded quiz", fontWeight = FontWeight.Bold); Chip(diff, bg = OrangeSoft, fg = Orange) }
            }
            Spacer(Modifier.height(10.dp))
            Text("Source document", color = Muted, fontSize = 12.sp)
            if (st.docs.isEmpty()) Text("No documents yet. Upload your own PDF or text file below.", color = Red, fontSize = 13.sp)
            st.docs.forEach { d ->
                Row(Modifier.fillMaxWidth().clickable { docId = d.id }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(docId == d.id, { docId = d.id })
                    Column(Modifier.weight(1f)) {
                        Text(d.title, fontSize = 13.sp)
                        Text(if (d.isPersonal) "Your upload · ${d.pages} pages" else "${d.docType.replace('_', ' ')} · ${d.pages} pages", color = Muted, fontSize = 11.sp)
                    }
                    if (d.isPersonal) IconButton({ vm.deleteDoc(d.id) }) { Icon(Icons.Default.Delete, "Delete upload", tint = Muted) }
                }
            }
            Spacer(Modifier.height(6.dp))
            OutlineButton(if (st.busy) "Uploading..." else "Upload PDF or text file", Modifier.fillMaxWidth()) {
                if (!st.busy) picker.launch(arrayOf("application/pdf", "text/plain"))
            }
            Text("Your uploads are private to you.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            Text("Difficulty", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Easy", "Medium", "Hard").forEach { Chip(it, selected = diff == it) { diff = it } } }
            Text("Questions: $n", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
            Slider(n.toFloat(), { n = it.toInt() }, valueRange = 3f..15f, steps = 11)
            GradientButton("Start practice", icon = Icons.Default.PlayArrow, enabled = docId != null, loading = st.busy) { vm.startQuiz(docId!!, n, diff) }
        }
        SectionTitle("Your progress")
        GlassCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressRing(st.avgScore, 80.dp, 9.dp, "Average"); Spacer(Modifier.width(16.dp))
                Column {
                    Text("Weak topics", fontWeight = FontWeight.Bold, color = Orange)
                    if (st.weak.isEmpty()) Text("Take a quiz to find them.", color = Muted, fontSize = 12.sp)
                    st.weak.take(3).forEach { Text("${it.topic} · review page ${it.page}", fontSize = 12.sp) }
                }
            }
        }
    }
}

@Composable
private fun QuizView(vm: AppViewModel, quiz: Quiz) {
    val answers = remember(quiz.id) { mutableStateMapOf<String, Int>() }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = 80.dp)) {
        Text("${quiz.title} · ${quiz.difficulty}", color = Muted, fontSize = 12.sp)
        ProgressBar(answers.size / quiz.questions.size.toFloat(), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        quiz.questions.forEachIndexed { qi, q ->
            StaggerIn(qi) {
                GlassCard(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    Text("Q${qi + 1}. ${q.q}", fontWeight = FontWeight.SemiBold)
                    q.options.forEachIndexed { oi, o ->
                        val sel = answers[q.id] == oi
                        val bg by animateColorAsState(if (sel) BlueSoft else Color.Transparent, label = "opt")
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).background(bg).bounceClick { answers[q.id] = oi }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(sel, null); Spacer(Modifier.width(8.dp)); Text(o, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        GradientButton("Submit answers", enabled = answers.isNotEmpty()) { vm.submitQuiz(answers.toMap()) }
    }
}

@Composable
private fun ResultView(vm: AppViewModel, st: UiState) {
    val a = st.attempt ?: return
    val quiz = st.quiz ?: return
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = 80.dp)) {
        GlassCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressRing(a.percent, 96.dp, 10.dp, "Score"); Spacer(Modifier.width(16.dp))
                Column { Text("${a.score} / ${a.total} correct", style = MaterialTheme.typography.titleMedium)
                    a.weak.forEach { Text("Review ${it.topic} · page ${it.page}", color = Orange, fontSize = 12.sp) } }
            }
        }
        a.results.forEachIndexed { i, r ->
            val q = quiz.questions.getOrNull(i) ?: return@forEachIndexed
            StaggerIn(i) {
                GlassCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (r.correct) Icons.Default.CheckCircle else Icons.Default.Cancel, null, tint = if (r.correct) Green else Red)
                        Spacer(Modifier.width(6.dp)); Text("Q${i + 1}. ${q.q}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                    Text("Answer: ${q.options.getOrNull(r.answer) ?: "-"}", color = Green, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    Text("${r.explanation} (page ${r.page})", color = Muted, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        GradientButton("Back to practice zone") { vm.closeQuiz() }
    }
}
