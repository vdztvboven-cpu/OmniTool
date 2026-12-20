package com.omnitool.app.nfc

import android.nfc.NfcAdapter
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnitool.app.ui.components.*
import com.omnitool.app.ui.theme.OmniColors
import com.omnitool.app.util.HexUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NfcStudioScreen(
    onBack: () -> Unit,
    onReaderModeToggle: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val nfcAdapter = remember { NfcAdapter.getDefaultAdapter(context) }
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Scan", "Editor", "APDU", "HCE")

    // Enable reader mode on Scan/Editor/APDU; disable on HCE so the phone acts as a card
    DisposableEffect(selectedTab) {
        val shouldRead = selectedTab != 3
        onReaderModeToggle(shouldRead)
        onDispose {
            onReaderModeToggle(false)
        }
    }

    val currentTag by NfcSessionManager.currentTag.collectAsState()
    val statusMessage by NfcSessionManager.statusMessage.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OmniColors.Background)
    ) {
        OmniTopBar(
            title = "NFC Studio",
            subtitle = when {
                nfcAdapter == null -> "Geen NFC-hardware gevonden"
                !nfcAdapter.isEnabled -> "NFC is uitgeschakeld in instellingen"
                selectedTab == 3 -> "HCE Kaart-emulatie modus"
                currentTag != null -> "${currentTag?.tagTypeLabel} · ${currentTag?.uidColon}"
                else -> "Reader modus actief — scan een tag"
            },
            onBack = onBack,
            actions = {
                if (nfcAdapter != null && nfcAdapter.isEnabled) {
                    StatusPill(
                        text = if (selectedTab == 3) "EMULATE" else "READER",
                        color = if (selectedTab == 3) OmniColors.AccentPurple else OmniColors.AccentGreen,
                        showDot = true,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                }
            }
        )

        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = OmniColors.Background,
            contentColor = OmniColors.Primary,
            indicator = { positions ->
                TabRowDefaults.SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(positions[selectedTab]),
                    color = OmniColors.Primary
                )
            }
        ) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = {
                        Text(
                            text = title,
                            fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Normal,
                            color = if (selectedTab == idx) OmniColors.Primary else OmniColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                )
            }
        }

        if (nfcAdapter == null) {
            Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                OmniCard(borderColor = OmniColors.AccentRed.copy(alpha = 0.5f)) {
                    Text("Dit toestel heeft geen NFC-chip.", color = OmniColors.AccentRed, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("Je kunt wel alvast opgeslagen dumps beheren en de hex-tools bekijken.", color = OmniColors.TextSecondary, fontSize = 13.sp)
                }
            }
            return@Column
        }

        when (selectedTab) {
            0 -> NfcScanTab(statusMessage = statusMessage, onJumpToApdu = { selectedTab = 2 })
            1 -> NfcEditorTab()
            2 -> NfcApduTab()
            3 -> NfcHceTab()
        }
    }
}

