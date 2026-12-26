package com.ellcrp.nicole.discord

import android.content.Context
import com.ellcrp.nicole.channel.ChannelImagePolicy
import com.ellcrp.nicole.channel.PreparedInboundImage
import com.ellcrp.nicole.channel.RemoteImage
import com.ellcrp.nicole.channel.SavedChannelImage
import com.ellcrp.nicole.channel.StoredRemoteImages
import com.ellcrp.nicole.channel.prepareInboundImage
import com.ellcrp.nicole.channel.withInboundExtension
import com.ellcrp.nicole.core.cap.discord.DiscordApi
import com.ellcrp.nicole.core.cap.discord.DiscordAttachment
import com.ellcrp.nicole.core.cap.discord.DiscordMessage
import com.ellcrp.nicole.core.run.ChannelPeer
import com.ellcrp.nicole.core.run.Delivery
import com.ellcrp.nicole.core.workspace.SandboxTree
import com.ellcrp.nicole.core.workspace.WorkspaceFileGate
import java.io.File
import java.io.InputStream

interface DiscordImages {
    suspend fun saveIncoming(message: DiscordMessage, peer: ChannelPeer, maxBytes: Long): List<SavedDiscordImage>
    suspend fun verify(peer: ChannelPeer, image: Delivery.Image): Boolean
    suspend fun read(peer: ChannelPeer, image: Delivery.Image): ByteArray
}

typealias SavedDiscordImage = SavedChannelImage

/** 消息带的图;没带图而引用了带图的消息时用被引用消息的图([ChannelImagePolicy.withQuoted])。 */
fun DiscordMessage.imageAttachments(): List<DiscordAttachment> =
    ChannelImagePolicy.withQuoted(attachments.filter { it.isImage() }) {
        referencedMessage?.attachments.orEmpty().filter { it.isImage() }
    }

/** Discord 的图按附件 URL 下载,落盘规则走 [StoredRemoteImages]。 */
class StoredDiscordImages(private val remote: StoredRemoteImages) : DiscordImages {
    constructor(
        tempDir: File,
        workspace: (String) -> File,
        gate: WorkspaceFileGate,
        tree: SandboxTree,
        download: suspend (String, Long) -> ByteArray,
        maxDownloadBytes: () -> Long,
        room: (String) -> Boolean,
        openExport: (String) -> InputStream?,
        prepare: (ByteArray, String) -> PreparedInboundImage = ::prepareInboundImage,
    ) : this(StoredRemoteImages(tempDir, workspace, gate, tree, download, maxDownloadBytes, room, openExport, prepare))

    override suspend fun saveIncoming(message: DiscordMessage, peer: ChannelPeer, maxBytes: Long): List<SavedDiscordImage> {
        // 消息 ID 只用来区分不同消息:去掉路径分隔符等字符并限长,避免拼进文件名后带路径或超长。
        val prefix = "discord_${StoredRemoteImages.safeName(message.id, "unknown").take(32)}_"
        val images = message.imageAttachments().mapIndexed { index, att ->
            val file = StoredRemoteImages.safeName(att.filename, "img_$index.jpg").takeLast(64)
            RemoteImage(att.url.ifBlank { att.proxyUrl.orEmpty() }, att.contentType, att.filename) { ext ->
                prefix + withInboundExtension(file, ext)
            }
        }
        return remote.saveIncoming(images, peer, maxBytes)
    }

    override suspend fun verify(peer: ChannelPeer, image: Delivery.Image) = remote.verify(peer, image)
    override suspend fun read(peer: ChannelPeer, image: Delivery.Image) = remote.read(peer, image)
}

internal fun androidDiscordImages(context: Context, api: DiscordApi, maxDownloadBytes: () -> Long): DiscordImages =
    StoredDiscordImages(
        StoredRemoteImages.android(context, "discord-images", { url, limit -> api.downloadAttachment(url, limit) }) {
            ChannelImagePolicy.byteLimit(maxDownloadBytes(), DiscordApi.MAX_DOWNLOAD_BYTES)
        },
    )
