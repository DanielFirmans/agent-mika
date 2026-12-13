package com.wangzan101.mika.settings.ui.models

import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.tr
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.wangzan101.mika.ui.components.MikaDialog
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.core.model.OpenAiServiceTier
import com.wangzan101.mika.settings.ModelOption
import com.wangzan101.mika.settings.ModelOptions
import com.wangzan101.mika.settings.Provider
import com.wangzan101.mika.ui.components.BarIconButton
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.FieldClearButton
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.MikaTextField
import com.wangzan101.mika.ui.components.FooterNote
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.Hairline
import com.wangzan101.mika.ui.components.KeyboardDismissArea
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.PageBackground
import com.wangzan101.mika.ui.components.PillTone
import com.wangzan101.mika.ui.components.RadioRow
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.RowValue
import com.wangzan101.mika.ui.components.SearchField
import com.wangzan101.mika.ui.components.StatusPill
import com.wangzan101.mika.ui.components.TopBar
import com.wangzan101.mika.ui.components.keepsKeyboard
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaRadius
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

/**
 * 「<服务商> · 全部模型」:搜索框固定在顶栏下面,列表只在下面滚(模型多时按需排版);右上角刷新重新列一次。
 * 点模型同样弹出「用作」。
 */
@Composable
fun AllModelsContent(ui: ModelSetupUi, p: Provider, actions: ProviderDetailActions, onBack: () -> Unit) {
    val c = MikaTheme.colors
    var filter by rememberSaveable { mutableStateOf("") }
    var using by remember { mutableStateOf<String?>(null) }
    val state = ui.listing[p.id]
    val all = ui.sortedOptions(p)
    val q = filter.trim()
    val shown = all.filter {
        q.isEmpty() || it.id.contains(q, ignoreCase = true) || p.modelAliases[it.id]?.contains(q, ignoreCase = true) == true
    }
    PageBackground {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).windowInsetsPadding(WindowInsets.ime)) {
            TopBar(ModelsCopy.allModelsTitle(ModelsCopy.providerName(p)), MikaIcons.Back, onBack, stringResource(R.string.back), right = {
                BarIconButton(MikaIcons.Refresh, ModelsCopy.REFRESH, actions.refresh, enabled = state != ListState.Running)
            })
            Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp)) {
                SearchField(filter, { filter = it }, ModelsCopy.FILTER_HINT, Modifier.testTag("all-models-filter"))
            }
            when (state) {
                ListState.Running -> FooterNote(ModelsCopy.LISTING)
                is ListState.Failed -> FooterNote(ModelSetupCopy.failed(state.message), color = c.bad)
                else -> Unit
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                itemsIndexed(shown, key = { _, o -> o.id }) { i, o ->
                    Box(Modifier.fillMaxWidth().clip(rowShape(i, shown.size)).background(c.surface)) {
                        ModelListRow(o, ui.rolesOf(p.id, o.id), first = i == 0, alias = p.modelAliases[o.id]) { using = o.id }
                    }
                }
                item {
                    FooterNote(
                        if (q.isNotEmpty() && shown.isEmpty()) ModelsCopy.NO_MATCH else ModelsCopy.allModelsNote(all.size),
                        Modifier.padding(top = 10.dp),
                    )
                    GroupCard { ManualModel(p, state = null, first = true) { using = it } }
                }
            }
        }
    }
    using?.let { model -> UseAsSheet(ui, p, model, actions, onDismiss = { using = null }) }
}

/** 一张卡拆成懒加载的行时,每行的圆角:首行上圆、末行下圆。 */
private fun rowShape(i: Int, n: Int): RoundedCornerShape {
    val r = MikaRadius.Card
    return RoundedCornerShape(topStart = if (i == 0) r else 0.dp, topEnd = if (i == 0) r else 0.dp,
        bottomStart = if (i == n - 1) r else 0.dp, bottomEnd = if (i == n - 1) r else 0.dp)
}

