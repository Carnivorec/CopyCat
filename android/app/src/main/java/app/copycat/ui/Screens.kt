package app.copycat.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.net.Uri
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import app.copycat.R
import app.copycat.Language
import app.copycat.AppModel
import app.copycat.Clip
import app.copycat.Device
import app.copycat.FilesProvider
import app.copycat.Invite
import app.copycat.Notifier
import app.copycat.NotifyPrefs
import app.copycat.Overview
import app.copycat.PairRequest
import app.copycat.Phase
import app.copycat.Speed
import app.copycat.Transfer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date

enum class Page(val label: Int) { Clipboard(R.string.clipboard), Devices(R.string.devices), Transfer(R.string.transfers), Settings(R.string.settings) }

@Composable
fun fmtTime(ms: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val hhmm = remember(locale) { SimpleDateFormat("HH:mm", locale) }
    val mdhm = remember(locale) { SimpleDateFormat("MM-dd HH:mm", locale) }
    val c = Calendar.getInstance()
    val today = c.get(Calendar.DAY_OF_YEAR) to c.get(Calendar.YEAR)
    c.timeInMillis = ms
    return if (c.get(Calendar.DAY_OF_YEAR) to c.get(Calendar.YEAR) == today) hhmm.format(Date(ms)) else mdhm.format(Date(ms))
}

@Composable
fun kindLabel(k: String) = when (k) {
    "otp" -> stringResource(R.string.otp)
    "link" -> stringResource(R.string.link)
    "code" -> stringResource(R.string.code)
    "image" -> stringResource(R.string.image)
    "text" -> stringResource(R.string.text_kind)
    else -> stringResource(R.string.other)
}

@Composable
fun statusText(ov: Overview): Pair<String, Boolean> {
    val online = ov.onlineCount
    val lan = ov.others.any { it.lan }
    val relay = ov.relay
    val s = when {
        ov.paused -> stringResource(R.string.sync_paused)
        relay?.connected == true -> if (online > 0) (if (lan) pluralStringResource(R.plurals.online_lan, online, online) else pluralStringResource(R.plurals.online, online, online)) else stringResource(R.string.connected_alone)
        online > 0 -> pluralStringResource(R.plurals.online_lan_only, online, online)
        relay?.configured != true -> stringResource(R.string.waiting_lan)
        relay.enabled -> stringResource(R.string.connecting_relay)
        else -> stringResource(R.string.relay_off)
    }
    return s to (!ov.paused && (relay?.connected == true || online > 0))
}

fun copySensitive(ctx: Context, text: String) {
    val cm = ctx.getSystemService(ClipboardManager::class.java)
    val clip = ClipData.newPlainText(ctx.getString(R.string.clip_pairing_code), text)
    clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    cm.setPrimaryClip(clip)
}

@Composable
fun Root(model: AppModel, pendingInvite: String?, onInviteConsumed: () -> Unit, openPage: Page? = null, onPageOpened: () -> Unit = {}) {
    val phase by model.phase.collectAsState()
    val ov by model.overview.collectAsState()
    val pair by model.pair.collectAsState()
    val revoked by model.revoked.collectAsState()
    RootContent(model, phase, ov, pair, revoked, pendingInvite, onInviteConsumed, openPage = openPage, onPageOpened = onPageOpened)
}

@Composable
internal fun RootContent(
    model: AppModel,
    phase: Phase,
    ov: Overview?,
    pair: PairRequest?,
    revoked: Boolean,
    pendingInvite: String?,
    onInviteConsumed: () -> Unit,
    initialPage: Page = Page.Clipboard,
    openPage: Page? = null,
    onPageOpened: () -> Unit = {},
    confirmWipe: Boolean = false,
) {
    val ctx = LocalContext.current
    var scanning by rememberSaveable { mutableStateOf(false) }
    var wipeAsk by rememberSaveable { mutableStateOf(confirmWipe) }
    val askWipe = { wipeAsk = true }
    var scanned by remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize().background(C.Paper)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
            TopBar(ov, phase)
            Box(Modifier.weight(1f)) {
                when {
                    phase is Phase.NoRoot -> Notice(
                        stringResource(R.string.root_required),
                        stringResource(R.string.root_help),
                        stringResource(R.string.retry),
                    ) { model.connect() }
                    phase is Phase.Failed -> Notice(
                        stringResource(R.string.startup_failed), phase.reason, stringResource(R.string.retry),
                        secondary = stringResource(R.string.wipe_before), onSecondary = askWipe,
                    ) { model.connect() }
                    phase is Phase.Wiping -> Splash(stringResource(R.string.wiping_device))
                    phase is Phase.Wiped -> Notice(
                        stringResource(R.string.wiped),
                        stringResource(R.string.wiped_details),
                        stringResource(R.string.uninstall_app),
                        secondary = stringResource(R.string.skip_uninstall), secondaryIcon = Icons.ArrowRight, onSecondary = { model.connect() },
                    ) { uninstall(ctx) }
                    phase is Phase.WipeFailed -> Notice(
                        stringResource(R.string.wipe_failed), phase.reason, stringResource(R.string.try_again),
                        secondary = stringResource(R.string.back_to_app), secondaryIcon = Icons.ArrowRight, onSecondary = { model.connect() },
                    ) { model.wipe() }
                    phase !is Phase.Ready || ov == null -> Splash()
                    !ov.initialized -> Onboarding(
                        model, ov,
                        invite = scanned ?: pendingInvite,
                        onInviteConsumed = { scanned = null; onInviteConsumed() },
                        onScan = { scanning = true },
                        onWipe = askWipe,
                    )
                    else -> Main(model, ov, initialPage, openPage, onPageOpened, askWipe)
                }
            }
        }
        if (pair != null) PairSheet(model, pair)
        if (scanning) ScanSheet(onResult = { scanned = it; scanning = false }, onClose = { scanning = false })
        if (revoked && phase == Phase.Ready) Notice(
            stringResource(R.string.revoked),
            stringResource(R.string.revoked_details),
            stringResource(R.string.start_over),
            Modifier.background(C.Paper).windowInsetsPadding(WindowInsets.statusBars),
            secondary = stringResource(R.string.wipe_before), onSecondary = askWipe,
        ) { model.leaveGroup() }
        if (wipeAsk) WipeConfirm(onConfirm = { wipeAsk = false; model.wipe() }, onCancel = { wipeAsk = false })
        ToastHost(
            model.toasts,
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 86.dp),
        )
    }
}

@Composable
private fun TopBar(ov: Overview?, phase: Phase) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Pad, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(11.dp).background(C.Red))
        Spacer(Modifier.width(9.dp))
        Text("CopyCat", style = text(15.sp, 800, F.Grotesk, (-0.01).em))
        Spacer(Modifier.weight(1f))
        val (label, live) = when {
            phase is Phase.Wiping -> stringResource(R.string.wiping) to false
            phase is Phase.Wiped -> stringResource(R.string.wiped) to false
            phase !is Phase.Ready -> stringResource(R.string.daemon) to false
            ov == null -> "" to false
            !ov.initialized -> stringResource(R.string.no_group) to false
            else -> statusText(ov)
        }
        Box(Modifier.size(7.dp).background(if (live) C.Red else C.Mute))
        Spacer(Modifier.width(7.dp))
        Text(label, style = text(12.sp, 500))
    }
}

