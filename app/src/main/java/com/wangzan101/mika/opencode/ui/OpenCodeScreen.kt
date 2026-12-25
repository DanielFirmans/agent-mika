package com.wangzan101.mika.opencode.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.files.ExternalStorage
import com.wangzan101.mika.opencode.OpenCodeInstallState
import com.wangzan101.mika.opencode.OpenCodePermissionMode
import com.wangzan101.mika.opencode.OpenCodeProvider
import com.wangzan101.mika.opencode.OpenCodeServerState
import com.wangzan101.mika.settings.ExecutionEngine
import com.wangzan101.mika.settings.FeatureFlags
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PageBackground
import com.wangzan101.mika.ui.components.RadioRow
import com.wangzan101.mika.ui.components.RowValue
import com.wangzan101.mika.ui.components.TopBar
import com.wangzan101.mika.ui.components.ValueTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch

/**
 * OpenCode 引擎的设置页:装没装、server 起没起、端口、手机存储权限。
 * 引擎本体跑在 Mika 的计算沙箱里(Alpine + musl 版 opencode 二进制);存储那行对应 All files access——
 * 给了权限,沙箱里的命令(包括 OpenCode 引擎)才看得到 /sdcard。
 */
@Composable
fun OpenCodeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val engine = app.openCode
    val scope = rememberCoroutineScope()
    val install by engine.runtime.install.collectAsState()
    val server by engine.server.status.collectAsState()
    val c = MikaTheme.colors
    var storageGranted by remember { mutableStateOf(ExternalStorage.isGranted(context)) }
    val flags = remember { FeatureFlags.get(context) }
    var defaultEngine by remember { mutableStateOf(flags.executionEngine() == ExecutionEngine.OpenCode) }
    var modelProviders by remember {
        val cached = engine.api.cachedProviders
        mutableStateOf(if (cached.isNotEmpty()) cached else mikaFallbackProviders(app))
    }
    var modelLoading by remember { mutableStateOf(false) }
    var modelError by remember { mutableStateOf<String?>(null) }
    var modelDialogOpen by remember { mutableStateOf(false) }
    val modelSelection by engine.settings.modelSelection.collectAsState()
    val permMode by engine.settings.permissionState.collectAsState()
    var permDialogOpen by remember { mutableStateOf(false) }
    var portDialogOpen by remember { mutableStateOf(false) }

    PageBackground {
        Column(Modifier.fillMaxSize().windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.navigationBars)) {
            TopBar(stringResource(R.string.opencode_title), MikaIcons.Back, onBack, stringResource(R.string.back))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                GroupLabel(stringResource(R.string.opencode_engine_group))
                GroupCard {
                    val installLabel = when (install.state) {
                        OpenCodeInstallState.NotInstalled -> stringResource(R.string.opencode_not_installed)
                        OpenCodeInstallState.Installing -> install.step ?: stringResource(R.string.opencode_installing)
                        OpenCodeInstallState.Ready -> install.version ?: stringResource(R.string.opencode_ready)
                        OpenCodeInstallState.Error -> stringResource(R.string.opencode_server_error)
                    }
                    val installTone = when (install.state) {
                        OpenCodeInstallState.Ready -> ValueTone.Ok
                        OpenCodeInstallState.Error -> ValueTone.Bad
                        else -> ValueTone.Plain
                    }
                    ListRow(
                        MikaIcons.Download,
                        stringResource(R.string.opencode_title),
                        subtitle = install.error,
                        first = true,
                    ) { RowValue(installLabel, installTone) }

                    val serverLabel = when (server.state) {
                        OpenCodeServerState.Stopped -> stringResource(R.string.opencode_server_stopped)
                        OpenCodeServerState.Starting -> stringResource(R.string.opencode_server_starting)
                        OpenCodeServerState.Running -> server.version ?: stringResource(R.string.opencode_server_running)
                        OpenCodeServerState.Error -> stringResource(R.string.opencode_server_error)
                    }
                    val serverTone = when (server.state) {
                        OpenCodeServerState.Running -> ValueTone.Ok
                        OpenCodeServerState.Error -> ValueTone.Bad
                        else -> ValueTone.Plain
                    }
                    ListRow(
                        MikaIcons.Terminal,
                        stringResource(R.string.opencode_server),
                        subtitle = server.error,
                    ) { RowValue(serverLabel, serverTone) }

                    ListRow(
                        MikaIcons.Ripple,
                        stringResource(R.string.opencode_port),
                        subtitle = stringResource(R.string.opencode_port_note),
                        onClick = { portDialogOpen = true },
                    ) { RowValue("${engine.settings.port}") }

                    val currentModel = remember(modelSelection, modelProviders) {
                        val (p, m) = modelSelection
                        if (p == null || m == null) null
                        else {
                            val prov = modelProviders.firstOrNull { it.id == p }
                            val model = prov?.models?.firstOrNull { it.id == m }
                            "${prov?.name ?: p} · ${model?.name ?: m}"
                        }
                    }
                    ListRow(
                        MikaIcons.Apps,
                        stringResource(R.string.opencode_model),
                        subtitle = stringResource(R.string.opencode_model_note),
                        onClick = {
                            modelDialogOpen = true
                            modelError = null
                            if (modelProviders.isEmpty()) modelProviders = engine.api.cachedProviders.ifEmpty { mikaFallbackProviders(app) }
                            modelLoading = true
                            scope.launch {
                                val res = engine.api.providersResult()
                                val live = res.getOrNull().orEmpty()
                                modelError = res.exceptionOrNull()?.message
                                modelProviders = when {
                                    live.isNotEmpty() -> live
                                    engine.api.cachedProviders.isNotEmpty() -> engine.api.cachedProviders
                                    else -> mikaFallbackProviders(app)
                                }
                                modelLoading = false
                            }
                        },
                    ) { RowValue(currentModel ?: stringResource(R.string.opencode_model_default)) }

                    ListRow(
                        MikaIcons.Spark,
                        stringResource(R.string.opencode_default_engine),
                        subtitle = stringResource(R.string.opencode_default_engine_note),
                    ) {
                        MikaSwitch(checked = defaultEngine, onCheckedChange = { v ->
                            defaultEngine = v
                            flags.setExecutionEngine(if (v) ExecutionEngine.OpenCode else ExecutionEngine.Mika)
                        })
                    }

                    val keepAlive by engine.settings.keepAliveState.collectAsState()
                    ListRow(
                        MikaIcons.Refresh,
                        stringResource(R.string.opencode_keep_alive),
                        subtitle = stringResource(R.string.opencode_keep_alive_sub),
                    ) {
                        MikaSwitch(checked = keepAlive, onCheckedChange = { v ->
                            engine.settings.keepServerAlive = v
                            if (v) {
                                engine.server.startWatchdog()
                                scope.launch { engine.server.ensureServerRunning() }
                            }
                        })
                    }

                    ListRow(
                        MikaIcons.Shield,
                        stringResource(R.string.opencode_permissions),
                        subtitle = stringResource(permMode.summaryRes()),
                        onClick = { permDialogOpen = true },
                    ) { RowValue(stringResource(permMode.labelRes()), if (permMode == OpenCodePermissionMode.Turbo) ValueTone.Ok else ValueTone.Plain) }
                }

                if (install.state == OpenCodeInstallState.Installing) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { install.fraction ?: 0f },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = c.accent,
                        trackColor = c.hair,
                    )
                }

                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val installing = install.state == OpenCodeInstallState.Installing
                    val starting = server.state == OpenCodeServerState.Starting
                    MikaButton(
                        stringResource(if (install.state == OpenCodeInstallState.Ready) R.string.opencode_reinstall else R.string.opencode_install),
                        onClick = { scope.launch { runCatching { engine.runtime.install() } } },
                        modifier = Modifier.weight(1f),
                        kind = if (install.state == OpenCodeInstallState.Ready) ButtonKind.Secondary else ButtonKind.Primary,
                        size = ButtonSize.Medium,
                        enabled = !installing && !starting,
                    )
                    if (server.state == OpenCodeServerState.Running || server.state == OpenCodeServerState.Starting) {
                        MikaButton(
                            stringResource(R.string.opencode_stop),
                            onClick = { engine.server.stopServer() },
                            modifier = Modifier.weight(1f),
                            kind = ButtonKind.Secondary,
                            size = ButtonSize.Medium,
                            enabled = !installing,
                        )
                    } else {
                        MikaButton(
                            stringResource(R.string.opencode_start),
                            onClick = { scope.launch { engine.server.ensureServerRunning() } },
                            modifier = Modifier.weight(1f),
                            size = ButtonSize.Medium,
                            enabled = !installing && install.state == OpenCodeInstallState.Ready,
                        )
                    }
                }

                GroupLabel(stringResource(R.string.opencode_storage_group), Modifier.padding(top = 12.dp))
                GroupCard {
                    ListRow(
                        MikaIcons.Folder,
                        stringResource(R.string.opencode_storage),
                        subtitle = stringResource(
                            if (storageGranted) R.string.opencode_storage_on else R.string.opencode_storage_off,
                        ),
                        first = true,
                        onClick = {
                            runCatching { context.startActivity(ExternalStorage.requestIntent(context)) }
                            storageGranted = ExternalStorage.isGranted(context)
                        },
                    ) {
                        RowValue(
                            stringResource(if (storageGranted) R.string.opencode_storage_state_on else R.string.opencode_storage_state_off),
                            if (storageGranted) ValueTone.Ok else ValueTone.Plain,
                        )
                    }
                }

                Text(
                    stringResource(R.string.opencode_note),
                    Modifier.padding(top = 12.dp, start = 4.dp, end = 4.dp, bottom = 16.dp),
                    style = MikaType.Hint, color = c.ink3,
                )
            }
        }
    }

    if (modelDialogOpen) {
        MikaDialog(
            onDismissRequest = { modelDialogOpen = false },
            title = { Text(stringResource(R.string.opencode_model)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RadioRow(
                        title = stringResource(R.string.opencode_model_default),
                        selected = modelSelection.first == null,
                        first = true,
                        onClick = {
                            engine.settings.setModel(null, null)
                            modelDialogOpen = false
                        },
                    )
                    modelProviders.forEach { prov ->
                        prov.models.forEach { model ->
                            RadioRow(
                                title = model.name,
                                subtitle = prov.name,
                                selected = modelSelection.first == prov.id && modelSelection.second == model.id,
                                onClick = {
                                    engine.settings.setModel(prov.id, model.id)
                                    modelDialogOpen = false
                                },
                            )
                        }
                    }
                    if (modelLoading) {
                        Text(
                            "Loading models from OpenCode…",
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MikaType.Hint, color = MikaTheme.colors.ink3,
                        )
                    }
                    modelError?.let { err ->
                        Text(
                            "OpenCode error: $err",
                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            style = MikaType.Hint, color = MikaTheme.colors.warn,
                        )
                    }
                    if (!modelLoading && modelProviders.isEmpty()) {
                        Text(
                            stringResource(R.string.opencode_model_none),
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MikaType.Hint, color = MikaTheme.colors.ink3,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { modelDialogOpen = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (permDialogOpen) {
        MikaDialog(
            onDismissRequest = { permDialogOpen = false },
            title = { Text(stringResource(R.string.opencode_permissions_title)) },
            text = {
                Column {
                    OpenCodePermissionMode.entries.forEachIndexed { idx, mode ->
                        RadioRow(
                            title = stringResource(mode.labelRes()),
                            subtitle = stringResource(mode.summaryRes()),
                            selected = permMode == mode,
                            first = idx == 0,
                            onClick = {
                                engine.settings.permissionMode = mode
                                permDialogOpen = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { permDialogOpen = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (portDialogOpen) {
        var portText by remember { mutableStateOf("${engine.settings.port}") }
        val parsed = portText.trim().toIntOrNull()
        val valid = parsed != null && parsed in com.wangzan101.mika.opencode.OpenCodeSettings.MIN_PORT..com.wangzan101.mika.opencode.OpenCodeSettings.MAX_PORT
        MikaDialog(
            onDismissRequest = { portDialogOpen = false },
            title = { Text(stringResource(R.string.opencode_port)) },
            text = {
                com.wangzan101.mika.ui.components.MikaTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    label = { Text(stringResource(R.string.opencode_port_range)) },
                    singleLine = true,
                    isError = portText.isNotEmpty() && !valid,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = valid,
                    onClick = {
                        engine.settings.port = parsed!!
                        portDialogOpen = false
                        if (server.state == OpenCodeServerState.Running) {
                            scope.launch { engine.server.ensureServerRunning(forceRestart = true) }
                        }
                    },
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { portDialogOpen = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

private fun mikaFallbackProviders(app: MikaApp): List<OpenCodeProvider> = runCatching {
    val store = com.wangzan101.mika.settings.ProviderStore.get(app)
    val configs = store.configs.value
    store.providers.value.mapNotNull { p ->
        val supported = when (p.kind) {
            com.wangzan101.mika.settings.ProviderConfig.Kind.OpenAiCompat,
            com.wangzan101.mika.settings.ProviderConfig.Kind.Anthropic,
            com.wangzan101.mika.settings.ProviderConfig.Kind.Gemini,
            com.wangzan101.mika.settings.ProviderConfig.Kind.OpenAiResponses -> true
            else -> false
        }
        if (!supported) return@mapNotNull null
        val modelsMap = linkedMapOf<String, String>()
        p.models.orEmpty().forEach { modelsMap[it.id] = p.modelAliases[it.id]?.takeIf(String::isNotBlank) ?: it.id }
        configs.filter { it.providerId == p.id }.forEach { modelsMap.putIfAbsent(it.model, p.modelAliases[it.model]?.takeIf(String::isNotBlank) ?: it.model) }
        p.verifiedModels.forEach { modelsMap.putIfAbsent(it, p.modelAliases[it]?.takeIf(String::isNotBlank) ?: it) }
        p.typedModels.forEach { modelsMap.putIfAbsent(it, p.modelAliases[it]?.takeIf(String::isNotBlank) ?: it) }
        if (modelsMap.isEmpty()) return@mapNotNull null
        val ocId = "mika-" + p.id.lowercase().replace(Regex("[^a-z0-9_-]"), "-")
        OpenCodeProvider(
            id = ocId,
            name = "${p.name.ifBlank { p.id }} (Mika)",
            modelCount = modelsMap.size,
            models = modelsMap.map { (id, name) -> com.wangzan101.mika.opencode.OpenCodeProviderModel(id, name) },
        )
    }
}.getOrDefault(emptyList())