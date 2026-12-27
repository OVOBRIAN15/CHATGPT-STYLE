package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CodeTextStyle
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.OvobrianColors
import com.example.ui.theme.OvobrianThemeTokens
import kotlinx.coroutines.delay

private sealed interface MarkdownBlock {
  data class Heading(val level: Int, val text: String) : MarkdownBlock
  data class Paragraph(val text: String) : MarkdownBlock
  data class BulletItem(val text: String) : MarkdownBlock
  data class NumberedItem(val index: String, val text: String) : MarkdownBlock
  data class CodeBlock(val language: String, val code: String) : MarkdownBlock
  data class MathBlock(val expression: String) : MarkdownBlock
  data class Quote(val text: String) : MarkdownBlock
  data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
  data object Divider : MarkdownBlock
}

@Composable
fun MarkdownContent(
  markdown: String,
  onLinkClicked: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val colors = OvobrianThemeTokens.colors
  val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
  val uriHandler = LocalUriHandler.current

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    blocks.forEach { block ->
      when (block) {
        is MarkdownBlock.Heading -> {
          val style =
            when (block.level) {
              1 -> MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 27.sp)
              2 -> MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 24.sp)
              else -> MaterialTheme.typography.titleSmall.copy(
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 22.sp,
              )
            }
          Text(
            text = buildInlineAnnotatedString(block.text, colors),
            style = style,
            color = colors.textPrimary,
            modifier = Modifier.padding(top = if (block.level == 1) 4.dp else 6.dp),
          )
        }

        is MarkdownBlock.Paragraph -> {
          val annotated = buildInlineAnnotatedString(block.text, colors)
          val links = annotated.getStringAnnotations(tag = "URL", start = 0, end = annotated.length)
          if (links.isEmpty()) {
            Text(
              text = annotated,
              style = MaterialTheme.typography.bodyLarge,
              color = colors.textPrimary,
            )
          } else {
            @Suppress("DEPRECATION")
            androidx.compose.foundation.text.ClickableText(
              text = annotated,
              style = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
              onClick = { offset ->
                annotated.getStringAnnotations(tag = "URL", start = offset, end = offset)
                  .firstOrNull()?.let { annotation ->
                    runCatching { uriHandler.openUri(annotation.item) }
                      .onFailure { onLinkClicked(annotation.item) }
                    onLinkClicked(annotation.item)
                  }
              },
            )
          }
        }

        is MarkdownBlock.BulletItem -> {
          Row(
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp),
            verticalAlignment = Alignment.Top,
          ) {
            Text(
              text = "•",
              style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
              color = colors.textPrimary,
              modifier = Modifier.padding(end = 10.dp),
            )
            Text(
              text = buildInlineAnnotatedString(block.text, colors),
              style = MaterialTheme.typography.bodyLarge,
              color = colors.textPrimary,
              modifier = Modifier.weight(1f),
            )
          }
        }

        is MarkdownBlock.NumberedItem -> {
          Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
            verticalAlignment = Alignment.Top,
          ) {
            Text(
              text = "${block.index}.",
              style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
              color = colors.textPrimary,
              modifier = Modifier.width(24.dp),
            )
            Text(
              text = buildInlineAnnotatedString(block.text, colors),
              style = MaterialTheme.typography.bodyLarge,
              color = colors.textPrimary,
              modifier = Modifier.weight(1f),
            )
          }
        }

        is MarkdownBlock.CodeBlock -> {
          CodeBlockCard(language = block.language, code = block.code)
        }

        is MarkdownBlock.MathBlock -> {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = colors.codeBg,
            border = BorderStroke(1.dp, colors.codeBorder),
          ) {
            Box(
              modifier =
                Modifier.fillMaxWidth()
                  .horizontalScroll(rememberScrollState())
                  .padding(horizontal = 16.dp, vertical = 12.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = block.expression,
                style = CodeTextStyle,
                color = colors.textPrimary,
              )
            }
          }
        }

        is MarkdownBlock.Quote -> {
          val barColor = colors.composerBorder
          Box(
            modifier =
              Modifier.fillMaxWidth()
                .drawBehind {
                  drawLine(
                    color = barColor,
                    start = Offset(4f, 4f),
                    end = Offset(4f, size.height - 4f),
                    strokeWidth = 6f,
                  )
                }
                .padding(start = 16.dp, top = 2.dp, bottom = 2.dp),
          ) {
            Text(
              text = buildInlineAnnotatedString(block.text, colors),
              style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
              color = colors.textSecondary,
            )
          }
        }

        is MarkdownBlock.Table -> {
          MarkdownTableCard(headers = block.headers, rows = block.rows)
        }

        MarkdownBlock.Divider -> {
          HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            color = colors.divider,
          )
        }
      }
    }
  }
}

