package com.ellcrp.nicole.core.cap.transcribe

import com.ellcrp.nicole.core.tool.AgentTool

internal object TranscribeGroup {
    val tools: List<AgentTool> = listOf(AudioTranscribe)
}
