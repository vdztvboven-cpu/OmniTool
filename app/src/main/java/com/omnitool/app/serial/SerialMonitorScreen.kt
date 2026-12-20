package com.omnitool.app.serial

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.widget.Toast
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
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
import androidx.core.content.ContextCompat
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.hoho.android.usbserial.util.SerialInputOutputManager
import com.omnitool.app.ui.components.*
import com.omnitool.app.ui.theme.OmniColors
import com.omnitool.app.util.HexUtils
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val ACTION_USB_PERMISSION = "com.omnitool.app.USB_PERMISSION"

data class SerialLine(
    val timestamp: String,
    val direction: String, // RX, TX, SYS
    val rawBytes: ByteArray
) {
    val text: String get() = String(rawBytes, StandardCharsets.UTF_8).trimEnd('\r', '\n')
    val hex: String get() = HexUtils.bytesToHex(rawBytes, " ")
}

private val baudRates = listOf(9600, 19200, 38400, 57600, 115200, 230400, 460800, 921600, 1000000)
private val lineEndings = listOf("CRLF" to "\r\n", "NL" to "\n", "CR" to "\r", "NONE" to "")

@Composable
fun SerialMonitorScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val usbManager = remember { context.getSystemService(Context.USB_SERVICE) as UsbManager }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }
    val listState = rememberLazyListState()

    var drivers by remember { mutableStateOf<List<UsbSerialDriver>>(emptyList()) }
    var activePort by remember { mutableStateOf<UsbSerialPort?>(null) }
    var ioManager by remember { mutableStateOf<SerialInputOutputManager?>(null) }
    var connectedName by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf("Sluit een Arduino, ESP32 of USB-UART adapter aan via OTG.") }

    var baudRate by remember { mutableIntStateOf(115200) }
    var dtr by remember { mutableStateOf(true) }
    var rts by remember { mutableStateOf(true) }
    var lineEndingIdx by remember { mutableIntStateOf(0) }
    var viewMode by remember { mutableStateOf("TEXT") } // TEXT, HEX, SPLIT
    var sendAsHex by remember { mutableStateOf(false) }
    var autoScroll by remember { mutableStateOf(true) }
    var inputText by remember { mutableStateOf("") }

    val lines = remember { mutableStateListOf<SerialLine>() }
    var pendingDriver by remember { mutableStateOf<UsbSerialDriver?>(null) }

    fun appendSys(msg: String) {
        lines.add(SerialLine(timeFmt.format(Date()), "SYS", msg.toByteArray(StandardCharsets.UTF_8)))
        if (lines.size > 500) lines.removeAt(0)
    }

    fun scanDevices() {
        val found = try {
            UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        } catch (_: Exception) {
            emptyList()
        }
        drivers = found
        if (found.isEmpty() && activePort == null) {
            statusText = "Geen USB-serieel apparaat gedetecteerd."
        } else if (activePort == null) {
            statusText = "${found.size} USB-serieel apparaat/apparaten gevonden."
        }
    }

    fun disconnect() {
        try {
            ioManager?.stop()
        } catch (_: Exception) {
        }
        ioManager = null
        try {
            activePort?.close()
        } catch (_: Exception) {
        }
        activePort = null
        connectedName = ""
        statusText = "Verbinding verbroken."
        appendSys("Poort gesloten")
    }

    fun openDriver(driver: UsbSerialDriver) {
        val device = driver.device
        if (!usbManager.hasPermission(device)) {
            pendingDriver = driver
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE
            } else 0
            val pi = PendingIntent.getBroadcast(context, 0, Intent(ACTION_USB_PERMISSION), flags)
            usbManager.requestPermission(device, pi)
            statusText = "Wachten op USB-toestemming..."
            return
        }

        disconnect()
        val conn = usbManager.openDevice(device)
        if (conn == null) {
            statusText = "Kan USB-apparaat niet openen."
            return
        }
        val port = driver.ports.firstOrNull()
        if (port == null) {
            statusText = "Geen seriële poort op dit apparaat."
            return
        }

        try {
            port.open(conn)
            port.setParameters(baudRate, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            port.dtr = dtr
            port.rts = rts

            val mgr = SerialInputOutputManager(port, object : SerialInputOutputManager.Listener {
                override fun onNewData(data: ByteArray) {
                    if (data.isEmpty()) return
                    lines.add(SerialLine(timeFmt.format(Date()), "RX", data))
                    if (lines.size > 500) lines.removeAt(0)
                }

                override fun onRunError(e: Exception) {
                    appendSys("Leesfout: ${e.message}")
                    disconnect()
                }
            })
            mgr.start()

            activePort = port
            ioManager = mgr
            connectedName = "${device.productName ?: driver.javaClass.simpleName.removeSuffix("SerialDriver")} ($baudRate)"
            statusText = "Verbonden: $connectedName"
            appendSys("Geopend op $baudRate baud (8N1)")
        } catch (e: Exception) {
            statusText = "Fout bij openen: ${e.message}"
            appendSys("Fout: ${e.message}")
        }
    }

    fun sendData() {
        val port = activePort ?: run {
            Toast.makeText(context, "Niet verbonden met een USB-apparaat", Toast.LENGTH_SHORT).show()
            return
        }
        if (inputText.isEmpty() && lineEndings[lineEndingIdx].second.isEmpty()) return
        val payload = if (sendAsHex) {
            HexUtils.hexToBytesOrNull(inputText) ?: run {
                Toast.makeText(context, "Ongeldige hex-bytes", Toast.LENGTH_SHORT).show()
                return
            }
        } else {
            (inputText + lineEndings[lineEndingIdx].second).toByteArray(StandardCharsets.UTF_8)
        }
        try {
            port.write(payload, 1000)
            lines.add(SerialLine(timeFmt.format(Date()), "TX", payload))
            if (lines.size > 500) lines.removeAt(0)
            inputText = ""
        } catch (e: Exception) {
            appendSys("Zendfout: ${e.message}")
        }
    }

    LaunchedEffect(lines.size, autoScroll) {
        if (autoScroll && lines.isNotEmpty()) {
            listState.scrollToItem(lines.lastIndex)
        }
    }

    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                when (intent?.action) {
                    ACTION_USB_PERMISSION -> {
                        val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                        val drv = pendingDriver
                        pendingDriver = null
                        if (granted && drv != null) openDriver(drv)
                        else statusText = "USB-toestemming geweigerd."
                    }
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> scanDevices()
                    UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                        val detached: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                        }
                        if (detached != null && activePort?.device?.deviceId == detached.deviceId) {
                            disconnect()
                        }
                        scanDevices()
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        scanDevices()
        onDispose {
            try { context.unregisterReceiver(receiver) } catch (_: Exception) {}
            disconnect()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OmniColors.Background)
    ) {
        OmniTopBar(
            title = "USB Serial",
            subtitle = if (activePort != null) connectedName else "Arduino · ESP32 · CH340 · FTDI · CP210x",
            onBack = onBack,
            actions = {
                IconButton(onClick = { scanDevices() }) {
                    Icon(Icons.Default.Refresh, "Scan USB", tint = OmniColors.TextPrimary)
                }
                if (activePort != null) {
                    TextButton(onClick = { disconnect() }) {
                        Text("Sluit", color = OmniColors.AccentRed, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Device & connection card
            OmniCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = statusText,
                        fontSize = 12.sp,
                        color = if (activePort != null) OmniColors.AccentGreen else OmniColors.TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    StatusPill(
                        text = if (activePort != null) "OPEN" else "IDLE",
                        color = if (activePort != null) OmniColors.AccentGreen else OmniColors.TextMuted,
                        showDot = activePort != null
                    )
                }

                if (activePort == null && drivers.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    drivers.forEach { drv ->
                        val dev = drv.device
                        val label = "${dev.productName ?: "USB Serial"} · ${drv.javaClass.simpleName.removeSuffix("SerialDriver")} (${"%04X:%04X".format(dev.vendorId, dev.productId)})"
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = OmniColors.SurfaceElevated,
                            border = BorderStroke(1.dp, OmniColors.Border)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(label, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OmniColors.TextPrimary, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                Button(
                                    onClick = { openDriver(drv) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = OmniColors.Primary, contentColor = OmniColors.OnPrimary)
                                ) {
                                    Text("Verbind", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                // Baud rate selector
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    baudRates.forEach { b ->
                        FilterChip(
                            selected = baudRate == b,
                            onClick = {
                                baudRate = b
                                try {
                                    activePort?.setParameters(b, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
                                    if (activePort != null) {
                                        connectedName = connectedName.substringBeforeLast(" (") + " ($b)"
                                        appendSys("Baudrate → $b")
                                    }
                                } catch (_: Exception) {
                                }
                            },
                            label = { Text("$b", fontSize = 11.sp, fontFamily = FontFamily.Monospace) }
                        )
                    }
                }

                // Controls strip: DTR, RTS, View mode, Clear, Copy
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = dtr,
                        onClick = {
                            dtr = !dtr
                            try { activePort?.dtr = dtr } catch (_: Exception) {}
                        },
                        label = { Text("DTR", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = rts,
                        onClick = {
                            rts = !rts
                            try { activePort?.rts = rts } catch (_: Exception) {}
                        },
                        label = { Text("RTS", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = viewMode == "HEX",
                        onClick = {
                            viewMode = when (viewMode) {
                                "TEXT" -> "HEX"
                                "HEX" -> "SPLIT"
                                else -> "TEXT"
                            }
                        },
                        label = { Text("View: $viewMode", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = autoScroll,
                        onClick = { autoScroll = !autoScroll },
                        label = { Text("Auto", fontSize = 11.sp) }
                    )
                    AssistChip(
                        onClick = {
                            val txt = lines.joinToString("\n") { "${it.timestamp} [${it.direction}] ${it.text}" }
                            copyToClipboard(context, "Serial Log", txt)
                        },
                        label = { Text("Kopieer", fontSize = 11.sp) }
                    )
                    AssistChip(
                        onClick = { lines.clear() },
                        label = { Text("Wis", fontSize = 11.sp) }
                    )
                }
            }

            // Live console log
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = OmniColors.Surface,
                border = BorderStroke(1.dp, OmniColors.Border)
            ) {
                if (lines.isEmpty()) {
                    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Geen seriële data. Gebruik een USB-OTG kabel voor Arduino, ESP32, RP2040, STM32 of UART-adapter.",
                            fontSize = 12.sp,
                            color = OmniColors.TextMuted
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        items(lines) { line ->
                            val dirColor = when (line.direction) {
                                "TX" -> OmniColors.TextPrimary
                                "SYS" -> OmniColors.AccentAmber
                                else -> OmniColors.TextSecondary
                            }
                            Column {
                                val displayText = when (viewMode) {
                                    "HEX" -> line.hex
                                    "SPLIT" -> "${line.text}  [${line.hex}]"
                                    else -> line.text
                                }
                                Text(
                                    text = "${line.timestamp} ${line.direction}> $displayText",
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = dirColor,
                                    lineHeight = 15.sp
                                )
                            }
                        }
                    }
                }
            }

            // Input bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = sendAsHex,
                    onClick = { sendAsHex = !sendAsHex },
                    label = { Text(if (sendAsHex) "HEX" else "TXT", fontSize = 10.sp, fontFamily = FontFamily.Monospace) }
                )
                FilterChip(
                    selected = false,
                    onClick = { lineEndingIdx = (lineEndingIdx + 1) % lineEndings.size },
                    label = { Text(lineEndings[lineEndingIdx].first, fontSize = 10.sp, fontFamily = FontFamily.Monospace) }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text(if (sendAsHex) "FF 00 A5..." else "Verstuur naar serial...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { sendData() })
                )
                Button(
                    onClick = { sendData() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = OmniColors.Primary,
                        contentColor = OmniColors.OnPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Verzend", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
