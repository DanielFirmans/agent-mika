package com.ellcrp.nicole.core.tool

import com.ellcrp.nicole.core.assembly.toolDispatcher
import com.ellcrp.nicole.core.calls.PhoneCallPort
import com.ellcrp.nicole.core.calls.PhoneCallTask
import com.ellcrp.nicole.core.cap.audio.AudioPort
import com.ellcrp.nicole.core.cap.image.ImagePort
import com.ellcrp.nicole.core.cap.image.SavedImage
import com.ellcrp.nicole.core.cap.image.StoredImage
import com.ellcrp.nicole.core.cap.sandbox.FakeSandbox
import com.ellcrp.nicole.core.cap.transcribe.TranscribePort
import com.ellcrp.nicole.core.cap.transcribe.Transcript
import com.ellcrp.nicole.core.cap.web.FakeWebPort
import com.ellcrp.nicole.core.model.GeneratedImage
import com.ellcrp.nicole.core.model.ImageCapabilities
import com.ellcrp.nicole.core.model.ImageReference
import com.ellcrp.nicole.core.model.ImageRequest
import com.ellcrp.nicole.core.model.ImageResponse
import com.ellcrp.nicole.core.model.SavedAudio
import com.ellcrp.nicole.core.model.StoredAudio
import com.ellcrp.nicole.core.model.TtsCapabilities
import com.ellcrp.nicole.core.model.TtsRequest
import com.ellcrp.nicole.core.model.TtsResponse
import kotlinx.serialization.json.JsonObject

/** 每个能力都给了端口的工具分发器(端口不真做事,读类调用碰到会报错):要看全部工具、全部组的测试用。 */
internal fun allCapabilitiesDispatcher() = toolDispatcher(FakeScreen(), web = FakeWebPort(), sandbox = FakeSandbox(), workspace = { "w" }, audio = NoAudioPort, audioSaveEnabled = true, audioSpeakTool = true, transcribe = NoTranscribePort,
            image = NoImagePort, imageSaveEnabled = true, video = NoVideoPort, videoGeneration = NoVideoGeneration, root = object : com.ellcrp.nicole.core.cap.root.RootPort {
            override suspend fun run(command: String, timeoutMs: Long) = com.ellcrp.nicole.core.cap.root.RootRun.Unavailable
        }, deviceFiles = object : com.ellcrp.nicole.core.cap.devicefiles.DeviceFilesPort {
            override suspend fun search(query: com.ellcrp.nicole.core.workspace.DeviceFileSearchQuery): com.ellcrp.nicole.core.workspace.DeviceFileSearchResult = error("read call reached device files")
            override suspend fun list(path: String?, cursor: String?, limit: Int): com.ellcrp.nicole.core.cap.devicefiles.DeviceFilePage = error("read call reached device files")
            override suspend fun importFile(path: String, workspace: String): com.ellcrp.nicole.core.workspace.DeviceFileImport = error("read call reached device files")
        }, phoneCalls = object : PhoneCallPort {
            override suspend fun state() = JsonObject(emptyMap())
            override suspend fun dial(number: String, simId: String?, task: PhoneCallTask?, ownerConversationId: String?) = JsonObject(emptyMap())
            override suspend fun answer(callId: String) = JsonObject(emptyMap())
            override suspend fun hangup(callId: String) = JsonObject(emptyMap())
            override suspend fun takeover() = JsonObject(emptyMap())
        }, phoneData = object : com.ellcrp.nicole.core.cap.phonedata.PhoneDataPort {
            override suspend fun read(kind: String, args: JsonObject): JsonObject = error("read call reached phone data")
            override suspend fun write(kind: String, args: JsonObject): JsonObject = error("read call reached phone data")
            override suspend fun sendSms(to: String, text: String, sim: String?): JsonObject = error("read call reached phone data")
        }, mediaImporter = com.ellcrp.nicole.core.cap.phonedata.MediaImporter { _, _ -> error("read call reached media import") }, channelOwner = object : com.ellcrp.nicole.core.cap.channel.ChannelOwnerPort {
            override fun channels() = emptyList<String>()
            override suspend fun send(text: String, channel: String?) = com.ellcrp.nicole.core.cap.channel.ChannelOwnerResult(com.ellcrp.nicole.core.cap.channel.ChannelOwnerResult.Status.Unavailable)
        }, miniapps = NoMiniApps, obsidian = NoObsidianPort)

