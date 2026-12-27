package com.henry.claudepulse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.henry.claudepulse.Api
import com.henry.claudepulse.SettingsStore
import com.henry.claudepulse.normalizeBaseUrl
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    store: SettingsStore,
    monitoring: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onBack: () -> Unit,
) {
    var url by remember { mutableStateOf(store.serverUrl) }
    var token by remember { mutableStateOf(store.token) }
    var showToken by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val fieldColors = glassFieldColors()

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Gutter, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassTextButton("Back", onBack, color = GlassText.copy(alpha = 0.85f), fontSize = 13.sp)
                Spacer(Modifier.width(8.dp))
                Text("Settings", fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = GlassText)
            }
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).navigationBarsPadding().padding(horizontal = Gutter, vertical = ItemGap).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionLabel("Server")
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("Server URL") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors,
            )
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text("Token (from ~/.claude-pulse/token)") },
                singleLine = true,
                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = { GlassTextButton(if (showToken) "Hide" else "Show", { showToken = !showToken }, color = GlassAccent) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton(
                    text = "Save",
                    onClick = {
                        store.serverUrl = normalizeBaseUrl(url)
                        store.token = token.trim()
                        url = store.serverUrl
                        status = "Saved"
                    },
                )
                GlassButton(
                    text = "Test connection",
                    style = GlassButtonStyle.Secondary,
                    onClick = {
                        val normalized = normalizeBaseUrl(url)
                        scope.launch {
                            status = "Testing…"
                            status = runCatching { Api({ normalized }, { token.trim() }).health() }
                                .fold({ "Connection OK" }, { "Failed: ${it.message}" })
                        }
                    },
                )
            }
            if (status.isNotEmpty()) {
                Text(status, color = if (status.startsWith("Failed")) MaterialTheme.colorScheme.error else GlassMuted, fontSize = 12.sp)
            }
            SectionLabel("Monitoring")
            if (monitoring) {
                GlassButton(text = "Disable monitoring", style = GlassButtonStyle.Danger, onClick = onStop)
            } else {
                GlassButton(
                    text = "Enable monitoring",
                    onClick = {
                        store.serverUrl = normalizeBaseUrl(url)
                        store.token = token.trim()
                        onStart()
                    },
                )
            }
            Text(
                "Monitoring keeps a foreground connection so the phone notifies you when a session needs an answer.",
                color = GlassMuted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.width(1.dp))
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
        modifier = Modifier.padding(top = 6.dp),
    )
}
