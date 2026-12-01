package com.campusmate.ai.data

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

// Client-side mirrors of the server validators (server remains the source of truth).
object Validate {
    private val EMAIL = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val SPECIAL = Regex("[!@#\$%^&*()_+\\-=\\[\\]{};':\"\\\\|,.<>/?`~]")
    fun email(v: String) = if (EMAIL.matches(v.trim())) null else "Enter a valid email address"
    fun password(v: String) = when {
        v.length < 6 -> "At least 6 characters"
        !v.any { it in 'A'..'Z' } -> "Add an uppercase letter"
        !SPECIAL.containsMatchIn(v) -> "Add a special symbol (!@#\$%...)"
        else -> null
    }
    fun phone(v: String): String? {
        val d = v.replace(" ", "").replace("-", "").removePrefix("+91")
        return if (d.length == 10 && d.all { it.isDigit() }) null else "Phone must be exactly 10 digits"
    }
    fun normalizePhone(v: String) = v.replace(" ", "").replace("-", "").removePrefix("+91")
}

const val PPTX_MIME = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
/** Mime types the document pickers offer: PDF, plain text and PowerPoint (.pptx). */
val DOC_MIMES = arrayOf("application/pdf", "text/plain", PPTX_MIME)

enum class Gate { Loading, SignedOut, Onboarding, Main }

