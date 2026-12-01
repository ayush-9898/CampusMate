package com.campusmate.ai.data

import android.content.Context
import com.campusmate.ai.BuildConfig
import com.google.gson.annotations.SerializedName
import okhttp3.Interceptor
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*

// ---------------------------------------------------------------- DTOs
data class User(
    val id: String = "",
    val email: String = "",
    @SerializedName("full_name") val fullName: String? = null,
    val role: String = "student",
    @SerializedName("is_profile_completed") val profileCompleted: Boolean = false,
    @SerializedName("profile_completion") val completion: Int = 0,
    @SerializedName("photo_url") val photoUrl: String? = null,
    @SerializedName("reg_no") val regNo: String? = null,
    val phone: String? = null,
    val university: String? = null,
    val degree: String? = null,
    val department: String? = null,
    val specialization: String? = null,
    @SerializedName("graduation_year") val graduationYear: Int? = null,
    val cgpa: Double? = null,
    val backlogs: Int? = null,
    val reappears: Int? = null,
    val skills: List<String>? = null,
    val github: String? = null,
    val linkedin: String? = null,
    val portfolio: String? = null,
    @SerializedName("employee_id") val employeeId: String? = null,
    val designation: String? = null,
    @SerializedName("institutional_email") val institutionalEmail: String? = null,
    val qualification: String? = null,
    val subjects: List<String>? = null,
    @SerializedName("experience_years") val experienceYears: Int? = null,
    val cabin: String? = null,
)

data class Session(val token: String, val user: User)
data class RegisterBody(val email: String, val password: String, val name: String, val role: String)
data class LoginBody(val email: String, val password: String)
data class GoogleBody(@SerializedName("id_token") val idToken: String, val role: String)
data class RoleBody(val role: String)
data class ResetBody(val email: String, @SerializedName("new_password") val newPassword: String? = null)

data class Drive(
    val id: String, val company: String, val title: String,
    @SerializedName("package") val pkg: String? = null,
    val category: String = "IT", val deadline: String = "",
    @SerializedName("min_cgpa") val minCgpa: Double = 0.0,
    @SerializedName("allowed_departments") val departments: List<String> = emptyList(),
    val open: Boolean = true, val eligible: Boolean? = null, val reasons: List<String> = emptyList(),
    val registered: Boolean = false, val readiness: Int = 0,
    val description: String = "",
    @SerializedName("max_backlogs") val maxBacklogs: Int? = null,
    @SerializedName("max_reappears") val maxReappears: Int? = null,
    @SerializedName("created_by_name") val by: String? = null,
)

data class Registration(
    val id: String, val company: String, val title: String, val status: String,
    @SerializedName("applied_on") val appliedOn: String,
    @SerializedName("drive_id") val driveId: String = "",
)

data class PlanTopic(val id: String, val week: Int, val topic: String, val done: Boolean)
data class Plan(val topics: List<PlanTopic>, val readiness: Int)

data class Source(@SerializedName("doc_id") val docId: String, val title: String, val page: Int)
data class AskBody(val question: String, @SerializedName("session_id") val sessionId: String? = null,
                   @SerializedName("document_id") val documentId: String? = null)
data class AskResponse(
    @SerializedName("session_id") val sessionId: String, val answer: String, val grounded: Boolean,
    val sources: List<Source>, val followups: List<String>,
    @SerializedName("document_id") val documentId: String? = null,
    @SerializedName("document_title") val documentTitle: String? = null,
)
data class ChatMsg(val role: String, val text: String, val sources: List<Source>? = null)
data class ChatSession(val id: String, val title: String, val count: Int,
                       @SerializedName("created_at") val createdAt: String = "",
                       @SerializedName("document_title") val documentTitle: String? = null)
data class ChatFull(val id: String, val messages: List<ChatMsg>,
                    @SerializedName("document_id") val documentId: String? = null,
                    @SerializedName("document_title") val documentTitle: String? = null)

data class Doc(
    val id: String, val title: String,
    @SerializedName("doc_type") val docType: String, val pages: Int,
    val audience: String? = null, val filename: String? = null,
    @SerializedName("uploader_name") val uploaderName: String? = null,
) {
    val isSlides: Boolean get() = filename?.lowercase()?.endsWith(".pptx") == true
    val isPersonal: Boolean get() = audience == "private" }

