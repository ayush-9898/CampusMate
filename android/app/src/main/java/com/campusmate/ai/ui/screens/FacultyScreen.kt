package com.campusmate.ai.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campusmate.ai.data.*
import com.campusmate.ai.ui.components.*
import com.campusmate.ai.ui.theme.*

/** Faculty-only: publish documents, notices and placement drives. */
@Composable
fun FacultyPublishScreen(vm: AppViewModel, st: UiState, onBack: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().background(BgGradient).imePadding()) {
        TopBar("Publish", onBack)
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Document", "Notice", "Drive").forEachIndexed { i, l -> Chip(l, selected = tab == i) { tab = i } }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
            when (tab) {
                0 -> DocForm(vm, st)
                1 -> NoticeForm(vm, st)
                else -> DriveForm(vm, st)
            }
        }
        Box { ErrorBanner(st.error) { vm.clearMessages() }; InfoBanner(st.info) { vm.clearMessages() } }
    }
}

@Composable
private fun DocForm(vm: AppViewModel, st: UiState) {
    var title by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("study_material") }
    var audience by remember { mutableStateOf("all") }
    var uri by remember { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri = it }
    GlassCard(Modifier.fillMaxWidth()) {
        Text("Upload a document or study material", style = MaterialTheme.typography.titleMedium)
        Text("PDF, PowerPoint (.pptx) or text, up to 15 MB", color = Muted, fontSize = 12.sp)
        Field(title, { title = it }, "Title")
        Text("Type", color = Muted)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("study_material", "syllabus", "policy", "handbook", "circular", "placement_notice", "job_description").forEach {
                Chip(it.replace('_', ' '), selected = type == it) { type = it }
            }
        }
        Text("Visible to", color = Muted, modifier = Modifier.padding(top = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("all", "student", "teacher").forEach { Chip(it, selected = audience == it) { audience = it } } }
        Spacer(Modifier.height(10.dp))
        OutlineButton(if (uri == null) "Choose PDF / PPT / text file" else "File selected ✓", Modifier.fillMaxWidth()) { picker.launch(DOC_MIMES) }
        Spacer(Modifier.height(10.dp))
        GradientButton("Publish", icon = Icons.Default.Upload, enabled = uri != null && title.isNotBlank(), loading = st.busy) {
            vm.publishDoc(uri!!, title.trim(), type, audience); title = ""; uri = null
        }
    }
}

@Composable
private fun NoticeForm(vm: AppViewModel, st: UiState) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var deadline by remember { mutableStateOf("") }
    GlassCard(Modifier.fillMaxWidth()) {
        Text("Post a notice", style = MaterialTheme.typography.titleMedium)
        Field(title, { title = it }, "Title")
        Field(body, { body = it }, "Details (e.g. \"Submit the semester fee\")", lines = 5)
        DateField(deadline, { deadline = it }, "Deadline (optional, used for student tasks)", clearable = true)
        GradientButton("Publish notice", icon = Icons.Default.Campaign, enabled = title.isNotBlank(), loading = st.busy) {
            vm.publishNotice(title.trim(), body.trim(), deadline.ifBlank { null }); title = ""; body = ""; deadline = ""
        }
    }
}

@Composable
private fun DriveForm(vm: AppViewModel, st: UiState) {
    var company by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("Campus Drive") }
    var pkg by remember { mutableStateOf("") }
    var deadline by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("IT") }
    var cgpa by remember { mutableStateOf("7.0") }
    var backlogs by remember { mutableStateOf("0") }
    var depts by remember { mutableStateOf("CSE, IT") }
    var year by remember { mutableStateOf("") }
    var syllabus by remember { mutableStateOf("") }
    var reappears by remember { mutableStateOf("0") }
    var desc by remember { mutableStateOf("") }
    val dateOk = Regex("\\d{4}-\\d{2}-\\d{2}").matches(deadline)
    fun list(s: String) = s.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    GlassCard(Modifier.fillMaxWidth()) {
        Text("Create placement drive", style = MaterialTheme.typography.titleMedium)
        Field(company, { company = it }, "Company"); Field(title, { title = it }, "Role / drive title")
        Field(pkg, { pkg = it }, "Package (e.g. 8 - 12 LPA)")
        DateField(deadline, { deadline = it }, "Registration deadline")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) { listOf("IT", "Core", "Analytics", "Other").forEach { Chip(it, selected = cat == it) { cat = it } } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(cgpa, { cgpa = it }, "Min CGPA", Modifier.weight(1f), keyboard = KeyboardType.Decimal)
            Field(backlogs, { backlogs = it.filter(Char::isDigit) }, "Max backlogs", Modifier.weight(1f), keyboard = KeyboardType.Number)
        }
        Field(reappears, { reappears = it.filter(Char::isDigit) }, "Max reappears allowed", keyboard = KeyboardType.Number)
        Field(desc, { desc = it }, "Drive description (role, rounds, location, bond...)", lines = 4)
        Field(depts, { depts = it }, "Allowed departments (comma separated)")
        Field(year, { year = it.filter(Char::isDigit) }, "Passing year (optional)", keyboard = KeyboardType.Number)
        Field(syllabus, { syllabus = it }, "Test syllabus topics (comma separated)")
        GradientButton("Publish drive", icon = Icons.Default.Send, enabled = company.isNotBlank() && dateOk && cgpa.toDoubleOrNull() != null, loading = st.busy) {
            vm.publishDrive(DriveBody(company.trim(), title.trim(), pkg.trim(), deadline, cat, cgpa.toDouble(), backlogs.toIntOrNull() ?: 0,
                list(depts), year.toIntOrNull(), list(syllabus), desc.trim(), reappears.toIntOrNull() ?: 0))
            company = ""; pkg = ""; deadline = ""; desc = ""
        }
    }
}
