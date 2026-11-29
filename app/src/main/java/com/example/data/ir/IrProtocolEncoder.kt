package com.example.data.ir

import com.example.domain.model.IrFrame
import com.example.domain.model.IrProtocol

object IrProtocolEncoder {

  private const val U = 562

  private fun lsb(o: MutableList<Int>, v: Int, n: Int, zOn: Int, zOff: Int, oOn: Int, oOff: Int) {
    for (i in 0 until n) if ((v shr i) and 1 == 0) { o += zOn; o += zOff } else { o += oOn; o += oOff }
  }

  private fun msb(o: MutableList<Int>, v: Int, n: Int, zOn: Int, zOff: Int, oOn: Int, oOff: Int) {
    for (i in n - 1 downTo 0) if ((v shr i) and 1 == 0) { o += zOn; o += zOff } else { o += oOn; o += oOff }
  }

  fun encode(p: IrProtocol, a: Int, c: Int): IrFrame = when (p) {
    IrProtocol.NEC -> nec(a, c)
    IrProtocol.RC5 -> rc5(a, c)
    IrProtocol.SAMSUNG -> samsung(a, c)
    IrProtocol.SONY -> sony(a, c)
  }

  fun nec(addr: Int, cmd: Int): IrFrame {
    val p = mutableListOf(9000, 4500)
    lsb(p, addr and 0xFF, 8, U, U, U, 1687)
    lsb(p, addr.inv() and 0xFF, 8, U, U, U, 1687)
    lsb(p, cmd and 0xFF, 8, U, U, U, 1687)
    lsb(p, cmd.inv() and 0xFF, 8, U, U, U, 1687)
    p += U
    return IrFrame(38_000, p.toIntArray(), "NEC a=${addr} c=${cmd}")
  }

  fun rc5(addr: Int, cmd: Int): IrFrame {
    val p = mutableListOf<Int>()
    val h = 889
    val s = mutableListOf(1, 1, 0)
    for (i in 4 downTo 0) s += (addr shr i) and 1
    for (i in 5 downTo 0) s += (cmd shr i) and 1
    var i = 0
    while (i < s.size) {
      val x = s[i]; val y = if (i + 1 < s.size) s[i + 1] else 0
      if (x == y) { p += h; p += h } else { p += h * 2 }
      i += 2
    }
    return IrFrame(36_000, p.toIntArray(), "RC5 a=$addr c=$cmd")
  }

  fun samsung(addr: Int, cmd: Int): IrFrame {
    val p = mutableListOf(4500, 4500)
    lsb(p, addr and 0xFF, 8, 560, 560, 560, 1690)
    lsb(p, addr.inv() and 0xFF, 8, 560, 560, 560, 1690)
    lsb(p, cmd and 0xFF, 8, 560, 560, 560, 1690)
    lsb(p, cmd.inv() and 0xFF, 8, 560, 560, 560, 1690)
    p += 560
    return IrFrame(38_000, p.toIntArray(), "SAMSUNG a=${addr} c=${cmd}")
  }

  fun sony(addr: Int, cmd: Int): IrFrame {
    val p = mutableListOf<Int>()
    repeat(3) {
      p += 2400; p += 600
      msb(p, (addr shl 7) or (cmd and 0x7F), 12, 600, 600, 600, 1200)
      p += 600
    }
    return IrFrame(40_000, p.toIntArray(), "SONY a=$addr c=$cmd")
  }
}