data class PageText(val page: Int, val text: String)
data class DocText(val id: String, val title: String, @SerializedName("doc_type") val docType: String,
                   val pages: Int, @SerializedName("text_pages") val textPages: List<PageText>)

data class Notice(
    val id: String, val title: String, val body: String = "", val kind: String = "notice",
    val deadline: String? = null, @SerializedName("days_left") val daysLeft: Int? = null,
    @SerializedName("created_at") val createdAt: String = "", val by: String? = null,
)

data class QuizBody(
    @SerializedName("document_id") val documentId: String,
    @SerializedName("num_questions") val numQuestions: Int = 5,
    val difficulty: String = "Medium", val topic: String = "",
)
data class Question(val id: String, val q: String, val options: List<String>)
data class Quiz(val id: String, val title: String, val difficulty: String, val questions: List<Question>)
data class AttemptBody(val answers: Map<String, Int>)
data class WeakTopic(val topic: String, val page: Int, val missed: Int)
data class QResult(val id: String, val correct: Boolean, val answer: Int, val explanation: String, val page: Int)
data class Attempt(
    val score: Int, val total: Int, val percent: Int,
    val results: List<QResult> = emptyList(),
    @SerializedName("weak_topics") val weak: List<WeakTopic> = emptyList(),
)
data class AttemptSummary(val average: Int, @SerializedName("weak_topics") val weak: List<WeakTopic>)

data class Teacher(
    val id: String, @SerializedName("full_name") val fullName: String? = null, val department: String? = null,
    val designation: String? = null, val cabin: String? = null, val subjects: List<String>? = null,
    @SerializedName("experience_years") val experienceYears: Int? = null, val qualification: String? = null,
    @SerializedName("photo_url") val photoUrl: String? = null,
    @SerializedName("institutional_email") val email: String? = null,
)
data class Meeting(
    val id: String, @SerializedName("student_name") val studentName: String = "",
    @SerializedName("teacher_id") val teacherId: String = "", @SerializedName("teacher_name") val teacherName: String = "",
    val cabin: String? = null, val date: String = "", val time: String = "", val purpose: String = "",
    val status: String = "Pending", val note: String = "",
)
data class MeetingBody(@SerializedName("teacher_id") val teacherId: String, val date: String, val time: String, val purpose: String)
data class MeetingPatchBody(val status: String, val date: String? = null, val time: String? = null, val note: String = "")
data class DeadlineItem(
    val id: String, val kind: String, val title: String, val due: String,
    @SerializedName("days_left") val daysLeft: Int, val detail: String = "",
)

data class Room(val id: String, val title: String, val role: String)
data class RoomMsg(
    val id: String, val sender: String, val role: String, val text: String,
    @SerializedName("created_at") val createdAt: String, val state: String = "sent",
)
data class MessageBody(val text: String)

data class Task(val id: String, val title: String, val due: String?, val priority: String, val status: String)
data class Tasks(val pending: Int, val completed: Int, val items: List<Task>)
data class TaskBody(val title: String, val due: String? = null, val priority: String = "Medium")
data class StatusBody(val status: String)
data class Proposal(val id: String, val title: String, val due: String?, val priority: String)

data class Notif(val id: String, val title: String, val body: String, val kind: String, val read: Boolean, val by: String? = null)
data class Notifs(val unread: Int, val items: List<Notif>)

data class Home(
    val name: String?, val drives: Int, val tasks: Int, val deadlines: Int, val banner: String?,
    @SerializedName("featured_drive") val featured: Drive?, val unread: Int,
)

