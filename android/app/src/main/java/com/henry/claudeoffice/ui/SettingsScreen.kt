package com.henry.claudeoffice.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.henry.claudeoffice.Api
import com.henry.claudeoffice.AppTheme
import com.henry.claudeoffice.SettingsStore
import com.henry.claudeoffice.normalizeBaseUrl
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    store: SettingsStore,
    monitoring: Boolean,
    theme: AppTheme,
    onTheme: (AppTheme) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onBack: () -> Unit,
) {
    var url by remember { mutableStateOf(store.serverUrl) }
    var token by remember { mutableStateOf(store.token) }
    var showToken by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = InkLight,
        unfocusedTextColor = InkLight,
        focusedBorderColor = CrewCyan,
        unfocusedBorderColor = PanelBorder,
        focusedLabelColor = CrewCyan,
        unfocusedLabelColor = Muted,
        cursorColor = CrewCyan,
    )

    Scaffold(
        containerColor = SpaceDark,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PanelDark, titleContentColor = InkLight),
                title = { Text("Settings") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back", color = CrewCyan) } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).navigationBarsPadding().padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Server URL") }, modifier = Modifier.fillMaxWidth(), colors = fieldColors)
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text("Token (from ~/.claude-office/token)") },
                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = { TextButton(onClick = { showToken = !showToken }) { Text(if (showToken) "Hide" else "Show", color = CrewCyan) } },
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors,
            )
            Text("Theme", fontWeight = FontWeight.Bold, color = InkLight, modifier = Modifier.padding(top = 6.dp))
            for (t in AppTheme.entries) {
                Row(
                    Modifier.fillMaxWidth().clickable { onTheme(t) }.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = theme == t, onClick = { onTheme(t) })
                    Column(Modifier.padding(start = 4.dp)) {
                        Text(t.label, color = InkLight, fontWeight = FontWeight.SemiBold)
                        Text(t.blurb, color = Muted, fontSize = 11.sp)
                    }
                }
            }
            Text("Server", fontWeight = FontWeight.Bold, color = InkLight, modifier = Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = {
                    store.serverUrl = normalizeBaseUrl(url)
                    store.token = token.trim()
                    url = store.serverUrl
                    status = "Saved"
                }) { Text("Save") }
                OutlinedButton(onClick = {
                    val normalized = normalizeBaseUrl(url)
                    scope.launch {
                        status = "Testing…"
                        status = runCatching { Api({ normalized }, { token.trim() }).health() }
                            .fold({ "Connection OK" }, { "Failed: ${it.message}" })
                    }
                }) { Text("Test connection", color = CrewCyan) }
            }
            if (status.isNotEmpty()) {
                Text(status, color = if (status.startsWith("Failed")) Color(0xFFFF6B6B) else InkLight)
            }
            if (monitoring) {
                OutlinedButton(onClick = onStop) { Text("Disable monitoring", color = Color(0xFFFF6B6B)) }
            } else {
                Button(onClick = {
                    store.serverUrl = normalizeBaseUrl(url)
                    store.token = token.trim()
                    onStart()
                }) { Text("Enable monitoring") }
            }
            Text("Monitoring keeps a foreground connection so the phone notifies you when a session needs an answer.", color = Muted, fontSize = 12.sp)
        }
    }
}
