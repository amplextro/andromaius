package net.amplextro.andromaius

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Andromaius",
        state = rememberWindowState(width = 520.dp, height = 700.dp),
    ) {
        var darkOverride by remember { mutableStateOf<Boolean?>(null) }
        val dark = darkOverride ?: isSystemInDarkTheme()
        MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
            Surface(Modifier.fillMaxSize()) {
                var nav by remember { mutableStateOf<Nav>(Nav.List) }
                when (val n = nav) {
                    Nav.List -> AvdListScreen(
                        dark = dark,
                        onToggleDark = { darkOverride = !dark },
                        onCreate = { nav = Nav.Create },
                        onEditConfig = { nav = Nav.Config(it) },
                    )
                    Nav.Create -> CreateAvdScreen(onBack = { nav = Nav.List })
                    is Nav.Config -> ConfigScreen(avdName = n.name, onBack = { nav = Nav.List })
                }
            }
        }
    }
}

private sealed interface Nav {
    data object List : Nav
    data object Create : Nav
    data class Config(val name: String) : Nav
}

// ---- 一覧画面 ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AvdListScreen(
    dark: Boolean,
    onToggleDark: () -> Unit,
    onCreate: () -> Unit,
    onEditConfig: (String) -> Unit,
) {
    var avds by remember { mutableStateOf<List<AvdStatus>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var initialized by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    suspend fun refresh() {
        try {
            avds = withContext(Dispatchers.IO) { Avd.status() }
            error = null
        } catch (e: Exception) {
            error = e.message ?: "不明なエラー"
        }
        initialized = true
    }

    LaunchedEffect(Unit) {
        while (true) {
            refresh()
            delay(3_000)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Andromaius") },
                actions = {
                    IconButton(onClick = onToggleDark) {
                        Icon(
                            if (dark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                            contentDescription = if (dark) "ライトモードに切替" else "ダークモードに切替",
                        )
                    }
                    IconButton(onClick = onCreate) {
                        Icon(Icons.Filled.Add, contentDescription = "AVD を作成")
                    }
                    IconButton(onClick = { scope.launch { refresh() } }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "更新")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            val err = error
            when {
                err != null -> Message(err)
                !initialized -> Message("読み込み中…")
                avds.isEmpty() -> Message("AVD がないよ。右上の ＋ から作ってね")
                else -> LazyColumn(
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(avds, key = { it.name }) { avd ->
                        AvdRow(
                            avd,
                            onChanged = { scope.launch { refresh() } },
                            onEditConfig = { onEditConfig(avd.name) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AvdRow(avd: AvdStatus, onChanged: () -> Unit, onEditConfig: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) } // "wipe" | "delete"
    var actionError by remember { mutableStateOf<String?>(null) }

    fun act(block: suspend () -> Unit) {
        scope.launch {
            busy = true
            try {
                block()
            } catch (e: Exception) {
                actionError = e.message ?: e.toString()
            } finally {
                busy = false
                onChanged()
            }
        }
    }

    fun startAvd(coldBoot: Boolean) = act {
        withContext(Dispatchers.IO) { Avd.start(avd.name, coldBoot) }
        // adb がエミュレータを認識するまで少し掛かるので、二重起動防止に待つ
        delay(5_000)
    }

    Card {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(10.dp).background(
                    if (avd.isRunning) Color(0xFF4CAF50) else Color(0xFF9E9E9E),
                    CircleShape,
                )
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(avd.name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (avd.isRunning) "起動中 (${avd.serial})" else "停止中",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (avd.isRunning) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = { act { withContext(Dispatchers.IO) { Avd.stop(avd.serial!!) } } },
                ) { Text("停止") }
            } else {
                Button(enabled = !busy, onClick = { startAvd(coldBoot = false) }) {
                    Text(if (busy) "起動中…" else "起動")
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }, enabled = !busy) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "メニュー")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("コールドブート起動") },
                        enabled = !avd.isRunning,
                        onClick = { menuOpen = false; startAvd(coldBoot = true) },
                    )
                    DropdownMenuItem(
                        text = { Text("設定を編集 (config.ini)") },
                        enabled = !avd.isRunning,
                        onClick = { menuOpen = false; onEditConfig() },
                    )
                    DropdownMenuItem(
                        text = { Text("データをワイプ") },
                        enabled = !avd.isRunning,
                        onClick = { menuOpen = false; confirm = "wipe" },
                    )
                    DropdownMenuItem(
                        text = { Text("削除") },
                        enabled = !avd.isRunning,
                        onClick = { menuOpen = false; confirm = "delete" },
                    )
                }
            }
        }
    }

    confirm?.let { which ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (which == "wipe") "データをワイプ" else "AVD を削除") },
            text = {
                Text(
                    if (which == "wipe") "「${avd.name}」のユーザーデータ・キャッシュ・スナップショットを消すよ。戻せないけどいい？"
                    else "「${avd.name}」を完全に削除するよ。戻せないけどいい？"
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    onClick = {
                        confirm = null
                        act {
                            withContext(Dispatchers.IO) {
                                if (which == "wipe") Avd.wipe(avd.name) else Avd.delete(avd.name)
                            }
                        }
                    },
                ) { Text(if (which == "wipe") "ワイプする" else "削除する") }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text("キャンセル") }
            },
        )
    }

    actionError?.let { msg ->
        AlertDialog(
            onDismissRequest = { actionError = null },
            title = { Text("エラー") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { actionError = null }) { Text("OK") } },
        )
    }
}

