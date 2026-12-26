package com.ellcrp.nicole.wechat

import com.ellcrp.nicole.R
import com.ellcrp.nicole.channel.ChannelKeepAliveService

/** 只保活微信长轮询；任务执行仍由 TaskService 管理。启停规则见 [ChannelKeepAliveService]。 */
class WechatService : ChannelKeepAliveService() {
    override val channelId = WechatChannel.ID
    override val notificationId = NOTIFICATION_ID
    override val turnOffAction = ACTION_TURN_OFF
    override val titleRes = R.string.wechat_notif_title
    override val bodyRes = R.string.wechat_notif_body
    override val turnOffRes = R.string.wechat_turn_off

    companion object {
        const val ACTION_TURN_OFF = "com.ellcrp.nicole.wechat.TURN_OFF"
        /** 和 [com.ellcrp.nicole.mcp.McpService](30_001)、[com.ellcrp.nicole.settings.ChatGptSignInService](30_002)的前台通知错开:它们可能同时开着。 */
        internal const val NOTIFICATION_ID = 30_003
    }
}
