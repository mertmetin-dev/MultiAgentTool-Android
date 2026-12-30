package com.multiagenttool.android.state

import com.multiagenttool.android.protocol.ProtocolJson
import com.multiagenttool.android.protocol.RemoteCard
import com.multiagenttool.android.protocol.RemoteEvent
import com.multiagenttool.android.protocol.RemoteRequest
import org.junit.Assert.assertEquals
import org.junit.Test

class PermissionRequestsTest {

    @Test
    fun requestsOfAnEventArePendingWithTheirCard() {
        val event = ProtocolJson.parseEvent(
            """{"type":"decisions","cardId":1,"waitingDecisions":1,"decisions":[],
               "requests":[{"id":7,"reason":"Needed","action":"command","target":"make all","isPrefix":true}]}"""
        )!!
        val state = BoardUiState(isLoaded = true, cards = mapOf(1L to RemoteCard(id = 1, title = "Build")))

        val pending = BoardReducer.onEvent(state, event).pendingRequests()

        assertEquals(
            listOf(PendingRequest(1, "Build", RemoteRequest(7, "Needed", "command", "make all", true))),
            pending
        )
    }

    @Test
    fun anAnsweredRequestIsNotPendingAnyMore() {
        val card = RemoteCard(id = 1, title = "Build", requests = listOf(RemoteRequest(7, "", "read", "/a")))
        val state = BoardUiState(isLoaded = true, cards = mapOf(1L to card))

        val next = BoardReducer.onEvent(state, RemoteEvent.Decisions(1, 0, emptyList()))

        assertEquals(emptyList<PendingRequest>(), next.pendingRequests())
    }

    @Test
    fun invisibleCharactersOfATargetAreWrittenOut() {
        assertEquals("cat \\u202Etxt.sh a b", RequestTexts.visibleTarget("cat \u202Etxt.sh a b"))
    }
}
