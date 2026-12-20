package com.omnitool.app.speedtest

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnitool.app.ui.components.*
import com.omnitool.app.ui.theme.OmniColors
import kotlinx.coroutines.*
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class SpeedtestResult(
    val timestamp: String,
    val pingMs: Double,
    val jitterMs: Double,
    val downloadMbps: Double,
    val uploadMbps: Double
)

@Composable
fun SpeedtestScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    var running by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf("Klaar om te meten") }
    var liveMbps by remember { mutableDoubleStateOf(0.0) }
    var pingMs by remember { mutableDoubleStateOf(0.0) }
    var jitterMs by remember { mutableDoubleStateOf(0.0) }
    var downloadMbps by remember { mutableDoubleStateOf(0.0) }
    var uploadMbps by remember { mutableDoubleStateOf(0.0) }
    var graphSamples by remember { mutableStateOf<List<Double>>(emptyList()) }
    var history by remember { mutableStateOf<List<SpeedtestResult>>(emptyList()) }
    var errorMsg by remember { mutableStateOf("") }

    fun startTest() {
        running = true
        errorMsg = ""
        liveMbps = 0.0
        pingMs = 0.0
        jitterMs = 0.0
        downloadMbps = 0.0
        uploadMbps = 0.0
        graphSamples = emptyList()

        scope.launch {
            try {
                // 1. Latency & jitter probe (TCP 443 to 1.1.1.1)
                phase = "Ping & jitter meten..."
                val rtts = mutableListOf<Double>()
                withContext(Dispatchers.IO) {
                    repeat(8) {
                        val t0 = System.nanoTime()
                        Socket().use { s -> s.connect(InetSocketAddress("1.1.1.1", 443), 1500) }
                        rtts.add((System.nanoTime() - t0) / 1_000_000.0)
                        delay(80)
                    }
                }
                val avgPing = rtts.average()
                val jitter = if (rtts.size > 1) {
                    rtts.zipWithNext { a, b -> abs(a - b) }.average()
                } else 0.0
                pingMs = avgPing
                jitterMs = jitter

                // 2. Streaming download test (Cloudflare speed endpoint, 15 MB)
                phase = "Downloadsnelheid testen..."
                val dlSamples = mutableListOf<Double>()
                val dlResult = withContext(Dispatchers.IO) {
                    val conn = (URL("https://speed.cloudflare.com/__down?bytes=15000000").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 10000
                        requestMethod = "GET"
                    }
                    val buf = ByteArray(32 * 1024)
                    var totalBytes = 0L
                    val startNs = System.nanoTime()
                    var lastReportNs = startNs
                    conn.inputStream.use { input ->
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            totalBytes += n
                            val now = System.nanoTime()
                            val elapsedSec = (now - startNs) / 1_000_000_000.0
                            if (now - lastReportNs > 120_000_000L && elapsedSec > 0.05) {
                                val mbps = (totalBytes * 8.0) / 1_000_000.0 / elapsedSec
                                dlSamples.add(mbps)
                                val snap = dlSamples.toList()
                                withContext(Dispatchers.Main) {
                                    liveMbps = mbps
                                    graphSamples = snap
                                }
                                lastReportNs = now
                            }
                            if (elapsedSec > 8.0) break
                        }
                    }
                    val totalSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                    conn.disconnect()
                    (totalBytes * 8.0) / 1_000_000.0 / totalSec
                }
                downloadMbps = dlResult

                // 3. Upload test (Cloudflare speed endpoint, 4 MB)
                phase = "Uploadsnelheid testen..."
                val ulSamples = mutableListOf<Double>()
                val ulResult = withContext(Dispatchers.IO) {
                    val payloadSize = 4 * 1024 * 1024
                    val chunk = ByteArray(32 * 1024) { 0x5A }
                    val conn = (URL("https://speed.cloudflare.com/__up").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 10000
                        doOutput = true
                        requestMethod = "POST"
                        setFixedLengthStreamingMode(payloadSize)
                    }
                    var sent = 0L
                    val startNs = System.nanoTime()
                    var lastReportNs = startNs
                    conn.outputStream.use { out ->
                        while (sent < payloadSize) {
                            val toWrite = minOf(chunk.size.toLong(), payloadSize - sent).toInt()
                            out.write(chunk, 0, toWrite)
                            sent += toWrite
                            val now = System.nanoTime()
                            val elapsedSec = (now - startNs) / 1_000_000_000.0
                            if (now - lastReportNs > 120_000_000L && elapsedSec > 0.05) {
                                val mbps = (sent * 8.0) / 1_000_000.0 / elapsedSec
                                ulSamples.add(mbps)
                                val snap = ulSamples.toList()
                                withContext(Dispatchers.Main) {
                                    liveMbps = mbps
                                    graphSamples = snap
                                }
                                lastReportNs = now
                            }
                            if (elapsedSec > 8.0) break
                        }
                        out.flush()
                    }
                    try { conn.responseCode } catch (_: Exception) {}
                    val totalSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                    conn.disconnect()
                    (sent * 8.0) / 1_000_000.0 / totalSec
                }
                uploadMbps = ulResult
                liveMbps = 0.0
                phase = "Meting voltooid"
                history = listOf(SpeedtestResult(fmt.format(Date()), pingMs, jitterMs, downloadMbps, uploadMbps)) + history.take(15)
            } catch (e: Exception) {
                errorMsg = "Test fout: ${e.message}"
                phase = "Mislukt"
            } finally {
                running = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(OmniColors.Background)) {
        OmniTopBar(title = "Speedtest & Latency", subtitle = phase, onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                OmniCard(borderColor = OmniColors.AccentTeal.copy(alpha = 0.4f)) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val gaugeColor = when {
                            phase.contains("Upload") -> OmniColors.AccentPurple
                            phase.contains("Download") -> OmniColors.AccentTeal
                            else -> OmniColors.Primary
                        }
                        SpeedGauge(
                            mbps = if (running) liveMbps else downloadMbps,
                            color = gaugeColor,
                            modifier = Modifier.size(190.dp)
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "%.1f".format(if (running) liveMbps else downloadMbps),
                                fontSize = 36.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = OmniColors.TextPrimary
                            )
                            Text("Mbps", fontSize = 12.sp, color = OmniColors.TextSecondary)
                            Text(if (running) phase else "Download", fontSize = 10.sp, color = gaugeColor)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        MetricBox("PING", "%.1f ms".format(pingMs), OmniColors.AccentAmber)
                        MetricBox("JITTER", "%.1f ms".format(jitterMs), OmniColors.Primary)
                        MetricBox("DOWN", "%.1f".format(downloadMbps), OmniColors.AccentTeal)
                        MetricBox("UP", "%.1f".format(uploadMbps), OmniColors.AccentPurple)
                    }

                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { if (!running) startTest() },
                        enabled = !running,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = OmniColors.Primary, contentColor = OmniColors.OnPrimary)
                    ) {
                        Icon(Icons.Default.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (running) "Test loopt..." else "Start Speedtest", fontWeight = FontWeight.Bold)
                    }
                    if (errorMsg.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(errorMsg, fontSize = 11.sp, color = OmniColors.AccentRed)
                    }
                }
            }

            if (graphSamples.size >= 2) {
                item {
                    OmniCard {
                        SectionHeader("Live Throughput Grafiek (Mbps)", Icons.Default.ShowChart)
                        val lineColor = OmniColors.Primary
                        Canvas(modifier = Modifier.fillMaxWidth().height(120.dp)) {
                            val w = size.width
                            val h = size.height
                            val maxVal = (graphSamples.maxOrNull() ?: 10.0).coerceAtLeast(10.0)
                            val path = Path()
                            graphSamples.forEachIndexed { idx, v ->
                                val x = (idx.toFloat() / (graphSamples.size - 1).coerceAtLeast(1)) * w
                                val y = h - ((v / maxVal).toFloat().coerceIn(0f, 1f)) * h
                                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            drawPath(path, color = lineColor, style = Stroke(width = 4f))
                        }
                    }
                }
            }

            if (history.isNotEmpty()) {
                item { SectionHeader("Geschiedenis", Icons.Default.History) }
                items(history) { item ->
                    OmniCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(item.timestamp, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OmniColors.TextMuted)
                            Text("↓ %.1f  ↑ %.1f Mbps".format(item.downloadMbps, item.uploadMbps), fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = OmniColors.TextPrimary)
                        }
                        Text("Ping %.1f ms · Jitter %.1f ms".format(item.pingMs, item.jitterMs), fontSize = 11.sp, color = OmniColors.TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBox(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = OmniColors.TextMuted)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = color)
    }
}

@Composable
private fun SpeedGauge(mbps: Double, color: Color, modifier: Modifier) {
    val fraction = (mbps / 250.0).toFloat().coerceIn(0f, 1f)
    val trackColor = OmniColors.SurfaceHighlight
    Canvas(modifier = modifier) {
        val stroke = 16f
        val inset = stroke / 2f
        val sz = Size(size.width - stroke, size.height - stroke)
        drawArc(
            color = trackColor,
            startAngle = 135f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = sz,
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
        drawArc(
            color = color,
            startAngle = 135f,
            sweepAngle = 270f * fraction,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = sz,
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
    }
}
