package com.wangzan101.mika.opencode

import com.wangzan101.mika.settings.FeatureFlagsCapsuleTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.ServerSocket
import kotlin.concurrent.thread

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

    @Test fun eventsStreamEmitsWithoutFlowInvariantViolation() = runBlocking {
        ServerSocket(0).use { server ->
            val worker = thread(isDaemon = true) {
                runCatching {
                    server.accept().use { sock ->
                        val reader = sock.getInputStream().bufferedReader()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val payload = """data: {"payload":{"type":"session.idle","properties":{"sessionID":"ses_test"}}}""" + "\n\n"
                        val body = payload.toByteArray(Charsets.UTF_8)
                        val resp = (
                            "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: text/event-stream\r\n" +
                                "Cache-Control: no-cache\r\n" +
                                "Connection: close\r\n" +
                                "Content-Length: ${body.size}\r\n\r\n"
                            ).toByteArray(Charsets.UTF_8)
                        sock.getOutputStream().apply { write(resp); write(body); flush() }
                    }
                }
            }
            val prefs = FeatureFlagsCapsuleTest.MemoryPrefs()
            val settings = OpenCodeSettings(prefs).apply { port = server.localPort }
            val api = OpenCodeApi(settings)
            val event = withTimeout(5_000L) { api.events().first() }
            assertEquals("session.idle", event.type)
            assertEquals("ses_test", (event.props["sessionID"] as? JsonPrimitive)?.content)
            worker.join(2_000L)
        }
    }
}