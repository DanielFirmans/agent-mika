package com.wangzan101.mika.memory

/**
 * Separates memories & response tone without breaking existing serialized `MemoryItem` records.
 * Scope tags are stored inside `keywords` as `scope:<name>`; untagged items default to [Global].
 */
enum class MemoryScope(val id: String, val label: String) {
    Global("global", "Global"),
    Work("work", "Work"),
    Private("private", "Private"),
    Custom("custom", "Custom");

    companion object {
        private const val PREFIX = "scope:"

        fun parse(raw: String?): MemoryScope =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: Global

        fun ofKeywords(keywords: List<String>): MemoryScope {
            val tag = keywords.firstOrNull { it.startsWith(PREFIX, ignoreCase = true) } ?: return Global
            return parse(tag.substringAfter(':'))
        }

        fun withScope(keywords: List<String>, scope: MemoryScope): List<String> {
            val cleaned = keywords.filterNot { it.startsWith(PREFIX, ignoreCase = true) }
            return if (scope == Global) cleaned else listOf("$PREFIX${scope.id}") + cleaned
        }

        fun displayKeywords(keywords: List<String>): List<String> =
            keywords.filterNot { it.startsWith(PREFIX, ignoreCase = true) }

        /** Whether a memory belongs in a chat running with [activeScope]. */
        fun visibleIn(itemScope: MemoryScope, activeScope: MemoryScope): Boolean =
            itemScope == Global || activeScope == Global && itemScope == Custom || itemScope == activeScope

        /** Automatic response tone hint injected into front-desk background for the active scope. */
        fun toneDirective(scope: MemoryScope): String? = when (scope) {
            Work -> "Active context mode: WORK. Reply in a structured, clear, concise, and professional tone (use clean headings or bullet points when helpful)."
            Private -> "Active context mode: PRIVATE. Reply in a relaxed, warm, casual, and friendly tone. Do not mix in Work-only memories."
            Custom -> "Active context mode: CUSTOM. Follow the user's custom preferences."
            Global -> null
        }
    }
}
