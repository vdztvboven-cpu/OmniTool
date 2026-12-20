package com.omnitool.app.network

import android.content.Context
import android.net.wifi.WifiManager
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.ScrollableTabRow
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
import kotlinx.coroutines.*
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.*
import java.util.concurrent.atomic.AtomicInteger

data class LanHost(val ip: String, val hostname: String, val openPorts: List<Int>, val rttMs: Long)
data class PortResult(val port: Int, val service: String, val banner: String)

@Composable
fun NetworkToolkitScreen(onBack: () -> Unit) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("LAN Scan", "Ping/Trace", "DNS", "Ports", "WoL", "Subnet")

    Column(modifier = Modifier.fillMaxSize().background(OmniColors.Background)) {
        OmniTopBar(
            title = "Netwerk Toolkit",
            subtitle = "LAN, Ping, Traceroute, DNS, Ports, WoL & Subnet",
            onBack = onBack
        )
        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            containerColor = OmniColors.Background,
            edgePadding = 12.dp,
            indicator = { pos ->
                TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(pos[selectedTab]), color = OmniColors.AccentPurple)
            }
        ) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = {
                        Text(
                            title,
                            fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Normal,
                            color = if (selectedTab == idx) OmniColors.AccentPurple else OmniColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                )
            }
        }

        when (selectedTab) {
            0 -> LanScannerTab()
            1 -> PingTracerouteTab()
            2 -> DnsLookupTab()
            3 -> PortScannerTab()
            4 -> WakeOnLanTab()
            5 -> SubnetCalcTab()
        }
    }
}