@Composable
private fun Splash(label: String = stringResource(R.string.connecting_daemon)) {
    Column(Modifier.fillMaxSize().padding(Pad), verticalArrangement = Arrangement.Center) {
        Text("CopyCat", style = text(64.sp, 900, F.Grotesk, (-0.045).em))
        Spacer(Modifier.height(14.dp))
        val w = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            while (true) {
                w.animateTo(1f, S.rule())
                w.animateTo(0f, S.rule())
            }
        }
        Box(Modifier.fillMaxWidth(0.7f).height(8.dp)) { Box(Modifier.fillMaxWidth(w.value.coerceIn(0.02f, 1f)).height(8.dp).background(C.Red)) }
        Spacer(Modifier.height(18.dp))
        Text(label, style = T.mono)
    }
}

@Composable
private fun Notice(
    title: String,
    body: String,
    action: String?,
    modifier: Modifier = Modifier,
    secondary: String? = null,
    secondaryIcon: ImageVector = Icons.Trash,
    onSecondary: () -> Unit = {},
    onAction: () -> Unit,
) {
    Column(modifier.fillMaxSize().padding(Pad), verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(14.dp).background(C.Red))
        Spacer(Modifier.height(18.dp))
        Text(title, style = if (english()) T.title.copy(fontSize = 32.sp, lineHeight = 37.sp) else T.title)
        Spacer(Modifier.height(16.dp))
        Text(body, style = T.body)
        if (action != null) {
            Spacer(Modifier.height(28.dp))
            PrimaryButton(action, onAction, icon = Icons.ArrowRight)
        }
        if (secondary != null) {
            Spacer(Modifier.height(14.dp))
            TextAction(secondary, secondaryIcon, onSecondary)
        }
    }
}

private fun uninstall(ctx: Context) {
    ctx.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${ctx.packageName}")))
}

@Composable
private fun WipeConfirm(onConfirm: () -> Unit, onCancel: () -> Unit) {
    BackHandler(onBack = onCancel)
    Column(
        Modifier.fillMaxSize().background(C.Paper).clickable(remember { MutableInteractionSource() }, null) {}
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState()).padding(Pad),
    ) {
        Spacer(Modifier.height(36.dp))
        Box(Modifier.size(14.dp).background(C.Red))
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.wipe), style = if (english()) T.title.copy(fontSize = 32.sp, lineHeight = 37.sp) else T.title)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.wipe_intro), style = T.body)
        Spacer(Modifier.height(24.dp))
        WipeList(stringResource(R.string.will_delete), listOf(stringResource(R.string.wipe_identity), stringResource(R.string.wipe_history), stringResource(R.string.wipe_daemon)))
        WipeList(stringResource(R.string.will_keep), listOf(stringResource(R.string.wipe_files)))
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.wipe_warning), style = T.bodyMute)
        Spacer(Modifier.height(28.dp))
        PrimaryButton(stringResource(R.string.wipe), onConfirm, icon = Icons.Trash)
        Spacer(Modifier.height(14.dp))
        TextAction(stringResource(R.string.cancel), Icons.X, onCancel)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun WipeList(title: String, items: List<String>) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) { Text(title, style = T.label) }
    Rule(2.dp)
    for (item in items) {
        Text(item, style = T.body, modifier = Modifier.padding(vertical = 10.dp))
        Rule()
    }
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun Main(model: AppModel, ov: Overview, initialPage: Page, openPage: Page?, onPageOpened: () -> Unit, onWipe: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(initialPage) }
    LaunchedEffect(openPage) {
        if (openPage != null) {
            page = openPage
            onPageOpened()
        }
    }
    Column(Modifier.fillMaxSize()) {
        Header(page, ov)
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                (slideInHorizontally(S.snappy()) { it / 5 * dir } + fadeIn(S.gentle())) togetherWith
                    (slideOutHorizontally(S.snappy()) { -it / 5 * dir } + fadeOut(S.snappy()))
            },
            modifier = Modifier.weight(1f).clipToBounds(),
            label = "page",
        ) { p ->
            when (p) {
                Page.Clipboard -> ClipboardPage(model, ov)
                Page.Devices -> DevicesPage(model, ov)
                Page.Transfer -> TransferPage(model, ov)
                Page.Settings -> SettingsPage(model, ov, onWipe)
            }
        }
        BottomNav(page) { page = it }
    }
}

