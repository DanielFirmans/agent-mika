package com.wangzan101.mika.memory.ui

import com.wangzan101.mika.i18n.ClockFormat
import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.i18n.trPlural
import androidx.compose.ui.res.stringResource
import com.wangzan101.mika.ui.components.keepsKeyboard
import com.wangzan101.mika.ui.components.KeyboardDismissArea
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.MikaDropdownItem
import com.wangzan101.mika.ui.components.MikaDropdownMenu
import com.wangzan101.mika.ui.components.MikaNoticeDialog
import com.wangzan101.mika.ui.components.MikaTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.core.learn.knowledge.GuideCatalog
import com.wangzan101.mika.core.learn.memory.MemoryKind
import com.wangzan101.mika.core.learn.memory.MemoryStore
import com.wangzan101.mika.core.learn.memory.TaskMemory
import com.wangzan101.mika.memory.MemoryRuntime
import com.wangzan101.mika.memory.MemoryScope
import com.wangzan101.mika.ui.components.ActionSheet
import com.wangzan101.mika.ui.components.BarIconButton
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.EmptyNote
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.RowActions
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.RowValue
import com.wangzan101.mika.ui.components.SearchField
import com.wangzan101.mika.ui.components.SegmentedControl
import com.wangzan101.mika.ui.components.SheetAction
import com.wangzan101.mika.ui.components.SubPage
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.wangzan101.mika.browser.ui.WebSitesState
import com.wangzan101.mika.settings.ui.RoutesScreen
import com.wangzan101.mika.settings.ui.WebSitesScreen
import com.wangzan101.mika.settings.ui.models.edit
import com.wangzan101.mika.skills.ui.SkillImportRequest
import com.wangzan101.mika.skills.ui.SkillImportScreen
import com.wangzan101.mika.skills.ui.SkillMarketScreen
import com.wangzan101.mika.skills.ui.SkillsSection
import com.wangzan101.mika.ui.Route
import com.wangzan101.mika.core.learn.replay.Route as LearnedRoute

private val SEGMENT_TAGS = Segment.entries.map { "segment-${it.name}" }

/** 记忆按类别分组的顺序和小标题。 */
private val KIND_GROUPS get() = listOf(MemoryKind.fact to tr(R.string.memory_about_you), MemoryKind.preference to tr(R.string.memory_preferences), MemoryKind.procedure to tr(R.string.memory_procedures))
private val KIND_NAMES get() = listOf(tr(R.string.memory_fact), tr(R.string.memory_preferences), tr(R.string.memory_procedures))

private enum class MemoryDataPage { Home, WebSites, Routes }

/** 记忆和个人技能的首次加载会读盘解密。 */
@Composable
internal fun rememberMemoryViewModel(runtime: MemoryRuntime): State<MemoryViewModel?> {
    val scope = rememberCoroutineScope()
    return produceState<MemoryViewModel?>(null, runtime) {
        value = withContext(Dispatchers.IO) {
            val bundled = GuideCatalog.loadBundled()
            MemoryViewModel(
                runtime.store(), runtime.settings(), runtime.skills(), scope, runtime.file().brokenNotice,
                wipe = { runtime.scope.launch(Dispatchers.IO) { runtime.wipeAll() } },
                onForgotten = { id -> runtime.scope.launch(Dispatchers.IO) { runtime.stripMemory(setOf(id)) } },
                runnableScripts = bundled.runnableScripts(),
                appDrafts = runtime.appKnowledge(),
                builtinSkillNames = bundled.items.map { it.name }.toSet(),
                taskMemory = runtime.taskMemory(),
            )
        }
    }
}