@Composable
private fun LanScannerTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val defaultSubnet = remember { detectSubnetPrefix(context) ?: "192.168.1" }
    var subnetPrefix by remember { mutableStateOf(defaultSubnet) }
    var scanning by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    val hosts = remember { mutableStateListOf<LanHost>() }
    var job by remember { mutableStateOf<Job?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OmniCard {
                SectionHeader("LAN Scanner (/24)", Icons.Default.Lan)
                OutlinedTextField(
                    value = subnetPrefix,
                    onValueChange = { subnetPrefix = it.trim() },
                    label = { Text("Subnet prefix (bijv. 192.168.1)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (scanning) {
                                job?.cancel()
                                scanning = false
                            } else {
                                hosts.clear()
                                progress = 0f
                                scanning = true
                                job = scope.launch {
                                    val done = AtomicInteger(0)
                                    val probePorts = listOf(22, 80, 443, 445, 554, 8080, 9100)
                                    withContext(Dispatchers.IO) {
                                        (1..254).chunked(24).forEach { chunk ->
                                            val jobs = chunk.map { lastOctet ->
                                                async {
                                                    val ip = "$subnetPrefix.$lastOctet"
                                                    val start = System.currentTimeMillis()
                                                    var reachable = false
                                                    val open = mutableListOf<Int>()
                                                    try {
                                                        val addr = InetAddress.getByName(ip)
                                                        if (addr.isReachable(350)) reachable = true
                                                    } catch (_: Exception) {
                                                    }
                                                    for (p in probePorts) {
                                                        if (isTcpPortOpen(ip, p, 180)) {
                                                            reachable = true
                                                            open.add(p)
                                                        }
                                                    }
                                                    val rtt = System.currentTimeMillis() - start
                                                    if (reachable) {
                                                        val hostName = try {
                                                            InetAddress.getByName(ip).canonicalHostName.takeIf { it != ip } ?: ""
                                                        } catch (_: Exception) { "" }
                                                        withContext(Dispatchers.Main) {
                                                            hosts.add(LanHost(ip, hostName, open, rtt))
                                                            hosts.sortBy { it.ip.substringAfterLast('.').toIntOrNull() ?: 0 }
                                                        }
                                                    }
                                                    val pVal = done.incrementAndGet() / 254f
                                                    withContext(Dispatchers.Main) { progress = pVal }
                                                }
                                            }
                                            jobs.awaitAll()
                                        }
                                    }
                                    scanning = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (scanning) OmniColors.AccentRed else OmniColors.Primary,
                            contentColor = if (scanning) Color.White else OmniColors.OnPrimary
                        )
                    ) {
                        Text(if (scanning) "Stop Scan" else "Start LAN Scan", fontWeight = FontWeight.Bold)
                    }
                }
                if (scanning) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Text("${(progress * 100).toInt()}% gescand · ${hosts.size} actief", fontSize = 11.sp, color = OmniColors.TextSecondary)
                }
            }
        }

        items(hosts, key = { it.ip }) { h ->
            OmniCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(h.ip, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = OmniColors.Primary)
                        if (h.hostname.isNotBlank()) Text(h.hostname, fontSize = 12.sp, color = OmniColors.TextSecondary)
                    }
                    Text("${h.rttMs} ms", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OmniColors.AccentGreen)
                }
                if (h.openPorts.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        h.openPorts.forEach { StatusPill("$it", OmniColors.AccentTeal) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PingTracerouteTab() {
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf("1.1.1.1") }
    var countText by remember { mutableStateOf("4") }
    var running by remember { mutableStateOf(false) }
    var output by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OmniCard {
                SectionHeader("Ping & Traceroute", Icons.Default.NetworkPing)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = target,
                        onValueChange = { target = it.trim() },
                        label = { Text("Host / IP") },
                        singleLine = true,
                        modifier = Modifier.weight(0.7f)
                    )
                    OutlinedTextField(
                        value = countText,
                        onValueChange = { countText = it.filter { c -> c.isDigit() } },
                        label = { Text("Aantal") },
                        singleLine = true,
                        modifier = Modifier.weight(0.3f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            running = true
                            output = "Ping starten naar $target...\n"
                            val count = (countText.toIntOrNull() ?: 4).coerceIn(1, 20)
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { runPing(target, count) }
                                output = res
                                running = false
                            }
                        },
                        enabled = !running,
                        modifier = Modifier.weight(1f)
                    ) { Text("Ping") }
                    OutlinedButton(
                        onClick = {
                            running = true
                            output = "Traceroute starten naar $target...\n"
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    val sb = StringBuilder("Traceroute naar $target (max 15 hops):\n")
                                    for (ttl in 1..15) {
                                        val line = runSingleHop(target, ttl)
                                        sb.append("%2d  %s\n".format(ttl, line))
                                        val snap = sb.toString()
                                        withContext(Dispatchers.Main) { output = snap }
                                        if (line.contains("bytes from") && !line.contains("Time to live exceeded", ignoreCase = true)) {
                                            break
                                        }
                                    }
                                }
                                running = false
                            }
                        },
                        enabled = !running,
                        modifier = Modifier.weight(1f)
                    ) { Text("Traceroute") }
                }
            }
        }
        if (output.isNotBlank()) {
            item {
                OmniCard {
                    Text(output, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OmniColors.AccentGreen, lineHeight = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun DnsLookupTab() {
    val scope = rememberCoroutineScope()
    var domain by remember { mutableStateOf("google.com") }
    var recordType by remember { mutableStateOf("ALL") }
    var resultText by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OmniCard {
                SectionHeader("DNS Lookup", Icons.Default.Dns)
                OutlinedTextField(
                    value = domain,
                    onValueChange = { domain = it.trim() },
                    label = { Text("Domeinnaam of IP (PTR)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("ALL", "A", "AAAA", "MX", "TXT").forEach { t ->
                        FilterChip(selected = recordType == t, onClick = { recordType = t }, label = { Text(t, fontSize = 11.sp) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = {
                        loading = true
                        scope.launch {
                            resultText = withContext(Dispatchers.IO) { queryDns(domain, recordType) }
                            loading = false
                        }
                    },
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (loading) "Opzoeken..." else "DNS Query uitvoeren") }
            }
        }
        if (resultText.isNotBlank()) {
            item {
                OmniCard {
                    Text(resultText, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = OmniColors.TextPrimary, lineHeight = 17.sp)
                }
            }
        }
    }
}

@Composable
private fun PortScannerTab() {
    val scope = rememberCoroutineScope()
    var host by remember { mutableStateOf("192.168.1.1") }
    var portSpec by remember { mutableStateOf("21,22,23,53,80,443,445,554,3389,8080,8443") }
    var scanning by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val results = remember { mutableStateListOf<PortResult>() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OmniCard {
                SectionHeader("TCP Port Scanner", Icons.Default.Security)
                OutlinedTextField(value = host, onValueChange = { host = it.trim() }, label = { Text("Host / IP") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = portSpec, onValueChange = { portSpec = it }, label = { Text("Poorten (bijv. 22,80,443 of 1-1024)") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(onClick = { portSpec = "21,22,23,25,53,80,110,139,143,443,445,3306,3389,8080" }, label = { Text("Common", fontSize = 11.sp) })
                    AssistChip(onClick = { portSpec = "80,443,8000,8080,8443,8888,9000" }, label = { Text("Web", fontSize = 11.sp) })
                    AssistChip(onClick = { portSpec = "554,1883,5683,8123,8883,9100" }, label = { Text("IoT", fontSize = 11.sp) })
                }
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = {
                        val ports = parsePorts(portSpec).take(1024)
                        results.clear()
                        scanning = true
                        status = "Scannen van ${ports.size} poorten op $host..."
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                ports.chunked(32).forEach { chunk ->
                                    val jobs = chunk.map { p ->
                                        async {
                                            if (isTcpPortOpen(host, p, 300)) {
                                                val banner = grabBanner(host, p)
                                                withContext(Dispatchers.Main) {
                                                    results.add(PortResult(p, commonService(p), banner))
                                                    results.sortBy { it.port }
                                                }
                                            }
                                        }
                                    }
                                    jobs.awaitAll()
                                }
                            }
                            status = "Klaar: ${results.size} open poort(en) gevonden op $host"
                            scanning = false
                        }
                    },
                    enabled = !scanning,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (scanning) "Scannen..." else "Start Port Scan") }
                if (status.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(status, fontSize = 12.sp, color = OmniColors.Primary)
                }
            }
        }
        items(results, key = { it.port }) { r ->
            OmniCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("TCP/${r.port}", fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = OmniColors.AccentGreen)
                    StatusPill(r.service, OmniColors.Primary)
                }
                if (r.banner.isNotBlank()) {
                    Text(r.banner, fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = OmniColors.TextMuted)
                }
            }
        }
    }
}