// ---- 作成画面 ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateAvdScreen(onBack: () -> Unit) {
    if (!Avd.hasCmdlineTools) {
        SimpleTopBarScreen(title = "AVD を作成", onBack = onBack) {
            Message(
                "AVD の作成には Android SDK の cmdline-tools が必要だよ。\n" +
                    "Android Studio → SDK Manager → SDK Tools →\n「Android SDK Command-line Tools」をインストールしてね。"
            )
        }
        return
    }

    var name by remember { mutableStateOf("") }
    var devices by remember { mutableStateOf<List<DeviceInfo>>(emptyList()) }
    var images by remember { mutableStateOf<List<SystemImage>>(emptyList()) }
    var device by remember { mutableStateOf<DeviceInfo?>(null) }
    var image by remember { mutableStateOf<SystemImage?>(null) }
    var loading by remember { mutableStateOf(true) }
    var phase by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf<String?>(null) } // "device" | "image"
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        try {
            withContext(Dispatchers.IO) {
                devices = Avd.listDevices()
                images = Avd.listSystemImages()
            }
            device = devices.firstOrNull { it.id == "medium_phone" } ?: devices.firstOrNull()
            image = images.firstOrNull { it.installed } ?: images.firstOrNull()
        } catch (e: Exception) {
            error = e.message ?: e.toString()
        }
        loading = false
    }

    when (picking) {
        "device" -> PickerScreen(
            title = "デバイスを選択",
            items = devices,
            primary = { it.name },
            secondary = {
                listOf(it.spec, it.oem, it.id).filter { s -> s.isNotEmpty() }.joinToString(" · ")
            },
            onPick = { device = it; picking = null },
            onBack = { picking = null },
        )

        "image" -> PickerScreen(
            title = "システムイメージを選択",
            items = images,
            primary = { it.label },
            secondary = { if (it.installed) "✓ インストール済み" else "未インストール（作成時に自動ダウンロード）" },
            onPick = { image = it; picking = null },
            onBack = { picking = null },
        )

        else -> SimpleTopBarScreen(
            title = "AVD を作成",
            onBack = onBack,
            backEnabled = phase == null,
        ) {
            val nameValid = name.isBlank() || name.matches(Regex("[A-Za-z0-9_.-]+"))
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名前") },
                    isError = !nameValid,
                    supportingText = if (!nameValid) {
                        { Text("英数字と _ . - だけ使えるよ") }
                    } else null,
                    singleLine = true,
                    enabled = phase == null,
                    modifier = Modifier.fillMaxWidth(),
                )
                SelectionCard(
                    label = "デバイス",
                    primary = device?.name ?: if (loading) "取得中…" else "未選択",
                    secondary = device?.let { d ->
                        listOf(d.spec, d.oem).filter { it.isNotEmpty() }.joinToString(" · ")
                    },
                    enabled = phase == null && !loading && devices.isNotEmpty(),
                    onClick = { picking = "device" },
                )
                SelectionCard(
                    label = "システムイメージ",
                    primary = image?.label ?: if (loading) "取得中…" else "未選択",
                    secondary = image?.let { if (it.installed) "✓ インストール済み" else "未インストール（作成時に自動ダウンロード）" },
                    enabled = phase == null && !loading && images.isNotEmpty(),
                    onClick = { picking = "image" },
                )
                phase?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(it)
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.height(4.dp))
                Button(
                    enabled = phase == null && !loading && name.isNotBlank() && nameValid &&
                        device != null && image != null,
                    onClick = {
                        scope.launch {
                            error = null
                            try {
                                val img = image!!
                                if (!img.installed) {
                                    phase = "システムイメージをダウンロード中…（数分かかるよ）"
                                    withContext(Dispatchers.IO) { Avd.installSystemImage(img.pkg) }
                                }
                                phase = "AVD を作成中…"
                                withContext(Dispatchers.IO) {
                                    Avd.create(name.trim(), device!!.id, img.pkg)
                                }
                                phase = null
                                onBack()
                            } catch (e: Exception) {
                                phase = null
                                error = e.message ?: e.toString()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("作成") }
            }
        }
    }
}

