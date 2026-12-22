package com.wangzan101.mika.chat.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import com.wangzan101.mika.ui.components.MikaDropdownDivider
import com.wangzan101.mika.ui.components.MikaDropdownItem
import com.wangzan101.mika.ui.components.MikaDropdownMenu
import com.wangzan101.mika.chat.GhostMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.core.frontdesk.DeskTaskView
import com.wangzan101.mika.ui.components.GlassBackdrop
import com.wangzan101.mika.ui.components.GlassSurface
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaSize
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.material3.DropdownMenu

/** 聊天页右上角 ⋮: rebuilt 100% matching cl0udly (top 3 quick tiles + feature list + collapsible More + Delete). */
@Composable
internal fun ChatMoreMenu(
    backdrop: GlassBackdrop?,
    onNew: () -> Unit,
    onRename: () -> Unit = {},
    pinned: Boolean = false,
    onTogglePin: () -> Unit = {},
    chapterCount: Int = 0,
    onChapters: () -> Unit = {},
    replySections: Boolean = false,
    onToggleReplySections: () -> Unit = {},
    onFiles: () -> Unit = {},
    onSaveMemory: () -> Unit = {},
    onCall: (() -> Unit)? = null,
    onRecords: () -> Unit,
    onCallSettings: () -> Unit,
    onExport: (() -> Unit)? = null,
    engineLabel: String? = null,
    onToggleEngine: (() -> Unit)? = null,
    scopeLabel: String? = null,
    onCycleScope: (() -> Unit)? = null,
    memoryEnabled: Boolean = true,
    onToggleMemory: () -> Unit = {},
    ghostMode: GhostMode = GhostMode.Off,
    onSelectGhost: (GhostMode) -> Unit = {},
    onExitGhost: () -> Unit = {},
    onTimeline: () -> Unit = {},
    onFork: (() -> Unit)? = null,
    onCompact: () -> Unit = {},
    onRestartServer: () -> Unit = {},
    onArchive: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    bare: Boolean = false,
) {
    val c = MikaTheme.colors
    var open by remember { mutableStateOf(false) }
    var moreExpanded by remember { mutableStateOf(false) }
    var ghostExpanded by remember { mutableStateOf(false) }
    val label = stringResource(R.string.more)
    val panelBg = if (c.isDark) Color(0xFF141518) else c.surface
    val panelEdge = if (c.isDark) Color.White.copy(alpha = 0.12f) else c.hair
    Box {
        if (bare) {
            Box(
                Modifier.size(width = 40.dp, height = MikaSize.IconButton)
                    .clip(CircleShape)
                    .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = label) {
                        moreExpanded = false; ghostExpanded = false; open = true
                    }
                    .testTag("chat-more"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MikaIcons.MoreVertical, label, Modifier.size(21.dp), tint = c.ink)
            }
        } else GlassSurface(modifier = Modifier.size(MikaSize.IconButton), backdrop = backdrop, shape = CircleShape) {
            Box(
                Modifier.fillMaxSize().clip(CircleShape).clickable(onClickLabel = label) {
                    moreExpanded = false; ghostExpanded = false; open = true
                }.testTag("chat-more"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MikaIcons.MoreVertical, label, Modifier.size(21.dp), tint = c.ink)
            }
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(18.dp),
            containerColor = panelBg,
            tonalElevation = 0.dp,
            shadowElevation = 14.dp,
            border = androidx.compose.foundation.BorderStroke(0.9.dp, panelEdge),
            modifier = Modifier.widthIn(min = 240.dp, max = 280.dp),
        ) {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                // Top 3 symmetric quick-action tiles: New chat | Rename | Pin
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                ) {
                    QuickTile(MikaIcons.Plus, "New chat", Modifier.weight(1f)) { open = false; onNew() }
                    QuickTile(MikaIcons.Edit, "Rename", Modifier.weight(1f)) { open = false; onRename() }
                    QuickTile(MikaIcons.Pin, if (pinned) "Unpin" else "Pin", Modifier.weight(1f), active = pinned) { open = false; onTogglePin() }
                }

                // Primary cl0udly items (no dividers between rows; Git & Changes removed per user request)
                if (chapterCount > 0) {
                    Cl0udlyMenuRow("Chapters ($chapterCount)", MikaIcons.Pin) { open = false; onChapters() }
                }
                Cl0udlyMenuRow(
                    if (replySections) "No sections" else "Section cards",
                    MikaIcons.Sections,
                ) { open = false; onToggleReplySections() }
                Cl0udlyMenuRow("Files", MikaIcons.FileDoc) { open = false; onFiles() }
                Cl0udlyMenuRow("Save to memory", MikaIcons.Spark) { open = false; onSaveMemory() }
                if (engineLabel != null && onToggleEngine != null) {
                    Cl0udlyMenuRow(engineLabel, MikaIcons.Terminal) { open = false; onToggleEngine() }
                }
                if (scopeLabel != null && onCycleScope != null) {
                    Cl0udlyMenuRow(scopeLabel, MikaIcons.Book) { open = false; onCycleScope() }
                }
                if (onCall != null) {
                    Cl0udlyMenuRow("Call", MikaIcons.Handset) { open = false; onCall() }
                }

                // Collapsible More ⌄ group
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { moreExpanded = !moreExpanded }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
                ) {
                    Icon(MikaIcons.MoreVertical, null, Modifier.size(18.dp), tint = c.ink3)
                    Text("More", fontSize = 15.sp, color = c.ink2, modifier = Modifier.weight(1f))
                    Icon(
                        MikaIcons.ChevronDown,
                        null,
                        Modifier.size(15.dp).rotate(if (moreExpanded) 180f else 0f),
                        tint = c.ink3,
                    )
                }

                if (moreExpanded) {
                    Column(Modifier.padding(start = 6.dp)) {
                        Cl0udlyMenuRow(
                            if (memoryEnabled) "Turn off memory here" else "Turn on memory here",
                            MikaIcons.Snowflake,
                        ) { open = false; onToggleMemory() }
                        Cl0udlyMenuRow(
                            if (ghostMode == GhostMode.Off) "Private / Ghost" else "Ghost: ${ghostMode.name}",
                            MikaIcons.EyeOff,
                            tint = if (ghostMode != GhostMode.Off) c.accent else null,
                        ) { ghostExpanded = !ghostExpanded }
                        if (ghostExpanded) {
                            Column(Modifier.padding(start = 16.dp)) {
                                Cl0udlyMenuRow("With memory (read-only)", MikaIcons.Eye) { open = false; onSelectGhost(GhostMode.WithMemory) }
                                Cl0udlyMenuRow("Pure (no memory)", MikaIcons.EyeOff) { open = false; onSelectGhost(GhostMode.Pure) }
                                if (ghostMode != GhostMode.Off) {
                                    Cl0udlyMenuRow("Exit ghost mode", MikaIcons.Close, tint = c.bad) { open = false; onExitGhost() }
                                }
                            }
                        }
                        Cl0udlyMenuRow(stringResource(R.string.voicecall_records), MikaIcons.Clock) { open = false; onRecords() }
                        Cl0udlyMenuRow(stringResource(R.string.voicecall_settings), MikaIcons.Handset) { open = false; onCallSettings() }
                        onExport?.let { export ->
                            Cl0udlyMenuRow(stringResource(R.string.export_conversation), MikaIcons.Share) { open = false; export() }
                        }
                        Cl0udlyMenuRow("Timeline", MikaIcons.Clock) { open = false; onTimeline() }
                        onFork?.let { fork ->
                            Cl0udlyMenuRow("Fork", MikaIcons.Branch) { open = false; fork() }
                        }
                        Cl0udlyMenuRow("Compact context", MikaIcons.Scroll) { open = false; onCompact() }
                        Cl0udlyMenuRow("Restart server", MikaIcons.Refresh) { open = false; onRestartServer() }
                        onArchive?.let { arch ->
                            Cl0udlyMenuRow("Archive", MikaIcons.Archive) { open = false; arch() }
                        }
                    }
                }

                if (onDelete != null) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp, horizontal = 8.dp).height(0.8.dp).background(panelEdge))
                    Cl0udlyMenuRow("Delete", MikaIcons.Trash, tint = c.bad) { open = false; onDelete() }
                }
            }
        }
    }
}

