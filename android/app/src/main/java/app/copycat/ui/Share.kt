package app.copycat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import app.copycat.R
import app.copycat.Language
import app.copycat.Device
import app.copycat.Overview
import app.copycat.Payload

sealed interface ShareState {
    data object Loading : ShareState
    data class Error(val message: String) : ShareState
    data class Pick(
        val ov: Overview,
        val selected: Set<String>? = null,
        val confirming: Boolean = false,
        val error: String? = null,
    ) : ShareState {
        fun needsConfirm(p: Payload, d: Device): Boolean {
            val mb = ov.settings.relayConfirmMb
            return p is Payload.Files && !d.lan && mb > 0 && p.total > mb * 1024L * 1024L
        }
    }
    data class Sending(val device: String) : ShareState
    data class Sent(val device: String) : ShareState
}

fun names(ds: List<Device>): String = ds.joinToString(Language.resources.getString(R.string.list_separator)) { it.name }

fun overLimit(p: Payload, d: Device): Boolean {
    val max = d.maxFile ?: return false
    return p is Payload.Files && p.largest > max
}

fun fmtSize(n: Long): String = when {
    n < 0 -> Language.resources.getString(R.string.unknown_size)
    n < 1024 -> "$n B"
    n < 1024 * 1024 -> "%.1f KB".format(Language.locale, n / 1024.0)
    n < 1024L * 1024 * 1024 -> "%.1f MB".format(Language.locale, n / 1024.0 / 1024)
    else -> "%.2f GB".format(Language.locale, n / 1024.0 / 1024 / 1024)
}

