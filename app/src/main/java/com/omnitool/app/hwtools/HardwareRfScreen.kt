package com.omnitool.app.hwtools

import android.util.Base64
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnitool.app.ui.components.*
import com.omnitool.app.ui.theme.OmniColors
import com.omnitool.app.util.HexUtils
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.CRC32
import kotlin.math.log10
import kotlin.math.pow

@Composable
fun HardwareRfScreen(onBack: () -> Unit) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("RF Calc", "Codec/Hash", "Elektronica", "Pinouts")

    Column(modifier = Modifier.fillMaxSize().background(OmniColors.Background)) {
        OmniTopBar(
            title = "Hardware & RF",
            subtitle = "Calculators, Codec, Checksums & Pinouts",
            onBack = onBack
        )

        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            containerColor = OmniColors.Background,
            edgePadding = 12.dp,
            indicator = { pos ->
                TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(pos[selectedTab]), color = OmniColors.Primary)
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
                            color = if (selectedTab == idx) OmniColors.Primary else OmniColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                )
            }
        }

        when (selectedTab) {
            0 -> RfCalculatorTab()
            1 -> CodecHashTab()
            2 -> ElectronicsTab()
            3 -> PinoutsTab()
        }
    }
}

@Composable
private fun RfCalculatorTab() {
    var freqMhzText by remember { mutableStateOf("868.0") }
    var distanceMText by remember { mutableStateOf("100") }
    var dbmText by remember { mutableStateOf("20") }

    val freqMhz = freqMhzText.toDoubleOrNull()?.takeIf { it > 0 } ?: 0.0
    val distanceM = distanceMText.toDoubleOrNull()?.takeIf { it > 0 } ?: 0.0
    val dbm = dbmText.toDoubleOrNull() ?: 0.0

    val wavelengthM = if (freqMhz > 0) 299.792458 / freqMhz else 0.0
    val fsplDb = if (freqMhz > 0 && distanceM > 0) {
        20.0 * log10(distanceM) + 20.0 * log10(freqMhz) - 27.55
    } else 0.0
    val powerMw = 10.0.pow(dbm / 10.0)

    val bands = listOf(
        "125 kHz" to "LF RFID (EM4100 / HID Prox)",
        "134.2 kHz" to "LF RFID (ISO 11784/11785)",
        "13.56 MHz" to "HF RFID / NFC (ISO 14443 / 15693)",
        "315 MHz" to "Sub-GHz ISM (Noord-Amerika)",
        "433.92 MHz" to "Sub-GHz ISM (EU / LoRa / RF-afstandsbediening)",
        "868.0 MHz" to "Sub-GHz SRD / LoRaWAN (Europa)",
        "915.0 MHz" to "Sub-GHz ISM / LoRaWAN (US)",
        "2.40–2.48 GHz" to "WiFi, BLE, Zigbee, Thread",
        "5.15–5.85 GHz" to "WiFi 5/6 (802.11a/n/ac/ax)",
        "5.925–7.125 GHz" to "WiFi 6E / 7"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OmniCard {
                SectionHeader("Golflengte, Antenne & FSPL", Icons.Default.Sensors)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = freqMhzText,
                        onValueChange = { freqMhzText = it },
                        label = { Text("Freq (MHz)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = distanceMText,
                        onValueChange = { distanceMText = it },
                        label = { Text("Afstand (m)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("13.56", "433.92", "868", "915", "2450").forEach { f ->
                        AssistChip(onClick = { freqMhzText = f }, label = { Text(f, fontSize = 11.sp) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Volledige golflengte (λ)", "%.4f m (%.2f cm)".format(wavelengthM, wavelengthM * 100))
                KeyValueRow("Halve golf dipool (λ/2)", "%.2f cm".format(wavelengthM * 50))
                KeyValueRow("Kwart golf monopool (λ/4)", "%.2f cm".format(wavelengthM * 25))
                KeyValueRow("Free-Space Path Loss", "%.2f dB".format(fsplDb))
            }
        }

        item {
            OmniCard {
                SectionHeader("Vermogen (dBm ↔ mW)", Icons.Default.Bolt)
                OutlinedTextField(
                    value = dbmText,
                    onValueChange = { dbmText = it },
                    label = { Text("Vermogen (dBm)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                KeyValueRow("mW", "%.4f mW".format(powerMw))
                KeyValueRow("W", "%.6f W".format(powerMw / 1000.0))
            }
        }

        item {
            OmniCard {
                SectionHeader("Veelgebruikte RF-banden", Icons.Default.Radio)
                bands.forEach { (freq, desc) ->
                    KeyValueRow(freq, desc, monospace = false)
                }
            }
        }
    }
}

@Composable
private fun CodecHashTab() {
    val context = LocalContext.current
    var input by remember { mutableStateOf("OmniTool") }

    val bytes = input.toByteArray(StandardCharsets.UTF_8)
    val hexOut = remember(input) { HexUtils.bytesToHex(bytes, " ") }
    val b64Out = remember(input) { Base64.encodeToString(bytes, Base64.NO_WRAP) }
    val binOut = remember(input) { bytes.take(12).joinToString(" ") { Integer.toBinaryString(it.toInt() and 0xFF).padStart(8, '0') } }
    val crcOut = remember(input) { CRC32().apply { update(bytes) }.value.toString(16).uppercase().padStart(8, '0') }
    val md5Out = remember(input) { digestHex("MD5", bytes) }
    val sha1Out = remember(input) { digestHex("SHA-1", bytes) }
    val sha256Out = remember(input) { digestHex("SHA-256", bytes) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OmniCard {
                SectionHeader("Invoer (UTF-8)", Icons.Default.Code)
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("Tekst om te encoderen / hashen") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            OmniCard {
                SectionHeader("Encodings", Icons.Default.Transform)
                KeyValueRow("Hex", hexOut) { copyToClipboard(context, "Hex", hexOut) }
                KeyValueRow("Base64", b64Out) { copyToClipboard(context, "Base64", b64Out) }
                KeyValueRow("Binair (eerste 12B)", binOut) { copyToClipboard(context, "Binair", binOut) }
            }
        }

        item {
            OmniCard {
                SectionHeader("Checksums & Hashes", Icons.Default.Fingerprint)
                KeyValueRow("CRC-32", crcOut) { copyToClipboard(context, "CRC32", crcOut) }
                KeyValueRow("MD5", md5Out) { copyToClipboard(context, "MD5", md5Out) }
                KeyValueRow("SHA-1", sha1Out) { copyToClipboard(context, "SHA1", sha1Out) }
                KeyValueRow("SHA-256", sha256Out) { copyToClipboard(context, "SHA256", sha256Out) }
            }
        }
    }
}

@Composable
private fun ElectronicsTab() {
    var vinText by remember { mutableStateOf("5.0") }
    var r1Text by remember { mutableStateOf("1000") }
    var r2Text by remember { mutableStateOf("2000") }

    val vin = vinText.toDoubleOrNull() ?: 0.0
    val r1 = r1Text.toDoubleOrNull()?.takeIf { it > 0 } ?: 0.0
    val r2 = r2Text.toDoubleOrNull()?.takeIf { it > 0 } ?: 0.0
    val vout = if (r1 + r2 > 0) vin * (r2 / (r1 + r2)) else 0.0
    val currentMa = if (r1 + r2 > 0) (vin / (r1 + r2)) * 1000.0 else 0.0

    var ledVsText by remember { mutableStateOf("5.0") }
    var ledVfText by remember { mutableStateOf("2.0") }
    var ledMaText by remember { mutableStateOf("20") }
    val ledR = run {
        val vs = ledVsText.toDoubleOrNull() ?: 0.0
        val vf = ledVfText.toDoubleOrNull() ?: 0.0
        val ma = ledMaText.toDoubleOrNull()?.takeIf { it > 0 } ?: 0.0
        if (ma > 0 && vs > vf) (vs - vf) / (ma / 1000.0) else 0.0
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OmniCard {
                SectionHeader("Spanningsdeler (bijv. 5V → 3.3V logic)", Icons.Default.ElectricBolt)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = vinText, onValueChange = { vinText = it }, label = { Text("Vin (V)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = r1Text, onValueChange = { r1Text = it }, label = { Text("R1 (Ω)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = r2Text, onValueChange = { r2Text = it }, label = { Text("R2 (Ω)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Vout", "%.3f V".format(vout))
                KeyValueRow("Stroom (I)", "%.3f mA".format(currentMa))
            }
        }

        item {
            OmniCard {
                SectionHeader("LED Voorschakelweerstand", Icons.Default.Lightbulb)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = ledVsText, onValueChange = { ledVsText = it }, label = { Text("Vs (V)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = ledVfText, onValueChange = { ledVfText = it }, label = { Text("Vf (V)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = ledMaText, onValueChange = { ledMaText = it }, label = { Text("I (mA)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Benodigde weerstand", "%.1f Ω".format(ledR))
            }
        }
    }
}

@Composable
private fun PinoutsTab() {
    val references = listOf(
        "UART (TTL Serial)" to listOf(
            "TX → RX" to "Data uit (3.3V of 5V logic — let op niveau!)",
            "RX ← TX" to "Data in",
            "GND ↔ GND" to "Gemeenschappelijke massa (verplicht)",
            "Standaard" to "8N1 · 9600 / 115200 / 921600 baud"
        ),
        "I2C" to listOf(
            "SDA" to "Bi-directionele datalijn (pull-up ~4.7kΩ)",
            "SCL" to "Clocklijn (pull-up ~4.7kΩ)",
            "Snelheden" to "100 kHz (std) · 400 kHz (fast)"
        ),
        "SPI" to listOf(
            "MOSI" to "Master Out Slave In",
            "MISO" to "Master In Slave Out",
            "SCK / SCLK" to "Serial Clock",
            "CS / SS" to "Chip Select (active low)"
        ),
        "SWD (ARM / STM32 / RP2040)" to listOf(
            "SWDIO" to "Serial Wire Data I/O",
            "SWCLK" to "Serial Wire Clock",
            "NRST" to "Optionele Reset",
            "GND + VTref" to "Massa & referentiespanning"
        ),
        "JTAG" to listOf(
            "TDI / TDO" to "Test Data In / Out",
            "TCK / TMS" to "Test Clock / Mode Select",
            "TRST" to "Optionele Test Reset"
        )
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(references) { (title, rows) ->
            OmniCard {
                SectionHeader(title, Icons.Default.Memory)
                rows.forEach { (k, v) -> KeyValueRow(k, v, monospace = false) }
            }
        }
    }
}

private fun digestHex(algo: String, bytes: ByteArray): String = try {
    HexUtils.bytesToHex(MessageDigest.getInstance(algo).digest(bytes))
} catch (_: Exception) { "-" }
