package com.multiagenttool.android.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

@Serializable
data class DeviceInfo(
    val name: String,
    val brand: String,
    val model: String,
    val androidVersion: String,
    val appVersion: String
)

@Serializable
data class PairRequest(
    val code: String,
    val device: DeviceInfo
)

@Serializable
data class PairResponseValue(
    val token: String,
    val computer: String
)

@Serializable
data class CallRequest(
    val name: String,
    val values: List<JsonElement>
)

@Serializable
data class ApiResponse<T>(
    val ok: Boolean,
    val value: T? = null,
    val code: String? = null,
    val message: String? = null
)

@Serializable
data class VoidApiResponse(
    val ok: Boolean,
    val code: String? = null,
    val message: String? = null
)

@Serializable
data class PairedServer(
    val hosts: List<String>,
    val port: Int,
    val fingerprint: String,
    val token: String,
    val computerName: String
)

@Serializable
data class RemoteList(
    val id: Long,
    val name: String,
    val color: String? = null,
    val isHidden: Boolean = false,
    val canOrchestrate: Boolean = false
)

@Serializable
data class RemoteAgent(
    val id: String,
    val name: String,
    val provider: String,
    val color: String,
    val quotaGroup: String? = null
)

@Serializable
data class RemoteSkill(
    val name: String,
    val description: String = "",
    val scope: String,
    val source: String = ""
)

@Serializable
data class RemoteProviderSkills(
    val provider: String,
    val color: String,
    val skills: List<RemoteSkill> = emptyList()
)

@Serializable
data class RemoteDecision(
    val id: Long,
    val text: String
)

/** A permission an agent waits for. The target is exactly what an approval opens. */
@Serializable
data class RemoteRequest(
    val id: Long,
    val reason: String = "",
    val action: String,
    val target: String,
    val isPrefix: Boolean = false,
    // False when the computer only lets itself save this one for good.
    val canAllowAlways: Boolean = true
)

@Serializable
data class SessionView(
    val id: Long,
    val cardId: Long,
    val agentId: String,
    val agentName: String,
    val state: String,
    val error: String? = null,
    val startedAt: String,
    val endedAt: String? = null,
    val inputTokens: Long = 0,
    val outputTokens: Long = 0,
    val canContinue: Boolean = false
)

@Serializable
data class RemoteCard(
    val id: Long,
    val listId: Long? = null,
    val position: Int = 0,
    val title: String,
    val description: String = "",
    val orchestrates: Long? = null,
    val doneAt: String? = null,
    val archivedAt: String? = null,
    val session: SessionView? = null,
    val waitingDecisions: Int = 0,
    val decisions: List<RemoteDecision> = emptyList(),
    val requests: List<RemoteRequest> = emptyList()
)

@Serializable
data class RemoteStepImage(
    val id: String,
    val name: String
)

@Serializable
data class RemoteStep(
    val cardId: Long,
    val sessionId: Long,
    val key: String,
    val parentKey: String? = null,
    val kind: String,
    val state: String,
    val title: String = "",
    val body: String = "",
    val images: List<RemoteStepImage> = emptyList()
)

@Serializable
data class RemoteHistory(
    val session: SessionView,
    val steps: List<RemoteStep>
)

@Serializable
data class DelegationSource(
    val listId: Long,
    val cardId: Long
)

@Serializable
data class DelegatedTaskView(
    val cardId: Long,
    val listId: Long,
    val fromCardId: Long,
    val state: String
)

@Serializable
data class TaskView(
    val cardId: Long,
    val state: String,
    val agentId: String? = null,
    val waitsFor: List<Long> = emptyList(),
    val delegatedFrom: DelegationSource? = null
)

@Serializable
data class Orchestration(
    val listId: Long,
    val cardId: Long,
    val isBusy: Boolean = false,
    val tasks: List<TaskView> = emptyList(),
    val delegations: List<DelegatedTaskView> = emptyList()
)

@Serializable
data class QuotaWindow(
    val name: String,
    val utilization: Double,
    val resets: String? = null,
    val readAt: String? = null,
    val group: String? = null
)

@Serializable
data class ProviderQuota(
    val provider: String,
    val windows: List<QuotaWindow> = emptyList(),
    val isFailed: Boolean = false
)

@Serializable
data class RemoteSnapshot(
    val lists: List<RemoteList> = emptyList(),
    val agents: List<RemoteAgent> = emptyList(),
    val cards: List<RemoteCard> = emptyList(),
    val orchestrations: List<Orchestration> = emptyList()
)

sealed interface RemoteEvent {
    data object Ready : RemoteEvent
    data class Lists(val lists: List<RemoteList>) : RemoteEvent
    data class Card(val card: RemoteCard) : RemoteEvent
    data class CardDeleted(val cardId: Long) : RemoteEvent
    data class Decisions(
        val cardId: Long,
        val waitingDecisions: Int,
        val decisions: List<RemoteDecision>,
        val requests: List<RemoteRequest> = emptyList()
    ) : RemoteEvent
    data class Orchestrations(val orchestrations: List<Orchestration>) : RemoteEvent
    data class Session(val session: SessionView) : RemoteEvent
    data class Step(val step: RemoteStep) : RemoteEvent
    data class Quota(val quota: ProviderQuota) : RemoteEvent
    data class Unknown(val type: String) : RemoteEvent
}

object ProtocolJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    fun parseEvent(raw: String): RemoteEvent? {
        val root = try {
            json.parseToJsonElement(raw).jsonObject
        } catch (_: Exception) {
            return null
        }

        val type = root["type"]?.jsonPrimitive?.content ?: return null
        return try {
            decodeEvent(type, root)
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeEvent(type: String, root: JsonObject): RemoteEvent = when (type) {
        "ready" -> RemoteEvent.Ready
        "lists" -> RemoteEvent.Lists(
            lists = json.decodeFromJsonElement(root.getValue("lists"))
        )
        "card" -> RemoteEvent.Card(
            card = json.decodeFromJsonElement(root.getValue("card"))
        )
        "cardDeleted" -> RemoteEvent.CardDeleted(
            cardId = root.getValue("cardId").jsonPrimitive.longOrNull
                ?: error("Missing cardId")
        )
        "decisions" -> RemoteEvent.Decisions(
            cardId = root.getValue("cardId").jsonPrimitive.longOrNull
                ?: error("Missing cardId"),
            waitingDecisions = root["waitingDecisions"]?.jsonPrimitive?.intOrNull ?: 0,
            decisions = root["decisions"]?.let { json.decodeFromJsonElement(it) } ?: emptyList(),
            requests = root["requests"]?.let { json.decodeFromJsonElement(it) } ?: emptyList()
        )
        "orchestrations" -> RemoteEvent.Orchestrations(
            orchestrations = json.decodeFromJsonElement(root.getValue("orchestrations"))
        )
        "session" -> RemoteEvent.Session(
            session = json.decodeFromJsonElement(root.getValue("session"))
        )
        "step" -> RemoteEvent.Step(
            step = json.decodeFromJsonElement(root.getValue("step"))
        )
        "quota" -> RemoteEvent.Quota(
            quota = ProviderQuota(
                provider = root.getValue("provider").jsonPrimitive.content,
                windows = root["windows"]?.let { json.decodeFromJsonElement(it) } ?: emptyList(),
                isFailed = root["isFailed"]?.jsonPrimitive?.booleanOrNull ?: false
            )
        )
        else -> RemoteEvent.Unknown(type)
    }
}
