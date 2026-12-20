package com.omnitool.app.nfc

import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.Tag
import android.nfc.tech.*
import com.omnitool.app.util.HexUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class NdefRecordInfo(
    val tnf: Short,
    val type: String,
    val payloadHex: String,
    val decodedText: String
)

data class ScannedTagInfo(
    val tag: Tag,
    val uidHex: String,
    val uidColon: String,
    val uidDecLe: String,
    val uidDecBe: String,
    val techs: List<String>,
    val tagTypeLabel: String,
    val details: List<Pair<String, String>>,
    val ndefRecords: List<NdefRecordInfo>,
    val ndefRawHex: String,
    val ndefWritable: Boolean,
    val ndefMaxSize: Int,
    val timestamp: Long = System.currentTimeMillis()
)

data class ApduTranscriptEntry(
    val timestamp: String,
    val tech: String,
    val commandHex: String,
    val responseHex: String,
    val statusNote: String,
    val isError: Boolean = false
)

object NfcSessionManager {
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    val defaultMifareKeys = listOf(
        "FFFFFFFFFFFF",
        "A0A1A2A3A4A5",
        "D3F7D3F7D3F7",
        "000000000000",
        "B0B1B2B3B4B5",
        "4D3A99C351DD",
        "1A982C7E459A",
        "AABBCCDDEEFF",
        "714C5C886E97",
        "587EE5F9350F"
    )

    private val _currentTag = MutableStateFlow<ScannedTagInfo?>(null)
    val currentTag: StateFlow<ScannedTagInfo?> = _currentTag.asStateFlow()

    private val _rawBlocks = MutableStateFlow<List<NfcBlock>>(emptyList())
    val rawBlocks: StateFlow<List<NfcBlock>> = _rawBlocks.asStateFlow()

    private val _statusMessage = MutableStateFlow("Houd een NFC-tag tegen de achterkant van je telefoon...")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private val _apduLog = MutableStateFlow<List<ApduTranscriptEntry>>(emptyList())
    val apduLog: StateFlow<List<ApduTranscriptEntry>> = _apduLog.asStateFlow()

    private val _customKeys = MutableStateFlow(defaultMifareKeys.joinToString("\n"))
    val customKeys: StateFlow<String> = _customKeys.asStateFlow()

    fun setCustomKeys(keysText: String) {
        _customKeys.value = keysText
    }

    fun clearApduLog() {
        _apduLog.value = emptyList()
    }

