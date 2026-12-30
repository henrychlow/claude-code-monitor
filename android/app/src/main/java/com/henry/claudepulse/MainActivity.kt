package com.henry.claudepulse

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henry.claudepulse.ui.ArchiveScreen
import com.henry.claudepulse.ui.AuroraBackground
import com.henry.claudepulse.ui.GlassAccent
import com.henry.claudepulse.ui.GlassAccent2
import com.henry.claudepulse.ui.GlassEase
import com.henry.claudepulse.ui.GlassEnterMs
import com.henry.claudepulse.ui.GlassExitEase
import com.henry.claudepulse.ui.GlassExitMs
import com.henry.claudepulse.ui.GlassQuickMs
import com.henry.claudepulse.ui.GlassSheetLegacyBottom
import com.henry.claudepulse.ui.GlassSheetLegacyTop
import com.henry.claudepulse.ui.GlassSheetSpring
import com.henry.claudepulse.ui.GlassSheetTintBottom
import com.henry.claudepulse.ui.GlassSheetTintTop
import com.henry.claudepulse.ui.GlassStandardMs
import com.henry.claudepulse.ui.GlassTeal
import com.henry.claudepulse.ui.GlassWarm
import com.henry.claudepulse.ui.LocalReducedMotion
import com.henry.claudepulse.ui.MinimalHomeScreen
import com.henry.claudepulse.ui.MinimalSessionScreen
import com.henry.claudepulse.ui.MinimalTheme
import com.henry.claudepulse.ui.SettingsScreen
import com.henry.claudepulse.ui.SheetCorner
import com.henry.claudepulse.ui.SheetMaxWidth
import com.henry.claudepulse.ui.edgeRefraction
import com.henry.claudepulse.ui.frostedBackdropBlur
import com.henry.claudepulse.ui.rememberSystemReducedMotion
import kotlinx.coroutines.launch

private const val TAG = "ClaudePulse"

private fun String.sessionIdOrNull(): String? =
    if (startsWith("session:")) removePrefix("session:").takeIf { it.isNotEmpty() } else null

private fun startMonitoringService(context: Context): Boolean =
    try {
        ContextCompat.startForegroundService(context, Intent(context, MonitorService::class.java))
        true
    } catch (e: Exception) {
        // e.g. ForegroundServiceStartNotAllowedException when the app is in the background.
        Log.w(TAG, "Could not start monitoring service (${e.javaClass.simpleName})")
        false
    }

class MainActivity : ComponentActivity() {
    private val deepSession = mutableStateOf<String?>(null)
    private lateinit var actions: ActionViewModel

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
        actions = ViewModelProvider(this)[ActionViewModel::class.java]
        val store = SettingsStore(applicationContext)
        setContent { ClaudePulseApp(store, deepSession, actions) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra("sessionId")?.let { deepSession.value = it }
    }
}

