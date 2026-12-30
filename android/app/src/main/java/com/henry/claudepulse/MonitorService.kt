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
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val notificationManager by lazy { getSystemService(NotificationManager::class.java) }
    private var repo: Repository? = null
    private var repoConfig: Pair<String, String>? = null
    private var snapshotJob: Job? = null
    private var connectionJob: Job? = null

    // Keyed by notification id so stale/removed entries can be dropped cleanly.
    private val postedContent = mutableMapOf<Int, String>()
    private val seenPendingIds = mutableMapOf<Int, MutableSet<String>>()
    private val idBySession = mutableMapOf<String, Int>()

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
        val config = store.serverUrl to store.token
        if (config.second.isBlank()) {
            _running.value = false
            stopRepo(clearNotifications = true)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(
            ONGOING_ID,
            ongoingNotification(ongoingText(repo?.connection?.value ?: "connecting")),
        )
        _running.value = true
        if (repo == null || repoConfig != config) {
            // Keep already-posted pending notifications and their alerted ids across config changes
            // so reconnecting with a new token doesn't re-alert the same waiting request.
            stopRepo(clearNotifications = false)
            repoConfig = config
            val r = Repository(Api({ config.first }, { config.second }))
            repo = r
            r.start(scope)
            snapshotJob = scope.launch {
                r.snapshot.collectLatest { snap -> if (snap != null) updateNotifications(snap) }
            }
            connectionJob = scope.launch {
                r.connection.collect { connection -> updateOngoing(connection) }
            }
        }
        return START_STICKY
    }

    private fun stopRepo(clearNotifications: Boolean) {
        snapshotJob?.cancel()
        connectionJob?.cancel()
        snapshotJob = null
        connectionJob = null
        repo?.stop()
        repo = null
        repoConfig = null
        if (clearNotifications) cancelPostedNotifications()
    }

    private fun cancelPostedNotifications() {
        for (id in postedContent.keys) notificationManager.cancel(id)
        postedContent.clear()
        seenPendingIds.clear()
    }

    private fun clearAllNotificationState() {
        cancelPostedNotifications()
        idBySession.clear()
    }

    private fun notificationId(sessionId: String): Int {
        idBySession[sessionId]?.let { return it }
        val used = idBySession.values.toSet()
        var candidate = (sessionId.hashCode() and 0x3fffffff) + 2
        while (candidate in used || candidate == ONGOING_ID) {
            candidate = if (candidate >= 0x3fffffff) 2 else candidate + 1
        }
        idBySession[sessionId] = candidate
        return candidate
    }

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

    private fun ongoingNotification(text: String): android.app.Notification =
        NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(this, R.color.signal_blue))
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(mainPendingIntent(0))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()

    private fun ongoingText(connection: String): String = when {
        connection == "live" -> getString(R.string.notification_monitoring_text)
        connection == "reconnecting" -> getString(R.string.notification_reconnecting_text)
        connection.startsWith("offline") -> getString(R.string.notification_offline_text)
        connection == "no token" -> getString(R.string.notification_paused_text)
        else -> getString(R.string.notification_connecting_text)
    }

    private fun updateOngoing(connection: String) {
        notificationManager.notify(ONGOING_ID, ongoingNotification(ongoingText(connection)))
    }

    private fun updateNotifications(snap: Snapshot) {
        val wantIds = mutableSetOf<Int>()
        for (s in snap.sessions) {
            val pend = visiblePending(s.pending)
            val p = pend.firstOrNull() ?: continue
            val nid = notificationId(s.id)
            wantIds.add(nid)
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
            val content = "$title\u0000$text"
            val ids = pend.map { it.id }
            val seen = seenPendingIds.getOrPut(nid) { mutableSetOf() }
            val needsAlert = ids.any { it !in seen }
            if (postedContent[nid] == content && !needsAlert) continue
            if (needsAlert && postedContent.containsKey(nid)) notificationManager.cancel(nid)
            seen.addAll(ids)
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
            postedContent[nid] = content
        }
        val stale = postedContent.keys.filter { it !in wantIds }
        for (old in stale) {
            notificationManager.cancel(old)
            postedContent.remove(old)
            seenPendingIds.remove(old)
        }
    }

    override fun onTimeout(startId: Int) {
        handleTimeout()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        handleTimeout()
    }

    private fun handleTimeout() {
        _running.value = false
        stopRepo(clearNotifications = true)
        clearAllNotificationState()
        notificationManager.cancel(ONGOING_ID)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        _running.value = false
        stopRepo(clearNotifications = true)
        clearAllNotificationState()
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