@Composable
private fun QuickTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val c = MikaTheme.colors
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) c.accentSoft else c.fill)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, label, Modifier.size(18.dp), tint = if (active) c.accent else c.ink)
        Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = if (active) c.accent else c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Cl0udlyMenuRow(
    label: String,
    icon: ImageVector,
    tint: Color? = null,
    onClick: () -> Unit,
) {
    val c = MikaTheme.colors
    val fg = tint ?: c.ink
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, Modifier.size(19.dp), tint = tint ?: c.ink2)
        Text(label, fontSize = 15.sp, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

/** 顶栏三块玻璃的形状:圆角收一点,不做成胶囊。 */
internal val TopBarShape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)

/** 顶栏玻璃块里的一个图标:没有自己的底,按下只有水波。 */
@Composable
internal fun TopBarIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tag: String,
    badge: Boolean = false,
    tint: androidx.compose.ui.graphics.Color? = null,
    onClick: () -> Unit,
) {
    val c = MikaTheme.colors
    Box(
        Modifier.size(width = 44.dp, height = MikaSize.IconButton + 4.dp).clip(TopBarShape)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = label, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, Modifier.size(MikaSize.Icon), tint = tint ?: c.ink)
        if (badge) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 9.dp).size(8.dp)
                    .background(c.bg, CircleShape).padding(1.dp).background(c.accent, CircleShape),
            )
        }
    }
}

