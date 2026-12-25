package com.wangzan101.mika.chat

import com.wangzan101.mika.settings.ModelChoice

/**
 * 一个对话自己的运行设置，存在对话目录的 `<id>.settings.json` 里。
 * [main] 为 null 表示跟随全局主模型；[effort] 是主模型的思考档位，null 跟随全局设置。对话设置只影响下一次任务。
 */
data class ConversationSettings(
    val main: ModelChoice? = null,
    val effort: String? = null,
    /** 这个对话下一次任务用哪个引擎跑:"mika" / "opencode";null 跟随全局([com.wangzan101.mika.settings.FeatureFlags.executionEngine])。 */
    val engine: String? = null,
    /** Memory & tone scope for this chat: "global" | "work" | "private" | "custom". */
    val memoryScope: String? = null,
    /** When true, this conversation neither reads nor saves memory. */
    val memoryDisabled: Boolean = false,
    /** Per-conversation OpenCode permission override ("request_review" | "auto" | "turbo"); null follows Settings. */
    val openCodePermission: String? = null,
)
