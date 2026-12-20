package com.omnitool.app.cellular

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telephony.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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

data class CellSnapshot(
    val tech: String,
    val registered: Boolean,
    val dbm: Int,
    val cellId: String,
    val tacOrLac: String,
    val pciOrPsc: String,
    val arfcn: String,
    val extra: String
)

@SuppressLint("MissingPermission")
@Composable
fun CellularScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val tm = remember { context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager }
    val requiredPerms = remember { PermissionUtils.requiredCellularPermissions() }
    var hasPerms by remember { mutableStateOf(PermissionUtils.hasAllPermissions(context, requiredPerms)) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPerms = PermissionUtils.hasAllPermissions(context, requiredPerms)
    }

    var operatorName by remember { mutableStateOf("-") }
    var simOperator by remember { mutableStateOf("-") }
    var dataTypeLabel by remember { mutableStateOf("-") }
    var roaming by remember { mutableStateOf(false) }
    var cells by remember { mutableStateOf<List<CellSnapshot>>(emptyList()) }
    var rsrpHistory by remember { mutableStateOf<List<Int>>(emptyList()) }

    fun refresh() {
        operatorName = tm.networkOperatorName.ifBlank { "-" }
        simOperator = tm.simOperatorName.ifBlank { "-" }
        roaming = tm.isNetworkRoaming
        if (!hasPerms) return
        dataTypeLabel = try {
            networkTypeName(tm.dataNetworkType)
        } catch (_: Exception) { "-" }
        val parsed = try {
            tm.allCellInfo?.mapNotNull { it.toSnapshot() } ?: emptyList()
        } catch (_: Exception) { emptyList() }
        cells = parsed.sortedByDescending { it.registered }
        val serving = cells.firstOrNull { it.registered && it.dbm in -150..-20 }
        if (serving != null) {
            rsrpHistory = (rsrpHistory + serving.dbm).takeLast(60)
        }
    }

    LaunchedEffect(hasPerms) {
        while (true) {
            refresh()
            delay(2500)
        }
    }

    val servingCell = cells.firstOrNull { it.registered }

    Column(modifier = Modifier.fillMaxSize().background(OmniColors.Background)) {
        OmniTopBar(
            title = "Mobiel Signaal",
            subtitle = "$operatorName · $dataTypeLabel",
            onBack = onBack,
            actions = {
                IconButton(onClick = { refresh() }) {
                    Icon(Icons.Default.Refresh, "Refresh", tint = OmniColors.AccentAmber)
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!hasPerms) {
                item {
                    PermissionBanner(
                        title = "Locatie & Telefoon toestemming vereist",
                        description = "Android vereist deze rechten om 4G/5G-celinformatie, RSRP en buurcellen uit te lezen.",
                        onRequest = { permLauncher.launch(requiredPerms) }
                    )
                }
            }

            item {
                OmniCard(borderColor = OmniColors.AccentAmber.copy(alpha = 0.45f)) {
                    SectionHeader("Operator & Verbinding", Icons.Default.CellTower)
                    KeyValueRow("Netwerk Operator", operatorName, OmniColors.AccentAmber)
                    KeyValueRow("SIM Operator", simOperator)
                    KeyValueRow("Radio Type", dataTypeLabel, OmniColors.Primary)
                    KeyValueRow("Roaming", if (roaming) "Ja" else "Nee", if (roaming) OmniColors.AccentAmber else OmniColors.AccentGreen)
                    if (servingCell != null) {
                        Spacer(Modifier.height(6.dp))
                        KeyValueRow("Serving Cell ID", servingCell.cellId, OmniColors.AccentGreen)
                        KeyValueRow("TAC / LAC", servingCell.tacOrLac)
                        KeyValueRow("PCI / PSC", servingCell.pciOrPsc)
                        KeyValueRow("ARFCN", servingCell.arfcn)
                        KeyValueRow("Signaal", "${servingCell.dbm} dBm", OmniColors.signalColor(servingCell.dbm))
                        KeyValueRow("Details", servingCell.extra)
                    }
                }
            }

            if (rsrpHistory.size >= 2) {
                item {
                    OmniCard {
                        SectionHeader("Live Signaalverloop", Icons.Default.ShowChart)
                        val gridColor = OmniColors.Border
                        val lineColor = OmniColors.Primary
                        Canvas(modifier = Modifier.fillMaxWidth().height(150.dp)) {
                            val w = size.width
                            val h = size.height
                            val minDb = -130f
                            val maxDb = -50f
                            listOf(-60, -85, -110).forEach { db ->
                                val y = h - ((db - minDb) / (maxDb - minDb)) * h
                                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                            }
                            val path = Path()
                            rsrpHistory.forEachIndexed { idx, v ->
                                val x = (idx.toFloat() / (rsrpHistory.size - 1).coerceAtLeast(1)) * w
                                val y = h - (((v.toFloat() - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)) * h
                                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            drawPath(path, color = lineColor, style = Stroke(width = 4f))
                        }
                    }
                }
            }

            item { SectionHeader("Gedetecteerde Cellen (${cells.size})", Icons.Default.CellTower) }

            if (cells.isEmpty()) {
                item {
                    OmniCard {
                        Text("Geen mobiele cellen gerapporteerd (mogelijk geen SIM of vliegtuigmodus).", color = OmniColors.TextSecondary, fontSize = 13.sp)
                    }
                }
            }

            items(cells) { c ->
                OmniCard(borderColor = if (c.registered) OmniColors.AccentGreen.copy(alpha = 0.5f) else OmniColors.Border) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            StatusPill(c.tech, if (c.registered) OmniColors.AccentGreen else OmniColors.Primary)
                            if (c.registered) StatusPill("SERVING", OmniColors.AccentAmber)
                        }
                        Text("${c.dbm} dBm", fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = OmniColors.signalColor(c.dbm))
                    }
                    Spacer(Modifier.height(6.dp))
                    SignalStrengthBar(rssi = c.dbm, minRssi = -130, maxRssi = -55, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    Text("CID: ${c.cellId}  ·  TAC/LAC: ${c.tacOrLac}  ·  PCI: ${c.pciOrPsc}  ·  ARFCN: ${c.arfcn}", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = OmniColors.TextSecondary)
                    if (c.extra.isNotBlank()) Text(c.extra, fontSize = 10.sp, color = OmniColors.TextMuted)
                }
            }
        }
    }
}