@Composable
private fun WakeOnLanTab() {
    val scope = rememberCoroutineScope()
    var mac by remember { mutableStateOf("AA:BB:CC:DD:EE:FF") }
    var broadcastIp by remember { mutableStateOf("255.255.255.255") }
    var portText by remember { mutableStateOf("9") }
    var status by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OmniCard {
            SectionHeader("Wake-on-LAN Magic Packet", Icons.Default.PowerSettingsNew)
            OutlinedTextField(value = mac, onValueChange = { mac = it.uppercase() }, label = { Text("Doel MAC-adres") }, singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace))
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = broadcastIp, onValueChange = { broadcastIp = it.trim() }, label = { Text("Broadcast IP") }, singleLine = true, modifier = Modifier.weight(0.7f))
                OutlinedTextField(value = portText, onValueChange = { portText = it.filter { c -> c.isDigit() } }, label = { Text("Port") }, singleLine = true, modifier = Modifier.weight(0.3f))
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    val port = portText.toIntOrNull() ?: 9
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { sendWolPacket(mac, broadcastIp, port) }
                        status = res
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = OmniColors.Primary, contentColor = OmniColors.OnPrimary)
            ) {
                Text("Magic Packet versturen", fontWeight = FontWeight.Bold)
            }
            if (status.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(status, fontSize = 12.sp, color = OmniColors.Primary)
            }
        }
    }
}

