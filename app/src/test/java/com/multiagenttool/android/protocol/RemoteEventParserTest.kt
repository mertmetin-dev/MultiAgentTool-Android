package com.multiagenttool.android.protocol

import com.multiagenttool.android.state.BoardTexts
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteEventParserTest {

    @Test
    fun parsesReadyEvent() {
        assertEquals(RemoteEvent.Ready, ProtocolJson.parseEvent("""{"type":"ready"}"""))
    }

    @Test
    fun parsesDecisionsEventWithNotesAndCount() {
        val raw = """
            {
              "type": "decisions",
              "cardId": 42,
              "waitingDecisions": 3,
              "decisions": [
                { "id": 10, "text": "Use Kotlin + Compose" }
              ]
            }
        """.trimIndent()

        val event = ProtocolJson.parseEvent(raw) as RemoteEvent.Decisions
        assertEquals(42L, event.cardId)
        assertEquals(3, event.waitingDecisions)
        assertEquals(listOf(RemoteDecision(10L, "Use Kotlin + Compose")), event.decisions)
    }

    @Test
    fun parsesCardDeletedAndStepEvents() {
        val deleted = ProtocolJson.parseEvent("""{"type":"cardDeleted","cardId":7}""")
        assertEquals(RemoteEvent.CardDeleted(7L), deleted)

        val stepRaw = """
            {
              "type": "step",
              "step": {
                "cardId": 7,
                "sessionId": 99,
                "key": "k1",
                "parentKey": null,
                "kind": "tool",
                "state": "running",
                "title": "Read",
                "body": "README.md"
              }
            }
        """.trimIndent()
        val stepEvent = ProtocolJson.parseEvent(stepRaw) as RemoteEvent.Step
        assertEquals("k1", stepEvent.step.key)
        assertEquals("tool", stepEvent.step.kind)
    }

    @Test
    fun parsesStepEventWithReferencedImages() {
        val stepRaw = """
            {
              "type": "step",
              "step": {
                "cardId": 7,
                "sessionId": 99,
                "key": "k2",
                "parentKey": null,
                "kind": "text",
                "state": "done",
                "title": "",
                "body": "Render hazir: out/render.png",
                "images": [
                  { "id": "0123456789abcdef", "name": "render.png" }
                ]
              }
            }
        """.trimIndent()

        val stepEvent = ProtocolJson.parseEvent(stepRaw) as RemoteEvent.Step
        assertEquals(listOf(RemoteStepImage("0123456789abcdef", "render.png")), stepEvent.step.images)
    }

    @Test
    fun toleratesUnknownFutureEventTypes() {
        val event = ProtocolJson.parseEvent("""{"type":"futureEvent","foo":123}""")
        assertTrue(event is RemoteEvent.Unknown)
        assertEquals("futureEvent", (event as RemoteEvent.Unknown).type)
    }

    @Test
    fun returnsNullForMalformedJson() {
        assertNull(ProtocolJson.parseEvent("not json"))
    }

    @Test
    fun encodesEmptyValuesArrayInCallRequest() {
        val encoded = ProtocolJson.json.encodeToString(
            CallRequest.serializer(),
            CallRequest(name = "load", values = emptyList())
        )
        assertEquals("""{"name":"load","values":[]}""", encoded)
    }

    @Test
    fun encodesValuesInCallRequest() {
        val encoded = ProtocolJson.json.encodeToString(
            CallRequest.serializer(),
            CallRequest(name = "getSessions", values = listOf(JsonPrimitive(42L)))
        )
        assertEquals("""{"name":"getSessions","values":[42]}""", encoded)
    }

    @Test
    fun describesInvalidRequestWithReasonDetail() {
        assertEquals(
            "İstek sunucu tarafından kabul edilmedi (invalidRequest).",
            BoardTexts.describeRemoteRefusal("invalidRequest", "invalidRequest")
        )
        assertEquals(
            "İstek sunucu tarafından kabul edilmedi (missing values).",
            BoardTexts.describeRemoteRefusal("invalidRequest", "missing values")
        )
    }
}
