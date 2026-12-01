package com.campusmate.ai.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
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
                n.by?.takeIf { it.isNotBlank() }?.let { Text("Posted by $it", color = Blue, fontSize = 11.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp)) }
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

/** Home carousel: notices slide automatically every few seconds; touching it pauses the slideshow. */
@Composable
fun NoticePager(notices: List<Notice>, onClick: () -> Unit) {
    val items = notices.take(6)
    if (items.size == 1) { NoticeCard(items[0], onClick = onClick); return }
    val pager = androidx.compose.foundation.pager.rememberPagerState { items.size }
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(items.size, dragged) {
        if (!dragged) while (true) {
            kotlinx.coroutines.delay(4000)
            pager.animateScrollToPage((pager.currentPage + 1) % items.size, animationSpec = androidx.compose.animation.core.tween(600))
        }
    }
    Column {
        androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.fillMaxWidth(), pageSpacing = 10.dp, key = { items[it].id }) { i ->
            NoticeCard(items[i], onClick = onClick)
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
            items.indices.forEach { i ->
                val on = pager.currentPage == i
                val w by animateDpAsState(if (on) 20.dp else 7.dp, label = "dot")
                Box(Modifier.padding(horizontal = 3.dp).height(7.dp).width(w).clip(RoundedCornerShape(50)).background(if (on) Blue else Blue.copy(alpha = .25f)))
            }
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
                Text(listOfNotNull("${d.docType.replace('_', ' ')} · ${d.pages} ${if (d.isSlides) "slides" else "pages"}", d.uploaderName?.let { "by $it" }).joinToString(" · "), color = Muted, fontSize = 12.sp)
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

// ===================================================================== structured reader
private sealed interface Block {
    data class Heading(val text: String) : Block
    data class Bullet(val text: String, val level: Int) : Block
    data class Para(val text: String) : Block
}

private val BULLET = Regex("^([\u2022\u25AA\u25CF\u25E6\u2013*-]|\\d{1,2}[.)])\\s+(.+)$")

private fun looksLikeHeading(t: String, startsBlock: Boolean): Boolean {
    if (t.length > 70 || t.endsWith(".") || t.endsWith(",") || t.endsWith(";")) return false
    if (t.split(" ").size > 9) return false
    val letters = t.filter { it.isLetter() }
    val shouting = letters.length >= 4 && letters.all { it.isUpperCase() }
    return shouting || t.endsWith(":") || startsBlock
}

/** Turns raw page text (line breaks preserved by the server) into headings, bullets and merged paragraphs. */
private fun parseBlocks(text: String): List<Block> {
    val out = mutableListOf<Block>()
    val para = StringBuilder()
    fun flush() { if (para.isNotBlank()) out += Block.Para(para.toString().trim()); para.clear() }
    var startsBlock = true
    text.split("\n").forEach { raw ->
        val t = raw.trim()
        if (t.isEmpty()) { flush(); startsBlock = true; return@forEach }
        val bullet = BULLET.matchEntire(t)
        when {
            bullet != null -> { flush(); out += Block.Bullet(bullet.groupValues[2], (raw.length - raw.trimStart().length) / 4) }
            looksLikeHeading(t, startsBlock) && para.isEmpty() -> out += Block.Heading(t.trimEnd(':'))
            else -> { if (para.isNotEmpty()) para.append(' '); para.append(t) }
        }
        startsBlock = bullet != null || out.lastOrNull() is Block.Heading
    }
    flush()
    return out
}

private fun pageTitle(blocks: List<Block>, n: Int, unit: String): String =
    (blocks.firstOrNull() as? Block.Heading)?.text ?: "$unit $n"

/** In-app reader: contents list, in-document search, and each page/slide laid out with headings, bullets and paragraphs. */
@Composable
fun DocReaderScreen(vm: AppViewModel, st: UiState, id: String, onBack: () -> Unit) {
    LaunchedEffect(id) { vm.openDoc(id) }
    DisposableEffect(id) { onDispose { vm.closeDoc() } }
    val doc = st.docText
    val info = st.docs.firstOrNull { it.id == id }
    val unit = if (info?.isSlides == true) "Slide" else "Page"
    var q by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val parsed = remember(doc) { doc?.textPages?.map { it to parseBlocks(it.text) }.orEmpty() }
    val shown = remember(parsed, q) { if (q.isBlank()) parsed else parsed.filter { it.first.text.contains(q, ignoreCase = true) } }
    val current by remember { derivedStateOf { (list.firstVisibleItemIndex + 1).coerceAtMost(shown.size.coerceAtLeast(1)) } }
    Column(Modifier.fillMaxSize().background(BgGradient)) {
        TopBar(doc?.title ?: info?.title ?: "Document", onBack)
        when {
            st.docLoading || doc == null -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Shimmer(Modifier.fillMaxWidth().height(24.dp)); Shimmer(Modifier.fillMaxWidth().height(180.dp)); Shimmer(Modifier.fillMaxWidth().height(180.dp))
            }
            else -> {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${doc.docType.replace('_', ' ')} · ${doc.pages} ${unit.lowercase()}s", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        info?.uploaderName?.let { Text("by $it", color = Blue, fontSize = 12.sp) }
                    }
                    OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(top = 6.dp), singleLine = true, placeholder = { Text("Search in this document") },
                        leadingIcon = { Icon(Icons.Default.Search, null) }, shape = RoundedCornerShape(26.dp),
                        trailingIcon = { if (q.isNotEmpty()) IconButton({ q = "" }) { Icon(Icons.Default.Close, "Clear") } })
                    ProgressBar(current / shown.size.coerceAtLeast(1).toFloat(), Modifier.fillMaxWidth().padding(top = 8.dp))
                }
                LazyColumn(state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (shown.isEmpty()) item { EmptyState(Icons.Default.SearchOff, "No $unit contains \"$q\".") }
                    itemsIndexed(shown, key = { _, x -> x.first.page }) { i, (p, blocks) ->
                        StaggerIn(i.coerceAtMost(3)) {
                            GlassCard(Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Chip("$unit ${p.page} of ${doc.pages}", bg = BlueSoft, fg = Blue)
                                }
                                Spacer(Modifier.height(10.dp))
                                if (blocks.isEmpty()) Text("No readable text on this ${unit.lowercase()} (it may contain only images).", color = Muted, fontSize = 13.sp)
                                blocks.forEachIndexed { bi, b ->
                                    when (b) {
                                        is Block.Heading -> Text(b.text, fontWeight = FontWeight.Bold, fontSize = if (bi == 0) 18.sp else 15.sp, color = if (bi == 0) BlueDark else Ink,
                                            modifier = Modifier.padding(top = if (bi == 0) 0.dp else 12.dp, bottom = 6.dp))
                                        is Block.Bullet -> Row(Modifier.padding(start = (b.level * 16).dp, bottom = 5.dp)) {
                                            Text("\u2022", color = Blue, fontWeight = FontWeight.Bold, modifier = Modifier.width(16.dp))
                                            Text(b.text, fontSize = 14.sp, lineHeight = 20.sp, color = Ink)
                                        }
                                        is Block.Para -> Text(b.text, fontSize = 14.sp, lineHeight = 21.sp, color = Ink, modifier = Modifier.padding(bottom = 8.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
