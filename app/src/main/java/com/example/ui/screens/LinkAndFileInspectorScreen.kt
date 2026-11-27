package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.TrackerCategory
import com.example.ui.components.RiskBadgeChip
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.InspectorViewModel
import com.example.util.BidiUtils

@Composable
fun LinkAndFileInspectorScreen(
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)

  val viewModel: InspectorViewModel = hiltViewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val extended = LocalGunzRadarColors.current
  val haptic = LocalHapticFeedback.current

  var urlInput by remember { mutableStateOf("") }

  val apkPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) viewModel.analyzeApk(uri)
    }

  val filePicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) viewModel.hashFile(uri)
    }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 860.dp).fillMaxSize(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          IconButton(onClick = onBack, modifier = Modifier.testTag("inspector_back_button")) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
            )
          }
          Text(
            text = stringResource(R.string.insp_title),
            style = MaterialTheme.typography.titleLarge,
          )
        }
      }

      // Feature 6: Stronger Link Checker
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          shape = MaterialTheme.shapes.large,
          modifier = Modifier.animateContentSize(animationSpec = spring()),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Text(
                text = stringResource(R.string.insp_link_section),
                style = MaterialTheme.typography.titleMedium,
              )
            }

            OutlinedTextField(
              value = urlInput,
              onValueChange = { urlInput = it },
              singleLine = true,
              label = { Text(stringResource(R.string.insp_link_hint)) },
              modifier = Modifier.fillMaxWidth().testTag("link_checker_input"),
            )

            Button(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.checkLink(urlInput)
              },
              enabled = urlInput.isNotBlank() && !state.checkingLink,
              modifier = Modifier.fillMaxWidth().testTag("link_checker_button"),
            ) {
              if (state.checkingLink) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
              }
              Text(text = stringResource(R.string.insp_link_check_btn))
            }

            AnimatedVisibility(visible = state.linkResult != null) {
              state.linkResult?.let { res ->
                Surface(
                  color = MaterialTheme.colorScheme.surfaceVariant,
                  shape = MaterialTheme.shapes.medium,
                ) {
                  Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.SpaceBetween,
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      RiskBadgeChip(riskLevel = res.riskLevel)
                      Text(
                        text =
                          if (res.safeBrowsingChecked) stringResource(R.string.insp_link_sb_checked)
                          else stringResource(R.string.insp_link_local_mode),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    Text(
                      text = stringResource(R.string.insp_link_final_url, BidiUtils.ltrIsolate(res.finalUrl)),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                    if (res.matchedBlocklist) {
                      val catLabel =
                        when (res.blocklistCategory) {
                          TrackerCategory.ADS -> stringResource(R.string.dns_cat_ads)
                          TrackerCategory.ANALYTICS -> stringResource(R.string.dns_cat_analytics)
                          TrackerCategory.SOCIAL -> stringResource(R.string.dns_cat_social)
                          TrackerCategory.PHISHING_MALWARE -> stringResource(R.string.dns_cat_phishing)
                          TrackerCategory.TELEMETRY -> stringResource(R.string.dns_cat_telemetry)
                          TrackerCategory.OTHER, null -> stringResource(R.string.dns_cat_other)
                        }
                      Text(
                        text = stringResource(R.string.insp_link_matched_list, catLabel),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.risk,
                      )
                    }
                    if (res.safeBrowsingThreats.isNotEmpty()) {
                      Text(
                        text =
                          stringResource(
                            R.string.insp_link_sb_threats,
                            BidiUtils.ltrIsolate(res.safeBrowsingThreats.joinToString()),
                          ),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.risk,
                      )
                    }
                    res.heuristicFindings.forEach { finding ->
                      Text(
                        text = "• ${BidiUtils.ltrIsolate(finding)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.caution,
                      )
                    }
                    if (res.redirectChain.isNotEmpty()) {
                      Text(
                        text = stringResource(R.string.insp_redirect_chain, res.redirectChain.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                      )
                      res.redirectChain.forEachIndexed { index, hop ->
                        Text(
                          text = BidiUtils.ltrIsolate("${index + 1}. [${hop.statusCode}] ${hop.url}"),
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                    }
                    res.errorNote?.let { note ->
                      Text(
                        text = BidiUtils.ltrIsolate(note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }

      // Feature 8: APK Pre-Install Analyzer
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          shape = MaterialTheme.shapes.large,
          modifier = Modifier.animateContentSize(animationSpec = spring()),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.Android, contentDescription = null, tint = extended.safe)
              Text(
                text = stringResource(R.string.insp_apk_section),
                style = MaterialTheme.typography.titleMedium,
              )
            }
            Text(
              text = stringResource(R.string.insp_apk_note),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*"))
              },
              enabled = !state.analyzingApk,
              modifier = Modifier.fillMaxWidth().testTag("apk_pick_button"),
            ) {
              if (state.analyzingApk) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
              }
              Text(text = stringResource(R.string.insp_apk_pick_btn))
            }

            state.apkError?.let { err ->
              Text(text = BidiUtils.ltrIsolate(err), style = MaterialTheme.typography.bodySmall, color = extended.risk)
            }

            AnimatedVisibility(visible = state.apkResult != null) {
              state.apkResult?.let { apk ->
                Surface(
                  color = MaterialTheme.colorScheme.surfaceVariant,
                  shape = MaterialTheme.shapes.medium,
                ) {
                  Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Text(
                      text = "${BidiUtils.ltrIsolate(apk.fileName)} (${BidiUtils.ltrIsolate(apk.packageName)})",
                      style = MaterialTheme.typography.titleSmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                      text =
                        stringResource(
                          R.string.insp_apk_meta,
                          BidiUtils.ltrIsolate(apk.versionName),
                          BidiUtils.ltrIsolate(apk.versionCode.toString()),
                          BidiUtils.ltrIsolate(apk.minSdk.toString()),
                          BidiUtils.ltrIsolate(apk.targetSdk.toString()),
                        ),
                      style = MaterialTheme.typography.labelSmall,
                    )
                    Text(
                      text = stringResource(R.string.insp_apk_sha256, BidiUtils.ltrIsolate(apk.apkSha256)),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                      text = stringResource(R.string.insp_apk_signer, BidiUtils.ltrIsolate(apk.signerSubject)),
                      style = MaterialTheme.typography.labelSmall,
                    )
                    apk.signerSha256List.forEach { sig ->
                      Text(
                        text = stringResource(R.string.insp_apk_cert_sha256, BidiUtils.ltrIsolate(sig)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    Text(
                      text =
                        stringResource(
                          R.string.insp_apk_perm_summary,
                          BidiUtils.ltrIsolate(apk.permissions.size.toString()),
                          BidiUtils.ltrIsolate(apk.highRiskCount.toString()),
                          BidiUtils.ltrIsolate(apk.mediumRiskCount.toString()),
                        ),
                      style = MaterialTheme.typography.labelMedium,
                      color = if (apk.highRiskCount > 0) extended.risk else extended.safe,
                    )
                    apk.permissions.take(18).forEach { perm ->
                      Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        Column(modifier = Modifier.weight(1f)) {
                          Text(
                            text = BidiUtils.ltrIsolate(perm.shortName),
                            style = MaterialTheme.typography.labelMedium,
                          )
                          Text(
                            text = perm.explanationKey,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                          )
                        }
                        RiskBadgeChip(riskLevel = perm.riskLevel)
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }

      // Feature 9: File SHA-256 & VirusTotal Lookup
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          shape = MaterialTheme.shapes.large,
          modifier = Modifier.animateContentSize(animationSpec = spring()),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.Fingerprint, contentDescription = null, tint = extended.neonPurple)
              Text(
                text = stringResource(R.string.insp_file_section),
                style = MaterialTheme.typography.titleMedium,
              )
            }

            OutlinedButton(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                filePicker.launch(arrayOf("*/*"))
              },
              enabled = !state.hashingFile,
              modifier = Modifier.fillMaxWidth().testTag("file_pick_button"),
            ) {
              if (state.hashingFile) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
              }
              Text(text = stringResource(R.string.insp_file_pick_btn))
            }

            state.fileError?.let { err ->
              Text(text = BidiUtils.ltrIsolate(err), style = MaterialTheme.typography.bodySmall, color = extended.risk)
            }

            AnimatedVisibility(visible = state.fileResult != null) {
              state.fileResult?.let { file ->
                Surface(
                  color = MaterialTheme.colorScheme.surfaceVariant,
                  shape = MaterialTheme.shapes.medium,
                ) {
                  Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    val bytesLabel =
                      stringResource(R.string.insp_file_bytes, BidiUtils.ltrIsolate(file.fileSizeBytes.toString()))
                    Text(
                      text = "${BidiUtils.ltrIsolate(file.fileName)} ($bytesLabel)",
                      style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                      text = stringResource(R.string.insp_file_sha256, BidiUtils.ltrIsolate(file.sha256)),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                    if (prefs.virusTotalApiKey.isBlank()) {
                      Text(
                        text = stringResource(R.string.insp_vt_missing_key),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.caution,
                      )
                    }
                    Button(
                      onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.checkVirusTotal()
                      },
                      enabled = !state.lookingUpVt && prefs.virusTotalApiKey.isNotBlank(),
                      modifier = Modifier.fillMaxWidth().testTag("vt_lookup_button"),
                    ) {
                      if (state.lookingUpVt) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                      }
                      Text(text = stringResource(R.string.insp_vt_lookup_btn))
                    }

                    file.vtReport?.let { vt ->
                      if (vt.errorMessage != null) {
                        Text(
                          text = BidiUtils.ltrIsolate(vt.errorMessage),
                          style = MaterialTheme.typography.bodySmall,
                          color = extended.caution,
                        )
                      } else if (!vt.foundInDatabase) {
                        Text(
                          text = stringResource(R.string.insp_vt_not_found),
                          style = MaterialTheme.typography.bodySmall,
                        )
                      } else {
                        Text(
                          text =
                            stringResource(
                              R.string.insp_vt_stats,
                              BidiUtils.ltrIsolate(vt.malicious.toString()),
                              BidiUtils.ltrIsolate(vt.suspicious.toString()),
                              BidiUtils.ltrIsolate(vt.harmless.toString()),
                              BidiUtils.ltrIsolate(vt.undetected.toString()),
                            ),
                          style = MaterialTheme.typography.bodyMedium,
                          color = if (vt.malicious > 0) extended.risk else extended.safe,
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
    }
  }
}
