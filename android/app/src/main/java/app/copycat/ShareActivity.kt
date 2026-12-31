package app.copycat

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import app.copycat.ui.ShareSheet
import app.copycat.ui.ShareState
import app.copycat.ui.names
import app.copycat.ui.overLimit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Payload {
    data class Files(val items: List<Item>) : Payload {
        val total get() = items.sumOf { it.size.coerceAtLeast(0) }
        val largest get() = items.maxOfOrNull { it.size } ?: 0L
    }
    data class Text(val text: String) : Payload

    data class Item(val uri: Uri, val name: String, val size: Long)
}

class ShareActivity : ComponentActivity() {
    private val state = mutableStateOf<ShareState>(ShareState.Loading)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        lifecycleScope.launch {
            val payload = withContext(Dispatchers.IO) {
                try {
                    parse(intent)
                } catch (e: RuntimeException) {
                    null
                }
            }
            showShare(payload, allowAutoSend = savedInstanceState == null)
        }
    }

    private suspend fun showShare(payload: Payload?, allowAutoSend: Boolean) {
        if (payload == null) {
            Toast.makeText(this, Language.resources.getString(R.string.no_content), Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        setContent {
            Language.Content {
                ShareSheet(payload, state.value, onSend = { send(payload, it) }, onClose = ::finish)
            }
        }
        load(payload, allowAutoSend)
    }

    private suspend fun load(payload: Payload, allowAutoSend: Boolean) {
        val ensured = DaemonClient.ensure(this)
        if (ensured !is DaemonClient.Ensure.Ok) {
            state.value = ShareState.Error(
                when (ensured) {
                    is DaemonClient.Ensure.Failed -> ensured.reason
                    else -> Language.resources.getString(R.string.share_root)
                },
            )
            return
        }
        val ov = runCatching { DaemonClient.overview() }.getOrElse {
            state.value = ShareState.Error(it.message ?: Language.resources.getString(R.string.read_devices_failed))
            return
        }
        if (!ov.initialized) {
            state.value = ShareState.Error(Language.resources.getString(R.string.pair_first))
            return
        }
        val ready = ShareState.Pick(ov)
        state.value = ready
        val only = ov.others.singleOrNull()
        if (allowAutoSend && only != null && only.online && !ready.needsConfirm(payload, only) && !overLimit(payload, only)) {
            send(payload, listOf(only))
        }
    }

    private fun send(payload: Payload, targets: List<Device>) {
        val pick = state.value as? ShareState.Pick ?: return
        val ids = targets.map { it.id }.toSet()
        if (targets.any { pick.needsConfirm(payload, it) } && !(pick.confirming && pick.selected == ids)) {
            state.value = pick.copy(selected = ids, confirming = true, error = null)
            return
        }
        state.value = ShareState.Sending(names(targets))
        lifecycleScope.launch {
            val ok = mutableListOf<Device>()
            val failed = mutableListOf<Device>()
            val errors = mutableListOf<String>()
            for (t in targets) {
                try {
                    sendTo(payload, t)
                    ok += t
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed += t
                    val msg = e.message ?: Language.resources.getString(R.string.send_failed)
                    errors += if (targets.size > 1) Language.resources.getString(R.string.device_error, t.name, msg) else msg
                }
            }
            if (failed.isEmpty()) {
                state.value = ShareState.Sent(names(ok))
                delay(900)
                finish()
                return@launch
            }
            val done = if (ok.isEmpty()) "" else Language.resources.getString(R.string.sent_partial, names(ok))
            state.value = pick.copy(selected = failed.map { it.id }.toSet(), confirming = false, error = done + errors.joinToString(Language.resources.getString(R.string.error_separator)))
        }
    }

    private suspend fun sendTo(payload: Payload, target: Device) {
        when (payload) {
            is Payload.Text -> DaemonClient.request("shareText", "device" to target.id, "text" to payload.text)
            is Payload.Files -> {
                withContext(Dispatchers.IO) {
                    val opened = mutableListOf<Pair<String, android.os.ParcelFileDescriptor>>()
                    try {
                        for (item in payload.items) opened += item.name to open(item)
                        DaemonClient.sendFiles(target.id, opened)
                    } finally {
                        opened.forEach { runCatching { it.second.close() } }
                    }
                }
            }
        }
    }

    private fun open(item: Payload.Item): android.os.ParcelFileDescriptor = try {
        contentResolver.openFileDescriptor(item.uri, "r") ?: throw DaemonException(Language.resources.getString(R.string.read_failed, item.name))
    } catch (e: SecurityException) {
        throw DaemonException(Language.resources.getString(R.string.read_denied, item.name))
    } catch (e: java.io.FileNotFoundException) {
        throw DaemonException(Language.resources.getString(R.string.file_missing, item.name))
    }

    private fun parse(intent: Intent?): Payload? {
        intent ?: return null
        val uris = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> return null
        }
        if (uris.any { it.scheme != "content" || it.authority?.substringAfterLast('@') == FilesProvider.AUTHORITY }) return null
        if (uris.isNotEmpty()) return Payload.Files(uris.mapIndexed { i, u -> describe(u, i) })
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()
            ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()
        return text?.takeIf { it.isNotEmpty() }?.let { Payload.Text(it) }
    }

    private fun describe(uri: Uri, index: Int): Payload.Item {
        var name: String? = null
        var size = -1L
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        val fallback = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: Language.resources.getString(R.string.shared_file, index + 1)
        return Payload.Item(uri, name?.takeIf { it.isNotBlank() } ?: fallback, size)
    }
}
