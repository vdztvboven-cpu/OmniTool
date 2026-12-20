package com.omnitool.app.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.bluetooth.BluetoothManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnitool.app.BuildConfig
import com.omnitool.app.ui.components.OmniCard
import com.omnitool.app.ui.components.StatusPill
import com.omnitool.app.ui.theme.OmniColors

data class ToolModule(
    val route: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val tag: String
)

private val modules = listOf(
    ToolModule(
        route = "nfc",
        title = "NFC Studio",
        subtitle = "Raw dump, Hex editor, APDU & HCE",
        icon = Icons.Default.Nfc,
        accent = OmniColors.Primary,
        tag = "PRO"
    ),
    ToolModule(
        route = "wifi",
        title = "WiFi Analyzer",
        subtitle = "Spectrum, kanalen & signaal",
        icon = Icons.Default.Wifi,
        accent = OmniColors.AccentGreen,
        tag = "2.4/5/6G"
    ),
    ToolModule(
        route = "ble",
        title = "BLE Scanner",
        subtitle = "Devices, RSSI & GATT R/W",
        icon = Icons.Default.Bluetooth,
        accent = OmniColors.AccentBlue,
        tag = "GATT"
    ),
    ToolModule(
        route = "network",
        title = "Netwerk Toolkit",
        subtitle = "LAN, Ping, DNS, Ports, WoL",
        icon = Icons.Default.Hub,
        accent = OmniColors.AccentPurple,
        tag = "6 TOOLS"
    ),
    ToolModule(
        route = "cellular",
        title = "Mobiel Signaal",
        subtitle = "4G/5G cell, RSRP, band & buren",
        icon = Icons.Default.CellTower,
        accent = OmniColors.AccentAmber,
        tag = "LTE/NR"
    ),
    ToolModule(
        route = "speedtest",
        title = "Speedtest",
        subtitle = "Download, upload, ping & jitter",
        icon = Icons.Default.Speed,
        accent = OmniColors.AccentTeal,
        tag = "LIVE"
    )
)

@Composable
fun DashboardScreen(onOpenModule: (String) -> Unit) {
    val context = LocalContext.current
    val nfcAdapter = remember { NfcAdapter.getDefaultAdapter(context) }
    val nfcStatus = when {
        nfcAdapter == null -> "Geen NFC" to OmniColors.AccentRed
        nfcAdapter.isEnabled -> "Actief" to OmniColors.AccentGreen
        else -> "Uitgeschakeld" to OmniColors.AccentAmber
    }
    val wifiStatus = remember { readWifiBadge(context) }
    val bleStatus = remember { readBleBadge(context) }
    val netType = remember { readNetworkType(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OmniColors.Background)
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(span = { GridItemSpan(2) }) {
                Column(modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "OMNITOOL",
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 2.sp,
                                color = OmniColors.TextPrimary
                            )
                            Text(
                                text = "RF, NFC & Network Hardware Suite",
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = OmniColors.Primary
                            )
                        }
                        StatusPill(
                            text = "v${BuildConfig.VERSION_NAME}",
                            color = OmniColors.Primary
                        )
                    }
                    Spacer(Modifier.height(14.dp))

                    // Hardware status strip
                    OmniCard(
                        borderColor = OmniColors.Border,
                        containerColor = OmniColors.Surface
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            MiniStatusItem("NFC", nfcStatus.first, nfcStatus.second)
                            MiniStatusItem("WiFi", wifiStatus.first, wifiStatus.second)
                            MiniStatusItem("BLE", bleStatus.first, bleStatus.second)
                            MiniStatusItem("Link", netType.first, netType.second)
                        }
                    }
                }
            }

            item(span = { GridItemSpan(2) }) {
                Text(
                    text = "MODULES",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    color = OmniColors.TextSecondary,
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                )
            }

            items(modules) { tool ->
                ToolTile(tool = tool, onClick = { onOpenModule(tool.route) })
            }

            item(span = { GridItemSpan(2) }) {
                Spacer(Modifier.height(4.dp))
                OmniCard(
                    borderColor = OmniColors.Primary.copy(alpha = 0.25f),
                    containerColor = OmniColors.SurfaceElevated
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = OmniColors.Primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Tip: Open NFC Studio en houd een tag tegen de achterkant van je toestel voor raw hex-analyse, NDEF/block-editing of APDU-communicatie.",
                            fontSize = 12.sp,
                            color = OmniColors.TextSecondary,
                            lineHeight = 16.sp
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun MiniStatusItem(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            color = OmniColors.TextMuted
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = color
        )
    }
}

@Composable
private fun ToolTile(tool: ToolModule, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(152.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = OmniColors.Surface,
        border = BorderStroke(1.dp, tool.accent.copy(alpha = 0.30f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            tool.accent.copy(alpha = 0.12f),
                            OmniColors.Surface
                        )
                    )
                )
                .padding(14.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(tool.accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = tool.icon,
                            contentDescription = tool.title,
                            tint = tool.accent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    StatusPill(text = tool.tag, color = tool.accent)
                }

                Column {
                    Text(
                        text = tool.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = OmniColors.TextPrimary
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = tool.subtitle,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        color = OmniColors.TextSecondary,
                        maxLines = 2
                    )
                }
            }
        }
    }
}

private fun readWifiBadge(context: Context): Pair<String, Color> {
    val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        ?: return "N/A" to OmniColors.AccentRed
    return if (wm.isWifiEnabled) "Aan" to OmniColors.AccentGreen else "Uit" to OmniColors.AccentAmber
}

private fun readBleBadge(context: Context): Pair<String, Color> {
    val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    val adapter = bm?.adapter ?: return "N/A" to OmniColors.AccentRed
    return if (adapter.isEnabled) "Aan" to OmniColors.AccentGreen else "Uit" to OmniColors.AccentAmber
}

private fun readNetworkType(context: Context): Pair<String, Color> {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return "Offline" to OmniColors.AccentRed
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Offline" to OmniColors.AccentRed
    return when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi" to OmniColors.Primary
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobiel" to OmniColors.AccentAmber
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETH" to OmniColors.AccentGreen
        else -> "Online" to OmniColors.AccentGreen
    }
}
