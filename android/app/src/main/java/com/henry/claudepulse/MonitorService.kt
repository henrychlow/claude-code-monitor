package com.henry.claudepulse

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val notificationManager by lazy { getSystemService(NotificationManager::class.java) }
    private var repo: Repository? = null
    private var repoConfig: Pair<String, String>? = null
    private var snapshotJob: Job? = null
    private var connectionJob: Job? = null
    private val posted = mutableMapOf<Int, String>()

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    private fun createChannels() {
        val pending = NotificationChannel(
            CHANNEL_PENDING,
            getString(R.string.notification_channel_pending),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply { description = getString(R.string.notification_channel_pending_desc) }
        val ongoing = NotificationChannel(
            CHANNEL_ONGOING,
            getString(R.string.notification_channel_ongoing),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_ongoing_desc)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(pending)
        notificationManager.createNotificationChannel(ongoing)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val store = SettingsStore(this)
        startForeground(ONGOING_ID, ongoingNotification(getString(R.string.notification_connecting_text)))
        val config = store.serverUrl to store.token
        if (config.second.isBlank()) {
            stopRepo()
            _running.value = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        _running.value = true
        if (repo == null || repoConfig != config) {
            stopRepo()
            repoConfig = config
            val r = Repository(Api({ store.serverUrl }, { store.token }))
            repo = r
            r.start(scope)
            // Collect on Main so the posted-notification map is owned by one thread.
            snapshotJob = scope.launch(Dispatchers.Main.immediate) {
                r.snapshot.collectLatest { snap -> if (snap != null) updateNotifications(snap) }
            }
            connectionJob = scope.launch(Dispatchers.Main.immediate) {
                r.connection.collect { connection -> updateOngoing(connection) }
            }
        }
        return START_STICKY
    }

    private fun stopRepo() {
        snapshotJob?.cancel()
        connectionJob?.cancel()
        snapshotJob = null
        connectionJob = null
        repo?.stop()
        repo = null
        repoConfig = null
        cancelPostedNotifications()
    }

    private fun cancelPostedNotifications() {
        if (posted.isEmpty()) return
        for (id in posted.keys) notificationManager.cancel(id)
        posted.clear()
    }

    private fun pendingNotificationId(sessionId: String): Int =
        (sessionId.hashCode() and 0x3fffffff) + 2

    private fun mainPendingIntent(requestCode: Int): PendingIntent {
        val open = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            requestCode,
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun ongoingNotification(text: String): android.app.Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(this, R.color.signal_blue))
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(mainPendingIntent(0))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
        return builder.build()
    }

    private fun updateOngoing(connection: String) {
        val text = when {
            connection == "live" -> getString(R.string.notification_monitoring_text)
            connection == "reconnecting" -> getString(R.string.notification_reconnecting_text)
            connection.startsWith("offline") -> getString(R.string.notification_offline_text)
            connection == "no token" -> getString(R.string.notification_paused_text)
            else -> getString(R.string.notification_connecting_text)
        }
        notificationManager.notify(ONGOING_ID, ongoingNotification(text))
    }

    private fun updateNotifications(snap: Snapshot) {
        val want = mutableMapOf<Int, String>()
        for (s in snap.sessions) {
            val pend = visiblePending(s.pending)
            val p = pend.firstOrNull() ?: continue
            val nid = pendingNotificationId(s.id)
            val signature = "${p.id}:${pend.size}"
            want[nid] = signature
            if (posted[nid] == signature) continue
            val base = if (p.kind == "permission") {
                getString(R.string.notification_needs_approval, p.toolName ?: "tool")
            } else {
                getString(R.string.notification_question_waiting)
            }
            val text = if (pend.size > 1) {
                base + resources.getQuantityString(R.plurals.notification_more, pend.size - 1, pend.size - 1)
            } else {
                base
            }
            val title = s.title.ifBlank {
                s.project.ifBlank { getString(R.string.notification_session_fallback) }
            }
            if (posted.containsKey(nid)) notificationManager.cancel(nid)
            val open = Intent(this, MainActivity::class.java).putExtra("sessionId", s.id).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPi = PendingIntent.getActivity(
                this,
                nid,
                open,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notif = NotificationCompat.Builder(this, CHANNEL_PENDING)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(ContextCompat.getColor(this, R.color.signal_blue))
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(openPi)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .build()
            notificationManager.notify(nid, notif)
        }
        val stale = posted.keys.filter { it !in want.keys }
        for (old in stale) notificationManager.cancel(old)
        posted.clear()
        posted.putAll(want)
    }

    override fun onDestroy() {
        _running.value = false
        stopRepo()
        scope.cancel()
        notificationManager.cancel(ONGOING_ID)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val ONGOING_ID = 1
        private const val CHANNEL_PENDING = "pending"
        private const val CHANNEL_ONGOING = "ongoing"
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()
    }
}
