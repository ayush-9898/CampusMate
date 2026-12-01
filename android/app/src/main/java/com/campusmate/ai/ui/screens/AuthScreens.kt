package com.campusmate.ai.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campusmate.ai.data.*
import com.campusmate.ai.ui.components.*
import com.campusmate.ai.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun RoleToggle(role: String, onChange: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(BlueSoft).padding(4.dp)) {
        listOf("student" to "Student", "teacher" to "Faculty").forEach { (r, label) ->
            val sel = role == r
            val bg by animateColorAsState(if (sel) Blue else Color.Transparent, label = "rt")
            val fg by animateColorAsState(if (sel) Color.White else Blue, label = "rtf")
            Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(bg).bounceClick { onChange(r) }.padding(10.dp), Alignment.Center) {
                Text(label, color = fg, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun AuthScreen(vm: AppViewModel, st: UiState) {
    var register by remember { mutableStateOf(false) }
    var forgot by remember { mutableStateOf(false) }
    var role by remember { mutableStateOf("student") }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val emailErr = if (submitted) Validate.email(email) else null
    val pwErr = if (submitted && register) Validate.password(pw) else if (submitted && pw.isBlank()) "Enter your password" else null
    val nameErr = if (submitted && register && name.isBlank()) "Enter your name" else null

    Box(Modifier.fillMaxSize().background(BgGradient)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().imePadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(24.dp))
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.campusmate.ai.R.drawable.app_logo), "CampusMate AI",
                Modifier.size(92.dp).clip(androidx.compose.foundation.shape.CircleShape).floating())
            Spacer(Modifier.height(14.dp))
            Text("CampusMate AI", style = MaterialTheme.typography.titleLarge, color = BlueDark)
            Text("Your campus companion & placement coach", color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(22.dp))

            GlassCard(Modifier.fillMaxWidth()) {
                AnimatedContent(if (forgot) "forgot" else if (register) "register" else "login", label = "authmode",
                    transitionSpec = { (fadeIn(tween(250)) + slideInVertically { it / 8 }) togetherWith fadeOut(tween(150)) }) { mode ->
                    Column {
                        Text(when (mode) { "forgot" -> "Reset password"; "register" -> "Create account"; else -> "Welcome back" },
                            style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(10.dp))
                        if (mode == "register") {
                            RoleToggle(role) { role = it }; Spacer(Modifier.height(10.dp))
                            Field(name, { name = it }, "Full name", error = nameErr, leading = Icons.Default.Person)
                        }
                        Field(email, { email = it }, "Email", error = emailErr, keyboard = KeyboardType.Email, leading = Icons.Default.Email)
                        if (mode != "forgot") Field(pw, { pw = it }, "Password", error = pwErr, password = true, leading = Icons.Default.Lock)
                        if (mode == "register") Text("Min 6 chars, 1 uppercase letter, 1 special symbol", color = Muted, fontSize = 11.sp)
                        Spacer(Modifier.height(12.dp))
                        GradientButton(when (mode) { "forgot" -> "Send reset"; "register" -> "Create account"; else -> "Sign in" },
                            loading = st.busy) {
                            submitted = true
                            val ok = Validate.email(email) == null && when (mode) {
                                "forgot" -> true
                                "register" -> name.isNotBlank() && Validate.password(pw) == null
                                else -> pw.isNotBlank()
                            }
                            if (ok) when (mode) { "forgot" -> vm.reset(email); "register" -> vm.register(email, pw, name, role); else -> vm.login(email, pw) }
                        }
                        if (mode == "login") Text("Forgot password?", color = Blue, fontSize = 12.sp,
                            modifier = Modifier.align(Alignment.End).padding(top = 8.dp).clickable { forgot = true; submitted = false })
                    }
                }
            }

            if (!forgot) {
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HorizontalDivider(Modifier.weight(1f)); Text("  or  ", color = Muted, fontSize = 12.sp); HorizontalDivider(Modifier.weight(1f))
                }
                Spacer(Modifier.height(16.dp))
                // ---- Google login
                Row(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp)).background(Color.White)
                    .border(1.dp, Color(0xFFDADCE0), RoundedCornerShape(26.dp)).bounceClick(!st.busy) {
                        scope.launch {
                            try {
                                val token = GoogleSignIn.getFirebaseIdToken(ctx)
                                vm.googleLogin(token, role)
                            } catch (e: androidx.credentials.exceptions.GetCredentialCancellationException) {
                                // user dismissed the account picker
                            } catch (e: GoogleSignIn.NotConfigured) { vm.showError(e.message ?: "Google sign-in not configured")
                            } catch (e: Exception) { vm.showError(GoogleSignIn.friendlyError(e)) }
                        }
                    }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Text("G", color = Color(0xFF4285F4), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Spacer(Modifier.width(10.dp))
                    Text("Continue with Google", color = Color(0xFF3C4043), fontWeight = FontWeight.Medium)
                }
                Text(if (register) "Signing up with Google uses the role selected above." else "New Google accounts join as ${if (role == "student") "Student" else "Faculty"}.",
                    color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            }

            Spacer(Modifier.height(16.dp))
            Text(
                when { forgot -> "Back to sign in"; register -> "Already have an account? Sign in"; else -> "New here? Create an account" },
                color = Blue, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { if (forgot) forgot = false else register = !register; submitted = false },
            )
        }
        Box(Modifier.align(Alignment.TopCenter)) {
            ErrorBanner(st.error) { vm.clearMessages() }; InfoBanner(st.info) { vm.clearMessages() }
        }
    }
}

