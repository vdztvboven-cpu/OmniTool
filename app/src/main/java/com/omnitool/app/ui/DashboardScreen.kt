package com.omnitool.app.ui

import android.bluetooth.BluetoothManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnitool.app.BuildConfig
import com.omnitool.app.ui.components.OmniCard
import com.omnitool.app.ui.theme.OmniColors
import com.omnitool.app.ui.theme.ThemeController
import com.omnitool.app.ui.theme.ThemeMode

data class ToolModule(
    val route: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val badge: String
)

private val modules = listOf(
    ToolModule("nfc", "NFC Studio", "Raw dump, hex editor, APDU & HCE", Icons.Default.Nfc, "RF"),
    ToolModule("wifi", "WiFi Analyzer", "Spectrum, kanalen & signaal", Icons.Default.Wifi, "2.4/5/6G"),
    ToolModule("ble", "BLE Scanner", "Devices, RSSI & GATT R/W", Icons.Default.Bluetooth, "BT LE"),
    ToolModule("serial", "USB Serial", "Arduino, ESP32, CH340, FTDI", Icons.Default.Usb, "UART"),
    ToolModule("terminal", "Terminal", "Lokale shell & snelle commando's", Icons.Default.Terminal, "SH"),
    ToolModule("network", "Netwerk Toolkit", "LAN, Ping, DNS, Ports & WoL", Icons.Default.Hub, "IP"),
    ToolModule("cellular", "Mobiel Signaal", "4G/5G cell, RSRP & buurcellen", Icons.Default.CellTower, "LTE/NR"),
    ToolModule("speedtest", "Speedtest", "Download, upload, ping & jitter", Icons.Default.Speed, "NET"),
    ToolModule("hwtools", "Hardware & RF", "RF calc, codec, hash & pinouts", Icons.Default.Memory, "HW")
)

@Composable
fun DashboardScreen(onOpenModule: (String) -> Unit) {
    val context = LocalContext.current
    val themeMode by ThemeController.mode.collectAsState()
    val nfcAdapter = remember { NfcAdapter.getDefaultAdapter(context) }

    val nfcOk = nfcAdapter?.isEnabled == true
    val nfcLabel = when {
        nfcAdapter == null -> "N/A"
        nfcOk -> "Aan"
        else -> "Uit"
    }
    val wifiOk = remember { isWifiEnabled(context) }
    val bleOk = remember { isBleEnabled(context) }
    val netLabel = remember { readNetworkType(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OmniColors.Background)
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(span = { GridItemSpan(2) }) {
                Column(modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "OmniTool",
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.5).sp,
                                color = OmniColors.TextPrimary
                            )
                            Text(
                                text = "Hardware, RF & Network Suite · v${BuildConfig.VERSION_NAME}",
                                fontSize = 12.sp,
                                color = OmniColors.TextSecondary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = OmniColors.Surface,
                            border = BorderStroke(1.dp, OmniColors.Border),
                            modifier = Modifier.clickable { ThemeController.toggle(context) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = if (themeMode == ThemeMode.DARK) Icons.Default.LightMode else Icons.Default.DarkMode,
                                    contentDescription = "Thema wisselen",
                                    tint = OmniColors.TextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (themeMode == ThemeMode.DARK) "Wit" else "Zwart",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = OmniColors.TextPrimary
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    OmniCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            StatusItem("NFC", nfcLabel, nfcOk)
                            StatusItem("WiFi", if (wifiOk) "Aan" else "Uit", wifiOk)
                            StatusItem("BLE", if (bleOk) "Aan" else "Uit", bleOk)
                            StatusItem("Netwerk", netLabel, netLabel != "Offline")
                        }
                    }
                }
            }

            item(span = { GridItemSpan(2) }) {
                Text(
                    text = "TOOLS",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    color = OmniColors.TextMuted,
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                )
            }

            items(modules) { tool ->
                ToolTile(tool = tool, onClick = { onOpenModule(tool.route) })
            }

            item(span = { GridItemSpan(2) }) {
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun StatusItem(label: String, value: String, ok: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            fontSize = 10.sp,
            color = OmniColors.TextMuted
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            color = if (ok) OmniColors.TextPrimary else OmniColors.TextMuted
        )
    }
}

@Composable
private fun ToolTile(tool: ToolModule, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(132.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = OmniColors.Surface,
        border = BorderStroke(1.dp, OmniColors.Border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(OmniColors.SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = tool.icon,
                        contentDescription = tool.title,
                        tint = OmniColors.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = tool.badge,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    color = OmniColors.TextMuted
                )
            }

            Column {
                Text(
                    text = tool.title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = OmniColors.TextPrimary
                )
                Spacer(Modifier.height(2.dp))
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

private fun isWifiEnabled(context: Context): Boolean {
    val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    return wm?.isWifiEnabled == true
}

private fun isBleEnabled(context: Context): Boolean {
    val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    return bm?.adapter?.isEnabled == true
}

private fun readNetworkType(context: Context): String {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return "Offline"
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Offline"
    return when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobiel"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETH"
        else -> "Online"
    }
}
