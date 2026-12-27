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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.GenericShape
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
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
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
import kotlinx.coroutines.launch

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
    val reducedMotion = rememberReducedMotion()
    val sheetOffset = remember { Animatable(0f) }
    val pull = remember { Animatable(0f) }
    var sheetId by remember { mutableStateOf<String?>(null) }
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }

    // Snap the sheet to the bottom before it is composed so the first frame never flashes at offset 0
    fun openSession(id: String) {
        scope.launch {
            pull.snapTo(0f)
            sheetOffset.snapTo(if (reducedMotion) 0f else sheetHeightPx)
            sheetId = id
            screen = "session:$id"
        }
    }

    val deep = deepSession.value
    LaunchedEffect(deep) {
        if (deep != null) {
            openSession(deep)
            deepSession.value = null
        }
    }

    BackHandler(enabled = screen != "office") { screen = "office" }

    MinimalTheme {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            AuroraBackground(Modifier.matchParentSize())
            // status-bar strip so the phone's menu bar never overlaps the app UI
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(
                    Modifier.fillMaxWidth().weight(1f).onSizeChanged { sheetHeightPx = it.height.toFloat() },
                ) {
                    LaunchedEffect(screen) {
                        if (screen.startsWith("session:") && sheetId != null) {
                            if (reducedMotion) {
                                sheetOffset.snapTo(0f)
                            } else if (sheetOffset.value > 0f) {
                                sheetOffset.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 380f))
                            }
                        } else if (!screen.startsWith("session:") && sheetId != null) {
                            if (reducedMotion) sheetOffset.snapTo(sheetHeightPx)
                            else sheetOffset.animateTo(sheetHeightPx, tween(300, easing = FastOutSlowInEasing))
                            pull.snapTo(0f)
                            sheetOffset.snapTo(0f)
                            sheetId = null
                        }
                    }
                    val panel = when (screen) {
                        "settings" -> "settings"
                        "archive" -> "archive"
                        else -> ""
                    }

                    // Base layer: the real home screen stays full-size and undimmed beneath the glass sheet,
                    // so what is revealed by pulling down is exactly the same home screen seen through the glass
                    if (screen == "office" || sheetId != null) {
                        MinimalHomeScreen(
                            snapshot = snapshot,
                            connection = connection,
                            onOpen = { openSession(it) },
                            onArchive = { screen = "archive" },
                            onSettings = { screen = "settings" },
                        )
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
                            "archive" -> ArchiveScreen(repo = repo, onOpen = { openSession(it) }, onBack = { screen = "office" })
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

                    // Session sheet: liquid glass sliding up from the bottom. The backdrop is a blurred, magnified copy
                    // of the home screen pinned to screen space (counter-translated), so it refracts while the sheet moves.
                    val sid = sheetId
                    if (sid != null) {
                        val shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)
                        val density = LocalDensity.current
                        val cornerPx = with(density) { 36.dp.toPx() }
                        Box(Modifier.fillMaxSize().graphicsLayer { translationY = sheetOffset.value + pull.value }.clip(shape)) {
                            // gently frosted backdrop: the home screen pinned to screen space, barely magnified, heavily blurred
                            Box(
                                Modifier.matchParentSize().graphicsLayer {
                                    translationY = -(sheetOffset.value + pull.value)
                                    val sc = if (reducedMotion) 1f else 1.015f
                                    scaleX = sc
                                    scaleY = sc
                                }.blur(30.dp, BlurredEdgeTreatment.Unbounded),
                            ) {
                                AuroraBackground(Modifier.matchParentSize())
                                MinimalHomeScreen(
                                    snapshot = snapshot,
                                    connection = connection,
                                    onOpen = {},
                                    onArchive = {},
                                    onSettings = {},
                                    animateEntrance = false,
                                )
                            }
                            // very light frosted tint (~30–40%): the home list and aurora show clearly through, like iOS control-center glass
                            Box(
                                Modifier.matchParentSize().background(
                                    Brush.verticalGradient(listOf(Color(0x4D0B101C), Color(0x660B101C))),
                                ),
                            )
                            // flowing curved edge: soft inner glow + chromatic sweep rim that picks up blue/violet/amber/mint like the reference
                            androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                                val w = size.width
                                val h = size.height
                                // glossy top-left sheet sheen
                                drawRect(
                                    brush = Brush.radialGradient(
                                        colors = listOf(Color.White.copy(alpha = 0.16f), Color.Transparent),
                                        center = Offset(w * 0.28f, h * 0.04f),
                                        radius = h * 0.42f,
                                    ),
                                )
                                fun stroke(inset: Float, width: Float, alpha: Float, color: Color = Color.White) {
                                    drawRoundRect(
                                        color = color.copy(alpha = alpha),
                                        topLeft = Offset(inset, inset),
                                        size = Size(w - inset * 2f, h - inset * 2f),
                                        cornerRadius = CornerRadius(maxOf(0f, cornerPx - inset), maxOf(0f, cornerPx - inset)),
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(width),
                                    )
                                }
                                stroke(1.dp.toPx(), 18.dp.toPx(), 0.04f)
                                stroke(1.dp.toPx(), 11.dp.toPx(), 0.055f)
                                stroke(1.dp.toPx(), 5.dp.toPx(), 0.09f)
                                // chromatic rim: coloured light bleeding around the curved glass edge
                                drawRoundRect(
                                    brush = Brush.sweepGradient(
                                        listOf(
                                            Color(0x807FB3FF), // signal blue
                                            Color(0x80B69CFF), // iris haze
                                            Color(0x80FFD98A), // warm amber
                                            Color(0x806EE7D8), // aurora mint
                                            Color(0xB3FFFFFF), // bright glass highlight
                                            Color(0x807FB3FF),
                                        ),
                                        center = Offset(w / 2f, h / 2f),
                                    ),
                                    topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                                    size = Size(w - 2.dp.toPx(), h - 2.dp.toPx()),
                                    cornerRadius = CornerRadius(maxOf(0f, cornerPx - 1.dp.toPx()), maxOf(0f, cornerPx - 1.dp.toPx())),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()),
                                )
                                stroke(1.dp.toPx(), 1.2.dp.toPx(), 0.5f)
                            }
                            // gentle top sheen
                            Box(
                                Modifier.align(Alignment.TopCenter).fillMaxWidth().height(1.dp).background(
                                    Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.65f), Color.Transparent)),
                                ),
                            )
                            val live = snapshot?.sessions?.firstOrNull { it.id == sid }
                            MinimalSessionScreen(sessionId = sid, live = live, repo = repo, onBack = { screen = "office" }, pull = pull, maxPull = sheetHeightPx)
                        }
                    }
                }
            }
        }
    }
}