@Composable
private fun CodeBlockCard(language: String, code: String) {
  val colors = OvobrianThemeTokens.colors
  val clipboard = LocalClipboardManager.current
  var copied by remember { mutableStateOf(false) }

  LaunchedEffect(copied) {
    if (copied) {
      delay(1800)
      copied = false
    }
  }

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(12.dp),
    color = colors.codeBg,
    border = BorderStroke(1.dp, colors.codeBorder),
  ) {
    Column {
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .background(colors.codeHeaderBg)
            .padding(start = 14.dp, end = 6.dp, top = 2.dp, bottom = 2.dp)
            .heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = language.ifBlank { "code" },
          style = MaterialTheme.typography.labelMedium,
          color = colors.textSecondary,
          modifier = Modifier.weight(1f),
        )
        Row(
          modifier =
            Modifier.heightIn(min = 38.dp)
              .clip(RoundedCornerShape(8.dp))
              .clickable {
                clipboard.setText(AnnotatedString(code))
                copied = true
              }
              .padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(
            imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
            contentDescription = if (copied) "Copied" else "Copy code",
            tint = colors.textSecondary,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text = if (copied) "Copied" else "Copy code",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
          )
        }
      }

      Box(
        modifier =
          Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
      ) {
        Text(
          text = highlightCode(code, colors),
          style = CodeTextStyle,
          color = colors.textPrimary,
        )
      }
    }
  }
}

@Composable
private fun MarkdownTableCard(headers: List<String>, rows: List<List<String>>) {
  val colors = OvobrianThemeTokens.colors
  val scrollState = rememberScrollState()
  val colWidth = 148.dp

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(10.dp),
    color = colors.mainBg,
    border = BorderStroke(1.dp, colors.tableBorder),
  ) {
    Column(modifier = Modifier.horizontalScroll(scrollState)) {
      Row(
        modifier = Modifier.background(colors.tableHeaderBg).height(IntrinsicSize.Min),
      ) {
        headers.forEachIndexed { index, header ->
          Box(
            modifier =
              Modifier.width(colWidth)
                .fillMaxHeight()
                .then(
                  if (index < headers.lastIndex) {
                    Modifier.border(width = 0.5.dp, color = colors.tableBorder)
                  } else {
                    Modifier.border(width = 0.5.dp, color = colors.tableBorder)
                  }
                )
                .padding(horizontal = 12.dp, vertical = 9.dp),
            contentAlignment = Alignment.CenterStart,
          ) {
            Text(
              text = header.trim(),
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color = colors.textPrimary,
            )
          }
        }
      }

      rows.forEach { row ->
        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
          headers.indices.forEach { colIndex ->
            val cell = row.getOrNull(colIndex)?.trim().orEmpty()
            Box(
              modifier =
                Modifier.width(colWidth)
                  .fillMaxHeight()
                  .border(width = 0.5.dp, color = colors.tableBorder)
                  .padding(horizontal = 12.dp, vertical = 9.dp),
              contentAlignment = Alignment.CenterStart,
            ) {
              Text(
                text = buildInlineAnnotatedString(cell, colors),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = colors.textPrimary,
              )
            }
          }
        }
      }
    }
  }
}

