package com.example.ui.components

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.SettingsBrightness
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ai.AvailabilityStatus
import com.example.ai.ProviderDescriptor
import com.example.ai.UsageSnapshot
import com.example.model.ThemeMode
import com.example.ui.theme.OvobrianThemeTokens

@Composable
fun SettingsPanelDialog(
  themeMode: ThemeMode,
  compactMessages: Boolean,
  enterToSend: Boolean,
  providers: List<ProviderDescriptor>,
  usageSnapshot: UsageSnapshot,
  onSelectTheme: (ThemeMode) -> Unit,
  onToggleCompactMessages: (Boolean) -> Unit,
  onToggleEnterToSend: (Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = OvobrianThemeTokens.colors

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 24.dp)
          .widthIn(max = 520.dp),
      shape = RoundedCornerShape(20.dp),
      color = colors.elevatedSurface,
      border = BorderStroke(1.dp, colors.divider),
      shadowElevation = 10.dp,
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.titleLarge,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = onDismiss,
            modifier = Modifier.testTag("settings_close_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = stringResource(R.string.cd_close_dialog),
              tint = colors.textSecondary,
            )
          }
        }

        HorizontalDivider(color = colors.divider)

        Column(
          modifier =
            Modifier.fillMaxWidth()
              .verticalScroll(rememberScrollState())
              .padding(horizontal = 20.dp, vertical = 16.dp),
          verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
          // Theme Selector
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
              text = stringResource(R.string.settings_theme),
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              color = colors.textPrimary,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              ThemeMode.entries.forEach { mode ->
                val selected = mode == themeMode
                val icon =
                  when (mode) {
                    ThemeMode.SYSTEM -> Icons.Outlined.SettingsBrightness
                    ThemeMode.LIGHT -> Icons.Outlined.LightMode
                    ThemeMode.DARK -> Icons.Outlined.DarkMode
                  }
                Surface(
                  modifier =
                    Modifier.weight(1f)
                      .heightIn(min = 52.dp)
                      .clip(RoundedCornerShape(12.dp))
                      .clickable { onSelectTheme(mode) }
                      .testTag("theme_option_${mode.name.lowercase()}"),
                  shape = RoundedCornerShape(12.dp),
                  color = if (selected) colors.textPrimary else colors.sidebarBg,
                  border =
                    BorderStroke(
                      width = 1.dp,
                      color = if (selected) colors.textPrimary else colors.divider,
                    ),
                ) {
                  Column(
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Icon(
                      imageVector = icon,
                      contentDescription = null,
                      tint = if (selected) colors.mainBg else colors.textPrimary,
                      modifier = Modifier.size(18.dp),
                    )
                    Text(
                      text = mode.label,
                      style = MaterialTheme.typography.labelMedium,
                      color = if (selected) colors.mainBg else colors.textPrimary,
                    )
                  }
                }
              }
            }
          }

          HorizontalDivider(color = colors.divider)

          // Interface preferences
          SettingsToggleRow(
            title = "Compact message spacing",
            subtitle = "Tighter vertical spacing inside long conversations",
            checked = compactMessages,
            onCheckedChange = onToggleCompactMessages,
            testTag = "settings_compact_toggle",
          )

          SettingsToggleRow(
            title = "Enter to send",
            subtitle = "Press Enter on hardware keyboards to submit prompts",
            checked = enterToSend,
            onCheckedChange = onToggleEnterToSend,
            testTag = "settings_enter_toggle",
          )

          HorizontalDivider(color = colors.divider)

          // Free-Access Usage Guardrails Summary (no billing or provider costs exposed)
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
              text = "Free-Access Fair Usage",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              color = colors.textPrimary,
            )
            Surface(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(12.dp),
              color = colors.sidebarBg,
              border = BorderStroke(1.dp, colors.divider),
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = "Today's requests",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                  )
                  Text(
                    text = "${usageSnapshot.requestsToday} / ${usageSnapshot.maxDailyRequests}",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textPrimary,
                  )
                }
                val progress =
                  (usageSnapshot.requestsToday.toFloat() /
                      usageSnapshot.maxDailyRequests.coerceAtLeast(1).toFloat())
                    .coerceIn(0f, 1f)
                LinearProgressIndicator(
                  progress = { progress },
                  modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                  color = colors.textPrimary,
                  trackColor = colors.divider,
                )
                Text(
                  text =
                    "Rate limit: ${usageSnapshot.maxRequestsPerMinute}/min · " +
                      "Max prompt: ${usageSnapshot.maxInputCharacters} chars · " +
                      "All configured models are free to access.",
                  style = MaterialTheme.typography.bodySmall,
                  color = colors.textTertiary,
                )
              }
            }
          }

          // Configured Providers Overview
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = "AI Providers",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              color = colors.textPrimary,
            )
            providers.forEach { provider ->
              val dotColor =
                when (provider.availability) {
                  AvailabilityStatus.AVAILABLE -> Color(0xFF10B981)
                  AvailabilityStatus.NOT_CONFIGURED -> colors.textTertiary
                  AvailabilityStatus.TEMPORARILY_UNAVAILABLE -> Color(0xFFF59E0B)
                }
              Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = colors.sidebarBg,
                border = BorderStroke(1.dp, colors.divider),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = provider.displayName,
                      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                      color = colors.textPrimary,
                    )
                    Text(
                      text = provider.note,
                      style = MaterialTheme.typography.bodySmall,
                      color = colors.textSecondary,
                    )
                  }
                  Text(
                    text = provider.availability.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                  )
                }
              }
            }
          }

          HorizontalDivider(color = colors.divider)

          // Brand Info
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = colors.sidebarBg,
            border = BorderStroke(1.dp, colors.divider),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                OvobrianBrandMark(size = 18.dp, tint = colors.textPrimary, contentDescription = null)
                Text(
                  text = "OVOBRIAN AI · Phase 2",
                  style = MaterialTheme.typography.titleSmall,
                  color = colors.textPrimary,
                )
              }
              Text(
                text =
                  "Multi-model streaming AI assistant by OVOBRIAN TECH. " +
                    "Active session history stays in memory until permanent cloud storage arrives in Phase 3.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = "Free access · Theme & daily usage saved locally",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textTertiary,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SettingsToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  val colors = OvobrianThemeTokens.colors
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .heightIn(min = 52.dp)
        .clip(RoundedCornerShape(10.dp))
        .clickable { onCheckedChange(!checked) }
        .padding(vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
        color = colors.textPrimary,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = colors.textSecondary,
      )
    }
    Box(modifier = Modifier.background(colors.elevatedSurface)) {
      Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors =
          SwitchDefaults.colors(
            checkedThumbColor = colors.mainBg,
            checkedTrackColor = colors.textPrimary,
            uncheckedThumbColor = colors.textSecondary,
            uncheckedTrackColor = colors.sidebarBg,
            uncheckedBorderColor = colors.composerBorder,
          ),
        modifier = Modifier.testTag(testTag),
      )
    }
  }
}
