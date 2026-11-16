package app.copycat

import android.app.Notification
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import app.copycat.daemon.Protocol

class NotifyService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val built = intent?.getStringExtra(Protocol.EXTRA_JSON)?.let { Notifier.build(this, it) }
        val (id, n) = built ?: (PLACEHOLDER_ID to Notification.Builder(this, Notifier.channel(this)).setSmallIcon(R.drawable.ic_notify).build())
        val foreground = runCatching { startForeground(id, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE) }.isSuccess
        if (foreground) {
            stopForeground(if (built != null) STOP_FOREGROUND_DETACH else STOP_FOREGROUND_REMOVE)
        } else if (built != null) {
            runCatching { getSystemService(android.app.NotificationManager::class.java).notify(id, n) }
        }
        stopSelf(startId)
        return START_NOT_STICKY
    }

    private companion object {
        const val PLACEHOLDER_ID = 0x0C0C
    }
}
