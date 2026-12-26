package com.ellcrp.nicole.skills

import com.ellcrp.nicole.core.learn.skills.SkillFetch
import com.ellcrp.nicole.core.net.NetProxy
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** 导入技能下载用的那一份 [SkillFetch]:走设置 › 网络代理(和调模型同一套)。 */
object SkillSources {
    val fetch: SkillFetch by lazy {
        SkillFetch(NetProxy.shared.client(OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS)))
    }
}
