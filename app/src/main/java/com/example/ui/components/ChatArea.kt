package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.AiError
import com.example.ai.ModelRecord
import com.example.data.PromptSuggestions
import com.example.model.ChatMessage
import com.example.model.Conversation
import com.example.model.MessageRole
import com.example.model.MessageStatus
import com.example.model.SuggestionIconType
import com.example.model.SuggestionPrompt
import com.example.ui.theme.OvobrianThemeTokens
import kotlinx.coroutines.delay

@Composable
fun ChatArea(
  conversation: Conversation?,
  availableModels: List<ModelRecord>,
  isGenerating: Boolean,
  isMessagesLoading: Boolean,
  messageSyncError: String?,
  compactMessages: Boolean,
  onSuggestionSelected: (String) -> Unit,
  onRegenerate: (String) -> Unit,
  onRetryFailed: (String) -> Unit,
  onSwitchFallbackAndRetry: (String, String) -> Unit,
  onEditUserMessage: (String) -> Unit,
  onLoadEarlierMessages: (String) -> Unit,
  onRetryLoadMessages: () -> Unit,
  onLinkClicked: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = OvobrianThemeTokens.colors
  val modelMap = remember(availableModels) { availableModels.associateBy { it.modelId } }

  Box(
    modifier = modifier.fillMaxSize().background(colors.mainBg),
    contentAlignment = Alignment.TopCenter,
  ) {
    if (conversation == null) {
      EmptyChatGreeting(
        suggestions = PromptSuggestions.items,
        onSuggestionSelected = onSuggestionSelected,
      )
    } else if (conversation.messages.isEmpty() && isMessagesLoading) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          CircularProgressIndicator(
            modifier = Modifier.size(24.dp),
            strokeWidth = 2.dp,
            color = colors.textSecondary,
          )
          Text(
            text = "Loading conversation…",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textTertiary,
          )
        }
      }
    } else if (conversation.messages.isEmpty() && messageSyncError != null) {
      Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        SyncErrorBanner(
          message = messageSyncError,
          onRetry = onRetryLoadMessages,
        )
      }
    } else if (conversation.messages.isEmpty()) {
      EmptyChatGreeting(
        suggestions = PromptSuggestions.items,
        onSuggestionSelected = onSuggestionSelected,
      )
    } else {
      val listState = rememberLazyListState()
      val lastMessage = conversation.messages.lastOrNull()
      val lastMessageId = lastMessage?.id
      val lastMessageLength = lastMessage?.content?.length ?: 0
      val latestUserIndex =
        remember(conversation.messages) {
          conversation.messages.indexOfLast { it.role == MessageRole.USER }
        }

      LaunchedEffect(conversation.id, lastMessageId, lastMessageLength) {
        val lastIndex = conversation.messages.lastIndex
        if (lastIndex >= 0) {
          val offsetCount =
            (if (conversation.hasMoreMessages) 1 else 0) + (if (messageSyncError != null) 1 else 0)
          listState.scrollToItem(lastIndex + offsetCount, scrollOffset = Int.MAX_VALUE / 4)
        }
      }

      LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().widthIn(max = 768.dp),
        contentPadding =
          PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = 24.dp,
          ),
        verticalArrangement = Arrangement.spacedBy(if (compactMessages) 14.dp else 22.dp),
      ) {
        if (conversation.hasMoreMessages) {
          item(key = "load_earlier_${conversation.id}") {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
              TextButton(
                onClick = { onLoadEarlierMessages(conversation.id) },
                enabled = !isMessagesLoading,
                modifier = Modifier.heightIn(min = 48.dp).testTag("load_earlier_messages"),
              ) {
                if (isMessagesLoading) {
                  CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 2.dp,
                    color = colors.textSecondary,
                  )
                  Spacer(modifier = Modifier.size(8.dp))
                }
                Text(
                  text = stringResource(R.string.history_load_earlier),
                  style = MaterialTheme.typography.labelMedium,
                  color = colors.textSecondary,
                )
              }
            }
          }
        }
        if (messageSyncError != null) {
          item(key = "sync_error_${conversation.id}") {
            SyncErrorBanner(
              message = messageSyncError,
              onRetry = onRetryLoadMessages,
            )
          }
        }
        itemsIndexed(
          items = conversation.messages,
          key = { _, msg -> msg.id },
        ) { index, message ->
          when (message.role) {
            MessageRole.USER ->
              UserMessageBubble(
                message = message,
                isLatestUser = index == latestUserIndex && !isGenerating,
                onEditClick = { onEditUserMessage(message.id) },
              )
            MessageRole.ASSISTANT ->
              AssistantMessageRow(
                message = message,
                modelLabel = modelMap[message.modelId]?.displayName ?: message.modelId ?: "OVOBRIAN AI",
                fallbackModel =
                  message.error?.suggestedFallbackModelId?.let { modelMap[it] },
                isGenerating = isGenerating,
                onRegenerate = { onRegenerate(message.id) },
                onRetry = { onRetryFailed(message.id) },
                onSwitchFallback = { fallbackId ->
                  onSwitchFallbackAndRetry(message.id, fallbackId)
                },
                onLinkClicked = onLinkClicked,
              )
          }
        }
      }
    }
  }
}