private fun parseMarkdownBlocks(raw: String): List<MarkdownBlock> {
  val lines = raw.lines()
  val blocks = mutableListOf<MarkdownBlock>()
  var i = 0

  while (i < lines.size) {
    val line = lines[i]
    val trimmed = line.trim()

    if (trimmed.isEmpty()) {
      i++
      continue
    }

    // Fenced code block
    if (trimmed.startsWith("```")) {
      val language = trimmed.removePrefix("```").trim()
      val codeLines = mutableListOf<String>()
      i++
      while (i < lines.size && !lines[i].trim().startsWith("```")) {
        codeLines.add(lines[i])
        i++
      }
      if (i < lines.size) i++
      blocks.add(MarkdownBlock.CodeBlock(language, codeLines.joinToString("\n")))
      continue
    }

    // Display math block ($$ ... $$)
    if (trimmed.startsWith("$$")) {
      if (trimmed.endsWith("$$") && trimmed.length > 4) {
        val expr = trimmed.removePrefix("$$").removeSuffix("$$").trim()
        blocks.add(MarkdownBlock.MathBlock(expr))
        i++
        continue
      }
      val mathLines = mutableListOf<String>()
      val firstLineRemainder = trimmed.removePrefix("$$").trim()
      if (firstLineRemainder.isNotEmpty()) mathLines.add(firstLineRemainder)
      i++
      while (i < lines.size && !lines[i].trim().endsWith("$$")) {
        mathLines.add(lines[i])
        i++
      }
      if (i < lines.size) {
        val closing = lines[i].trim().removeSuffix("$$").trim()
        if (closing.isNotEmpty()) mathLines.add(closing)
        i++
      }
      blocks.add(MarkdownBlock.MathBlock(mathLines.joinToString("\n")))
      continue
    }

    // Divider
    if (trimmed == "---" || trimmed == "***") {
      blocks.add(MarkdownBlock.Divider)
      i++
      continue
    }

    // Headings
    when {
      trimmed.startsWith("### ") -> {
        blocks.add(MarkdownBlock.Heading(3, trimmed.removePrefix("### ")))
        i++
        continue
      }
      trimmed.startsWith("## ") -> {
        blocks.add(MarkdownBlock.Heading(2, trimmed.removePrefix("## ")))
        i++
        continue
      }
      trimmed.startsWith("# ") -> {
        blocks.add(MarkdownBlock.Heading(1, trimmed.removePrefix("# ")))
        i++
        continue
      }
    }

    // Table detection
    if (trimmed.startsWith("|") && i + 1 < lines.size && isTableSeparator(lines[i + 1].trim())) {
      val headers = splitTableRow(trimmed)
      i += 2
      val rows = mutableListOf<List<String>>()
      while (i < lines.size && lines[i].trim().startsWith("|")) {
        rows.add(splitTableRow(lines[i].trim()))
        i++
      }
      blocks.add(MarkdownBlock.Table(headers, rows))
      continue
    }

    // Blockquote
    if (trimmed.startsWith("> ")) {
      blocks.add(MarkdownBlock.Quote(trimmed.removePrefix("> ")))
      i++
      continue
    }

    // Bullet item
    if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
      blocks.add(MarkdownBlock.BulletItem(trimmed.drop(2)))
      i++
      continue
    }

    // Numbered list item
    val numberedMatch = Regex("^(\\d+)\\.\\s+(.*)$").find(trimmed)
    if (numberedMatch != null) {
      blocks.add(
        MarkdownBlock.NumberedItem(
          index = numberedMatch.groupValues[1],
          text = numberedMatch.groupValues[2],
        )
      )
      i++
      continue
    }

    // Paragraph (join contiguous non-structural lines)
    val paragraphLines = mutableListOf(trimmed)
    i++
    while (i < lines.size) {
      val next = lines[i].trim()
      if (
        next.isEmpty() ||
          next.startsWith("#") ||
          next.startsWith("```") ||
          next.startsWith("$$") ||
          next.startsWith("- ") ||
          next.startsWith("* ") ||
          next.startsWith("> ") ||
          next.startsWith("|") ||
          next == "---" ||
          Regex("^\\d+\\.\\s+").containsMatchIn(next)
      ) {
        break
      }
      paragraphLines.add(next)
      i++
    }
    blocks.add(MarkdownBlock.Paragraph(paragraphLines.joinToString(" ")))
  }

  return blocks
}

