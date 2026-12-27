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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.henry.claudepulse.ui.ArchiveScreen
import com.henry.claudepulse.ui.AuroraBackground
import com.henry.claudepulse.ui.GlassBg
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
                    val sessionId = if (screen.startsWith("session:")) screen.removePrefix("session:") else null
                    var sheetSessionId by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(sessionId) { if (sessionId != null) sheetSessionId = sessionId }
                    val reveal by animateFloatAsState(
                        targetValue = if (sessionId != null) 1f else 0f,
                        animationSpec = tween(if (reducedMotion) 120 else 360, easing = FastOutSlowInEasing),
                        label = "sessionReveal",
                    )
                    val panel = when (screen) {
                        "settings" -> "settings"
                        "archive" -> "archive"
                        else -> ""
                    }

                    // Base layer: home stays underneath a session sheet so pulling it down reveals it (iOS notification-centre style)
                    if (screen == "office" || sessionId != null) {
                        Box(
                            Modifier.fillMaxSize().graphicsLayer {
                                val sc = 1f - 0.06f * reveal
                                scaleX = sc
                                scaleY = sc
                                alpha = 1f - 0.55f * reveal
                            },
                        ) {
                            MinimalHomeScreen(
                                snapshot = snapshot,
                                connection = connection,
                                onOpen = { screen = "session:$it" },
                                onArchive = { screen = "archive" },
                                onSettings = { screen = "settings" },
                            )
                        }
                    }

                    // Settings / archive panels
                    AnimatedContent(
                        targetState = panel,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(tween(150)) togetherWith fadeOut(tween(120))
                            } else {
                                val enter: EnterTransition = if (targetState == "settings") {
                                    fadeIn(tween(260)) +
                                        slideInVertically(tween(400, easing = FastOutSlowInEasing)) { it / 4 } +
                                        scaleIn(initialScale = 0.96f, animationSpec = tween(340, easing = FastOutSlowInEasing))
                                } else {
                                    fadeIn(tween(240)) + slideInHorizontally(tween(360, easing = FastOutSlowInEasing)) { it / 5 }
                                }
                                val exit: ExitTransition = fadeOut(tween(180)) + scaleOut(targetScale = 0.97f, animationSpec = tween(240))
                                enter togetherWith exit
                            }
                        },
                        label = "panelTransition",
                        modifier = Modifier.fillMaxSize(),
                    ) { target ->
                        when (target) {
                            "archive" -> ArchiveScreen(repo = repo, onOpen = { screen = "session:$it" }, onBack = { screen = "office" })
                            "settings" -> SettingsScreen(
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
                        }
                    }

                    // Session sheet: slides up from the bottom like the iOS notification sheet, rounded top corners, own aurora backdrop
                    androidx.compose.animation.AnimatedVisibility(
                        visible = sessionId != null,
                        enter = if (reducedMotion) {
                            fadeIn(tween(150))
                        } else {
                            slideInVertically(
                                animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f),
                                initialOffsetY = { it },
                            )
                        },
                        exit = if (reducedMotion) {
                            fadeOut(tween(120))
                        } else {
                            slideOutVertically(tween(300, easing = FastOutSlowInEasing), targetOffsetY = { it })
                        },
                    ) {
                        val id = sessionId ?: sheetSessionId ?: return@AnimatedVisibility
                        val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                        Box(Modifier.fillMaxSize().clip(shape).background(GlassBg)) {
                            AuroraBackground(Modifier.matchParentSize())
                            val live = snapshot?.sessions?.firstOrNull { it.id == id }
                            MinimalSessionScreen(sessionId = id, live = live, repo = repo, onBack = { screen = "office" })
                        }
                    }
                }
            }
        }
    }
}