/** First-time onboarding gate: shown while is_profile_completed == false. */
@Composable
fun ProfileCreationScreen(vm: AppViewModel, st: UiState) {
    val u = st.user ?: return
    val student = u.role == "student"
    var name by remember { mutableStateOf(u.fullName ?: "") }
    var phone by remember { mutableStateOf(u.phone ?: "") }
    var dept by remember { mutableStateOf(u.department ?: "") }
    var regNo by remember { mutableStateOf(u.regNo ?: "") }
    var uni by remember { mutableStateOf(u.university ?: "") }
    var degree by remember { mutableStateOf(u.degree ?: "B.Tech") }
    var year by remember { mutableStateOf(u.graduationYear?.toString() ?: "") }
    var cgpa by remember { mutableStateOf(u.cgpa?.toString() ?: "") }
    var backlogs by remember { mutableStateOf((u.backlogs ?: 0).toString()) }
    var skills by remember { mutableStateOf(u.skills?.joinToString(", ") ?: "") }
    var github by remember { mutableStateOf(u.github ?: "") }
    var empId by remember { mutableStateOf(u.employeeId ?: "") }
    var designation by remember { mutableStateOf(u.designation ?: "") }
    var iemail by remember { mutableStateOf(u.institutionalEmail ?: "") }
    var subjects by remember { mutableStateOf(u.subjects?.joinToString(", ") ?: "") }
    var reappears by remember { mutableStateOf((u.reappears ?: 0).toString()) }
    var experience by remember { mutableStateOf(u.experienceYears?.toString() ?: "") }
    var cabin by remember { mutableStateOf(u.cabin ?: "") }
    var tried by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let { vm.uploadPhoto(it) } }
    val required = if (student) listOf(name, phone, dept, regNo, uni, year, cgpa) else listOf(name, phone, dept, empId, designation, iemail)
    fun req(v: String) = if (tried && v.isBlank()) "Required" else null

    Box(Modifier.fillMaxSize().background(BgGradient)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().imePadding().padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Complete your profile", style = MaterialTheme.typography.titleLarge)
                    Text("One quick step before you start", color = Muted, fontSize = 13.sp)
                }
                Avatar(Network.photoUrl(u.photoUrl), 76.dp, badge = true) { picker.launch("image/*") }
            }
            Spacer(Modifier.height(14.dp))
            StaggerIn(0) { GlassCard(Modifier.fillMaxWidth()) {
                Text("Personal", style = MaterialTheme.typography.titleMedium)
                Field(name, { name = it }, "Full name", error = req(name))
                Field(phone, { phone = it }, "Phone (10 digits)", keyboard = KeyboardType.Phone,
                    error = if (tried) Validate.phone(phone) else null)
                Field(dept, { dept = it }, "Department (e.g. CSE)", error = req(dept))
                if (student) Field(regNo, { regNo = it }, "Registration number", error = req(regNo))
                else Field(empId, { empId = it }, "Employee ID", error = req(empId))
            } }
            Spacer(Modifier.height(12.dp))
            StaggerIn(1) { GlassCard(Modifier.fillMaxWidth()) {
                if (student) {
                    Text("Academic record", style = MaterialTheme.typography.titleMedium)
                    Field(uni, { uni = it }, "University", error = req(uni))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                        listOf("B.Tech", "BCA", "MCA", "M.Tech", "MBA").forEach { Chip(it, selected = degree == it) { degree = it } }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field(year, { year = it.filter(Char::isDigit) }, "Grad. year", Modifier.weight(1f), req(year), keyboard = KeyboardType.Number)
                        Field(cgpa, { cgpa = it }, "CGPA", Modifier.weight(1f),
                            if (tried && (cgpa.toDoubleOrNull()?.let { it in 0.0..10.0 } != true)) "0 - 10" else null, keyboard = KeyboardType.Decimal)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field(backlogs, { backlogs = it.filter(Char::isDigit) }, "Active backlogs", Modifier.weight(1f), keyboard = KeyboardType.Number)
                        Field(reappears, { reappears = it.filter(Char::isDigit) }, "Reappears", Modifier.weight(1f), keyboard = KeyboardType.Number)
                    }
                    Field(skills, { skills = it }, "Skills (comma separated)")
                    Field(github, { github = it }, "GitHub username")
                } else {
                    Text("Professional record", style = MaterialTheme.typography.titleMedium)
                    Field(designation, { designation = it }, "Designation", error = req(designation))
                    Field(iemail, { iemail = it }, "Institutional email", keyboard = KeyboardType.Email,
                        error = if (tried) Validate.email(iemail) else null)
                    Field(experience, { experience = it.filter(Char::isDigit).take(2) }, "Years of experience", keyboard = KeyboardType.Number)
                    Field(cabin, { cabin = it }, "Cabin no. (e.g. 33-201 cabin 2)", leading = Icons.Default.Place)
                    Field(subjects, { subjects = it }, "Subjects taught (comma separated)")
                }
            } }
            Spacer(Modifier.height(16.dp))
            GradientButton("Finish setup", icon = Icons.Default.ArrowForward, loading = st.busy) {
                tried = true
                val valid = required.all { it.isNotBlank() } && Validate.phone(phone) == null &&
                    (if (student) cgpa.toDoubleOrNull()?.let { it in 0.0..10.0 } == true else Validate.email(iemail) == null)
                if (!valid) return@GradientButton
                fun list(s: String) = s.split(",").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { null }
                vm.saveProfile(
                    if (student) PatchBody(fullName = name.trim(), phone = Validate.normalizePhone(phone), department = dept.trim(),
                        regNo = regNo.trim(), university = uni.trim(), degree = degree, graduationYear = year.toIntOrNull(),
                        cgpa = cgpa.toDouble(), backlogs = backlogs.toIntOrNull() ?: 0, reappears = reappears.toIntOrNull() ?: 0, skills = list(skills), github = github.ifBlank { null })
                    else PatchBody(fullName = name.trim(), phone = Validate.normalizePhone(phone), department = dept.trim(),
                        employeeId = empId.trim(), designation = designation.trim(), institutionalEmail = iemail.trim(), subjects = list(subjects),
                        experienceYears = experience.toIntOrNull() ?: 0, cabin = cabin.trim().ifBlank { null })
                )
            }
            Spacer(Modifier.height(24.dp))
        }
        Box(Modifier.align(Alignment.TopCenter)) { ErrorBanner(st.error) { vm.clearMessages() } }
    }
}
