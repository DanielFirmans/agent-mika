package com.ellcrp.nicole.core.cap.video

import com.ellcrp.nicole.core.tool.AgentTool

internal object VideoGroup {
    val tools: List<AgentTool> = listOf(VideoFrames, VideoInfoTool, VideoSave(ask = true), VideoGenerate)
}
