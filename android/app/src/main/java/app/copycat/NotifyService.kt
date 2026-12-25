package app.copycat

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import app.copycat.daemon.Protocol
import org.json.JSONObject

class NotifyService : Service() {
    private val active = LinkedHashMap<Int, Notification>()
    private var fgId: Int? = null
    private var lastStartId = 0
    private val nm by lazy { getSystemService(NotificationManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        instance = this
    }

    override fun onDestroy() {
        instance = null
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        val json = intent?.getStringExtra(Protocol.EXTRA_JSON)
        if (intent?.getBooleanExtra(Protocol.EXTRA_PROGRESS, false) == true && json != null) update(json) else finished(json)
        if (fgId == null) {
            runCatching {
                val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE
                    else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                startForeground(PLACEHOLDER_ID, placeholder(), type)
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun update(json: String) {
        val t = runCatching { Parse.transfer(JSONObject(json)) }.getOrNull() ?: return
        val pid = Notifier.progressId(t.id)
        val n = if (t.state in RUNNING) Notifier.progress(this, t) else null
        when {
            n != null -> {
                active[pid] = n
                if (fgId == null || fgId == pid) foreground(pid, n) else post(pid, n)
            }
            pid in active -> end(pid)
            else -> nm.cancel(pid)
        }
    }

    private fun finished(json: String?) {
        json?.let(::transferIdOf)?.let { end(Notifier.progressId(it)) }
        json?.let { Notifier.build(this, it) }?.let { (id, n) -> post(id, n) }
    }

    private fun end(pid: Int) {
        active.remove(pid)
        if (fgId == pid) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            fgId = null
            active.entries.firstOrNull()?.let { (next, n) -> foreground(next, n) }
        }
        nm.cancel(pid)
    }

    private fun foreground(id: Int, n: Notification) {
        if (runCatching { startForeground(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) }.isSuccess) {
            fgId = id
        } else {
            active.forEach { (k, v) -> post(k, v) }
            active.clear()
            fgId = null
        }
    }

    private fun post(id: Int, n: Notification) {
        runCatching { nm.notify(id, n) }
    }

    private fun placeholder() = Notification.Builder(this, Notifier.progressChannel(this)).setSmallIcon(R.drawable.ic_notify).build()

    override fun onTimeout(startId: Int, fgsType: Int) {
        stopForeground(STOP_FOREGROUND_DETACH)
        active.clear()
        fgId = null
        stopSelf(lastStartId)
    }

    companion object {
        private const val PLACEHOLDER_ID = 0x0C0C
        private val RUNNING = setOf("preparing", "active")
        private val main = Handler(Looper.getMainLooper())

        @Volatile
        private var instance: NotifyService? = null

        private fun transferIdOf(json: String): String? = runCatching { JSONObject(json).getString("id") }.getOrNull()

        fun onProgress(ctx: Context, json: String): Boolean {
            if (instance == null) {
                dismiss(ctx, json)
                return false
            }
            main.post { instance?.idle { update(json) } ?: dismiss(ctx, json) }
            return true
        }

        private fun dismiss(ctx: Context, json: String) {
            val j = runCatching { JSONObject(json) }.getOrNull() ?: return
            if (j.optString("state") in RUNNING) return
            runCatching { ctx.getSystemService(NotificationManager::class.java).cancel(Notifier.progressId(j.getString("id"))) }
        }

        fun onFinished(ctx: Context, json: String) {
            if (instance == null) {
                dismiss(ctx, json)
                return Notifier.transfer(ctx, json)
            }
            main.post { instance?.idle { finished(json) } ?: Notifier.transfer(ctx, json) }
        }

        private fun NotifyService.idle(block: NotifyService.() -> Unit) {
            block()
            if (fgId == null) stopSelf(lastStartId)
        }
    }
}