/**
 * Top bar two-mode incognito (Ghost) button + dropdown menu:
 * 1) [GhostMode.WithMemory] (read saved memory read-only, save nothing)
 * 2) [GhostMode.Pure] (blank session with zero memory/profile/vault)
 */
@Composable
internal fun GhostModeTopBarButton(
    mode: GhostMode,
    onSelectMode: (GhostMode) -> Unit,
    onExit: () -> Unit,
) {
    val c = MikaTheme.colors
    var open by remember { mutableStateOf(false) }
    val active = mode != GhostMode.Off
    val label = stringResource(R.string.ghost_mode)
    Box {
        TopBarIcon(
            icon = MikaIcons.EyeOff,
            label = label,
            tag = "chat-ghost-toggle",
            badge = active,
            tint = if (active) c.accent else c.ink,
        ) { open = true }
        MikaDropdownMenu(open, { open = false }, minWidth = 236.dp) {
            MikaDropdownItem(
                label = stringResource(R.string.ghost_mode_with_memory),
                subtitle = stringResource(R.string.ghost_mode_with_memory_desc),
                icon = MikaIcons.Eye,
                selected = mode == GhostMode.WithMemory,
                showDividerBelow = true,
                onClick = { open = false; onSelectMode(GhostMode.WithMemory) },
                modifier = Modifier.testTag("ghost-opt-memory"),
            )
            MikaDropdownItem(
                label = stringResource(R.string.ghost_mode_pure),
                subtitle = stringResource(R.string.ghost_mode_pure_desc),
                icon = MikaIcons.EyeOff,
                selected = mode == GhostMode.Pure,
                showDividerBelow = active,
                onClick = { open = false; onSelectMode(GhostMode.Pure) },
                modifier = Modifier.testTag("ghost-opt-pure"),
            )
            if (active) {
                MikaDropdownDivider()
                MikaDropdownItem(
                    label = stringResource(R.string.ghost_exit),
                    icon = MikaIcons.Close,
                    tint = c.bad,
                    showDividerBelow = false,
                    onClick = { open = false; onExit() },
                    modifier = Modifier.testTag("ghost-opt-exit"),
                )
            }
        }
    }
}

