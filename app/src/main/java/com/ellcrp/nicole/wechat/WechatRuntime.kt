package com.ellcrp.nicole.wechat

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.util.Log
import com.ellcrp.nicole.BuildConfig
import com.ellcrp.nicole.MikaApp
import com.ellcrp.nicole.R
import com.ellcrp.nicole.channel.ChannelLinkRuntime
import com.ellcrp.nicole.channel.channelTaskGateway
import com.ellcrp.nicole.channel.startChannelService
import com.ellcrp.nicole.i18n.tr
import com.ellcrp.nicole.core.net.NetProxy
import com.ellcrp.nicole.core.run.ChannelPeer
import com.ellcrp.nicole.core.run.Delivery
import com.ellcrp.nicole.core.run.MemoryOwnerIdentity
import com.ellcrp.nicole.core.cap.wechat.WechatAccount
import com.ellcrp.nicole.core.cap.wechat.WechatApi
import com.ellcrp.nicole.core.cap.wechat.WechatHttpException
import com.ellcrp.nicole.core.cap.wechat.WechatQrStart
import com.ellcrp.nicole.settings.FeatureFlags
import com.ellcrp.nicole.task.TaskService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlin.math.min

/** 单账号、私聊文字和图片的微信运行时。监听存活由独立前台服务负责，任务仍只进 TaskService。 */
class WechatRuntime(
    context: Context,
    val store: WechatStore,
    client: OkHttpClient? = null,
) : ChannelLinkRuntime(context) {
    private val http = client ?: NetProxy.shared.client(OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).writeTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS))
    private val api = WechatApi(http, BuildConfig.VERSION_NAME)

    override val channel = WechatChannel(store, api,
        activeAsk = ::activeAsk,
        imageFiles = androidWechatImages(context, api) { FeatureFlags.get(context).attachmentMaxBytes() },
        imageFailureText = { tr(R.string.wechat_image_receive_failed) },
        reportImageFailure = ::reportNotice)

    val allowUnlock: StateFlow<Boolean> = store.allowUnlock

    override val service = WechatService::class.java
    override val remoteUnlock = true
    override val titleRes = R.string.wechat_title
    override fun canUnlock(peer: ChannelPeer) = store.canUnlock(peer)
    fun acknowledge(messageId: String) = store.acknowledge(messageId)

    override val tag = TAG
    override fun isBound() = store.account() != null
    override fun isEnabled() = store.enabled() && store.account() != null
    override fun saveEnabled(enabled: Boolean) = store.setEnabled(enabled)
    override fun ownerPeer() = store.account()?.let { ChannelPeer(WechatChannel.ID, it.ownerId, "") }
    override fun clearBinding() = store.clear()
    /** 微信要有主人最近一条消息留下的 context token 才能主动发。 */
    override fun ownerDeliveryPeer() = store.boundOwnerPeer()
    override fun isRevoked(e: Exception) = e is WechatHttpException && (e.httpCode == 401 || e.httpCode == 403)

    override suspend fun runSession(connected: () -> Unit) {
        channel.pollOnce()
        connected()
    }

    override fun setEnabled(enabled: Boolean) {
        if (enabled) check(store.account() != null) { "Bind WeChat before enabling it" }
        super.setEnabled(enabled)
    }

    fun setUnlockAllowed(allowed: Boolean) = store.setUnlockAllowed(allowed)

    suspend fun startLogin(): WechatQrStart = withContext(Dispatchers.IO) { api.startLogin() }

    /** 调用方取消时只停止本次扫码等待，不影响已绑定账号的监听。 */
    suspend fun awaitLogin(qrcode: String): WechatAccount? {
        require(qrcode.isNotBlank()) { "Missing QR code key" }
        while (currentCoroutineContext().isActive) {
            val status = withContext(Dispatchers.IO) { api.pollLogin(qrcode) }
            status.account()?.let { account ->
                store.account()?.let { old -> owners.unbind(ChannelPeer(WechatChannel.ID, old.ownerId, "")) }
                store.saveAccount(account)
                store.setEnabled(true)
                owners.bind(ChannelPeer(WechatChannel.ID, account.ownerId, ""))
                // 旧账号的长轮询必须在这里取消；新请求从已清空的账号游标开始。
                restartMonitor()
                ensureRunning()
                return account
            }
            if (status.status == "expired") return null
            if (status.status == "confirmed") throw IllegalStateException("Incomplete confirmed login response")
            if (status.status != "wait") delay(1_000)
        }
        return null
    }

    companion object { private const val TAG = "MikaWechat" }
}