@Composable
private fun Header(page: Page, ov: Overview) {
    val ctx = LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty() }
    val days = ov.settings.historyDays
    val (n, label, aside) = when (page) {
        Page.Clipboard -> Triple(
            ov.history.size,
            pluralStringResource(R.plurals.clipboard_items, ov.history.size),
            if (days > 1) pluralStringResource(R.plurals.keep_days, days, days) else stringResource(R.string.keep_day),
        )
        Page.Devices -> Triple(ov.devices.size, pluralStringResource(R.plurals.device_label, ov.devices.size), ov.relay?.addr?.ifEmpty { null }?.uppercase() ?: stringResource(R.string.lan_only))
        Page.Transfer -> Triple(ov.transfers.size, pluralStringResource(R.plurals.transfer_label, ov.transfers.size), Notifier.shortDir(ov.receiveDir).uppercase())
        Page.Settings -> Triple(ov.history.size, pluralStringResource(R.plurals.clipboard_items, ov.history.size), "V$version")
    }
    Column(Modifier.padding(horizontal = Pad)) {
        Odometer(n, text(96.sp, 900, F.Grotesk, (-0.05).em), Modifier.padding(top = 2.dp))
        Rule(2.dp)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = text(15.sp, 900))
            Spacer(Modifier.weight(1f))
            Text(aside, style = T.mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun BottomNav(page: Page, onSelect: (Page) -> Unit) {
    val english = english()
    val navSize = if (LocalConfiguration.current.screenWidthDp < 390) 13.sp else 15.sp
    Column(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
        Rule(2.dp, modifier = Modifier.padding(horizontal = Pad))
        Row(Modifier.fillMaxWidth().padding(horizontal = Pad, vertical = 6.dp)) {
            for (p in Page.entries) {
                val on = p == page
                val sq by animateFloatAsState(if (on) 1f else 0f, S.bouncy(), label = "nav")
                Row(
                    Modifier.weight(1f).pressable({ onSelect(p) }).padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(9.dp).graphicsLayer { scaleX = sq; scaleY = sq }.background(C.Red))
                    Spacer(Modifier.width(if (english) 4.dp else 8.dp))
                    Text(stringResource(p.label), style = text(if (english) navSize else 18.sp, 900, color = if (on) C.Ink else C.Mute))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClipboardPage(model: AppModel, ov: Overview) {
    var query by rememberSaveable { mutableStateOf("") }
    val haptic = LocalHapticFeedback.current
    val hero = ov.history.firstOrNull()
    val rest = ov.history.drop(1).filter { query.isBlank() || (it.text ?: "").contains(query, ignoreCase = true) || it.device.contains(query) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = Pad)) {
        item(key = "hero") { Hero(hero, onCopy = { haptic.performHapticFeedback(HapticFeedbackType.Confirm); model.copy(it.id) }, onDelete = { model.forget(it.id) }) }
        stickyHeader(key = "head") {
            Row(Modifier.fillMaxWidth().background(C.Paper).padding(top = 18.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("NO.", style = T.mono, modifier = Modifier.width(40.dp))
                Icon(Icons.Search, 15.dp, C.Mute)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(stringResource(R.string.search_history), style = text(14.sp, color = C.Mute))
                    BasicTextField(query, { query = it }, singleLine = true, textStyle = text(14.sp), cursorBrush = SolidColor(C.Red), modifier = Modifier.fillMaxWidth())
                }
                Text(stringResource(R.string.time_label), style = text(12.sp, 700))
            }
            Rule(2.dp)
        }
        itemsIndexed(rest, key = { _, c -> c.id }) { i, c ->
            Box(Modifier.animateItem(fadeInSpec = S.gentle(), placementSpec = S.snappy(), fadeOutSpec = S.snappy())) {
                SwipeRow(onRemove = { model.forget(c.id) }, onTap = { haptic.performHapticFeedback(HapticFeedbackType.Confirm); model.copy(c.id) }) {
                    ClipRow(i + 2, c)
                }
            }
        }
        item(key = "tail") {
            Text(
                if (ov.history.size <= 1) stringResource(R.string.earlier_items) else stringResource(R.string.history_hint),
                style = text(13.sp, color = C.Mute),
                modifier = Modifier.padding(top = 18.dp, bottom = 28.dp),
            )
        }
    }
}

@Composable
private fun Hero(c: Clip?, onCopy: (Clip) -> Unit, onDelete: (Clip) -> Unit) {
    AnimatedContent(
        targetState = c,
        contentKey = { it?.id },
        transitionSpec = {
            (slideInVertically(S.bouncy()) { -it / 4 } + fadeIn(S.gentle())) togetherWith (slideOutVertically(S.snappy()) { it / 5 } + fadeOut(S.snappy()))
        },
        label = "hero",
    ) { clip ->
        Column(Modifier.fillMaxWidth()) {
            if (clip == null) {
                Text(stringResource(R.string.empty_clipboard), style = text(40.sp, 900, line = 44.sp))
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.empty_clipboard_hint), style = T.bodyMute)
                Spacer(Modifier.height(18.dp))
                Rule(4.dp, C.Red)
                return@Column
            }
            val from = if (clip.mine) stringResource(R.string.copied_here) else stringResource(R.string.copied_from, clip.device.uppercase())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(from.let { if (english()) it.uppercase() else it }, style = T.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${kindLabel(clip.kind)} · ${fmtTime(clip.time)}", style = T.mono)
            }
            Spacer(Modifier.height(10.dp))
            val body = clip.text ?: stringResource(if (clip.hasImage) R.string.image else R.string.no_preview)
            val style = when (clip.kind) {
                "otp" -> text(78.sp, 900, F.Grotesk, (-0.04).em, 80.sp)
                "code" -> text(22.sp, 600, F.Mono, line = 30.sp)
                "link" -> text(26.sp, 800, F.Grotesk, (-0.02).em, 31.sp)
                else -> text(30.sp, 900, line = 38.sp, spacing = (-0.01).em)
            }
            Text(body.trim(), style = style, maxLines = if (clip.kind == "otp") 1 else 4, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(16.dp))
            val wipe = remember { Animatable(0f) }
            LaunchedEffect(clip.id) { wipe.animateTo(1f, S.rule()) }
            Box(Modifier.fillMaxWidth(wipe.value.coerceAtLeast(0.001f)).height(4.dp).background(C.Red))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextAction(stringResource(R.string.copy), Icons.Copy, { onCopy(clip) })
                Spacer(Modifier.width(22.dp))
                TextAction(stringResource(R.string.delete), Icons.Trash, { onDelete(clip) })
                Spacer(Modifier.weight(1f))
                Text(pluralStringResource(R.plurals.characters, clip.chars, clip.chars), style = T.mono.copy(color = C.Mute))
            }
        }
    }
}

@Composable
private fun ClipRow(n: Int, c: Clip) {
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), verticalAlignment = Alignment.Top) {
            Text("%02d".format(LocalConfiguration.current.locales[0], n), style = T.mono, modifier = Modifier.width(40.dp).padding(top = 3.dp))
            Column(Modifier.weight(1f)) {
                val kind = if (c.kind == "otp" || c.kind == "link" || c.kind == "code") kindLabel(c.kind) + "  " else ""
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (kind.isNotEmpty()) Text(kind.trim(), style = T.monoSmall.copy(color = C.Red), modifier = Modifier.padding(end = 8.dp))
                    Text(
                        (c.text ?: stringResource(if (c.hasImage) R.string.image else R.string.no_preview)).replace('\n', ' '),
                        style = if (c.kind == "code") text(15.sp, 500, F.Mono) else T.row,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(if (c.mine) stringResource(R.string.this_device) else c.device, style = text(12.sp, 700))
            }
            Text(fmtTime(c.time), style = T.mono, modifier = Modifier.padding(start = 12.dp, top = 3.dp))
        }
        Rule()
    }
}

@Composable
private fun DevicesPage(model: AppModel, ov: Overview) {
    var invite by remember { mutableStateOf<Invite?>(null) }
    val scope = rememberCoroutineScope()
    BackHandler(invite != null) { invite = null }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Pad)) {
        Text(stringResource(R.string.encryption), style = T.bodyMute)
        Spacer(Modifier.height(16.dp))
        Rule(2.dp)
        ov.devices.forEachIndexed { i, d -> DeviceRow(i + 1, d) { model.removeDevice(d.id) } }
        val speeds by model.speeds.collectAsState()
        SpeedSection(ov, speeds, model::speedTest, model::cancelSpeedTest)
        Spacer(Modifier.height(22.dp))
        AnimatedContent(
            targetState = invite,
            transitionSpec = { (slideInVertically(S.bouncy()) { it / 3 } + fadeIn(S.gentle())) togetherWith fadeOut(S.snappy()) },
            label = "invite",
        ) { inv ->
            if (inv == null) {
                PrimaryButton(stringResource(R.string.add_device), { scope.launch { invite = model.invite() } }, icon = Icons.Plus)
            } else {
                InvitePanel(inv) { invite = null }
            }
        }
        Spacer(Modifier.height(32.dp))
    }
}

private data class SpeedRowData(val target: String, val name: String, val sub: String, val path: String, val ready: Boolean, val why: String)

private fun mbs(b: Long): String {
    val v = b / 1024.0 / 1024.0
    return when {
        v >= 100 -> "%.0f".format(Language.locale, v)
        v >= 10 -> "%.1f".format(Language.locale, v)
        else -> "%.2f".format(Language.locale, v)
    }
}

