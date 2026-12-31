package app.copycat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

sealed interface Phase {
    data object Checking : Phase
    data object NoRoot : Phase
    data class Failed(val reason: String) : Phase
    data object Ready : Phase
    data object Wiping : Phase
    data object Wiped : Phase
    data class WipeFailed(val reason: String) : Phase
}

class AppModel(app: Application) : AndroidViewModel(app) {
    val phase = MutableStateFlow<Phase>(Phase.Checking)
    val overview = MutableStateFlow<Overview?>(null)
    val pair = MutableStateFlow<PairRequest?>(null)
    val joinSas = MutableStateFlow<String?>(null)
    val revoked = MutableStateFlow(false)
    val bootOn = MutableStateFlow<Boolean?>(null)
    val daemonPid = MutableStateFlow<String?>(null)
    val speeds = MutableStateFlow<Map<String, Speed>>(emptyMap())
    private val _toasts = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toasts = _toasts.asSharedFlow()

    private var refreshJob: Job? = null
    private var refreshPending = false

    init {
        connect()
        viewModelScope.launch { DaemonClient.events.collect(::onEvent) }
        viewModelScope.launch {
            DaemonClient.connected.collect { b ->
                if (phase.value != Phase.Ready) return@collect
                if (b == null) {
                    phase.value = Phase.Checking
                    val back = withTimeoutOrNull(8_000) { DaemonClient.connected.first { it != null } }
                    if (phase.value == Phase.Checking) {
                        if (back == null) connect() else onReady()
                    }
                } else {
                    refresh()
                }
            }
        }
    }

    fun toast(msg: String) {
        _toasts.tryEmit(msg)
    }

    fun connect() = viewModelScope.launch {
        phase.value = Phase.Checking
        phase.value = when (val r = DaemonClient.ensure(getApplication())) {
            DaemonClient.Ensure.Ok -> Phase.Ready.also { onReady() }
            DaemonClient.Ensure.NoRoot -> Phase.NoRoot
            is DaemonClient.Ensure.Failed -> Phase.Failed(r.reason)
        }
    }

    private fun onReady() {
        phase.value = Phase.Ready
        refresh()
        viewModelScope.launch {
            bootOn.value = DaemonClient.root("boot-status").out == "on"
            daemonPid.value = DaemonClient.root("status").out.removePrefix("running ").takeIf { it != "stopped" }
        }
    }