data class UiState(
    val gate: Gate = Gate.Loading,
    val user: User? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val info: String? = null,
    val home: Home? = null,
    val notifs: Notifs? = null,
    val drives: List<Drive> = emptyList(),
    val registrations: List<Registration> = emptyList(),
    val plan: Plan? = null,
    val docs: List<Doc> = emptyList(),
    val notices: List<Notice> = emptyList(),
    val docText: DocText? = null,
    val teachers: List<Teacher> = emptyList(),
    val meetings: List<Meeting> = emptyList(),
    val deadlines: List<DeadlineItem> = emptyList(),
    val chatSessions: List<ChatSession> = emptyList(),
    val chatDocId: String? = null,
    val chatDocTitle: String? = null,
    val docLoading: Boolean = false,
    val tasks: Tasks? = null,
    val proposals: List<Proposal> = emptyList(),
    val weak: List<WeakTopic> = emptyList(),
    val avgScore: Int = 0,
    val rooms: List<Room> = emptyList(),
    val roomMessages: List<RoomMsg> = emptyList(),
    val chat: List<ChatMsg> = emptyList(),
    val followups: List<String> = emptyList(),
    val sessionId: String? = null,
    val thinking: Boolean = false,
    val quiz: Quiz? = null,
    val attempt: Attempt? = null,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val api get() = Network.api
    private val _s = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _s.asStateFlow()
    private var poll: Job? = null

    init {
        Network.store = SessionStore(app)
        if (Network.store.token == null) _s.update { it.copy(gate = Gate.SignedOut) } else bootstrap()
    }

    private fun gateFor(u: User) = if (u.profileCompleted) Gate.Main else Gate.Onboarding
    private inline fun launchSafe(busy: Boolean = false, crossinline block: suspend () -> Unit) {
        viewModelScope.launch {
            if (busy) _s.update { it.copy(busy = true, error = null) }
            try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { _s.update { it.copy(error = e.friendly()) } }
            finally { if (busy) _s.update { it.copy(busy = false) } }
        }
    }

    fun clearMessages() = _s.update { it.copy(error = null, info = null) }
    fun showError(msg: String) = _s.update { it.copy(error = msg, busy = false) }

    private fun bootstrap() = viewModelScope.launch {
        try {
            val u = api.me()
            _s.update { it.copy(user = u, gate = gateFor(u)) }
            if (u.profileCompleted) refreshAll()
        } catch (e: retrofit2.HttpException) {
            Network.store.token = null
            _s.update { it.copy(gate = Gate.SignedOut) }
        } catch (e: Exception) {
            _s.update { it.copy(gate = Gate.SignedOut, error = e.friendly()) }
        }
    }

    private fun onSession(s: Session) {
        Network.store.token = s.token
        _s.update { it.copy(user = s.user, gate = gateFor(s.user), busy = false, error = null) }
        if (s.user.profileCompleted) refreshAll()
    }

    // ---- auth
    fun login(email: String, pw: String) = launchSafe(true) { onSession(api.login(LoginBody(email.trim(), pw))) }
    fun register(email: String, pw: String, name: String, role: String) =
        launchSafe(true) { onSession(api.register(RegisterBody(email.trim(), pw, name.trim(), role))) }
    fun googleLogin(idToken: String, role: String) = launchSafe(true) { onSession(api.google(GoogleBody(idToken, role))) }
    fun reset(email: String) = launchSafe(true) {
        api.reset(ResetBody(email.trim()))
        _s.update { it.copy(info = "If that account exists, reset instructions were sent.") }
    }
    fun logout() {
        poll?.cancel(); GoogleSignIn.signOut(); Network.store.token = null
        Reminders.cancel(getApplication())
        _s.value = UiState(gate = Gate.SignedOut)
    }

    // ---- profile
    fun saveProfile(body: PatchBody, onDone: () -> Unit = {}) = launchSafe(true) {
        val u = api.patchMe(body)
        _s.update { it.copy(user = u, gate = gateFor(u)) }
        if (u.profileCompleted) refreshAll()
        onDone()
    }
    fun switchRole(role: String) = launchSafe(true) {
        val u = api.role(RoleBody(role)); _s.update { it.copy(user = u, gate = gateFor(u)) }
    }
    fun uploadPhoto(uri: Uri) = launchSafe(true) {
        val ctx: Context = getApplication()
        val mime = ctx.contentResolver.getType(uri) ?: "image/jpeg"
        val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        if (bytes.size > 5 * 1024 * 1024) { showError("Image must be 5MB or smaller"); return@launchSafe }
        val part = MultipartBody.Part.createFormData("file", "avatar", bytes.toRequestBody(mime.toMediaTypeOrNull()))
        val r = api.photo(part)
        _s.update { it.copy(user = it.user?.copy(photoUrl = r.photoUrl)) }
    }

    // ---- data loading
    fun refreshAll() {
        val student = _s.value.user?.role == "student"
        launchSafe {
            _s.update { it.copy(notifs = api.notifications(), docs = api.documents()) }
            runCatching { api.notices() }.onSuccess { n -> _s.update { it.copy(notices = n) } }
            runCatching { api.meetings() }.onSuccess { m -> _s.update { it.copy(meetings = m) } }
            announceDue()
            if (student) {
                _s.update { it.copy(home = api.home(), tasks = api.tasks(), proposals = api.proposals(),
                    registrations = api.registrations()) }
                runCatching { api.deadlines() }.onSuccess { d -> _s.update { it.copy(deadlines = d) } }
                loadDrives(null, null)
                runCatching { api.attempts() }.onSuccess { a -> _s.update { it.copy(weak = a.weak, avgScore = a.average) } }
            } else loadDrives(null, null)
            _s.update { it.copy(rooms = api.rooms()) }
        }
        startPolling()
        if (student) Reminders.schedule(getApplication())
    }
    /** Shows a system notification for anything due tomorrow (tasks, notices, drives), once per day. */
    private fun announceDue() { _s.value.notifs?.let { Reminders.announce(getApplication(), it.items) } }
    private fun startPolling() {
        poll?.cancel()
        poll = viewModelScope.launch {
            while (true) {
                delay(15_000)
                runCatching { api.notifications() }.onSuccess { n -> _s.update { it.copy(notifs = n) }; announceDue() }
            }
        }
    }
    fun loadDrives(category: String?, q: String?) = launchSafe {
        val c = category?.takeIf { it != "All" }
        _s.update { it.copy(drives = api.drives(c, q?.ifBlank { null })) }
    }
    fun registerDrive(id: String) = launchSafe(true) {
        api.registerDrive(id)
        _s.update { it.copy(info = "Registered! A prep plan was created for you.") }
        refreshAll()
    }
    fun loadPlan(id: String) = launchSafe { _s.update { it.copy(plan = api.plan(id)) } }
    fun togglePlan(driveId: String, topicId: String) = launchSafe {
        _s.update { it.copy(plan = api.toggle(driveId, topicId)) }; loadDrives(null, null)
    }

    // ---- personal study files for the practice zone (private to the uploader)
    /** Display name + mime for a picked file, with the extension the server needs (pdf / txt / pptx). */
    private fun pickedFile(uri: Uri, fallback: String): Pair<String, String> {
        val ctx: Context = getApplication()
        val mime = ctx.contentResolver.getType(uri) ?: ""
        val raw = ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (c.moveToFirst() && i >= 0) c.getString(i) else null
        } ?: fallback
        val low = raw.lowercase()
        val ext = when {
            low.endsWith(".pdf") || low.endsWith(".txt") || low.endsWith(".pptx") -> ""
            mime.contains("presentation") -> ".pptx"
            mime.contains("pdf") -> ".pdf"
            else -> ".txt"
        }
        val finalMime = when {
            (raw + ext).lowercase().endsWith(".pptx") -> PPTX_MIME
            (raw + ext).lowercase().endsWith(".pdf") -> "application/pdf"
            else -> "text/plain"
        }
        return (raw + ext) to finalMime
    }

    fun uploadPersonalDoc(uri: Uri, onDone: (Doc) -> Unit) = launchSafe(true) {
        val ctx: Context = getApplication()
        val (fname, mime) = pickedFile(uri, "My notes")
        if (fname.lowercase().endsWith(".ppt")) { showError("Old .ppt files aren't supported. Save as .pptx and try again."); return@launchSafe }
        val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        if (bytes.size > 15 * 1024 * 1024) { showError("File must be 15MB or smaller"); return@launchSafe }
        val part = MultipartBody.Part.createFormData("file", fname, bytes.toRequestBody(mime.toMediaTypeOrNull()))
        val doc = api.uploadPersonal(part, fname.substringBeforeLast('.').toRequestBody("text/plain".toMediaTypeOrNull()))
        _s.update { it.copy(docs = api.documents(), info = "Uploaded. Start practice to generate questions from it.") }
        onDone(doc)
    }
    fun deleteDoc(id: String) = launchSafe { api.deleteDoc(id); _s.update { it.copy(docs = api.documents()) } }

    /** Re-fetch the profile so completion % etc. are never stale (e.g. right after login/onboarding). */
    fun refreshMe() = launchSafe { _s.update { it.copy(user = api.me()) } }

    // ---- faculty publishing (students get notified server-side)
    fun publishDoc(uri: Uri, title: String, type: String, audience: String) = launchSafe(true) {
        val ctx: Context = getApplication()
        val (name, mime) = pickedFile(uri, "document.pdf")
        if (name.lowercase().endsWith(".ppt")) { showError("Old .ppt files aren't supported. Save as .pptx and try again."); return@launchSafe }
        val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        if (bytes.size > 15 * 1024 * 1024) { showError("File must be 15MB or smaller"); return@launchSafe }
        val part = MultipartBody.Part.createFormData("file", name, bytes.toRequestBody(mime.toMediaTypeOrNull()))
        fun t(s: String) = s.toRequestBody("text/plain".toMediaTypeOrNull())
        api.uploadDoc(part, t(title), t(type), t(audience))
        _s.update { it.copy(docs = api.documents(), info = "Study material published. Students were notified.") }
    }
    fun publishNotice(title: String, body: String, deadline: String? = null) = launchSafe(true) {
        api.notice(NoticeBody(title, body, deadline = deadline))
        runCatching { api.notices() }.onSuccess { n -> _s.update { it.copy(notices = n) } }
        _s.update { it.copy(info = "Notice published. Students were notified and task suggestions generated.") }
    }
    fun publishDrive(b: DriveBody) = launchSafe(true) {
        api.createDrive(b); loadDrives(null, null)
        _s.update { it.copy(info = "Drive published. Students were notified.") }
    }

    // ---- notifications
    fun openNotifs() = launchSafe { _s.update { it.copy(notifs = api.notifications()) } }
    fun markRead(id: String) = launchSafe { if (!id.startsWith("due_") && !id.startsWith("drive_") && !id.startsWith("notice_") && !id.startsWith("meet_")) api.readNotif(id); openNotifs() }

    // ---- chat (optionally grounded in a file the user uploads, with saved history)
    fun ask(question: String) {
        if (question.isBlank()) return
        _s.update { it.copy(chat = it.chat + ChatMsg("user", question), thinking = true, followups = emptyList()) }
        launchSafe {
            try {
                val r = api.ask(AskBody(question, _s.value.sessionId, _s.value.chatDocId))
                _s.update { it.copy(chat = it.chat + ChatMsg("assistant", r.answer, r.sources),
                    followups = r.followups, sessionId = r.sessionId,
                    chatDocId = r.documentId ?: it.chatDocId, chatDocTitle = r.documentTitle ?: it.chatDocTitle) }
                loadSessions()
            } finally { _s.update { it.copy(thinking = false) } }
        }
    }
    fun newChat() = _s.update { it.copy(chat = emptyList(), sessionId = null, followups = emptyList(), chatDocId = null, chatDocTitle = null) }
    fun attachToChat(uri: Uri) = uploadPersonalDoc(uri) { doc ->
        _s.update { it.copy(chatDocId = doc.id, chatDocTitle = doc.title, info = "Attached \"${doc.title}\". Ask anything about it.") }
    }
    fun detachChatDoc() = _s.update { it.copy(chatDocId = null, chatDocTitle = null) }
    fun loadSessions() { viewModelScope.launch { runCatching { api.sessions() }.onSuccess { s -> _s.update { it.copy(chatSessions = s) } } } }
    fun openSession(id: String) = launchSafe {
        val c = api.session(id)
        _s.update { it.copy(chat = c.messages, sessionId = c.id, followups = emptyList(), chatDocId = c.documentId, chatDocTitle = c.documentTitle) }
    }
    fun deleteSession(id: String) = launchSafe {
        api.deleteSession(id)
        if (_s.value.sessionId == id) newChat()
        _s.update { it.copy(chatSessions = api.sessions()) }
    }

    // ---- practice
    fun startQuiz(docId: String, n: Int, difficulty: String) = launchSafe(true) {
        _s.update { it.copy(quiz = api.newQuiz(QuizBody(docId, n, difficulty)), attempt = null) }
    }
    fun submitQuiz(answers: Map<String, Int>) = launchSafe(true) {
        val q = _s.value.quiz ?: return@launchSafe
        val a = api.attempt(q.id, AttemptBody(answers))
        _s.update { it.copy(attempt = a) }
        runCatching { api.attempts() }.onSuccess { s -> _s.update { it.copy(weak = s.weak, avgScore = s.average) } }
    }
    fun closeQuiz() = _s.update { it.copy(quiz = null, attempt = null) }

    // ---- rooms
    fun loadRoom(id: String) = launchSafe { _s.update { it.copy(roomMessages = api.messages(id)) } }
    fun send(id: String, text: String) = launchSafe {
        if (text.isBlank()) return@launchSafe
        api.post(id, MessageBody(text)); loadRoom(id)
    }

    // ---- tasks
    fun addTask(title: String, due: String?, priority: String) = launchSafe(true) {
        api.addTask(TaskBody(title, due?.ifBlank { null }, priority)); reloadTasks()
        // a task due tomorrow should remind the student right away, not only on the next poll
        _s.update { it.copy(notifs = api.notifications()) }; announceDue()
    }
    fun deleteTask(id: String) = launchSafe {
        api.deleteTask(id); reloadTasks(); _s.update { it.copy(info = "Task deleted") }
    }
    fun clearCompleted() = launchSafe {
        val done = _s.value.tasks?.items.orEmpty().filter { it.status == "Completed" }
        done.forEach { api.deleteTask(it.id) }; reloadTasks()
        _s.update { it.copy(info = "Cleared ${done.size} completed task${if (done.size == 1) "" else "s"}") }
    }
    fun deleteNotice(id: String) = launchSafe {
        api.deleteNotice(id); _s.update { it.copy(notices = api.notices(), info = "Notice deleted") }
    }
    fun openDoc(id: String) {
        _s.update { it.copy(docText = null, docLoading = true) }
        launchSafe { try { _s.update { it.copy(docText = api.docPages(id)) } } finally { _s.update { it.copy(docLoading = false) } } }
    }
    fun closeDoc() = _s.update { it.copy(docText = null) }
    fun setTaskStatus(id: String, done: Boolean) = launchSafe {
        api.patchTask(id, StatusBody(if (done) "Completed" else "Pending")); reloadTasks()
    }
    fun resolveProposal(id: String, accept: Boolean) = launchSafe {
        api.resolve(id, if (accept) "accept" else "reject"); reloadTasks()
    }
    fun resolveAll(accept: Boolean) = launchSafe {
        _s.value.proposals.forEach { api.resolve(it.id, if (accept) "accept" else "reject") }; reloadTasks()
    }
    private suspend fun reloadTasks() {
        _s.update { it.copy(tasks = api.tasks(), proposals = api.proposals(), home = api.home()) }
        runCatching { api.deadlines() }.onSuccess { d -> _s.update { it.copy(deadlines = d) } }
    }

    // ---- faculty directory + meetings
    fun refreshDeadlines() = launchSafe { _s.update { it.copy(deadlines = api.deadlines()) } }
    fun loadTeachers(q: String?) = launchSafe { _s.update { it.copy(teachers = api.teachers(q?.ifBlank { null })) } }
    fun loadMeetings() = launchSafe { _s.update { it.copy(meetings = api.meetings()) } }
    fun requestMeeting(teacherId: String, date: String, time: String, purpose: String, onDone: () -> Unit = {}) = launchSafe(true) {
        api.requestMeeting(MeetingBody(teacherId, date, time, purpose))
        _s.update { it.copy(meetings = api.meetings(), info = "Request sent. You'll be notified when the teacher responds.") }
        onDone()
    }
    fun respondMeeting(id: String, status: String, date: String? = null, time: String? = null, note: String = "") = launchSafe {
        api.updateMeeting(id, MeetingPatchBody(status, date, time, note))
        _s.update { it.copy(meetings = api.meetings(), info = when (status) {
            "Accepted" -> "Meeting accepted. The student has been notified."; "Declined" -> "Request declined."; else -> "Meeting cancelled." }) }
    }
}
