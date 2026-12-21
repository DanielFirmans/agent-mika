package com.wangzan101.mika.obsidian.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.obsidian.RemindEntry
import com.wangzan101.mika.obsidian.RemindKind
import com.wangzan101.mika.obsidian.RemindStore
import com.wangzan101.mika.ui.MarkdownText
import com.wangzan101.mika.ui.components.EmptyNote
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.MikaTextField
import com.wangzan101.mika.ui.components.TopBar
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

private enum class RemindFilter(val label: String) {
    All("All"),
    Reminded("Reminded"),
    Keep("Keep"),
}

/**
 * Human-readable vertical timeline for `/reminded` tasks and `/keep` notes:
 * top/bottom circle nodes mark months, date/time dashes sit above each card,
 * Markdown renders cleanly inside each card, and Edit/Delete actions are symmetric.
 */
@Composable
fun RemindScreen(onBack: () -> Unit) {
    val c = MikaTheme.colors
    val app = LocalContext.current.applicationContext as MikaApp
    val store = app.remind
    val entries by store.entries.collectAsState()
    var filter by remember { mutableStateOf(RemindFilter.All) }
    var editing by remember { mutableStateOf<RemindEntry?>(null) }
    var adding by remember { mutableStateOf(false) }

    val filtered = remember(entries, filter) {
        when (filter) {
            RemindFilter.All -> entries
            RemindFilter.Reminded -> entries.filter { it.kind == RemindKind.Reminded }
            RemindFilter.Keep -> entries.filter { it.kind == RemindKind.Keep }
        }
    }
    val groups = remember(filtered) {
        filtered.groupBy { RemindStore.formatMonthKey(it.createdAtMs) }.values.toList()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .navigationBarsPadding(),
    ) {
        TopBar(
            title = "Remind",
            left = MikaIcons.Back,
            onLeft = onBack,
            leftLabel = stringResource(R.string.back),
            right = {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(c.fill)
                        .border(1.dp, c.hair, CircleShape)
                        .clickable { adding = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(MikaIcons.Plus, "Add", Modifier.size(18.dp), tint = c.ink)
                }
            },
        )

        // Symmetrical All | Reminded | Keep pill switcher
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(c.fill)
                .border(1.dp, c.hair, RoundedCornerShape(14.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RemindFilter.entries.forEach { tab ->
                val active = filter == tab
                Box(
                    Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (active) c.surface else androidx.compose.ui.graphics.Color.Transparent)
                        .then(if (active) Modifier.border(1.dp, c.hair, RoundedCornerShape(11.dp)) else Modifier)
                        .clickable { filter = tab },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        tab.label,
                        style = MikaType.Caption.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal),
                        color = if (active) c.ink else c.ink3,
                        maxLines = 1,
                    )
                }
            }
        }

        if (groups.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                EmptyNote(
                    "Belum ada catatan. Ketik /reminded <tugas>, /keep <catatan>, atau tekan + di kanan atas.",
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                item(key = "top-pad") { Spacer(Modifier.height(10.dp)) }
                groups.forEachIndexed { gIdx, monthEntries ->
                    val monthLabel = RemindStore.formatMonth(monthEntries.first().createdAtMs)
                    item(key = "month-top-$gIdx-$monthLabel") {
                        TimelineMonthNode(label = monthLabel, connectAbove = gIdx > 0, connectBelow = true)
                    }
                    itemsIndexed(monthEntries, key = { _, e -> e.id }) { _, entry ->
                        TimelineEntryRow(
                            entry = entry,
                            onToggleDone = { store.toggleDone(entry.id) },
                            onEdit = { editing = entry },
                            onDelete = { store.delete(entry.id) },
                        )
                    }
                    if (gIdx == groups.lastIndex) {
                        val endLabel = if (groups.size == 1) monthLabel else RemindStore.formatMonth(monthEntries.last().createdAtMs)
                        item(key = "month-bottom-$gIdx") {
                            TimelineMonthNode(label = endLabel, connectAbove = true, connectBelow = false, isFooter = true)
                        }
                    }
                }
                item(key = "bottom-pad") { Spacer(Modifier.height(28.dp)) }
            }
        }
    }

    if (adding) {
        RemindEditorDialog(
            title = "New Remind / Keep",
            initialKind = if (filter == RemindFilter.Keep) RemindKind.Keep else RemindKind.Reminded,
            initialText = "",
            onDismiss = { adding = false },
            onSave = { kind, text ->
                store.add(kind, text)
                adding = false
            },
        )
    }
    editing?.let { current ->
        RemindEditorDialog(
            title = "Edit ${current.kind.name}",
            initialKind = current.kind,
            initialText = current.content,
            onDismiss = { editing = null },
            onSave = { kind, text ->
                store.update(current.id, kind, text)
                editing = null
            },
        )
    }
}