@Composable
private fun SelectionCard(
    label: String,
    primary: String,
    secondary: String?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(4.dp))
        OutlinedCard(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(primary, style = MaterialTheme.typography.bodyLarge)
                    secondary?.takeIf { it.isNotEmpty() }?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    "変更 ›",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

// ---- config.ini 編集画面 ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigScreen(avdName: String, onBack: () -> Unit) {
    var entries by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var original by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var newKey by remember { mutableStateOf("") }
    var newValue by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    suspend fun reload() {
        entries = null
        loadError = null
        message = null
        try {
            val loaded = withContext(Dispatchers.IO) { Avd.readConfig(avdName) }
            entries = loaded
            original = loaded
        } catch (e: Exception) {
            loadError = e.message ?: e.toString()
        }
    }

    LaunchedEffect(Unit) { reload() }

    val dirty = entries != null && entries != original

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(avdName, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = !saving) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
                actions = {
                    TextButton(
                        enabled = dirty && !saving,
                        onClick = {
                            scope.launch {
                                saving = true
                                message = null
                                try {
                                    withContext(Dispatchers.IO) { Avd.writeConfig(avdName, entries!!) }
                                    original = entries!!
                                    message = "保存したよ！変更は次回起動から反映"
                                } catch (e: Exception) {
                                    message = "保存に失敗: ${e.message}"
                                } finally {
                                    saving = false
                                }
                            }
                        },
                    ) { Text(if (saving) "保存中…" else "保存") }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "メニュー")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("エディタで開く") },
                                onClick = {
                                    menuOpen = false
                                    scope.launch(Dispatchers.IO) {
                                        runCatching { Avd.openConfigInEditor(avdName) }
                                            .onFailure { message = "開けなかった: ${it.message}" }
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Explorer で表示") },
                                onClick = {
                                    menuOpen = false
                                    scope.launch(Dispatchers.IO) {
                                        runCatching { Avd.revealConfigInExplorer(avdName) }
                                            .onFailure { message = "開けなかった: ${it.message}" }
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("再読み込み（未保存の変更は破棄）") },
                                enabled = !saving,
                                onClick = {
                                    menuOpen = false
                                    scope.launch { reload() }
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        val list = entries
        Column(Modifier.padding(padding).fillMaxSize()) {
            when {
                loadError != null -> Message(loadError!!)
                list == null -> Message("読み込み中…")
                else -> {
                    Text(
                        "ハードウェア系（hw.*）を変えたらコールドブート推奨だよ。" +
                            "よく使うやつ: hw.ramSize / hw.cpu.ncore / disk.dataPartition.size / hw.gpu.mode",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("キーを検索…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                    message?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                    val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
                    val visible = list.withIndex().filter { (_, e) ->
                        tokens.isEmpty() || tokens.all { "${e.first}=${e.second}".lowercase().contains(it) }
                    }
                    LazyColumn(Modifier.weight(1f)) {
                        items(visible, key = { it.index }) { (idx, entry) ->
                            Row(
                                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        entry.first,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (original.getOrNull(idx) != entry)
                                            MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    OutlinedTextField(
                                        value = entry.second,
                                        onValueChange = { nv ->
                                            entries = list.toMutableList().also { it[idx] = entry.first to nv }
                                        },
                                        singleLine = true,
                                        enabled = !saving,
                                        textStyle = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                IconButton(
                                    enabled = !saving,
                                    onClick = { entries = list.toMutableList().also { it.removeAt(idx) } },
                                ) { Icon(Icons.Filled.Close, contentDescription = "このキーを削除") }
                            }
                        }
                        item {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = newKey,
                                    onValueChange = { newKey = it },
                                    placeholder = { Text("新しいキー") },
                                    singleLine = true,
                                    enabled = !saving,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = newValue,
                                    onValueChange = { newValue = it },
                                    placeholder = { Text("値") },
                                    singleLine = true,
                                    enabled = !saving,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    enabled = !saving && newKey.isNotBlank() &&
                                        list.none { it.first == newKey.trim() },
                                    onClick = {
                                        entries = list + (newKey.trim() to newValue.trim())
                                        newKey = ""
                                        newValue = ""
                                    },
                                ) { Text("追加") }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---- 検索付き全画面ピッカー ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> PickerScreen(
    title: String,
    items: List<T>,
    primary: (T) -> String,
    secondary: (T) -> String,
    onPick: (T) -> Unit,
    onBack: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, items) {
        val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) items
        else items.filter { item ->
            val text = "${primary(item)} ${secondary(item)}".lowercase()
            tokens.all { text.contains(it) }
        }
    }

    SimpleTopBarScreen(title = title, onBack = onBack) {
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("検索…（スペース区切りで絞り込み）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            )
            Text(
                "${filtered.size} / ${items.size} 件",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            LazyColumn(Modifier.fillMaxSize()) {
                items(filtered) { item ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(item) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(primary(item), style = MaterialTheme.typography.bodyLarge)
                        val sec = secondary(item)
                        if (sec.isNotEmpty()) {
                            Text(
                                sec,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SimpleTopBarScreen(
    title: String,
    onBack: () -> Unit,
    backEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack, enabled = backEnabled) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            content()
        }
    }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text)
    }
}
