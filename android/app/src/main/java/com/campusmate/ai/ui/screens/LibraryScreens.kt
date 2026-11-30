package com.campusmate.ai.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campusmate.ai.data.*
import com.campusmate.ai.ui.components.*
import com.campusmate.ai.ui.theme.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// ===================================================================== due-date helpers
/** "Due today", "Due tomorrow", "3 days left", "Overdue" ... plus a colour that signals urgency. */
fun dueLabel(days: Long?): Pair<String, Color>? = when {
    days == null -> null
    days < 0 -> "Overdue" to Red
    days == 0L -> "Due today" to Red
    days == 1L -> "Due tomorrow" to Orange
    days <= 7 -> "$days days left" to Blue
    else -> "$days days left" to Muted
}

fun daysUntil(iso: String?): Long? =
    iso?.let { runCatching { ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.parse(it.take(10))) }.getOrNull() }

// ===================================================================== notices
/** Compact notice card: title, two-line summary and the deadline (when the notice has one). */
@Composable
fun NoticeCard(n: Notice, modifier: Modifier = Modifier, expanded: Boolean = false, onClick: (() -> Unit)? = null, onDelete: (() -> Unit)? = null) {
    val due = dueLabel(daysUntil(n.deadline))
    GlassCard(modifier.fillMaxWidth(), onClick) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(GreenSoft), Alignment.Center) {
                Icon(Icons.Default.Campaign, null, tint = Green)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).animateContentSize()) {
                Text(n.title, fontWeight = FontWeight.Bold, maxLines = if (expanded) 5 else 1, overflow = TextOverflow.Ellipsis)
                if (n.body.isNotBlank()) Text(n.body, color = Muted, fontSize = 12.sp, maxLines = if (expanded) 30 else 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (n.deadline != null) {
                        Icon(Icons.Default.Event, null, tint = Muted, modifier = Modifier.size(14.dp))
                        Text("Deadline ${n.deadline}", color = Muted, fontSize = 11.sp)
                        due?.let { (t, c) -> Chip(t, bg = c.copy(alpha = .14f), fg = c) }
                    } else Text("No deadline", color = Muted, fontSize = 11.sp)
                }
            }
            if (onDelete != null) IconButton(onDelete) { Icon(Icons.Default.Delete, "Delete notice", tint = Muted) }
        }
    }
}

@Composable
fun NoticesScreen(vm: AppViewModel, st: UiState, onBack: () -> Unit) {
    val teacher = st.user?.role == "teacher"
    var openId by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().background(BgGradient)) {
        TopBar("Notices", onBack)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (st.notices.isEmpty()) item { EmptyState(Icons.Default.Campaign, "No notices yet.\nFaculty announcements will appear here.") }
            itemsIndexed(st.notices, key = { _, n -> n.id }) { i, n ->
                StaggerIn(i) {
                    NoticeCard(n, expanded = openId == n.id, onClick = { openId = if (openId == n.id) null else n.id },
                        onDelete = if (teacher) ({ vm.deleteNotice(n.id) }) else null)
                }
            }
        }
        Box { ErrorBanner(st.error) { vm.clearMessages() }; InfoBanner(st.info) { vm.clearMessages() } }
    }
}

// ===================================================================== document library
private fun docIcon(d: Doc): Pair<ImageVector, Color> = when {
    d.isSlides -> Icons.Default.Slideshow to Orange
    d.filename?.lowercase()?.endsWith(".txt") == true -> Icons.Default.TextSnippet to Green
    else -> Icons.Default.PictureAsPdf to Red
}

@Composable
fun DocRow(d: Doc, onClick: (() -> Unit)? = null) {
    val (icon, tint) = docIcon(d)
    GlassCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = .12f)), Alignment.Center) { Icon(icon, null, tint = tint) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${d.docType.replace('_', ' ')} · ${d.pages} ${if (d.isSlides) "slides" else "pages"}", color = Muted, fontSize = 12.sp)
            }
            if (onClick != null) Icon(Icons.Default.ChevronRight, null, tint = Muted)
        }
    }
}

@Composable
fun DocumentsScreen(st: UiState, onBack: () -> Unit, open: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("All") }
    val types = listOf("All") + st.docs.map { it.docType }.distinct()
    val shown = st.docs.filter { (type == "All" || it.docType == type) && it.title.contains(q, ignoreCase = true) }
    Column(Modifier.fillMaxSize().background(BgGradient)) {
        TopBar("Document library", onBack)
        Column(Modifier.padding(horizontal = 16.dp)) {
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search documents...") },
                leadingIcon = { Icon(Icons.Default.Search, null) }, shape = RoundedCornerShape(26.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                types.forEach { t -> Chip(t.replace('_', ' '), selected = type == t) { type = t } }
            }
        }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            if (shown.isEmpty()) item {
                EmptyState(Icons.Default.Description, if (st.docs.isEmpty()) "No documents yet.\nFaculty can upload handbooks, slides and syllabi." else "No documents match.")
            }
            itemsIndexed(shown, key = { _, d -> d.id }) { i, d -> StaggerIn(i) { DocRow(d) { open(d.id) } } }
        }
    }
}

/** In-app reader: shows the extracted text page by page (or slide by slide) so any file type is readable. */
@Composable
fun DocReaderScreen(vm: AppViewModel, st: UiState, id: String, onBack: () -> Unit) {
    LaunchedEffect(id) { vm.openDoc(id) }
    DisposableEffect(id) { onDispose { vm.closeDoc() } }
    val doc = st.docText
    val slides = st.docs.firstOrNull { it.id == id }?.isSlides == true
    val unit = if (slides) "Slide" else "Page"
    val list = rememberLazyListState()
    val current by remember { derivedStateOf { list.firstVisibleItemIndex + 1 } }
    Column(Modifier.fillMaxSize().background(BgGradient)) {
        TopBar(doc?.title ?: "Document", onBack)
        when {
            st.docLoading || doc == null -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Shimmer(Modifier.fillMaxWidth().height(24.dp)); Shimmer(Modifier.fillMaxWidth().height(180.dp)); Shimmer(Modifier.fillMaxWidth().height(180.dp))
            }
            else -> {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text("$unit ${current.coerceAtMost(doc.pages.coerceAtLeast(1))} of ${doc.pages}", color = Muted, fontSize = 12.sp)
                    ProgressBar(current / doc.textPages.size.coerceAtLeast(1).toFloat(), Modifier.fillMaxWidth().padding(vertical = 6.dp))
                }
                LazyColumn(state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(doc.textPages) { i, p ->
                        StaggerIn(i.coerceAtMost(3)) {
                            GlassCard(Modifier.fillMaxWidth()) {
                                Chip("$unit ${p.page}")
                                Spacer(Modifier.height(8.dp))
                                if (p.text.isBlank()) Text("No readable text on this ${unit.lowercase()} (it may contain only images).", color = Muted, fontSize = 13.sp)
                                else Text(p.text, fontSize = 14.sp, lineHeight = 21.sp, color = Ink)
                            }
                        }
                    }
                }
            }
        }
    }
}