    fun onTagDiscovered(tag: Tag) {
        val uidBytes = tag.id ?: ByteArray(0)
        val techs = tag.techList.map { it.substringAfterLast('.') }
        val details = mutableListOf<Pair<String, String>>()
        var tagTypeLabel = techs.firstOrNull() ?: "Onbekend"

        // NfcA details
        NfcA.get(tag)?.let { nfcA ->
            val atqa = nfcA.atqa?.let { HexUtils.bytesToHex(it, " ") } ?: "-"
            val sak = "0x%02X".format(nfcA.sak.toInt() and 0xFF)
            details.add("ATQA" to atqa)
            details.add("SAK" to "$sak (${guessNfcAType(nfcA.sak.toInt() and 0xFF)})")
            details.add("NfcA Max Transceive" to "${nfcA.maxTransceiveLength} bytes")
            tagTypeLabel = guessNfcAType(nfcA.sak.toInt() and 0xFF)
        }

        // NfcB details
        NfcB.get(tag)?.let { nfcB ->
            details.add("App Data" to HexUtils.bytesToHex(nfcB.applicationData, " "))
            details.add("Protocol Info" to HexUtils.bytesToHex(nfcB.protocolInfo, " "))
            details.add("NfcB Max Transceive" to "${nfcB.maxTransceiveLength} bytes")
        }

        // NfcF (FeliCa)
        NfcF.get(tag)?.let { nfcF ->
            details.add("Manufacturer" to HexUtils.bytesToHex(nfcF.manufacturer, " "))
            details.add("System Code" to HexUtils.bytesToHex(nfcF.systemCode, " "))
            tagTypeLabel = "FeliCa (NFC-F)"
        }

        // NfcV (ISO 15693)
        NfcV.get(tag)?.let { nfcV ->
            details.add("DSFID" to "0x%02X".format(nfcV.dsfId.toInt() and 0xFF))
            details.add("Response Flags" to "0x%02X".format(nfcV.responseFlags.toInt() and 0xFF))
            tagTypeLabel = "ISO 15693 (NFC-V)"
        }

        // IsoDep
        IsoDep.get(tag)?.let { iso ->
            iso.historicalBytes?.takeIf { it.isNotEmpty() }?.let {
                details.add("Historical Bytes (ATS)" to HexUtils.bytesToHex(it, " "))
            }
            iso.hiLayerResponse?.takeIf { it.isNotEmpty() }?.let {
                details.add("HiLayer Response" to HexUtils.bytesToHex(it, " "))
            }
            details.add("IsoDep Max Transceive" to "${iso.maxTransceiveLength} bytes")
            details.add("Extended APDU" to if (iso.isExtendedLengthApduSupported) "Ja" else "Nee")
        }

        // MIFARE Classic
        MifareClassic.get(tag)?.let { mfc ->
            val typeStr = when (mfc.type) {
                MifareClassic.TYPE_CLASSIC -> "Classic"
                MifareClassic.TYPE_PLUS -> "Plus"
                MifareClassic.TYPE_PRO -> "Pro"
                else -> "Unknown"
            }
            tagTypeLabel = "MIFARE $typeStr ${mfc.size}B"
            details.add("MIFARE Size" to "${mfc.size} bytes")
            details.add("Sectors / Blocks" to "${mfc.sectorCount} sectors / ${mfc.blockCount} blocks")
        }

        // MIFARE Ultralight / NTAG
        MifareUltralight.get(tag)?.let { mfu ->
            tagTypeLabel = when (mfu.type) {
                MifareUltralight.TYPE_ULTRALIGHT -> "MIFARE Ultralight"
                MifareUltralight.TYPE_ULTRALIGHT_C -> "MIFARE Ultralight C"
                else -> "Ultralight / NTAG"
            }
        }

        // NDEF quick check (non-blocking if possible)
        var ndefRecords = emptyList<NdefRecordInfo>()
        var ndefRawHex = ""
        var ndefWritable = false
        var ndefMaxSize = 0
        try {
            Ndef.get(tag)?.let { ndef ->
                ndef.connect()
                ndefWritable = ndef.isWritable
                ndefMaxSize = ndef.maxSize
                val msg = ndef.cachedNdefMessage ?: ndef.ndefMessage
                if (msg != null) {
                    ndefRawHex = HexUtils.bytesToHex(msg.toByteArray(), " ")
                    ndefRecords = msg.records.map { parseNdefRecord(it) }
                }
                ndef.close()
            }
        } catch (_: Exception) {
        }

        val info = ScannedTagInfo(
            tag = tag,
            uidHex = HexUtils.bytesToHex(uidBytes),
            uidColon = HexUtils.bytesToHex(uidBytes, ":"),
            uidDecLe = if (uidBytes.isNotEmpty()) HexUtils.bytesToDecimalLittleEndian(uidBytes) else "-",
            uidDecBe = if (uidBytes.isNotEmpty()) HexUtils.bytesToDecimalBigEndian(uidBytes) else "-",
            techs = techs,
            tagTypeLabel = tagTypeLabel,
            details = details,
            ndefRecords = ndefRecords,
            ndefRawHex = ndefRawHex,
            ndefWritable = ndefWritable,
            ndefMaxSize = ndefMaxSize
        )
        _currentTag.value = info
        _rawBlocks.value = emptyList()
        _statusMessage.value = "Tag gedetecteerd: ${info.tagTypeLabel} (${info.uidColon})"
    }

