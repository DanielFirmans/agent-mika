package com.wangzan101.mika.opencode

import com.wangzan101.mika.MikaApp

/**
 * OpenCode 引擎的入口:设置、安装、server 起停、API 客户端,一站式拿。
 * 挂在 [MikaApp.openCode];设置页和后面的引擎路由都从这里取。
 */
class OpenCodeEngine(app: MikaApp) {
    val settings = OpenCodeSettings(app)
    val api = OpenCodeApi(settings)
    val runtime = OpenCodeRuntime(app)
    val server = OpenCodeServer(app, runtime, api)
    /** 对话 → OpenCode 会话的对应(多轮接着聊)。 */
    val sessions = OpenCodeSessionRegistry(app)
}