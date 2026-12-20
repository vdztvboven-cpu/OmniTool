package com.omnitool.app.terminal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnitool.app.ui.components.OmniTopBar
import com.omnitool.app.ui.components.copyToClipboard
import com.omnitool.app.ui.theme.OmniColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

data class TermEntry(
    val id: Long,
    val type: String, // CMD, OUT, ERR
    val text: String
)

private val quickCommands = listOf(
    "ip addr",
    "ip route",
    "getprop ro.product.model",
    "uname -a",
    "id",
    "cat /proc/cpuinfo | head -n 20",
    "df -h",
    "ls /dev/bus/usb",
    "ping -c 3 1.1.1.1",
    "cat /proc/net/arp"
)

@Composable
fun TerminalScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var cwd by remember { mutableStateOf(context.filesDir.absolutePath) }
    var commandInput by remember { mutableStateOf("") }
    var runningJob by remember { mutableStateOf<Job?>(null) }
    var currentProcess by remember { mutableStateOf<Process?>(null) }
    var nextId by remember { mutableLongStateOf(1L) }

    val history = remember { mutableStateListOf<String>() }
    var historyIdx by remember { mutableIntStateOf(-1) }
    val entries = remember {
        mutableStateListOf(
            TermEntry(0L, "OUT", "Android /bin/sh terminal ready.\nWorking directory: ${context.filesDir.absolutePath}")
        )
    }

    fun append(type: String, text: String) {
        entries.add(TermEntry(nextId++, type, text))
        if (entries.size > 400) entries.removeAt(0)
    }

    fun runCommand(rawCmd: String) {
        val cmd = rawCmd.trim()
        if (cmd.isEmpty()) return
        if (cmd == "clear") {
            entries.clear()
            commandInput = ""
            return
        }

        history.add(0, cmd)
        if (history.size > 50) history.removeAt(history.lastIndex)
        historyIdx = -1
        commandInput = ""
        append("CMD", "$ $cmd")

        // Handle cd locally so working directory persists
        if (cmd == "cd" || cmd.startsWith("cd ")) {
            val targetArg = cmd.removePrefix("cd").trim()
            val nextDir = if (targetArg.isEmpty()) context.filesDir
            else if (targetArg.startsWith("/")) File(targetArg)
            else File(cwd, targetArg).canonicalFile
            if (nextDir.exists() && nextDir.isDirectory) {
                cwd = nextDir.canonicalPath
                append("OUT", cwd)
            } else {
                append("ERR", "cd: directory not found: $targetArg")
            }
            return
        }

        runningJob?.cancel()
        runningJob = scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    val pb = ProcessBuilder("/system/bin/sh", "-c", cmd)
                        .directory(File(cwd))
                        .redirectErrorStream(true)
                    val proc = pb.start()
                    currentProcess = proc
                    val reader = BufferedReader(InputStreamReader(proc.inputStream))
                    val buf = StringBuilder()
                    var lineCount = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        val clean = line.replace(Regex("\u001B\\[[;\\d]*m"), "")
                        buf.appendLine(clean)
                        lineCount++
                        if (lineCount >= 20) {
                            val chunk = buf.toString().trimEnd()
                            buf.clear()
                            lineCount = 0
                            withContext(Dispatchers.Main) { append("OUT", chunk) }
                        }
                    }
                    if (buf.isNotEmpty()) {
                        val chunk = buf.toString().trimEnd()
                        withContext(Dispatchers.Main) { append("OUT", chunk) }
                    }
                    val exit = proc.waitFor()
                    if (exit != 0) {
                        withContext(Dispatchers.Main) { append("ERR", "[exit $exit]") }
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { append("ERR", "Error: ${e.message}") }
                } finally {
                    currentProcess = null
                }
            }
        }
    }

    LaunchedEffect(entries.size) {
        if (entries.isNotEmpty()) {
            listState.scrollToItem(entries.lastIndex)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try { currentProcess?.destroy() } catch (_: Exception) {}
            runningJob?.cancel()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OmniColors.Background)
    ) {
        OmniTopBar(
            title = "Terminal",
            subtitle = cwd,
            onBack = onBack,
            actions = {
                if (currentProcess != null) {
                    IconButton(onClick = {
                        try { currentProcess?.destroy() } catch (_: Exception) {}
                        runningJob?.cancel()
                    }) {
                        Icon(Icons.Default.Stop, "Stop", tint = OmniColors.AccentRed)
                    }
                }
                IconButton(onClick = {
                    val all = entries.joinToString("\n") { it.text }
                    copyToClipboard(context, "Terminal", all)
                }) {
                    Icon(Icons.Default.ContentCopy, "Kopieer", tint = OmniColors.TextPrimary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { entries.clear() }) {
                    Icon(Icons.Default.Delete, "Wis", tint = OmniColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Quick commands bar
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickCommands.forEach { qc ->
                    AssistChip(
                        onClick = { runCommand(qc) },
                        label = { Text(qc, fontSize = 11.sp, fontFamily = FontFamily.Monospace) }
                    )
                }
            }

            // Output buffer
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = OmniColors.Surface,
                border = BorderStroke(1.dp, OmniColors.Border)
            ) {
                SelectionContainer {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(entries, key = { it.id }) { e ->
                            val color = when (e.type) {
                                "CMD" -> OmniColors.TextPrimary
                                "ERR" -> OmniColors.AccentRed
                                else -> OmniColors.TextSecondary
                            }
                            Text(
                                text = e.text,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (e.type == "CMD") FontWeight.SemiBold else FontWeight.Normal,
                                color = color
                            )
                        }
                    }
                }
            }

            // History stepper + command input
            if (history.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(
                        onClick = {
                            if (historyIdx + 1 < history.size) {
                                historyIdx++
                                commandInput = history[historyIdx]
                            }
                        },
                        label = { Text("↑ Vorige", fontSize = 10.sp) }
                    )
                    AssistChip(
                        onClick = {
                            if (historyIdx > 0) {
                                historyIdx--
                                commandInput = history[historyIdx]
                            } else {
                                historyIdx = -1
                                commandInput = ""
                            }
                        },
                        label = { Text("↓ Volgende", fontSize = 10.sp) }
                    )
                    AssistChip(
                        onClick = { commandInput = "" },
                        label = { Text("Leeg", fontSize = 10.sp) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = commandInput,
                    onValueChange = { commandInput = it },
                    placeholder = { Text("Shell commando (bijv. ip addr)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { runCommand(commandInput) })
                )
                Button(
                    onClick = { runCommand(commandInput) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = OmniColors.Primary,
                        contentColor = OmniColors.OnPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Uitvoeren", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
