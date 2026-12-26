package com.ellcrp.nicole.calls.ui

import com.ellcrp.nicole.voice.model.SttBinding
import com.ellcrp.nicole.voice.model.SttProtocol
import com.ellcrp.nicole.voice.model.SttSelection
import com.ellcrp.nicole.voice.model.SttSelectionController
import com.ellcrp.nicole.voice.model.VoiceAccount
import com.ellcrp.nicole.voice.model.VoiceCatalogSnapshot
import com.ellcrp.nicole.voice.model.VoiceModel
import com.ellcrp.nicole.voice.model.VoiceSelections
import com.ellcrp.nicole.voice.model.VoiceService
import com.ellcrp.nicole.voice.ondevice.OnDeviceCatalog
import com.ellcrp.nicole.voice.ui.VoiceSource
import com.ellcrp.nicole.voice.ui.voiceOptions
import com.ellcrp.nicole.voice.model.VoiceCapability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test

/** 通话的听写:手机自带识别和逐字生成的慢语音包不出现在通话的选择列表里;一次出整句的语音包可以用。 */
class CallListenOptionsTest {
    @After fun restore() { OnDeviceCatalog.familyOf = { null } }

    private val pack = VoiceModel(OnDeviceCatalog.SERVICE_ID, "sense", "SenseVoice Small", stt = SttBinding(SttProtocol.OnDevice, endpoint = "sense"))
    private val cloud = VoiceModel("stt-doubao", "doubao", "Doubao", stt = SttBinding(SttProtocol.DoubaoStreaming))
    private val snapshot = VoiceCatalogSnapshot(
        services = listOf(
            SttSelectionController.SYSTEM_STT_SERVICE, OnDeviceCatalog.SERVICE,
            VoiceService("stt-doubao", "Doubao", VoiceAccount.VoiceOwned("s")),
        ),
        models = listOf(SttSelectionController.SYSTEM_STT_MODEL, pack, cloud),
    )

    @Test fun callPickersNeverOfferVoicePacks() {
        assertEquals(listOf("doubao"), callListenOptions(snapshot, emptyList()).map { it.ref.modelId })
    }

    @Test fun voicePackSelectionIsNotACallListenModel() {
        assertTrue(VoiceSelections(stt = SttSelection.Model(OnDeviceCatalog.ref("sense"))).listenUnusableForCalls())
        assertFalse(VoiceSelections(stt = SttSelection.Model(cloud.let { com.ellcrp.nicole.voice.model.VoiceModelRef(it.serviceId, it.id, VoiceCapability.STT) })).listenUnusableForCalls())
    }

    @Test fun wholeSentenceVoicePackIsACallListenModel() {
        OnDeviceCatalog.familyOf = { if (it == "sense") "sense_voice" else null }
        assertEquals(setOf("doubao", "sense"), callListenOptions(snapshot, emptyList()).map { it.ref.modelId }.toSet())
        assertFalse(VoiceSelections(stt = SttSelection.Model(OnDeviceCatalog.ref("sense"))).listenUnusableForCalls())
    }

    @Test fun voicePacksAreLabelledOnDeviceOffline() {
        val option = voiceOptions(VoiceCapability.STT, snapshot, emptyList()).single { it.ref.serviceId == OnDeviceCatalog.SERVICE_ID }
        assertEquals(VoiceSource.OnDevice, option.source)
    }
}
