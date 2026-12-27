package com.example.data

import com.example.model.SuggestionIconType
import com.example.model.SuggestionPrompt

/**
 * Starter prompt suggestions displayed on the empty new-chat greeting screen.
 * No fake or hardcoded AI responses are shipped in Phase 2.
 */
object PromptSuggestions {
  val items =
    listOf(
      SuggestionPrompt(
        id = "write",
        title = "Help me write something",
        starterText = "Draft a crisp product launch announcement for OVOBRIAN AI.",
        iconType = SuggestionIconType.WRITE,
      ),
      SuggestionPrompt(
        id = "explain",
        title = "Explain a complex topic",
        starterText = "Explain how vector embeddings work in simple terms with an example.",
        iconType = SuggestionIconType.EXPLAIN,
      ),
      SuggestionPrompt(
        id = "idea",
        title = "Generate an idea",
        starterText = "Brainstorm 5 useful features for a clean, minimal AI workspace.",
        iconType = SuggestionIconType.IDEA,
      ),
      SuggestionPrompt(
        id = "code",
        title = "Help me with coding",
        starterText = "Write a clean Kotlin coroutine retry helper with exponential backoff.",
        iconType = SuggestionIconType.CODE,
      ),
    )
}
