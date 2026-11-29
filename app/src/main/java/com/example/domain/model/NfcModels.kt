package com.example.domain.model

data class NfcTechItem(val tech: String)

data class NfcTagDump(
  val uidHex: String, val maxTransceiveBytes: Int, val technologies: List<NfcTechItem>,
  val ndefRecords: List<String>, val writable: Boolean, val capturedAtMs: Long,
)
