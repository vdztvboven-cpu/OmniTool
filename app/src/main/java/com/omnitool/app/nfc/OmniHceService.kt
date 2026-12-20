package com.omnitool.app.nfc

import android.content.Context
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.cardemulation.HostApduService
import android.os.Bundle
import com.omnitool.app.util.HexUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class HceMode {
    TYPE4_NDEF,
    CUSTOM_APDU
}

data class HceRule(
    val id: Long,
    val matchPrefixHex: String,
    val responseHex: String,
    val description: String = ""
)

data class HceLogEntry(
    val timestamp: String,
    val direction: String, // RX / TX / SYS
    val hex: String,
    val note: String
)

object HceStateManager {
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _mode = MutableStateFlow(HceMode.TYPE4_NDEF)
    val mode: StateFlow<HceMode> = _mode.asStateFlow()

    private val _ndefType = MutableStateFlow("URL") // URL or TEXT
    val ndefType: StateFlow<String> = _ndefType.asStateFlow()

    private val _ndefPayload = MutableStateFlow("https://github.com")
    val ndefPayload: StateFlow<String> = _ndefPayload.asStateFlow()

    private val _defaultResponseHex = MutableStateFlow("6A82")
    val defaultResponseHex: StateFlow<String> = _defaultResponseHex.asStateFlow()

    private val _rules = MutableStateFlow(
        listOf(
            HceRule(1L, "00A4040009F04F4D4E49544F4F4C", "4F4D4E49544F4F4C9000", "Select OmniTool AID"),
            HceRule(2L, "00A4040007F0010203040506", "48454C4C4F9000", "Select Demo AID (HELLO)"),
            HceRule(3L, "00B0", "DEADBEEF9000", "READ BINARY custom"),
            HceRule(4L, "80CA", "010203049000", "GET DATA custom")
        )
    )
    val rules: StateFlow<List<HceRule>> = _rules.asStateFlow()

    private val _logs = MutableStateFlow<List<HceLogEntry>>(emptyList())
    val logs: StateFlow<List<HceLogEntry>> = _logs.asStateFlow()

    fun init(@Suppress("UNUSED_PARAMETER") context: Context) {
        // Ready for future persistence
    }

    fun setEnabled(value: Boolean) {
        _enabled.value = value
        appendLog("SYS", "", if (value) "HCE Emulatie gestart (${_mode.value})" else "HCE Emulatie gepauzeerd")
    }

    fun setMode(mode: HceMode) {
        _mode.value = mode
        appendLog("SYS", "", "Modus gewijzigd naar ${mode.name}")
    }

    fun updateNdef(type: String, payload: String) {
        _ndefType.value = type
        _ndefPayload.value = payload
    }

    fun setDefaultResponse(hex: String) {
        _defaultResponseHex.value = hex
    }

    fun addRule(prefixHex: String, responseHex: String, description: String) {
        val cleanPrefix = prefixHex.replace(Regex("[^0-9a-fA-F]"), "").uppercase()
        val cleanResp = responseHex.replace(Regex("[^0-9a-fA-F]"), "").uppercase()
        if (cleanPrefix.isEmpty() || cleanResp.isEmpty()) return
        val nextId = (_rules.value.maxOfOrNull { it.id } ?: 0L) + 1L
        _rules.value = _rules.value + HceRule(nextId, cleanPrefix, cleanResp, description)
    }

    fun removeRule(id: Long) {
        _rules.value = _rules.value.filterNot { it.id == id }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    fun appendLog(direction: String, hex: String, note: String) {
        val entry = HceLogEntry(timeFmt.format(Date()), direction, hex, note)
        _logs.value = (listOf(entry) + _logs.value).take(200)
    }

    fun buildType4NdefFile(): ByteArray {
        val payload = _ndefPayload.value.trim()
        val record = if (_ndefType.value == "URL") {
            NdefRecord.createUri(if (payload.isEmpty()) "https://example.com" else payload)
        } else {
            NdefRecord.createTextRecord("en", if (payload.isEmpty()) "OmniTool HCE" else payload)
        }
        val msgBytes = NdefMessage(arrayOf(record)).toByteArray()
        val len = msgBytes.size
        return byteArrayOf(((len shr 8) and 0xFF).toByte(), (len and 0xFF).toByte()) + msgBytes
    }
}

class OmniHceService : HostApduService() {
    companion object {
        private val SW_OK = byteArrayOf(0x90.toByte(), 0x00.toByte())
        private val SW_FILE_NOT_FOUND = byteArrayOf(0x6A.toByte(), 0x82.toByte())
        private val SW_WRONG_LENGTH = byteArrayOf(0x67.toByte(), 0x00.toByte())
        private val SW_NOT_ALLOWED = byteArrayOf(0x69.toByte(), 0x86.toByte())

        // Standard NFC Forum Type 4 Tag Capability Container (E103)
        private val CC_FILE = byteArrayOf(
            0x00, 0x0F,       // CCLEN: 15 bytes
            0x20,             // Mapping Version 2.0
            0x00, 0x3B,       // MLe: max R-APDU data size
            0x00, 0x34,       // MLc: max C-APDU data size
            0x04, 0x06,       // NDEF File Control TLV (Tag=04, Len=06)
            0xE1.toByte(), 0x04, // File ID E104
            0x04, 0x00,       // Max NDEF size: 1024 bytes
            0x00,             // Read access without security
            0xFF.toByte()     // Write access denied (read-only)
        )

        private const val SELECT_NDEF_APP = "00A4040007D2760000850101"
        private const val SELECT_CC_FILE = "00A4000C02E103"
        private const val SELECT_NDEF_FILE = "00A4000C02E104"
    }