@Composable
internal fun SpeedSection(ov: Overview, speeds: Map<String, Speed>, onStart: (String) -> Unit, onStop: () -> Unit) {
    val relay = ov.relay
    val rows = buildList {
        if (relay != null && relay.configured) {
            val reason = stringResource(if (relay.enabled) R.string.disconnected else R.string.turned_off)
            add(SpeedRowData("relay", stringResource(R.string.relay_server), relay.addr, if (relay.connected) "relay" else "off", relay.connected, reason))
        }
        for (d in ov.devices.filter { !it.me }) {
            val path = if (d.lan) "lan" else if (d.relay) "relay" else "off"
            add(SpeedRowData(d.id, d.name, if (d.lan) stringResource(R.string.direct_lan) else stringResource(if (d.relay) R.string.via_relay else R.string.offline), path, d.online, stringResource(R.string.offline)))
        }
    }
    if (rows.isEmpty()) return
    val busy = rows.any { speeds[it.target]?.running == true }
    Spacer(Modifier.height(18.dp))
    Section(stringResource(R.string.speed_test), stringResource(R.string.metrics))
    Spacer(Modifier.height(10.dp))
    Text(stringResource(R.string.speed_help), style = T.bodyMute)
    Spacer(Modifier.height(4.dp))
    rows.forEachIndexed { i, r -> SpeedRow(i + 1, r, speeds[r.target], busy, { onStart(r.target) }, onStop) }
}

@Composable
private fun SpeedRow(n: Int, r: SpeedRowData, s: Speed?, busy: Boolean, onStart: () -> Unit, onStop: () -> Unit) {
    val running = s?.running == true
    val progress by animateFloatAsState(if (running) maxOf(0.02f, s.progress) else 0f, S.gentle(), label = "speed")
    val up = if (s?.phase == "upload") s.rate else s?.up
    val down = if (s?.phase == "download") s.rate else s?.down
    val via = if (s != null && running && r.target != "relay") (stringResource(if (s.lan) R.string.direct_lan else R.string.via_relay)) else r.sub
    val msg = when (s?.phase) {
        "failed" -> s.error
        "cancelled" -> stringResource(R.string.cancelled)
        else -> s?.note
    }
    Column {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.Top) {
            Text("%02d".format(LocalConfiguration.current.locales[0], n), style = T.mono.copy(color = if (running) C.Red else C.Ink), modifier = Modifier.width(36.dp).padding(top = 6.dp))
            Column(Modifier.weight(1f)) {
                Text(r.name, style = text(22.sp, 900, line = 26.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val color = when (r.path) {
                        "lan" -> C.Red
                        "relay" -> C.Ink
                        else -> C.Mute
                    }
                    Box(Modifier.size(7.dp).background(color))
                    Spacer(Modifier.width(7.dp))
                    Text(via, style = T.monoSmall.copy(color = if (r.path == "relay") C.Ink else color), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(10.dp))
            when {
                running -> TextAction(stringResource(R.string.stop), Icons.Square, onStop, C.Red)
                !r.ready -> Text(r.why, style = text(14.sp, 500, color = C.Mute), modifier = Modifier.padding(vertical = 8.dp))
                busy -> Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Gauge, 17.dp, C.Mute)
                    Spacer(Modifier.width(7.dp))
                    Text(if (s != null) stringResource(R.string.retest) else stringResource(R.string.speed_action), style = text(14.sp, 700, color = C.Mute))
                }
                else -> TextAction(if (s != null) stringResource(R.string.retest) else stringResource(R.string.speed_action), Icons.Gauge, onStart)
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 36.dp, top = 12.dp)) {
            val latency = s?.latency?.let { (if (it >= 100) "%.0f" else "%.1f").format(Language.locale, it) }
            SpeedCell(stringResource(R.string.latency), latency, "ms", null, s?.phase == "latency", Modifier.weight(0.8f))
            SpeedCell(stringResource(R.string.upload), up?.let(::mbs), "MB/s", up, s?.phase == "upload", Modifier.weight(1f))
            SpeedCell(stringResource(R.string.download), down?.let(::mbs), "MB/s", down, s?.phase == "download", Modifier.weight(1f))
        }
        if (msg != null) {
            Text(msg, style = text(12.5.sp, 500, line = 18.sp, color = if (s?.phase == "failed") C.Red else Color(0xFF666666)), modifier = Modifier.padding(start = 36.dp, top = 8.dp))
        }
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().height(3.dp)) {
            Rule(modifier = Modifier.align(Alignment.BottomStart))
            Box(Modifier.fillMaxWidth(progress).height(3.dp).background(C.Red))
        }
    }
}

@Composable
private fun SpeedCell(label: String, value: String?, unit: String, bytes: Long?, live: Boolean, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = T.monoSmall.copy(color = C.Mute))
        Spacer(Modifier.height(2.dp))
        if (value == null) {
            Text("—", style = text(24.sp, 300, F.Grotesk, color = if (live) C.Red else C.Faint))
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, style = text(24.sp, 800, F.Grotesk, (-0.03).em, color = if (live) C.Red else C.Ink))
                Spacer(Modifier.width(3.dp))
                Text(unit, style = T.monoSmall.copy(color = if (live) C.Red else C.Mute), modifier = Modifier.padding(bottom = 4.dp))
            }
            if (bytes != null) Text("≈ ${bytes * 8 / 1_000_000} Mbps", style = T.monoSmall.copy(color = C.Mute, fontSize = 10.sp))
        }
    }
}

@Composable
private fun DeviceRow(n: Int, d: Device, onRemove: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(confirm) {
        if (confirm) {
            delay(3000)
            confirm = false
        }
    }
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.Top) {
            Text("%02d".format(LocalConfiguration.current.locales[0], n), style = T.mono, modifier = Modifier.width(36.dp).padding(top = 8.dp))
            Column(Modifier.weight(1f)) {
                Text(d.name, style = text(26.sp, 900, line = 30.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (d.platform == "android") Icons.Phone else Icons.Monitor, 13.dp, C.Mute)
                    Spacer(Modifier.width(6.dp))
                    Text("${d.platform.uppercase()} · ${d.short}", style = T.mono.copy(color = C.Mute))
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val (label, color) = when {
                        d.me -> stringResource(R.string.this_device) to C.Mute
                        d.lan -> stringResource(R.string.direct_lan) to C.Red
                        d.relay -> stringResource(R.string.via_relay) to C.Ink
                        else -> stringResource(R.string.offline) to C.Faint
                    }
                    Box(Modifier.size(9.dp).background(color))
                    Spacer(Modifier.width(8.dp))
                    Text(label, style = text(14.sp, 700, color = if (d.lan) C.Red else C.Ink))
                    Spacer(Modifier.weight(1f))
                    if (!d.me) {
                        TextAction(stringResource(if (confirm) R.string.confirm_remove else R.string.remove), Icons.Trash, {
                            if (confirm) onRemove() else confirm = true
                        }, if (confirm) C.Red else C.Ink)
                    }
                }
            }
        }
        Rule()
    }
}

