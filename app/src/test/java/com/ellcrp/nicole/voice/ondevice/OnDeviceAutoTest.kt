package com.ellcrp.nicole.voice.ondevice

import com.ellcrp.nicole.i18n.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.ellcrp.nicole.voice.model.FakeVoiceOwnedAccountSource
import com.ellcrp.nicole.voice.model.FakeVoiceProviderAccountSource
import com.ellcrp.nicole.voice.model.MemoryVoiceCatalogBackend
import com.ellcrp.nicole.voice.model.VoiceAccountResolver
import com.ellcrp.nicole.voice.model.VoiceAdapterRegistry
import com.ellcrp.nicole.voice.model.VoiceCatalogStore
import com.ellcrp.nicole.voice.model.VoiceModelEnvironment
import com.ellcrp.nicole.voice.model.adapters.FakeOnDeviceBackend
import com.ellcrp.nicole.voice.model.adapters.installTestPack
import com.ellcrp.nicole.voice.model.adapters.testPackEntry

class OnDeviceAutoTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun entry(id: String, recommendedFor: List<String>) = VoicePackEntry(
        id = id, version = 1, backend = "fake", family = "f", displayName = id,
        languages = listOf("zh", "en"), recommendedFor = recommendedFor,
        files = listOf(VoicePackFile("m.onnx", "model", 3, "00".repeat(32))),
        license = VoicePackLicense("MIT", "LICENSE", "test"), upstream = "https://example.invalid/",
    )

    private val catalog = VoicePackCatalog(
        "https://example.invalid/",
        listOf(entry("sense", listOf("zh-Hans")), entry("whisper", listOf("id")), entry("dolphin", listOf("en"))),
    )

    private fun installed(vararg ids: String): (VoicePackEntry) -> Boolean = { it.id in ids }

    @Test fun autoUsesRecommendedPack() {
        // 两个都装了:按识别语言推荐的那个优先,不按清单顺序
        assertEquals("whisper", OnDeviceAuto.pick("id-ID", AppLanguage.English, catalog, installed("sense", "whisper"))?.id)
        assertEquals("dolphin", OnDeviceAuto.pick("en-US", AppLanguage.Indonesian, catalog, installed("sense", "dolphin"))?.id)
    }

    @Test fun recommendationFollowsAppLanguageWhenNoSpeechTag() {
        assertEquals("whisper", OnDeviceAuto.pick(null, AppLanguage.Indonesian, catalog, installed("sense", "whisper"))?.id)
    }

    @Test fun autoFallsBackToAnyPack() {
        // 推荐的(sense)没装:用清单里第一个装了的
        assertEquals("whisper", OnDeviceAuto.pick("zh-CN", AppLanguage.SimplifiedChinese, catalog, installed("dolphin", "whisper"))?.id)
    }

    @Test fun nothingInstalledPicksNothing() {
        assertNull(OnDeviceAuto.pick("zh-CN", AppLanguage.SimplifiedChinese, catalog, installed()))
    }

    @Test fun installedPackNeedsFilesSupportedDeviceAndRegistration() {
        val root = tmp.newFolder("voice-models")
        val pack = testPackEntry("sense")
        val voiceCatalog = VoiceCatalogStore(MemoryVoiceCatalogBackend(), migrated = true)
        fun env(abi: Boolean) = VoiceModelEnvironment(
            catalog = voiceCatalog,
            accountResolver = VoiceAccountResolver(FakeVoiceProviderAccountSource(), FakeVoiceOwnedAccountSource()),
            registry = VoiceAdapterRegistry(),
            credentials = FakeVoiceOwnedAccountSource(),
            voicePacks = VoicePackStore(root) { Long.MAX_VALUE },
            voicePackCatalog = { VoicePackCatalog("https://example.invalid/", listOf(pack)) },
            voicePackBackends = OnDeviceBackends(listOf(FakeOnDeviceBackend(abi = abi))),
        )

        voiceCatalog.installVoicePack(pack)
        assertNull("files missing", OnDeviceAuto.installedPack(env(abi = true), "zh-CN"))
        installTestPack(root, pack)
        assertEquals("sense", OnDeviceAuto.installedPack(env(abi = true), "zh-CN"))
        assertNull("device cannot run it", OnDeviceAuto.installedPack(env(abi = false), "zh-CN"))
        voiceCatalog.removeVoicePack("sense")
        assertNull("not registered in the voice catalog", OnDeviceAuto.installedPack(env(abi = true), "zh-CN"))
    }

    @Test fun environmentWithoutPacksPicksNothing() {
        val env = VoiceModelEnvironment(
            catalog = VoiceCatalogStore(MemoryVoiceCatalogBackend(), migrated = true),
            accountResolver = VoiceAccountResolver(FakeVoiceProviderAccountSource(), FakeVoiceOwnedAccountSource()),
            registry = VoiceAdapterRegistry(),
            credentials = FakeVoiceOwnedAccountSource(),
        )
        assertNull(OnDeviceAuto.installedPack(env, "zh-CN"))
    }
}
