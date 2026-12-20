package com.wangzan101.mika.core.learn.memory

/**
 * Which Focus profile the current memory belongs to. The app binds this to the active Focus profile
 * (Work/Private/…): memory saved while a profile is active is tagged with it, and a task only sees that
 * profile's memory plus profile-less (general) memory. When nothing is bound (null), memory is unscoped —
 * everything is saved generally and everything is injected.
 */
object MemoryProfileScope {
    private var provider: (() -> String?)? = null

    fun bind(provider: () -> String?) {
        this.provider = provider
    }

    /** The active Focus profile id, or null when memory is unscoped. */
    fun activeId(): String? = runCatching { provider?.invoke()?.trim()?.takeIf { it.isNotEmpty() } }.getOrNull()
}
