package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Router
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.NetworkToolsAndAcademyViewModel
import com.example.util.BidiUtils

private data class GuideStep(val id: String, val title: String, val detail: String)

private data class TrainerQuizQuestion(
  val id: String,
  val prompt: String,
  val options: List<String>,
  val correctIndex: Int,
  val explanation: String,
)

@Composable
private fun rememberIotSteps(): List<GuideStep> =
  listOf(
    GuideStep("iot_1", stringResource(R.string.iot_step1_title), stringResource(R.string.iot_step1_desc)),
    GuideStep("iot_2", stringResource(R.string.iot_step2_title), stringResource(R.string.iot_step2_desc)),
    GuideStep("iot_3", stringResource(R.string.iot_step3_title), stringResource(R.string.iot_step3_desc)),
    GuideStep("iot_4", stringResource(R.string.iot_step4_title), stringResource(R.string.iot_step4_desc)),
    GuideStep("iot_5", stringResource(R.string.iot_step5_title), stringResource(R.string.iot_step5_desc)),
  )

@Composable
private fun rememberChecklists(): List<Pair<String, List<GuideStep>>> =
  listOf(
    stringResource(R.string.trainer_tab_phishing) to
      listOf(
        GuideStep("tr_ph_1", stringResource(R.string.trainer_ph_1_t), stringResource(R.string.trainer_ph_1_d)),
        GuideStep("tr_ph_2", stringResource(R.string.trainer_ph_2_t), stringResource(R.string.trainer_ph_2_d)),
        GuideStep("tr_ph_3", stringResource(R.string.trainer_ph_3_t), stringResource(R.string.trainer_ph_3_d)),
      ),
    stringResource(R.string.trainer_tab_account) to
      listOf(
        GuideStep("tr_ha_1", stringResource(R.string.trainer_ha_1_t), stringResource(R.string.trainer_ha_1_d)),
        GuideStep("tr_ha_2", stringResource(R.string.trainer_ha_2_t), stringResource(R.string.trainer_ha_2_d)),
        GuideStep("tr_ha_3", stringResource(R.string.trainer_ha_3_t), stringResource(R.string.trainer_ha_3_d)),
      ),
    stringResource(R.string.trainer_tab_lost_phone) to
      listOf(
        GuideStep("tr_lp_1", stringResource(R.string.trainer_lp_1_t), stringResource(R.string.trainer_lp_1_d)),
        GuideStep("tr_lp_2", stringResource(R.string.trainer_lp_2_t), stringResource(R.string.trainer_lp_2_d)),
        GuideStep("tr_lp_3", stringResource(R.string.trainer_lp_3_t), stringResource(R.string.trainer_lp_3_d)),
      ),
  )

