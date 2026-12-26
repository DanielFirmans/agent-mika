package com.ellcrp.nicole.wechat

import com.ellcrp.nicole.channel.PreparedInboundImage
import com.ellcrp.nicole.channel.prepareInboundImage
import com.ellcrp.nicole.core.cap.wechat.WechatDownloadedImage

internal fun prepareWechatImage(image: WechatDownloadedImage): PreparedWechatImage =
    prepareInboundImage(image.bytes, image.extension)
