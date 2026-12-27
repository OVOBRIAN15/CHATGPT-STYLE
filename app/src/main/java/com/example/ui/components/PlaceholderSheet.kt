package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.ChatMessage
import com.example.model.Conversation
import com.example.model.MessageRole
import com.example.model.PlaceholderModal
import com.example.ui.theme.OvobrianThemeTokens

@Composable
fun PlaceholderModalHost(
  modal: PlaceholderModal,
  targetConversation: Conversation?,
  targetMessageForEdit: ChatMessage?,
  onDismiss: () -> Unit,
  onRenameConfirm: (String, String) -> Unit,
  onDeleteConfirm: (String) -> Unit,
  onEditMessageConfirm: (String, String) -> Unit,
  onCopiedToast: (String) -> Unit,
) {
  if (modal == PlaceholderModal.NONE) return
  val colors = OvobrianThemeTokens.colors
  val clipboard = LocalClipboardManager.current

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 24.dp)
          .widthIn(max = 460.dp),
      shape = RoundedCornerShape(20.dp),
      color = colors.elevatedSurface,
      border = BorderStroke(1.dp, colors.divider),
      shadowElevation = 10.dp,
    ) {
      when (modal) {
        PlaceholderModal.EDIT_MESSAGE -> {
          val message = targetMessageForEdit ?: return@Surface
          var editedText by remember(message.id) { mutableStateOf(message.content) }
          Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Text(
              text = "Edit message",
              style = MaterialTheme.typography.titleLarge,
              color = colors.textPrimary,
            )
            OutlinedTextField(
              value = editedText,
              onValueChange = { editedText = it },
              minLines = 2,
              maxLines = 6,
              label = { Text("Prompt") },
              colors =
                OutlinedTextFieldDefaults.colors(
                  focusedBorderColor = colors.textPrimary,
                  unfocusedBorderColor = colors.composerBorder,
                  focusedTextColor = colors.textPrimary,
                  unfocusedTextColor = colors.textPrimary,
                  cursorColor = colors.textPrimary,
                  focusedLabelColor = colors.textPrimary,
                  unfocusedLabelColor = colors.textSecondary,
                ),
              modifier = Modifier.fillMaxWidth().testTag("edit_message_input"),
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
              OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, colors.composerBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Text(stringResource(R.string.action_cancel))
              }
              Button(
                onClick = { onEditMessageConfirm(message.id, editedText) },
                enabled = editedText.isNotBlank(),
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = colors.sendActiveBg,
                    contentColor = colors.sendActiveFg,
                  ),
                modifier = Modifier.heightIn(min = 48.dp).testTag("edit_message_send"),
              ) {
                Text("Save & send")
              }
            }
          }
        }

        PlaceholderModal.RENAME_CHAT -> {
          val conversation = targetConversation ?: return@Surface
          var editedTitle by remember(conversation.id) { mutableStateOf(conversation.title) }
          Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Text(
              text = stringResource(R.string.action_rename),
              style = MaterialTheme.typography.titleLarge,
              color = colors.textPrimary,
            )
            OutlinedTextField(
              value = editedTitle,
              onValueChange = { editedTitle = it },
              singleLine = true,
              label = { Text("Conversation title") },
              colors =
                OutlinedTextFieldDefaults.colors(
                  focusedBorderColor = colors.textPrimary,
                  unfocusedBorderColor = colors.composerBorder,
                  focusedTextColor = colors.textPrimary,
                  unfocusedTextColor = colors.textPrimary,
                  cursorColor = colors.textPrimary,
                  focusedLabelColor = colors.textPrimary,
                  unfocusedLabelColor = colors.textSecondary,
                ),
              modifier = Modifier.fillMaxWidth().testTag("rename_chat_input"),
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
              OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, colors.composerBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Text(stringResource(R.string.action_cancel))
              }
              Button(
                onClick = { onRenameConfirm(conversation.id, editedTitle) },
                enabled = editedTitle.isNotBlank(),
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = colors.sendActiveBg,
                    contentColor = colors.sendActiveFg,
                  ),
                modifier = Modifier.heightIn(min = 48.dp).testTag("rename_chat_save"),
              ) {
                Text(stringResource(R.string.action_save))
              }
            }
          }
        }

        PlaceholderModal.DELETE_CONFIRM -> {
          val conversation = targetConversation ?: return@Surface
          Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Text(
              text = "Delete chat?",
              style = MaterialTheme.typography.titleLarge,
              color = colors.textPrimary,
            )
            Text(
              text = "Delete \"${conversation.title}\" and all its messages? This cannot be undone.",
              style = MaterialTheme.typography.bodyMedium,
              color = colors.textSecondary,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
              OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, colors.composerBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Text(stringResource(R.string.action_cancel))
              }
              Button(
                onClick = { onDeleteConfirm(conversation.id) },
                colors = ButtonDefaults.buttonColors(containerColor = colors.danger),
                modifier = Modifier.heightIn(min = 48.dp).testTag("delete_chat_confirm"),
              ) {
                Text(stringResource(R.string.action_delete))
              }
            }
          }
        }

        PlaceholderModal.SHARE -> {
          val transcript =
            targetConversation?.messages?.joinToString("\n\n") { msg ->
              val label = if (msg.role == MessageRole.USER) "You" else "OVOBRIAN AI"
              "$label:\n${msg.content}"
            }
          Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.FileUpload,
                contentDescription = null,
                tint = colors.textPrimary,
                modifier = Modifier.size(22.dp),
              )
              Text(
                text = "Share conversation",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
              )
            }
            Text(
              text =
                "Public share links require permanent cloud storage (planned for Phase 3). You can copy this conversation transcript now.",
              style = MaterialTheme.typography.bodyMedium,
              color = colors.textSecondary,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
              OutlinedButton(
                onClick = onDismiss,
                border = BorderStroke(1.dp, colors.composerBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary),
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Text(stringResource(R.string.action_close))
              }
              if (!transcript.isNullOrBlank()) {
                Button(
                  onClick = {
                    clipboard.setText(AnnotatedString(transcript))
                    onCopiedToast("Transcript copied to clipboard")
                    onDismiss()
                  },
                  colors =
                    ButtonDefaults.buttonColors(
                      containerColor = colors.sendActiveBg,
                      contentColor = colors.sendActiveFg,
                    ),
                  modifier = Modifier.heightIn(min = 48.dp).testTag("share_copy_transcript"),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.size(6.dp))
                  Text("Copy transcript")
                }
              }
            }
          }
        }

        else -> {
          val (icon, title, description) =
            when (modal) {
              PlaceholderModal.LIBRARY ->
                Triple(
                  Icons.Outlined.PhotoLibrary,
                  "Library",
                  "Saved images and generated assets will be available once permanent cloud storage is added in Phase 3.",
                )
              PlaceholderModal.EXPLORE_GPTS ->
                Triple(
                  Icons.Outlined.Explore,
                  "Explore GPTs",
                  "Custom OVOBRIAN AI assistants and curated workflows are planned for a future phase.",
                )
              PlaceholderModal.PLUS_TOOLS ->
                Triple(
                  Icons.Outlined.AutoAwesome,
                  "Composer Tools",
                  "Additional tools such as web search and image generation will be added in a future phase.",
                )
              PlaceholderModal.ATTACHMENTS ->
                Triple(
                  Icons.Outlined.AttachFile,
                  "File Attachments",
                  "Document and image attachment uploads are planned for a future phase.",
                )
              PlaceholderModal.VOICE_INPUT ->
                Triple(
                  Icons.Outlined.GraphicEq,
                  "Voice Mode",
                  "Voice input and live speech conversations are planned for a future phase.",
                )
              PlaceholderModal.ABOUT ->
                Triple(
                  Icons.Outlined.Info,
                  "About OVOBRIAN AI",
                  "OVOBRIAN AI by OVOBRIAN TECH. Free-access multi-model assistant supporting Google Gemini, OpenAI, and Anthropic Claude with Supabase authentication and persistent chat history.",
                )
              PlaceholderModal.HELP ->
                Triple(
                  Icons.Outlined.Info,
                  "Help & FAQ",
                  "Sign in to automatically save, sync, archive, and search conversations across devices. Use the model selector at the top to switch models mid-conversation.",
                )
              PlaceholderModal.LOGOUT ->
                Triple(
                  Icons.Outlined.Info,
                  "Account Sign-Out",
                  "Use the profile menu to sign out or manage your OVOBRIAN AI account.",
                )
              else -> Triple(Icons.Outlined.Info, "OVOBRIAN AI", "OVOBRIAN TECH")
            }

          Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.textPrimary,
                modifier = Modifier.size(22.dp),
              )
              Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
              )
            }
            Text(
              text = description,
              style = MaterialTheme.typography.bodyMedium,
              color = colors.textSecondary,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.End,
            ) {
              Button(
                onClick = onDismiss,
                colors =
                  ButtonDefaults.buttonColors(
                    containerColor = colors.sendActiveBg,
                    contentColor = colors.sendActiveFg,
                  ),
                modifier = Modifier.heightIn(min = 48.dp).testTag("placeholder_modal_close"),
              ) {
                Text(stringResource(R.string.action_close))
              }
            }
          }
        }
      }
    }
  }
}
