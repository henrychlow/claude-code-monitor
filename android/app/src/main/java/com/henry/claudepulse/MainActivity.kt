package com.henry.claudepulse

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.henry.claudepulse.ui.ArchiveScreen
import com.henry.claudepulse.ui.AuroraBackground
import com.henry.claudepulse.ui.GlassAccent
import com.henry.claudepulse.ui.GlassAccent2
import com.henry.claudepulse.ui.GlassExitEase
import com.henry.claudepulse.ui.GlassExitMs
import com.henry.claudepulse.ui.GlassEnterMs
import com.henry.claudepulse.ui.GlassEase
import com.henry.claudepulse.ui.GlassQuickMs
import com.henry.claudepulse.ui.GlassSheetLegacyBottom
import com.henry.claudepulse.ui.GlassSheetLegacyTop
import com.henry.claudepulse.ui.GlassSheetTintBottom
import com.henry.claudepulse.ui.GlassSheetTintTop
import com.henry.claudepulse.ui.GlassStandardMs
import com.henry.claudepulse.ui.GlassTeal
import com.henry.claudepulse.ui.GlassWarm
import com.henry.claudepulse.ui.MinimalHomeScreen
import com.henry.claudepulse.ui.MinimalSessionScreen
import com.henry.claudepulse.ui.MinimalTheme
import com.henry.claudepulse.ui.SettingsScreen
import com.henry.claudepulse.ui.SheetCorner
import com.henry.claudepulse.ui.edgeRefraction
import com.henry.claudepulse.ui.frostedBackdropBlur
import com.henry.claudepulse.ui.rememberReducedMotion
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val deepSession = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        // Do not replay a notification deep link after rotation/state restoration.
        if (savedInstanceState == null) {
            deepSession.value = intent?.getStringExtra("sessionId")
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
    val monitoring by MonitorService.running.collectAsState()
    val scope = rememberCoroutineScope()
    var screen by rememberSaveable { mutableStateOf("office") }
    var sheetId by rememberSaveable { mutableStateOf<String?>(null) }
    var configVersion by rememberSaveable { mutableIntStateOf(0) }
    val config = remember(configVersion) { store.serverUrl to store.token }

    LaunchedEffect(config) {
        if (config.second.isBlank()) {
            repo.stop()
            repo.reset()
            if (MonitorService.running.value) {
                context.stopService(Intent(context, MonitorService::class.java))
            }
        } else {
            repo.restart(scope)
            if (MonitorService.running.value) {
                ContextCompat.startForegroundService(context, Intent(context, MonitorService::class.java))
            }
        }
    }

    val reducedMotion = rememberReducedMotion()
    val sheetOffset = remember { Animatable(0f) }
    val pull = remember { Animatable(0f) }
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }

    fun openSession(id: String) {
        scope.launch {
            pull.snapTo(0f)
            if (reducedMotion) {
                sheetOffset.snapTo(0f)
            } else if (sheetHeightPx > 0f) {
                sheetOffset.snapTo(sheetHeightPx)
            } else {
                // Park off-screen until layout reports the sheet height; avoids a first-frame flash.
                sheetOffset.snapTo(1_000_000f)
            }
            sheetId = id
            screen = "session:$id"
        }
    }

    val deep = deepSession.value
    LaunchedEffect(deep) {
        if (deep != null) {
            if (!(screen == "session:$deep" && sheetId == deep)) openSession(deep)
            deepSession.value = null
        }
    }

    BackHandler(enabled = screen != "office") { screen = "office" }

    MinimalTheme {
        Box(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background)) {
            AuroraBackground(Modifier.matchParentSize(), animated = sheetId == null)
            // status-bar strip so the phone's menu bar never overlaps the app UI
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(
                    Modifier.fillMaxWidth().weight(1f).onSizeChanged { sheetHeightPx = it.height.toFloat() },
                ) {
                    LaunchedEffect(screen, sheetHeightPx, reducedMotion) {
                        if (screen.startsWith("session:") && sheetId != null) {
                            if (reducedMotion) {
                                sheetOffset.snapTo(0f)
                            } else if (sheetHeightPx > 0f) {
                                if (sheetOffset.value > sheetHeightPx) sheetOffset.snapTo(sheetHeightPx)
                                if (sheetOffset.value > 0f) {
                                    sheetOffset.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 380f))
                                }
                            }
                        } else if (!screen.startsWith("session:") && sheetId != null) {
                            val closingId = sheetId
                            if (!reducedMotion && sheetHeightPx > 0f) {
                                sheetOffset.animateTo(sheetHeightPx, tween(GlassExitMs, easing = GlassExitEase))
                            }
                            if (sheetId == closingId && !screen.startsWith("session:")) {
                                // Remove the sheet before resetting offsets so it can't flash at the top.
                                sheetId = null
                                pull.snapTo(0f)
                                sheetOffset.snapTo(0f)
                            }
                        }
                    }
                    val panel = when (screen) {
                        "settings" -> "settings"
                        "archive" -> "archive"
                        else -> ""
                    }

                    // Base layer: the real home screen stays full-size underneath the glass sheet.
                    if (screen == "office" || sheetId != null) {
                        val covered = sheetId != null
                        Box(
                            Modifier.matchParentSize().then(
                                if (covered) Modifier.clearAndSetSemantics {} else Modifier,
                            ),
                        ) {
                            MinimalHomeScreen(
                                snapshot = snapshot,
                                connection = connection,
                                onOpen = { openSession(it) },
                                onArchive = { screen = "archive" },
                                onSettings = { screen = "settings" },
                                animateEntrance = !covered,
                                animated = !covered,
                                interactive = !covered,
                            )
                        }
                    }

                    // Settings / archive panels
                    AnimatedContent(
                        targetState = panel,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(tween(GlassQuickMs, easing = GlassEase)) togetherWith
                                    fadeOut(tween(120, easing = GlassExitEase))
                            } else {
                                val enter: EnterTransition = if (targetState == "settings") {
                                    fadeIn(tween(GlassStandardMs, easing = GlassEase)) +
                                        slideInVertically(tween(GlassEnterMs, easing = GlassEase)) { it / 4 } +
                                        scaleIn(initialScale = 0.96f, animationSpec = tween(340, easing = GlassEase))
                                } else {
                                    fadeIn(tween(240, easing = GlassEase)) +
                                        slideInHorizontally(tween(GlassEnterMs, easing = GlassEase)) { it / 5 }
                                }
                                val exit: ExitTransition = fadeOut(tween(GlassExitMs, easing = GlassExitEase)) +
                                    scaleOut(targetScale = 0.97f, animationSpec = tween(GlassExitMs, easing = GlassExitEase))
                                enter togetherWith exit
                            }
                        },
                        label = "panelTransition",
                        modifier = Modifier.fillMaxSize(),
                    ) { target ->
                        when (target) {
                            "archive" -> ArchiveScreen(
                                repo = repo,
                                onOpen = { openSession(it) },
                                onBack = { screen = "office" },
                            )
                            "settings" -> SettingsScreen(
                                store = store,
                                monitoring = monitoring,
                                onStart = {
                                    ContextCompat.startForegroundService(context, Intent(context, MonitorService::class.java))
                                },
                                onStop = {
                                    context.stopService(Intent(context, MonitorService::class.java))
                                },
                                onBack = { screen = "office" },
                                onSaved = { configVersion += 1 },
                            )
                        }
                    }

                    // Session sheet: liquid glass sliding up from the bottom. The backdrop is a static,
                    // blurred, magnified copy pinned to screen space so it refracts while the sheet moves.
                    val sid = sheetId
                    if (sid != null) {
                        val shape = RoundedCornerShape(topStart = SheetCorner, topEnd = SheetCorner)
                        val density = LocalDensity.current
                        val cornerPx = with(density) { SheetCorner.toPx() }
                        val legacyGlass = Build.VERSION.SDK_INT < 31
                        Box(
                            Modifier.fillMaxSize().graphicsLayer {
                                translationY = sheetOffset.value + pull.value
                            }.clip(shape),
                        ) {
                            Box(
                                Modifier.matchParentSize().clearAndSetSemantics {}.graphicsLayer {
                                    translationY = -(sheetOffset.value + pull.value)
                                    val sc = if (reducedMotion || Build.VERSION.SDK_INT >= 33) 1f else 1.015f
                                    scaleX = sc
                                    scaleY = sc
                                }.frostedBackdropBlur(30.dp).edgeRefraction(0.04f),
                            ) {
                                AuroraBackground(Modifier.matchParentSize(), animated = false)
                                MinimalHomeScreen(
                                    snapshot = snapshot,
                                    connection = connection,
                                    onOpen = {},
                                    onArchive = {},
                                    onSettings = {},
                                    animateEntrance = false,
                                    animated = false,
                                    interactive = false,
                                )
                            }
                            // light frosted tint on API 31+; older APIs get a heavier tint (no RenderEffect)
                            Box(
                                Modifier.matchParentSize().background(
                                    Brush.verticalGradient(
                                        if (legacyGlass) {
                                            listOf(GlassSheetLegacyTop, GlassSheetLegacyBottom)
                                        } else {
                                            listOf(GlassSheetTintTop, GlassSheetTintBottom)
                                        },
                                    ),
                                ),
                            )
                            // clipped specular edge: thin directional rim + faint chromatic sweep + soft inner top glow
                            Canvas(Modifier.matchParentSize()) {
                                val w = size.width
                                val h = size.height
                                val inset = 1.dp.toPx()
                                val innerCorner = maxOf(0f, cornerPx - inset)
                                val rr = CornerRadius(innerCorner, innerCorner)
                                drawRect(
                                    brush = Brush.radialGradient(
                                        colors = listOf(Color.White.copy(alpha = 0.10f), Color.Transparent),
                                        center = Offset(w * 0.24f, h * 0.02f),
                                        radius = h * 0.34f,
                                    ),
                                )
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.045f),
                                    topLeft = Offset(inset, inset),
                                    size = Size(w - inset * 2f, h - inset * 2f),
                                    cornerRadius = rr,
                                    style = Stroke(5.dp.toPx()),
                                )
                                drawRoundRect(
                                    brush = Brush.linearGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.50f),
                                            Color.White.copy(alpha = 0.06f),
                                            Color.White.copy(alpha = 0.16f),
                                        ),
                                        start = Offset(0f, 0f),
                                        end = Offset(w, h),
                                    ),
                                    topLeft = Offset(inset, inset),
                                    size = Size(w - inset * 2f, h - inset * 2f),
                                    cornerRadius = rr,
                                    style = Stroke(1.dp.toPx()),
                                )
                                drawRoundRect(
                                    brush = Brush.sweepGradient(
                                        listOf(
                                            GlassAccent.copy(alpha = 0.40f),
                                            GlassAccent2.copy(alpha = 0.40f),
                                            GlassWarm.copy(alpha = 0.40f),
                                            GlassTeal.copy(alpha = 0.40f),
                                            Color.White.copy(alpha = 0.60f),
                                            GlassAccent.copy(alpha = 0.40f),
                                        ),
                                        center = Offset(w / 2f, h / 2f),
                                    ),
                                    topLeft = Offset(inset, inset),
                                    size = Size(w - inset * 2f, h - inset * 2f),
                                    cornerRadius = rr,
                                    style = Stroke(1.1.dp.toPx()),
                                )
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                                        startX = 0f, endX = w,
                                    ),
                                    topLeft = Offset(0f, 0f), size = Size(w, 1.dp.toPx()),
                                )
                            }
                            val live = snapshot?.sessions?.firstOrNull { it.id == sid }
                            MinimalSessionScreen(
                                sessionId = sid,
                                live = live,
                                repo = repo,
                                onBack = { screen = "office" },
                                pull = pull,
                                maxPull = sheetHeightPx,
                            )
                        }
                    }
                }
            }
        }
    }
}
