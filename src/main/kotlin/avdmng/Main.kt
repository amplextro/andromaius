package avdmng

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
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
        title = "AVD Manager",
        state = rememberWindowState(width = 480.dp, height = 640.dp),
    ) {
        MaterialTheme {
            Surface(Modifier.fillMaxSize()) {
                AvdListScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AvdListScreen() {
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
                title = { Text("AVD Manager") },
                actions = {
                    IconButton(onClick = { scope.launch { refresh() } }) { Text("⟳") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            val err = error
            when {
                err != null -> Message(err)
                !initialized -> Message("読み込み中…")
                avds.isEmpty() -> Message("AVD がないよ。Android Studio で作ってね")
                else -> LazyColumn(
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(avds, key = { it.name }) { avd ->
                        AvdRow(avd, onChanged = { scope.launch { refresh() } })
                    }
                }
            }
        }
    }
}

@Composable
private fun AvdRow(avd: AvdStatus, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    fun act(block: suspend () -> Unit) {
        scope.launch {
            busy = true
            try {
                block()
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
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(10.dp).background(
                    if (avd.isRunning) Color(0xFF4CAF50) else Color(0xFFBDBDBD),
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
                TextButton(enabled = !busy, onClick = { startAvd(coldBoot = true) }) {
                    Text("コールドブート")
                }
                Spacer(Modifier.width(4.dp))
                Button(enabled = !busy, onClick = { startAvd(coldBoot = false) }) {
                    Text(if (busy) "起動中…" else "起動")
                }
            }
        }
    }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text)
    }
}