@Composable
fun ClaudePulseApp(store: SettingsStore, deepSession: MutableState<String?>, actions: ActionViewModel) {
    val context = LocalContext.current
    val repo = actions.repository
    val snapshot by repo.snapshot.collectAsStateWithLifecycle()
    val connection by repo.connection.collectAsStateWithLifecycle()
    val monitoring by MonitorService.running.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var screen by rememberSaveable { mutableStateOf("office") }
    var sheetOrigin by rememberSaveable { mutableStateOf("office") }
    // Not saveable: restored from screen, so rotation/process death mid-close never reopens the sheet.
    var sheetId by remember { mutableStateOf(screen.sessionIdOrNull()) }
    var configVersion by rememberSaveable { mutableIntStateOf(0) }
    var homeEntranceDone by rememberSaveable { mutableStateOf(false) }
    val homeListState = rememberLazyListState()
    val archiveListState = rememberLazyListState()
    val sheetStateHolder = rememberSaveableStateHolder()
    val markHomeEntranceDone = remember { { homeEntranceDone = true } }
    val closeVelocity = remember { mutableFloatStateOf(0f) }
    val sheetAlpha = remember { Animatable(1f) }
    val config = remember(configVersion) { store.serverUrl to store.token }

    LaunchedEffect(config) {
        when (actions.configure(config)) {
            RepoConfigResult.RESTARTED -> {
                if (MonitorService.running.value && config.second.isNotBlank()) {
                    if (!startMonitoringService(context)) {
                        context.stopService(Intent(context, MonitorService::class.java))
                    }
                }
            }
            RepoConfigResult.REMOVED -> {
                if (MonitorService.running.value) {
                    context.stopService(Intent(context, MonitorService::class.java))
                }
            }
            else -> {}
        }
    }

    val reducedMotion = rememberSystemReducedMotion()
    val sheetOffset = remember { Animatable(0f) }
    val pull = remember { Animatable(0f) }
    // Height is state (not a plain holder) so the sheet effect re-runs on
    // rotation/resize and can recover a stale offset; it only changes when the
    // container actually resizes, not on IME frames.
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    var sheetPhase by remember {
        mutableStateOf(if (screen.sessionIdOrNull() != null) SheetPhase.Open else SheetPhase.Closed)
    }

    fun openSession(id: String, origin: String) {
        scope.launch {
            pull.snapTo(0f)
            sheetAlpha.snapTo(1f)
            closeVelocity.floatValue = 0f
            sheetPhase = if (reducedMotion) SheetPhase.Open else SheetPhase.Opening
            val h = sheetHeightPx
            if (reducedMotion) {
                sheetOffset.snapTo(0f)
            } else if (h > 0f) {
                sheetOffset.snapTo(h)
            } else {
                // Park off-screen until layout reports the sheet height; avoids a first-frame flash.
                sheetOffset.snapTo(1_000_000f)
            }
            sheetOrigin = if (origin == "archive" || origin == "settings") origin else "office"
            sheetId = id
            screen = "session:$id"
        }
    }

    val deep = deepSession.value
    LaunchedEffect(deep) {
        if (deep != null) {
            if (!(screen == "session:$deep" && sheetId == deep)) {
                val origin = when {
                    screen.startsWith("session:") -> sheetOrigin
                    screen == "archive" || screen == "settings" -> screen
                    else -> "office"
                }
                openSession(deep, origin)
            }
            deepSession.value = null
        }
    }

    BackHandler(enabled = screen != "office") {
        closeVelocity.floatValue = 0f
        screen = if (screen.startsWith("session:")) sheetOrigin.ifBlank { "office" } else "office"
    }

    // Stable callbacks so a covered/frozen home tree can skip recomposition during SSE updates.
    val openSessionState = rememberUpdatedState<(String, String) -> Unit> { id, origin -> openSession(id, origin) }
    val openFromHome = remember { { id: String -> openSessionState.value(id, "office") } }
    val openFromArchive = remember { { id: String -> openSessionState.value(id, "archive") } }
    val goArchive = remember { { screen = "archive" } }
    val goSettings = remember { { screen = "settings" } }
    val goOffice = remember { { screen = "office" } }
    val sheetOriginState = rememberUpdatedState(sheetOrigin)
    val closeSession = remember { { closeVelocity.floatValue = 0f; screen = sheetOriginState.value.ifBlank { "office" } } }
    val closeSessionWithVelocity = remember {
        { velocity: Float -> closeVelocity.floatValue = velocity; screen = sheetOriginState.value.ifBlank { "office" } }
    }
    val noopString = remember { { _: String -> } }
    val noopUnit = remember { {} }
    // Freeze the backdrop/base home at sheet-open; ignore live SSE updates while covered.
    val sheetSnapshot = remember(sheetId, snapshot == null) { snapshot }
    val sheetConnection = remember(sheetId) { connection }
    val homeFocusRequester = remember { FocusRequester() }
    var hadOpenSheet by remember { mutableStateOf(false) }
    LaunchedEffect(sheetId) {
        if (sheetId != null) {
            hadOpenSheet = true
        } else if (hadOpenSheet) {
            hadOpenSheet = false
            withFrameNanos { }
            runCatching { homeFocusRequester.requestFocus() }
        }
    }

    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        MinimalTheme {
        Box(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background)) {
            AuroraBackground(Modifier.matchParentSize(), animated = sheetId == null)
            // status-bar strip so the phone's menu bar never overlaps the app UI
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(
                    Modifier.fillMaxWidth().weight(1f).onSizeChanged {
                        val h = it.height.toFloat()
                        if (h != sheetHeightPx) sheetHeightPx = h
                    },
                ) {
                    // Re-runs on screen, sheet, height (rotation/resize), and
                    // reduced-motion changes; sheetAction decides from first
                    // principles so a session sheet can never stay parked
                    // off-screen or desynced after recreation/resize.
                    LaunchedEffect(screen, sheetId, sheetHeightPx, reducedMotion) {
                        when (sheetAction(screen.sessionIdOrNull(), sheetId, sheetPhase, sheetHeightPx, reducedMotion)) {
                            SheetAction.RecoverOpen -> {
                                sheetId = screen.sessionIdOrNull()
                                sheetPhase = SheetPhase.Open
                                pull.snapTo(0f)
                                sheetAlpha.snapTo(1f)
                                sheetOffset.snapTo(0f)
                            }
                            SheetAction.SnapOpen -> {
                                sheetPhase = SheetPhase.Open
                                sheetAlpha.snapTo(1f)
                                sheetOffset.snapTo(0f)
                                if (sheetHeightPx > 0f && pull.value > sheetHeightPx) {
                                    pull.snapTo(sheetHeightPx)
                                }
                            }
                            SheetAction.AnimateOpen -> {
                                sheetPhase = SheetPhase.Opening
                                sheetAlpha.snapTo(1f)
                                sheetOffset.snapTo(clampedSheetOffset(sheetOffset.value, sheetHeightPx))
                                if (sheetOffset.value > 0f) {
                                    sheetOffset.animateTo(0f, GlassSheetSpring)
                                }
                                sheetPhase = SheetPhase.Open
                            }
                            SheetAction.Close -> {
                                val closingId = sheetId
                                val velocity = closeVelocity.floatValue
                                closeVelocity.floatValue = 0f
                                sheetPhase = SheetPhase.Closing
                                if (reducedMotion) {
                                    // Remove animations: fade the sheet instead of an instant remove.
                                    sheetAlpha.animateTo(0f, tween(GlassQuickMs, easing = GlassExitEase))
                                } else if (sheetHeightPx > 0f) {
                                    val startTotal = (sheetOffset.value + pull.value).coerceAtLeast(0f)
                                    sheetOffset.snapTo(clampedSheetOffset(startTotal, sheetHeightPx))
                                    pull.snapTo(0f)
                                    sheetOffset.animateTo(
                                        targetValue = sheetHeightPx,
                                        animationSpec = GlassSheetSpring,
                                        initialVelocity = velocity.coerceAtLeast(0f),
                                    )
                                }
                                if (sheetId == closingId && !screen.startsWith("session:")) {
                                    // Remove the sheet before resetting offsets so it can't flash at the top.
                                    sheetId = null
                                    sheetPhase = SheetPhase.Closed
                                    pull.snapTo(0f)
                                    sheetOffset.snapTo(0f)
                                    sheetAlpha.snapTo(1f)
                                }
                            }
                            SheetAction.None -> {}
                        }
                    }
                    val panel = when (screen) {
                        "settings" -> "settings"
                        "archive" -> "archive"
                        else -> ""
                    }

                    // Base layer: the real home screen stays full-size underneath a sheet opened from home.
                    if (screen == "office" || (sheetId != null && sheetOrigin == "office")) {
                        val covered = sheetId != null
                        Box(
                            Modifier.matchParentSize().then(
                                if (covered) {
                                    Modifier.clearAndSetSemantics {}
                                } else {
                                    Modifier
                                        .focusRequester(homeFocusRequester)
                                        .focusable()
                                        .semantics { paneTitle = "Sessions" }
                                },
                            ),
                        ) {
                            MinimalHomeScreen(
                                snapshot = if (covered) sheetSnapshot else snapshot,
                                connection = if (covered) sheetConnection else connection,
                                onOpen = openFromHome,
                                onArchive = goArchive,
                                onSettings = goSettings,
                                animateEntrance = !covered && !homeEntranceDone,
                                animated = !covered,
                                interactive = !covered,
                                listState = homeListState,
                                onEntranceDone = markHomeEntranceDone,
                            )
                        }
                    }

                    // Settings / archive panels; never interactive/semantic while a sheet is over them.
                    val panelCovered = sheetId != null
                    AnimatedContent(
                        targetState = panel,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(tween(GlassQuickMs, easing = GlassEase)) togetherWith
                                    fadeOut(tween(GlassQuickMs, easing = GlassExitEase))
                            } else {
                                val enter: EnterTransition = if (targetState == "settings") {
                                    fadeIn(tween(GlassStandardMs, easing = GlassEase)) +
                                        slideInVertically(tween(GlassEnterMs, easing = GlassEase)) { it / 4 } +
                                        scaleIn(initialScale = 0.96f, animationSpec = tween(GlassEnterMs, easing = GlassEase))
                                } else {
                                    fadeIn(tween(GlassStandardMs, easing = GlassEase)) +
                                        slideInHorizontally(tween(GlassEnterMs, easing = GlassEase)) { it / 5 }
                                }
                                val exit: ExitTransition = fadeOut(tween(GlassExitMs, easing = GlassExitEase)) +
                                    scaleOut(targetScale = 0.97f, animationSpec = tween(GlassExitMs, easing = GlassExitEase))
                                enter togetherWith exit
                            }
                        },
                        label = "panelTransition",
                        modifier = Modifier.fillMaxSize().then(
                            if (panelCovered) {
                                Modifier
                                    .clearAndSetSemantics {}
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                            }
                                        }
                                    }
                            } else {
                                Modifier
                            },
                        ),
                    ) { target ->
                        when (target) {
                            "archive" -> ArchiveScreen(
                                repo = repo,
                                actions = actions,
                                onOpen = openFromArchive,
                                onBack = goOffice,
                                listState = archiveListState,
                            )
                            "settings" -> SettingsScreen(
                                store = store,
                                monitoring = monitoring,
                                onStart = { startMonitoringService(context) },
                                onStop = {
                                    context.stopService(Intent(context, MonitorService::class.java))
                                },
                                onBack = goOffice,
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
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                            Box(
                                Modifier
                                    .fillMaxHeight()
                                    .widthIn(max = SheetMaxWidth)
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        translationY = (sheetOffset.value + pull.value).coerceAtLeast(0f)
                                        alpha = sheetAlpha.value
                                    }
                                    .clip(shape),
                            ) {
                                Box(
                                    Modifier.matchParentSize().clearAndSetSemantics {}.graphicsLayer {
                                        translationY = -(sheetOffset.value + pull.value).coerceAtLeast(0f)
                                        val sc = if (reducedMotion || Build.VERSION.SDK_INT >= 33) 1f else 1.015f
                                        scaleX = sc
                                        scaleY = sc
                                    }.frostedBackdropBlur(30.dp).edgeRefraction(0.04f),
                                ) {
                                    AuroraBackground(Modifier.matchParentSize(), animated = false)
                                    MinimalHomeScreen(
                                        snapshot = sheetSnapshot,
                                        connection = sheetConnection,
                                        onOpen = noopString,
                                        onArchive = noopUnit,
                                        onSettings = noopUnit,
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
                                sheetStateHolder.SaveableStateProvider("session:$sid") {
                                    MinimalSessionScreen(
                                        sessionId = sid,
                                        live = live,
                                        repo = repo,
                                        actions = actions,
                                        connection = connection,
                                        onBack = closeSession,
                                        pull = pull,
                                        maxPull = sheetHeightPx,
                                        onBackWithVelocity = closeSessionWithVelocity,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}