/** 模型一行:模型名(等宽)和标签,右边标着它在给哪些用途干活。 */
@Composable
internal fun ModelListRow(
    o: ModelOption,
    roles: List<ModelRole>,
    first: Boolean,
    alias: String? = null,
    onClick: () -> Unit,
) {
    Column {
        if (!first) Hairline(start = 16.dp)
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).testTag("model-${o.id}").padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                if (alias != null) {
                    Text(alias, style = MikaType.Body.copy(fontWeight = FontWeight.Medium), color = MikaTheme.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(o.id, style = MikaType.Micro, color = MikaTheme.colors.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else {
                    Text(o.id, style = ModelIdStyle, color = MikaTheme.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.padding(top = 4.dp)) { Tags(o, accent = false) }
            }
            roles.forEach { StatusPill(ModelsCopy.roleName(it), PillTone.Accent) }
            RowChevron()
        }
    }
}

/**
 * 点一个模型后从底部打开「用作」面板(手填的模型也行)。上面是对话用途,点了就用:主模型先试调用一次
 * (试通过过的不再试,见 [ModelSetupViewModel.useFromProvider]),进度和原因显示在下面,没通过不改。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UseAsSheet(ui: ModelSetupUi, p: Provider, model: String, actions: ProviderDetailActions, onDismiss: () -> Unit) {
    val c = MikaTheme.colors
    val allOptions = ui.options(p)
    val option = allOptions.firstOrNull { it.id == model }
    val chatCapable = option != null
    val currentAlias = p.modelAliases[model]
    var editingAlias by remember(p.id, model) { mutableStateOf(false) }
    val pick = ui.manualPick[p.id]
    val running = pick == ListState.Running
    // 上次在别处保存、试调用的结果不带进来
    LaunchedEffect(p.id, model) { actions.clearPick() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.surface, shape = MikaShapes.SheetTop) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 8.dp).testTag("use-as")) {
            Text(currentAlias ?: model, Modifier.padding(horizontal = 16.dp), style = if (currentAlias != null) MikaType.Title else ModelIdStyle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (currentAlias != null) {
                Text(model, Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp), style = MikaType.Micro, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(ModelsCopy.useAsSubtitle(ModelsCopy.providerName(p)), Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp), style = MikaType.Caption, color = c.ink3)
            if (chatCapable) {
                ModelRole.entries.forEachIndexed { i, role ->
                    val on = ui.picked(role, p.id, model)
                    RadioRow(
                        ModelsCopy.roleName(role), selected = on, first = i == 0, enabled = !running,
                        subtitle = if (on) ModelsCopy.IN_USE else ModelsCopy.roleWhat(role),
                        modifier = Modifier.testTag("model-use-${role.name.lowercase()}"),
                        onClick = { actions.use(role, model, onDismiss) },
                    )
                }
            } else {
                // 目录里写明只有别的接口的模型:对话用途不列(设了也办不了事)
                FooterNote(tr(R.string.model_not_chat_capable), Modifier.testTag("use-as-not-chat-capable"))
            }
            when {
                running -> FooterNote(ModelSetupCopy.TESTING, Modifier.testTag("use-as-testing"))
                pick is ListState.Failed -> FooterNote(pick.message, Modifier.testTag("use-as-failed"), color = c.bad)
            }
            ListRow(
                MikaIcons.Edit,
                stringResource(R.string.models_alias_label),
                currentAlias ?: stringResource(R.string.models_alias_empty),
                onClick = { editingAlias = true },
                modifier = Modifier.testTag("model-edit-alias"),
            ) { RowChevron() }
            if (chatCapable) {
                val eligibleIds = remember(allOptions) {
                    allOptions.filter { !ModelOptions.looksNonChat(it) }.map { it.id }.toSet()
                }
                if (model in eligibleIds) {
                    val included = p.pickerSelectedModels?.contains(model) ?: true
                    ListRow(
                        MikaIcons.ListChecks,
                        stringResource(R.string.models_picker_show_in_chat),
                        stringResource(R.string.models_picker_show_in_chat_note),
                    ) {
                        MikaSwitch(
                            checked = included,
                            onCheckedChange = { show ->
                                val base = p.pickerSelectedModels ?: eligibleIds
                                actions.setPickerModels(if (show) base + model else base - model)
                            },
                            modifier = Modifier.testTag("model-picker-include"),
                        )
                    }
                }
            }
            option?.let { o ->
                val usedForVision = ModelRole.Vision in ui.rolesOf(p.id, model)
                val sees = ModelOptions.seesImages(o.capabilities.vision, o.visionByUser, usedForVision)
                ListRow(null, ModelsCopy.SEES_IMAGES, ModelsCopy.seesNote(o, usedForVision)) {
                    MikaSwitch(sees, { actions.setVision(model, it) }, Modifier.testTag("model-sees-images"))
                }
            }
            if (p.supportsServiceTier(model)) {
                ModelSpeedControl(p.serviceTiers[model]) { actions.setServiceTier(model, it) }
            }
            ListRow(null, ModelSetupCopy.CANCEL, titleColor = c.ink2, onClick = onDismiss)
        }
    }
    if (editingAlias) {
        ModelAliasDialog(
            modelId = model,
            currentAlias = currentAlias,
            onDismiss = { editingAlias = false },
            onSave = { alias ->
                actions.setModelAlias(model, alias)
                editingAlias = false
            },
        )
    }
}

/** Per-provider modal sheet to pick which models appear in the front chat model switcher and edit custom model names. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickerModelsCustomizationSheet(
    ui: ModelSetupUi,
    p: Provider,
    actions: ProviderDetailActions,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    val eligible = remember(ui, p) {
        ui.sortedOptions(p).filter { !ModelOptions.looksNonChat(it) }
    }
    val allIds = remember(eligible) { eligible.map { it.id }.toSet() }
    var showAll by remember(p.id, p.pickerSelectedModels) { mutableStateOf(p.pickerSelectedModels == null) }
    var selected by remember(p.id, p.pickerSelectedModels) { mutableStateOf(p.pickerSelectedModels ?: allIds) }
    var query by remember(p.id) { mutableStateOf("") }
    var editingAliasFor by remember { mutableStateOf<String?>(null) }

    val q = query.trim()
    val shown = remember(eligible, p.modelAliases, q) {
        eligible.filter {
            q.isEmpty() || it.id.contains(q, ignoreCase = true) || p.modelAliases[it.id]?.contains(q, ignoreCase = true) == true
        }
    }
    val activeCount = if (showAll) eligible.size else selected.count { it in allIds }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 14.dp)
                .testTag("picker-models-sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.models_picker_customize), style = MikaType.Title, color = c.ink)
                    Text(ModelsCopy.providerName(p), style = MikaType.Caption, color = c.ink3)
                }
                Box(
                    Modifier
                        .clip(MikaShapes.Pill)
                        .background(c.accentSoft)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        stringResource(R.string.models_picker_count_shown, activeCount, eligible.size),
                        style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold),
                        color = c.accent,
                    )
                }
            }
            Text(stringResource(R.string.models_picker_customize_note), style = MikaType.Caption, color = c.ink3)
            if (eligible.isNotEmpty()) {
                SearchField(query, { query = it }, ModelsCopy.FILTER_HINT, Modifier.testTag("picker-models-filter"))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier
                            .clip(MikaShapes.Pill)
                            .background(if (showAll) c.accentSoft else c.fill)
                            .border(1.dp, if (showAll) c.accent.copy(alpha = 0.45f) else c.edge, MikaShapes.Pill)
                            .clickable {
                                showAll = true
                                selected = allIds
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("picker-select-all"),
                    ) {
                        Text(
                            stringResource(R.string.models_picker_select_all),
                            style = MikaType.Caption.copy(fontWeight = FontWeight.Medium),
                            color = if (showAll) c.accent else c.ink2,
                        )
                    }
                    Box(
                        Modifier
                            .clip(MikaShapes.Pill)
                            .background(if (!showAll && selected.isEmpty()) c.accentSoft else c.fill)
                            .border(1.dp, if (!showAll && selected.isEmpty()) c.accent.copy(alpha = 0.45f) else c.edge, MikaShapes.Pill)
                            .clickable {
                                showAll = false
                                selected = emptySet()
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("picker-clear-all"),
                    ) {
                        Text(
                            stringResource(R.string.models_picker_clear_all),
                            style = MikaType.Caption.copy(fontWeight = FontWeight.Medium),
                            color = if (!showAll && selected.isEmpty()) c.accent else c.ink2,
                        )
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 100.dp, max = 320.dp)
                        .clip(MikaShapes.Card)
                        .background(c.fill)
                        .border(1.dp, c.hair, MikaShapes.Card),
                ) {
                    if (shown.isEmpty()) {
                        Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                            Text(ModelsCopy.NO_MATCH, style = MikaType.Caption, color = c.ink3)
                        }
                    } else {
                        LazyColumn(Modifier.fillMaxWidth()) {
                            itemsIndexed(shown, key = { _, o -> o.id }) { idx, opt ->
                                val checked = showAll || opt.id in selected
                                val alias = p.modelAliases[opt.id]
                                Column {
                                    if (idx > 0) Hairline(start = 48.dp)
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val current = if (showAll) allIds else selected
                                                showAll = false
                                                selected = if (opt.id in current) current - opt.id else current + opt.id
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Box(
                                            Modifier
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(if (checked) c.accent else c.surface)
                                                .border(1.5.dp, if (checked) c.accent else c.edge, CircleShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (checked) {
                                                Icon(MikaIcons.Check, null, Modifier.size(13.dp), tint = c.onAccent)
                                            }
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = alias ?: opt.id,
                                                style = if (alias != null) MikaType.Body.copy(fontWeight = FontWeight.Medium) else ModelIdStyle,
                                                color = c.ink,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (alias != null) {
                                                Text(
                                                    text = opt.id,
                                                    style = MikaType.Micro,
                                                    color = c.ink3,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Box(
                                            Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .clickable(onClickLabel = stringResource(R.string.models_alias_label)) {
                                                    editingAliasFor = opt.id
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(MikaIcons.Edit, null, Modifier.size(15.dp), tint = if (alias != null) c.accent else c.ink3)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Text(stringResource(R.string.models_picker_empty_models), style = MikaType.Caption, color = c.ink3)
            }
            Spacer(Modifier.height(2.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MikaButton(
                    ModelSetupCopy.CANCEL,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Medium,
                )
                MikaButton(
                    ModelsCopy.SAVE,
                    onClick = {
                        actions.setPickerModels(if (showAll) null else selected)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f).testTag("picker-models-save"),
                    kind = ButtonKind.Primary,
                    size = ButtonSize.Medium,
                )
            }
        }
    }

    editingAliasFor?.let { modelId ->
        ModelAliasDialog(
            modelId = modelId,
            currentAlias = p.modelAliases[modelId],
            onDismiss = { editingAliasFor = null },
            onSave = { alias ->
                actions.setModelAlias(modelId, alias)
                editingAliasFor = null
            },
        )
    }
}

@Composable
internal fun ModelAliasDialog(
    modelId: String,
    currentAlias: String?,
    onDismiss: () -> Unit,
    onSave: (String?) -> Unit,
) {
    var text by remember(modelId, currentAlias) { mutableStateOf(currentAlias.orEmpty()) }
    MikaDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.models_alias_label)) },
        text = {
            KeyboardDismissArea {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(modelId, style = ModelIdStyle, color = MikaTheme.colors.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    MikaTextField(
                        value = text,
                        onValueChange = { text = it.take(Provider.MAX_MODEL_ALIAS * 2) },
                        modifier = Modifier.fillMaxWidth().keepsKeyboard().testTag("model-alias-input"),
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.models_alias_hint)) },
                        trailingIcon = {
                            if (text.isNotEmpty()) {
                                FieldClearButton(stringResource(R.string.clear), { text = "" })
                            }
                        },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text.trim().ifEmpty { null }) }, modifier = Modifier.testTag("model-alias-save")) {
                Text(ModelsCopy.SAVE)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (currentAlias != null) {
                    TextButton(onClick = { onSave(null) }) { Text(stringResource(R.string.models_alias_clear)) }
                }
                TextButton(onClick = onDismiss) { Text(ModelSetupCopy.CANCEL) }
            }
        },
    )
}

@Composable
private fun ModelSpeedControl(selected: OpenAiServiceTier?, onSelect: (OpenAiServiceTier?) -> Boolean) {
    var open by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    val title = stringResource(R.string.models_response_speed)
    ListRow(
        null, title, onClick = { saveFailed = false; open = true },
        modifier = Modifier.testTag("model-response-speed"),
    ) {
        RowValue(serviceTierLabel(selected))
        RowChevron()
    }
    if (open) MikaDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FooterNote(stringResource(R.string.models_response_speed_note))
                (listOf(null) + OpenAiServiceTier.entries).forEachIndexed { index, tier ->
                    RadioRow(serviceTierLabel(tier), selected = selected == tier, first = index == 0, onClick = {
                        if (onSelect(tier)) open = false else saveFailed = true
                    })
                }
                if (saveFailed) FooterNote(stringResource(R.string.model_context_save_failed), color = MikaTheme.colors.bad)
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun serviceTierLabel(tier: OpenAiServiceTier?): String = when (tier) {
    null -> stringResource(R.string.model_reasoning_default)
    OpenAiServiceTier.Fast -> "Fast"
    OpenAiServiceTier.Ultrafast -> "Ultrafast"
}
