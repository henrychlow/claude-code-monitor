package com.henry.claudepulse

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.henry.claudepulse.ui.ArchiveScreen
import com.henry.claudepulse.ui.AuroraBackground
import com.henry.claudepulse.ui.MinimalHomeScreen
import com.henry.claudepulse.ui.MinimalSessionScreen
import com.henry.claudepulse.ui.MinimalTheme
import com.henry.claudepulse.ui.rememberReducedMotion
import com.henry.claudepulse.ui.SettingsScreen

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
        setContent { ClaudePulseApp(store, deepSession) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra("sessionId")?.let { deepSession.value = it }
    }
}

@Composable
fun ClaudePulseApp(store: SettingsStore, deepSession: MutableState<String?>) {
    val context = LocalContext.current
    val repo = remember { Repository(Api({ store.serverUrl }, { store.token })) }
    val snapshot by repo.snapshot.collectAsState()
    val connection by repo.connection.collectAsState()
    var screen by rememberSaveable { mutableStateOf("office") }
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

    BackHandler(enabled = screen != "office") { screen = "office" }

    MinimalTheme {
        val reducedMotion = rememberReducedMotion()
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            AuroraBackground(Modifier.matchParentSize())
            // status-bar strip so the phone's menu bar never overlaps the app UI
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    AnimatedContent(
                        targetState = screen,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(tween(150)) togetherWith fadeOut(tween(120))
                            } else {
                                val enter: EnterTransition = when {
                                    // wipe the session screen up over home, from the bottom edge to the top
                                    targetState.startsWith("session:") ->
                                        expandVertically(
                                            animationSpec = tween(420, easing = FastOutSlowInEasing),
                                            expandFrom = Alignment.Bottom,
                                        ) + fadeIn(tween(200, delayMillis = 160))
                                    targetState == "settings" ->
                                        fadeIn(tween(260)) +
                                            slideInVertically(tween(400, easing = FastOutSlowInEasing)) { it / 4 } +
                                            scaleIn(initialScale = 0.96f, animationSpec = tween(340, easing = FastOutSlowInEasing))
                                    targetState == "archive" ->
                                        fadeIn(tween(240)) + slideInHorizontally(tween(360, easing = FastOutSlowInEasing)) { it / 5 }
                                    else ->
                                        fadeIn(tween(240)) + slideInVertically(tween(360, easing = FastOutSlowInEasing)) { -it / 12 }
                                }
                                val exit: ExitTransition = when {
                                    // keep home visible beneath the wiping session screen until it covers it
                                    targetState.startsWith("session:") ->
                                        fadeOut(tween(180, delayMillis = 220))
                                    initialState.startsWith("session:") || initialState == "settings" || initialState == "archive" ->
                                        fadeOut(tween(180)) + scaleOut(targetScale = 0.97f, animationSpec = tween(260))
                                    else ->
                                        fadeOut(tween(180)) + scaleOut(targetScale = 0.98f, animationSpec = tween(240))
                                }
                                enter togetherWith exit
                            }
                        },
                        label = "screenTransition",
                        modifier = Modifier.fillMaxSize(),
                    ) { target ->
                        fun open(id: String) { screen = "session:$id" }
                        when {
                            target == "office" -> MinimalHomeScreen(
                                snapshot = snapshot,
                                connection = connection,
                                onOpen = { open(it) },
                                onArchive = { screen = "archive" },
                                onSettings = { screen = "settings" },
                            )
                            target == "archive" -> ArchiveScreen(repo = repo, onOpen = { open(it) }, onBack = { screen = "office" })
                            target == "settings" -> SettingsScreen(
                                store = store,
                                monitoring = monitoring,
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
                            target.startsWith("session:") -> {
                                val id = target.removePrefix("session:")
                                val live = snapshot?.sessions?.firstOrNull { it.id == id }
                                MinimalSessionScreen(sessionId = id, live = live, repo = repo, onBack = { screen = "office" })
                            }
                            else -> MinimalHomeScreen(
                                snapshot = snapshot,
                                connection = connection,
                                onOpen = { open(it) },
                                onArchive = { screen = "archive" },
                                onSettings = { screen = "settings" },
                            )
                        }
                    }
                }
            }
        }
    }
}
