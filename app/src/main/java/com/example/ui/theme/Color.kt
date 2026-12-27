package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Light Mode — crisp white ChatGPT-inspired palette
val LightMainBg = Color(0xFFFFFFFF)
val LightSidebarBg = Color(0xFFF9F9F9)
val LightElevatedSurface = Color(0xFFFFFFFF)
val LightHoverBg = Color(0xFFECECEC)
val LightActiveItemBg = Color(0xFFE7E7E7)
val LightUserBubbleBg = Color(0xFFF4F4F4)
val LightComposerBg = Color(0xFFFFFFFF)
val LightComposerBorder = Color(0xFFE2E2E2)
val LightDivider = Color(0xFFE8E8E8)
val LightTextPrimary = Color(0xFF0D0D0D)
val LightTextSecondary = Color(0xFF5D5D5D)
val LightTextTertiary = Color(0xFF8E8E8E)
val LightCodeBg = Color(0xFFF8F8F8)
val LightCodeHeaderBg = Color(0xFFEDEDED)
val LightCodeBorder = Color(0xFFE2E2E2)
val LightInlineCodeBg = Color(0xFFECECEC)
val LightTableHeaderBg = Color(0xFFF3F3F3)
val LightTableBorder = Color(0xFFE0E0E0)
val LightLinkColor = Color(0xFF0F62FE)
val LightSendActiveBg = Color(0xFF0D0D0D)
val LightSendActiveFg = Color(0xFFFFFFFF)
val LightSendDisabledBg = Color(0xFFEAEAEA)
val LightSendDisabledFg = Color(0xFFA6A6A6)
val LightBadgeBg = Color(0xFFF0F0F0)
val LightBadgeText = Color(0xFF525252)
val LightDanger = Color(0xFFDC2626)

// Dark Mode — deep charcoal ChatGPT-inspired palette
val DarkMainBg = Color(0xFF212121)
val DarkSidebarBg = Color(0xFF171717)
val DarkElevatedSurface = Color(0xFF2F2F2F)
val DarkHoverBg = Color(0xFF2B2B2B)
val DarkActiveItemBg = Color(0xFF2F2F2F)
val DarkUserBubbleBg = Color(0xFF2F2F2F)
val DarkComposerBg = Color(0xFF303030)
val DarkComposerBorder = Color(0xFF424242)
val DarkDivider = Color(0xFF333333)
val DarkTextPrimary = Color(0xFFECECEC)
val DarkTextSecondary = Color(0xFFB4B4B4)
val DarkTextTertiary = Color(0xFF8E8E8E)
val DarkCodeBg = Color(0xFF0D0D0D)
val DarkCodeHeaderBg = Color(0xFF262626)
val DarkCodeBorder = Color(0xFF333333)
val DarkInlineCodeBg = Color(0xFF333333)
val DarkTableHeaderBg = Color(0xFF2A2A2A)
val DarkTableBorder = Color(0xFF3A3A3A)
val DarkLinkColor = Color(0xFF60A5FA)
val DarkSendActiveBg = Color(0xFFFFFFFF)
val DarkSendActiveFg = Color(0xFF0D0D0D)
val DarkSendDisabledBg = Color(0xFF424242)
val DarkSendDisabledFg = Color(0xFF787878)
val DarkBadgeBg = Color(0xFF303030)
val DarkBadgeText = Color(0xFFBDBDBD)
val DarkDanger = Color(0xFFEF4444)

// Subtle syntax highlight colors for code blocks
val SyntaxKeywordLight = Color(0xFFAF00DB)
val SyntaxStringLight = Color(0xFF047857)
val SyntaxCommentLight = Color(0xFF6B7280)
val SyntaxNumberLight = Color(0xFFB45309)

val SyntaxKeywordDark = Color(0xFFC084FC)
val SyntaxStringDark = Color(0xFF6EE7B7)
val SyntaxCommentDark = Color(0xFF7E8794)
val SyntaxNumberDark = Color(0xFFFCD34D)

