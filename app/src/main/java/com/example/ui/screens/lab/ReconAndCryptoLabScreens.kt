package com.example.ui.screens.lab

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.analyzer.CryptoAndEncodingLabEngine
import com.example.ui.components.RiskBadgeChip
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.DeviceCryptoLabViewModel
import com.example.ui.viewmodel.NetworkLabToolsViewModel
import com.example.util.BidiUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PassiveReconLabScreen(
  prefillTarget: String?,
  onBack: () -> Unit,
  onShowSnackbar: (String) -> Unit,
) {
  val viewModel: NetworkLabToolsViewModel = hiltViewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val extended = LocalGunzRadarColors.current

  LaunchedEffect(prefillTarget) {
    if (!prefillTarget.isNullOrBlank()) {
      viewModel.setReconDomain(prefillTarget)
    }
  }

  val shareText =
    state.reconResult?.let { r ->
      buildString {
        appendLine("GunzRadar Passive Recon: ${r.domain}")
        appendLine("Registrar: ${r.rdapRegistrar} | DNSSEC AD: ${r.dnssecValidatedAd}")
        appendLine("SPF: ${r.spfRecord.ifBlank { "None" }}")
        appendLine("DMARC: ${r.dmarcRecord.ifBlank { "None" }}")
        appendLine("DNS Records (${r.dnsRecords.size}):")
        r.dnsRecords.take(20).forEach { rec -> appendLine("  ${rec.recordType}: ${rec.data} (TTL ${rec.ttlSeconds})") }
        appendLine("crt.sh subdomains (${r.crtShSubdomains.size}/${r.crtShTotalHits}): ${r.crtShSubdomains.joinToString()}")
      }
    }

  LabToolScaffold(
    title = stringResource(R.string.tool5_title),
    explanationText = stringResource(R.string.tool5_explain),
    shareText = shareText,
    onBack = onBack,
    onShowSnackbar = onShowSnackbar,
  ) {
    item {
      LabSectionCard {
        OutlinedTextField(
          value = state.reconDomain,
          onValueChange = viewModel::setReconDomain,
          label = { Text(stringResource(R.string.tool5_domain_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("recon_domain_input"),
        )
        if (!state.reconError.isNullOrBlank()) {
          Text(
            text = BidiUtils.ltrIsolate(state.reconError.orEmpty()),
            style = MaterialTheme.typography.bodySmall,
            color = extended.risk,
          )
        }
        Button(
          onClick = viewModel::runPassiveRecon,
          enabled = !state.reconRunning && state.reconDomain.isNotBlank(),
          modifier = Modifier.fillMaxWidth().testTag("recon_run_btn"),
        ) {
          if (state.reconRunning) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(modifier = Modifier.width(8.dp))
          }
          Text(
            text =
              if (state.reconRunning) stringResource(R.string.seclab_running)
              else stringResource(R.string.seclab_run_check),
          )
        }
      }
    }

    state.reconResult?.let { res ->
      item {
        LabSectionCard {
          Text(
            text = BidiUtils.ltrIsolate(res.domain),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Surface(
              color = (if (res.dnssecValidatedAd) extended.safe else extended.caution).copy(alpha = 0.14f),
              shape = MaterialTheme.shapes.small,
            ) {
              Text(
                text =
                  if (res.dnssecValidatedAd) stringResource(R.string.tool5_dnssec_yes)
                  else stringResource(R.string.tool5_dnssec_no),
                style = MaterialTheme.typography.labelSmall,
                color = if (res.dnssecValidatedAd) extended.safe else extended.caution,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
              )
            }
          }
          Text(
            text = "RDAP Registrar: ${BidiUtils.ltrIsolate(res.rdapRegistrar)}",
            style = MaterialTheme.typography.bodySmall,
          )
          if (res.rdapEvents.isNotEmpty()) {
            Text(
              text = BidiUtils.ltrIsolate(res.rdapEvents.joinToString(" • ")),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(
            text =
              "${stringResource(R.string.tool5_spf_label)}: ${BidiUtils.ltrIsolate(res.spfRecord.ifBlank { stringResource(R.string.tool5_not_found) })}",
            style = MaterialTheme.typography.bodySmall,
            color = if (res.spfRecord.isNotBlank()) extended.safe else extended.caution,
          )
          Text(
            text =
              "${stringResource(R.string.tool5_dmarc_label)}: ${BidiUtils.ltrIsolate(res.dmarcRecord.ifBlank { stringResource(R.string.tool5_not_found) })}",
            style = MaterialTheme.typography.bodySmall,
            color = if (res.dmarcRecord.isNotBlank()) extended.safe else extended.caution,
          )
          res.errors.forEach { err ->
            Text(
              text = "• ${BidiUtils.ltrIsolate(err)}",
              style = MaterialTheme.typography.labelSmall,
              color = extended.caution,
            )
          }
        }
      }

      if (res.dnsRecords.isNotEmpty()) {
        item {
          LabSectionCard {
            Text(text = stringResource(R.string.tool5_doh_records_header), style = MaterialTheme.typography.titleSmall)
            res.dnsRecords.take(35).forEach { rec ->
              Text(
                text = BidiUtils.ltrIsolate("${rec.recordType} | ${rec.data} (TTL ${rec.ttlSeconds}s)"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      if (res.crtShSubdomains.isNotEmpty()) {
        item {
          LabSectionCard {
            Text(
              text = BidiUtils.ltrIsolate("crt.sh CT Logs (${res.crtShTotalHits} certs, ${res.crtShSubdomains.size} unique names)"),
              style = MaterialTheme.typography.titleSmall,
            )
            Text(
              text = BidiUtils.ltrIsolate(res.crtShSubdomains.joinToString("\n")),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CryptoUtilsLabScreen(
  prefillTarget: String?,
  onBack: () -> Unit,
  onShowSnackbar: (String) -> Unit,
) {
  val viewModel: DeviceCryptoLabViewModel = hiltViewModel()
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val extended = LocalGunzRadarColors.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var fileHashSummary by remember { mutableStateOf<String?>(null) }

  val filePicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null) {
        scope.launch {
          val summary =
            withContext(Dispatchers.IO) {
              runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                val sha256 = CryptoAndEncodingLabEngine.digestHex("SHA-256", bytes)
                val sha1 = CryptoAndEncodingLabEngine.digestHex("SHA-1", bytes)
                val md5 = CryptoAndEncodingLabEngine.digestHex("MD5", bytes)
                "Size: ${bytes.size} bytes\nMD5: $md5\nSHA-1: $sha1\nSHA-256: $sha256"
              }.getOrElse { "Error reading file: ${it.localizedMessage}" }
            }
          fileHashSummary = summary
        }
      }
    }

  LaunchedEffect(prefillTarget) {
    if (!prefillTarget.isNullOrBlank()) {
      viewModel.applyPrefillCryptoOrJwt(prefillTarget)
    }
  }

  val shareText =
    buildString {
      appendLine("GunzRadar Crypto & Encoding Report")
      appendLine("Input: ${state.cryptoInputText}")
      state.hashesMap.forEach { (k, v) -> appendLine("$k: $v") }
      if (state.encodeOutput.isNotBlank()) appendLine("Encoding output: ${state.encodeOutput}")
      state.jwtResult?.takeIf { it.validFormat }?.let { j ->
        appendLine("JWT alg=${j.algorithm} | algNone=${j.algNoneFlagged} | expired=${j.expiredFlagged}")
        appendLine(j.payloadJson)
      }
    }

  LabToolScaffold(
    title = stringResource(R.string.tool6_title),
    explanationText = stringResource(R.string.tool6_explain),
    shareText = shareText,
    onBack = onBack,
    onShowSnackbar = onShowSnackbar,
  ) {
    // 1. Hashing + File Digest + Hash Identifier
    item {
      LabSectionCard {
        Text(text = stringResource(R.string.tool6_sec_hashes), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
          value = state.cryptoInputText,
          onValueChange = viewModel::updateCryptoHashInput,
          label = { Text(stringResource(R.string.tool6_hash_text_label)) },
          modifier = Modifier.fillMaxWidth().testTag("crypto_hash_input"),
        )
        state.hashesMap.forEach { (alg, digest) ->
          Text(
            text = BidiUtils.ltrIsolate("$alg: $digest"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        OutlinedButton(
          onClick = { filePicker.launch(arrayOf("*/*")) },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(text = stringResource(R.string.tool6_pick_file_hash))
        }
        fileHashSummary?.let { summary ->
          Text(
            text = BidiUtils.ltrIsolate(summary),
            style = MaterialTheme.typography.bodySmall,
            color = extended.safe,
          )
        }

        OutlinedTextField(
          value = state.hashIdentifyInput,
          onValueChange = viewModel::updateHashIdentifyInput,
          label = { Text(stringResource(R.string.tool6_identify_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        if (state.hashIdentifyResult.isNotBlank()) {
          Text(
            text = BidiUtils.ltrIsolate(state.hashIdentifyResult),
            style = MaterialTheme.typography.bodySmall,
            color = extended.neonPurple,
          )
        }
      }
    }

    // 2. Encoding (Base64 / URL / Hex)
    item {
      LabSectionCard {
        Text(text = stringResource(R.string.tool6_sec_encoding), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
          value = state.encodeInput,
          onValueChange = viewModel::updateEncodeInput,
          label = { Text(stringResource(R.string.tool6_encode_input_label)) },
          modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          OutlinedButton(onClick = viewModel::runBase64Encode) { Text(BidiUtils.ltrIsolate("B64 Enc")) }
          OutlinedButton(onClick = viewModel::runBase64Decode) { Text(BidiUtils.ltrIsolate("B64 Dec")) }
          OutlinedButton(onClick = viewModel::runUrlEncode) { Text(BidiUtils.ltrIsolate("URL Enc")) }
          OutlinedButton(onClick = viewModel::runUrlDecode) { Text(BidiUtils.ltrIsolate("URL Dec")) }
          OutlinedButton(onClick = viewModel::runHexEncode) { Text(BidiUtils.ltrIsolate("Hex Enc")) }
          OutlinedButton(onClick = viewModel::runHexDecode) { Text(BidiUtils.ltrIsolate("Hex Dec")) }
        }
        state.encodeError?.let {
          Text(text = BidiUtils.ltrIsolate(it), style = MaterialTheme.typography.bodySmall, color = extended.risk)
        }
        if (state.encodeOutput.isNotBlank()) {
          Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
            Text(
              text = BidiUtils.ltrIsolate(state.encodeOutput),
              style = MaterialTheme.typography.bodySmall,
              modifier = Modifier.fillMaxWidth().padding(10.dp),
            )
          }
        }
      }
    }

    // 3. JWT Decoder (decode-only, flags alg=none & expired)
    item {
      LabSectionCard {
        Text(text = stringResource(R.string.tool6_sec_jwt), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
          value = state.jwtInput,
          onValueChange = viewModel::updateJwtInput,
          label = { Text(stringResource(R.string.tool6_jwt_label)) },
          modifier = Modifier.fillMaxWidth().testTag("crypto_jwt_input"),
        )
        Button(
          onClick = viewModel::decodeCurrentJwt,
          modifier = Modifier.fillMaxWidth().testTag("crypto_jwt_decode_btn"),
        ) {
          Text(text = stringResource(R.string.tool6_jwt_decode_btn))
        }

        state.jwtResult?.let { jwt ->
          if (!jwt.validFormat) {
            Text(
              text = BidiUtils.ltrIsolate(jwt.errorNote.orEmpty()),
              style = MaterialTheme.typography.bodySmall,
              color = extended.risk,
            )
          } else {
            if (jwt.algNoneFlagged) {
              Surface(
                color = extended.risk.copy(alpha = 0.14f),
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, extended.risk),
              ) {
                Text(
                  text = stringResource(R.string.tool6_jwt_alg_none_warn),
                  style = MaterialTheme.typography.labelMedium,
                  color = extended.risk,
                  modifier = Modifier.fillMaxWidth().padding(8.dp),
                )
              }
            }
            if (jwt.expiredFlagged) {
              Text(
                text = stringResource(R.string.tool6_jwt_expired_warn),
                style = MaterialTheme.typography.labelMedium,
                color = extended.risk,
              )
            }
            Text(
              text = BidiUtils.ltrIsolate("Header:\n${jwt.headerJson}\n\nPayload:\n${jwt.payloadJson}\n\n${jwt.expirySummary}"),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    // 4. Password Generator & Entropy
    item {
      LabSectionCard {
        Text(text = stringResource(R.string.tool6_sec_password), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
          value = state.passwordInput,
          onValueChange = viewModel::updatePasswordInput,
          label = { Text(stringResource(R.string.tool6_pw_input_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedButton(onClick = { viewModel.generatePassword(16, true) }) {
            Text(text = stringResource(R.string.tool6_pw_generate))
          }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = BidiUtils.ltrIsolate("${state.passwordStrength.entropyBits} bits"),
              style = MaterialTheme.typography.labelMedium,
            )
            RiskBadgeChip(riskLevel = state.passwordStrength.riskLevel)
          }
        }
      }
    }
  }
}
