package com.omnitool.app.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.omnitool.app.util.PermissionUtils
import java.nio.charset.StandardCharsets
import java.util.UUID

data class BleDeviceItem(
    val address: String,
    val name: String,
    val rssi: Int,
    val connectable: Boolean,
    val txPower: Int?,
    val serviceUuids: List<String>,
    val manufacturerHex: String,
    val device: BluetoothDevice
)

data class GattCharItem(
    val serviceUuid: String,
    val charUuid: String,
    val properties: Int,
    val lastValueHex: String = "",
    val lastValueAscii: String = "",
    val characteristic: BluetoothGattCharacteristic
)

@SuppressLint("MissingPermission")
@Composable
fun BleScannerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val bm = remember { context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager }
    val adapter = bm.adapter
    val requiredPerms = remember { PermissionUtils.requiredBlePermissions() }
    var hasPerms by remember { mutableStateOf(PermissionUtils.hasAllPermissions(context, requiredPerms)) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPerms = PermissionUtils.hasAllPermissions(context, requiredPerms)
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var scanning by remember { mutableStateOf(false) }
    var filterQuery by remember { mutableStateOf("") }
    var onlyConnectable by remember { mutableStateOf(false) }
    val devicesMap = remember { mutableStateMapOf<String, BleDeviceItem>() }

    // GATT state
    var activeGatt by remember { mutableStateOf<BluetoothGatt?>(null) }
    var gattStatus by remember { mutableStateOf("Niet verbonden") }
    var connectedDeviceLabel by remember { mutableStateOf("") }
    val gattChars = remember { mutableStateListOf<GattCharItem>() }
    val gattLogs = remember { mutableStateListOf<String>() }
    var writeHexInput by remember { mutableStateOf("01") }
    var selectedChar by remember { mutableStateOf<GattCharItem?>(null) }

    val scanCallback = remember {
        object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val dev = result.device
                val rec = result.scanRecord
                val mfgBuilder = StringBuilder()
                rec?.manufacturerSpecificData?.let { sparse ->
                    for (i in 0 until sparse.size()) {
                        val id = sparse.keyAt(i)
                        val bytes = sparse.valueAt(i) ?: continue
                        mfgBuilder.append("0x%04X:%s ".format(id, HexUtils.bytesToHex(bytes)))
                    }
                }
                val item = BleDeviceItem(
                    address = dev.address,
                    name = rec?.deviceName ?: try { dev.name } catch (_: Exception) { null } ?: "",
                    rssi = result.rssi,
                    connectable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) result.isConnectable else true,
                    txPower = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && result.txPower != ScanResult.TX_POWER_NOT_PRESENT) result.txPower else null,
                    serviceUuids = rec?.serviceUuids?.map { it.uuid.toString() } ?: emptyList(),
                    manufacturerHex = mfgBuilder.toString().trim(),
                    device = dev
                )
                devicesMap[dev.address] = item
            }
        }
    }

    fun startStopScan(start: Boolean) {
        val scanner = adapter?.bluetoothLeScanner ?: return
        if (!hasPerms || adapter?.isEnabled != true) return
        try {
            if (start) {
                devicesMap.clear()
                val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
                scanner.startScan(null, settings, scanCallback)
                scanning = true
            } else {
                scanner.stopScan(scanCallback)
                scanning = false
            }
        } catch (_: Exception) {
            scanning = false
        }
    }

    fun connectGattTo(item: BleDeviceItem) {
        activeGatt?.close()
        gattChars.clear()
        gattLogs.clear()
        selectedChar = null
        connectedDeviceLabel = "${item.name.ifBlank { "BLE Device" }} (${item.address})"
        gattStatus = "Verbinden..."
        selectedTab = 1
        startStopScan(false)

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gattStatus = "Verbonden — services ontdekken..."
                    gattLogs.add(0, "Verbonden met ${gatt.device.address}")
                    gatt.discoverServices()
                } else {
                    gattStatus = "Verbinding verbroken (status $status)"
                    gattLogs.add(0, "Verbroken (status $status)")
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                gattChars.clear()
                gatt.services.forEach { svc ->
                    svc.characteristics.forEach { ch ->
                        gattChars.add(GattCharItem(svc.uuid.toString(), ch.uuid.toString(), ch.properties, characteristic = ch))
                    }
                }
                gattStatus = "${gatt.services.size} services · ${gattChars.size} characteristics"
                gattLogs.add(0, "Services ontdekt: ${gatt.services.size}")
            }

            @Deprecated("Deprecated in Java")
            override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                val value = characteristic.value ?: ByteArray(0)
                updateCharValue(gattChars, characteristic.uuid.toString(), value)
                gattLogs.add(0, "READ ${shortUuid(characteristic.uuid)}: ${HexUtils.bytesToHex(value, " ")} (${HexUtils.bytesToAscii(value)})")
            }

            override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                updateCharValue(gattChars, characteristic.uuid.toString(), value)
                gattLogs.add(0, "READ ${shortUuid(characteristic.uuid)}: ${HexUtils.bytesToHex(value, " ")} (${HexUtils.bytesToAscii(value)})")
            }

            @Deprecated("Deprecated in Java")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                val value = characteristic.value ?: ByteArray(0)
                updateCharValue(gattChars, characteristic.uuid.toString(), value)
                gattLogs.add(0, "NOTIFY ${shortUuid(characteristic.uuid)}: ${HexUtils.bytesToHex(value, " ")}")
            }

            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
                updateCharValue(gattChars, characteristic.uuid.toString(), value)
                gattLogs.add(0, "NOTIFY ${shortUuid(characteristic.uuid)}: ${HexUtils.bytesToHex(value, " ")}")
            }

            override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                gattLogs.add(0, "WRITE ${shortUuid(characteristic.uuid)} status=$status")
            }
        }

        activeGatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            item.device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        } else {
            item.device.connectGatt(context, false, callback)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            startStopScan(false)
            activeGatt?.close()
        }
    }

    val filtered = devicesMap.values
        .filter { (!onlyConnectable || it.connectable) }
        .filter {
            filterQuery.isBlank() ||
                it.name.contains(filterQuery, ignoreCase = true) ||
                it.address.contains(filterQuery, ignoreCase = true)
        }
        .sortedByDescending { it.rssi }

    Column(modifier = Modifier.fillMaxSize().background(OmniColors.Background)) {
        OmniTopBar(
            title = "BLE Scanner",
            subtitle = "${devicesMap.size} devices gevonden",
            onBack = onBack,
            actions = {
                if (hasPerms && adapter?.isEnabled == true) {
                    TextButton(onClick = { startStopScan(!scanning) }) {
                        Text(
                            if (scanning) "STOP" else "SCAN",
                            color = if (scanning) OmniColors.AccentRed else OmniColors.AccentGreen,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        )

        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = OmniColors.Background,
            indicator = { pos ->
                TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(pos[selectedTab]), color = OmniColors.AccentBlue)
            }
        ) {
            listOf("Scanner", "GATT Explorer").forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = {
                        Text(
                            title,
                            fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Normal,
                            color = if (selectedTab == idx) OmniColors.AccentBlue else OmniColors.TextSecondary
                        )
                    }
                )
            }
        }

        if (!hasPerms) {
            Box(Modifier.padding(14.dp)) {
                PermissionBanner(
                    title = "Bluetooth toestemming vereist",
                    description = "Geef toestemming om BLE-apparaten te scannen en GATT-data te lezen/schrijven.",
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
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = filterQuery,
                                onValueChange = { filterQuery = it },
                                label = { Text("Filter naam / MAC") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = onlyConnectable,
                                onClick = { onlyConnectable = !onlyConnectable },
                                label = { Text("Connect", fontSize = 11.sp) }
                            )
                        }
                    }

                    if (adapter == null || !adapter.isEnabled) {
                        item {
                            OmniCard(borderColor = OmniColors.AccentAmber.copy(alpha = 0.5f)) {
                                Text("Schakel Bluetooth in op je toestel om te scannen.", color = OmniColors.AccentAmber)
                            }
                        }
                    }

                    if (filtered.isEmpty() && adapter?.isEnabled == true) {
                        item {
                            OmniCard {
                                Text(
                                    if (scanning) "Scannen naar BLE-apparaten..." else "Druk op SCAN om Bluetooth LE-apparaten in de buurt te ontdekken.",
                                    fontSize = 13.sp,
                                    color = OmniColors.TextSecondary
                                )
                            }
                        }
                    }

                    items(filtered, key = { it.address }) { dev ->
                        OmniCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        dev.name.ifBlank { "<Onbekend BLE>" },
                                        fontWeight = FontWeight.Bold,
                                        color = if (dev.name.isBlank()) OmniColors.TextSecondary else OmniColors.TextPrimary
                                    )
                                    Text(dev.address, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OmniColors.TextMuted)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        "${dev.rssi} dBm",
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = OmniColors.signalColor(dev.rssi)
                                    )
                                    if (dev.txPower != null) {
                                        Text("TX ${dev.txPower} dBm", fontSize = 10.sp, color = OmniColors.TextMuted)
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            SignalStrengthBar(dev.rssi, Modifier.fillMaxWidth())
                            if (dev.manufacturerHex.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text("Mfg: ${dev.manufacturerHex}", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = OmniColors.AccentTeal)
                            }
                            if (dev.serviceUuids.isNotEmpty()) {
                                Text("Services: ${dev.serviceUuids.take(2).joinToString { shortUuid(UUID.fromString(it)) }}", fontSize = 10.sp, color = OmniColors.TextSecondary)
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                StatusPill(
                                    if (dev.connectable) "CONNECTABLE" else "BEACON",
                                    if (dev.connectable) OmniColors.AccentGreen else OmniColors.TextMuted
                                )
                                if (dev.connectable) {
                                    OutlinedButton(
                                        onClick = { connectGattTo(dev) },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                                    ) {
                                        Text("GATT", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }

                    // Paired classic BT devices
                    if (hasPerms && adapter != null) {
                        val bonded = try { adapter.bondedDevices?.toList() ?: emptyList() } catch (_: Exception) { emptyList() }
                        if (bonded.isNotEmpty()) {
                            item { SectionHeader("Gekoppelde Bluetooth Apparaten (${bonded.size})", Icons.Default.BluetoothConnected) }
                            items(bonded, key = { "bonded_${it.address}" }) { b ->
                                OmniCard {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(try { b.name } catch (_: Exception) { null } ?: "Apparaat", fontWeight = FontWeight.SemiBold, color = OmniColors.TextPrimary)
                                        Text(b.address, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OmniColors.TextMuted)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        OmniCard(borderColor = OmniColors.AccentBlue.copy(alpha = 0.45f)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(connectedDeviceLabel.ifBlank { "Geen apparaat geselecteerd" }, fontWeight = FontWeight.Bold, color = OmniColors.TextPrimary)
                                    Text(gattStatus, fontSize = 12.sp, color = OmniColors.AccentBlue)
                                }
                                if (activeGatt != null) {
                                    OutlinedButton(onClick = {
                                        activeGatt?.disconnect()
                                        activeGatt?.close()
                                        activeGatt = null
                                        gattStatus = "Verbroken"
                                    }) { Text("Sluit", fontSize = 12.sp) }
                                }
                            }
                        }
                    }

                    if (selectedChar != null) {
                        item {
                            val sc = selectedChar!!
                            OmniCard(borderColor = OmniColors.Primary.copy(alpha = 0.5f)) {
                                Text("Schrijven naar ${shortUuid(UUID.fromString(sc.charUuid))}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = OmniColors.Primary)
                                Spacer(Modifier.height(6.dp))
                                OutlinedTextField(
                                    value = writeHexInput,
                                    onValueChange = { writeHexInput = it.uppercase() },
                                    label = { Text("Hex data (of ASCII)") },
                                    modifier = Modifier.fillMaxWidth(),
                                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace)
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        val gatt = activeGatt ?: return@Button
                                        val bytes = HexUtils.hexToBytesOrNull(writeHexInput)
                                            ?: writeHexInput.toByteArray(StandardCharsets.UTF_8)
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            gatt.writeCharacteristic(sc.characteristic, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
                                        } else {
                                            @Suppress("DEPRECATION")
                                            sc.characteristic.value = bytes
                                            @Suppress("DEPRECATION")
                                            gatt.writeCharacteristic(sc.characteristic)
                                        }
                                        Toast.makeText(context, "Write verzonden (${bytes.size}B)", Toast.LENGTH_SHORT).show()
                                    }) { Text("Write Hex") }
                                    OutlinedButton(onClick = { selectedChar = null }) { Text("Annuleren") }
                                }
                            }
                        }
                    }

                    items(gattChars) { item ->
                        val props = item.properties
                        val canRead = (props and BluetoothGattCharacteristic.PROPERTY_READ) != 0
                        val canWrite = (props and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0
                        val canNotify = (props and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0

                        OmniCard {
                            Text("SVC ${shortUuid(UUID.fromString(item.serviceUuid))}", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = OmniColors.TextMuted)
                            Text("CHR ${item.charUuid}", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OmniColors.Primary)
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                if (canRead) StatusPill("READ", OmniColors.AccentGreen)
                                if (canWrite) StatusPill("WRITE", OmniColors.AccentAmber)
                                if (canNotify) StatusPill("NOTIFY", OmniColors.AccentPurple)
                            }
                            if (item.lastValueHex.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                Text("HEX: ${item.lastValueHex}  |  ASCII: ${item.lastValueAscii}", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OmniColors.TextPrimary)
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (canRead) {
                                    OutlinedButton(onClick = { activeGatt?.readCharacteristic(item.characteristic) }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                                        Text("Read", fontSize = 11.sp)
                                    }
                                }
                                if (canWrite) {
                                    OutlinedButton(onClick = { selectedChar = item }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                                        Text("Write", fontSize = 11.sp)
                                    }
                                }
                                if (canNotify) {
                                    OutlinedButton(onClick = {
                                        val gatt = activeGatt ?: return@OutlinedButton
                                        gatt.setCharacteristicNotification(item.characteristic, true)
                                        val cccd = item.characteristic.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
                                        if (cccd != null) {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                                            } else {
                                                @Suppress("DEPRECATION")
                                                cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                                                @Suppress("DEPRECATION")
                                                gatt.writeDescriptor(cccd)
                                            }
                                        }
                                        gattLogs.add(0, "Subscribed to ${shortUuid(UUID.fromString(item.charUuid))}")
                                    }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                                        Text("Notify", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                    if (gattLogs.isNotEmpty()) {
                        item { SectionHeader("GATT Log", Icons.Default.Terminal) }
                        items(gattLogs.take(40)) { line ->
                            Text(line, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OmniColors.TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

private fun updateCharValue(list: MutableList<GattCharItem>, uuid: String, bytes: ByteArray) {
    val idx = list.indexOfFirst { it.charUuid.equals(uuid, ignoreCase = true) }
    if (idx >= 0) {
        list[idx] = list[idx].copy(
            lastValueHex = HexUtils.bytesToHex(bytes, " "),
            lastValueAscii = HexUtils.bytesToAscii(bytes)
        )
    }
}

private fun shortUuid(uuid: UUID): String {
    val s = uuid.toString().uppercase()
    return if (s.endsWith("-0000-1000-8000-00805F9B34FB") && s.startsWith("0000")) {
        "0x" + s.substring(4, 8)
    } else s.take(8)
}
