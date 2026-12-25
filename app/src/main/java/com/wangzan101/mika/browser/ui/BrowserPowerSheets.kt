package com.wangzan101.mika.browser.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wangzan101.mika.R
import com.wangzan101.mika.browser.BrowserTab
import com.wangzan101.mika.browser.FindState
import com.wangzan101.mika.browser.RecentItem
import com.wangzan101.mika.browser.SiteFace
import com.wangzan101.mika.browser.StartPageModel
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.ui.components.Hairline
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.MikaDropdownItem
import com.wangzan101.mika.ui.components.MikaDropdownMenu
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.delay

/** 起点页右上角的菜单:标签页、历史记录、清除浏览数据。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserMenuSheet(tabsCount: Int, onDismiss: () -> Unit, onTabs: () -> Unit, onHistory: () -> Unit, onClearData: () -> Unit) {
    val c = MikaTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp).testTag("browser-menu")) {
            fun act(f: () -> Unit): () -> Unit = { onDismiss(); f() }
            ListRow(
                MikaIcons.Apps, tr(R.string.browser_tabs), detail = tabsCount.takeIf { it > 0 }?.toString(),
                first = true, onClick = act(onTabs),
            )
            ListRow(MikaIcons.Clock, tr(R.string.browser_history), onClick = act(onHistory))
            ListRow(MikaIcons.Trash, tr(R.string.browser_clear_data), onClick = act(onClearData))
        }
    }
}

/** Chrome-style 2-column tab switcher with search, count badge, new tab, and close-all menu. */
@Composable
fun TabsSheet(
    tabs: List<BrowserTab>,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    onNew: () -> Unit,
    thumbs: Map<String, Bitmap> = emptyMap(),
    face: ((String) -> SiteFace)? = null,
    onCloseAll: () -> Unit = {},
) {
    val c = MikaTheme.colors
    var query by rememberSaveable { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    val filtered = remember(tabs, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) tabs
        else tabs.filter {
            it.title.lowercase().contains(q) ||
                it.url.lowercase().contains(q) ||
                it.host.orEmpty().lowercase().contains(q)
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Column(
            Modifier.fillMaxSize()
                .background(c.bg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("browser-tabs"),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(c.accentSoft)
                        .clickable(role = Role.Button, onClickLabel = tr(R.string.browser_new_tab), onClick = onNew),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(MikaIcons.Plus, tr(R.string.browser_new_tab), Modifier.size(20.dp), tint = c.accent)
                }
                Row(
                    Modifier.height(38.dp).clip(RoundedCornerShape(12.dp)).background(c.surface)
                        .border(1.dp, c.hair, RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier.size(22.dp).clip(RoundedCornerShape(6.dp))
                            .border(1.5.dp, c.ink, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            tabs.size.toString(),
                            style = MikaType.Micro.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                            color = c.ink,
                            maxLines = 1,
                        )
                    }
                    Text(tr(R.string.browser_tabs), style = MikaType.BodyStrong, color = c.ink, maxLines = 1)
                }
                Box {
                    Box(
                        Modifier.size(42.dp).clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = tr(R.string.more)) { menuOpen = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MikaIcons.More, tr(R.string.more), Modifier.size(20.dp), tint = c.ink)
                    }
                    MikaDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        MikaDropdownItem(
                            label = tr(R.string.browser_new_tab),
                            icon = MikaIcons.Plus,
                            showDividerBelow = tabs.isNotEmpty(),
                            onClick = { menuOpen = false; onNew() },
                        )
                        if (tabs.isNotEmpty()) {
                            MikaDropdownItem(
                                label = tr(R.string.browser_close_all_tabs),
                                icon = MikaIcons.Trash,
                                tint = c.bad,
                                showDividerBelow = false,
                                onClick = { menuOpen = false; onCloseAll() },
                            )
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                    .height(44.dp).clip(MikaShapes.Pill).background(c.fill)
                    .border(0.5.dp, c.hair, MikaShapes.Pill)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(MikaIcons.Search, null, Modifier.size(16.dp), tint = c.ink3)
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(tr(R.string.browser_search_tabs), style = MikaType.Body, color = c.ink3, maxLines = 1)
                    }
                    BasicTextField(
                        query, { query = it },
                        Modifier.fillMaxWidth(),
                        singleLine = true,
                        textStyle = MikaType.Body.copy(color = c.ink),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        Modifier.size(24.dp).clip(CircleShape).clickable { query = "" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(MikaIcons.Close, tr(R.string.clear), Modifier.size(14.dp), tint = c.ink2)
                    }
                }
            }
            if (filtered.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text(tr(R.string.browser_no_tabs), style = MikaType.Body, color = c.ink3)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(filtered, key = { it.id }) { t ->
                        TabGridCard(
                            tab = t,
                            thumb = thumbs[t.id],
                            siteFace = t.host?.let { h -> face?.invoke(h) },
                            onSelect = { onSelect(t.id) },
                            onClose = { onClose(t.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabGridCard(
    tab: BrowserTab,
    thumb: Bitmap?,
    siteFace: SiteFace?,
    onSelect: () -> Unit,
    onClose: () -> Unit,
) {
    val c = MikaTheme.colors
    val shape = RoundedCornerShape(16.dp)
    val borderColor = if (tab.active) c.accent else c.hair
    val borderWidth = if (tab.active) 2.5.dp else 1.dp
    val headerBg = if (tab.active) c.accentSoft else c.surface
    Column(
        Modifier.fillMaxWidth().aspectRatio(0.76f)
            .clip(shape)
            .background(c.surface)
            .border(borderWidth, borderColor, shape)
            .clickable(role = Role.Button, onClick = onSelect),
    ) {
        Row(
            Modifier.fillMaxWidth().background(headerBg).padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (siteFace != null) {
                SiteTile(siteFace, 18.dp, RoundedCornerShape(4.dp), MikaType.Micro.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold))
            } else {
                Icon(MikaIcons.Globe, null, Modifier.size(16.dp), tint = if (tab.active) c.accent else c.ink3)
            }
            Text(
                tab.title.ifBlank { tr(R.string.browser_new_tab) },
                Modifier.weight(1f),
                style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold),
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                Modifier.size(28.dp).clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = tr(R.string.browser_close_tab), onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MikaIcons.Close, tr(R.string.browser_close_tab), Modifier.size(14.dp), tint = c.ink2)
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f).background(c.bg)) {
            if (thumb != null && !thumb.isRecycled) {
                val image = remember(thumb) { thumb.asImageBitmap() }
                Image(
                    image,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                )
            } else {
                Column(
                    Modifier.fillMaxSize().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                ) {
                    Box(Modifier.fillMaxWidth(0.9f).height(10.dp).clip(RoundedCornerShape(4.dp)).background(c.fill))
                    Box(Modifier.fillMaxWidth(0.75f).height(10.dp).clip(RoundedCornerShape(4.dp)).background(c.fill))
                    Box(Modifier.fillMaxWidth(0.5f).height(10.dp).clip(RoundedCornerShape(4.dp)).background(c.fill))
                }
            }
        }
    }
}

/** 完整历史:全部记录,整理时点 × 删一条;底部清除全部。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistorySheet(
    pages: List<RecentItem>,
    now: Long,
    onDismiss: () -> Unit,
    onOpen: (RecentItem) -> Unit,
    onRemove: (RecentItem) -> Unit,
    onClear: () -> Unit,
) {
    val c = MikaTheme.colors
    var editing by rememberSaveable { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp).testTag("browser-history")) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tr(R.string.browser_history), Modifier.weight(1f), style = MikaType.Title, color = c.ink)
                if (pages.isNotEmpty()) {
                    Text(
                        if (editing) tr(R.string.done) else tr(R.string.browser_edit),
                        Modifier.clip(MikaShapes.Pill).clickable(role = Role.Button) { editing = !editing }.padding(horizontal = 10.dp, vertical = 8.dp),
                        style = MikaType.BodyStrong, color = c.accent,
                    )
                }
            }
            if (pages.isEmpty()) {
                Text(
                    tr(R.string.browser_no_recent), Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                    style = MikaType.Body, color = c.ink3,
                )
            }
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                pages.forEachIndexed { i, r ->
                    if (i > 0) Hairline(start = 56.dp)
                    ListRow(
                        if (r.search) MikaIcons.Search else MikaIcons.Globe,
                        r.title, subtitle = r.subtitle, detail = StartPageModel.relativeTime(r.openedAtMs, now),
                        first = true,
                        onClick = { if (!editing) onOpen(r) },
                        trailing = {
                            if (editing) {
                                val remove = tr(R.string.browser_remove_site, r.title)
                                Box(
                                    Modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = remove) { onRemove(r) },
                                    contentAlignment = Alignment.Center,
                                ) { Icon(MikaIcons.Close, remove, Modifier.size(16.dp), tint = c.ink3) }
                            }
                        },
                    )
                }
            }
            if (pages.isNotEmpty()) {
                TextButton(
                    onClick = { clearing = true }, modifier = Modifier.padding(start = 12.dp, top = 4.dp),
                ) { Text(tr(R.string.browser_clear_history), color = c.bad) }
            }
        }
    }
    if (clearing) {
        MikaDialog(
            onDismissRequest = { clearing = false },
            title = { Text(tr(R.string.browser_clear_history_q)) },
            confirmButton = {
                TextButton(onClick = { clearing = false; editing = false; onClear() }) { Text(tr(R.string.clear)) }
            },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text(tr(R.string.cancel)) } },
        )
    }
}

/** 清除浏览数据:勾选历史、网站数据、缓存,一起清。网站数据会退出所有网站。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClearDataSheet(onDismiss: () -> Unit, onClear: (history: Boolean, siteData: Boolean, cache: Boolean) -> Unit) {
    val c = MikaTheme.colors
    var history by rememberSaveable { mutableStateOf(true) }
    var siteData by rememberSaveable { mutableStateOf(true) }
    var cache by rememberSaveable { mutableStateOf(true) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp).testTag("browser-clear-data")) {
            Text(
                tr(R.string.browser_clear_data), Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp),
                style = MikaType.Title, color = c.ink,
            )
            ListRow(MikaIcons.Clock, tr(R.string.browser_history), first = true, trailing = { MikaSwitch(history, { history = it }) })
            ListRow(
                MikaIcons.Globe, tr(R.string.browser_clear_site_data), note = tr(R.string.browser_clear_site_data_sub),
                trailing = { MikaSwitch(siteData, { siteData = it }) },
            )
            ListRow(MikaIcons.Refresh, tr(R.string.browser_clear_cache), trailing = { MikaSwitch(cache, { cache = it }) })
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(tr(R.string.cancel)) }
                TextButton(
                    onClick = { onClear(history, siteData, cache) },
                    enabled = history || siteData || cache,
                    modifier = Modifier.weight(1f),
                ) { Text(tr(R.string.clear)) }
            }
        }
    }
}

/** 页内查找条:输入后自动搜,显示第几处/共几处,上一个、下一个、关闭。 */
@Composable
fun BrowserFindBar(find: FindState, onQuery: (String) -> Unit, onPrev: () -> Unit, onNext: () -> Unit, onClose: () -> Unit) {
    val c = MikaTheme.colors
    var text by remember(find.active) { mutableStateOf(find.query) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(text) {
        delay(200)
        onQuery(text)
    }
    Row(
        Modifier.fillMaxWidth().background(c.surface).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.weight(1f).height(40.dp).background(c.fill, MikaShapes.Pill).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(MikaIcons.Search, null, Modifier.size(16.dp), tint = c.ink3)
            BasicTextField(
                text, { text = it },
                Modifier.weight(1f).padding(horizontal = 8.dp).focusRequester(focus).testTag("browser-find-input"),
                singleLine = true,
                textStyle = MikaType.Body.copy(color = c.ink, textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
        }
        val count = when {
            find.query.isBlank() -> ""
            find.matches == 0 -> tr(R.string.browser_find_no_matches)
            else -> "${find.index}/${find.matches}"
        }
        if (count.isNotEmpty()) {
            Text(count, style = MikaType.Hint, color = c.ink3, maxLines = 1, modifier = Modifier.padding(horizontal = 2.dp))
        }
        FindAction(MikaIcons.Back, tr(R.string.browser_find_prev), onPrev)
        FindAction(MikaIcons.Forward, tr(R.string.browser_find_next), onNext)
        FindAction(MikaIcons.Close, tr(R.string.browser_find_close), onClose)
    }
}

@Composable
private fun FindAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(17.dp), tint = MikaTheme.colors.ink3) }
}
