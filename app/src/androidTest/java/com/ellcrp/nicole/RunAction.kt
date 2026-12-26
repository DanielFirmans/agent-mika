package com.ellcrp.nicole

import com.ellcrp.nicole.core.action.ActionExecutor
import com.ellcrp.nicole.core.action.ActionRecorder
import com.ellcrp.nicole.core.action.Origin
import com.ellcrp.nicole.core.action.execution
import com.ellcrp.nicole.core.safety.guard.OperationGuards
import com.ellcrp.nicole.core.model.Part
import com.ellcrp.nicole.core.run.record.RunSink
import com.ellcrp.nicole.core.tool.ToolDispatcher
import com.ellcrp.nicole.core.tool.ToolExecution

/** 设备测试里直接做一个工具调用:和产品一样经执行入口(不配确认关卡,不等锁屏)。 */
suspend fun ToolDispatcher.runAction(call: Part.ToolCall): ToolExecution =
    ActionExecutor(this, OperationGuards(), null, gate = {}, recorder = ActionRecorder(RunSink.NONE)).run(call, Origin.Model(0)).execution()