@Immutable
data class OvobrianColors(
  val isDark: Boolean,
  val mainBg: Color,
  val sidebarBg: Color,
  val elevatedSurface: Color,
  val hoverBg: Color,
  val activeItemBg: Color,
  val userBubbleBg: Color,
  val composerBg: Color,
  val composerBorder: Color,
  val divider: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val textTertiary: Color,
  val codeBg: Color,
  val codeHeaderBg: Color,
  val codeBorder: Color,
  val inlineCodeBg: Color,
  val tableHeaderBg: Color,
  val tableBorder: Color,
  val linkColor: Color,
  val sendActiveBg: Color,
  val sendActiveFg: Color,
  val sendDisabledBg: Color,
  val sendDisabledFg: Color,
  val badgeBg: Color,
  val badgeText: Color,
  val danger: Color,
  val syntaxKeyword: Color,
  val syntaxString: Color,
  val syntaxComment: Color,
  val syntaxNumber: Color,
)

val LightOvobrianColors =
  OvobrianColors(
    isDark = false,
    mainBg = LightMainBg,
    sidebarBg = LightSidebarBg,
    elevatedSurface = LightElevatedSurface,
    hoverBg = LightHoverBg,
    activeItemBg = LightActiveItemBg,
    userBubbleBg = LightUserBubbleBg,
    composerBg = LightComposerBg,
    composerBorder = LightComposerBorder,
    divider = LightDivider,
    textPrimary = LightTextPrimary,
    textSecondary = LightTextSecondary,
    textTertiary = LightTextTertiary,
    codeBg = LightCodeBg,
    codeHeaderBg = LightCodeHeaderBg,
    codeBorder = LightCodeBorder,
    inlineCodeBg = LightInlineCodeBg,
    tableHeaderBg = LightTableHeaderBg,
    tableBorder = LightTableBorder,
    linkColor = LightLinkColor,
    sendActiveBg = LightSendActiveBg,
    sendActiveFg = LightSendActiveFg,
    sendDisabledBg = LightSendDisabledBg,
    sendDisabledFg = LightSendDisabledFg,
    badgeBg = LightBadgeBg,
    badgeText = LightBadgeText,
    danger = LightDanger,
    syntaxKeyword = SyntaxKeywordLight,
    syntaxString = SyntaxStringLight,
    syntaxComment = SyntaxCommentLight,
    syntaxNumber = SyntaxNumberLight,
  )

val DarkOvobrianColors =
  OvobrianColors(
    isDark = true,
    mainBg = DarkMainBg,
    sidebarBg = DarkSidebarBg,
    elevatedSurface = DarkElevatedSurface,
    hoverBg = DarkHoverBg,
    activeItemBg = DarkActiveItemBg,
    userBubbleBg = DarkUserBubbleBg,
    composerBg = DarkComposerBg,
    composerBorder = DarkComposerBorder,
    divider = DarkDivider,
    textPrimary = DarkTextPrimary,
    textSecondary = DarkTextSecondary,
    textTertiary = DarkTextTertiary,
    codeBg = DarkCodeBg,
    codeHeaderBg = DarkCodeHeaderBg,
    codeBorder = DarkCodeBorder,
    inlineCodeBg = DarkInlineCodeBg,
    tableHeaderBg = DarkTableHeaderBg,
    tableBorder = DarkTableBorder,
    linkColor = DarkLinkColor,
    sendActiveBg = DarkSendActiveBg,
    sendActiveFg = DarkSendActiveFg,
    sendDisabledBg = DarkSendDisabledBg,
    sendDisabledFg = DarkSendDisabledFg,
    badgeBg = DarkBadgeBg,
    badgeText = DarkBadgeText,
    danger = DarkDanger,
    syntaxKeyword = SyntaxKeywordDark,
    syntaxString = SyntaxStringDark,
    syntaxComment = SyntaxCommentDark,
    syntaxNumber = SyntaxNumberDark,
  )