data class PatchBody(
    @SerializedName("full_name") val fullName: String? = null, val phone: String? = null,
    val department: String? = null, @SerializedName("reg_no") val regNo: String? = null,
    val university: String? = null, val degree: String? = null,
    @SerializedName("graduation_year") val graduationYear: Int? = null, val cgpa: Double? = null,
    val backlogs: Int? = null, val reappears: Int? = null, val skills: List<String>? = null, val github: String? = null,
    val linkedin: String? = null, val portfolio: String? = null,
    @SerializedName("employee_id") val employeeId: String? = null, val designation: String? = null,
    @SerializedName("institutional_email") val institutionalEmail: String? = null,
    val qualification: String? = null, val subjects: List<String>? = null,
    @SerializedName("experience_years") val experienceYears: Int? = null,
    val cabin: String? = null,
)
data class PhotoResp(@SerializedName("photo_url") val photoUrl: String)
data class NoticeBody(val title: String, val body: String, val kind: String = "notice", val deadline: String? = null)
data class DriveBody(
    val company: String, val title: String, @SerializedName("package") val pkg: String, val deadline: String,
    val category: String, @SerializedName("min_cgpa") val minCgpa: Double,
    @SerializedName("max_backlogs") val maxBacklogs: Int,
    @SerializedName("allowed_departments") val departments: List<String>,
    @SerializedName("passing_year") val passingYear: Int?, val syllabus: List<String>,
    val description: String = "", @SerializedName("max_reappears") val maxReappears: Int = 0,
)

// ---------------------------------------------------------------- Retrofit
interface Api {
    @POST("auth/register") suspend fun register(@Body b: RegisterBody): Session
    @POST("auth/login") suspend fun login(@Body b: LoginBody): Session
    @POST("auth/google") suspend fun google(@Body b: GoogleBody): Session
    @POST("auth/reset-password") suspend fun reset(@Body b: ResetBody): Map<String, Any>

    @GET("users/me") suspend fun me(): User
    @PATCH("users/me") suspend fun patchMe(@Body b: PatchBody): User
    @POST("users/me/role") suspend fun role(@Body b: RoleBody): User
    @Multipart @POST("users/me/photo") suspend fun photo(@Part file: MultipartBody.Part): PhotoResp

    @GET("home") suspend fun home(): Home
    @GET("notifications") suspend fun notifications(): Notifs
    @POST("notifications/{id}/read") suspend fun readNotif(@Path("id") id: String): Map<String, Any>

    @Multipart @POST("admin/docs") suspend fun uploadDoc(
        @Part file: MultipartBody.Part, @Part("title") title: okhttp3.RequestBody,
        @Part("doc_type") type: okhttp3.RequestBody, @Part("audience") audience: okhttp3.RequestBody,
    ): Doc
    @Multipart @POST("documents/personal") suspend fun uploadPersonal(
        @Part file: MultipartBody.Part, @Part("title") title: okhttp3.RequestBody,
    ): Doc
    @DELETE("documents/{id}") suspend fun deleteDoc(@Path("id") id: String): Map<String, Any>
    @POST("notices") suspend fun notice(@Body b: NoticeBody): Map<String, Any?>
    @POST("placement/drives") suspend fun createDrive(@Body b: DriveBody): Drive
    @GET("documents") suspend fun documents(): List<Doc>
    @GET("documents/{id}/pages") suspend fun docPages(@Path("id") id: String): DocText
    @GET("notices") suspend fun notices(): List<Notice>
    @GET("deadlines") suspend fun deadlines(): List<DeadlineItem>
    @GET("teachers") suspend fun teachers(@Query("q") q: String?): List<Teacher>
    @GET("meetings") suspend fun meetings(): List<Meeting>
    @POST("meetings") suspend fun requestMeeting(@Body b: MeetingBody): Meeting
    @PATCH("meetings/{id}") suspend fun updateMeeting(@Path("id") id: String, @Body b: MeetingPatchBody): Meeting
    @DELETE("notices/{id}") suspend fun deleteNotice(@Path("id") id: String): Map<String, Any>
    @POST("chat/ask") suspend fun ask(@Body b: AskBody): AskResponse
    @GET("chat/sessions") suspend fun sessions(): List<ChatSession>
    @GET("chat/sessions/{id}") suspend fun session(@Path("id") id: String): ChatFull
    @DELETE("chat/sessions/{id}") suspend fun deleteSession(@Path("id") id: String): Map<String, Any>

    @GET("placement/drives") suspend fun drives(@Query("category") c: String?, @Query("q") q: String?): List<Drive>
    @POST("placement/drives/{id}/register") suspend fun registerDrive(@Path("id") id: String): Registration
    @GET("placement/registrations") suspend fun registrations(): List<Registration>
    @GET("placement/drives/{id}/plan") suspend fun plan(@Path("id") id: String): Plan
    @POST("placement/drives/{id}/plan/{t}/toggle") suspend fun toggle(@Path("id") id: String, @Path("t") t: String): Plan

