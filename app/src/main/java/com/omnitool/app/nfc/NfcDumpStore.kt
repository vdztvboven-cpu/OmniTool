package com.omnitool.app.nfc

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class NfcBlock(
    val sector: Int,
    val index: Int,
    val dataHex: String,
    val readable: Boolean = true,
    val note: String = ""
)

data class SavedNfcDump(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val uidHex: String,
    val tagType: String,
    val timestamp: Long = System.currentTimeMillis(),
    val blocks: List<NfcBlock>,
    val ndefHex: String = ""
)

object NfcDumpStore {
    private var file: File? = null
    private val _dumps = MutableStateFlow<List<SavedNfcDump>>(emptyList())
    val dumps: StateFlow<List<SavedNfcDump>> = _dumps.asStateFlow()

    fun init(context: Context) {
        file = File(context.filesDir, "nfc_dumps.json")
        load()
    }

    fun saveDump(dump: SavedNfcDump) {
        val updated = listOf(dump) + _dumps.value.filterNot { it.id == dump.id }
        _dumps.value = updated
        persist(updated)
    }

    fun deleteDump(id: String) {
        val updated = _dumps.value.filterNot { it.id == id }
        _dumps.value = updated
        persist(updated)
    }

    private fun load() {
        val f = file ?: return
        if (!f.exists()) return
        try {
            val arr = JSONArray(f.readText())
            val list = mutableListOf<SavedNfcDump>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val blocksArr = obj.optJSONArray("blocks") ?: JSONArray()
                val blocks = mutableListOf<NfcBlock>()
                for (j in 0 until blocksArr.length()) {
                    val b = blocksArr.getJSONObject(j)
                    blocks.add(
                        NfcBlock(
                            sector = b.optInt("sector", -1),
                            index = b.optInt("index", j),
                            dataHex = b.optString("dataHex", ""),
                            readable = b.optBoolean("readable", true),
                            note = b.optString("note", "")
                        )
                    )
                }
                list.add(
                    SavedNfcDump(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        name = obj.optString("name", "NFC Dump"),
                        uidHex = obj.optString("uidHex", ""),
                        tagType = obj.optString("tagType", "Unknown"),
                        timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                        blocks = blocks,
                        ndefHex = obj.optString("ndefHex", "")
                    )
                )
            }
            _dumps.value = list
        } catch (_: Exception) {
        }
    }

    private fun persist(list: List<SavedNfcDump>) {
        val f = file ?: return
        try {
            val arr = JSONArray()
            for (dump in list) {
                val obj = JSONObject()
                obj.put("id", dump.id)
                obj.put("name", dump.name)
                obj.put("uidHex", dump.uidHex)
                obj.put("tagType", dump.tagType)
                obj.put("timestamp", dump.timestamp)
                obj.put("ndefHex", dump.ndefHex)
                val blocksArr = JSONArray()
                for (b in dump.blocks) {
                    val bo = JSONObject()
                    bo.put("sector", b.sector)
                    bo.put("index", b.index)
                    bo.put("dataHex", b.dataHex)
                    bo.put("readable", b.readable)
                    bo.put("note", b.note)
                    blocksArr.put(bo)
                }
                obj.put("blocks", blocksArr)
                arr.put(obj)
            }
            f.writeText(arr.toString(2))
        } catch (_: Exception) {
        }
    }
}
