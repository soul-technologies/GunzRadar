package com.example.ui.screens.lab

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.HonestLimitationBanner
import com.example.ui.components.LiveSignalMeter
import com.example.ui.components.PermissionRationaleCard
import com.example.ui.components.RiskBadgeChip
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.DeviceCryptoLabViewModel
import com.example.util.BidiUtils
import com.example.util.PermissionHelper

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeepApkAnalyzerLabScreen(
  prefillTarget: String?,
  onBack: () -> Unit,
  onShowSnackbar: (String) -> Unit,
) {
  val viewModel: DeviceCryptoLabViewModel = hiltViewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val extended = LocalGunzRadarColors.current
  var appQuery by remember { mutableStateOf("") }

  val apkPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) viewModel.analyzePickedApk(uri)
    }

  LaunchedEffect(Unit) {
    viewModel.loadInstalledAppsIfNeeded()
    if (prefillTarget == "__SELF_APP__") {
      viewModel.analyzeInstalledPackage(context.packageName)
    }
  }

  val shareText =
    state.apkReport?.let { r ->
      buildString {
        appendLine("GunzRadar Static APK Audit: ${r.appName} (${r.packageName} v${r.versionName})")
        appendLine("SDK: min=${r.minSdk}, target=${r.targetSdk} | debuggable=${r.debuggable} | cleartext=${r.cleartextTraffic}")
        appendLine("SHA-256: ${r.sha256}")
        appendLine("Signer: ${r.signerSubject}")
        appendLine("Exported components (${r.exportedComponents.size}), Trackers (${r.detectedTrackers.size}), URLs (${r.extractedUrls.size})")
      }
    }

  LabToolScaffold(
    title = stringResource(R.string.tool7_title),
    explanationText = stringResource(R.string.tool7_explain),
    shareText = shareText,
    onBack = onBack,
    onShowSnackbar = onShowSnackbar,
  ) {
    item {
      LabSectionCard {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
            enabled = !state.apkAnalyzing,
            modifier = Modifier.weight(1f).testTag("apk_pick_file_btn"),
          ) {
            Text(text = stringResource(R.string.tool7_pick_apk_btn))
          }
          OutlinedButton(
            onClick = { viewModel.analyzeInstalledPackage(context.packageName) },
            enabled = !state.apkAnalyzing,
            modifier = Modifier.weight(1f).testTag("apk_inspect_self_btn"),
          ) {
            Text(text = stringResource(R.string.tool7_inspect_self_btn))
          }
        }

        if (state.apkAnalyzing) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(text = stringResource(R.string.seclab_running), style = MaterialTheme.typography.bodySmall)
          }
        }

        state.apkError?.let { err ->
          Text(
            text = BidiUtils.ltrIsolate(err),
            style = MaterialTheme.typography.bodySmall,
            color = extended.risk,
          )
        }

        Text(
          text = stringResource(R.string.tool7_installed_apps_header),
          style = MaterialTheme.typography.titleSmall,
        )
        OutlinedTextField(
          value = appQuery,
          onValueChange = { appQuery = it },
          label = { Text(stringResource(R.string.tool7_filter_apps_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }

    state.apkReport?.let { rep ->
      item {
        LabSectionCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(text = rep.appName, style = MaterialTheme.typography.titleMedium)
              Text(
                text = BidiUtils.ltrIsolate("${rep.packageName} • v${rep.versionName}"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            RiskBadgeChip(riskLevel = rep.riskLevel)
          }

          Text(
            text = BidiUtils.ltrIsolate("minSdk=${rep.minSdk} • targetSdk=${rep.targetSdk}"),
            style = MaterialTheme.typography.bodySmall,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (rep.debuggable) {
              Surface(color = extended.risk.copy(alpha = 0.16f), shape = MaterialTheme.shapes.small) {
                Text(
                  text = stringResource(R.string.tool7_flag_debuggable),
                  style = MaterialTheme.typography.labelSmall,
                  color = extended.risk,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
            }
            if (rep.allowBackup) {
              Surface(color = extended.caution.copy(alpha = 0.14f), shape = MaterialTheme.shapes.small) {
                Text(
                  text = stringResource(R.string.tool7_flag_backup),
                  style = MaterialTheme.typography.labelSmall,
                  color = extended.caution,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
            }
            if (rep.cleartextTraffic) {
              Surface(color = extended.caution.copy(alpha = 0.14f), shape = MaterialTheme.shapes.small) {
                Text(
                  text = stringResource(R.string.tool7_flag_cleartext),
                  style = MaterialTheme.typography.labelSmall,
                  color = extended.caution,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
            }
          }

          Text(
            text = BidiUtils.ltrIsolate("SHA-256: ${rep.sha256}"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = BidiUtils.ltrIsolate("Signer: ${rep.signerSubject}\n${rep.signerSha256.firstOrNull().orEmpty()}"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (rep.dexScanNote.isNotBlank()) {
            Text(
              text = BidiUtils.ltrIsolate(rep.dexScanNote),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }

          if (rep.riskyCombinations.isNotEmpty()) {
            rep.riskyCombinations.forEach { combo ->
              Text(text = "• $combo", style = MaterialTheme.typography.bodySmall, color = extended.risk)
            }
          }

          Text(
            text = stringResource(R.string.tool7_exported_header, BidiUtils.ltrIsolate(rep.exportedComponents.size.toString())),
            style = MaterialTheme.typography.titleSmall,
          )
          rep.exportedComponents.take(12).forEach { c ->
            Text(
              text = BidiUtils.ltrIsolate("[${c.componentType}] ${c.className} • ${if (c.unprotectedExport) "UNPROTECTED" else c.permissionRequired}"),
              style = MaterialTheme.typography.bodySmall,
              color = if (c.unprotectedExport) extended.caution else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          Text(
            text = stringResource(R.string.tool7_trackers_header, BidiUtils.ltrIsolate(rep.detectedTrackers.size.toString())),
            style = MaterialTheme.typography.titleSmall,
          )
          if (rep.detectedTrackers.isNotEmpty()) {
            Text(
              text = BidiUtils.ltrIsolate(rep.detectedTrackers.joinToString(" • ")),
              style = MaterialTheme.typography.bodySmall,
              color = extended.neonPurple,
            )
          }

          Text(
            text = stringResource(R.string.tool7_urls_header, BidiUtils.ltrIsolate(rep.extractedUrls.size.toString())),
            style = MaterialTheme.typography.titleSmall,
          )
          rep.extractedUrls.take(20).forEach { u ->
            Text(
              text = BidiUtils.ltrIsolate(u),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    val filteredApps =
      state.installedApps.filter {
        appQuery.isBlank() ||
          it.appName.contains(appQuery, ignoreCase = true) ||
          it.packageName.contains(appQuery, ignoreCase = true)
      }.take(25)

    items(filteredApps, key = { it.packageName }) { app ->
      Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier =
          Modifier.fillMaxWidth()
            .clickable { viewModel.analyzeInstalledPackage(app.packageName) },
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(text = app.appName, style = MaterialTheme.typography.titleSmall)
            Text(
              text = BidiUtils.ltrIsolate("${app.packageName} • v${app.versionName}"),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(
            text = stringResource(R.string.seclab_run_check),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WifiAnalyzerLabScreen(
  onBack: () -> Unit,
  onShowSnackbar: (String) -> Unit,
) {
  val viewModel: DeviceCryptoLabViewModel = hiltViewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val extended = LocalGunzRadarColors.current
  val permissions = remember { PermissionHelper.wifiPermissions() }
  var hasPermission by remember { mutableStateOf(PermissionHelper.hasAllPermissions(context, permissions)) }
  var requestedOnce by remember { mutableStateOf(false) }

  val launcher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
      requestedOnce = true
      hasPermission = result.values.all { it }
      if (hasPermission) viewModel.scanWifiEnvironment()
    }

  LaunchedEffect(hasPermission) {
    if (hasPermission && state.wifiResult == null) {
      viewModel.scanWifiEnvironment()
    }
  }

  val shareText =
    state.wifiResult?.let { r ->
      buildString {
        appendLine("GunzRadar Wi-Fi Analyzer (${r.accessPoints.size} APs)")
        r.accessPoints.forEach { ap ->
          appendLine("- ${ap.ssid} [${ap.bssid}] ${ap.bandLabel} CH${ap.channel} (${ap.rssiDbm}dBm) ${ap.encryption.label} WPS=${ap.hasWps}")
        }
      }
    }

  LabToolScaffold(
    title = stringResource(R.string.tool8_title),
    explanationText = stringResource(R.string.tool8_explain),
    shareText = shareText,
    onBack = onBack,
    onShowSnackbar = onShowSnackbar,
  ) {
    if (!hasPermission) {
      item {
        val activity = context as? Activity
        val permanentlyDenied =
          requestedOnce && activity != null && permissions.any { !ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }
        PermissionRationaleCard(
          title = stringResource(R.string.perm_wifi_title),
          rationale = stringResource(R.string.perm_wifi_rationale),
          permanentlyDenied = permanentlyDenied,
          onRequestPermission = { launcher.launch(permissions) },
          onOpenSettings = { PermissionHelper.openAppSettings(context) },
          testTagPrefix = "lab_wifi",
        )
      }
    } else {
      item {
        Button(
          onClick = viewModel::scanWifiEnvironment,
          modifier = Modifier.fillMaxWidth().testTag("lab_wifi_scan_btn"),
        ) {
          Text(text = stringResource(R.string.action_scan))
        }
      }

      state.wifiResult?.let { res ->
        if (res.throttledByOs) {
          item {
            HonestLimitationBanner(
              text = stringResource(R.string.tool8_throttle_warning, BidiUtils.ltrIsolate(res.remainingThrottleSec.toString())),
            )
          }
        }

        items(res.accessPoints, key = { "${it.bssid}_${it.frequencyMhz}" }) { ap ->
          LabSectionCard {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(text = BidiUtils.ltrIsolate(ap.ssid), style = MaterialTheme.typography.titleMedium)
                Text(
                  text = BidiUtils.ltrIsolate("${ap.bssid} • ${ap.bandLabel} • CH ${ap.channel} (${ap.frequencyMhz} MHz)"),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              RiskBadgeChip(riskLevel = ap.riskLevel)
            }

            LiveSignalMeter(
              signalPercent = ap.signalPercent,
              signalDbm = ap.rssiDbm,
              signalTier = com.example.domain.analyzer.WifiSignalAnalyzer.classifySignal(ap.rssiDbm),
            )

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
                Text(
                  text = BidiUtils.ltrIsolate(ap.encryption.label),
                  style = MaterialTheme.typography.labelSmall,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
              if (ap.hasWps) {
                Surface(color = extended.caution.copy(alpha = 0.16f), shape = MaterialTheme.shapes.small) {
                  Text(
                    text = stringResource(R.string.tool8_wps_flag),
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.caution,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}