private fun isTableSeparator(line: String): Boolean {
  return line.startsWith("|") &&
    line.contains("-") &&
    line.replace("|", "").replace("-", "").replace(":", "").trim().isEmpty()
}

private fun splitTableRow(line: String): List<String> {
  return line.trim().removePrefix("|").removeSuffix("|").split("|")
}

private fun buildInlineAnnotatedString(text: String, colors: OvobrianColors): AnnotatedString {
  val pattern =
    Regex("(\\[([^\\]]+)]\\((https?://[^)]+)\\)|\\*\\*([^*]+)\\*\\*|`([^`]+)`|\\*([^*]+)\\*)")
  return buildAnnotatedString {
    var cursor = 0
    pattern.findAll(text).forEach { match ->
      if (match.range.first > cursor) {
        append(text.substring(cursor, match.range.first))
      }
      when {
        match.groups[2] != null && match.groups[3] != null -> {
          val label = match.groups[2]!!.value
          val url = match.groups[3]!!.value
          val start = length
          append(label)
          addStyle(
            style = SpanStyle(color = colors.linkColor, textDecoration = TextDecoration.Underline),
            start = start,
            end = length,
          )
          addStringAnnotation(tag = "URL", annotation = url, start = start, end = length)
        }
        match.groups[4] != null -> {
          val start = length
          append(match.groups[4]!!.value)
          addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, length)
        }
        match.groups[5] != null -> {
          val start = length
          append(" ${match.groups[5]!!.value} ")
          addStyle(
            SpanStyle(
              fontFamily = JetBrainsMonoFontFamily,
              fontSize = 13.sp,
              background = colors.inlineCodeBg,
              color = colors.textPrimary,
            ),
            start,
            length,
          )
        }
        match.groups[6] != null -> {
          val start = length
          append(match.groups[6]!!.value)
          addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
        }
      }
      cursor = match.range.last + 1
    }
    if (cursor < text.length) {
      append(text.substring(cursor))
    }
  }
}

private fun highlightCode(code: String, colors: OvobrianColors): AnnotatedString {
  val keywords =
    setOf(
      "val",
      "var",
      "fun",
      "class",
      "data",
      "private",
      "public",
      "return",
      "if",
      "else",
      "when",
      "true",
      "false",
      "null",
      "object",
      "package",
      "import",
      "const",
      "let",
      "interface",
      "type",
    )
  val tokenRegex =
    Regex("(//.*|/\\*[\\s\\S]*?\\*/|\"[^\"]*\"|'[^']*'|@[A-Za-z_][A-Za-z0-9_]*|\\b[A-Za-z_][A-Za-z0-9_]*\\b|\\b\\d+\\b)")
  return buildAnnotatedString {
    append(code)
    tokenRegex.findAll(code).forEach { match ->
      val value = match.value
      val color: Color? =
        when {
          value.startsWith("//") || value.startsWith("/*") -> colors.syntaxComment
          value.startsWith("\"") || value.startsWith("'") -> colors.syntaxString
          value.startsWith("@") || value in keywords -> colors.syntaxKeyword
          value.all { it.isDigit() } -> colors.syntaxNumber
          else -> null
        }
      if (color != null) {
        addStyle(
          SpanStyle(color = color),
          start = match.range.first,
          end = match.range.last + 1,
        )
      }
    }
  }
}