@Composable
private fun NfcScanTab(statusMessage: String, onJumpToApdu: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentTag by NfcSessionManager.currentTag.collectAsState()
    val rawBlocks by NfcSessionManager.rawBlocks.collectAsState()
    val customKeys by NfcSessionManager.customKeys.collectAsState()
    val savedDumps by NfcDumpStore.dumps.collectAsState()

    var dumping by remember { mutableStateOf(false) }
    var showKeyEditor by remember { mutableStateOf(false) }
    var dumpName by remember { mutableStateOf("") }
    var showSaveDialog by remember { mutableStateOf(false) }
    val dateFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

    if (showSaveDialog && currentTag != null) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            containerColor = OmniColors.SurfaceElevated,
            title = { Text("Dump opslaan", color = OmniColors.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = dumpName,
                    onValueChange = { dumpName = it },
                    label = { Text("Naam voor dump") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val tag = currentTag ?: return@Button
                    NfcDumpStore.saveDump(
                        SavedNfcDump(
                            name = dumpName.ifBlank { "${tag.tagTypeLabel} ${tag.uidHex.take(6)}" },
                            uidHex = tag.uidHex,
                            tagType = tag.tagTypeLabel,
                            blocks = rawBlocks,
                            ndefHex = tag.ndefRawHex
                        )
                    )
                    showSaveDialog = false
                    Toast.makeText(context, "Dump opgeslagen", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Opslaan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("Annuleren") }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OmniCard(borderColor = if (currentTag != null) OmniColors.AccentGreen.copy(alpha = 0.5f) else OmniColors.Primary.copy(alpha = 0.4f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (currentTag != null) Icons.Default.CheckCircle else Icons.Default.Nfc,
                        contentDescription = null,
                        tint = if (currentTag != null) OmniColors.AccentGreen else OmniColors.Primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (currentTag != null) currentTag!!.tagTypeLabel else "Wachten op NFC-tag...",
                            fontWeight = FontWeight.Bold,
                            color = OmniColors.TextPrimary
                        )
                        Text(statusMessage, fontSize = 12.sp, color = OmniColors.TextSecondary)
                    }
                }
            }
        }

        if (currentTag != null) {
            val tag = currentTag!!
            item {
                OmniCard {
                    SectionHeader("Tag Identificatie", Icons.Default.Fingerprint)
                    KeyValueRow("UID (Hex)", tag.uidColon, OmniColors.Primary) {
                        copyToClipboard(context, "UID", tag.uidHex)
                    }
                    KeyValueRow("UID (Dec LE)", tag.uidDecLe)
                    KeyValueRow("UID (Dec BE)", tag.uidDecBe)
                    tag.details.forEach { (k, v) ->
                        KeyValueRow(k, v)
                    }
                    if (tag.ndefMaxSize > 0) {
                        KeyValueRow("NDEF Grootte", "${tag.ndefMaxSize} bytes (${if (tag.ndefWritable) "Beschrijfbaar" else "Read-only"})")
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        tag.techs.forEach { tech ->
                            StatusPill(text = tech, color = OmniColors.AccentTeal)
                        }
                    }
                }
            }

            if (tag.ndefRecords.isNotEmpty()) {
                item {
                    OmniCard {
                        SectionHeader("NDEF Records (${tag.ndefRecords.size})", Icons.Default.DataObject)
                        tag.ndefRecords.forEachIndexed { idx, rec ->
                            if (idx > 0) HorizontalDivider(color = OmniColors.Border, modifier = Modifier.padding(vertical = 6.dp))
                            Text("Record #$idx · Type: ${rec.type}", fontSize = 11.sp, color = OmniColors.Primary, fontFamily = FontFamily.Monospace)
                            Text(rec.decodedText, fontSize = 13.sp, color = OmniColors.TextPrimary)
                            Text("Hex: ${rec.payloadHex}", fontSize = 10.sp, color = OmniColors.TextMuted, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                dumping = true
                                val res = withContext(Dispatchers.IO) { NfcSessionManager.readRawDump() }
                                dumping = false
                                res.onFailure {
                                    Toast.makeText(context, it.message ?: "Dump fout", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        enabled = !dumping,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = OmniColors.Primary, contentColor = OmniColors.OnPrimary)
                    ) {
                        if (dumping) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = OmniColors.OnPrimary)
                        } else {
                            Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (dumping) "Lezen..." else "Raw Dump", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = onJumpToApdu, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Terminal, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("APDU")
                    }
                }
            }

            item {
                OmniCard(borderColor = OmniColors.Border) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showKeyEditor = !showKeyEditor },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("MIFARE Key Dictionary (${customKeys.lines().count { it.trim().length >= 12 }} keys)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = OmniColors.TextPrimary)
                        Icon(if (showKeyEditor) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = OmniColors.TextSecondary)
                    }
                    if (showKeyEditor) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = customKeys,
                            onValueChange = { NfcSessionManager.setCustomKeys(it) },
                            label = { Text("12-hex keys (1 per regel)") },
                            modifier = Modifier.fillMaxWidth().height(130.dp),
                            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        )
                    }
                }
            }
        }

        if (rawBlocks.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionHeader("Raw Memory Dump (${rawBlocks.size} blocks/pages)", Icons.Default.Memory)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = {
                            val dumpText = rawBlocks.joinToString("\n") {
                                "S%02d B%03d: %s  %s".format(it.sector.coerceAtLeast(0), it.index, it.dataHex, it.note)
                            }
                            copyToClipboard(context, "NFC Dump", dumpText)
                        }) { Text("Kopieer", fontSize = 12.sp) }
                        Button(
                            onClick = {
                                dumpName = "${currentTag?.tagTypeLabel ?: "Tag"}_${currentTag?.uidHex?.take(6) ?: ""}"
                                showSaveDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) { Text("Opslaan", fontSize = 12.sp) }
                    }
                }
            }
            items(rawBlocks) { blk ->
                val ascii = HexUtils.hexToBytesOrNull(blk.dataHex)?.let { HexUtils.bytesToAscii(it) } ?: ""
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = if (blk.readable) OmniColors.Surface else OmniColors.AccentRed.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, if (blk.readable) OmniColors.Border else OmniColors.AccentRed.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (blk.sector >= 0) "S%02d · B%03d".format(blk.sector, blk.index) else "Page %03d".format(blk.index),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = OmniColors.Primary
                            )
                            Text(
                                text = if (blk.readable) blk.dataHex.chunked(2).joinToString(" ") else blk.dataHex,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium,
                                color = if (blk.readable) OmniColors.TextPrimary else OmniColors.AccentRed
                            )
                            if (blk.note.isNotBlank()) {
                                Text(blk.note, fontSize = 10.sp, color = OmniColors.AccentAmber)
                            }
                        }
                        if (ascii.isNotEmpty()) {
                            Text(
                                text = ascii,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = OmniColors.TextSecondary,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }
            }
        }

        if (savedDumps.isNotEmpty()) {
            item {
                SectionHeader("Opgeslagen Dumps (${savedDumps.size})", Icons.Default.Storage)
            }
            items(savedDumps, key = { it.id }) { dump ->
                OmniCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(dump.name, fontWeight = FontWeight.Bold, color = OmniColors.TextPrimary)
                            Text(
                                "${dump.tagType} · UID ${dump.uidHex} · ${dump.blocks.size} blocks",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = OmniColors.TextSecondary
                            )
                            Text(dateFmt.format(Date(dump.timestamp)), fontSize = 10.sp, color = OmniColors.TextMuted)
                        }
                        Row {
                            IconButton(onClick = {
                                val text = buildString {
                                    appendLine("Name: ${dump.name}")
                                    appendLine("Type: ${dump.tagType}")
                                    appendLine("UID: ${dump.uidHex}")
                                    dump.blocks.forEach { appendLine("B${it.index}: ${it.dataHex}") }
                                }
                                copyToClipboard(context, "Dump", text)
                            }) {
                                Icon(Icons.Default.ContentCopy, null, tint = OmniColors.Primary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { NfcDumpStore.deleteDump(dump.id) }) {
                                Icon(Icons.Default.Delete, null, tint = OmniColors.AccentRed, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NfcEditorTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentTag by NfcSessionManager.currentTag.collectAsState()
    val savedDumps by NfcDumpStore.dumps.collectAsState()

    var blockIndexText by remember { mutableStateOf("4") }
    var hexData by remember { mutableStateOf("4F4D4E49544F4F4C0000000000000000") }
    var keyHex by remember { mutableStateOf("FFFFFFFFFFFF") }
    var useKeyB by remember { mutableStateOf(false) }
    var allowTrailer by remember { mutableStateOf(false) }
    var writeStatus by remember { mutableStateOf("") }

    var ndefType by remember { mutableStateOf("TEXT") }
    var ndefPayload by remember { mutableStateOf("Hello from OmniTool!") }
    var ndefRawHex by remember { mutableStateOf("") }

    val parsedBytes = remember(hexData) { HexUtils.hexToBytesOrNull(hexData) }
    val asciiPreview = remember(parsedBytes) { parsedBytes?.let { HexUtils.bytesToAscii(it) } ?: "Ongeldige hex" }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OmniCard(borderColor = if (currentTag != null) OmniColors.AccentGreen.copy(alpha = 0.4f) else OmniColors.AccentAmber.copy(alpha = 0.4f)) {
                Text(
                    text = if (currentTag != null) "Doeltag gereed: ${currentTag!!.tagTypeLabel} (${currentTag!!.uidColon})"
                    else "Houd een beschrijfbare NFC-tag tegen je telefoon voordat je op Schrijven drukt.",
                    fontSize = 12.sp,
                    color = if (currentTag != null) OmniColors.AccentGreen else OmniColors.AccentAmber
                )
            }
        }

        if (writeStatus.isNotBlank()) {
            item {
                OmniCard(borderColor = OmniColors.Primary.copy(alpha = 0.5f), containerColor = OmniColors.SurfaceElevated) {
                    Text(writeStatus, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = OmniColors.Primary)
                }
            }
        }

        // Raw Block / Page Editor
        item {
            OmniCard {
                SectionHeader("Raw Block / Page Hex Editor", Icons.Default.Edit)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = blockIndexText,
                        onValueChange = { blockIndexText = it.filter { c -> c.isDigit() } },
                        label = { Text("Block/Page #") },
                        singleLine = true,
                        modifier = Modifier.weight(0.42f)
                    )
                    OutlinedTextField(
                        value = keyHex,
                        onValueChange = { keyHex = it.uppercase() },
                        label = { Text("MIFARE Key") },
                        singleLine = true,
                        modifier = Modifier.weight(0.58f),
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = hexData,
                    onValueChange = { hexData = it.uppercase() },
                    label = { Text("Hex Data (4B=8 hex NTAG, 16B=32 hex Classic)") },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Bytes: ${parsedBytes?.size ?: 0}  |  ASCII: $asciiPreview",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = OmniColors.TextSecondary
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = useKeyB, onCheckedChange = { useKeyB = it })
                        Text("Key B", fontSize = 12.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = allowTrailer, onCheckedChange = { allowTrailer = it })
                        Text("Trailer vrijgeven", fontSize = 12.sp, color = if (allowTrailer) OmniColors.AccentRed else OmniColors.TextSecondary)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = {
                        val idx = blockIndexText.toIntOrNull() ?: 4
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                NfcSessionManager.writeRawBlock(idx, hexData, keyHex, useKeyB, allowTrailer)
                            }
                            writeStatus = res.getOrElse { "Fout: ${it.message}" }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = OmniColors.Primary, contentColor = OmniColors.OnPrimary)
                ) {
                    Icon(Icons.Default.Upload, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Raw Block / Page schrijven", fontWeight = FontWeight.Bold)
                }
            }
        }

        // NDEF Builder & Writer
        item {
            OmniCard {
                SectionHeader("NDEF Builder & Writer", Icons.Default.Description)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("TEXT", "URL", "MIME").forEach { t ->
                        FilterChip(
                            selected = ndefType == t,
                            onClick = { ndefType = t },
                            label = { Text(t, fontSize = 12.sp) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = ndefPayload,
                    onValueChange = { ndefPayload = it },
                    label = { Text(if (ndefType == "URL") "URL (https://...)" else "Payload") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = ndefRawHex,
                    onValueChange = { ndefRawHex = it.uppercase() },
                    label = { Text("Optioneel: Raw NDEF Hex override") },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                NfcSessionManager.writeNdefMessage(ndefType, ndefPayload, ndefRawHex)
                            }
                            writeStatus = res.getOrElse { "Fout: ${it.message}" }
                            Toast.makeText(context, writeStatus, Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = OmniColors.Primary, contentColor = OmniColors.OnPrimary)
                ) {
                    Icon(Icons.Default.EditNote, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("NDEF schrijven / formatteren", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Clone saved dump
        if (savedDumps.isNotEmpty()) {
            item {
                OmniCard {
                    SectionHeader("Kloon opgeslagen dump naar huidige tag", Icons.Default.FileCopy)
                    savedDumps.forEach { dump ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(dump.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = OmniColors.TextPrimary)
                                Text("${dump.blocks.size} blocks · UID ${dump.uidHex}", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = OmniColors.TextSecondary)
                            }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        NfcSessionManager.cloneDumpToCurrentTag(dump, keyHex, useKeyB, allowTrailer)
                                    }
                                    writeStatus = res.getOrElse { "Kloon fout: ${it.message}" }
                                }
                            }) {
                                Text("Kloon", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NfcApduTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentTag by NfcSessionManager.currentTag.collectAsState()
    val log by NfcSessionManager.apduLog.collectAsState()

    var selectedTech by remember { mutableStateOf("IsoDep") }
    var cmdHex by remember { mutableStateOf("00A4040007D276000085010100") }

    val presets = listOf(
        "NDEF AID" to ("IsoDep" to "00A4040007D276000085010100"),
        "Select MF" to ("IsoDep" to "00A40000023F00"),
        "PPSE" to ("IsoDep" to "00A404000E325041592E5359532E444446303100"),
        "GET_VER (NTAG)" to ("NfcA" to "60"),
        "READ P0 (NTAG)" to ("NfcA" to "3000"),
        "GET_UID" to ("IsoDep" to "FFCA000000")
    )

    Column(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OmniCard {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("IsoDep", "NfcA", "NfcB", "NfcF", "NfcV").forEach { tech ->
                    val available = currentTag?.techs?.contains(tech) == true
                    FilterChip(
                        selected = selectedTech == tech,
                        onClick = { selectedTech = tech },
                        label = {
                            Text(
                                text = if (available) "$tech ●" else tech,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Snelle presets:", fontSize = 10.sp, color = OmniColors.TextMuted)
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presets.forEach { (label, pair) ->
                    AssistChip(
                        onClick = {
                            selectedTech = pair.first
                            cmdHex = pair.second
                        },
                        label = { Text(label, fontSize = 11.sp) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = cmdHex,
                onValueChange = { cmdHex = it.uppercase() },
                label = { Text("Raw Hex / APDU Command") },
                modifier = Modifier.fillMaxWidth(),
                textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp)
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                NfcSessionManager.sendRawTransceive(selectedTech, cmdHex)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = OmniColors.Primary, contentColor = OmniColors.OnPrimary)
                ) {
                    Icon(Icons.Default.Send, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Verzend TX", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = { NfcSessionManager.clearApduLog() }) {
                    Text("Wis log")
                }
            }
        }

        SectionHeader("TX / RX Console (${log.size})", Icons.Default.Terminal)

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(log) { entry ->
                OmniCard(
                    borderColor = if (entry.isError) OmniColors.AccentRed.copy(alpha = 0.5f) else OmniColors.Border,
                    containerColor = OmniColors.Surface
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${entry.timestamp} · ${entry.tech}", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = OmniColors.TextMuted)
                        if (entry.responseHex.isNotEmpty()) {
                            Text(
                                "Kopieer RX",
                                fontSize = 10.sp,
                                color = OmniColors.Primary,
                                modifier = Modifier.clickable { copyToClipboard(context, "RX Hex", entry.responseHex) }
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("TX > ${entry.commandHex}", fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = OmniColors.Primary)
                    if (entry.responseHex.isNotEmpty()) {
                        Text("RX < ${entry.responseHex}", fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = OmniColors.AccentGreen)
                    }
                    Text(entry.statusNote, fontSize = 11.sp, color = if (entry.isError) OmniColors.AccentRed else OmniColors.AccentAmber)
                }
            }
        }
    }
}

@Composable
private fun NfcHceTab() {
    val enabled by HceStateManager.enabled.collectAsState()
    val mode by HceStateManager.mode.collectAsState()
    val ndefType by HceStateManager.ndefType.collectAsState()
    val ndefPayload by HceStateManager.ndefPayload.collectAsState()
    val defaultResp by HceStateManager.defaultResponseHex.collectAsState()
    val rules by HceStateManager.rules.collectAsState()
    val logs by HceStateManager.logs.collectAsState()

    var newPrefix by remember { mutableStateOf("") }
    var newResp by remember { mutableStateOf("9000") }
    var newDesc by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OmniCard(borderColor = if (enabled) OmniColors.AccentGreen.copy(alpha = 0.6f) else OmniColors.Border) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("HCE Emulatie (Host Card Emulation)", fontWeight = FontWeight.Bold, color = OmniColors.TextPrimary)
                        Text(
                            if (enabled) "Actief! Houd je telefoon bij een andere NFC-lezer." else "Uitgeschakeld",
                            fontSize = 12.sp,
                            color = if (enabled) OmniColors.AccentGreen else OmniColors.TextSecondary
                        )
                    }
                    Switch(checked = enabled, onCheckedChange = { HceStateManager.setEnabled(it) })
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == HceMode.TYPE4_NDEF,
                        onClick = { HceStateManager.setMode(HceMode.TYPE4_NDEF) },
                        label = { Text("Type 4 NDEF Tag") }
                    )
                    FilterChip(
                        selected = mode == HceMode.CUSTOM_APDU,
                        onClick = { HceStateManager.setMode(HceMode.CUSTOM_APDU) },
                        label = { Text("Custom APDU") }
                    )
                }
            }
        }

        item {
            OmniCard(borderColor = OmniColors.AccentAmber.copy(alpha = 0.35f), containerColor = OmniColors.AccentAmber.copy(alpha = 0.06f)) {
                Text(
                    "Android-beperking zonder root: HCE emuleert ISO-DEP / Type 4 Tag en custom AID's (D2760000850101, F04F4D4E49544F4F4C, F0010203040506). Willekeurige hardware-UID spoofing of raw MIFARE Classic-emulatie vereist root/custom firmware.",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = OmniColors.TextSecondary
                )
            }
        }

        if (mode == HceMode.TYPE4_NDEF) {
            item {
                OmniCard {
                    SectionHeader("Geëmuleerde NDEF Tag", Icons.Default.Nfc)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("URL", "TEXT").forEach { t ->
                            FilterChip(
                                selected = ndefType == t,
                                onClick = { HceStateManager.updateNdef(t, ndefPayload) },
                                label = { Text(t) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = ndefPayload,
                        onValueChange = { HceStateManager.updateNdef(ndefType, it) },
                        label = { Text(if (ndefType == "URL") "URL om uit te zenden" else "Tekst om uit te zenden") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
            item {
                OmniCard {
                    SectionHeader("Custom APDU Rules (${rules.size})", Icons.Default.Rule)
                    OutlinedTextField(
                        value = defaultResp,
                        onValueChange = { HceStateManager.setDefaultResponse(it.uppercase()) },
                        label = { Text("Fallback response hex (bijv. 6A82)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace)
                    )
                    Spacer(Modifier.height(8.dp))
                    rules.forEach { r ->
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = OmniColors.SurfaceElevated
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("IF: ${r.matchPrefixHex}*", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OmniColors.Primary)
                                    Text("TX: ${r.responseHex}", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OmniColors.AccentGreen)
                                    if (r.description.isNotBlank()) Text(r.description, fontSize = 10.sp, color = OmniColors.TextMuted)
                                }
                                IconButton(onClick = { HceStateManager.removeRule(r.id) }) {
                                    Icon(Icons.Default.Delete, null, tint = OmniColors.AccentRed, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = OmniColors.Border, modifier = Modifier.padding(vertical = 8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = newPrefix,
                            onValueChange = { newPrefix = it.uppercase() },
                            label = { Text("Match prefix") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        )
                        OutlinedTextField(
                            value = newResp,
                            onValueChange = { newResp = it.uppercase() },
                            label = { Text("Response") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newDesc,
                            onValueChange = { newDesc = it },
                            label = { Text("Omschrijving") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        Button(onClick = {
                            HceStateManager.addRule(newPrefix, newResp, newDesc)
                            newPrefix = ""
                            newDesc = ""
                        }) {
                            Text("Toevoegen")
                        }
                    }
                }
            }
        }

        item {
            SectionHeader("Live HCE APDU Log (${logs.size})", Icons.Default.Terminal) {
                TextButton(onClick = { HceStateManager.clearLogs() }) { Text("Wis", fontSize = 12.sp) }
            }
        }

        if (logs.isEmpty()) {
            item {
                OmniCard {
                    Text("Nog geen APDU's ontvangen. Zet HCE aan en houd je telefoon tegen een NFC-lezer.", fontSize = 12.sp, color = OmniColors.TextMuted)
                }
            }
        } else {
            items(logs) { entry ->
                val color = when (entry.direction) {
                    "RX" -> OmniColors.Primary
                    "TX" -> OmniColors.AccentGreen
                    else -> OmniColors.AccentAmber
                }
                OmniCard {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("${entry.timestamp} · ${entry.direction}", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = color)
                        Text(entry.note, fontSize = 10.sp, color = OmniColors.TextSecondary)
                    }
                    if (entry.hex.isNotEmpty()) {
                        Text(entry.hex, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = OmniColors.TextPrimary)
                    }
                }
            }
        }
    }
}
