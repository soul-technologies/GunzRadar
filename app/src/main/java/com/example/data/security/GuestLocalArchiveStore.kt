package com.example.data.security

import android.content.Context
import com.example.domain.analyzer.SubnetHelper
import com.example.domain.model.KnownDeviceRecord
import com.example.domain.model.ShieldAuditResult
import com.example.domain.model.ShieldReportRecord
import com.example.domain.model.WifiNetworkItem
import com.example.domain.model.WifiSnapshotRecord
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class GuestWifiSnapshotDto(
  val id: String,
  val ssid: String,
  val bssid: String,
  val signalDbm: Long,
  val channel: Long,
  val frequencyMhz: Long,
  val encryption: String,
)

@Serializable
private data class GuestShieldReportDto(
  val id: String,
  val networkName: String,
  val safetyScore: Long,
  val encryptionType: String,
  val captivePortalDetected: Boolean,
  val dnsSummary: String,
  val httpsHealthy: Boolean,
  val summaryText: String,
)

@Serializable
private data class GuestKnownDeviceDto(
  val id: String,
  val ipAddress: String,
  val deviceName: String,
  val customLabel: String,
  val trusted: Boolean,
)

@Serializable
private data class GuestArchiveFileDto(
  val snapshots: List<GuestWifiSnapshotDto> = emptyList(),
  val shieldReports: List<GuestShieldReportDto> = emptyList(),
  val knownDevices: List<GuestKnownDeviceDto> = emptyList(),
)

/**
 * Local-only persistence for Guest Mode (`Continue as guest`) so users can save
 * Wi-Fi snapshots, Public Wi-Fi Shield reports, and home device labels on-device
 * without authenticating to Firebase or enabling cloud sync.
 */
@Singleton
class GuestLocalArchiveStore
@Inject
constructor(
  @ApplicationContext private val context: Context,
) {
  private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
  private val lock = Any()
  private val archiveFile: File = File(context.filesDir, "gunzradar_guest_archive.json")

  private val _snapshots = MutableStateFlow<List<WifiSnapshotRecord>>(emptyList())
  val snapshots: StateFlow<List<WifiSnapshotRecord>> = _snapshots.asStateFlow()

  private val _shieldReports = MutableStateFlow<List<ShieldReportRecord>>(emptyList())
  val shieldReports: StateFlow<List<ShieldReportRecord>> = _shieldReports.asStateFlow()

  private val _knownDevices = MutableStateFlow<List<KnownDeviceRecord>>(emptyList())
  val knownDevices: StateFlow<List<KnownDeviceRecord>> = _knownDevices.asStateFlow()

  init {
    loadFromDisk()
  }

  fun saveWifiSnapshot(item: WifiNetworkItem) {
    synchronized(lock) {
      val current = readDto()
      val newEntry =
        GuestWifiSnapshotDto(
          id = UUID.randomUUID().toString(),
          ssid = item.ssid.trim().ifBlank { "Hidden Network" }.take(64),
          bssid = item.bssid.trim().ifBlank { "00:00:00:00:00:00" }.take(32),
          signalDbm = item.signalDbm.toLong(),
          channel = item.channel.toLong(),
          frequencyMhz = item.frequencyMhz.toLong(),
          encryption = item.encryption.label,
        )
      writeDto(current.copy(snapshots = (listOf(newEntry) + current.snapshots).take(50)))
    }
  }

  fun deleteWifiSnapshot(id: String) {
    synchronized(lock) {
      val current = readDto()
      writeDto(current.copy(snapshots = current.snapshots.filterNot { it.id == id }))
    }
  }

  fun saveShieldReport(audit: ShieldAuditResult) {
    synchronized(lock) {
      val current = readDto()
      val entry =
        GuestShieldReportDto(
          id = UUID.randomUUID().toString(),
          networkName = audit.networkName.trim().ifBlank { "Wi-Fi Network" }.take(64),
          safetyScore = audit.safetyScore.toLong(),
          encryptionType = audit.encryptionType.label,
          captivePortalDetected = audit.captivePortalDetected,
          dnsSummary = audit.dnsSummary.take(120),
          httpsHealthy = audit.httpsHealthy,
          summaryText = audit.summaryText.take(400),
        )
      writeDto(current.copy(shieldReports = (listOf(entry) + current.shieldReports).take(30)))
    }
  }

  fun deleteShieldReport(id: String) {
    synchronized(lock) {
      val current = readDto()
      writeDto(current.copy(shieldReports = current.shieldReports.filterNot { it.id == id }))
    }
  }

  fun upsertKnownDevice(
    ipAddress: String,
    deviceName: String,
    customLabel: String,
    trusted: Boolean,
  ) {
    synchronized(lock) {
      val docId = SubnetHelper.sanitizeDeviceId(ipAddress)
      val current = readDto()
      val updated =
        GuestKnownDeviceDto(
          id = docId,
          ipAddress = ipAddress.trim(),
          deviceName = deviceName.trim().ifBlank { ipAddress },
          customLabel = customLabel.trim().ifBlank { deviceName.ifBlank { ipAddress } },
          trusted = trusted,
        )
      val list = listOf(updated) + current.knownDevices.filterNot { it.id == docId }
      writeDto(current.copy(knownDevices = list))
    }
  }

  fun deleteKnownDevice(deviceId: String) {
    synchronized(lock) {
      val current = readDto()
      writeDto(current.copy(knownDevices = current.knownDevices.filterNot { it.id == deviceId }))
    }
  }

  private fun readDto(): GuestArchiveFileDto {
    return runCatching {
      if (archiveFile.exists()) json.decodeFromString<GuestArchiveFileDto>(archiveFile.readText())
      else GuestArchiveFileDto()
    }.getOrDefault(GuestArchiveFileDto())
  }

  private fun writeDto(dto: GuestArchiveFileDto) {
    runCatching { archiveFile.writeText(json.encodeToString(dto)) }
    emitFromDto(dto)
  }

  private fun loadFromDisk() {
    synchronized(lock) { emitFromDto(readDto()) }
  }

  private fun emitFromDto(dto: GuestArchiveFileDto) {
    _snapshots.value =
      dto.snapshots.map {
        WifiSnapshotRecord(
          id = it.id,
          userId = "guest",
          ssid = it.ssid,
          bssid = it.bssid,
          signalDbm = it.signalDbm,
          channel = it.channel,
          frequencyMhz = it.frequencyMhz,
          encryption = it.encryption,
        )
      }
    _shieldReports.value =
      dto.shieldReports.map {
        ShieldReportRecord(
          id = it.id,
          userId = "guest",
          networkName = it.networkName,
          safetyScore = it.safetyScore,
          encryptionType = it.encryptionType,
          captivePortalDetected = it.captivePortalDetected,
          dnsSummary = it.dnsSummary,
          httpsHealthy = it.httpsHealthy,
          summaryText = it.summaryText,
        )
      }
    _knownDevices.value =
      dto.knownDevices.map {
        KnownDeviceRecord(
          id = it.id,
          userId = "guest",
          ipAddress = it.ipAddress,
          deviceName = it.deviceName,
          customLabel = it.customLabel,
          trusted = it.trusted,
        )
      }
  }
}
