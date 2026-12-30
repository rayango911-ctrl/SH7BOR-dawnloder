package com.sh7bor.downloader

import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.net.URI
import android.text.format.DateUtils
import android.text.format.Formatter
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    private var url by mutableStateOf("")

    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private val dao by lazy { HistoryDb.get(this).dao() }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        url = state?.getString("url") ?: shared(intent) ?: ""
        setContent {
            var theme by remember { mutableIntStateOf(prefs.getInt("theme", 0)) }
            var wifi by remember { mutableStateOf(prefs.getBoolean("wifi", false)) }
            var tab by rememberSaveable { mutableIntStateOf(0) }
            val dark = theme == 2 || (theme == 0 && isSystemInDarkTheme())
            MaterialTheme(if (dark) darkColorScheme(primary = Color(0xFF9ECAFF))
                          else lightColorScheme(primary = Color(0xFF0061A4))) {
                Scaffold(bottomBar = {
                    NavigationBar {
                        listOf(R.string.home to Icons.Default.Home, R.string.history to Icons.Default.DateRange,
                            R.string.settings to Icons.Default.Settings).forEachIndexed { i, (label, icon) ->
                            NavigationBarItem(tab == i, { tab = i }, { Icon(icon, null) },
                                label = { Text(stringResource(label)) })
                        }
                    }
                }) { pad ->
                    Box(Modifier.padding(pad).fillMaxSize()) {
                        when (tab) {
                            0 -> Screen()
                            1 -> History { url = it; tab = 0 }
                            else -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(R.string.system, R.string.light, R.string.dark).forEachIndexed { i, label ->
                                    FilterChip(theme == i, { theme = i; prefs.edit().putInt("theme", i).apply() },
                                        { Text(stringResource(label)) })
                                }
                                Text(stringResource(R.string.wifi))
                                Switch(wifi, { wifi = it; prefs.edit().putBoolean("wifi", it).apply() })
                                if (Build.VERSION.SDK_INT >= 33) Button({
                                    startActivity(Intent(android.provider.Settings.ACTION_APP_LOCALE_SETTINGS,
                                        Uri.fromParts("package", packageName, null)))
                                }) { Text(stringResource(R.string.language)) }
                                Text("SH7BOR Downloader 0.3\n" + stringResource(R.string.about))
                            }
                        }
                    }
                }
            }
        }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); shared(intent)?.let { url = it } }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putString("url", url) }

    private fun shared(i: Intent) = i.getStringExtra(Intent.EXTRA_TEXT)?.let(::extractUrl)

    @Composable
    private fun Screen() {
        val scope = rememberCoroutineScope()
        var media by remember(url) { mutableStateOf<Media?>(null) }
        var error by remember(url) { mutableStateOf<Int?>(null) }
        var busy by remember(url) { mutableStateOf(false) }
        val list by remember { dao.downloads() }.collectAsState(emptyList())

        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("SH7BOR Downloader", style = MaterialTheme.typography.headlineMedium)
            OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.hint)) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({
                    val clip = getSystemService(ClipboardManager::class.java).primaryClip
                    clip?.getItemAt(0)?.text?.let { url = extractUrl(it.toString()) ?: it.toString() }
                }) { Text(stringResource(R.string.paste)) }
                Button({
                    val target = url.trim()
                    busy = true; media = null; error = null
                    scope.launch {
                        try {
                            val uri = URI(target)
                            val p = providers.firstOrNull { it.handles(uri) }
                            media = withContext(Dispatchers.IO) { p?.analyze(target) }
                            if (media == null) error = R.string.unsupported
                            // platform modules return null on purpose
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { error = R.string.failed }
                        busy = false
                    }
                }, enabled = !busy && url.isNotBlank()) { Text(stringResource(R.string.analyze)) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            media?.let { m ->
                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(m.name)
                        Text(m.mime + if (m.bytes > 0) " · ${m.bytes / 1_000_000} MB" else "")
                        Button({ start(m); media = null }) { Text(stringResource(R.string.download)) }
                    }
                }
            }
            Text(stringResource(R.string.downloads), style = MaterialTheme.typography.titleLarge)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.id }) { DownloadCard(it) }
            }
        }
    }

    @Composable
    private fun DownloadCard(d: Download) {
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(d.name, style = MaterialTheme.typography.titleMedium)
                if (d.state == DONE || d.total > 0) LinearProgressIndicator(
                    { if (d.state == DONE) 1f else d.done.toFloat() / d.total }, Modifier.fillMaxWidth())
                else if (d.state == RUNNING) LinearProgressIndicator(Modifier.fillMaxWidth())
                val size = Formatter.formatShortFileSize(this@MainActivity, d.done) +
                    if (d.total > 0) " / " + Formatter.formatShortFileSize(this@MainActivity, d.total) else ""
                val rate = if (d.speed > 0) " · " + Formatter.formatShortFileSize(this@MainActivity, d.speed) + "/s" else ""
                val eta = if (d.speed > 0 && d.total > 0)
                    " · " + DateUtils.formatElapsedTime((d.total - d.done) / d.speed) else ""
                Text(size + rate + eta, style = MaterialTheme.typography.bodySmall)
                when (d.state) {
                    QUEUED -> Text(stringResource(R.string.waiting))
                    PAUSED -> Text(stringResource(R.string.paused))
                    FAILED -> Text(stringResource(R.string.failedState), color = MaterialTheme.colorScheme.error)
                }
                Row {
                    when (d.state) {
                        QUEUED, RUNNING -> Action(R.string.pause) { io { dao.pause(d.id); stop(this@MainActivity, d.id) } }
                        PAUSED, FAILED -> Action(if (d.state == PAUSED) R.string.resume else R.string.retry) {
                            io { dao.resume(d.id); schedule(this@MainActivity, d.id, prefs.getBoolean("wifi", false)) }
                        }
                        DONE -> { Action(R.string.open) { open(d) }; Action(R.string.share) { share(d) } }
                    }
                    Action(R.string.delete) { io {
                        stop(this@MainActivity, d.id)
                        partFile(this@MainActivity, d.id).delete()
                        d.uri?.let { runCatching { contentResolver.delete(Uri.parse(it), null, null) } }
                        dao.remove(d)
                    } }
                }
            }
        }
    }

    @Composable
    private fun Action(label: Int, run: () -> Unit) = TextButton(run) { Text(stringResource(label)) }

    private fun io(block: suspend () -> Unit) { lifecycleScope.launch(Dispatchers.IO) { block() } }

    private fun start(m: Media) {
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        io {
            dao.add(Entry(url = m.url, name = m.name, time = System.currentTimeMillis()))
            val id = dao.insert(Download(url = m.url, name = m.name, mime = m.mime))
            schedule(this, id, prefs.getBoolean("wifi", false))
        }
    }

    private fun share(d: Download) {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(d.mime)
            .putExtra(Intent.EXTRA_STREAM, Uri.parse(d.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }

    private fun open(d: Download) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(d.uri), d.mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
    }

    @Composable
    private fun History(reuse: (String) -> Unit) {
        val entries by remember { dao.all() }.collectAsState(emptyList())
        LazyColumn(Modifier.padding(16.dp)) {
            item {
                TextButton({ lifecycleScope.launch(Dispatchers.IO) { dao.clear() } }) {
                    Text(stringResource(R.string.clear))
                }
            }
            items(entries, key = { it.id }) { e ->
                ListItem(headlineContent = { Text(e.name) },
                    supportingContent = { Text(DateFormat.getDateTimeInstance().format(Date(e.time))) },
                    trailingContent = { Action(R.string.remove) { io { dao.remove(e) } } },
                    modifier = Modifier.clickable { reuse(e.url) })
            }
        }
    }
}