@Composable
private fun InvitePanel(inv: Invite, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val ttl = remember { Animatable(1f) }
    LaunchedEffect(inv.uri) {
        ttl.snapTo(1f)
        ttl.animateTo(0f, tween(120_000, easing = LinearEasing))
        onClose()
    }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.add_device), style = text(22.sp, 900), modifier = Modifier.weight(1f))
            Box(Modifier.pressable(onClose).padding(6.dp)) { Icon(Icons.X, 20.dp, description = stringResource(R.string.close)) }
        }
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.invite_help), style = T.bodyMute)
        Spacer(Modifier.height(18.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            QrMatrix(inv.matrix, Modifier.size(minOf(maxWidth, 280.dp)))
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(3.dp).background(C.Faint)) {
            Box(Modifier.fillMaxWidth(ttl.value.coerceAtLeast(0.001f)).height(3.dp).background(C.Red))
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text(stringResource(R.string.single_use), style = T.mono)
            Spacer(Modifier.weight(1f))
            Text("${(ttl.value * 120).toInt()} S", style = T.mono)
        }
        Spacer(Modifier.height(16.dp))
        Text(inv.uri, style = text(12.sp, 400, F.Mono, line = 18.sp, color = Color(0xFF555555)), maxLines = 3, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton(stringResource(R.string.copy_pairing_code), { copySensitive(ctx, inv.uri) }, icon = Icons.Copy)
            GhostButton(stringResource(R.string.send), {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, inv.uri)
                ctx.startActivity(Intent.createChooser(send, ctx.getString(R.string.send_pairing_code)))
            }, icon = Icons.ArrowRight)
        }
    }
}

@Composable
fun transferStatus(t: Transfer, online: Boolean): Pair<String, String> {
    val pct = (t.progress * 100).toInt()
    return when (t.state) {
        "preparing" -> stringResource(R.string.preparing) to stringResource(R.string.checksum)
        "waiting" -> if (t.outgoing) (stringResource(if (online) R.string.waiting_peer else R.string.waiting_online)) to (if (t.done > 0) "$pct%" else "") else stringResource(R.string.paused) to "$pct%"
        "asking" -> stringResource(R.string.waiting_approval) to ""
        "active" -> "$pct%" to (if (t.rate > 0) "${fmtSize(t.rate)}/s" else "")
        "done" -> (if (t.outgoing) stringResource(R.string.delivered) else if (t.text != null) stringResource(R.string.received) else stringResource(R.string.saved)) to fmtTime(t.finished ?: t.time)
        "failed" -> stringResource(R.string.failed) to (t.error ?: "")
        else -> stringResource(R.string.cancelled) to fmtTime(t.finished ?: t.time)
    }
}

@Composable
private fun TransferPage(model: AppModel, ov: Overview) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = Pad)) {
        item(key = "intro") {
            Text(
                stringResource(R.string.transfers_intro, Notifier.shortDir(ov.receiveDir)),
                style = T.bodyMute,
            )
            Spacer(Modifier.height(16.dp))
            Rule(2.dp)
        }
        itemsIndexed(ov.transfers, key = { _, t -> t.id }) { i, t ->
            Box(Modifier.animateItem(fadeInSpec = S.gentle(), placementSpec = S.snappy(), fadeOutSpec = S.snappy())) {
                val online = ov.devices.any { it.id == t.deviceId && it.online }
                TransferRow(i + 1, t, online, onCancel = { model.cancelTransfer(t.id) })
            }
        }
        item(key = "tail") {
            if (ov.transfers.isEmpty()) {
                Text(stringResource(R.string.no_transfers), style = text(13.sp, color = C.Mute), modifier = Modifier.padding(top = 18.dp, bottom = 28.dp))
            } else if (ov.transfers.any { !it.running }) {
                Box(Modifier.padding(top = 14.dp, bottom = 28.dp)) { TextAction(stringResource(R.string.clear_finished), Icons.Trash, model::clearTransfers) }
            }
        }
    }
}

