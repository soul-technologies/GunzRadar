package com.example.ui.screens

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.analyzer.DomainBlocklistMatcher
import com.example.domain.analyzer.VpnCategoryAggregator
import com.example.domain.model.TrackerCategory
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.HonestLimitationBanner
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.DnsShieldViewModel
import com.example.util.BidiUtils

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DnsShieldScreen(
  onBack: () -> Unit,
  onShowSnackbar: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)

  val viewModel: DnsShieldViewModel = hiltViewModel()
  val stats by viewModel.vpnStats.collectAsStateWithLifecycle()
  val blocklist by viewModel.blocklistStatus.collectAsStateWithLifecycle()
  val customBlocked by viewModel.customBlocked.collectAsStateWithLifecycle()
  val customAllowed by viewModel.customAllowed.collectAsStateWithLifecycle()
  val updatingFeed by viewModel.updatingFeed.collectAsStateWithLifecycle()
  val message by viewModel.message.collectAsStateWithLifecycle()

  val context = LocalContext.current
  val haptic = LocalHapticFeedback.current
  val extended = LocalGunzRadarColors.current

  var showStartVpnConfirm by remember { mutableStateOf(false) }
  var showStopVpnConfirm by remember { mutableStateOf(false) }
  var showFeedConfirm by remember { mutableStateOf(false) }
  var customBlockInput by remember { mutableStateOf("") }
  var customAllowInput by remember { mutableStateOf("") }
  var pendingRuleAction by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
  var expandedAppPkg by remember { mutableStateOf<String?>(null) }

  val animatedBlocked by
    animateIntAsState(
      targetValue = stats.blockedTodayTotal.toInt(),
      animationSpec = tween(durationMillis = 450),
      label = "blocked_today",
    )
  val animatedQueries by
    animateIntAsState(
      targetValue = stats.queriesTodayTotal.toInt(),
      animationSpec = tween(durationMillis = 450),
      label = "queries_today",
    )

  val vpnConsentLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      if (result.resultCode == Activity.RESULT_OK) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        viewModel.startVpn(context)
      }
    }

  LaunchedEffect(message) {
    if (!message.isNullOrBlank()) {
      onShowSnackbar(message!!)
      viewModel.clearMessage()
    }
  }

  val trackerCategoryBreakdown =
    remember(stats.blockedByCategory) {
      VpnCategoryAggregator.aggregateTrackerCategories(stats.blockedByCategory)
    }

  val appCategoryBreakdown =
    remember(stats.blockedByCategory, stats.recentLogs) {
      VpnCategoryAggregator.aggregateAppCategories(stats.blockedByCategory, stats.recentLogs)
    }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 860.dp).fillMaxSize(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          IconButton(onClick = onBack, modifier = Modifier.testTag("dns_back_button")) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
            )
          }
          Text(
            text = stringResource(R.string.dns_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }

      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          shape = MaterialTheme.shapes.large,
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
              ) {
                Icon(
                  imageVector = Icons.Filled.Shield,
                  contentDescription = null,
                  tint = if (stats.vpnActive) extended.safe else MaterialTheme.colorScheme.primary,
                )
                Column {
                  Text(
                    text =
                      if (stats.vpnActive) stringResource(R.string.dns_vpn_active)
                      else stringResource(R.string.dns_vpn_inactive),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (stats.vpnActive) extended.safe else MaterialTheme.colorScheme.onSurface,
                  )
                  Text(
                    text =
                      if (stats.dayKey.isNotBlank()) BidiUtils.ltrIsolate(stats.dayKey)
                      else stringResource(R.string.dns_today_fallback),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              if (stats.vpnActive) {
                Button(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showStopVpnConfirm = true
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                  modifier = Modifier.testTag("dns_stop_vpn_button"),
                ) {
                  Text(text = stringResource(R.string.dns_stop_vpn))
                }
              } else {
                Button(
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showStartVpnConfirm = true
                  },
                  modifier = Modifier.testTag("dns_start_vpn_button"),
                ) {
                  Text(text = stringResource(R.string.dns_start_vpn))
                }
              }
            }

            HonestLimitationBanner(text = stringResource(R.string.dns_honest_note))

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.weight(1f),
              ) {
                Column(modifier = Modifier.padding(12.dp)) {
                  Text(
                    text = BidiUtils.ltrIsolate(animatedBlocked.toString()),
                    style = MaterialTheme.typography.headlineSmall,
                    color = extended.risk,
                  )
                  Text(
                    text = stringResource(R.string.dns_blocked_today),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.weight(1f),
              ) {
                Column(modifier = Modifier.padding(12.dp)) {
                  Text(
                    text = BidiUtils.ltrIsolate(animatedQueries.toString()),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                  Text(
                    text = stringResource(R.string.dns_queries_today),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }

      // Tracker Counter (#14)
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = stringResource(R.string.dns_category_breakdown),
              style = MaterialTheme.typography.titleMedium,
            )
            if (trackerCategoryBreakdown.isEmpty()) {
              Text(
                text = stringResource(R.string.dns_no_traffic_yet),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                trackerCategoryBreakdown.entries.forEach { (cat, count) ->
                  val localizedCat = localizedTrackerCategory(cat.name)
                  Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                  ) {
                    Text(
                      text = "$localizedCat: ${BidiUtils.ltrIsolate(count.toString())}",
                      style = MaterialTheme.typography.labelMedium,
                      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                  }
                }
              }
              if (appCategoryBreakdown.isNotEmpty()) {
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  appCategoryBreakdown.entries.forEach { (appCat, count) ->
                    val localizedAppCat = localizedAppCategory(appCat)
                    val blockedLabel =
                      stringResource(R.string.dns_app_blocked_count, BidiUtils.ltrIsolate(count.toString()))
                    Surface(
                      color = MaterialTheme.colorScheme.surface,
                      shape = MaterialTheme.shapes.small,
                      border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    ) {
                      Text(
                        text = "$localizedAppCat: $blockedLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }

      // Auto-Updating Threat Feed & Custom Lists (#5)
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = stringResource(R.string.dns_blocklist_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
              )
              OutlinedButton(
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  showFeedConfirm = true
                },
                enabled = !updatingFeed,
                modifier = Modifier.testTag("dns_update_feed_button"),
              ) {
                if (updatingFeed) {
                  CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                  Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.dns_update_feed_now))
              }
            }

            Text(
              text =
                stringResource(
                  R.string.dns_feed_counts,
                  BidiUtils.ltrIsolate(blocklist.downloadedFeedCount.toString()),
                  BidiUtils.ltrIsolate(blocklist.builtInCount.toString()),
                  BidiUtils.ltrIsolate(blocklist.customBlockedCount.toString()),
                  BidiUtils.ltrIsolate(blocklist.customAllowedCount.toString()),
                ),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = blocklist.lastUpdateStatus,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedTextField(
                value = customBlockInput,
                onValueChange = { customBlockInput = it },
                singleLine = true,
                label = { Text(stringResource(R.string.dns_add_custom_block)) },
                modifier = Modifier.weight(1f).testTag("dns_custom_block_input"),
              )
              Button(
                onClick = {
                  if (customBlockInput.isNotBlank()) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    pendingRuleAction = true to customBlockInput.trim()
                  }
                },
                enabled = customBlockInput.isNotBlank(),
                modifier = Modifier.testTag("dns_custom_block_add"),
              ) {
                Icon(Icons.Filled.Block, contentDescription = stringResource(R.string.action_confirm))
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedTextField(
                value = customAllowInput,
                onValueChange = { customAllowInput = it },
                singleLine = true,
                label = { Text(stringResource(R.string.dns_add_custom_allow)) },
                modifier = Modifier.weight(1f).testTag("dns_custom_allow_input"),
              )
              OutlinedButton(
                onClick = {
                  if (customAllowInput.isNotBlank()) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    pendingRuleAction = false to customAllowInput.trim()
                  }
                },
                enabled = customAllowInput.isNotBlank(),
                modifier = Modifier.testTag("dns_custom_allow_add"),
              ) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_confirm))
              }
            }

            if (customBlocked.isNotEmpty() || customAllowed.isNotEmpty()) {
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                customBlocked.forEach { domain ->
                  AssistChip(
                    onClick = {
                      haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      viewModel.removeCustomBlock(domain)
                      onShowSnackbar(context.getString(R.string.snack_custom_rule_saved))
                    },
                    label = { Text(stringResource(R.string.dns_rule_block_tag, BidiUtils.ltrIsolate(domain))) },
                    trailingIcon = {
                      Icon(Icons.Filled.DeleteOutline, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(16.dp))
                    },
                  )
                }
                customAllowed.forEach { domain ->
                  AssistChip(
                    onClick = {
                      haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      viewModel.removeCustomAllow(domain)
                      onShowSnackbar(context.getString(R.string.snack_custom_rule_saved))
                    },
                    label = { Text(stringResource(R.string.dns_rule_allow_tag, BidiUtils.ltrIsolate(domain))) },
                    trailingIcon = {
                      Icon(Icons.Filled.DeleteOutline, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(16.dp))
                    },
                  )
                }
              }
            }
          }
        }
      }

      // App Traffic Map (#15)
      item {
        Text(
          text = stringResource(R.string.dns_app_traffic_map),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.secondary,
        )
      }

      if (stats.appStats.isEmpty()) {
        item {
          Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
          ) {
            Text(
              text = stringResource(R.string.dns_no_traffic_yet),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.fillMaxWidth().padding(16.dp),
            )
          }
        }
      } else {
        items(stats.appStats, key = { it.packageName }) { app ->
          val expanded = expandedAppPkg == app.packageName
          val appCatLabel = localizedAppCategory(DomainBlocklistMatcher.classifyAppCategory(app.packageName))
          Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            modifier =
              Modifier.fillMaxWidth()
                .animateContentSize(animationSpec = spring())
                .clickable {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  expandedAppPkg = if (expanded) null else app.packageName
                },
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(Icons.Filled.Dns, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                  Column {
                    Text(text = app.appName, style = MaterialTheme.typography.titleSmall)
                    Text(
                      text = "$appCatLabel • ${BidiUtils.ltrIsolate(app.lastDomain)}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Column(horizontalAlignment = Alignment.End) {
                    Text(
                      text = stringResource(R.string.dns_app_queries_count, BidiUtils.ltrIsolate(app.totalQueries.toString())),
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.primary,
                    )
                    if (app.blockedQueries > 0) {
                      Text(
                        text = stringResource(R.string.dns_app_blocked_count, BidiUtils.ltrIsolate(app.blockedQueries.toString())),
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.risk,
                      )
                    }
                  }
                  Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              AnimatedVisibility(visible = expanded) {
                Text(
                  text = BidiUtils.ltrIsolate(app.packageName),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.secondary,
                )
              }
            }
          }
        }
      }
    }
  }

  if (showStartVpnConfirm) {
    ConfirmActionDialog(
      title = stringResource(R.string.dns_confirm_start_title),
      body = stringResource(R.string.dns_confirm_start_body),
      confirmLabel = stringResource(R.string.dns_start_vpn),
      onConfirm = {
        showStartVpnConfirm = false
        val prep = VpnService.prepare(context)
        if (prep != null) vpnConsentLauncher.launch(prep) else viewModel.startVpn(context)
      },
      onDismiss = { showStartVpnConfirm = false },
    )
  }

  if (showStopVpnConfirm) {
    ConfirmActionDialog(
      title = stringResource(R.string.dns_confirm_stop_title),
      body = stringResource(R.string.dns_confirm_stop_body),
      confirmLabel = stringResource(R.string.dns_stop_vpn),
      destructive = true,
      onConfirm = {
        showStopVpnConfirm = false
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        viewModel.stopVpn(context)
      },
      onDismiss = { showStopVpnConfirm = false },
    )
  }

  if (showFeedConfirm) {
    ConfirmActionDialog(
      title = stringResource(R.string.dns_confirm_update_feed_title),
      body = stringResource(R.string.dns_confirm_update_feed_body),
      confirmLabel = stringResource(R.string.dns_update_feed_now),
      onConfirm = {
        showFeedConfirm = false
        viewModel.refreshFeed()
      },
      onDismiss = { showFeedConfirm = false },
    )
  }

  pendingRuleAction?.let { (isBlock, domain) ->
    ConfirmActionDialog(
      title = stringResource(R.string.dns_confirm_custom_title),
      body = stringResource(R.string.dns_confirm_custom_body, BidiUtils.ltrIsolate(domain)),
      onConfirm = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (isBlock) {
          viewModel.addCustomBlock(domain)
          customBlockInput = ""
        } else {
          viewModel.addCustomAllow(domain)
          customAllowInput = ""
        }
        onShowSnackbar(context.getString(R.string.snack_custom_rule_saved))
        pendingRuleAction = null
      },
      onDismiss = { pendingRuleAction = null },
    )
  }
}

@Composable
private fun localizedTrackerCategory(catKey: String): String =
  when (catKey.uppercase()) {
    TrackerCategory.ADS.name -> stringResource(R.string.dns_cat_ads)
    TrackerCategory.ANALYTICS.name -> stringResource(R.string.dns_cat_analytics)
    TrackerCategory.SOCIAL.name -> stringResource(R.string.dns_cat_social)
    TrackerCategory.PHISHING_MALWARE.name -> stringResource(R.string.dns_cat_phishing)
    TrackerCategory.TELEMETRY.name -> stringResource(R.string.dns_cat_telemetry)
    else -> stringResource(R.string.dns_cat_other)
  }

@Composable
private fun localizedAppCategory(appCatKey: String): String =
  when (appCatKey) {
    "Browsers" -> stringResource(R.string.dns_app_cat_browsers)
    "Social" -> stringResource(R.string.dns_app_cat_social)
    "Media" -> stringResource(R.string.dns_app_cat_media)
    "Shopping" -> stringResource(R.string.dns_app_cat_shopping)
    "System" -> stringResource(R.string.dns_app_cat_system)
    else -> stringResource(R.string.dns_app_cat_other)
  }