@Composable
private fun rememberQuizzes(): List<TrainerQuizQuestion> =
  listOf(
    TrainerQuizQuestion(
      id = "q1",
      prompt = stringResource(R.string.quiz_q1_prompt),
      options = listOf(stringResource(R.string.quiz_q1_o1), stringResource(R.string.quiz_q1_o2), stringResource(R.string.quiz_q1_o3)),
      correctIndex = 0,
      explanation = stringResource(R.string.quiz_q1_exp),
    ),
    TrainerQuizQuestion(
      id = "q2",
      prompt = stringResource(R.string.quiz_q2_prompt),
      options = listOf(stringResource(R.string.quiz_q2_o1), stringResource(R.string.quiz_q2_o2), stringResource(R.string.quiz_q2_o3)),
      correctIndex = 1,
      explanation = stringResource(R.string.quiz_q2_exp),
    ),
    TrainerQuizQuestion(
      id = "q3",
      prompt = stringResource(R.string.quiz_q3_prompt),
      options = listOf(stringResource(R.string.quiz_q3_o1), stringResource(R.string.quiz_q3_o2), stringResource(R.string.quiz_q3_o3)),
      correctIndex = 1,
      explanation = stringResource(R.string.quiz_q3_exp),
    ),
  )

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AcademyScreen(
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBack)

  val viewModel: NetworkToolsAndAcademyViewModel = hiltViewModel()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val extended = LocalGunzRadarColors.current
  val haptic = LocalHapticFeedback.current

  val iotGuestSteps = rememberIotSteps()
  val trainerChecklists = rememberChecklists()
  val trainerQuizzes = rememberQuizzes()

  var selectedScenarioIndex by remember { mutableIntStateOf(0) }
  val selectedAnswers = remember { mutableStateMapOf<String, Int>() }
  val quizScore =
    trainerQuizzes.count { q -> selectedAnswers[q.id] == q.correctIndex }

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
          IconButton(onClick = onBack, modifier = Modifier.testTag("academy_back_button")) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.action_back),
            )
          }
          Text(
            text = stringResource(R.string.academy_title),
            style = MaterialTheme.typography.titleLarge,
          )
        }
      }

      // Feature 18: Guest-Network IoT Isolation Guide
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          shape = MaterialTheme.shapes.large,
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.Router, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Text(
                text = stringResource(R.string.iot_guide_title),
                style = MaterialTheme.typography.titleMedium,
              )
            }

            iotGuestSteps.forEach { step ->
              val checked = step.id in prefs.completedIotSteps
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.small,
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(10.dp),
                  verticalAlignment = Alignment.Top,
                ) {
                  Checkbox(
                    checked = checked,
                    onCheckedChange = {
                      haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      viewModel.toggleIotStep(step.id)
                    },
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    Text(text = step.title, style = MaterialTheme.typography.titleSmall)
                    Text(
                      text = step.detail,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              }
            }
          }
        }
      }

      // Feature 19: Hack-Response Interactive Trainer (Checklists + Quiz)
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          shape = MaterialTheme.shapes.large,
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.Quiz, contentDescription = null, tint = extended.neonPurple)
              Text(
                text = stringResource(R.string.trainer_title),
                style = MaterialTheme.typography.titleMedium,
              )
            }

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              trainerChecklists.forEachIndexed { idx, (label, _) ->
                FilterChip(
                  selected = selectedScenarioIndex == idx,
                  onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    selectedScenarioIndex = idx
                  },
                  label = { Text(label) },
                )
              }
            }

            trainerChecklists[selectedScenarioIndex].second.forEach { step ->
              val done = step.id in prefs.completedTrainerSteps
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.small,
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(10.dp),
                  verticalAlignment = Alignment.Top,
                ) {
                  Checkbox(
                    checked = done,
                    onCheckedChange = {
                      haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      viewModel.toggleTrainerStep(step.id)
                    },
                  )
                  Column(modifier = Modifier.weight(1f)) {
                    Text(text = step.title, style = MaterialTheme.typography.titleSmall)
                    Text(
                      text = step.detail,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              }
            }

            Text(
              text =
                stringResource(
                  R.string.trainer_quiz_header,
                  BidiUtils.formatScoreRatio(quizScore, trainerQuizzes.size),
                ),
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.primary,
            )

            trainerQuizzes.forEach { q ->
              val picked = selectedAnswers[q.id]
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.animateContentSize(animationSpec = spring()),
              ) {
                Column(
                  modifier = Modifier.fillMaxWidth().padding(12.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(text = q.prompt, style = MaterialTheme.typography.bodyMedium)
                  q.options.forEachIndexed { optIdx, optText ->
                    val isSelected = picked == optIdx
                    OutlinedButton(
                      onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedAnswers[q.id] = optIdx
                      },
                      border =
                        BorderStroke(
                          1.dp,
                          when {
                            !isSelected -> MaterialTheme.colorScheme.outline
                            optIdx == q.correctIndex -> extended.safe
                            else -> extended.risk
                          },
                        ),
                      modifier = Modifier.fillMaxWidth(),
                    ) {
                      Text(text = optText, modifier = Modifier.fillMaxWidth())
                    }
                  }
                  AnimatedVisibility(visible = picked != null) {
                    Text(
                      text = q.explanation,
                      style = MaterialTheme.typography.bodySmall,
                      color = if (picked == q.correctIndex) extended.safe else extended.caution,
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
