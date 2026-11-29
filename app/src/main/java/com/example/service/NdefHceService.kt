package com.example.service

import android.nfc.cardemulation.HostApduService
import android.os.Bundle

class NdefHceService : HostApduService() {

  private val cc = byteArrayOf(0x00, 0x0F, 0x20, 0x00, 0x3B, 0x00, 0x34, 0x04,
    0x06, 0xE1.toByte(), 0x04, 0x00, 0xFF.toByte(), 0x00, 0x00)

  private val ndefFile: ByteArray
    get() {
      val uri = getSharedPreferences("offense_lab", MODE_PRIVATE)
        .getString("hce_payload", "https://venice.ai").orEmpty().toByteArray()
      val msg = byteArrayOf(0x03.toByte(), (uri.size + 5).toByte(), 0xD1.toByte(), 0x01.toByte(),
        (uri.size + 1).toByte(), 0x55.toByte()) + uri + byteArrayOf(0xFE.toByte())
      return byteArrayOf(0x00, (msg.size shr 8).toByte(), (msg.size and 0xFF).toByte()) + msg
    }

  override fun processCommandApdu(apdu: ByteArray?, extras: Bundle?): ByteArray {
    if (apdu == null || apdu.size < 4) return SW_LEN
    return when (apdu[1].toInt() and 0xFF) {
      0xA4 -> if (String(apdu, Charsets.US_ASCII).contains("D2760000850101")) SW_OK else SW_NF
      0xB0 -> {
        val off = ((apdu[2].toInt() and 0xFF) shl 8) or (apdu[3].toInt() and 0xFF)
        val file = if (off < 2) cc else ndefFile.drop(2).toByteArray()
        val from = if (off < 2) off else off - 2
        if (from >= file.size) return SW_RANGE
        val len = minOf(apdu[4].toInt() and 0xFF, file.size - from)
        file.copyOfRange(from, from + len) + SW_OK
      }
      else -> SW_INS
    }
  }

  override fun onDeactivated(reason: Int) {}

  companion object {
    private val SW_OK = byteArrayOf(0x90.toByte(), 0x00)
    private val SW_NF = byteArrayOf(0x6A, 0x82.toByte())
    private val SW_LEN = byteArrayOf(0x67, 0x00)
    private val SW_INS = byteArrayOf(0x6D, 0x00)
    private val SW_RANGE = byteArrayOf(0x6B, 0x00)
  }
}
