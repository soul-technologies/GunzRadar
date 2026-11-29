package com.example.ui.viewmodel

import android.app.Activity
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import android.os.Bundle
import androidx.lifecycle.ViewModel
import com.example.domain.model.NfcTagDump
import com.example.domain.model.NfcTechItem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class NfcUiState(
  val available: Boolean = false, val enabled: Boolean = false, val scanning: Boolean = false,
  val dump: NfcTagDump? = null, val log: List<String> = emptyList(),
  val writeUrl: String = "", val writeText: String = "",
)

@HiltViewModel
class NfcLabViewModel @Inject constructor() : ViewModel() {

  private val _state = MutableStateFlow(NfcUiState())
  val state: StateFlow<NfcUiState> = _state.asStateFlow()
  private var adapter: NfcAdapter? = null
  private var pending: NdefMessage? = null

  fun bind(a: Activity) {
    adapter = NfcAdapter.getDefaultAdapter(a)
    _state.update { it.copy(available = adapter != null, enabled = adapter?.isEnabled == true) }
  }

  fun setWriteUrl(v: String) = _state.update { it.copy(writeUrl = v.take(300)) }
  fun setWriteText(v: String) = _state.update { it.copy(writeText = v.take(300)) }

  fun startScan(a: Activity) {
    val n = adapter ?: return
    val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
      NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V or
      NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
    n.enableReaderMode(a, { tag -> onTag(tag) }, flags, Bundle())
    _state.update { it.copy(scanning = true) }
  }

  fun stopScan(a: Activity) {
    runCatching { adapter?.disableReaderMode(a) }
    _state.update { it.copy(scanning = false) }
  }

  fun armUrl() {
    val u = _state.value.writeUrl.trim()
    if (u.isBlank()) return
    pending = NdefMessage(arrayOf(NdefRecord.createUri(u)))
    _state.update { it.copy(log = (listOf("ARMED url") + it.log).take(40)) }
  }

  fun armText() {
    val t = _state.value.writeText
    if (t.isBlank()) return
    val rec = NdefRecord(NdefRecord.TNF_WELL_KNOWN, NdefRecord.RTD_TEXT, ByteArray(0),
      byteArrayOf(0x02, 'e'.code.toByte(), 'n'.code.toByte()) + t.toByteArray())
    pending = NdefMessage(arrayOf(rec))
    _state.update { it.copy(log = (listOf("ARMED text") + it.log).take(40)) }
  }

  private fun onTag(tag: Tag) {
    val uid = tag.id?.joinToString(":") { "%02X".format(it) }.orEmpty()
    val ndef = Ndef.get(tag)
    val recs = mutableListOf<String>()
    var writable = false
    if (ndef != null) {
      runCatching {
        ndef.connect()
        writable = ndef.isWritable
        ndef.ndefMessage?.records?.forEach { r -> recs += "${r.tnf} ${String(r.type)} ${String(r.payload)}" }
      }
      runCatching { ndef.close() }
    }
    _state.update {
      it.copy(dump = NfcTagDump(uid, ndef?.maxSize ?: 0,
        tag.techList.orEmpty().map { t -> NfcTechItem(t.substringAfterLast('.')) }, recs, writable,
        System.currentTimeMillis()))
    }
    val msg = pending ?: return
    val n = Ndef.get(tag)
    val f = NdefFormatable.get(tag)
    val res = runCatching {
      if (n != null) {
        n.connect()
        if (!n.isWritable) error("READ_ONLY")
        n.writeNdefMessage(msg); n.close(); "WRITE_OK"
      } else if (f != null) { f.connect(); f.format(msg); f.close(); "FORMAT_OK" } else error("NO_NDEF")
    }.getOrElse { it.message ?: "WRITE_FAILED" }
    pending = null
    _state.update { it.copy(log = (listOf("$res uid=$uid") + it.log).take(40)) }
  }
}
