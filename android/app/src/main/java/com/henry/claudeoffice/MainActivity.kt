package com.henry.claudeoffice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.henry.claudeoffice.ui.ArchiveScreen
import com.henry.claudeoffice.ui.CubicleOfficeScreen
import com.henry.claudeoffice.ui.MapViewState
import com.henry.claudeoffice.ui.MinimalHomeScreen
import com.henry.claudeoffice.ui.MinimalSessionScreen
import com.henry.claudeoffice.ui.AppThemeWrapper
import com.henry.claudeoffice.ui.MetroOfficeScreen
import com.henry.claudeoffice.ui.OfficeScreen
import com.henry.claudeoffice.ui.SessionScreen
import com.henry.claudeoffice.ui.SettingsScreen
import com.henry.claudeoffice.ui.SpaceDark

class MainActivity : ComponentActivity() {
    private val deepSession = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false
        deepSession.value = intent?.getStringExtra("sessionId")
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        val store = SettingsStore(this)
        setContent {
            ClaudeOfficeApp(store, deepSession)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra("sessionId")?.let { deepSession.value = it }
    }
}

@Composable
fun ClaudeOfficeApp(store: SettingsStore, deepSession: MutableState<String?>) {
    val context = LocalContext.current
    val repo = remember { Repository(Api({ store.serverUrl }, { store.token })) }
    val snapshot by repo.snapshot.collectAsState()
    val connection by repo.connection.collectAsState()
    var screen by rememberSaveable { mutableStateOf("office") }
    val mapState = remember { MapViewState() }
    val metroState = remember { MapViewState() }
    var themeKey by rememberSaveable { mutableStateOf(store.themeKey) }
    var monitoring by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val tokenKey = store.token

    LaunchedEffect(tokenKey) {
        if (tokenKey.isNotBlank()) repo.start(scope) else {
            repo.stop()
            repo.reset()
        }
    }
    val deep = deepSession.value
    LaunchedEffect(deep) {
        if (deep != null) {
            screen = "session:$deep"
            deepSession.value = null
        }
    }

    AppThemeWrapper(AppTheme.fromKey(themeKey)) {
        val cs = MaterialTheme.colorScheme
        // theme-coloured status-bar strip so the phone's menu bar never overlaps the app UI
        Column(Modifier.fillMaxSize().background(cs.background).statusBarsPadding()) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
        when {
            screen == "office" -> when (AppTheme.fromKey(themeKey)) {
                AppTheme.MINIMAL -> MinimalHomeScreen(
                    snapshot = snapshot,
                    connection = connection,
                    onOpen = { screen = "session:$it" },
                    onArchive = { screen = "archive" },
                    onSettings = { screen = "settings" },
                )
            AppTheme.CUBICLES -> CubicleOfficeScreen(
                snapshot = snapshot,
                connection = connection,
                onOpen = { screen = "session:$it" },
                onArchive = { screen = "archive" },
                onSettings = { screen = "settings" },
            )
            AppTheme.SPACESHIP -> OfficeScreen(
                snapshot = snapshot,
                connection = connection,
                mapState = mapState,
                onOpen = { screen = "session:$it" },
                onArchive = { screen = "archive" },
                onSettings = { screen = "settings" },
            )
            AppTheme.METRO -> MetroOfficeScreen(
                snapshot = snapshot,
                connection = connection,
                mapState = metroState,
                onOpen = { screen = "session:$it" },
                onArchive = { screen = "archive" },
                onSettings = { screen = "settings" },
            )
        }
        screen == "archive" -> ArchiveScreen(repo = repo, onOpen = { screen = "session:$it" }, onBack = { screen = "office" })
        screen == "settings" -> SettingsScreen(
            store = store,
            monitoring = monitoring,
            theme = AppTheme.fromKey(themeKey),
            onTheme = { themeKey = it.key; store.themeKey = it.key },
            onStart = {
                monitoring = true
                ContextCompat.startForegroundService(context, Intent(context, MonitorService::class.java))
            },
            onStop = {
                monitoring = false
                context.stopService(Intent(context, MonitorService::class.java))
            },
            onBack = { screen = "office" },
        )
        screen.startsWith("session:") -> {
            val id = screen.removePrefix("session:")
            val live = snapshot?.sessions?.firstOrNull { it.id == id }
            if (AppTheme.fromKey(themeKey) == AppTheme.MINIMAL) {
                MinimalSessionScreen(sessionId = id, live = live, repo = repo, onBack = { screen = "office" })
            } else {
                SessionScreen(sessionId = id, live = live, repo = repo, onBack = { screen = "office" })
            }
        }
        else -> {
            screen = "office"
        }
        }
        }
        }
    }
}