/** 记忆与数据:保留原来的记忆 / 技能 / 待确认主页,网站登录和操作路线从这里各进一层。 */
@Composable
fun MemoryDataScreen(
    vm: MemoryViewModel,
    webSites: WebSitesState,
    routes: List<LearnedRoute>?,
    onClearRoutes: () -> Unit,
    onBack: () -> Unit,
    importRequest: SkillImportRequest? = null,
    /** 收下导入的路线;第二个参数为真表示覆盖本机同一路线。 */
    onImportRoute: (LearnedRoute, Boolean) -> Unit = { _, _ -> },
    onDeleteRoute: (LearnedRoute) -> Unit = {},
    onRestoreRoute: (LearnedRoute) -> Unit = {},
) {
    var page by rememberSaveable { mutableStateOf(MemoryDataPage.Home) }
    val toHome = { page = MemoryDataPage.Home }
    if (page != MemoryDataPage.Home) BackHandler(onBack = toHome)
    when (page) {
        MemoryDataPage.Home -> MemoryScreen(
            vm, onBack,
            webSitesCount = webSites.sites.size, onOpenWebSites = { page = MemoryDataPage.WebSites },
            routes = routes?.size, onOpenRoutes = { page = MemoryDataPage.Routes },
            importRequest = importRequest,
        )
        MemoryDataPage.WebSites -> WebSitesScreen(webSites, onBack = toHome)
        MemoryDataPage.Routes -> RoutesScreen(
            routes, onClear = onClearRoutes, onBack = toHome, onImport = onImportRoute,
            onDelete = onDeleteRoute, onRestore = onRestoreRoute,
        )
    }
}

