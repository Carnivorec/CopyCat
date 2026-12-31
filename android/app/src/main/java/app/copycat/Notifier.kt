package app.copycat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.MediaScannerConnection
import android.os.Build
import app.copycat.ui.fmtSize
import org.json.JSONObject

object Notifier {
    private const val CHANNEL = "transfer_alerts"
    private const val OLD_CHANNEL = "transfers"
    private const val PROGRESS_CHANNEL = "transfer_progress"
    private const val RED = 0xFFE1251B.toInt()
    const val EXTRA_PAGE = "page"

    fun transfer(ctx: Context, json: String) {
        build(ctx, json)?.let { (id, n) -> runCatching { ctx.getSystemService(NotificationManager::class.java).notify(id, n) } }
    }

    fun build(ctx: Context, json: String): Pair<Int, Notification>? {
        val t = runCatching { Parse.transfer(JSONObject(json)) }.getOrNull() ?: return null
        if (t.kind == "screenshot" && !t.outgoing && t.state == "done" && !NotifyPrefs.screenshots(ctx)) {
            MediaScannerConnection.scanFile(ctx.applicationContext, t.saved.toTypedArray(), null, null)
            return null
        }
        val what = if (t.count == 1) t.title else Language.resources.getQuantityString(R.plurals.file_count, t.count, t.count)
        val (title, body) = when {
            t.kind == "screenshot" && !t.outgoing && t.state == "done" -> Language.resources.getString(R.string.received_screenshot) to Language.resources.getString(R.string.saved_from, t.device, shortDir(t.dir))
            t.kind == "agent" && !t.outgoing && t.state == "done" -> Language.resources.getString(R.string.ai_sent, what) to Language.resources.getString(R.string.saved_from, t.device, shortDir(t.dir))
            !t.outgoing && t.state == "done" -> Language.resources.getString(R.string.received_item, what) to Language.resources.getString(R.string.saved_from, t.device, shortDir(t.dir))
            t.outgoing && t.state == "done" -> Language.resources.getString(if (t.text != null) R.string.shared_with else R.string.sent_to, t.device) to t.title
            t.state == "failed" -> Language.resources.getString(if (t.outgoing) R.string.send_to_failed else R.string.receive_failed, t.device) to (t.error ?: Language.resources.getString(R.string.interrupted))
            else -> return null
        }
        if (!t.outgoing && t.state == "done" && t.saved.isNotEmpty()) {
            MediaScannerConnection.scanFile(ctx.applicationContext, t.saved.toTypedArray(), null, null)
            val open = t.saved.singleOrNull()?.let { FilesProvider.viewIntent(it, t.savedDirs.firstOrNull() ?: false) }
            return t.id.hashCode() to notification(ctx, t.id, title, body, open)
        }
        return t.id.hashCode() to notification(ctx, t.id, title, body, null)
    }

