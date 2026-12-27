package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.PlaceholderModal
import com.example.ui.theme.OvobrianThemeTokens

@Composable
fun MessageComposer(
  text: String,
  isGenerating: Boolean,
  maxInputCharacters: Int,
  enterToSend: Boolean,
  onTextChange: (String) -> Unit,
  onSend: () -> Unit,
  onStopGenerating: () -> Unit,
  onOpenPlaceholder: (PlaceholderModal) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = OvobrianThemeTokens.colors
  val overLimit = text.length > maxInputCharacters
  val canSend = text.isNotBlank() && !overLimit && !isGenerating
  val showCharCounter = text.length > (maxInputCharacters * 0.8f).toInt()

  val buttonActive = isGenerating || canSend
  val actionBg by
    animateColorAsState(
      targetValue = if (buttonActive) colors.sendActiveBg else colors.sendDisabledBg,
      animationSpec = tween(160),
      label = "send_bg",
    )
  val actionFg by
    animateColorAsState(
      targetValue = if (buttonActive) colors.sendActiveFg else colors.sendDisabledFg,
      animationSpec = tween(160),
      label = "send_fg",
    )

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .background(colors.mainBg)
        .navigationBarsPadding()
        .imePadding()
        .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Surface(
      modifier = Modifier.fillMaxWidth().widthIn(max = 768.dp),
      shape = RoundedCornerShape(28.dp),
      color = colors.composerBg,
      border =
        BorderStroke(
          1.dp,
          if (overLimit) colors.danger else colors.composerBorder,
        ),
      shadowElevation = if (colors.isDark) 0.dp else 1.5.dp,
      tonalElevation = 0.dp,
    ) {
      Column(
        modifier =
          Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
      ) {
        Box(
          modifier = Modifier.fillMaxWidth().padding(end = 10.dp),
          contentAlignment = Alignment.CenterStart,
        ) {
          if (text.isEmpty()) {
            Text(
              text = stringResource(R.string.composer_placeholder),
              style = MaterialTheme.typography.bodyLarge,
              color = colors.textTertiary,
            )
          }
          BasicTextField(
            value = text,
            onValueChange = onTextChange,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.textPrimary),
            maxLines = 6,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier =
              Modifier.fillMaxWidth()
                .onPreviewKeyEvent { event ->
                  if (
                    enterToSend &&
                      event.type == KeyEventType.KeyDown &&
                      event.key == Key.Enter &&
                      !event.isShiftPressed
                  ) {
                    if (canSend) {
                      onSend()
                      true
                    } else {
                      false
                    }
                  } else {
                    false
                  }
                }
                .testTag("composer_input"),
          )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
              onClick = { onOpenPlaceholder(PlaceholderModal.PLUS_TOOLS) },
              modifier = Modifier.testTag("composer_plus_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.cd_plus_tools),
                tint = colors.textPrimary,
                modifier = Modifier.size(22.dp),
              )
            }
            IconButton(
              onClick = { onOpenPlaceholder(PlaceholderModal.ATTACHMENTS) },
              modifier = Modifier.testTag("composer_attach_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.AttachFile,
                contentDescription = stringResource(R.string.cd_attach_file),
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp),
              )
            }
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            if (showCharCounter) {
              Text(
                text = "${text.length}/$maxInputCharacters",
                style = MaterialTheme.typography.labelSmall,
                color = if (overLimit) colors.danger else colors.textTertiary,
                modifier = Modifier.padding(end = 4.dp),
              )
            }
            IconButton(
              onClick = { onOpenPlaceholder(PlaceholderModal.VOICE_INPUT) },
              modifier = Modifier.testTag("composer_voice_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.GraphicEq,
                contentDescription = stringResource(R.string.cd_voice_input),
                tint = colors.textSecondary,
                modifier = Modifier.size(21.dp),
              )
            }

            // Send / Stop Generating button with full 48dp accessible hit area
            Box(
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .size(36.dp)
                  .clip(CircleShape)
                  .background(actionBg)
                  .clickable(
                    enabled = buttonActive,
                    role = Role.Button,
                    onClick = { if (isGenerating) onStopGenerating() else onSend() },
                  )
                  .testTag(if (isGenerating) "composer_stop_button" else "composer_send_button"),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = if (isGenerating) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                contentDescription =
                  if (isGenerating) "Stop generating" else stringResource(R.string.cd_send_message),
                tint = actionFg,
                modifier = Modifier.size(if (isGenerating) 18.dp else 20.dp),
              )
            }
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(6.dp))

    Text(
      text = "OVOBRIAN AI can make mistakes. Verify important information. · OVOBRIAN TECH",
      style = MaterialTheme.typography.bodySmall,
      color = colors.textTertiary,
      textAlign = TextAlign.Center,
      modifier = Modifier.padding(horizontal = 16.dp),
    )
  }
}
