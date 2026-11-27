package com.example.ui.screens.lab

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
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
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.domain.analyzer.SecurityLabCurriculum
import com.example.domain.model.LabExerciseDefinition
import com.example.domain.model.LabToolId
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.DefensiveScopeBanner
import com.example.ui.components.HonestLimitationBanner
import com.example.ui.theme.LocalGunzRadarColors
import com.example.ui.viewmodel.SecurityLabHubViewModel
import com.example.util.BidiUtils

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LearningLabScreen(
  onOpenSecurityLabHub: () -> Unit,
  onLaunchExerciseTool: (LabToolId, String) -> Unit,
  onShowSnackbar: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val viewModel: SecurityLabHubViewModel = hiltViewModel()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val serverState by viewModel.practiceServerState.collectAsStateWithLifecycle()
  val extended = LocalGunzRadarColors.current
  val context = LocalContext.current
  val haptic = LocalHapticFeedback.current

  val exercises = SecurityLabCurriculum.exercises
  val ethicsDone = "ex0_ethics" in prefs.labCompletedExercises
  val completedCount = prefs.labCompletedExercises.size
  val totalCount = exercises.size

  var expandedId by remember { mutableStateOf(if (!ethicsDone) "ex0_ethics" else exercises.firstOrNull { it.id !in prefs.labCompletedExercises }?.id ?: "ex0_ethics") }
  var showServerConfirm by remember { mutableStateOf<Boolean?>(null) } // true=start, false=stop
  var showResetConfirm by remember { mutableStateOf(false) }

  Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.widthIn(max = 860.dp).fillMaxSize(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Header + Progress + XP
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
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.Science,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = stringResource(R.string.lab_tab_title),
                  style = MaterialTheme.typography.titleLarge,
                )
                Text(
                  text = stringResource(R.string.lab_tab_subtitle),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            DefensiveScopeBanner()

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Surface(
                color = extended.neonPurple.copy(alpha = 0.16f),
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, extended.neonPurple.copy(alpha = 0.4f)),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = extended.neonPurple, modifier = Modifier.size(16.dp))
                  Text(
                    text = stringResource(R.string.lab_xp_badge, BidiUtils.ltrIsolate(prefs.labXp.toString())),
                    style = MaterialTheme.typography.labelMedium,
                    color = extended.neonPurple,
                  )
                }
              }

              Surface(
                color = extended.safe.copy(alpha = 0.14f),
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, extended.safe.copy(alpha = 0.4f)),
              ) {
                Text(
                  text = stringResource(
                    R.string.lab_progress_badge,
                    BidiUtils.formatScoreRatio(completedCount, totalCount),
                  ),
                  style = MaterialTheme.typography.labelMedium,
                  color = extended.safe,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
              }
            }

            LinearProgressIndicator(
              progress = { (completedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f) },
              modifier = Modifier.fillMaxWidth(),
            )

            OutlinedButton(
              onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onOpenSecurityLabHub()
              },
              modifier = Modifier.fillMaxWidth().testTag("lab_open_toolkit_btn"),
            ) {
              Icon(Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(text = stringResource(R.string.lab_open_toolkit_btn))
            }
          }
        }
      }

      // Built-in Local Practice Server Card
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          border =
            BorderStroke(
              1.dp,
              if (serverState.running) extended.safe.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline,
            ),
          shape = MaterialTheme.shapes.medium,
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.Dns,
                  contentDescription = null,
                  tint = if (serverState.running) extended.safe else MaterialTheme.colorScheme.primary,
                )
                Column {
                  Text(
                    text = stringResource(R.string.lab_srv_title),
                    style = MaterialTheme.typography.titleSmall,
                  )
                  Text(
                    text =
                      if (serverState.running) {
                        stringResource(R.string.lab_srv_running, BidiUtils.ltrIsolate(serverState.baseUrl))
                      } else {
                        stringResource(R.string.lab_srv_stopped)
                      },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (serverState.running) extended.safe else MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              OutlinedButton(
                onClick = {
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  showServerConfirm = !serverState.running
                },
                modifier = Modifier.testTag("practice_server_toggle_btn"),
              ) {
                Icon(
                  imageVector = if (serverState.running) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text =
                    if (serverState.running) stringResource(R.string.lab_srv_stop_btn)
                    else stringResource(R.string.lab_srv_start_btn),
                )
              }
            }
            Text(
              text = stringResource(R.string.lab_srv_desc),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      if (!ethicsDone) {
        item {
          HonestLimitationBanner(text = stringResource(R.string.lab_locked_ethics_note))
        }
      }

      // Exercise Cards (#0..#12)
      items(exercises, key = { it.id }) { ex ->
        val isCompleted = ex.id in prefs.labCompletedExercises
        val unlocked = ex.orderIndex == 0 || ethicsDone
        val isExpanded = expandedId == ex.id

        LabExerciseCard(
          exercise = ex,
          unlocked = unlocked,
          completed = isCompleted,
          expanded = isExpanded,
          onToggleExpand = {
            if (unlocked) {
              expandedId = if (isExpanded) "" else ex.id
            } else {
              onShowSnackbar(context.getString(R.string.lab_locked_ethics_note))
            }
          },
          onLaunchTool = {
            val target = viewModel.resolvePrefillTarget(ex.prefillTarget)
            val tool = ex.targetTool ?: return@LabExerciseCard
            onLaunchExerciseTool(tool, target)
          },
          onSubmitQuiz = { selectedIdx ->
            val passed = selectedIdx == ex.correctOptionIndex
            if (passed) {
              haptic.performHapticFeedback(HapticFeedbackType.LongPress)
              viewModel.completeExercise(ex.id, ex.xpReward, true)
              onShowSnackbar(context.getString(R.string.lab_quiz_correct, BidiUtils.ltrIsolate(ex.xpReward.toString())))
            } else {
              onShowSnackbar(context.getString(R.string.lab_quiz_wrong))
            }
            passed
          },
        )
      }

      if (completedCount > 0) {
        item {
          TextButton(
            onClick = { showResetConfirm = true },
            modifier = Modifier.fillMaxWidth().testTag("lab_reset_progress_btn"),
          ) {
            Icon(Icons.Filled.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = stringResource(R.string.lab_reset_btn))
          }
        }
      }
    }
  }

  showServerConfirm?.let { starting ->
    ConfirmActionDialog(
      title =
        if (starting) stringResource(R.string.lab_srv_confirm_start_title)
        else stringResource(R.string.lab_srv_confirm_stop_title),
      body =
        if (starting) stringResource(R.string.lab_srv_confirm_start_body)
        else stringResource(R.string.lab_srv_confirm_stop_body),
      onConfirm = {
        showServerConfirm = null
        if (starting) viewModel.startPracticeServer() else viewModel.stopPracticeServer()
      },
      onDismiss = { showServerConfirm = null },
    )
  }

  if (showResetConfirm) {
    ConfirmActionDialog(
      title = stringResource(R.string.lab_reset_confirm_title),
      body = stringResource(R.string.lab_reset_confirm_body),
      destructive = true,
      onConfirm = {
        showResetConfirm = false
        viewModel.resetLabProgress()
      },
      onDismiss = { showResetConfirm = false },
    )
  }
}

