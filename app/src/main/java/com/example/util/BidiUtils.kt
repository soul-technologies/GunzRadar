package com.example.util

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

/**
 * Bidirectional text and cryptographic hashing utilities for GunzRadar.
 *
 * Ensures numbers, ratios (e.g. "88 / 100"), IPv4 addresses, MAC addresses,
 * URLs, and English technical identifiers stay properly left-to-right when
 * embedded inside Arabic RTL layouts.
 */
object BidiUtils {
  private const val LRI = "\u2066"
  private const val PDI = "\u2069"

  /**
   * Wraps [text] in Unicode Left-to-Right Isolate characters (U+2066 .. U+2069)
   * so embedded Latin text, numbers, IP addresses, and ratios never mirror in RTL.
   */
  fun ltrIsolate(text: String): String =
    if (text.isEmpty()) text else "$LRI$text$PDI"

  /**
   * Formats a safety score ratio so it always renders as "<score> / <max>"
   * (e.g. "88 / 100") even inside an Arabic RTL paragraph.
   */
  fun formatScoreRatio(score: Int, max: Int = 100): String =
    ltrIsolate("$score / $max")

  /**
   * Formats a dBm measurement safely for both LTR and RTL strings.
   */
  fun formatDbm(dbm: Int): String = ltrIsolate("$dbm dBm")

  /**
   * Formats an IPv4/IPv6 or MAC address cleanly in RTL UIs.
   */
  fun formatNetworkId(value: String): String = ltrIsolate(value)
}

/**
 * Salted SHA-256 PIN hashing for the Theft Siren disarm lock.
 */
object PinSecurityHelper {
  private val random = SecureRandom()

  fun generateSaltHex(): String {
    val bytes = ByteArray(16)
    random.nextBytes(bytes)
    return bytes.joinToString("") { "%02x".format(Locale.US, it) }
  }

  fun hashPin(pin: String, saltHex: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val input = "$saltHex:${pin.trim()}".toByteArray(Charsets.UTF_8)
    return digest.digest(input).joinToString("") { "%02x".format(Locale.US, it) }
  }

  fun verifyPin(pin: String, saltHex: String, expectedHash: String): Boolean {
    if (pin.isBlank() || saltHex.isBlank() || expectedHash.isBlank()) return false
    val candidate = hashPin(pin, saltHex)
    return MessageDigest.isEqual(
      candidate.toByteArray(Charsets.UTF_8),
      expectedHash.toByteArray(Charsets.UTF_8),
    )
  }

  fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(Locale.US, it) }
  }
}