    fun readRawDump(): Result<List<NfcBlock>> {
        val current = _currentTag.value ?: return Result.failure(IllegalStateException("Geen tag verbonden"))
        val tag = current.tag
        val blocks = mutableListOf<NfcBlock>()

        return try {
            val mfc = MifareClassic.get(tag)
            if (mfc != null) {
                val keys = parseKeys()
                mfc.connect()
                try {
                    for (sector in 0 until mfc.sectorCount) {
                        var authedKey = ""
                        var authed = false
                        for (keyHex in keys) {
                            val keyBytes = HexUtils.hexToBytesOrNull(keyHex) ?: continue
                            if (mfc.authenticateSectorWithKeyA(sector, keyBytes)) {
                                authed = true
                                authedKey = "KeyA:$keyHex"
                                break
                            }
                            if (mfc.authenticateSectorWithKeyB(sector, keyBytes)) {
                                authed = true
                                authedKey = "KeyB:$keyHex"
                                break
                            }
                        }
                        val firstBlock = mfc.sectorToBlock(sector)
                        val count = mfc.getBlockCountInSector(sector)
                        for (i in 0 until count) {
                            val blockIndex = firstBlock + i
                            val isTrailer = i == count - 1
                            if (authed) {
                                try {
                                    val data = mfc.readBlock(blockIndex)
                                    val note = buildString {
                                        if (blockIndex == 0) append("Manufacturer/UID ")
                                        if (isTrailer) append("Trailer [$authedKey]")
                                    }.trim()
                                    blocks.add(
                                        NfcBlock(
                                            sector = sector,
                                            index = blockIndex,
                                            dataHex = HexUtils.bytesToHex(data),
                                            readable = true,
                                            note = note
                                        )
                                    )
                                } catch (e: Exception) {
                                    blocks.add(
                                        NfcBlock(
                                            sector = sector,
                                            index = blockIndex,
                                            dataHex = "READ_ERROR",
                                            readable = false,
                                            note = e.message ?: "Leesfout"
                                        )
                                    )
                                }
                            } else {
                                blocks.add(
                                    NfcBlock(
                                        sector = sector,
                                        index = blockIndex,
                                        dataHex = "LOCKED",
                                        readable = false,
                                        note = if (isTrailer) "Trailer vergrendeld" else "Geen geldige key"
                                    )
                                )
                            }
                        }
                    }
                } finally {
                    safeClose(mfc)
                }
                _rawBlocks.value = blocks
                _statusMessage.value = "MIFARE Classic dump klaar (${blocks.count { it.readable }}/${blocks.size} blocks)"
                return Result.success(blocks)
            }

            val mfu = MifareUltralight.get(tag)
            if (mfu != null) {
                mfu.connect()
                try {
                    // Try GET_VERSION (0x60) to detect NTAG213/215/216 page count
                    var maxPages = 45
                    try {
                        val ver = mfu.transceive(byteArrayOf(0x60.toByte()))
                        if (ver != null && ver.size >= 7) {
                            maxPages = when (ver[6].toInt() and 0xFF) {
                                0x0F -> 45   // NTAG213
                                0x11 -> 135  // NTAG215
                                0x13 -> 231  // NTAG216
                                else -> 45
                            }
                        }
                    } catch (_: Exception) {
                    }

                    var page = 0
                    while (page < maxPages) {
                        try {
                            val data = mfu.readPages(page) // 4 pages (16 bytes)
                            for (p in 0 until 4) {
                                val pIdx = page + p
                                if (pIdx >= maxPages) break
                                val slice = data.copyOfRange(p * 4, p * 4 + 4)
                                val note = when (pIdx) {
                                    0, 1 -> "UID/BCC"
                                    2 -> "Lock/Internal"
                                    3 -> "CC (Capability)"
                                    else -> ""
                                }
                                blocks.add(
                                    NfcBlock(
                                        sector = -1,
                                        index = pIdx,
                                        dataHex = HexUtils.bytesToHex(slice),
                                        readable = true,
                                        note = note
                                    )
                                )
                            }
                            page += 4
                        } catch (_: Exception) {
                            break
                        }
                    }
                } finally {
                    safeClose(mfu)
                }
                _rawBlocks.value = blocks
                _statusMessage.value = "Ultralight/NTAG dump klaar (${blocks.size} pages)"
                return Result.success(blocks)
            }

            val nfcV = NfcV.get(tag)
            if (nfcV != null) {
                nfcV.connect()
                try {
                    val uid = tag.id
                    for (blk in 0 until 64) {
                        try {
                            // Flag 0x22 = addressed + high data rate, Cmd 0x20 = Read Single Block
                            val cmd = byteArrayOf(0x22.toByte(), 0x20.toByte()) + uid + byteArrayOf(blk.toByte())
                            val resp = nfcV.transceive(cmd)
                            if (resp != null && resp.isNotEmpty() && resp[0] == 0x00.toByte()) {
                                val payload = resp.copyOfRange(1, resp.size)
                                blocks.add(NfcBlock(-1, blk, HexUtils.bytesToHex(payload), true, "ISO15693"))
                            } else {
                                break
                            }
                        } catch (_: Exception) {
                            break
                        }
                    }
                } finally {
                    safeClose(nfcV)
                }
                _rawBlocks.value = blocks
                _statusMessage.value = "ISO 15693 dump klaar (${blocks.size} blocks)"
                return Result.success(blocks)
            }

            Result.failure(IllegalStateException("Deze tag ondersteunt geen automatische raw block-dump. Gebruik de APDU Console."))
        } catch (e: Exception) {
            _statusMessage.value = "Dump fout: ${e.message}"
            Result.failure(e)
        }
    }