@Composable
private fun LabExerciseCard(
  exercise: LabExerciseDefinition,
  unlocked: Boolean,
  completed: Boolean,
  expanded: Boolean,
  onToggleExpand: () -> Unit,
  onLaunchTool: () -> Unit,
  onSubmitQuiz: (Int) -> Boolean,
) {
  val extended = LocalGunzRadarColors.current
  var selectedOption by remember(exercise.id) { mutableIntStateOf(-1) }
  var lastQuizCorrect by remember(exercise.id) { mutableStateOf<Boolean?>(null) }

  Card(
    colors =
      CardDefaults.cardColors(
        containerColor =
          if (unlocked) MaterialTheme.colorScheme.surface
          else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
      ),
    border =
      BorderStroke(
        1.dp,
        when {
          completed -> extended.safe.copy(alpha = 0.55f)
          expanded -> MaterialTheme.colorScheme.primary
          else -> MaterialTheme.colorScheme.outline
        },
      ),
    shape = MaterialTheme.shapes.medium,
    modifier =
      Modifier.fillMaxWidth()
        .animateContentSize(animationSpec = spring())
        .clickable(onClick = onToggleExpand)
        .testTag("lab_exercise_${exercise.id}"),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector =
            when {
              completed -> Icons.Filled.CheckCircle
              !unlocked -> Icons.Filled.Lock
              else -> Icons.Filled.Science
            },
          contentDescription = null,
          tint =
            when {
              completed -> extended.safe
              !unlocked -> MaterialTheme.colorScheme.onSurfaceVariant
              else -> MaterialTheme.colorScheme.primary
            },
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(exercise.titleRes),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              if (completed) "${stringResource(R.string.lab_completed_chip)} • +${BidiUtils.ltrIsolate("${exercise.xpReward} XP")}"
              else "+${BidiUtils.ltrIsolate("${exercise.xpReward} XP")}",
            style = MaterialTheme.typography.labelSmall,
            color = if (completed) extended.safe else extended.neonPurple,
          )
        }
        Icon(
          imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      AnimatedVisibility(visible = expanded && unlocked) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "${stringResource(R.string.lab_goal_label)}: ${stringResource(exercise.goalRes)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = "${stringResource(R.string.lab_lesson_label)}: ${stringResource(exercise.lessonRes)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = MaterialTheme.shapes.small,
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Text(
                text = stringResource(R.string.lab_steps_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = stringResource(exercise.stepsRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          if (exercise.targetTool != null) {
            Button(
              onClick = onLaunchTool,
              modifier = Modifier.fillMaxWidth().testTag("lab_launch_${exercise.id}"),
            ) {
              Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(text = stringResource(R.string.lab_launch_tool_btn))
            }
          }

          // Interactive Quiz Check
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f),
            shape = MaterialTheme.shapes.small,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = stringResource(R.string.lab_quiz_header),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = stringResource(exercise.quizQuestionRes),
                style = MaterialTheme.typography.bodyMedium,
              )
              exercise.quizOptionResIds.forEachIndexed { idx, optRes ->
                Row(
                  modifier =
                    Modifier.fillMaxWidth()
                      .clickable { selectedOption = idx }
                      .padding(vertical = 2.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  RadioButton(
                    selected = selectedOption == idx,
                    onClick = { selectedOption = idx },
                  )
                  Text(
                    text = stringResource(optRes),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                  )
                }
              }

              OutlinedButton(
                onClick = { lastQuizCorrect = onSubmitQuiz(selectedOption) },
                enabled = selectedOption >= 0,
                modifier = Modifier.fillMaxWidth().testTag("lab_quiz_submit_${exercise.id}"),
              ) {
                Text(text = stringResource(R.string.lab_quiz_submit))
              }

              if (lastQuizCorrect == true || completed) {
                Text(
                  text = stringResource(exercise.quizExplanationRes),
                  style = MaterialTheme.typography.bodySmall,
                  color = extended.safe,
                )
              } else if (lastQuizCorrect == false) {
                Text(
                  text = stringResource(R.string.lab_quiz_wrong),
                  style = MaterialTheme.typography.bodySmall,
                  color = extended.risk,
                )
              }
            }
          }
        }
      }
    }
  }
}
