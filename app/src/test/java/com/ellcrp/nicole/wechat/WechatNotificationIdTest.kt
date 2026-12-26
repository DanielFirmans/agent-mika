package com.ellcrp.nicole.wechat

import com.ellcrp.nicole.settings.ChatGptSignInService
import org.junit.Assert.assertEquals
import org.junit.Test

class WechatNotificationIdTest {
    /** 同一编号的通知后发的顶掉先发的:能同时开着的前台服务各用各的编号。 */
    @Test fun foregroundServicesUseTheirOwnIds() {
        val ids = mapOf(
            "WechatService" to WechatService.NOTIFICATION_ID,
            "ChatGptSignInService" to ChatGptSignInService.NOTIFICATION_ID,
            "TelegramService" to com.ellcrp.nicole.telegram.TelegramService.NOTIFICATION_ID,
            "DiscordService" to com.ellcrp.nicole.discord.DiscordService.NOTIFICATION_ID,
            "SlackService" to com.ellcrp.nicole.slack.SlackService.NOTIFICATION_ID,
        )
        assertEquals(ids.toString(), ids.size, ids.values.toSet().size)
    }
}
