package com.omnitool.app.wifi

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnitool.app.ui.components.*
import com.omnitool.app.ui.theme.OmniColors
import com.omnitool.app.util.PermissionUtils
import kotlinx.coroutines.delay

data class WifiNetworkInfo(
    val ssid: String,
    val bssid: String,
    val rssi: Int,
    val freqMhz: Int,
    val channel: Int,
    val band: String,
    val widthMhz: Int,
    val security: String,
    val standard: String,
    val capabilities: String
)

@SuppressLint("MissingPermission")
@Composable
fun WifiAnalyzerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val wifiManager = remember { context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager }
    val requiredPerms = remember { PermissionUtils.requiredWifiPermissions() }
    var hasPerms by remember { mutableStateOf(PermissionUtils.hasAllPermissions(context, requiredPerms)) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPerms = PermissionUtils.hasAllPermissions(context, requiredPerms)
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedBand by remember { mutableStateOf("ALL") }
    var spectrumBand by remember { mutableStateOf("2.4G") }
    var networks by remember { mutableStateOf<List<WifiNetworkInfo>>(emptyList()) }
    var connectedInfo by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var rssiHistory by remember { mutableStateOf<List<Int>>(emptyList()) }
    var scanCount by remember { mutableIntStateOf(0) }
    var expandedBssid by remember { mutableStateOf<String?>(null) }

    fun refreshResults() {
        if (!hasPerms) return
        try {
            val list = wifiManager.scanResults.map { it.toInfo() }.sortedByDescending { it.rssi }
            networks = list
            scanCount++
        } catch (_: Exception) {
        }
        try {
            val ci = wifiManager.connectionInfo
            val dhcp = wifiManager.dhcpInfo
            @Suppress("DEPRECATION")
            val ipStr = if (dhcp != null && dhcp.ipAddress != 0) Formatter.formatIpAddress(dhcp.ipAddress) else "-"
            @Suppress("DEPRECATION")
            val gwStr = if (dhcp != null && dhcp.gateway != 0) Formatter.formatIpAddress(dhcp.gateway) else "-"
            @Suppress("DEPRECATION")
            val dnsStr = if (dhcp != null && dhcp.dns1 != 0) Formatter.formatIpAddress(dhcp.dns1) else "-"
            if (ci != null && ci.rssi > -120) {
                connectedInfo = listOf(
                    "SSID" to (ci.ssid?.trim('"') ?: "-"),
                    "BSSID" to (ci.bssid ?: "-"),
                    "Signaal" to "${ci.rssi} dBm (${freqToChannel(ci.frequency)} ch · ${ci.frequency} MHz)",
                    "Link Speed" to "${ci.linkSpeed} Mbps",
                    "IP / Gateway" to "$ipStr / $gwStr",
                    "DNS" to dnsStr
                )
                rssiHistory = (rssiHistory + ci.rssi).takeLast(60)
            }
        } catch (_: Exception) {
        }
    }

    DisposableEffect(hasPerms) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                refreshResults()
            }
        }
        context.registerReceiver(receiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION))
        refreshResults()
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {
            }
        }
    }

    LaunchedEffect(hasPerms) {
        while (hasPerms) {
            try {
                @Suppress("DEPRECATION")
                wifiManager.startScan()
            } catch (_: Exception) {
            }
            refreshResults()
            delay(3000)
        }
    }

    val filteredNetworks = remember(networks, selectedBand) {
        if (selectedBand == "ALL") networks else networks.filter { it.band == selectedBand }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(OmniColors.Background)
    ) {
        OmniTopBar(
            title = "WiFi Analyzer",
            subtitle = "${networks.size} netwerken · scan #$scanCount",
            onBack = onBack,
            actions = {
                IconButton(onClick = {
                    try {
                        @Suppress("DEPRECATION")
                        wifiManager.startScan()
                    } catch (_: Exception) {
                    }
                    refreshResults()
                }) {
                    Icon(Icons.Default.Refresh, "Scan", tint = OmniColors.Primary)
                }
            }
        )

        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = OmniColors.Background,
            indicator = { pos ->
                TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(pos[selectedTab]), color = OmniColors.AccentGreen)
            }
        ) {
            listOf("Netwerken", "Kanalen", "Signaal").forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = {
                        Text(
                            title,
                            fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Normal,
                            color = if (selectedTab == idx) OmniColors.AccentGreen else OmniColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                )
            }
        }

        if (!hasPerms) {
            Box(Modifier.padding(14.dp)) {
                PermissionBanner(
                    title = "Locatie / WiFi toestemming vereist",
                    description = "Android vereist locatietoegang om nabije WiFi-accesspoints en kanalen te scannen.",
                    onRequest = { permLauncher.launch(requiredPerms) }
                )
            }
        }

        when (selectedTab) {
            0 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (connectedInfo.isNotEmpty()) {
                        item {
                            OmniCard(borderColor = OmniColors.AccentGreen.copy(alpha = 0.45f)) {
                                SectionHeader("Verbonden Netwerk", Icons.Default.Wifi)
                                connectedInfo.forEach { (k, v) -> KeyValueRow(k, v) }
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("ALL", "2.4G", "5G", "6G").forEach { band ->
                                val count = if (band == "ALL") networks.size else networks.count { it.band == band }
                                FilterChip(
                                    selected = selectedBand == band,
                                    onClick = { selectedBand = band },
                                    label = { Text("$band ($count)", fontSize = 12.sp) }
                                )
                            }
                        }
                    }

                    if (filteredNetworks.isEmpty()) {
                        item {
                            OmniCard {
                                Text("Nog geen WiFi-netwerken gevonden. Controleer of WiFi & Locatie aanstaan.", color = OmniColors.TextSecondary, fontSize = 13.sp)
                            }
                        }
                    }

                    items(filteredNetworks, key = { it.bssid }) { net ->
                        val expanded = expandedBssid == net.bssid
                        OmniCard(
                            modifier = Modifier.clickable { expandedBssid = if (expanded) null else net.bssid },
                            borderColor = if (expanded) OmniColors.Primary.copy(alpha = 0.55f) else OmniColors.Border
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = net.ssid.ifBlank { "<Verborgen SSID>" },
                                        fontWeight = FontWeight.Bold,
                                        color = if (net.ssid.isBlank()) OmniColors.TextMuted else OmniColors.TextPrimary,
                                        fontSize = 15.sp
                                    )
                                    Text(
                                        text = "${net.bssid} · CH ${net.channel} (${net.band}, ${net.widthMhz}MHz)",
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = OmniColors.TextSecondary
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "${net.rssi} dBm",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = OmniColors.signalColor(net.rssi)
                                    )
                                    Text(
                                        text = "${rssiToPercent(net.rssi)}%",
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = OmniColors.TextMuted
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            SignalStrengthBar(rssi = net.rssi, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill(net.security, if (net.security == "OPEN") OmniColors.AccentRed else OmniColors.Primary)
                                StatusPill(net.standard, OmniColors.AccentTeal)
                                StatusPill("${net.freqMhz} MHz", OmniColors.TextSecondary)
                            }
                            if (expanded) {
                                HorizontalDivider(color = OmniColors.Border, modifier = Modifier.padding(vertical = 8.dp))
                                KeyValueRow("Capabilities", net.capabilities)
                                KeyValueRow("Channel Width", "${net.widthMhz} MHz")
                            }
                        }
                    }
                }
            }

            1 -> {
                val bandNetworks = networks.filter { it.band == spectrumBand }
                val recommendation = remember(bandNetworks, spectrumBand) { computeBestChannel(bandNetworks, spectrumBand) }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("2.4G", "5G", "6G").forEach { b ->
                                FilterChip(
                                    selected = spectrumBand == b,
                                    onClick = { spectrumBand = b },
                                    label = { Text("$b (${networks.count { it.band == b }})") }
                                )
                            }
                        }
                    }

                    item {
                        OmniCard(borderColor = OmniColors.AccentGreen.copy(alpha = 0.4f)) {
                            SectionHeader("Kanaal Spectrum ($spectrumBand)", Icons.Default.GraphicEq)
                            ChannelSpectrumChart(
                                networks = bandNetworks,
                                band = spectrumBand,
                                modifier = Modifier.fillMaxWidth().height(230.dp)
                            )
                        }
                    }

                    item {
                        OmniCard {
                            SectionHeader("Aanbevolen Kanaal", Icons.Default.Recommend)
                            Text(
                                text = "Beste kanaal voor $spectrumBand: Kanaal ${recommendation.first}",
                                fontWeight = FontWeight.Bold,
                                color = OmniColors.AccentGreen,
                                fontSize = 15.sp
                            )
                            Text(
                                text = recommendation.second,
                                fontSize = 12.sp,
                                color = OmniColors.TextSecondary
                            )
                        }
                    }

                    items(bandNetworks.take(15)) { net ->
                        OmniCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(net.ssid.ifBlank { "<Verborgen>" }, fontWeight = FontWeight.SemiBold, color = OmniColors.TextPrimary, fontSize = 13.sp)
                                Text("CH ${net.channel} · ${net.widthMhz}MHz · ${net.rssi} dBm", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OmniColors.signalColor(net.rssi))
                            }
                        }
                    }
                }
            }

            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        OmniCard {
                            SectionHeader("Live Signaalsterkte (laatste 60 metingen)", Icons.Default.ShowChart)
                            if (rssiHistory.size < 2) {
                                Text("Gegevens verzamelen...", fontSize = 12.sp, color = OmniColors.TextMuted, modifier = Modifier.padding(vertical = 32.dp))
                            } else {
                                RssiLineChart(
                                    values = rssiHistory,
                                    modifier = Modifier.fillMaxWidth().height(210.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Min: ${rssiHistory.minOrNull()} dBm", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OmniColors.AccentAmber)
                                    Text("Nu: ${rssiHistory.last()} dBm", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OmniColors.AccentGreen)
                                    Text("Max: ${rssiHistory.maxOrNull()} dBm", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OmniColors.Primary)
                                }
                            }
                        }
                    }
                    if (connectedInfo.isNotEmpty()) {
                        item {
                            OmniCard {
                                SectionHeader("Verbindingsdetails", Icons.Default.Info)
                                connectedInfo.forEach { (k, v) -> KeyValueRow(k, v) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelSpectrumChart(networks: List<WifiNetworkInfo>, band: String, modifier: Modifier) {
    val channels = when (band) {
        "2.4G" -> (1..14).toList()
        "5G" -> listOf(36, 40, 44, 48, 52, 56, 60, 64, 100, 104, 108, 112, 116, 120, 124, 128, 132, 136, 140, 149, 153, 157, 161, 165)
        else -> listOf(1, 5, 9, 13, 17, 21, 25, 29, 33, 37, 45, 53, 61, 69, 77, 85, 93)
    }
    val minCh = channels.first().toFloat() - 2f
    val maxCh = channels.last().toFloat() + 2f
    val minDb = -100f
    val maxDb = -30f

    val apPalette = listOf(
        OmniColors.Primary,
        OmniColors.TextSecondary,
        OmniColors.AccentGreen,
        OmniColors.AccentAmber,
        OmniColors.TextMuted,
        OmniColors.AccentRed
    )
    val gridColor = OmniColors.Border
    val axisColor = OmniColors.TextMuted

    Column {
        Canvas(modifier = modifier) {
            val w = size.width
            val h = size.height
            val bottom = h - 22f
            val chartH = bottom - 12f

            // Horizontal dBm grid
            listOf(-40, -60, -80, -100).forEach { db ->
                val y = bottom - ((db - minDb) / (maxDb - minDb)) * chartH
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
            }

            // Draw bell/trapezoid curve per AP
            networks.forEachIndexed { idx, net ->
                val color = apPalette[idx % apPalette.size]
                val halfSpan = when (band) {
                    "2.4G" -> if (net.widthMhz >= 40) 4f else 2f
                    else -> (net.widthMhz / 10f).coerceAtLeast(2f)
                }
                val ch = net.channel.toFloat()
                val xL = ((ch - halfSpan - minCh) / (maxCh - minCh)) * w
                val xR = ((ch + halfSpan - minCh) / (maxCh - minCh)) * w
                val xTopL = ((ch - halfSpan * 0.5f - minCh) / (maxCh - minCh)) * w
                val xTopR = ((ch + halfSpan * 0.5f - minCh) / (maxCh - minCh)) * w
                val yTop = bottom - (((net.rssi.toFloat() - minDb) / (maxDb - minDb)).coerceIn(0.05f, 1f)) * chartH

                val strokePath = Path().apply {
                    moveTo(xL, bottom)
                    lineTo(xTopL, yTop)
                    lineTo(xTopR, yTop)
                    lineTo(xR, bottom)
                }
                val fillPath = Path().apply {
                    addPath(strokePath)
                    close()
                }
                drawPath(fillPath, color = color.copy(alpha = 0.12f))
                drawPath(strokePath, color = color, style = Stroke(width = 2.5f))
            }
            drawLine(axisColor, Offset(0f, bottom), Offset(w, bottom), strokeWidth = 1.5f)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val step = (channels.size / 6).coerceAtLeast(1)
            channels.filterIndexed { i, _ -> i % step == 0 || i == channels.lastIndex }.forEach { ch ->
                Text("CH$ch", fontSize = 9.sp, fontFamily = FontFamily.Monospace, color = OmniColors.TextMuted)
            }
        }
    }
}

@Composable
private fun RssiLineChart(values: List<Int>, modifier: Modifier) {
    val gridColor = OmniColors.Border
    val lineColor = OmniColors.Primary
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val minDb = -100f
        val maxDb = -30f

        listOf(-40, -60, -80).forEach { db ->
            val y = h - ((db - minDb) / (maxDb - minDb)) * h
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }

        val path = Path()
        values.forEachIndexed { idx, v ->
            val x = (idx.toFloat() / (values.size - 1).coerceAtLeast(1)) * w
            val y = h - (((v.toFloat() - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)) * h
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = lineColor, style = Stroke(width = 4f))
    }
}

private fun ScanResult.toInfo(): WifiNetworkInfo {
    val freq = frequency
    val band = when {
        freq in 2400..2500 -> "2.4G"
        freq in 4900..5900 -> "5G"
        freq >= 5925 -> "6G"
        else -> "?"
    }
    val width = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        when (channelWidth) {
            ScanResult.CHANNEL_WIDTH_20MHZ -> 20
            ScanResult.CHANNEL_WIDTH_40MHZ -> 40
            ScanResult.CHANNEL_WIDTH_80MHZ -> 80
            ScanResult.CHANNEL_WIDTH_160MHZ -> 160
            else -> 20
        }
    } else 20

    val caps = capabilities ?: ""
    val security = when {
        caps.contains("SAE") -> "WPA3"
        caps.contains("WPA2") -> "WPA2"
        caps.contains("WPA") -> "WPA"
        caps.contains("OWE") -> "OWE"
        caps.contains("WEP") -> "WEP"
        else -> "OPEN"
    }

    val standard = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        when (wifiStandard) {
            ScanResult.WIFI_STANDARD_11BE -> "WiFi 7"
            ScanResult.WIFI_STANDARD_11AX -> "WiFi 6"
            ScanResult.WIFI_STANDARD_11AC -> "WiFi 5"
            ScanResult.WIFI_STANDARD_11N -> "WiFi 4"
            else -> "Legacy"
        }
    } else "802.11"

    @Suppress("DEPRECATION")
    val ssidText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        wifiSsid?.toString()?.trim('"') ?: SSID.orEmpty()
    } else {
        SSID.orEmpty()
    }

    return WifiNetworkInfo(
        ssid = ssidText,
        bssid = BSSID.orEmpty(),
        rssi = level,
        freqMhz = freq,
        channel = freqToChannel(freq),
        band = band,
        widthMhz = width,
        security = security,
        standard = standard,
        capabilities = caps
    )
}

private fun freqToChannel(freq: Int): Int = when {
    freq == 2484 -> 14
    freq in 2412..2472 -> (freq - 2407) / 5
    freq in 5170..5825 -> (freq - 5000) / 5
    freq in 5955..7115 -> (freq - 5950) / 5
    else -> 0
}

private fun rssiToPercent(rssi: Int): Int = ((rssi + 100) * 2).coerceIn(0, 100)

private fun computeBestChannel(nets: List<WifiNetworkInfo>, band: String): Pair<Int, String> {
    val candidates = when (band) {
        "2.4G" -> listOf(1, 6, 11)
        "5G" -> listOf(36, 40, 44, 48, 149, 153, 157, 161)
        else -> listOf(1, 5, 17, 33, 49, 65)
    }
    val scores = candidates.associateWith { ch ->
        nets.sumOf { n ->
            val dist = kotlin.math.abs(n.channel - ch)
            when {
                band == "2.4G" && dist <= 4 -> (100 + n.rssi).coerceAtLeast(1) * (5 - dist)
                dist == 0 -> (100 + n.rssi).coerceAtLeast(1) * 5
                dist <= 2 -> (100 + n.rssi).coerceAtLeast(1)
                else -> 0
            }
        }
    }
    val best = scores.minByOrNull { it.value } ?: return candidates.first() to "Geen interferentie gemeten."
    return best.key to "Laagste gemeten drukte-score (${best.value}) op basis van ${nets.size} zichtbare AP's."
}