    fun writeRawBlock(
        blockIndex: Int,
        dataHex: String,
        keyHex: String,
        useKeyB: Boolean,
        allowTrailerOverwrite: Boolean
    ): Result<String> {
        val current = _currentTag.value ?: return Result.failure(IllegalStateException("Geen tag verbonden"))
        val bytes = HexUtils.hexToBytesOrNull(dataHex)
            ?: return Result.failure(IllegalArgumentException("Ongeldige hex-data"))
        val tag = current.tag

        return try {
            val mfc = MifareClassic.get(tag)
            if (mfc != null) {
                if (bytes.size != 16) {
                    return Result.failure(IllegalArgumentException("MIFARE Classic block moet exact 16 bytes (32 hex) zijn"))
                }
                val sector = mfc.blockToSector(blockIndex)
                val first = mfc.sectorToBlock(sector)
                val count = mfc.getBlockCountInSector(sector)
                val isTrailer = blockIndex == first + count - 1
                if (isTrailer && !allowTrailerOverwrite) {
                    return Result.failure(IllegalStateException("Veiligheidsstop: trailer block $blockIndex wordt beschermd. Zet de schakelaar aan om toch te schrijven."))
                }
                val keyBytes = HexUtils.hexToBytesOrNull(keyHex)
                    ?: return Result.failure(IllegalArgumentException("Ongeldige key (12 hex chars nodig)"))
                mfc.connect()
                try {
                    val ok = if (useKeyB) mfc.authenticateSectorWithKeyB(sector, keyBytes)
                    else mfc.authenticateSectorWithKeyA(sector, keyBytes)
                    if (!ok) return Result.failure(IllegalStateException("Authenticatie mislukt voor sector $sector"))
                    mfc.writeBlock(blockIndex, bytes)
                } finally {
                    safeClose(mfc)
                }
                return Result.success("Block $blockIndex (sector $sector) geschreven!")
            }

            val mfu = MifareUltralight.get(tag)
            if (mfu != null) {
                if (bytes.size != 4) {
                    return Result.failure(IllegalArgumentException("Ultralight/NTAG page moet exact 4 bytes (8 hex) zijn"))
                }
                mfu.connect()
                try {
                    mfu.writePage(blockIndex, bytes)
                } finally {
                    safeClose(mfu)
                }
                return Result.success("Page $blockIndex geschreven!")
            }

            val nfcV = NfcV.get(tag)
            if (nfcV != null) {
                nfcV.connect()
                try {
                    val cmd = byteArrayOf(0x22.toByte(), 0x21.toByte()) + tag.id + byteArrayOf(blockIndex.toByte()) + bytes
                    val resp = nfcV.transceive(cmd)
                    if (resp == null || resp.isEmpty() || resp[0] != 0x00.toByte()) {
                        return Result.failure(IllegalStateException("ISO15693 write geweigerd"))
                    }
                } finally {
                    safeClose(nfcV)
                }
                return Result.success("ISO15693 block $blockIndex geschreven!")
            }

            Result.failure(IllegalStateException("Tag-type ondersteunt geen raw block write"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun writeNdefMessage(type: String, payload: String, rawHexOverride: String = ""): Result<String> {
        val current = _currentTag.value ?: return Result.failure(IllegalStateException("Geen tag verbonden"))
        val tag = current.tag
        return try {
            val message = when {
                rawHexOverride.isNotBlank() -> {
                    val raw = HexUtils.hexToBytesOrNull(rawHexOverride)
                        ?: return Result.failure(IllegalArgumentException("Ongeldige raw NDEF hex"))
                    NdefMessage(raw)
                }
                type == "URL" -> NdefMessage(arrayOf(NdefRecord.createUri(payload.trim())))
                type == "MIME" -> NdefMessage(
                    arrayOf(NdefRecord.createMime("application/octet-stream", payload.toByteArray(StandardCharsets.UTF_8)))
                )
                else -> NdefMessage(arrayOf(NdefRecord.createTextRecord("en", payload)))
            }

            val ndef = Ndef.get(tag)
            if (ndef != null) {
                ndef.connect()
                try {
                    if (!ndef.isWritable) return Result.failure(IllegalStateException("Tag is read-only"))
                    val size = message.toByteArray().size
                    if (size > ndef.maxSize) {
                        return Result.failure(IllegalStateException("Bericht ($size B) groter dan max (${ndef.maxSize} B)"))
                    }
                    ndef.writeNdefMessage(message)
                } finally {
                    safeClose(ndef)
                }
                return Result.success("NDEF geschreven (${message.toByteArray().size} bytes)!")
            }

            val formatable = NdefFormatable.get(tag)
            if (formatable != null) {
                formatable.connect()
                try {
                    formatable.format(message)
                } finally {
                    safeClose(formatable)
                }
                return Result.success("Tag geformatteerd en NDEF geschreven!")
            }

            Result.failure(IllegalStateException("Tag is niet NDEF-beschrijfbaar of formatteerbaar"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun sendRawTransceive(techName: String, commandHex: String): Result<ApduTranscriptEntry> {
        val current = _currentTag.value ?: return Result.failure(IllegalStateException("Geen tag verbonden"))
        val cmd = HexUtils.hexToBytesOrNull(commandHex)
            ?: return Result.failure(IllegalArgumentException("Ongeldige hex-opdracht"))
        val tag = current.tag
        val ts = timeFmt.format(Date())

        return try {
            val response: ByteArray? = when (techName) {
                "IsoDep" -> IsoDep.get(tag)?.useConnected {
                    it.timeout = 4000
                    it.transceive(cmd)
                }
                "NfcA" -> NfcA.get(tag)?.useConnected {
                    it.timeout = 4000
                    it.transceive(cmd)
                }
                "NfcB" -> NfcB.get(tag)?.useConnected { it.transceive(cmd) }
                "NfcF" -> NfcF.get(tag)?.useConnected { it.transceive(cmd) }
                "NfcV" -> NfcV.get(tag)?.useConnected { it.transceive(cmd) }
                else -> return Result.failure(IllegalArgumentException("Onbekende tech: $techName"))
            }

            if (response == null) {
                val err = ApduTranscriptEntry(ts, techName, HexUtils.bytesToHex(cmd, " "), "", "Tech niet beschikbaar op deze tag", true)
                _apduLog.value = listOf(err) + _apduLog.value
                return Result.failure(IllegalStateException("Tech $techName niet beschikbaar"))
            }

            val statusNote = if (techName == "IsoDep" && response.size >= 2) {
                val sw1 = response[response.size - 2].toInt() and 0xFF
                val sw2 = response[response.size - 1].toInt() and 0xFF
                "SW=%02X%02X · %s".format(sw1, sw2, HexUtils.decodeIso7816StatusWord(sw1, sw2))
            } else {
                "${response.size} bytes · ASCII: ${HexUtils.bytesToAscii(response)}"
            }

            val entry = ApduTranscriptEntry(
                timestamp = ts,
                tech = techName,
                commandHex = HexUtils.bytesToHex(cmd, " "),
                responseHex = HexUtils.bytesToHex(response, " "),
                statusNote = statusNote,
                isError = false
            )
            _apduLog.value = listOf(entry) + _apduLog.value
            Result.success(entry)
        } catch (e: Exception) {
            val err = ApduTranscriptEntry(ts, techName, HexUtils.bytesToHex(cmd, " "), "", e.message ?: "Transceive fout", true)
            _apduLog.value = listOf(err) + _apduLog.value
            Result.failure(e)
        }
    }

    fun cloneDumpToCurrentTag(dump: SavedNfcDump, keyHex: String, useKeyB: Boolean, allowTrailer: Boolean): Result<String> {
        val current = _currentTag.value ?: return Result.failure(IllegalStateException("Houd eerst een beschrijfbare doeltag tegen je telefoon"))
        val writableBlocks = dump.blocks.filter { it.readable && HexUtils.isValidHex(it.dataHex) }
        if (writableBlocks.isEmpty()) return Result.failure(IllegalStateException("Dump bevat geen leesbare blocks om te klonen"))

        var okCount = 0
        var failCount = 0
        val errors = mutableListOf<String>()

        for (blk in writableBlocks) {
            // Skip block 0 on non-magic MIFARE or pages 0-3 on Ultralight if they fail
            val res = writeRawBlock(blk.index, blk.dataHex, keyHex, useKeyB, allowTrailer)
            if (res.isSuccess) okCount++
            else {
                failCount++
                if (errors.size < 2) errors.add("B${blk.index}: ${res.exceptionOrNull()?.message}")
            }
        }
        val extra = if (errors.isNotEmpty()) " (${errors.joinToString("; ")})" else ""
        return Result.success("Klonen klaar voor ${current.uidColon}: $okCount gelukt, $failCount overgeslagen/mislukt$extra")
    }

    private fun parseKeys(): List<String> {
        val lines = _customKeys.value.lines()
            .map { it.replace(Regex("[^0-9a-fA-F]"), "").uppercase() }
            .filter { it.length == 12 }
        return (lines + defaultMifareKeys).distinct()
    }

    private fun parseNdefRecord(record: NdefRecord): NdefRecordInfo {
        val typeStr = String(record.type, StandardCharsets.US_ASCII)
        val payload = record.payload ?: ByteArray(0)
        val decoded = try {
            when {
                record.tnf == NdefRecord.TNF_WELL_KNOWN && typeStr == "T" && payload.isNotEmpty() -> {
                    val langLen = payload[0].toInt() and 0x3F
                    String(payload, 1 + langLen, (payload.size - 1 - langLen).coerceAtLeast(0), StandardCharsets.UTF_8)
                }
                record.tnf == NdefRecord.TNF_WELL_KNOWN && typeStr == "U" && payload.isNotEmpty() -> {
                    record.toUri()?.toString() ?: HexUtils.bytesToAscii(payload)
                }
                else -> HexUtils.bytesToAscii(payload)
            }
        } catch (_: Exception) {
            HexUtils.bytesToAscii(payload)
        }
        return NdefRecordInfo(
            tnf = record.tnf,
            type = typeStr.ifEmpty { "TNF-${record.tnf}" },
            payloadHex = HexUtils.bytesToHex(payload, " "),
            decodedText = decoded
        )
    }

    private fun guessNfcAType(sak: Int): String = when (sak) {
        0x00 -> "MIFARE Ultralight / NTAG"
        0x08 -> "MIFARE Classic 1K"
        0x09 -> "MIFARE Mini"
        0x18 -> "MIFARE Classic 4K"
        0x20 -> "ISO-DEP / SmartCard / DESFire"
        0x28 -> "JCOP / SmartMX (MIFARE + ISO-DEP)"
        0x38 -> "SmartMX (MIFARE 4K)"
        else -> "ISO 14443-A (SAK 0x%02X)".format(sak)
    }

    private fun safeClose(tech: TagTechnology) {
        try {
            tech.close()
        } catch (_: Exception) {
        }
    }

    private inline fun <T : TagTechnology, R> T.useConnected(block: (T) -> R): R {
        connect()
        return try {
            block(this)
        } finally {
            safeClose(this)
        }
    }
}
