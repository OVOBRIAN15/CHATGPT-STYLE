package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.OvobrianThemeTokens

/**
 * Original minimalist geometric orbital "O" emblem for OVOBRIAN AI.
 * Three balanced interlocking orbital arcs framing a crisp central void.
 */
@Composable
fun OvobrianBrandMark(
  modifier: Modifier = Modifier,
  size: Dp = 24.dp,
  tint: Color = OvobrianThemeTokens.colors.textPrimary,
  contentDescription: String? = "OVOBRIAN AI logo",
) {
  val semanticModifier =
    if (contentDescription != null) {
      modifier.semantics { this.contentDescription = contentDescription }
    } else {
      modifier
    }

  Canvas(modifier = semanticModifier.size(size)) {
    val diameter = this.size.minDimension
    val center = Offset(this.size.width / 2f, this.size.height / 2f)
    val strokeWidth = diameter * 0.115f
    val arcRadius = diameter * 0.36f
    val innerRadius = diameter * 0.18f

    // Crisp inner O-ring
    drawCircle(
      color = tint,
      radius = innerRadius,
      center = center,
      style = Stroke(width = strokeWidth * 0.85f),
    )

    // Three balanced interlocking outer orbital arcs
    val topLeft = Offset(center.x - arcRadius, center.y - arcRadius)
    val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
    val angles = floatArrayOf(-80f, 40f, 160f)
    angles.forEach { startAngle ->
      drawArc(
        color = tint,
        startAngle = startAngle,
        sweepAngle = 92f,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
      )
    }
  }
}
