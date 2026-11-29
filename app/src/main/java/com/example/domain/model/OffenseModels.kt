package com.example.domain.model

import kotlinx.serialization.Serializable

data class HomoglyphFinding(val code: String, val severity: RiskLevel, val detail: String, val evidence: String = "")

data class HomoglyphReport(
  val input: String, val host: String, val asciiSkeleton: String, val closestBrand: String,
  val similarityPercent: Int, val score: Int, val verdict: String,
  val findings: List<HomoglyphFinding>, val errorNote: String? = null,
)

data class ArpWatchEntry(
  val ip: String, val mac: String, val device: String, val flags: String,
  val isGateway: Boolean, val macReused: Boolean,
)

data class ArpWatchReport(
  val connected: Boolean, val ssid: String, val gatewayIp: String, val gatewayMac: String,
  val baselineGatewayMac: String, val gatewayMacChanged: Boolean,
  val duplicateMacGroups: List<String>, val entries: List<ArpWatchEntry>,
  val riskLevel: RiskLevel, val note: String,
)

data class DeauthRiskItem(
  val ssid: String, val bssid: String, val channel: Int, val band: String, val rssiDbm: Int,
  val encryptionLabel: String, val pmfLikely: Boolean, val wps: Boolean,
  val riskLevel: RiskLevel, val reasons: List<String>,
)

data class DeauthRiskReport(
  val scanned: Int, val items: List<DeauthRiskItem>, val unprotectedCount: Int,
  val wpsCount: Int, val note: String,
)

@Serializable
data class BaselineSnapshot(
  val takenAtMs: Long, val ssid: String, val bssid: String, val gatewayIp: String,
  val gatewayMac: String, val dnsServers: List<String>, val apCount: Int,
)

data class BaselineDrift(val field: String, val before: String, val after: String, val severity: RiskLevel)

data class BaselineReport(
  val hasBaseline: Boolean, val baselineAgeHours: Long, val drift: List<BaselineDrift>,
  val verdict: String, val riskLevel: RiskLevel,
)

data class FeedExportResult(val lineCount: Int, val content: String)

data class FeedImportResult(
  val accepted: Int, val rejected: Int, val samplesRejected: List<String>, val totalAfter: Int,
)