/** 设置 →「记忆与数据」:看得见、改得了、删得掉。分三段:记忆、技能(内容在 [SkillsSection])、待确认。 */
@Composable
fun MemoryScreen(
    vm: MemoryViewModel,
    onBack: () -> Unit,
    webSitesCount: Int? = null,
    onOpenWebSites: () -> Unit = {},
    routes: Int? = null,
    onOpenRoutes: () -> Unit = {},
    /** 系统分享来的技能文件:进来就打开导入页预览它。 */
    importRequest: SkillImportRequest? = null,
) {
    var market by rememberSaveable { mutableStateOf(false) }
    var importing by rememberSaveable(importRequest) { mutableStateOf(importRequest != null) }
    if (market) {
        SkillMarketScreen(vm, onBack = { market = false })
        return
    }
    if (importing) {
        SkillImportScreen(vm, onBack = { importing = false }, request = importRequest)
        return
    }
    val ui by vm.ui.collectAsState()
    val tasks by vm.tasks.collectAsState()
    var showMap by rememberSaveable { mutableStateOf(importRequest == null) }
    BackHandler { if (!showMap) showMap = true else onBack() }
    var pickedNode by remember { mutableStateOf<MemNode?>(null) }
    val ctx = LocalContext.current
    val focusStore = remember(ctx) { (ctx.applicationContext as? com.wangzan101.mika.MikaApp)?.focusProfiles }
    val focusProfiles by (focusStore?.profiles ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList()) }).collectAsState()
    val activeFocusId by (focusStore?.activeId ?: remember { kotlinx.coroutines.flow.MutableStateFlow("") }).collectAsState()
    val profilePairs = remember(focusProfiles) {
        if (focusProfiles.isNotEmpty()) focusProfiles.map { it.id to it.name }
        else listOf("work" to "Work", "private" to "Private")
    }
    var scopeFilter by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedProfileId = remember(scopeFilter, activeFocusId, profilePairs) {
        scopeFilter?.takeIf { id -> profilePairs.any { it.first == id } }
            ?: profilePairs.firstOrNull { it.first == activeFocusId }?.first
            ?: profilePairs.first().first
    }
    val selectedProfileLabel = remember(selectedProfileId, profilePairs) {
        profilePairs.firstOrNull { it.first == selectedProfileId }?.second ?: "Work"
    }
    val otherProfiles = remember(selectedProfileId, profilePairs) {
        profilePairs.filter { it.first != selectedProfileId }
    }
    var profileMenuOpen by remember { mutableStateOf(false) }
    var copyMenuOpen by remember { mutableStateOf(false) }
    val copyToProfile: (Row, String, String) -> Unit = { row, targetId, targetLabel ->
        val nextKeywords = MemoryScope.withProfile(row.keywords, targetId)
        val err = vm.save(null, row.kind, row.content, nextKeywords)
        val msg = err ?: tr(R.string.memory_copied_to, targetLabel)
        android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show()
    }
    var mapEditing by remember { mutableStateOf<Row?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val searchable = ui.segment != Segment.Skills

    if (showMap) {
        val c = MikaTheme.colors
        val scopedRows = remember(ui.rows, selectedProfileId, profilePairs) {
            ui.rows.filter { MemoryScope.resolveProfileId(it.keywords, profilePairs) == selectedProfileId }
        }
        val shelves = remember(scopedRows, ui.skills, tasks, selectedProfileId, profilePairs) {
            val isDefaultTab = selectedProfileId == profilePairs.firstOrNull()?.first
            listOf(
                "About you" to scopedRows.filter { it.kind == MemoryKind.fact }.map { it.content },
                "Preferences" to scopedRows.filter { it.kind == MemoryKind.preference }.map { it.content },
                "Procedures" to scopedRows.filter { it.kind == MemoryKind.procedure }.map { it.content },
                "Skills" to if (isDefaultTab) ui.skills.installed.map { it.name } else emptyList(),
                "Tasks" to if (isDefaultTab) tasks.map { it.conclusion.ifBlank { it.goal } } else emptyList(),
            ).filter { it.second.isNotEmpty() }
        }
        val totalFacts = shelves.sumOf { it.second.size }
        Box(Modifier.fillMaxSize().background(c.bg).statusBarsPadding().navigationBarsPadding()) {
            MemoryGraphView(
                shelves = shelves,
                colors = GraphColors(
                    line = c.hair,
                    text = c.ink,
                    dim = c.ink3,
                    accent = if (c.isDark) Color(0xFFF1EFE9) else Color(0xFF18181A),
                    node = if (c.isDark) Color(0xFFE5E5E0) else Color(0xFF3A3A3C),
                ),
                modifier = Modifier.fillMaxSize(),
                onSelect = { pickedNode = it },
            )
            // Top bar matching cl0udly Memory Map + Scope filter strip
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(c.surface).border(1.dp, c.hair, CircleShape).clickable(onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MikaIcons.Back, contentDescription = "Back", tint = c.ink, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(c.surface).border(1.dp, c.hair, CircleShape).clickable { importing = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MikaIcons.Download, contentDescription = "Import", tint = c.ink, modifier = Modifier.size(18.dp))
                    }
                }
                // Clickable "Memory <Profile> ⌄" dropdown matching the sidebar profile switcher.
                Box(Modifier.padding(top = 12.dp)) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { profileMenuOpen = true }
                            .padding(end = 8.dp, top = 2.dp, bottom = 2.dp)
                            .testTag("memory-profile-dropdown"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "${stringResource(R.string.memory_memory)} $selectedProfileLabel",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = c.ink,
                            maxLines = 1,
                        )
                        Icon(
                            MikaIcons.ChevronDown,
                            contentDescription = null,
                            tint = c.ink2,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    MikaDropdownMenu(expanded = profileMenuOpen, onDismissRequest = { profileMenuOpen = false }) {
                        profilePairs.forEachIndexed { idx, (id, label) ->
                            MikaDropdownItem(
                                label = label,
                                selected = selectedProfileId == id,
                                trailingIcon = if (selectedProfileId == id) MikaIcons.Check else null,
                                showDividerBelow = idx < profilePairs.lastIndex,
                                onClick = {
                                    scopeFilter = id
                                    pickedNode = null
                                    profileMenuOpen = false
                                },
                            )
                        }
                    }
                }
            }
            // Bottom info + symmetric Edit/Delete + More pill matching cl0udly Memory Map
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pickedNode?.takeIf { it.kind > 0 }?.let { n ->
                    val matchedRow = remember(n, scopedRows) {
                        if (n.kind == 2) scopedRows.firstOrNull { it.content == n.label } else null
                    }
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surface).border(1.dp, c.hair, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column {
                            Text(n.label, fontSize = 14.sp, color = c.ink, fontWeight = if (n.kind == 1) FontWeight.SemiBold else FontWeight.Normal)
                            val meta = buildString {
                                if (n.kind == 2 && n.shelfName.isNotEmpty()) append(n.shelfName)
                                matchedRow?.let {
                                    val pid = MemoryScope.resolveProfileId(it.keywords, profilePairs)
                                    val sc = profilePairs.firstOrNull { p -> p.first == pid }?.second ?: return@let
                                    if (isNotEmpty()) append(" · ")
                                    append(sc)
                                }
                            }
                            if (meta.isNotEmpty()) Text(meta, fontSize = 12.sp, color = c.ink3)
                        }
                        if (matchedRow != null) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(c.fill)
                                        .border(1.dp, c.hair, RoundedCornerShape(10.dp))
                                        .clickable { mapEditing = matchedRow },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(stringResource(R.string.edit_it), style = MikaType.Caption.copy(fontWeight = FontWeight.Medium), color = c.ink)
                                }
                                if (otherProfiles.isNotEmpty()) {
                                    Box(Modifier.weight(1f)) {
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .height(36.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(c.accentSoft)
                                                .clickable {
                                                    if (otherProfiles.size == 1) {
                                                        val (tid, tlabel) = otherProfiles.first()
                                                        copyToProfile(matchedRow, tid, tlabel)
                                                    } else {
                                                        copyMenuOpen = true
                                                    }
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                if (otherProfiles.size == 1) tr(R.string.memory_copy_to, otherProfiles.first().second)
                                                else stringResource(R.string.chat_copy),
                                                style = MikaType.Caption.copy(fontWeight = FontWeight.Medium),
                                                color = c.accent,
                                                maxLines = 1,
                                            )
                                        }
                                        if (otherProfiles.size > 1) {
                                            MikaDropdownMenu(expanded = copyMenuOpen, onDismissRequest = { copyMenuOpen = false }) {
                                                otherProfiles.forEachIndexed { idx, (tid, tlabel) ->
                                                    MikaDropdownItem(
                                                        label = tr(R.string.memory_copy_to, tlabel),
                                                        showDividerBelow = idx < otherProfiles.lastIndex,
                                                        onClick = {
                                                            copyMenuOpen = false
                                                            copyToProfile(matchedRow, tid, tlabel)
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(c.badSoft)
                                        .clickable { vm.delete(matchedRow.id); pickedNode = null },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(stringResource(R.string.confirm_delete), style = MikaType.Caption.copy(fontWeight = FontWeight.Medium), color = c.bad)
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (totalFacts == 0) "Nothing saved yet" else "$totalFacts facts on ${shelves.size} shelves",
                        fontSize = 13.sp,
                        color = c.ink3,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp)).background(c.surface).border(1.dp, c.hair, RoundedCornerShape(999.dp))
                            .clickable { showMap = false }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        Text("More", fontSize = 14.sp, color = c.ink, fontWeight = FontWeight.Medium)
                    }
                }
            }
            mapEditing?.let { r ->
                EditDialog(stringResource(R.string.edit_it), r.content, r.keywords, onDismiss = { mapEditing = null }) { content, keywords, kind ->
                    val res = vm.save(r.id, kind, content, keywords)
                    if (res == null) pickedNode = null
                    res
                }
            }
        }
        return
    }

    SubPage(
        stringResource(R.string.settings_memory_data), onBack = { showMap = true },
        right = if (searchable) ({
            BarIconButton(MikaIcons.Search, stringResource(R.string.search), { searching = !searching; if (!searching) vm.search("") })
        }) else null,
    ) {
        ui.brokenNotice?.let {
            GroupCard { Text(stringResource(R.string.memory_unreadable), Modifier.padding(16.dp), style = MikaType.Caption, color = MikaTheme.colors.warn) }
        }

        val pendingLabel = if (ui.pendingCount > 0) stringResource(R.string.memory_pending_n, ui.pendingCount) else stringResource(R.string.memory_pending)
        SegmentedControl(
            listOf(stringResource(R.string.memory_memory), stringResource(R.string.memory_skills), pendingLabel), Segment.entries.indexOf(ui.segment), { vm.select(Segment.entries[it]) },
            tags = SEGMENT_TAGS,
        )
        if (searchable && (searching || ui.query.isNotEmpty())) {
            SearchField(ui.query, vm::search, stringResource(R.string.search), Modifier.testTag("memory-search"))
        }

        when (ui.segment) {
            Segment.Memories -> MemoryEntries(
                vm = vm,
                ui = ui.copy(rows = ui.rows.filter { MemoryScope.resolveProfileId(it.keywords, profilePairs) == selectedProfileId }),
                defaultProfileId = selectedProfileId,
                otherProfiles = otherProfiles,
                onCopyToProfile = copyToProfile,
            )
            Segment.Skills -> SkillsSection(vm, ui.skills, pending = false, onMarket = { market = true }, onImport = { importing = true })
            Segment.Pending -> {
                if (ui.pendingCount == 0) {
                    GroupLabel("")
                    EmptyNote(stringResource(R.string.memory_nothing_pending))
                }
                if (ui.pending.isNotEmpty()) {
                    GroupLabel(stringResource(R.string.memory_pending_title))
                    GroupCard {
                        ui.pending.forEachIndexed { i, r ->
                            Column {
                                MemoryRow(r, first = i == 0, onClick = null)
                                RowActions {
                                    MikaButton(stringResource(R.string.ok_yes), { vm.approve(r.id) }, size = ButtonSize.Small)
                                    MikaButton(stringResource(R.string.no_thanks), { vm.reject(r.id) }, kind = ButtonKind.Tonal, size = ButtonSize.Small)
                                }
                            }
                        }
                    }
                }
                SkillsSection(vm, ui.skills, pending = true)
            }
        }

        GroupLabel(stringResource(R.string.memory_switches))
        GroupCard {
            SwitchRow(stringResource(R.string.memory_use), stringResource(R.string.memory_use_sub), ui.switches.useMemory, first = true) { on -> vm.setSwitches { it.copy(useMemory = on) } }
            SwitchRow(stringResource(R.string.memory_auto), stringResource(R.string.memory_auto_sub), ui.switches.autoRemember) { on -> vm.setSwitches { it.copy(autoRemember = on) } }
            SwitchRow(stringResource(R.string.memory_infer), stringResource(R.string.memory_infer_sub), ui.switches.inferMemories) { on -> vm.setSwitches { it.copy(inferMemories = on) } }
            SwitchRow(stringResource(R.string.memory_learn), stringResource(R.string.memory_learn_sub), ui.switches.learnSkills) { on -> vm.setSwitches { it.copy(learnSkills = on) } }
            SwitchRow(stringResource(R.string.memory_tasks), stringResource(R.string.memory_tasks_sub), ui.switches.rememberTasks) { on -> vm.setSwitches { it.copy(rememberTasks = on) } }
        }
        TaskMemoriesSection(vm)
        if (webSitesCount != null || routes != null) {
            GroupLabel(stringResource(R.string.settings_saved_data))
            GroupCard {
                var first = true
                fun take(): Boolean = first.also { first = false }
                webSitesCount?.let {
                    ListRow(MikaIcons.Globe, stringResource(R.string.settings_web_logins), first = take(), onClick = onOpenWebSites) {
                        RowValue(trPlural(R.plurals.settings_count_sites, it))
                        RowChevron()
                    }
                }
                routes?.let {
                    ListRow(MikaIcons.Route, stringResource(R.string.settings_routes), first = take(), onClick = onOpenRoutes) {
                        RowValue(trPlural(R.plurals.settings_count_routes, it))
                        RowChevron()
                    }
                }
            }
        }
        GroupCard {
            ListRow(MikaIcons.Close, stringResource(R.string.routes_clear_all), first = true, titleColor = MikaTheme.colors.bad, tone = TileTone.Bad, onClick = vm::requestClear)
        }
    }

    MemoryMessage(vm, ui.message)
    if (ui.clearStage > 0) {
        MikaDialog(
            onDismissRequest = vm::cancelClear,
            title = { Text(if (ui.clearStage == 1) stringResource(R.string.memory_clear_q) else stringResource(R.string.memory_clear_sure)) },
            text = { Text(if (ui.clearStage == 1) stringResource(R.string.memory_clear_body) else stringResource(R.string.memory_clear_final)) },
            confirmButton = { TextButton(vm::confirmClear, Modifier.testTag("confirm-clear")) { Text(if (ui.clearStage == 1) stringResource(R.string.chat_continue) else stringResource(R.string.routes_clear_all)) } },
            dismissButton = { TextButton(vm::cancelClear) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** 跨会话任务摘要(任务结束自动记的):看得见、删得掉。没有就不占地方。 */
@Composable
private fun TaskMemoriesSection(vm: MemoryViewModel) {
    val tasks by vm.tasks.collectAsState()
    if (tasks.isEmpty()) return
    var acting by remember { mutableStateOf<TaskMemory?>(null) }
    GroupLabel(stringResource(R.string.memory_tasks_title))
    GroupCard {
        tasks.forEachIndexed { i, t ->
            val subtitle = listOfNotNull(
                ClockFormat.dateTime(t.createdAt),
                t.conclusion.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            ListRow(null, t.goal, subtitle, first = i == 0, onClick = { acting = t })
        }
    }
    acting?.let { t ->
        ActionSheet(
            t.goal,
            listOf(SheetAction(stringResource(R.string.confirm_delete), destructive = true) { vm.deleteTask(t.id); acting = null }),
            onDismiss = { acting = null },
        )
    }
}

@Composable
internal fun MemoryEntries(
    vm: MemoryViewModel,
    ui: MemoryUi,
    allowAdd: Boolean = true,
    defaultProfileId: String? = null,
    otherProfiles: List<Pair<String, String>> = emptyList(),
    onCopyToProfile: ((Row, String, String) -> Unit)? = null,
) {
    var editing by remember { mutableStateOf<Row?>(null) }
    var acting by remember { mutableStateOf<Row?>(null) }
    var adding by remember { mutableStateOf(false) }

    if (ui.rows.isEmpty()) {
        GroupLabel("")
        EmptyNote(if (ui.query.isBlank()) stringResource(R.string.memory_empty) else stringResource(R.string.not_found))
    }
    KIND_GROUPS.forEach { (kind, label) ->
        val rows = ui.rows.filter { it.kind == kind }
        if (rows.isNotEmpty()) {
            GroupLabel(label)
            GroupCard {
                rows.forEachIndexed { i, r ->
                    MemoryRow(r, first = i == 0, onClick = { acting = r })
                }
            }
        }
    }
    if (allowAdd) {
        GroupLabel("")
        GroupCard {
            ListRow(MikaIcons.Plus, stringResource(R.string.memory_add), first = true, titleColor = MikaTheme.colors.accent, tone = TileTone.Accent, onClick = { adding = true })
        }
    }

    acting?.let { r ->
        ActionSheet(
            r.content,
            buildList {
                add(SheetAction(stringResource(R.string.edit_it)) { editing = r })
                add(SheetAction(if (r.pinned) stringResource(R.string.unpin) else stringResource(R.string.pin)) { vm.setPinned(r.id, !r.pinned) })
                if (onCopyToProfile != null) {
                    otherProfiles.forEach { (tid, tlabel) ->
                        add(SheetAction(tr(R.string.memory_copy_to, tlabel)) { onCopyToProfile(r, tid, tlabel) })
                    }
                }
                add(SheetAction(stringResource(R.string.confirm_delete), destructive = true) { vm.delete(r.id) })
            },
            onDismiss = { acting = null },
        )
    }
    editing?.let { r ->
        EditDialog(stringResource(R.string.edit_it), r.content, r.keywords, onDismiss = { editing = null }) { content, keywords, kind -> vm.save(r.id, kind, content, keywords) }
    }
    if (adding) {
        EditDialog(stringResource(R.string.memory_add), "", emptyList(), onDismiss = { adding = false }, withKind = true) { content, keywords, kind ->
            val tagged = if (defaultProfileId != null) MemoryScope.withProfile(keywords, defaultProfileId) else keywords
            vm.save(null, kind, content, tagged)
        }
    }
}

@Composable
internal fun MemoryMessage(vm: MemoryViewModel, message: String?) {
    message?.let { m ->
        MikaNoticeDialog(m, onDismiss = vm::dismissMessage)
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, on: Boolean, first: Boolean = false, onChange: (Boolean) -> Unit) {
    ListRow(null, title, subtitle, first = first) { MikaSwitch(on, onChange) }
}

@Composable
private fun MemoryRow(r: Row, first: Boolean, onClick: (() -> Unit)?) {
    val ctx = LocalContext.current
    val focusStore = remember(ctx) { (ctx.applicationContext as? com.wangzan101.mika.MikaApp)?.focusProfiles }
    val profiles by (focusStore?.profiles ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList()) }).collectAsState()
    val pairs = remember(profiles) {
        if (profiles.isNotEmpty()) profiles.map { it.id to it.name } else listOf("work" to "Work", "private" to "Private")
    }
    val pid = MemoryScope.resolveProfileId(r.keywords, pairs)
    val scopeBadge = pairs.firstOrNull { it.first == pid }?.second ?: pairs.first().second
    val subtitle = listOfNotNull(
        (if (r.pinned) stringResource(R.string.memory_pinned_prefix) else "") + "$scopeBadge · ${r.source}",
        r.replaces?.let { stringResource(R.string.memory_was, it) },
    ).joinToString("\n")
    androidx.compose.foundation.layout.Box(Modifier.testTag("memory-row")) {
        ListRow(null, r.content, subtitle, first = first, onClick = onClick)
    }
}

@Composable
internal fun Link(text: String, onClick: () -> Unit) {
    Text(text, Modifier.clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 2.dp), style = MikaType.Hint, fontWeight = FontWeight.Medium, color = MikaTheme.colors.accent)
}

/**
 * 新增/改一条记忆。[onSave] 存得进去返回 null(框关掉),存不进去返回原因:原因显示在框里,打的字和检索词都留着,改完再存。
 * 内容一超长就在输入框下面报字数,不用等到点保存才知道要删多少。
 */
@Composable
private fun EditDialog(
    title: String, content: String, keywords: List<String>, onDismiss: () -> Unit,
    withKind: Boolean = false, onSave: (String, List<String>, MemoryKind) -> String?,
) {
    var kind by remember { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    val focusStore = remember(ctx) { (ctx.applicationContext as? com.wangzan101.mika.MikaApp)?.focusProfiles }
    val profiles by (focusStore?.profiles ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList()) }).collectAsState()
    val pairs = remember(profiles) {
        if (profiles.isNotEmpty()) profiles.map { it.id to it.name } else listOf("work" to "Work", "private" to "Private")
    }
    var selectedProfileId by remember(keywords, pairs) {
        mutableStateOf(
            if (keywords.isNotEmpty()) MemoryScope.resolveProfileId(keywords, pairs) ?: pairs.first().first
            else focusStore?.active()?.id ?: pairs.first().first,
        )
    }
    var text by remember { mutableStateOf(content) }
    var words by remember(keywords) { mutableStateOf(MemoryScope.displayKeywords(keywords).joinToString(" ")) }
    var problem by remember { mutableStateOf<String?>(null) }
    val c = MikaTheme.colors
    val length = MemoryStore.storedLength(text)
    val overLength = length > MemoryStore.MAX_CONTENT
    MikaDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            KeyboardDismissArea { Column {
                if (withKind) SegmentedControl(KIND_NAMES, kind, { kind = it }, Modifier.padding(bottom = 8.dp), tags = listOf("memory-kind-fact", "memory-kind-preference", "memory-kind-procedure"))
                // Dynamic Focus Profile picker (scrollable; no Global)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.fill)
                        .border(1.dp, c.hair, RoundedCornerShape(10.dp))
                        .horizontalScroll(rememberScrollState())
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    pairs.forEach { (id, label) ->
                        val active = selectedProfileId == id
                        Box(
                            Modifier
                                .height(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) c.surface else Color.Transparent)
                                .then(if (active) Modifier.border(1.dp, c.edge, RoundedCornerShape(8.dp)) else Modifier)
                                .clickable { selectedProfileId = id }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) c.ink else c.ink3,
                                maxLines = 1,
                            )
                        }
                    }
                }
                MikaTextField(
                    text, { text = it; problem = null }, Modifier.fillMaxWidth().keepsKeyboard().testTag("memory-content"),
                    label = { Text(stringResource(R.string.memory_content)) },
                    isError = overLength,
                    supportingText = {
                        Text(stringResource(R.string.memory_length, length, MemoryStore.MAX_CONTENT), Modifier.testTag("memory-length"))
                    },
                )
                MikaTextField(words, { words = it; problem = null }, Modifier.fillMaxWidth().padding(top = 8.dp).keepsKeyboard().testTag("memory-keywords"), label = { Text(stringResource(R.string.memory_keywords)) })
                problem?.let { Text(it, Modifier.padding(top = 6.dp).testTag("memory-problem"), style = MikaType.Hint, color = MikaTheme.colors.bad) }
            } }
        },
        confirmButton = {
            TextButton({
                val cleanWords = words.split(Regex("\\s+")).filter { it.isNotBlank() }
                val reason = onSave(text, MemoryScope.withProfile(cleanWords, selectedProfileId), KIND_GROUPS[kind].first)
                problem = reason
                // 存进去了才关框;存不进去框留着,原因写在框里,打的字和检索词都不动
                if (reason == null) onDismiss()
            }, Modifier.testTag("memory-save")) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
