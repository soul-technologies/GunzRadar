package com.example.domain.model

enum class IrProtocol { NEC, RC5, SAMSUNG, SONY }

data class IrFrame(val frequencyHz: Int, val pattern: IntArray, val summary: String)

data class IrSendResult(val ok: Boolean, val detail: String)

data class IrSweepState(
  val running: Boolean = false, val protocol: IrProtocol = IrProtocol.NEC,
  val address: Int = 0, val current: Int = 0, val total: Int = 0, val lastSent: Int = -1,
)
