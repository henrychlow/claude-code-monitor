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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
    val cs = MaterialTheme.colorScheme
    var url by remember { mutableStateOf(store.serverUrl) }
    var token by remember { mutableStateOf(store.token) }
    var showToken by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = cs.onSurface,
        unfocusedTextColor = cs.onSurface,
        focusedBorderColor = cs.primary,
        unfocusedBorderColor = cs.outline,
        focusedLabelColor = cs.onSurfaceVariant,
        unfocusedLabelColor = cs.onSurfaceVariant,
        cursorColor = cs.primary,
        focusedContainerColor = cs.surface,
        unfocusedContainerColor = cs.surface,
    )

    Scaffold(
        containerColor = cs.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background, titleContentColor = cs.onSurface),
                title = { Text("Settings", fontWeight = FontWeight.SemiBold) },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back", color = cs.onSurfaceVariant) } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).navigationBarsPadding().padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionLabel("Theme")
            for (t in AppTheme.entries) {
                val selected = theme == t
                Row(
                    Modifier.fillMaxWidth().clickable { onTheme(t) }.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = { onTheme(t) },
                        colors = RadioButtonDefaults.colors(selectedColor = cs.primary, unselectedColor = cs.outline),
                    )
                    Column(Modifier.padding(start = 4.dp)) {
                        Text(t.label, color = cs.onSurface, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                        Text(t.blurb, color = cs.onSurfaceVariant, fontSize = 11.sp)
                    }
                }
            }

            SectionLabel("Server")
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("Server URL") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors,
            )
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text("Token (from ~/.claude-office/token)") },
                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = { TextButton(onClick = { showToken = !showToken }) { Text(if (showToken) "Hide" else "Show", color = cs.primary) } },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = fieldColors,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        store.serverUrl = normalizeBaseUrl(url)
                        store.token = token.trim()
                        url = store.serverUrl
                        status = "Saved"
                    },
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Save") }
                OutlinedButton(
                    onClick = {
                        val normalized = normalizeBaseUrl(url)
                        scope.launch {
                            status = "Testing…"
                            status = runCatching { Api({ normalized }, { token.trim() }).health() }
                                .fold({ "Connection OK" }, { "Failed: ${it.message}" })
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Test connection", color = cs.primary) }
            }
            if (status.isNotEmpty()) {
                Text(status, color = if (status.startsWith("Failed")) cs.error else cs.onSurfaceVariant, fontSize = 12.sp)
            }
            if (monitoring) {
                OutlinedButton(onClick = onStop, shape = RoundedCornerShape(12.dp)) {
                    Text("Disable monitoring", color = cs.error)
                }
            } else {
                Button(
                    onClick = {
                        store.serverUrl = normalizeBaseUrl(url)
                        store.token = token.trim()
                        onStart()
                    },
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Enable monitoring") }
            }
            Text(
                "Monitoring keeps a foreground connection so the phone notifies you when a session needs an answer.",
                color = cs.onSurfaceVariant,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        modifier = Modifier.padding(top = 6.dp),
    )
}