private object NoObsidianPort : com.ellcrp.nicole.core.general.ObsidianPort {
        override suspend fun addTodo(text: String, tag: String) = error("read call reached obsidian")
        override suspend fun quickCapture(text: String, tag: String) = error("read call reached obsidian")
        override fun listTodos(limit: Int): List<String> = error("read call reached obsidian")
        override fun search(query: String, maxChars: Int): String? = error("read call reached obsidian")
        override suspend fun sync() = error("read call reached obsidian")
        override fun status() = com.ellcrp.nicole.core.general.ObsidianVaultStatus(false)
    }

private object NoVideoPort : com.ellcrp.nicole.core.cap.video.VideoPort {
        override suspend fun info(path: String) = com.ellcrp.nicole.core.cap.video.VideoInfo(path, null, 0, 0, "video/mp4", 0, false)
        override suspend fun frames(path: String, count: Int) = emptyList<com.ellcrp.nicole.core.cap.video.VideoFrame>()
        override suspend fun saveToMovies(path: String, name: String?) = com.ellcrp.nicole.core.cap.video.SavedVideo("Movies/Mika/x.mp4", "content://x", 0)
    }

private object NoVideoGeneration : com.ellcrp.nicole.core.cap.video.VideoGenerationPort {
        override val modelName = "test-video"
        override val capabilities = com.ellcrp.nicole.core.model.VideoCapabilities()
        override suspend fun generate(
            request: com.ellcrp.nicole.core.cap.video.VideoGenerationRequest,
            onStage: suspend (com.ellcrp.nicole.core.model.VideoJobStage) -> Unit,
        ) =
            com.ellcrp.nicole.core.cap.video.VideoTake("/workspace/out/video/x.mp4", null, 0, 0, null)
    }

private object NoTranscribePort : TranscribePort {
        override suspend fun transcribe(path: String, language: String?) = Transcript("")
    }

private object NoAudioPort : AudioPort {
        override val modelName = "test-voice"
        override val capabilities = TtsCapabilities(maxChars = 100, formats = setOf("wav"))
        override suspend fun synthesize(request: TtsRequest) = TtsResponse(ByteArray(0), "audio/wav")
        override suspend fun store(response: TtsResponse, nameHint: String?, text: String) = StoredAudio("/workspace/out/audio/x.wav", 0, "audio/wav")
        override suspend fun saveToMusic(path: String, name: String?) = SavedAudio("Music/Mika/x.wav", "content://x", 0)
        override suspend fun speak(request: TtsRequest) {}
    }

private object NoMiniApps : com.ellcrp.nicole.core.miniapp.MiniAppPort {
        override fun list(): List<com.ellcrp.nicole.core.miniapp.IndexApp> = error("read call reached mini apps")
        override fun card(id: String): String? = error("read call reached mini apps")
        override fun file(id: String, path: String): String? = error("read call reached mini apps")
        override fun query(id: String, action: String?, sql: String?, params: JsonObject, forModel: Boolean): com.ellcrp.nicole.core.miniapp.ActionResult =
            error("read call reached mini apps")
        override suspend fun run(id: String, action: String, params: JsonObject, source: String, allowAsk: Boolean, page: com.ellcrp.nicole.core.miniapp.PageCaller?): com.ellcrp.nicole.core.miniapp.ActionResult =
            error("read call reached mini apps")
        override fun undo(id: String, batch: Long, source: String): com.ellcrp.nicole.core.miniapp.ActionResult = error("read call reached mini apps")
        override fun batchOf(id: String, table: String, row: Long): Long? = error("read call reached mini apps")
        override suspend fun save(req: com.ellcrp.nicole.core.miniapp.SaveRequest): com.ellcrp.nicole.core.miniapp.SaveOutcome = error("read call reached mini apps")
        override fun boundTo(conversationId: String): String? = null
        override fun signals(id: String, signals: Set<String>) {}
    }

private object NoImagePort : ImagePort {
        override val modelName = "test-image"
        override val capabilities = ImageCapabilities(supportsEdit = true, maxReferences = 1, maxCount = 1)
        override suspend fun generate(request: ImageRequest) = ImageResponse(emptyList())
        override suspend fun readReference(path: String) = ImageReference(ByteArray(0), "image/png")
        override suspend fun store(image: GeneratedImage, nameHint: String?, prompt: String) = StoredImage("/workspace/out/images/x.png", 0, 0, 0)
        override suspend fun saveToGallery(path: String, name: String?) = SavedImage("Pictures/Mika/x.png", "content://x", 0)
    }
