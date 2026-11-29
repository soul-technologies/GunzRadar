package com.example.data.ir

import android.content.Context
import android.hardware.ConsumerIrManager
import com.example.domain.model.IrFrame
import com.example.domain.model.IrSendResult
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class IrTransmitter @Inject constructor(@ApplicationContext private val context: Context) {

  private val ir: ConsumerIrManager? =
    context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager

  val hasEmitter: Boolean get() = runCatching { ir?.hasIrEmitter() == true }.getOrDefault(false)

  fun send(frame: IrFrame): IrSendResult {
    val mgr = ir ?: return IrSendResult(false, "NO_IR_SERVICE")
    if (!hasEmitter) return IrSendResult(false, "NO_EMITTER")
    return runCatching { mgr.transmit(frame.frequencyHz, frame.pattern); IrSendResult(true, frame.summary) }
      .getOrElse { IrSendResult(false, it.message ?: "TRANSMIT_FAILED") }
  }
}
