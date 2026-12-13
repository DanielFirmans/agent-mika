package com.wangzan101.mika.chat.ui

import com.wangzan101.mika.core.model.Capabilities
import com.wangzan101.mika.core.model.ChatModel
import com.wangzan101.mika.core.model.ListedModel
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelReply
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.core.model.StopReason
import com.wangzan101.mika.core.model.ToolSpec
import com.wangzan101.mika.core.model.Usage
import com.wangzan101.mika.settings.AesGcmKeyCipher
import com.wangzan101.mika.settings.ModelChoice
import com.wangzan101.mika.settings.ProviderConfig
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.settings.RoleChoice
import com.wangzan101.mika.settings.choose
import com.wangzan101.mika.settings.connect
import com.wangzan101.mika.settings.ensureConfig
import com.wangzan101.mika.settings.setModelAlias
import com.wangzan101.mika.settings.setPickerModels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

class ModelPickerFilterAliasTest {
    @get:Rule val tmp = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun store() = ProviderStore(tmp.root, AesGcmKeyCipher { key }, userAgent = "Mika/test") { cfg, _, _, _ ->
        FakeModel(cfg.model, cfg.capabilities)
    }

    private fun cap() = Capabilities(toolCalls = true, vision = false, contextTokens = 64_000, reasoning = false)

    @Test fun pickerFilterAndAliasPersistAcrossReloadAndApplyToCatalog() {
        val s1 = store()
        val p1 = s1.connect("OpenRouter", ProviderConfig.Kind.OpenAiCompat, "https://openrouter.ai/api/v1", "k1",
            listOf(ListedModel("qwen-3-coder", toolCalls = true), ListedModel("llama-4-fast", toolCalls = true), ListedModel("mistral-small", toolCalls = true)))
        val p2 = s1.connect("Gemini", ProviderConfig.Kind.Gemini, "https://gemini.test/v1", "k2",
            listOf(ListedModel("gemini-2.5-pro", toolCalls = true)))

        val mainCfg = s1.ensureConfig(p1.id, "qwen-3-coder", cap())!!
        s1.choose(ModelRole.Main, RoleChoice.Model(mainCfg))
        assertTrue(s1.setPickerModels(p1.id, setOf("qwen-3-coder", "mistral-small")))
        assertTrue(s1.setModelAlias(p1.id, "qwen-3-coder", "Coder Daily"))
        assertTrue(s1.setModelAlias(p2.id, "gemini-2.5-pro", "Gemini Heavy"))

        // Reload store from disk to verify JSON serialization round-trip.
        val s2 = store()
        val reloadedP1 = s2.provider(p1.id)!!
        assertEquals(setOf("qwen-3-coder", "mistral-small"), reloadedP1.pickerSelectedModels)
        assertEquals("Coder Daily", reloadedP1.modelAliases["qwen-3-coder"])

        val catalog = ProviderMainModelCatalog(s2)
        val options = catalog.options()
        assertEquals(listOf("qwen-3-coder", "mistral-small", "gemini-2.5-pro"), options.map { it.modelId })
        assertEquals("Coder Daily", options[0].alias)
        assertNull(options[1].alias)
        assertEquals("Gemini Heavy", options[2].alias)
        assertEquals("Coder Daily", catalog.globalLabel())
        assertEquals("qwen-3-coder", catalog.globalRawLabel())
        assertEquals("Coder Daily", catalog.label(ModelChoice.Model(mainCfg)))
        assertEquals("qwen-3-coder", catalog.rawLabel(ModelChoice.Model(mainCfg)))

        // Empty selection hides provider models; resetting to null restores all.
        assertTrue(s2.setPickerModels(p1.id, emptySet()))
        assertEquals(listOf("gemini-2.5-pro"), catalog.options().map { it.modelId })

        assertTrue(s2.setPickerModels(p1.id, null))
        assertTrue(s2.setModelAlias(p1.id, "qwen-3-coder", ""))
        assertEquals(
            listOf("qwen-3-coder", "llama-4-fast", "mistral-small", "gemini-2.5-pro"),
            catalog.options().map { it.modelId },
        )
        assertEquals("qwen-3-coder", catalog.globalLabel())
    }

    private class FakeModel(override val name: String, override val capabilities: Capabilities) : ChatModel {
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply =
            ModelReply(emptyList(), StopReason.EndTurn, Usage(1, 1))
    }
}