@Composable
private fun SubnetCalcTab() {
    var cidr by remember { mutableStateOf("192.168.1.42/24") }
    val info = remember(cidr) { calculateSubnet(cidr) }

    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OmniCard {
            SectionHeader("IPv4 CIDR Subnet Calculator", Icons.Default.Calculate)
            OutlinedTextField(
                value = cidr,
                onValueChange = { cidr = it.trim() },
                label = { Text("IP/CIDR (bijv. 10.0.0.5/16)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace)
            )
            Spacer(Modifier.height(10.dp))
            info.forEach { (k, v) -> KeyValueRow(k, v) }
        }
    }
}

private fun detectSubnetPrefix(context: Context): String? {
    return try {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val ip = wm.dhcpInfo?.ipAddress ?: 0
        if (ip == 0) return null
        @Suppress("DEPRECATION")
        val ipStr = Formatter.formatIpAddress(ip)
        ipStr.substringBeforeLast('.')
    } catch (_: Exception) { null }
}

private fun isTcpPortOpen(host: String, port: Int, timeoutMs: Int): Boolean = try {
    Socket().use { s ->
        s.connect(InetSocketAddress(host, port), timeoutMs)
        true
    }
} catch (_: Exception) { false }

private fun grabBanner(host: String, port: Int): String = try {
    Socket().use { s ->
        s.soTimeout = 350
        s.connect(InetSocketAddress(host, port), 300)
        val buf = ByteArray(128)
        val n = s.getInputStream().read(buf)
        if (n > 0) String(buf, 0, n).replace(Regex("[\\r\\n]+"), " ").take(80) else ""
    }
} catch (_: Exception) { "" }

private fun runPing(host: String, count: Int): String = try {
    val proc = ProcessBuilder("/system/bin/ping", "-c", count.toString(), "-W", "2", host)
        .redirectErrorStream(true)
        .start()
    val out = BufferedReader(InputStreamReader(proc.inputStream)).readText()
    proc.waitFor()
    out.ifBlank { "Geen uitvoer ontvangen." }
} catch (e: Exception) { "Ping fout: ${e.message}" }

private fun runSingleHop(host: String, ttl: Int): String = try {
    val proc = ProcessBuilder("/system/bin/ping", "-c", "1", "-t", ttl.toString(), "-W", "1", host)
        .redirectErrorStream(true)
        .start()
    val lines = BufferedReader(InputStreamReader(proc.inputStream)).readLines()
    proc.waitFor()
    lines.firstOrNull { it.contains("From", true) || it.contains("bytes from", true) } ?: "* * * (timeout)"
} catch (e: Exception) { "* (${e.message})" }

private fun queryDns(domain: String, type: String): String = buildString {
    try {
        if (type == "ALL" || type == "A" || type == "AAAA") {
            val addrs = InetAddress.getAllByName(domain)
            addrs.forEach { addr ->
                val isV6 = addr is Inet6Address
                if (type == "ALL" || (type == "A" && !isV6) || (type == "AAAA" && isV6)) {
                    appendLine("${if (isV6) "AAAA" else "A"}    ${addr.hostAddress}")
                }
            }
        }
        if (type == "ALL" || type == "MX" || type == "TXT") {
            // Simple DNS-over-UDP wire query to 1.1.1.1
            val qTypes = when (type) {
                "MX" -> listOf(15 to "MX")
                "TXT" -> listOf(16 to "TXT")
                else -> listOf(15 to "MX", 16 to "TXT")
            }
            for ((code, label) in qTypes) {
                val resp = rawDnsUdpQuery("1.1.1.1", domain, code)
                if (resp.isNotEmpty()) appendLine("$label    $resp")
            }
        }
    } catch (e: Exception) {
        appendLine("DNS fout: ${e.message}")
    }
}.ifBlank { "Geen records gevonden." }

private fun rawDnsUdpQuery(server: String, domain: String, qType: Int): String = try {
    val buf = java.io.ByteArrayOutputStream()
    buf.write(byteArrayOf(0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
    domain.split('.').filter { it.isNotEmpty() }.forEach { label ->
        buf.write(label.length)
        buf.write(label.toByteArray())
    }
    buf.write(0x00)
    buf.write(byteArrayOf(((qType shr 8) and 0xFF).toByte(), (qType and 0xFF).toByte(), 0x00, 0x01))
    val pkt = buf.toByteArray()
    DatagramSocket().use { sock ->
        sock.soTimeout = 1500
        sock.send(DatagramPacket(pkt, pkt.size, InetAddress.getByName(server), 53))
        val recv = ByteArray(512)
        val dp = DatagramPacket(recv, recv.size)
        sock.receive(dp)
        val anCount = ((recv[6].toInt() and 0xFF) shl 8) or (recv[7].toInt() and 0xFF)
        if (anCount > 0) "$anCount record(s) ontvangen van $server (${dp.length}B)" else ""
    }
} catch (_: Exception) { "" }

private fun parsePorts(spec: String): List<Int> {
    val out = mutableListOf<Int>()
    spec.split(',').forEach { part ->
        val trimmed = part.trim()
        if (trimmed.contains('-')) {
            val a = trimmed.substringBefore('-').toIntOrNull()
            val b = trimmed.substringAfter('-').toIntOrNull()
            if (a != null && b != null && a in 1..65535 && b in a..65535) out.addAll(a..b)
        } else {
            trimmed.toIntOrNull()?.takeIf { it in 1..65535 }?.let { out.add(it) }
        }
    }
    return out.distinct()
}

private fun commonService(port: Int): String = when (port) {
    21 -> "FTP"; 22 -> "SSH"; 23 -> "Telnet"; 25 -> "SMTP"; 53 -> "DNS"; 80 -> "HTTP"
    110 -> "POP3"; 139 -> "NetBIOS"; 143 -> "IMAP"; 443 -> "HTTPS"; 445 -> "SMB"
    554 -> "RTSP"; 1883 -> "MQTT"; 3306 -> "MySQL"; 3389 -> "RDP"; 5683 -> "CoAP"
    8080 -> "HTTP-Alt"; 8123 -> "HomeAssistant"; 8443 -> "HTTPS-Alt"; 8883 -> "MQTTS"
    9100 -> "Printer"
    else -> "TCP"
}

private fun sendWolPacket(mac: String, broadcastIp: String, port: Int): String = try {
    val clean = mac.replace(Regex("[^0-9a-fA-F]"), "")
    require(clean.length == 12) { "MAC-adres moet 12 hex-tekens hebben" }
    val macBytes = ByteArray(6) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    val packet = ByteArray(6 + 16 * 6)
    for (i in 0 until 6) packet[i] = 0xFF.toByte()
    for (i in 0 until 16) System.arraycopy(macBytes, 0, packet, 6 + i * 6, 6)
    DatagramSocket().use { sock ->
        sock.broadcast = true
        sock.send(DatagramPacket(packet, packet.size, InetAddress.getByName(broadcastIp), port))
    }
    "Magic Packet (102 bytes) verzonden naar $mac via $broadcastIp:$port"
} catch (e: Exception) { "WoL fout: ${e.message}" }

private fun calculateSubnet(cidr: String): List<Pair<String, String>> {
    return try {
        val parts = cidr.split('/')
        val ipParts = parts[0].split('.').map { it.toInt() }
        require(ipParts.size == 4 && ipParts.all { it in 0..255 })
        val prefix = parts.getOrNull(1)?.toInt() ?: 24
        require(prefix in 0..32)
        val ipInt = (ipParts[0] shl 24) or (ipParts[1] shl 16) or (ipParts[2] shl 8) or ipParts[3]
        val mask = if (prefix == 0) 0 else (-1 shl (32 - prefix))
        val network = ipInt and mask
        val broadcast = network or mask.inv()
        val total = 1L shl (32 - prefix)
        val usable = if (prefix >= 31) total else (total - 2).coerceAtLeast(0)
        fun fmt(v: Int) = "${(v ushr 24) and 0xFF}.${(v ushr 16) and 0xFF}.${(v ushr 8) and 0xFF}.${v and 0xFF}"
        listOf(
            "Netwerk" to fmt(network),
            "Broadcast" to fmt(broadcast),
            "Subnetmask" to fmt(mask),
            "Wildcard" to fmt(mask.inv()),
            "Eerste Host" to fmt(if (prefix >= 31) network else network + 1),
            "Laatste Host" to fmt(if (prefix >= 31) broadcast else broadcast - 1),
            "Totaal IPs" to total.toString(),
            "Bruikbare Hosts" to usable.toString()
        )
    } catch (_: Exception) {
        listOf("Status" to "Voer een geldig IPv4/CIDR adres in (bijv. 192.168.1.10/24)")
    }
}
