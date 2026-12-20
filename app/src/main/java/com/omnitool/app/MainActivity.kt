package com.omnitool.app

import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.omnitool.app.ble.BleScannerScreen
import com.omnitool.app.cellular.CellularScreen
import com.omnitool.app.hwtools.HardwareRfScreen
import com.omnitool.app.network.NetworkToolkitScreen
import com.omnitool.app.nfc.NfcSessionManager
import com.omnitool.app.nfc.NfcStudioScreen
import com.omnitool.app.serial.SerialMonitorScreen
import com.omnitool.app.speedtest.SpeedtestScreen
import com.omnitool.app.terminal.TerminalScreen
import com.omnitool.app.ui.DashboardScreen
import com.omnitool.app.ui.theme.OmniColors
import com.omnitool.app.ui.theme.OmniToolTheme
import com.omnitool.app.ui.theme.ThemeController
import com.omnitool.app.ui.theme.ThemeMode
import com.omnitool.app.wifi.WifiAnalyzerScreen

class MainActivity : ComponentActivity() {
    private var nfcAdapter: NfcAdapter? = null
    private var readerModeActive = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        handleNfcIntent(intent)

        setContent {
            val themeMode by ThemeController.mode.collectAsState()
            val isDark = themeMode == ThemeMode.DARK

            LaunchedEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(android.graphics.Color.BLACK)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.WHITE, android.graphics.Color.WHITE)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(android.graphics.Color.BLACK)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.WHITE, android.graphics.Color.WHITE)
                    }
                )
            }

            OmniToolTheme(darkTheme = isDark) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding(),
                    color = OmniColors.Background
                ) {
                    OmniToolNavHost(
                        onEnableNfcReader = { enable -> setReaderMode(enable) }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNfcIntent(intent)
    }

    private fun handleNfcIntent(intent: Intent?) {
        if (intent == null) return
        val tag: Tag? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
        }
        if (tag != null) {
            NfcSessionManager.onTagDiscovered(tag)
        }
    }

    override fun onResume() {
        super.onResume()
        if (readerModeActive) enableReaderModeInternal()
    }

    override fun onPause() {
        super.onPause()
        disableReaderModeInternal()
    }

    private fun setReaderMode(enable: Boolean) {
        readerModeActive = enable
        if (enable) enableReaderModeInternal() else disableReaderModeInternal()
    }

    private fun enableReaderModeInternal() {
        val adapter = nfcAdapter ?: return
        if (!adapter.isEnabled) return
        val flags = NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_NFC_V or
            NfcAdapter.FLAG_READER_NFC_BARCODE or
            NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS or
            NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
        try {
            adapter.enableReaderMode(
                this,
                { tag -> NfcSessionManager.onTagDiscovered(tag) },
                flags,
                null
            )
        } catch (_: Exception) {
        }
    }

    private fun disableReaderModeInternal() {
        try {
            nfcAdapter?.disableReaderMode(this)
        } catch (_: Exception) {
        }
    }
}

@Composable
private fun OmniToolNavHost(onEnableNfcReader: (Boolean) -> Unit) {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = "dashboard") {
        composable("dashboard") {
            DashboardScreen(onOpenModule = { route -> navController.navigate(route) })
        }
        composable("nfc") {
            NfcStudioScreen(
                onBack = { navController.popBackStack() },
                onReaderModeToggle = onEnableNfcReader
            )
        }
        composable("wifi") {
            WifiAnalyzerScreen(onBack = { navController.popBackStack() })
        }
        composable("ble") {
            BleScannerScreen(onBack = { navController.popBackStack() })
        }
        composable("serial") {
            SerialMonitorScreen(onBack = { navController.popBackStack() })
        }
        composable("terminal") {
            TerminalScreen(onBack = { navController.popBackStack() })
        }
        composable("network") {
            NetworkToolkitScreen(onBack = { navController.popBackStack() })
        }
        composable("cellular") {
            CellularScreen(onBack = { navController.popBackStack() })
        }
        composable("speedtest") {
            SpeedtestScreen(onBack = { navController.popBackStack() })
        }
        composable("hwtools") {
            HardwareRfScreen(onBack = { navController.popBackStack() })
        }
    }
}
