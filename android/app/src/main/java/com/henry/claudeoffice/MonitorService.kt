package com.henry.claudeoffice

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var repo: Repository? = null
    private var posted = setOf<Int>()

    override fun onCreate() {
        super.onCreate()
        val mgr = getSystemService(NotificationManager::class.java)
        mgr.createNotificationChannel(NotificationChannel("pending", "Needs attention", NotificationManager.IMPORTANCE_HIGH))
        mgr.createNotificationChannel(NotificationChannel("ongoing", "Monitoring", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val ongoing = NotificationCompat.Builder(this, "ongoing")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle("Claude Office")
            .setContentText("Monitoring sessions")
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        startForeground(1, ongoing)

        val store = SettingsStore(this)
        if (store.token.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (repo == null) {
            val r = Repository(Api({ store.serverUrl }, { store.token }))
            repo = r
            r.start(scope)
            scope.launch {
                r.snapshot.collectLatest { snap -> if (snap != null) updateNotifications(snap) }
            }
        }
        return START_STICKY
    }

    private fun updateNotifications(snap: Snapshot) {
        val mgr = getSystemService(NotificationManager::class.java)
        val want = mutableSetOf<Int>()
        for (s in snap.sessions) {
            val pend = visiblePending(s.pending)
            val p = pend.firstOrNull() ?: continue
            val nid = s.id.hashCode()
            want.add(nid)
            val base = if (p.kind == "permission") "Needs approval: ${p.toolName ?: "tool"}" else "Question waiting"
            val text = base + if (pend.size > 1) " (+${pend.size - 1} more)" else ""
            val open = Intent(this, MainActivity::class.java).putExtra("sessionId", s.id).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPi = PendingIntent.getActivity(this, nid, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notif = NotificationCompat.Builder(this, "pending")
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(s.title.ifBlank { s.project.ifBlank { "Claude session" } })
                .setContentText(text)
                .setContentIntent(openPi)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .build()
            mgr.notify(nid, notif)
        }
        for (old in posted - want) mgr.cancel(old)
        posted = want
    }

    override fun onDestroy() {
        repo?.stop()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