@Composable
private fun TimelineMonthNode(
    label: String,
    connectAbove: Boolean,
    connectBelow: Boolean,
    isFooter: Boolean = false,
) {
    val c = MikaTheme.colors
    Row(
        Modifier.fillMaxWidth().height(46.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(56.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            if (connectAbove) {
                Box(
                    Modifier
                        .width(2.dp)
                        .fillMaxHeight(0.5f)
                        .align(Alignment.TopCenter)
                        .background(c.hair),
                )
            }
            if (connectBelow) {
                Box(
                    Modifier
                        .width(2.dp)
                        .fillMaxHeight(0.5f)
                        .align(Alignment.BottomCenter)
                        .background(c.hair),
                )
            }
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (isFooter) c.fill else c.surface)
                    .border(1.5.dp, if (isFooter) c.hair else c.accent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label.substringBefore(' '),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isFooter) c.ink3 else c.accent,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (isFooter) "End · $label" else label,
            style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold),
            color = if (isFooter) c.ink3 else c.ink2,
        )
    }
}

@Composable
private fun TimelineEntryRow(
    entry: RemindEntry,
    onToggleDone: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = MikaTheme.colors
    val isTask = entry.kind == RemindKind.Reminded
    val cardShape = RoundedCornerShape(16.dp)
    val stamp = remember(entry.createdAtMs) { RemindStore.formatFullStamp(entry.createdAtMs) }

    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        // Left vertical spine aligned with center of circle nodes
        Box(Modifier.width(56.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(c.hair))
            Box(
                Modifier
                    .padding(top = 8.dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (isTask && !entry.done) c.accent else c.ink3),
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f).padding(bottom = 14.dp)) {
            // Date header row above card (Hari · Tanggal Bulan Tahun · Jam)
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    stamp,
                    style = MikaType.Hint.copy(fontWeight = FontWeight.Medium),
                    color = c.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(if (isTask) c.accentSoft else c.fill)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        if (isTask) "Reminded" else "Keep",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isTask) c.accent else c.ink2,
                    )
                }
            }

            // Rounded card with rendered human-readable Markdown + symmetric Edit | Delete
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(c.surface)
                    .border(1.dp, c.hair, cardShape)
                    .padding(12.dp)
                    .alpha(if (entry.done) 0.65f else 1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (isTask) {
                        Box(
                            Modifier
                                .padding(top = 2.dp)
                                .size(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (entry.done) c.ok else c.fill)
                                .border(1.5.dp, if (entry.done) c.ok else c.ink3.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                .clickable(onClick = onToggleDone),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (entry.done) Icon(MikaIcons.Check, null, Modifier.size(14.dp), tint = c.onAccent)
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        MarkdownText(
                            markdown = entry.content,
                            style = MikaType.Body.copy(
                                color = if (entry.done) c.ink3 else c.ink,
                                textDecoration = if (entry.done) TextDecoration.LineThrough else TextDecoration.None,
                            ),
                        )
                    }
                }

                // Symmetrical Edit | Delete bar
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.fill)
                            .border(1.dp, c.hair, RoundedCornerShape(10.dp))
                            .clickable(onClick = onEdit),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(MikaIcons.Edit, null, Modifier.size(13.dp), tint = c.ink2)
                            Text("Edit", style = MikaType.Caption.copy(fontWeight = FontWeight.Medium), color = c.ink)
                        }
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.badSoft)
                            .clickable(onClick = onDelete),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(MikaIcons.Trash, null, Modifier.size(13.dp), tint = c.bad)
                            Text("Delete", style = MikaType.Caption.copy(fontWeight = FontWeight.Medium), color = c.bad)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemindEditorDialog(
    title: String,
    initialKind: RemindKind,
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (RemindKind, String) -> Unit,
) {
    val c = MikaTheme.colors
    var kind by remember { mutableStateOf(initialKind) }
    var text by remember { mutableStateOf(initialText) }

    MikaDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(RemindKind.Reminded, RemindKind.Keep).forEach { opt ->
                        val active = kind == opt
                        Box(
                            Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) c.accentSoft else c.fill)
                                .border(1.dp, if (active) c.accent else c.hair, RoundedCornerShape(10.dp))
                                .clickable { kind = opt },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                opt.name,
                                style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold),
                                color = if (active) c.accent else c.ink2,
                            )
                        }
                    }
                }
                MikaTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = {
                        Text(
                            if (kind == RemindKind.Reminded) "Tulis tugas (supports Markdown & LaTeX)..." else "Tulis catatan (supports Markdown & LaTeX)...",
                            color = c.ink3,
                        )
                    },
                    minLines = 3,
                    maxLines = 8,
                )
            }
        },
        actions = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.fill)
                        .border(1.dp, c.hair, RoundedCornerShape(12.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Cancel", style = MikaType.BodyStrong, color = c.ink, maxLines = 1)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (text.isNotBlank()) c.accent else c.fill)
                        .clickable(enabled = text.isNotBlank()) { onSave(kind, text) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Save", style = MikaType.BodyStrong, color = if (text.isNotBlank()) c.onAccent else c.ink3, maxLines = 1)
                }
            }
        },
    )
}
