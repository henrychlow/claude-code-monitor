package com.henry.claudepulse.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.henry.claudepulse.Api
import com.henry.claudepulse.ApiException
import com.henry.claudepulse.SettingsStore
import com.henry.claudepulse.normalizeBaseUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    store: SettingsStore,
    monitoring: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onBack: () -> Unit,
    onSaved: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by rememberSaveable { mutableStateOf(store.serverUrl) }
    var token by rememberSaveable { mutableStateOf(store.token) }
    var showToken by rememberSaveable { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf("") }
    var statusKind by rememberSaveable { mutableStateOf("none") }
    var showNotificationSettings by rememberSaveable { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    val fieldColors = glassFieldColors()

    fun clearStatus() {
        if (statusKind != "none" || status.isNotEmpty() || showNotificationSettings) {
            status = ""
            statusKind = "none"
            showNotificationSettings = false
        }
    }

    fun setStatus(message: String, kind: String, allowNotificationShortcut: Boolean = false) {
        status = message
        statusKind = kind
        showNotificationSettings = allowNotificationShortcut
    }

    fun validatedUrl(): String? {
        val normalized = normalizeBaseUrl(url)
        if (normalized.isEmpty()) return null
        val parsed = normalized.toHttpUrlOrNull() ?: return null
        if (parsed.scheme != "http" && parsed.scheme != "https") return null
        if (parsed.host.isBlank() || parsed.encodedQuery != null || parsed.fragment != null) return null
        return normalized
    }

    fun urlError() = setStatus("Enter a valid server URL, like http://100.x.y.z:8765.", "error")

    fun saveFields(): Boolean {
        val normalized = validatedUrl()
        if (normalized == null) {
            urlError()
            return false
        }
        val cleanToken = token.trim()
        store.serverUrl = normalized
        store.token = cleanToken
        url = normalized
        token = cleanToken
        onSaved()
        return true
    }

    fun beginMonitoring() {
        onStart()
        setStatus("Monitoring on", "info")
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            beginMonitoring()
        } else {
            setStatus("Notifications are off. Allow them in system settings to get alerts.", "error", allowNotificationShortcut = true)
        }
    }

    fun openNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
            .onFailure { setStatus("Couldn't open system settings.", "error") }
    }

    fun save() {
        if (saveFields()) {
            setStatus(if (store.token.isBlank()) "Saved — add a token to connect." else "Saved", "info")
        }
    }

    fun testConnection() {
        val normalized = validatedUrl()
        if (normalized == null) {
            urlError()
            return
        }
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) {
            setStatus("Enter a token before testing the connection.", "error")
            return
        }
        testing = true
        setStatus("Testing…", "info")
        scope.launch {
            try {
                Api({ normalized }, { cleanToken }).health()
                setStatus("Connection OK", "ok")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val message = when {
                    e is ApiException && e.code == 401 -> "Connection failed — token was rejected."
                    else -> "Connection failed — ${e.shortMessage("check the URL and Tailscale.")}"
                }
                setStatus(message, "error")
            } finally {
                testing = false
            }
        }
    }

    fun enableMonitoring() {
        if (token.trim().isEmpty()) {
            setStatus("Enter a token before enabling monitoring.", "error")
            return
        }
        if (!saveFields()) return
        val needsPermission = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            beginMonitoring()
        }
    }

    val statusColor: Color = when (statusKind) {
        "ok" -> GlassTeal
        "error" -> GlassDanger
        else -> GlassText.copy(alpha = 0.88f)
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Box(Modifier.fillMaxWidth()) {
                HeaderScrim(Modifier.matchParentSize())
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        Modifier.widthIn(max = ContentMaxWidth).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassTextButton(
                            "Back",
                            onBack,
                            color = GlassText.copy(alpha = 0.9f),
                            fontSize = 13.sp,
                            contentDescription = "Back to sessions",
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Settings",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 20.sp,
                            color = GlassText,
                            maxLines = 1,
                        )
                    }
                }
            }
        },
    ) { pad ->
        Box(
            Modifier.fillMaxSize().padding(pad).navigationBarsPadding().imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier.fillMaxHeight().widthIn(max = ContentMaxWidth).fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Gutter, vertical = ItemGap),
                verticalArrangement = Arrangement.spacedBy(ItemGap),
            ) {
                GlassSurface(
                    shape = RoundedCornerShape(22.dp),
                    contentPadding = PaddingValues(CardPad),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(ItemGap)) {
                        SectionLabel("Server")
                        OutlinedTextField(
                            value = url,
                            onValueChange = { url = it; clearStatus() },
                            label = { Text("Server URL") },
                            supportingText = {
                                Text(
                                    "Tailscale address and port, for example http://100.x.y.z:8765.",
                                    fontSize = 11.sp,
                                    color = GlassMuted,
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = fieldColors,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        )
                        OutlinedTextField(
                            value = token,
                            onValueChange = { token = it; clearStatus() },
                            label = { Text("Token") },
                            supportingText = {
                                Text(
                                    "From ~/.claude-pulse/token on your Mac.",
                                    fontSize = 11.sp,
                                    color = GlassMuted,
                                )
                            },
                            singleLine = true,
                            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                GlassTextButton(
                                    if (showToken) "Hide" else "Show",
                                    onClick = { showToken = !showToken },
                                    color = GlassAccent,
                                    contentDescription = if (showToken) "Hide token" else "Show token",
                                )
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = fieldColors,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GlassButton(
                                text = "Save",
                                onClick = { save() },
                                enabled = !testing,
                            )
                            GlassButton(
                                text = if (testing) "Testing…" else "Test connection",
                                onClick = { testConnection() },
                                enabled = !testing,
                                style = GlassButtonStyle.Secondary,
                            )
                        }
                        if (status.isNotEmpty()) {
                            Text(
                                status,
                                color = statusColor,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        if (showNotificationSettings) {
                            GlassTextButton(
                                "Open notification settings",
                                { openNotificationSettings() },
                                color = GlassAccent,
                            )
                        }
                    }
                }
                GlassSurface(
                    shape = RoundedCornerShape(22.dp),
                    contentPadding = PaddingValues(CardPad),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(ItemGap)) {
                        SectionLabel("Monitoring")
                        if (monitoring) {
                            GlassButton(
                                text = "Disable monitoring",
                                onClick = {
                                    onStop()
                                    setStatus("Monitoring off", "info")
                                },
                                enabled = !testing,
                                style = GlassButtonStyle.Danger,
                            )
                        } else {
                            GlassButton(
                                text = "Enable monitoring",
                                onClick = { enableMonitoring() },
                                enabled = !testing,
                            )
                        }
                        Text(
                            "Runs a foreground service so you're alerted when Claude needs an answer. Allow notifications when asked.",
                            color = GlassMuted,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        color = GlassMuted,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
    )
}