    @POST("practice/quizzes") suspend fun newQuiz(@Body b: QuizBody): Quiz
    @POST("practice/quizzes/{id}/attempts") suspend fun attempt(@Path("id") id: String, @Body b: AttemptBody): Attempt
    @GET("practice/attempts") suspend fun attempts(): AttemptSummary

    @GET("discussions/rooms") suspend fun rooms(): List<Room>
    @GET("discussions/rooms/{id}/messages") suspend fun messages(@Path("id") id: String): List<RoomMsg>
    @POST("discussions/rooms/{id}/messages") suspend fun post(@Path("id") id: String, @Body b: MessageBody): RoomMsg

    @GET("tasks") suspend fun tasks(): Tasks
    @DELETE("tasks/{id}") suspend fun deleteTask(@Path("id") id: String): Map<String, Any>
    @POST("tasks") suspend fun addTask(@Body b: TaskBody): Task
    @PATCH("tasks/{id}") suspend fun patchTask(@Path("id") id: String, @Body b: StatusBody): Task
    @GET("tasks/proposals") suspend fun proposals(): List<Proposal>
    @POST("tasks/proposals/{id}/{action}") suspend fun resolve(@Path("id") id: String, @Path("action") a: String): Map<String, Any?>
}

class SessionStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("campusmate", Context.MODE_PRIVATE)
    val prefs get() = sp
    var token: String?
        get() = sp.getString("token", null)
        set(v) = sp.edit().apply { if (v == null) remove("token") else putString("token", v) }.apply()
}

object Network {
    lateinit var store: SessionStore
    /** Background workers start without the ViewModel, so they initialise the store themselves. */
    fun ensureStore(ctx: Context) { if (!::store.isInitialized) store = SessionStore(ctx.applicationContext) }
    val baseUrl: String get() = BuildConfig.API_URL

    val api: Api by lazy {
        val auth = Interceptor { chain ->
            val b = chain.request().newBuilder()
            store.token?.let { b.header("Authorization", "Bearer $it") }
            chain.proceed(b.build())
        }
        val client = OkHttpClient.Builder().addInterceptor(auth)
            .connectTimeout(45, java.util.concurrent.TimeUnit.SECONDS).readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC }).build()
        Retrofit.Builder().baseUrl(baseUrl).client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(Api::class.java)
    }

    fun photoUrl(path: String?): String? = path?.let { if (it.startsWith("http")) it else baseUrl.trimEnd('/') + it }
}

/** Turns Retrofit/HTTP failures into readable messages (FastAPI returns {"detail": ...}). */
fun Throwable.friendly(): String = when (this) {
    is retrofit2.HttpException -> {
        val raw = runCatching { response()?.errorBody()?.string() }.getOrNull().orEmpty()
        fun field(k: String) = Regex("\\x22$k\\x22\\s*:\\s*\\x22([^\\x22]+)\\x22").find(raw)?.groupValues?.get(1)
        val detail = field("msg")?.removePrefix("Value error, ") ?: field("detail") ?: field("message")
        when (val c = code()) {
            401 -> detail ?: "Incorrect email or password, or your session has expired. Please sign in again."
            403 -> detail ?: "You don't have permission to do that."
            404 -> detail?.takeIf { !it.equals("Not Found", true) } ?: "This feature isn't available on the server yet. Please try again after the next server update."
            409 -> detail ?: "This already exists. Try signing in instead."
            413 -> "That file is too large. Please choose a smaller one."
            422 -> detail ?: "Some details look invalid. Please check and try again."
            429 -> "Too many attempts. Please wait a minute and try again."
            in 500..599 -> "The server had a problem (error $c). Please try again in a moment."
            else -> detail ?: "Something went wrong (error $c). Please try again."
        }
    }
    is java.net.SocketTimeoutException -> "The server is taking too long to respond. It may be waking up, so please try again in a few seconds."
    is java.net.UnknownHostException -> "No internet connection. Check your network and try again."
    is java.net.ConnectException -> "Can't reach the server right now. Please try again shortly."
    is javax.net.ssl.SSLException -> "A secure connection couldn't be made. Check your date/time and network."
    is java.io.IOException -> "Network problem. Check your connection and try again."
    is kotlinx.coroutines.CancellationException -> ""
    else -> "Something went wrong. Please try again."
}
