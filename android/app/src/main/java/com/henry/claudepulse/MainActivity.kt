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
                    val sessionOpen = screen.startsWith("session:")
                    val reveal by animateFloatAsState(
                        targetValue = if (sessionOpen) 1f else 0f,
                        animationSpec = tween(if (reducedMotion) 120 else 360, easing = FastOutSlowInEasing),
                        label = "sessionReveal",
                    )
                    val panel = when (screen) {
                        "settings" -> "settings"
                        "archive" -> "archive"
                        else -> ""
                    }

                    // Base layer: home stays underneath a session sheet so pulling it down reveals it (iOS notification-centre style)
                    if (screen == "office" || sheetId != null) {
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
                                onOpen = { openSession(it) },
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
                        val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                        val density = LocalDensity.current
                        val cornerPx = with(density) { 28.dp.toPx() }
                        val edgePx = with(density) { 22.dp.toPx() }
                        // border band (outer rounded-top rect minus inset rect) for edge lens refraction
                        val edgeRing = remember(cornerPx, edgePx) {
                            GenericShape { size, _ ->
                                val outer = Path().apply {
                                    addRoundRect(
                                        RoundRect(
                                            Rect(0f, 0f, size.width, size.height),
                                            CornerRadius(cornerPx, cornerPx),
                                            CornerRadius(cornerPx, cornerPx),
                                            CornerRadius.Zero,
                                            CornerRadius.Zero,
                                        ),
                                    )
                                }
                                val innerTop = maxOf(0f, cornerPx - edgePx)
                                val inner = Path().apply {
                                    addRoundRect(
                                        RoundRect(
                                            Rect(edgePx, edgePx, size.width - edgePx, size.height - edgePx),
                                            CornerRadius(innerTop, innerTop),
                                            CornerRadius(innerTop, innerTop),
                                            CornerRadius.Zero,
                                            CornerRadius.Zero,
                                        ),
                                    )
                                }
                                val ring = Path()
                                ring.op(outer, inner, PathOperation.Difference)
                                addPath(ring)
                            }
                        }
                        Box(Modifier.fillMaxSize().graphicsLayer { translationY = sheetOffset.value + pull.value }.clip(shape)) {
                            // main backdrop: blurred copy of home pinned to screen space so it refracts while the sheet moves
                            Box(
                                Modifier.matchParentSize().graphicsLayer {
                                    translationY = -(sheetOffset.value + pull.value)
                                    val sc = if (reducedMotion) 1f else 1.03f
                                    scaleX = sc
                                    scaleY = sc
                                }.blur(26.dp, BlurredEdgeTreatment.Unbounded),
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
                            // lighter frosted tint so the glass is visibly translucent (still dark enough for white text)
                            Box(
                                Modifier.matchParentSize().background(
                                    Brush.verticalGradient(listOf(Color(0x800B101C), Color(0x9E0B101C))),
                                ),
                            )
                            // edge refraction: magnified + less-blurred backdrop in a 22dp band around the rounded edges
                            Box(Modifier.matchParentSize().clip(edgeRing)) {
                                Box(
                                    Modifier.matchParentSize().graphicsLayer {
                                        translationY = -(sheetOffset.value + pull.value)
                                        scaleX = 1.16f
                                        scaleY = 1.16f
                                    }.blur(8.dp, BlurredEdgeTreatment.Unbounded),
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
                                // lens sheen along the rim
                                Box(
                                    Modifier.matchParentSize().background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.White.copy(alpha = 0.22f),
                                                Color.Transparent,
                                                Color.Transparent,
                                                Color.White.copy(alpha = 0.10f),
                                            ),
                                        ),
                                    ),
                                )
                            }
                            // specular rim + top highlight of the glass sheet
                            Box(
                                Modifier.matchParentSize().border(
                                    1.2.dp,
                                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.08f))),
                                    shape,
                                ),
                            )
                            Box(
                                Modifier.align(Alignment.TopCenter).fillMaxWidth().height(1.dp).background(
                                    Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.6f), Color.Transparent)),
                                ),
                            )
                            val live = snapshot?.sessions?.firstOrNull { it.id == sid }
                            MinimalSessionScreen(sessionId = sid, live = live, repo = repo, onBack = { screen = "office" }, pull = pull)
                        }
                    }
                }
            }
        }
    }
}