@Composable
fun ShareSheet(payload: Payload, state: ShareState, onSend: (List<Device>) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val rise = remember { Animatable(1f) }
    LaunchedEffect(Unit) { rise.animateTo(0f, S.bouncy()) }
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = 1f - rise.value }.background(Color(0x66000000))
                .clickable(remember { MutableInteractionSource() }, null, onClick = onClose),
        )
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .graphicsLayer { translationY = rise.value * with(density) { 420.dp.toPx() } }
                .background(C.Paper)
                .clickable(remember { MutableInteractionSource() }, null) {},
        ) {
            Box(Modifier.fillMaxWidth().height(6.dp).background(C.Red))
            Column(Modifier.padding(horizontal = Pad).padding(top = 16.dp).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(11.dp).background(C.Red))
                    Spacer(Modifier.width(9.dp))
                    Text(stringResource(R.string.send_to_pc), style = T.label, modifier = Modifier.weight(1f))
                    Box(Modifier.pressable(onClose).padding(4.dp)) { Icon(Icons.X, 20.dp, description = stringResource(R.string.close)) }
                }
                Spacer(Modifier.height(14.dp))
                Summary(payload)
                Spacer(Modifier.height(18.dp))
                AnimatedContent(
                    targetState = state,
                    contentKey = { it::class },
                    transitionSpec = { fadeIn(S.gentle()) togetherWith fadeOut(S.snappy()) },
                    label = "share",
                ) { s ->
                    when (s) {
                        ShareState.Loading -> Text(stringResource(R.string.connecting_share), style = T.bodyMute, modifier = Modifier.padding(vertical = 18.dp))
                        is ShareState.Error -> Column {
                            Text(s.message, style = text(15.sp, 700, color = C.Red, line = 22.sp))
                            Spacer(Modifier.height(16.dp))
                            GhostButton(stringResource(R.string.close), onClose)
                        }
                        is ShareState.Pick -> Picker(payload, s, onSend)
                        is ShareState.Sending -> Text(stringResource(R.string.handing_off, s.device), style = text(22.sp, 900), modifier = Modifier.padding(vertical = 18.dp))
                        is ShareState.Sent -> Row(Modifier.padding(vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Check, 26.dp, C.Red)
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.send_started, s.device), style = text(22.sp, 900), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Summary(p: Payload) {
    when (p) {
        is Payload.Text -> {
            val link = Regex("https?://\\S+", RegexOption.IGNORE_CASE).containsMatchIn(p.text)
            Text(if (link) stringResource(R.string.link) else stringResource(R.string.plain_text), style = T.monoSmall.copy(color = C.Red))
            Spacer(Modifier.height(6.dp))
            Text(p.text, style = text(20.sp, 700, line = 27.sp), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        is Payload.Files -> {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${p.items.size}", style = text(64.sp, 900, F.Grotesk, (-0.05).em, 60.sp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.padding(bottom = 6.dp)) {
                    Text(pluralStringResource(R.plurals.files_label, p.items.size), style = text(15.sp, 900))
                    Text(if (p.items.any { it.size < 0 }) stringResource(R.string.unknown_size) else fmtSize(p.total), style = T.mono)
                }
            }
            Spacer(Modifier.height(8.dp))
            for (item in p.items.take(3)) Text(item.name, style = text(14.sp, line = 21.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (p.items.size > 3) Text(pluralStringResource(R.plurals.items_total, p.items.size, p.items.size), style = text(14.sp, color = C.Mute, line = 21.sp))
        }
    }
}

@Composable
private fun Picker(payload: Payload, s: ShareState.Pick, onSend: (List<Device>) -> Unit) {
    val ctx = LocalContext.current
    val others = s.ov.others
    var picked by remember(s.selected) {
        mutableStateOf(s.selected ?: setOfNotNull(others.sortedBy { if (it.lan) 0 else if (it.relay) 1 else 2 }.firstOrNull()?.id))
    }
    val targets = others.filter { it.id in picked }
    val many = others.size > 1
    Column {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            Text(if (many) stringResource(R.string.send_multiple) else stringResource(R.string.send_to), style = T.label, modifier = Modifier.weight(1f))
            Text(if (many) "${targets.size} / ${others.size} SELECTED" else pluralStringResource(R.plurals.share_device_count, others.size, others.size), style = T.mono)
        }
        Rule(2.dp)
        if (others.isEmpty()) Text(stringResource(R.string.no_devices), style = T.bodyMute, modifier = Modifier.padding(vertical = 14.dp))
        for (d in others) {
            val on = d.id in picked
            Row(
                Modifier.fillMaxWidth().pressable({ picked = if (on) picked - d.id else picked + d.id }).padding(vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(12.dp).background(if (on) C.Red else C.Ink).padding(2.dp).background(if (on) C.Red else C.Paper))
                Spacer(Modifier.width(12.dp))
                Text(d.name, style = text(18.sp, 900), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                val (label, color) = when {
                    d.lan -> stringResource(R.string.lan) to C.Red
                    d.relay -> stringResource(R.string.via_relay) to C.Ink
                    else -> stringResource(R.string.offline) to C.Mute
                }
                Text(label, style = T.mono.copy(color = color))
            }
            Rule()
        }
        val confirming = s.confirming && s.selected == picked
        val relay = targets.filter { s.needsConfirm(payload, it) }
        val offline = targets.filter { !it.online }
        val tooBig = targets.filter { overLimit(payload, it) }
        val blocked = tooBig.isNotEmpty()
        val note = when {
            s.error != null -> s.error
            blocked -> {
                val limits = tooBig.joinToString(Language.resources.getString(R.string.list_separator)) { ctx.getString(R.string.limit_for, it.name, fmtSize(it.maxFile ?: 0)) }
                stringResource(R.string.over_limit, limits)
            }
            confirming -> stringResource(R.string.confirm_bandwidth)
            relay.isNotEmpty() -> if (targets.size > 1) stringResource(R.string.relay_targets, names(relay)) else stringResource(R.string.relay_only)
            offline.isNotEmpty() -> stringResource(R.string.offline_targets, names(offline))
            else -> null
        }
        if (note != null) {
            Spacer(Modifier.height(12.dp))
            val strong = s.error != null || confirming || blocked
            Text(note, style = text(13.sp, if (strong) 700 else 400, color = if (strong) C.Red else C.Ink, line = 19.sp))
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton(
                when {
                    others.isEmpty() -> stringResource(R.string.no_targets)
                    targets.isEmpty() -> stringResource(R.string.select_targets)
                    confirming -> stringResource(R.string.confirm_via_relay)
                    targets.size == 1 -> stringResource(R.string.send_target, targets[0].name)
                    else -> pluralStringResource(R.plurals.send_count, targets.size, targets.size)
                },
                { if (targets.isNotEmpty() && !blocked) onSend(targets) },
                enabled = targets.isNotEmpty() && !blocked,
                icon = Icons.ArrowRight,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