@Composable
private fun TransferRow(n: Int, t: Transfer, online: Boolean, onCancel: () -> Unit) {
    val (main, sub) = transferStatus(t, online)
    val ctx = LocalContext.current
    val english = english()
    val compact = english && LocalConfiguration.current.screenWidthDp < 390
    val indexWidth = if (compact) 30.dp else 40.dp
    val openable = !t.outgoing && t.state == "done" && t.saved.isNotEmpty()
    var expanded by remember { mutableStateOf(false) }
    val tap: (() -> Unit)? = when {
        !openable -> null
        t.saved.size == 1 -> { { FilesProvider.open(ctx, t.saved[0], t.savedDirs.firstOrNull() ?: false) } }
        else -> { { expanded = !expanded } }
    }
    Column {
        Row(
            Modifier.fillMaxWidth().then(if (tap != null) Modifier.pressable(tap) else Modifier).padding(vertical = 13.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text("%02d".format(LocalConfiguration.current.locales[0], n), style = T.mono, modifier = Modifier.width(indexWidth).padding(top = 3.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val kind = when {
                        t.kind == "screenshot" -> stringResource(R.string.screenshot)
                        t.kind == "agent" -> "AI"
                        t.text != null -> stringResource(R.string.share)
                        else -> stringResource(if (t.outgoing) R.string.send else R.string.receive)
                    }
                    Text(kind, style = T.monoSmall.copy(color = C.Red), modifier = Modifier.padding(end = 8.dp))
                    Text(t.title, style = T.row, maxLines = if (english && t.count > 1) 2 else 1, overflow = if (t.count == 1 && t.text == null) TextOverflow.MiddleEllipsis else TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(4.dp))
                val size = when {
                    t.text != null -> pluralStringResource(R.plurals.characters, t.text.length, t.text.length)
                    t.count > 1 -> pluralStringResource(R.plurals.file_count, t.count, t.count) + " · " + fmtSize(t.total)
                    else -> fmtSize(t.total)
                }
                val details = stringResource(if (t.outgoing) R.string.to_device else R.string.from_device, t.device, size)
                Text(details, style = text(12.sp, 700), maxLines = if (english) 2 else 1, overflow = TextOverflow.Ellipsis)
            }
            Column(Modifier.padding(start = if (english) 8.dp else 12.dp).width(if (compact) 84.dp else 96.dp), horizontalAlignment = Alignment.End) {
                Text(main, style = text(if (main.length > 9) 11.sp else 16.sp, 900, color = if (t.state == "failed") C.Red else if (t.state == "cancelled") C.Mute else C.Ink))
                if (sub.isNotEmpty() && !(english && t.state == "failed")) Text(sub, style = T.monoSmall.copy(color = C.Mute), maxLines = if (english) 3 else 2, overflow = TextOverflow.Ellipsis)
                if (t.running) {
                    Spacer(Modifier.height(4.dp))
                    Text(if (t.state == "asking") stringResource(R.string.reject) else stringResource(R.string.cancel), style = text(13.sp, 700), modifier = Modifier.pressable(onCancel).padding(vertical = 4.dp))
                }
            }
        }
        if (english && t.state == "failed" && sub.isNotEmpty()) {
            Text(sub, style = T.bodyMute, modifier = Modifier.padding(start = indexWidth, bottom = 12.dp))
        }
        if (t.running) {
            val p by animateFloatAsState(t.progress, S.gentle(), label = "progress")
            Box(Modifier.fillMaxWidth(p.coerceIn(0.001f, 1f)).height(4.dp).background(C.Red))
        }
        if (expanded) {
            t.saved.forEachIndexed { i, path ->
                val dir = t.savedDirs.getOrNull(i) ?: false
                Row(
                    Modifier.fillMaxWidth().pressable({ FilesProvider.open(ctx, path, dir) }).padding(start = indexWidth, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(if (dir) R.string.folder else R.string.file_label), style = T.monoSmall.copy(color = C.Mute), modifier = Modifier.width(52.dp))
                    Text(path.substringAfterLast('/'), style = text(14.sp, 700), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.open), style = text(13.sp, 700, color = C.Red))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Rule()
    }
}

@Composable
private fun LanguagePicker(model: AppModel, ov: Overview) {
    Segmented(
        listOf(
            stringResource(R.string.system_default) to "auto",
            stringResource(R.string.chinese) to "zh",
            stringResource(R.string.english) to "en",
        ),
        ov.settings.language,
    ) { model.setLanguage(it) }
}

@Composable
private fun SettingsPage(model: AppModel, ov: Overview, onWipe: () -> Unit) {
    val boot by model.bootOn.collectAsState()
    val pid by model.daemonPid.collectAsState()
    val s = ov.settings
    val dayOptions = listOf(1, 7, 30).map { pluralStringResource(R.plurals.days, it, it) to it }
    var clearConfirm by remember { mutableStateOf(false) }
    LaunchedEffect(clearConfirm) {
        if (clearConfirm) {
            delay(3000)
            clearConfirm = false
        }
    }
    var clearAllConfirm by remember { mutableStateOf(false) }
    LaunchedEffect(clearAllConfirm) {
        if (clearAllConfirm) {
            delay(3000)
            clearAllConfirm = false
        }
    }
    var leaveConfirm by remember { mutableStateOf(false) }
    LaunchedEffect(leaveConfirm) {
        if (leaveConfirm) {
            delay(3000)
            leaveConfirm = false
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Pad)) {
        val relay = ov.relay
        val configured = relay?.configured == true
        Section(stringResource(R.string.connection), if (!configured) "LAN ONLY" else if (relay.connected) "ONLINE" else "OFFLINE")
        SettingRow(
            stringResource(R.string.relay_server),
            if (configured) stringResource(R.string.relay_info)
            else stringResource(R.string.no_relay),
            below = {
                if (configured) {
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(relay.addr, style = T.mono.copy(color = C.Red), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(if (relay.connected) stringResource(R.string.connected) else stringResource(if (relay.enabled) R.string.connecting else R.string.disabled_here), style = text(12.sp, 700))
                    }
                }
            },
        ) {}
        if (configured) {
            SettingRow(stringResource(R.string.use_relay), stringResource(R.string.use_relay_info)) { Toggle(s.relayEnabled, model::setRelayEnabled) }
        }
        SettingRow(stringResource(R.string.direct_lan), stringResource(R.string.lan_info)) {
            Toggle(s.lanEnabled, { model.saveSettings(s.copy(lanEnabled = it)) })
        }
        SettingRow(stringResource(R.string.mailbox), stringResource(R.string.mailbox_info)) {
            Toggle(s.mailbox, { model.saveSettings(s.copy(mailbox = it)) })
        }

        Section(stringResource(R.string.sync), if (ov.paused) "PAUSED" else "ACTIVE")
        SettingRow(stringResource(R.string.pause_sync), stringResource(R.string.pause_info)) { Toggle(ov.paused, model::setPaused) }
        SettingRow(stringResource(R.string.excluded_apps), stringResource(R.string.excluded_info)) {}
        Text(s.excludedApps.joinToString("\n"), style = text(12.sp, 400, F.Mono, line = 19.sp, color = Color(0xFF555555)), modifier = Modifier.padding(bottom = 16.dp))
        Rule()

        Section(stringResource(R.string.file_transfers), pluralStringResource(R.plurals.transfer_count, ov.transfers.size, ov.transfers.size))
        SettingRow(stringResource(R.string.save_location), stringResource(R.string.save_location_info), below = {
            Text(ov.receiveDir.ifEmpty { "—" }, style = T.mono.copy(color = C.Red), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }) {}
        val mb = s.relayConfirmMb.takeIf { it > 0 } ?: 50
        SettingRow(stringResource(R.string.confirm_relay), stringResource(R.string.confirm_relay_info, mb)) {
            Toggle(s.relayConfirmMb > 0, { model.saveSettings(s.copy(relayConfirmMb = if (it) mb else 0)) })
        }
        LimitRow(stringResource(R.string.lan_limit), stringResource(R.string.lan_limit_info), s.receiveMaxLanMb, 1024) {
            model.saveSettings(s.copy(receiveMaxLanMb = it))
        }
        LimitRow(stringResource(R.string.relay_limit), stringResource(R.string.relay_limit_info), s.receiveMaxRelayMb, 300) {
            model.saveSettings(s.copy(receiveMaxRelayMb = it))
        }

        NotifySection()

        Section(stringResource(R.string.ai_files), if (s.agentFiles) "ON" else "OFF")
        SettingRow(stringResource(R.string.accept_ai), stringResource(R.string.accept_ai_info, Notifier.shortDir(ov.receiveDir))) {
            Toggle(s.agentFiles, { model.saveSettings(s.copy(agentFiles = it)) })
        }

        Section(stringResource(R.string.pc_screenshots), if (s.screenshots) "ON" else "OFF")
        SettingRow(
            stringResource(R.string.receive_screenshots),
            stringResource(R.string.screenshots_info, Notifier.shortDir(ov.receiveDir)),
        ) {
            Toggle(s.screenshots, { model.saveSettings(s.copy(screenshots = it)) })
        }
        SettingRow(stringResource(R.string.auto_cleanup), stringResource(R.string.cleanup_info)) {}
        SettingRow(stringResource(R.string.retention), stringResource(R.string.screenshot_age), below = {
            Box(Modifier.padding(top = 12.dp)) {
                Segmented(listOf(stringResource(R.string.unlimited) to 0) + dayOptions, s.screenshotKeepDays) { model.saveSettings(s.copy(screenshotKeepDays = it)) }
            }
        }) {}
        SettingRow(stringResource(R.string.max_count), stringResource(R.string.max_count_info), below = {
            Box(Modifier.padding(top = 12.dp)) {
                Segmented(listOf(stringResource(R.string.unlimited) to 0, "50" to 50, "200" to 200, "1000" to 1000), s.screenshotMaxCount) { model.saveSettings(s.copy(screenshotMaxCount = it)) }
            }
        }) {}
        SettingRow(stringResource(R.string.max_space), stringResource(R.string.max_space_info), below = {
            Box(Modifier.padding(top = 12.dp)) {
                Segmented(listOf(stringResource(R.string.unlimited) to 0, "200 MB" to 200, "1 GB" to 1024, "5 GB" to 5120), s.screenshotMaxMb) { model.saveSettings(s.copy(screenshotMaxMb = it)) }
            }
        }) {}

        Section(stringResource(R.string.language), if (english()) "EN" else "ZH")
        Spacer(Modifier.height(14.dp))
        LanguagePicker(model, ov)
        Spacer(Modifier.height(14.dp))
        Rule()
        Section(stringResource(R.string.daemon), if (pid != null) "PID $pid" else "—")
        SettingRow(stringResource(R.string.boot), stringResource(R.string.boot_info)) {
            Toggle(boot == true, model::setBoot, enabled = boot != null)
        }
        SettingRow(stringResource(R.string.restart_daemon), stringResource(R.string.restart_info)) {
            GhostButton(stringResource(R.string.restart), model::restartDaemon, icon = Icons.Power)
        }

        Section(stringResource(R.string.history), pluralStringResource(R.plurals.item_count, ov.history.size, ov.history.size))
        SettingRow(stringResource(R.string.retention), stringResource(R.string.retention_info), below = {
            Box(Modifier.padding(top = 12.dp)) {
                Segmented(dayOptions, s.historyDays) { model.saveSettings(s.copy(historyDays = it)) }
            }
        }) {}
        SettingRow(stringResource(R.string.clear_everywhere), stringResource(R.string.clear_everywhere_info)) {
            GhostButton(stringResource(if (clearAllConfirm) R.string.confirm_clear else R.string.clear_all), {
                if (clearAllConfirm) {
                    model.clearHistoryEverywhere()
                    clearAllConfirm = false
                } else {
                    clearAllConfirm = true
                }
            }, if (clearAllConfirm) C.Red else C.Ink)
        }
        SettingRow(stringResource(R.string.clear_here), stringResource(R.string.clear_here_info)) {
            GhostButton(stringResource(if (clearConfirm) R.string.confirm_clear else R.string.clear_history), {
                if (clearConfirm) {
                    model.clearHistory()
                    clearConfirm = false
                } else {
                    clearConfirm = true
                }
            }, if (clearConfirm) C.Red else C.Ink)
        }

        Section(stringResource(R.string.device_group), pluralStringResource(R.plurals.device_count, ov.devices.size, ov.devices.size))
        SettingRow(stringResource(R.string.leave_group), stringResource(R.string.leave_info)) {
            GhostButton(stringResource(if (leaveConfirm) R.string.confirm_leave else R.string.leave), {
                if (leaveConfirm) {
                    model.leaveGroup()
                    leaveConfirm = false
                } else {
                    leaveConfirm = true
                }
            }, if (leaveConfirm) C.Red else C.Ink)
        }

        Section(stringResource(R.string.uninstall), "UNINSTALL")
        SettingRow(
            stringResource(R.string.wipe),
            stringResource(R.string.uninstall_info),
        ) {
            GhostButton(stringResource(R.string.clear), onWipe, C.Red, icon = Icons.Trash)
        }
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun NotifySection() {
    val ctx = LocalContext.current
    var progress by remember { mutableStateOf(NotifyPrefs.progress(ctx)) }
    var live by remember { mutableStateOf(NotifyPrefs.live(ctx)) }
    var screenshots by remember { mutableStateOf(NotifyPrefs.screenshots(ctx)) }
    var allowed by remember { mutableStateOf(Notifier.canPromote(ctx)) }
    LifecycleResumeEffect(Unit) {
        allowed = Notifier.canPromote(ctx)
        onPauseOrDispose {}
    }
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA
    val openSystem = {
        runCatching {
            ctx.startActivity(
                Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    Section(stringResource(R.string.notifications), if (progress && live && allowed) "LIVE" else if (progress) "PROGRESS" else "BASIC")
    SettingRow(stringResource(R.string.transfer_progress), stringResource(R.string.progress_info)) {
        Toggle(progress, {
            progress = it
            NotifyPrefs.setProgress(ctx, it)
        })
    }
    SettingRow(
        stringResource(R.string.live_updates),
        when {
            !supported -> stringResource(R.string.live_requirements, Build.VERSION.RELEASE)
            !progress -> stringResource(R.string.live_needs_progress)
            else -> stringResource(R.string.live_info)
        },
        below = if (supported && progress && live && !allowed) ({
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.live_blocked), style = text(13.sp, 700, color = C.Red), modifier = Modifier.weight(1f).padding(end = 12.dp))
                GhostButton(stringResource(R.string.enable), { openSystem() }, C.Red)
            }
        }) else null,
    ) {
        Toggle(supported && progress && live, {
            live = it
            NotifyPrefs.setLive(ctx, it)
            if (it && !allowed) openSystem()
        }, enabled = supported && progress)
    }
    SettingRow(stringResource(R.string.screenshot_alerts), stringResource(R.string.alerts_info)) {
        Toggle(screenshots, {
            screenshots = it
            NotifyPrefs.setScreenshots(ctx, it)
        })
    }
}

@Composable
private fun Section(title: String, aside: String) {
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Text(title, style = T.label)
        Spacer(Modifier.weight(1f))
        Text(aside, style = T.mono)
    }
    Rule(2.dp)
}

@Composable
private fun SettingRow(title: String, desc: String? = null, below: (@Composable () -> Unit)? = null, control: @Composable () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = if (below == null) 16.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 16.dp)) {
                Text(title, style = text(17.sp, 900))
                if (desc != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(desc, style = T.bodyMute)
                }
            }
            control()
        }
        if (below != null) Box(Modifier.padding(bottom = 16.dp)) { below() }
        Rule()
    }
}

@Composable
private fun LimitRow(title: String, desc: String, mb: Int, fallback: Int, onChange: (Int) -> Unit) {
    SettingRow(title, desc, below = if (mb > 0) ({ MbField(mb, onChange) }) else null) {
        Toggle(mb > 0, { onChange(if (it) fallback else 0) })
    }
}

@Composable
private fun MbField(mb: Int, onChange: (Int) -> Unit) {
    var value by remember(mb) { mutableStateOf(mb.toString()) }
    val focus = LocalFocusManager.current
    val commit = {
        val n = value.toIntOrNull()?.coerceAtMost(100_000)
        if (n != null && n != mb) onChange(n) else value = mb.toString()
    }
    Column(Modifier.padding(top = 12.dp).width(140.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            BasicTextField(
                value,
                { value = it.filter(Char::isDigit).take(6) },
                singleLine = true,
                textStyle = text(17.sp, 600, F.Mono),
                cursorBrush = SolidColor(C.Red),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                modifier = Modifier.weight(1f).onFocusChanged { if (!it.isFocused) commit() },
            )
            Spacer(Modifier.width(8.dp))
            Text("MB", style = T.mono)
        }
        Spacer(Modifier.height(6.dp))
        Rule(2.dp)
    }
}

@Composable
private fun PairSheet(model: AppModel, req: PairRequest) {
    val y = remember { Animatable(600f) }
    val dim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(req) {
        launch { dim.animateTo(1f, S.gentle()) }
        y.animateTo(0f, S.bouncy())
    }
    fun close(accept: Boolean) {
        busy = true
        scope.launch {
            launch { dim.animateTo(0f, S.snappy()) }
            y.animateTo(700f, S.snappy())
            model.respondPairing(accept, req.name)
        }
    }
    BackHandler { if (!busy) close(false) }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = dim.value }.background(C.Ink.copy(alpha = 0.35f)))
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .graphicsLayer { translationY = y.value * density }
                .fillMaxWidth()
                .background(C.Paper)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(Pad)
        ) {
            Row(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.pair_request), style = T.label)
                Spacer(Modifier.weight(1f))
                Text(if (req.platform == "android") "ANDROID" else "WINDOWS", style = T.mono)
            }
            Spacer(Modifier.height(4.dp))
            Rule(2.dp)
            Spacer(Modifier.height(14.dp))
            Text(stringResource(R.string.join_request, req.name), style = text(if (LocalConfiguration.current.screenWidthDp < 390) 24.sp else 28.sp, 900, line = 34.sp))
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.verify_code), style = T.bodyMute)
            Spacer(Modifier.height(18.dp))
            Text("${req.sas.take(3)} ${req.sas.drop(3)}", style = text(64.sp, 600, F.Mono, (-0.02).em, color = C.Red))
            Spacer(Modifier.height(22.dp))
            PrimaryButton(stringResource(R.string.approve), { if (!busy) close(true) }, enabled = !busy, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            GhostButton(stringResource(R.string.reject), { if (!busy) close(false) }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun JoinWaiting(sas: String?) {
    Column(Modifier.fillMaxWidth()) {
        AnimatedContent(
            targetState = sas,
            transitionSpec = { (slideInVertically(S.bouncy()) { it / 3 } + fadeIn(S.gentle())) togetherWith fadeOut(S.snappy()) },
            label = "sas",
        ) { code ->
            Column(Modifier.fillMaxWidth()) {
                if (code == null) {
                    Text(stringResource(R.string.connecting_inviter), style = text(22.sp, 900))
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.connection_path), style = T.bodyMute)
                } else {
                    Text(stringResource(R.string.confirmation_code), style = T.label)
                    Spacer(Modifier.height(6.dp))
                    Text("${code.take(3)} ${code.drop(3)}", style = text(72.sp, 600, F.Mono, (-0.02).em, 80.sp, C.Red))
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.verify_invite), style = T.body)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        val w = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            while (true) {
                w.animateTo(1f, S.rule())
                w.animateTo(0f, S.rule())
            }
        }
        Box(Modifier.fillMaxWidth().height(4.dp).background(C.Faint)) {
            Box(Modifier.fillMaxWidth(w.value.coerceIn(0.02f, 1f)).height(4.dp).background(C.Red))
        }
    }
}

