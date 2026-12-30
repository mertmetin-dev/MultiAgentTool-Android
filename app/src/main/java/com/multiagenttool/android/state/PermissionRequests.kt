package com.multiagenttool.android.state

import com.multiagenttool.android.protocol.RemoteRequest

/** A permission an agent waits for, with the card it belongs to. */
data class PendingRequest(
    val cardId: Long,
    val cardTitle: String,
    val request: RemoteRequest
)

/** Oldest first. Also holds those of cards that are not in a list, such as an orchestrator. */
fun BoardUiState.pendingRequests(): List<PendingRequest> =
    cards.values
        .flatMap { card -> card.requests.map { PendingRequest(card.id, card.title, it) } }
        .sortedBy { it.request.id }

/** The same words as on the desktop. */
object RequestTexts {

    fun question(action: String): String = when (action) {
        "command" -> "Ajan bu komutu çalıştırabilsin mi?"
        "read" -> "Ajan burayı okuyabilsin mi?"
        "write" -> "Ajan burayı değiştirebilsin mi?"
        else -> "Ajan şu izni istiyor ($action):"
    }

    fun scope(action: String): String {
        val folder = if (action == "command") "" else "Klasörse içindekiler de açılır. "
        return folder + "“İzin ver” yalnızca bu oturumda geçerli. İzin verince ajan kaldığı yerden devam eder."
    }

    const val PREFIX_WARNING = "Bu ajanda komutun sonuna başka seçenekler eklenmiş halleri de açılır."

    /**
     * Invisible characters, such as those that reverse the direction of text, could make a target
     * look like another one. They are written out.
     */
    fun visibleTarget(target: String): String = buildString {
        for (char in target) {
            if (char.category == CharCategory.FORMAT || char.category == CharCategory.CONTROL) {
                append("\\u%04X".format(char.code))
            } else {
                append(char)
            }
        }
    }
}