private fun CellInfo.toSnapshot(): CellSnapshot? = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && this is CellInfoNr -> {
        val id = cellIdentity as CellIdentityNr
        val sig = cellSignalStrength as CellSignalStrengthNr
        CellSnapshot(
            tech = "5G NR",
            registered = isRegistered,
            dbm = sig.ssRsrp,
            cellId = id.nci.takeIf { it != CellInfo.UNAVAILABLE_LONG }?.toString() ?: "-",
            tacOrLac = id.tac.takeIf { it != CellInfo.UNAVAILABLE }?.toString() ?: "-",
            pciOrPsc = id.pci.takeIf { it != CellInfo.UNAVAILABLE }?.toString() ?: "-",
            arfcn = id.nrarfcn.takeIf { it != CellInfo.UNAVAILABLE }?.toString() ?: "-",
            extra = "RSRQ: ${sig.ssRsrq} dB · SINR: ${sig.ssSinr} dB"
        )
    }
    this is CellInfoLte -> {
        val id = cellIdentity
        val sig = cellSignalStrength
        CellSnapshot(
            tech = "4G LTE",
            registered = isRegistered,
            dbm = sig.dbm,
            cellId = id.ci.takeIf { it != CellInfo.UNAVAILABLE }?.toString() ?: "-",
            tacOrLac = id.tac.takeIf { it != CellInfo.UNAVAILABLE }?.toString() ?: "-",
            pciOrPsc = id.pci.takeIf { it != CellInfo.UNAVAILABLE }?.toString() ?: "-",
            arfcn = id.earfcn.takeIf { it != CellInfo.UNAVAILABLE }?.toString() ?: "-",
            extra = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) "RSRQ: ${sig.rsrq} · RSSNR: ${sig.rssnr}" else "ASU: ${sig.asuLevel}"
        )
    }
    this is CellInfoWcdma -> {
        val id = cellIdentity
        val sig = cellSignalStrength
        CellSnapshot(
            tech = "3G WCDMA",
            registered = isRegistered,
            dbm = sig.dbm,
            cellId = id.cid.takeIf { it != CellInfo.UNAVAILABLE }?.toString() ?: "-",
            tacOrLac = id.lac.takeIf { it != CellInfo.UNAVAILABLE }?.toString() ?: "-",
            pciOrPsc = id.psc.takeIf { it != CellInfo.UNAVAILABLE }?.toString() ?: "-",
            arfcn = id.uarfcn.takeIf { it != CellInfo.UNAVAILABLE }?.toString() ?: "-",
            extra = "ASU: ${sig.asuLevel}"
        )
    }
    this is CellInfoGsm -> {
        val id = cellIdentity
        val sig = cellSignalStrength
        CellSnapshot(
            tech = "2G GSM",
            registered = isRegistered,
            dbm = sig.dbm,
            cellId = id.cid.takeIf { it != CellInfo.UNAVAILABLE }?.toString() ?: "-",
            tacOrLac = id.lac.takeIf { it != CellInfo.UNAVAILABLE }?.toString() ?: "-",
            pciOrPsc = "-",
            arfcn = id.arfcn.takeIf { it != CellInfo.UNAVAILABLE }?.toString() ?: "-",
            extra = "ASU: ${sig.asuLevel}"
        )
    }
    else -> null
}

private fun networkTypeName(type: Int): String = when (type) {
    TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
    TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
    TelephonyManager.NETWORK_TYPE_HSPAP, TelephonyManager.NETWORK_TYPE_HSPA, TelephonyManager.NETWORK_TYPE_UMTS -> "3G UMTS/HSPA"
    TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_GPRS -> "2G GSM/EDGE"
    TelephonyManager.NETWORK_TYPE_IWLAN -> "WiFi Calling (IWLAN)"
    else -> "Code $type"
}