/** Compact Mika glass status pill displayed below TopBar while an ephemeral Ghost chat is active. */
@Composable
internal fun GhostModeBannerPill(
    mode: GhostMode,
    backdrop: GlassBackdrop?,
    onSwitchMode: (GhostMode) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (mode == GhostMode.Off) return
    val c = MikaTheme.colors
    val nextMode = if (mode == GhostMode.WithMemory) GhostMode.Pure else GhostMode.WithMemory
    Row(
        modifier.fillMaxWidth().padding(bottom = 4.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        GlassSurface(backdrop = backdrop, modifier = Modifier.testTag("chat-ghost-pill")) {
            Row(
                Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    Modifier
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                        .clickable(onClickLabel = stringResource(R.string.ghost_switch_mode)) { onSwitchMode(nextMode) }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        if (mode == GhostMode.WithMemory) MikaIcons.Eye else MikaIcons.EyeOff,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = c.accent,
                    )
                    Text(
                        stringResource(
                            if (mode == GhostMode.WithMemory) R.string.ghost_banner_with_memory else R.string.ghost_banner_pure,
                        ),
                        style = MikaType.Hint,
                        color = c.ink,
                    )
                }
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(c.fill)
                        .clickable(onClickLabel = stringResource(R.string.ghost_exit), onClick = onExit)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .testTag("chat-ghost-exit"),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(MikaIcons.Close, null, Modifier.size(11.dp), tint = c.ink2)
                        Spacer(Modifier.width(3.dp))
                        Text(stringResource(R.string.ghost_exit), style = MikaType.Hint, color = c.ink2)
                    }
                }
            }
        }
    }
}

// Menu items rendered by MikaDropdownItem above.

/** 前台在这个对话里派过的一件事:[goal] 是交给后台的原话,[view] 是它此刻还在前台名单上时的样子。 */
internal data class DeskTaskItem(val taskId: String, val goal: String, val view: DeskTaskView?)

/**
 * 这个对话里前台派过的每件事,新派的在上。派单记在每一轮的 [Exchange.deskTasks] 里
 * (汇报那一轮的第一件是被汇报的那件,不算新派);还在前台名单上的补上它此刻的样子。
 */
internal fun deskTaskItems(exchanges: List<Exchange>, active: List<DeskTaskView>): List<DeskTaskItem> {
    val goals = LinkedHashMap<String, String>()
    exchanges.forEach { ex -> ex.deskCards.forEach { goals.putIfAbsent(it, ex.goal) } }
    active.forEach { goals.putIfAbsent(it.taskId, it.goal.orEmpty()) }
    val views = active.associateBy { it.taskId }
    return goals.map { (id, goal) ->
        val view = views[id]
        DeskTaskItem(id, view?.goal?.takeIf(String::isNotBlank) ?: goal, view)
    }.asReversed()
}

/** 「这个对话里的事」:每件一行(名字、原话、还在办的标阶段);点一行进它的运行记录。[titles] 是各件会话起好的标题。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeskTasksSheet(items: List<DeskTaskItem>, titles: Map<String, String>, onPick: (DeskTaskItem) -> Unit, onDismiss: () -> Unit) {
    val c = MikaTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp).testTag("desk-tasks-sheet")) {
            Text(stringResource(R.string.chat_menu_tasks), Modifier.padding(horizontal = 16.dp), style = MikaType.BodyStrong, color = c.ink)
            if (items.isEmpty()) {
                Text(
                    stringResource(R.string.desk_tasks_empty),
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MikaType.Caption, color = c.ink3,
                )
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                itemsIndexed(items, key = { _, it -> it.taskId }) { i, item ->
                    val title = item.view?.title?.takeIf(String::isNotBlank) ?: titles[item.taskId] ?: item.goal
                    val phase = item.view?.let { deskPhaseStyle(it) }
                    ListRow(
                        MikaIcons.ListChecks, title,
                        subtitle = item.goal.takeIf { it.isNotBlank() && it != title },
                        first = i == 0,
                        detail = phase?.label,
                        detailColor = phase?.fg ?: c.ink3,
                        onClick = { onPick(item) },
                        modifier = Modifier.testTag("desk-task-item"),
                    )
                }
            }
        }
    }
}