    fun refresh() {
        if (phase.value != Phase.Ready) return
        refreshPending = true
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            while (refreshPending) {
                delay(40)
                refreshPending = false
                val before = Language.locale
                runCatching { DaemonClient.overview() }
                    .onSuccess {
                        if (Language.locale != before) dropTranslatedSpeeds()
                        overview.value = it
                    }
            }
        }
    }

    private fun onEvent(e: JSONObject) {
        when (e.getString("event")) {
            "changed", "arrived" -> refresh()
            "pair-request" -> pair.value = Parse.pairRequest(e.getJSONObject("data"))
            "paired" -> {
                toast(Language.resources.getString(R.string.device_joined))
                refresh()
            }
            "revoked" -> revoked.value = true
            "join-sas" -> joinSas.value = e.getString("data")
            "speed" -> runCatching { Parse.speed(e.getJSONObject("data")) }.onSuccess { s -> speeds.value = speeds.value + (s.target to s) }
            "transfer" -> runCatching { Parse.transfer(e.getJSONObject("data")) }.onSuccess { t ->
                if (!t.running) refresh()
                overview.value = overview.value?.let { ov ->
                    val list = if (ov.transfers.any { it.id == t.id }) ov.transfers.map { if (it.id == t.id) t else it } else listOf(t) + ov.transfers
                    ov.copy(transfers = list)
                }
            }
        }
    }

    private suspend fun act(cmd: String, vararg args: Pair<String, Any?>, done: String? = null): Boolean = try {
        DaemonClient.request(cmd, *args)
        done?.let(::toast)
        refresh()
        true
    } catch (e: Exception) {
        toast(e.message ?: Language.resources.getString(R.string.action_failed))
        false
    }

    fun copy(id: String) = viewModelScope.launch { act("copyItem", "id" to id, done = Language.resources.getString(R.string.copied)) }
    fun forget(id: String) = viewModelScope.launch { act("forgetItem", "id" to id) }
    fun clearHistory() = viewModelScope.launch { act("clearHistory", done = Language.resources.getString(R.string.history_cleared)) }
    fun clearHistoryEverywhere() = viewModelScope.launch {
        try {
            val n = (DaemonClient.request("clearHistory", "everywhere" to true) as? Number)?.toInt() ?: 0
            toast(if (n > 0) Language.resources.getQuantityString(R.plurals.cleared_online, n, n) else Language.resources.getString(R.string.cleared_alone))
        } catch (e: Exception) {
            toast(e.message ?: Language.resources.getString(R.string.action_failed))
        }
        refresh()
    }
    fun removeDevice(id: String) = viewModelScope.launch { act("removeDevice", "id" to id, done = Language.resources.getString(R.string.removed)) }

    fun leaveGroup() = viewModelScope.launch {
        try {
            val r = DaemonClient.request("leaveGroup") as JSONObject
            val peers = r.optInt("peers")
            toast(
                when {
                    peers > 0 -> Language.resources.getQuantityString(R.plurals.left_online, peers, peers)
                    r.optBoolean("relay") -> Language.resources.getString(R.string.left_relay)
                    revoked.value -> Language.resources.getString(R.string.reset_done)
                    else -> Language.resources.getString(R.string.left_alone)
                },
            )
            revoked.value = false
        } catch (e: Exception) {
            toast(e.message ?: Language.resources.getString(R.string.leave_failed))
        }
        refresh()
    }
    fun setRelayEnabled(on: Boolean) = viewModelScope.launch { act("setRelayEnabled", "enabled" to on) }
    fun setPaused(on: Boolean) = viewModelScope.launch { act("setPaused", "paused" to on) }
    fun saveSettings(s: Settings) = viewModelScope.launch { act("saveSettings", "settings" to s.toJson()) }
    fun setLanguage(language: String) = viewModelScope.launch {
        try {
            val s = DaemonClient.overview().settings.copy(language = language)
            DaemonClient.request("saveSettings", "settings" to s.toJson())
            overview.value = DaemonClient.overview()
            dropTranslatedSpeeds()
        } catch (e: Exception) {
            toast(e.message ?: Language.resources.getString(R.string.action_failed))
        }
    }

    private fun dropTranslatedSpeeds() {
        speeds.value = speeds.value.filterValues { it.phase != "failed" && it.note == null }
    }
    fun cancelTransfer(id: String) = viewModelScope.launch { act("cancelTransfer", "id" to id) }
    fun clearTransfers() = viewModelScope.launch { act("clearTransfers") }
    fun speedTest(target: String) = viewModelScope.launch {
        try {
            DaemonClient.request("speedTest", "target" to target)
        } catch (e: Exception) {
            toast(e.message ?: Language.resources.getString(R.string.speed_failed))
        }
    }
    fun cancelSpeedTest() = viewModelScope.launch { runCatching { DaemonClient.request("cancelSpeedTest") } }

    suspend fun invite(): Invite? = try {
        Parse.invite(DaemonClient.request("createInvite") as JSONObject)
    } catch (e: Exception) {
        toast(e.message ?: Language.resources.getString(R.string.invite_failed))
        null
    }

    fun respondPairing(accept: Boolean, name: String) = viewModelScope.launch {
        if (act("respondPairing", "accept" to accept) && accept) toast(Language.resources.getString(R.string.joined, name))
        pair.value = null
    }

    suspend fun createGroup(name: String): String? =
        runCatching { DaemonClient.request("createGroup", "name" to name) }
            .also { refresh() }.exceptionOrNull()?.message

    suspend fun joinGroup(uri: String, name: String): String? {
        joinSas.value = null
        return runCatching { DaemonClient.request("joinGroup", "uri" to uri, "name" to name) }
            .also { refresh(); joinSas.value = null }.exceptionOrNull()?.message
    }

    fun setBoot(on: Boolean) = viewModelScope.launch {
        val r = DaemonClient.root(if (on) "boot-on" else "boot-off")
        if (r.code == 0) bootOn.value = on else toast(Language.message(r.out).ifEmpty { Language.resources.getString(R.string.settings_failed) })
    }

    fun wipe() = viewModelScope.launch {
        phase.value = Phase.Wiping
        refreshJob?.cancel()
        refreshPending = false
        overview.value = null
        pair.value = null
        joinSas.value = null
        revoked.value = false
        bootOn.value = null
        daemonPid.value = null
        val script = getApplication<Application>().assets.open("wipe.sh").bufferedReader().use { it.readText() }
        val r = Root.run(script, 40)
        val last = r.out.lines().lastOrNull { it.isNotBlank() }
        phase.value = if (r.code == 0 && last == "ok") Phase.Wiped.also { Language.sync("auto") } else Phase.WipeFailed(last?.let(Language::message) ?: Language.resources.getString(R.string.unknown_error))
    }

    fun restartDaemon() = viewModelScope.launch {
        DaemonClient.root("stop")
        delay(800)
        connect()
    }
}
