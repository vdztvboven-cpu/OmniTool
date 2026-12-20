package com.omnitool.app.util

object HexUtils {
    private val HEX_CHARS = "0123456789ABCDEF".toCharArray()

    fun bytesToHex(bytes: ByteArray, separator: String = ""): String {
        if (bytes.isEmpty()) return ""
        val sb = StringBuilder(bytes.size * (2 + separator.length))
        for (i in bytes.indices) {
            if (i > 0 && separator.isNotEmpty()) sb.append(separator)
            val v = bytes[i].toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    fun hexToBytes(hex: String): ByteArray {
        val clean = hex.replace(Regex("[^0-9a-fA-F]"), "")
        require(clean.length % 2 == 0) { "Hex length must be even (${clean.length} chars)" }
        val result = ByteArray(clean.length / 2)
        for (i in result.indices) {
            val high = clean[i * 2].digitToInt(16)
            val low = clean[i * 2 + 1].digitToInt(16)
            result[i] = ((high shl 4) or low).toByte()
        }
        return result
    }

    fun hexToBytesOrNull(hex: String): ByteArray? = try {
        val clean = hex.replace(Regex("[^0-9a-fA-F]"), "")
        if (clean.isEmpty() || clean.length % 2 != 0) null else hexToBytes(clean)
    } catch (_: Exception) {
        null
    }

    fun isValidHex(hex: String): Boolean {
        val clean = hex.replace(Regex("[\\s:,-]"), "")
        return clean.isNotEmpty() && clean.length % 2 == 0 && clean.all {
            it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F'
        }
    }

    fun bytesToAscii(bytes: ByteArray): String = buildString(bytes.size) {
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            append(if (c in 32..126) c.toChar() else '.')
        }
    }

    fun bytesToDecimalLittleEndian(bytes: ByteArray): String {
        var result = 0UL
        for (i in bytes.indices.reversed()) {
            result = (result shl 8) or (bytes[i].toUByte().toULong())
        }
        return result.toString()
    }

    fun bytesToDecimalBigEndian(bytes: ByteArray): String {
        var result = 0UL
        for (b in bytes) {
            result = (result shl 8) or (b.toUByte().toULong())
        }
        return result.toString()
    }

    fun decodeIso7816StatusWord(sw1: Int, sw2: Int): String {
        val sw = ((sw1 and 0xFF) shl 8) or (sw2 and 0xFF)
        return when (sw) {
            0x9000 -> "OK / Success"
            0x6283 -> "Selected file deactivated"
            0x6300 -> "Verification failed"
            0x6581 -> "Memory failure"
            0x6700 -> "Wrong length (Lc/Le)"
            0x6881 -> "Logical channel not supported"
            0x6882 -> "Secure messaging not supported"
            0x6982 -> "Security status not satisfied"
            0x6983 -> "Authentication method blocked"
            0x6984 -> "Reference data invalidated"
            0x6985 -> "Conditions of use not satisfied"
            0x6986 -> "Command not allowed (no current EF)"
            0x6A80 -> "Incorrect parameters in data field"
            0x6A81 -> "Function not supported"
            0x6A82 -> "File or application not found"
            0x6A83 -> "Record not found"
            0x6A84 -> "Not enough memory space"
            0x6A86 -> "Incorrect parameters P1-P2"
            0x6A88 -> "Referenced data not found"
            0x6B00 -> "Wrong parameters P1-P2"
            0x6D00 -> "Instruction code (INS) not supported"
            0x6E00 -> "Class (CLA) not supported"
            0x6F00 -> "No precise diagnosis"
            else -> when (sw1 and 0xFF) {
                0x61 -> "More data available (${sw2 and 0xFF} bytes)"
                0x6C -> "Wrong Le field (exact length: ${sw2 and 0xFF})"
                0x63 -> "Warning / counter = ${sw2 and 0x0F}"
                else -> "Unknown status"
            }
        }
    }

    fun formatHexDump(bytes: ByteArray, bytesPerRow: Int = 8): String = buildString {
        var offset = 0
        while (offset < bytes.size) {
            val end = minOf(offset + bytesPerRow, bytes.size)
            val slice = bytes.copyOfRange(offset, end)
            append("%04X  ".format(offset))
            append(bytesToHex(slice, " ").padEnd(bytesPerRow * 3 - 1, ' '))
            append("  |")
            append(bytesToAscii(slice))
            append("|\n")
            offset = end
        }
    }.trimEnd()
}