    fun progress(ctx: Context, t: Transfer): Notification? {
        if (!NotifyPrefs.progress(ctx)) return null
        val what = if (t.count == 1) t.title else Language.resources.getQuantityString(R.plurals.file_count, t.count, t.count)
        val title = when {
            t.outgoing -> Language.resources.getString(R.string.sending_to, t.device)
            t.kind == "agent" -> Language.resources.getString(R.string.ai_sending, what)
            else -> Language.resources.getString(R.string.receiving, what)
        }
        val pct = (t.progress * 100).toInt().coerceIn(0, 100)
        val indeterminate = t.state != "active" || t.total <= 0
        val status = when (t.state) {
            "preparing" -> Language.resources.getString(R.string.preparing)
            "waiting" -> if (t.outgoing) Language.resources.getString(R.string.waiting_peer) else Language.resources.getString(R.string.paused)
            else -> listOfNotNull("$pct%", "${fmtSize(t.done)} / ${fmtSize(t.total)}", t.rate.takeIf { it > 0 }?.let { "${fmtSize(it)}/s" }).joinToString(" · ")
        }
        val body = if (t.outgoing) "$what · $status" else Language.resources.getString(R.string.from_status, t.device, status)
        channel(ctx)
        val b = Notification.Builder(ctx, PROGRESS_CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(RED)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openTransfers(ctx, t.id))
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(ctx, PROGRESS_CHANNEL, Language.resources.getString(R.string.transferring)))
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            b.setStyle(
                Notification.ProgressStyle()
                    .setStyledByProgress(true)
                    .setProgressSegments(listOf(Notification.ProgressStyle.Segment(100).setColor(RED)))
                    .setProgress(pct)
                    .setProgressIndeterminate(indeterminate),
            )
            if (NotifyPrefs.live(ctx)) {
                b.extras.putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, true)
                b.setShortCriticalText(if (indeterminate) (if (t.outgoing) Language.resources.getString(R.string.send) else Language.resources.getString(R.string.receive)) else "$pct%")
            }
        } else {
            b.setProgress(100, pct, indeterminate)
        }
        return b.build()
    }

    fun progressId(transferId: String): Int = "$transferId:progress".hashCode()

    fun progressChannel(ctx: Context): String {
        channel(ctx)
        return PROGRESS_CHANNEL
    }

    fun canPromote(ctx: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
            runCatching { ctx.getSystemService(NotificationManager::class.java).canPostPromotedNotifications() }.getOrDefault(false)

    fun shortDir(dir: String?): String = dir?.removePrefix("/storage/emulated/0/")?.removePrefix("/sdcard/") ?: Language.resources.getString(R.string.downloads)

    fun channel(ctx: Context): String {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel(OLD_CHANNEL)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, Language.resources.getString(R.string.file_transfers), NotificationManager.IMPORTANCE_HIGH).apply { description = Language.resources.getString(R.string.alerts_desc) },
        )
        nm.createNotificationChannel(
            NotificationChannel(PROGRESS_CHANNEL, Language.resources.getString(R.string.transfer_progress), NotificationManager.IMPORTANCE_LOW).apply { description = Language.resources.getString(R.string.progress_desc) },
        )
        return CHANNEL
    }

    private fun notification(ctx: Context, id: String, title: String, body: String, target: Intent?): Notification {
        channel(ctx)
        val pi = target?.let { PendingIntent.getActivity(ctx, id.hashCode(), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
            ?: openTransfers(ctx, id)
        return Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(RED)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(ctx, CHANNEL, Language.resources.getString(R.string.transfer_update)))
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun openTransfers(ctx: Context, id: String): PendingIntent {
        val open = Intent(ctx, MainActivity::class.java).putExtra(EXTRA_PAGE, "transfer").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(ctx, id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun publicVersion(ctx: Context, channel: String, text: String): Notification =
        Notification.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(RED)
            .setContentTitle("CopyCat")
            .setContentText(text)
            .build()
}

object NotifyPrefs {
    private const val PROGRESS = "progress"
    private const val LIVE = "live"
    private const val SCREENSHOTS = "screenshots"

    private fun prefs(ctx: Context): SharedPreferences? = runCatching { ctx.getSharedPreferences("notify", Context.MODE_PRIVATE) }.getOrNull()
    private fun get(ctx: Context, key: String, def: Boolean) = runCatching { prefs(ctx)?.getBoolean(key, def) }.getOrNull() ?: def
    private fun set(ctx: Context, key: String, v: Boolean) {
        prefs(ctx)?.edit()?.putBoolean(key, v)?.apply()
    }

    fun progress(ctx: Context) = get(ctx, PROGRESS, true)
    fun setProgress(ctx: Context, v: Boolean) = set(ctx, PROGRESS, v)

    fun live(ctx: Context) = get(ctx, LIVE, false)
    fun setLive(ctx: Context, v: Boolean) = set(ctx, LIVE, v)

    fun screenshots(ctx: Context) = get(ctx, SCREENSHOTS, true)
    fun setScreenshots(ctx: Context, v: Boolean) = set(ctx, SCREENSHOTS, v)
}