    private var selectedFile: Int = 0 // 0=none, 1=CC, 2=NDEF

    override fun processCommandApdu(commandApdu: ByteArray?, extras: Bundle?): ByteArray {
        if (commandApdu == null || commandApdu.isEmpty()) return SW_WRONG_LENGTH
        val hex = HexUtils.bytesToHex(commandApdu)

        if (!HceStateManager.enabled.value) {
            HceStateManager.appendLog("RX", hex, "Ontvangen terwijl HCE gepauzeerd is")
            return SW_NOT_ALLOWED
        }

        HceStateManager.appendLog("RX", hex, describeIncoming(hex))

        val response = when (HceStateManager.mode.value) {
            HceMode.TYPE4_NDEF -> handleType4Ndef(commandApdu, hex)
            HceMode.CUSTOM_APDU -> handleCustomApdu(hex)
        }

        val respHex = HexUtils.bytesToHex(response)
        val note = if (response.size >= 2) {
            val sw1 = response[response.size - 2].toInt() and 0xFF
            val sw2 = response[response.size - 1].toInt() and 0xFF
            HexUtils.decodeIso7816StatusWord(sw1, sw2)
        } else "Raw"
        HceStateManager.appendLog("TX", respHex, note)
        return response
    }

    private fun handleType4Ndef(apdu: ByteArray, hex: String): ByteArray {
        if (hex.startsWith(SELECT_NDEF_APP)) {
            selectedFile = 0
            return SW_OK
        }
        if (hex.startsWith(SELECT_CC_FILE) || hex == "00A4000002E103") {
            selectedFile = 1
            return SW_OK
        }
        if (hex.startsWith(SELECT_NDEF_FILE) || hex == "00A4000002E104") {
            selectedFile = 2
            return SW_OK
        }
        // READ BINARY: 00 B0 [offsetH] [offsetL] [Le]
        if (apdu.size >= 5 && apdu[0] == 0x00.toByte() && apdu[1] == 0xB0.toByte()) {
            val offset = ((apdu[2].toInt() and 0xFF) shl 8) or (apdu[3].toInt() and 0xFF)
            val leRaw = apdu[4].toInt() and 0xFF
            val le = if (leRaw == 0) 256 else leRaw
            val fileBytes = when (selectedFile) {
                1 -> CC_FILE
                2 -> HceStateManager.buildType4NdefFile()
                else -> return SW_FILE_NOT_FOUND
            }
            if (offset >= fileBytes.size) return SW_WRONG_LENGTH
            val end = minOf(offset + le, fileBytes.size)
            return fileBytes.copyOfRange(offset, end) + SW_OK
        }
        // Fallback to custom rules if reader selects OmniTool or custom AID
        return handleCustomApdu(hex)
    }

    private fun handleCustomApdu(hex: String): ByteArray {
        val matched = HceStateManager.rules.value.firstOrNull {
            hex.startsWith(it.matchPrefixHex.uppercase())
        }
        if (matched != null) {
            return HexUtils.hexToBytesOrNull(matched.responseHex) ?: SW_OK
        }
        return HexUtils.hexToBytesOrNull(HceStateManager.defaultResponseHex.value) ?: SW_FILE_NOT_FOUND
    }

    private fun describeIncoming(hex: String): String = when {
        hex.startsWith(SELECT_NDEF_APP) -> "SELECT Type 4 NDEF App"
        hex.startsWith(SELECT_CC_FILE) -> "SELECT CC File (E103)"
        hex.startsWith(SELECT_NDEF_FILE) -> "SELECT NDEF File (E104)"
        hex.startsWith("00B0") -> "READ BINARY"
        hex.startsWith("00A404") -> "SELECT AID"
        else -> {
            val ascii = HexUtils.hexToBytesOrNull(hex)?.let { HexUtils.bytesToAscii(it) } ?: ""
            if (ascii.any { it.isLetterOrDigit() }) "APDU ($ascii)" else "Raw APDU"
        }
    }

    override fun onDeactivated(reason: Int) {
        selectedFile = 0
        val reasonText = when (reason) {
            DEACTIVATION_LINK_LOSS -> "Link verbroken"
            DEACTIVATION_DESELECTED -> "Gedeselecteerd"
            else -> "Gedeactiveerd ($reason)"
        }
        HceStateManager.appendLog("SYS", "", reasonText)
    }
}
