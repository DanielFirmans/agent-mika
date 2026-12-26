package com.ellcrp.nicole.frontdesk

import com.ellcrp.nicole.MikaApp
import com.ellcrp.nicole.core.frontdesk.DeskPersona
import com.ellcrp.nicole.core.prompt.PersonaPrompt
import com.ellcrp.nicole.core.prompt.PersonaStyle
import com.ellcrp.nicole.settings.FeatureFlags

/**
 * 前台此刻用的人格,和后台任务取法一样(见 RunPrepStages):设置里选的在用的那一套,对所有对话一样;
 * 人格功能关着、或没选时是默认的称呼、没有人格层。同时叠加侧栏所选情景模式与回复风格。
 */
fun deskPersona(app: MikaApp): DeskPersona {
    val persona = if (FeatureFlags.get(app).persona()) app.personas.active() else null
    val assistant = PersonaPrompt.nickname(persona?.nickname)
    val focus = app.focusProfiles.active()
    val focusBlock = focus?.promptBlock().orEmpty()
    val mergedPrompt = listOfNotNull(
        persona?.prompt?.takeIf { it.isNotBlank() },
        focusBlock.takeIf { it.isNotBlank() },
    ).joinToString("\n\n")
    val style = persona?.style ?: PersonaStyle.DEFAULT
    val layer = if (mergedPrompt.isBlank() && style.isDefault) null
    else PersonaPrompt.layer(persona?.name ?: focus?.name ?: "Focus", mergedPrompt, style, assistant)
    return DeskPersona(assistant, layer)
}
