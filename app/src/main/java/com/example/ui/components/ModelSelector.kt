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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ai.AiProviderId
import com.example.ai.AvailabilityStatus
import com.example.ai.ModelRecord
import com.example.ai.ProviderDescriptor
import com.example.ui.theme.OvobrianThemeTokens

@Composable
fun ModelSelectorMenu(
  expanded: Boolean,
  providers: List<ProviderDescriptor>,
  models: List<ModelRecord>,
  selectedModel: ModelRecord,
  onSelectModel: (ModelRecord) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = OvobrianThemeTokens.colors
  val grouped = models.groupBy { it.providerId }

  DropdownMenu(
    expanded = expanded,
    onDismissRequest = onDismiss,
    modifier = modifier.width(324.dp).background(colors.elevatedSurface),
    shape = RoundedCornerShape(16.dp),
    containerColor = colors.elevatedSurface,
    tonalElevation = 0.dp,
    shadowElevation = 6.dp,
    border = BorderStroke(1.dp, colors.divider),
  ) {
    Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
      providers.forEachIndexed { providerIndex, provider ->
        val providerModels = grouped[provider.id].orEmpty()
        if (providerModels.isEmpty()) return@forEachIndexed

        if (providerIndex > 0) {
          HorizontalDivider(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            color = colors.divider,
          )
        }

        // Provider Header
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = provider.displayName,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textSecondary,
          )
          StatusPill(availability = provider.availability)
        }

        providerModels.forEach { model ->
          val isSelected = model.modelId == selectedModel.modelId
          val isEnabled = model.isSelectable
          val icon =
            when {
              model.modelId.contains("lite") || model.modelId.contains("mini") ||
                model.modelId.contains("haiku") -> Icons.Rounded.Bolt
              model.providerId == AiProviderId.ANTHROPIC -> Icons.Rounded.Psychology
              else -> Icons.Rounded.AutoAwesome
            }

          Row(
            modifier =
              Modifier.fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (isSelected) colors.hoverBg else colors.elevatedSurface)
                .clickable { onSelectModel(model) }
                .alpha(if (isEnabled) 1f else 0.62f)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("model_option_${model.modelId}"),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = icon,
              contentDescription = null,
              tint = colors.textPrimary,
              modifier = Modifier.size(19.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = model.displayName,
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = colors.textPrimary,
                )
                if (model.badge != null && isEnabled) {
                  Surface(color = colors.badgeBg, shape = RoundedCornerShape(6.dp)) {
                    Text(
                      text = model.badge,
                      style = MaterialTheme.typography.labelSmall,
                      color = colors.badgeText,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                  }
                }
              }
              Text(
                text =
                  if (isEnabled) {
                    buildCapabilitySummary(model)
                  } else {
                    model.unavailableReason ?: model.availability.label
                  },
                style = MaterialTheme.typography.bodySmall,
                color = if (isEnabled) colors.textSecondary else colors.textTertiary,
              )
            }
            if (isSelected) {
              Box(modifier = Modifier.padding(start = 6.dp)) {
                Icon(
                  imageVector = Icons.Rounded.Check,
                  contentDescription = "Selected",
                  tint = colors.textPrimary,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }
      }

      HorizontalDivider(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        color = colors.divider,
      )
      Text(
        text = "Free access for all configured models. Fair-use limits apply.",
        style = MaterialTheme.typography.bodySmall,
        color = colors.textTertiary,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
      )
    }
  }
}

@Composable
private fun StatusPill(availability: AvailabilityStatus) {
  val colors = OvobrianThemeTokens.colors
  val dotColor =
    when (availability) {
      AvailabilityStatus.AVAILABLE -> Color(0xFF10B981)
      AvailabilityStatus.NOT_CONFIGURED -> colors.textTertiary
      AvailabilityStatus.TEMPORARILY_UNAVAILABLE -> Color(0xFFF59E0B)
    }
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(dotColor))
    Text(
      text = availability.label,
      style = MaterialTheme.typography.labelSmall,
      color = colors.textTertiary,
    )
  }
}

private fun buildCapabilitySummary(model: ModelRecord): String {
  val parts = mutableListOf<String>()
  model.contextLimitTokens?.let { ctx ->
    val formatted = if (ctx >= 1_000_000) "${ctx / 1_000_000}M ctx" else "${ctx / 1_000}K ctx"
    parts.add(formatted)
  }
  if (model.capabilities.supportsStreaming) parts.add("Streaming")
  if (model.capabilities.supportsImageInput) parts.add("Vision")
  return parts.joinToString(" · ").ifEmpty { model.description }
}