@Composable
private fun SyncErrorBanner(
  message: String,
  onRetry: () -> Unit,
) {
  val colors = OvobrianThemeTokens.colors
  Surface(
    modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
    shape = RoundedCornerShape(12.dp),
    color = colors.sidebarBg,
    border = BorderStroke(1.dp, colors.danger.copy(alpha = 0.45f)),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.ErrorOutline,
        contentDescription = null,
        tint = colors.danger,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = colors.textPrimary,
        modifier = Modifier.weight(1f),
      )
      TextButton(
        onClick = onRetry,
        modifier = Modifier.heightIn(min = 48.dp).testTag("message_sync_retry"),
      ) {
        Text(stringResource(R.string.history_retry), color = colors.textPrimary)
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyChatGreeting(
  suggestions: List<SuggestionPrompt>,
  onSuggestionSelected: (String) -> Unit,
) {
  val colors = OvobrianThemeTokens.colors

  Column(
    modifier =
      Modifier.fillMaxSize()
        .widthIn(max = 680.dp)
        .padding(horizontal = 24.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Text(
      text = stringResource(R.string.greeting_title),
      style = MaterialTheme.typography.headlineMedium,
      color = colors.textPrimary,
      textAlign = TextAlign.Center,
    )

    Spacer(modifier = Modifier.height(22.dp))

    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
      verticalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      suggestions.forEach { prompt ->
        SuggestionPill(
          prompt = prompt,
          onClick = { onSuggestionSelected(prompt.starterText) },
        )
      }
    }
  }
}

@Composable
private fun SuggestionPill(
  prompt: SuggestionPrompt,
  onClick: () -> Unit,
) {
  val colors = OvobrianThemeTokens.colors
  val (icon, iconTint) =
    when (prompt.iconType) {
      SuggestionIconType.WRITE -> Icons.Outlined.EditNote to Color(0xFFD97706)
      SuggestionIconType.EXPLAIN -> Icons.Outlined.Psychology to Color(0xFF0284C7)
      SuggestionIconType.IDEA -> Icons.Outlined.Lightbulb to Color(0xFF059669)
      SuggestionIconType.CODE -> Icons.Outlined.Code to Color(0xFF6366F1)
    }

  Surface(
    modifier =
      Modifier.heightIn(min = 48.dp)
        .clip(RoundedCornerShape(24.dp))
        .clickable(onClick = onClick)
        .testTag("suggestion_chip_${prompt.id}"),
    shape = RoundedCornerShape(24.dp),
    color = colors.mainBg,
    border = BorderStroke(1.dp, colors.composerBorder),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = iconTint,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = prompt.title,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textSecondary,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun UserMessageBubble(
  message: ChatMessage,
  isLatestUser: Boolean,
  onEditClick: () -> Unit,
) {
  val colors = OvobrianThemeTokens.colors
  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = Alignment.End,
  ) {
    Surface(
      modifier = Modifier.widthIn(max = 520.dp).padding(start = 40.dp),
      shape = RoundedCornerShape(22.dp),
      color = colors.userBubbleBg,
    ) {
      Text(
        text = message.content,
        style = MaterialTheme.typography.bodyLarge,
        color = colors.textPrimary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
      )
    }

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(2.dp),
      modifier = Modifier.padding(top = 2.dp),
    ) {
      if (message.timestampLabel.isNotBlank()) {
        Text(
          text = message.timestampLabel,
          style = MaterialTheme.typography.labelSmall,
          color = colors.textTertiary,
          modifier = Modifier.padding(end = 4.dp),
        )
      }
      if (isLatestUser) {
        IconButton(
          onClick = onEditClick,
          modifier = Modifier.testTag("edit_latest_user_message"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Edit,
            contentDescription = "Edit message",
            tint = colors.textTertiary,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun AssistantMessageRow(
  message: ChatMessage,
  modelLabel: String,
  fallbackModel: ModelRecord?,
  isGenerating: Boolean,
  onRegenerate: () -> Unit,
  onRetry: () -> Unit,
  onSwitchFallback: (String) -> Unit,
  onLinkClicked: (String) -> Unit,
) {
  val colors = OvobrianThemeTokens.colors
  val clipboard = LocalClipboardManager.current
  var copied by remember { mutableStateOf(false) }

  LaunchedEffect(copied) {
    if (copied) {
      delay(1600)
      copied = false
    }
  }

  Column(modifier = Modifier.fillMaxWidth()) {
    // Assistant Header Row (Brand Mark + Model Name + Streaming indicator)
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.padding(bottom = 8.dp),
    ) {
      Surface(
        modifier = Modifier.size(26.dp),
        shape = CircleShape,
        color = colors.mainBg,
        border = BorderStroke(1.dp, colors.divider),
      ) {
        Box(contentAlignment = Alignment.Center) {
          OvobrianBrandMark(size = 16.dp, tint = colors.textPrimary, contentDescription = null)
        }
      }
      Text(
        text = modelLabel,
        style = MaterialTheme.typography.labelLarge,
        color = colors.textPrimary,
      )
      if (message.status == MessageStatus.STREAMING) {
        StreamingPulseDot()
      }
    }

    if (message.status == MessageStatus.LOADING && message.content.isEmpty()) {
      TypingIndicator()
    }

    if (message.content.isNotEmpty()) {
      MarkdownContent(
        markdown = message.content,
        onLinkClicked = onLinkClicked,
      )
    }

    if (message.notice != null && message.status != MessageStatus.ERROR) {
      Spacer(modifier = Modifier.height(8.dp))
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.sidebarBg,
        border = BorderStroke(1.dp, colors.divider),
      ) {
        Text(
          text = message.notice,
          style = MaterialTheme.typography.bodySmall,
          color = colors.textSecondary,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
      }
    }

    if (message.status == MessageStatus.ERROR && message.error != null) {
      Spacer(modifier = Modifier.height(10.dp))
      ErrorNoticeCard(
        error = message.error,
        fallbackModel = fallbackModel,
        onRetry = onRetry,
        onSwitchFallback = onSwitchFallback,
      )
    }

    // Message Action Bar (Copy, Regenerate, Timestamp)
    if (message.status == MessageStatus.COMPLETE || message.status == MessageStatus.STOPPED) {
      Row(
        modifier = Modifier.padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (message.content.isNotBlank()) {
          IconButton(
            onClick = {
              clipboard.setText(AnnotatedString(message.content))
              copied = true
            },
            modifier = Modifier.testTag("copy_message_${message.id}"),
          ) {
            Icon(
              imageVector = if (copied) Icons.Rounded.Check else Icons.Outlined.ContentCopy,
              contentDescription = stringResource(R.string.cd_copy_message),
              tint = colors.textTertiary,
              modifier = Modifier.size(16.dp),
            )
          }
        }
        if (!isGenerating) {
          IconButton(
            onClick = onRegenerate,
            modifier = Modifier.testTag("regenerate_message_${message.id}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Refresh,
              contentDescription = "Regenerate response",
              tint = colors.textTertiary,
              modifier = Modifier.size(17.dp),
            )
          }
        }
        if (message.timestampLabel.isNotBlank()) {
          Text(
            text = message.timestampLabel,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textTertiary,
            modifier = Modifier.padding(start = 4.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun ErrorNoticeCard(
  error: AiError,
  fallbackModel: ModelRecord?,
  onRetry: () -> Unit,
  onSwitchFallback: (String) -> Unit,
) {
  val colors = OvobrianThemeTokens.colors
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(14.dp),
    color = colors.sidebarBg,
    border = BorderStroke(1.dp, colors.danger.copy(alpha = 0.45f)),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.ErrorOutline,
          contentDescription = null,
          tint = colors.danger,
          modifier = Modifier.padding(top = 2.dp).size(18.dp),
        )
        Text(
          text = error.userMessage,
          style = MaterialTheme.typography.bodySmall,
          color = colors.textPrimary,
        )
      }

      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (error.canRetry) {
          OutlinedButton(
            onClick = onRetry,
            border = BorderStroke(1.dp, colors.composerBorder),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
            modifier = Modifier.heightIn(min = 48.dp).testTag("error_retry_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Refresh,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text("Retry")
          }
        }
        if (fallbackModel != null && fallbackModel.isSelectable) {
          OutlinedButton(
            onClick = { onSwitchFallback(fallbackModel.modelId) },
            border = BorderStroke(1.dp, colors.composerBorder),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
            modifier = Modifier.heightIn(min = 48.dp).testTag("error_switch_fallback_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.SwapHoriz,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text("Use ${fallbackModel.displayName}")
          }
        }
      }
    }
  }
}

@Composable
private fun StreamingPulseDot() {
  val colors = OvobrianThemeTokens.colors
  val transition = rememberInfiniteTransition(label = "streaming_dot")
  val alpha by
    transition.animateFloat(
      initialValue = 0.25f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(tween(480), RepeatMode.Reverse),
      label = "pulse",
    )
  Box(
    modifier =
      Modifier.size(7.dp)
        .alpha(alpha)
        .clip(CircleShape)
        .background(colors.textPrimary)
  )
}

@Composable
private fun TypingIndicator() {
  val colors = OvobrianThemeTokens.colors
  val transition = rememberInfiniteTransition(label = "typing")
  val dot1 by
    transition.animateFloat(
      initialValue = 0.25f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
      label = "dot1",
    )
  val dot2 by
    transition.animateFloat(
      initialValue = 0.25f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(tween(520, delayMillis = 140), RepeatMode.Reverse),
      label = "dot2",
    )
  val dot3 by
    transition.animateFloat(
      initialValue = 0.25f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(tween(520, delayMillis = 280), RepeatMode.Reverse),
      label = "dot3",
    )

  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
    modifier = Modifier.padding(vertical = 8.dp),
  ) {
    listOf(dot1, dot2, dot3).forEach { alpha ->
      Box(
        modifier =
          Modifier.size(7.dp)
            .alpha(alpha)
            .clip(CircleShape)
            .background(colors.textSecondary)
      )
    }
  }
}