@Composable
private fun Onboarding(model: AppModel, ov: Overview, invite: String?, onInviteConsumed: () -> Unit, onScan: () -> Unit, onWipe: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sas by model.joinSas.collectAsState()
    val english = english()
    var join by rememberSaveable { mutableStateOf(true) }
    var name by rememberSaveable { mutableStateOf(ov.settings.deviceName) }
    var uri by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val shake = remember { Animatable(0f) }

    fun submit() {
        busy = true
        error = null
        scope.launch {
            error = if (join) model.joinGroup(uri.trim(), name.trim()) else model.createGroup(name.trim())
            busy = false
        }
    }

    LaunchedEffect(invite) {
        if (invite != null) {
            uri = invite
            join = true
            if (name.isNotBlank() && !busy) submit()
            onInviteConsumed()
        }
    }
    LaunchedEffect(error) {
        if (error != null) {
            shake.snapTo(18f)
            shake.animateTo(0f, S.wobbly())
        }
    }

    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Pad)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text(stringResource(R.string.welcome), style = T.label)
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.setup), style = T.mono)
        }
        Spacer(Modifier.height(14.dp))
        Text("CopyCat", style = text(68.sp, 900, F.Grotesk, (-0.05).em, 70.sp))
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(0.72f).height(8.dp).background(C.Red))
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.tagline), style = text(24.sp, 900, line = 31.sp))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            for ((label, code) in listOf(stringResource(R.string.chinese) to "zh", stringResource(R.string.english) to "en")) {
                val on = english == (code == "en")
                Column(Modifier.width(IntrinsicSize.Max).pressable({ if (!on) model.setLanguage(code) }).padding(vertical = 8.dp)) {
                    Text(label, style = text(14.sp, 700, color = if (on) C.Ink else C.Mute))
                    Spacer(Modifier.height(3.dp))
                    Box(Modifier.fillMaxWidth().height(2.dp).background(if (on) C.Red else Color.Transparent))
                }
            }
        }
        Spacer(Modifier.height(22.dp))

        Row(Modifier.fillMaxWidth()) {
            for ((label, j) in listOf(stringResource(R.string.join_group) to true, stringResource(R.string.create_group) to false)) {
                val on = join == j
                val bar by animateFloatAsState(if (on) 1f else 0f, S.bouncy(), label = "tab")
                val tab = if (english) Modifier.weight(if (j) 0.48f else 0.52f) else Modifier.padding(end = 22.dp)
                Column(tab.pressable({ if (!busy) join = j })) {
                    Text(label, style = text(if (english && LocalConfiguration.current.screenWidthDp < 390) 16.sp else 18.sp, 900, color = if (on) C.Ink else C.Mute))
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.width(90.dp * bar).height(4.dp).background(C.Red))
                }
            }
        }
        Rule(2.dp)
        Spacer(Modifier.height(22.dp))

        if (join && busy) {
            JoinWaiting(sas)
        } else {
            Column(Modifier.graphicsLayer { translationX = shake.value * density }) {
                Field(stringResource(R.string.device_name), name, { name = it }, stringResource(R.string.device_example))
                if (join) {
                    GhostButton(
                        stringResource(R.string.scan_pc), { if (name.isNotBlank()) onScan() else error = ctx.getString(R.string.name_required) },
                        icon = Icons.Scan, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.scan_help), style = T.bodyMute)
                    Spacer(Modifier.height(26.dp))
                    Field(stringResource(R.string.paste_code), uri, { uri = it }, "copycat://pair?…", mono = true, minLines = 3)
                    TextAction(stringResource(R.string.paste), Icons.Paste, {
                        val cm = ctx.getSystemService(ClipboardManager::class.java)
                        cm.primaryClip?.getItemAt(0)?.text?.toString()?.let { uri = it.trim() }
                    })
                } else {
                    Text(
                        stringResource(R.string.create_help),
                        style = T.body,
                    )
                }
            }

        }
        if (error != null) {
            Spacer(Modifier.height(12.dp))
            Text(error!!, style = text(14.sp, 700, color = C.Red, line = 20.sp))
        }
        Spacer(Modifier.height(22.dp))
        val ready = name.isNotBlank() && (!join || uri.isNotBlank())
        PrimaryButton(
            if (busy) (stringResource(if (join) R.string.pending_approval else R.string.creating)) else stringResource(if (join) R.string.join else R.string.create_group),
            ::submit,
            enabled = ready && !busy,
            icon = Icons.ArrowRight,
        )
        Spacer(Modifier.height(36.dp))
        Rule()
        Spacer(Modifier.height(6.dp))
        TextAction(stringResource(R.string.clear_before_uninstall), Icons.Trash, { if (!busy) onWipe() })
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
internal fun JoinWaitingPreview(sas: String?) {
    Box(Modifier.fillMaxSize().background(C.Paper).padding(Pad)) { JoinWaiting(sas) }
}
