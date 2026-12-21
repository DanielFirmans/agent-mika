package com.wangzan101.mika.opencode

import com.wangzan101.mika.settings.FeatureFlagsCapsuleTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenCodeApiTest {
    @Test fun parseEventWithPayloadEnvelope() {
        val e = OpenCodeApi.parseEvent(
            """{"directory":"/workspaces/c-1","payload":{"type":"session.idle","properties":{"sessionID":"ses_1"}}}""",
        )
        assertEquals("/workspaces/c-1", e?.directory)
        assertEquals("session.idle", e?.type)
        assertEquals("ses_1", (e?.props?.get("sessionID") as? JsonPrimitive)?.content)
    }

    @Test fun parseEventWithTopLevelPayload() {
        val e = OpenCodeApi.parseEvent("""{"type":"permission.asked","properties":{"id":"p1"}}""")
        assertEquals("permission.asked", e?.type)
        assertNull(e?.directory)
        assertEquals("p1", (e?.props?.get("id") as? JsonPrimitive)?.content)
    }

    @Test fun parseEventGarbageAndMissingType() {
        assertNull(OpenCodeApi.parseEvent("not json"))
        assertNull(OpenCodeApi.parseEvent("""{"payload":{"properties":{}}}"""))
    }

    @Test fun parseEventWithoutProperties() {
        val e = OpenCodeApi.parseEvent("""{"payload":{"type":"session.error"}}""")
        assertEquals("session.error", e?.type)
        assertEquals(emptyMap<String, Any?>(), e?.props)
    }

    @Test fun textPartsCarryOneTextPart() {
        val api = OpenCodeApi(OpenCodeSettings(FeatureFlagsCapsuleTest.MemoryPrefs()))
        val arr = Json.parseToJsonElement(api.textParts("halo").toString()) as JsonArray
        assertEquals(1, arr.size)
        assertEquals("text", (arr[0].jsonObject["type"] as JsonPrimitive).content)
        assertEquals("halo", (arr[0].jsonObject["text"] as JsonPrimitive).content)
    }
}