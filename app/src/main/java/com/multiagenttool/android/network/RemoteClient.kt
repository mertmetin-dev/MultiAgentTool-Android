package com.multiagenttool.android.network

import com.multiagenttool.android.protocol.ApiResponse
import com.multiagenttool.android.protocol.CallRequest
import com.multiagenttool.android.protocol.DeviceInfo
import com.multiagenttool.android.protocol.PairRequest
import com.multiagenttool.android.protocol.PairResponseValue
import com.multiagenttool.android.protocol.PairedServer
import com.multiagenttool.android.protocol.PairingPayload
import com.multiagenttool.android.protocol.ProtocolJson
import com.multiagenttool.android.protocol.RemoteEvent
import com.multiagenttool.android.protocol.RemoteHistory
import com.multiagenttool.android.protocol.RemoteProviderSkills
import com.multiagenttool.android.protocol.RemoteSnapshot
import com.multiagenttool.android.protocol.VoidApiResponse
import com.multiagenttool.android.security.PinnedTlsFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.io.IOException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

sealed interface RemoteResult<out T> {
    data class Success<T>(val value: T) : RemoteResult<T>
    data object Unauthorized : RemoteResult<Nothing>
    data class Refused(val code: String?, val message: String) : RemoteResult<Nothing>
    data class NetworkError(val reason: NetworkFailure, val detail: String) : RemoteResult<Nothing>
}

enum class NetworkFailure {
    TLS_MISMATCH,
    UNREACHABLE,
    PROTOCOL_ERROR
}

interface EventStreamListener {
    fun onEvent(event: RemoteEvent)
    fun onUnauthorized()
    fun onClosed(reason: String?)
}

interface EventStreamHandle {
    fun cancel()
}

interface RemoteGateway {
    suspend fun pair(payload: PairingPayload, device: DeviceInfo): RemoteResult<PairedServer>
    suspend fun load(server: PairedServer): RemoteResult<RemoteSnapshot>
    suspend fun getSessions(server: PairedServer, cardId: Long): RemoteResult<List<RemoteHistory>>
    fun openEventStream(server: PairedServer, listener: EventStreamListener): EventStreamHandle

    suspend fun createCard(server: PairedServer, listId: Long, title: String): RemoteResult<Unit>
    suspend fun moveCard(server: PairedServer, cardId: Long, listId: Long, index: Int): RemoteResult<Unit>
    suspend fun setDone(server: PairedServer, cardId: Long, isDone: Boolean): RemoteResult<Unit>
    suspend fun setArchived(server: PairedServer, cardId: Long, isArchived: Boolean): RemoteResult<Unit>
    /** Null keeps a text as it is on the computer. */
    suspend fun editText(server: PairedServer, cardId: Long, title: String?, description: String?): RemoteResult<Unit>
    suspend fun removeCard(server: PairedServer, cardId: Long): RemoteResult<Unit>
    suspend fun startAgent(server: PairedServer, cardId: Long, agentId: String, note: String): RemoteResult<Unit>
    suspend fun handoff(server: PairedServer, cardId: Long, agentId: String, note: String): RemoteResult<Unit>
    suspend fun orchestrateCard(server: PairedServer, cardId: Long, note: String): RemoteResult<Unit>
    suspend fun reply(server: PairedServer, cardId: Long, text: String): RemoteResult<Unit>
    suspend fun stop(server: PairedServer, cardId: Long): RemoteResult<Unit>
    /** A new card with the prompt in the list, with an agent started on it. */
    suspend fun startInList(server: PairedServer, listId: Long, agentId: String, prompt: String): RemoteResult<Unit>
    suspend fun decide(server: PairedServer, decisionId: Long, isApproved: Boolean): RemoteResult<Unit>
    suspend fun allowAlways(server: PairedServer, decisionId: Long): RemoteResult<Unit>
    suspend fun refreshQuotas(server: PairedServer): RemoteResult<Unit>
    suspend fun getSkills(server: PairedServer): RemoteResult<List<RemoteProviderSkills>>
    suspend fun getStepImage(server: PairedServer, cardId: Long, imageId: String): RemoteResult<String>
}

/**
 * Client for the MultiAgentTool desktop remote server over pinned TLS 1.3.
 * Mutating commands execute as a single attempt without OkHttp retries, host failover, or queueing.
 */
class RemoteClient : RemoteGateway {

    private companion object {
        const val STREAM_SILENCE_SECONDS = 45L
    }

    private val json = ProtocolJson.json
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var preferredHost: String? = null

    override suspend fun pair(payload: PairingPayload, device: DeviceInfo): RemoteResult<PairedServer> =
        withContext(Dispatchers.IO) {
            val client = PinnedTlsFactory.createClient(
                expectedFingerprint = payload.fingerprint,
                allowedHosts = payload.hosts
            )
            val bodyText = json.encodeToString(
                PairRequest.serializer(),
                PairRequest(code = payload.code, device = device)
            )

            var lastError: RemoteResult.NetworkError? = null
            for (host in payload.hosts) {
                val request = Request.Builder()
                    .url("https://$host:${payload.port}/v1/pair")
                    .post(bodyText.toRequestBody(jsonMediaType))
                    .build()

                when (val result = executeJson(client, request, PairResponseValue.serializer())) {
                    is RemoteResult.Success -> {
                        preferredHost = host
                        val orderedHosts = listOf(host) + payload.hosts.filterNot { it == host }
                        return@withContext RemoteResult.Success(
                            PairedServer(
                                hosts = orderedHosts,
                                port = payload.port,
                                fingerprint = payload.fingerprint,
                                token = result.value.token,
                                computerName = result.value.computer
                            )
                        )
                    }
                    is RemoteResult.Refused ->
                        return@withContext RemoteResult.Refused(result.code, result.message)
                    RemoteResult.Unauthorized ->
                        return@withContext RemoteResult.Unauthorized
                    is RemoteResult.NetworkError -> {
                        val error = RemoteResult.NetworkError(result.reason, result.detail)
                        lastError = error
                        if (result.reason == NetworkFailure.TLS_MISMATCH) {
                            return@withContext error
                        }
                    }
                }
            }

            lastError ?: RemoteResult.NetworkError(NetworkFailure.UNREACHABLE, "No reachable host")
        }

    override suspend fun load(server: PairedServer): RemoteResult<RemoteSnapshot> =
        callReadOnly(
            server = server,
            requestBody = CallRequest(name = "load", values = emptyList()),
            serializer = RemoteSnapshot.serializer()
        )

    override suspend fun getSessions(server: PairedServer, cardId: Long): RemoteResult<List<RemoteHistory>> =
        callReadOnly(
            server = server,
            requestBody = CallRequest(name = "getSessions", values = listOf(JsonPrimitive(cardId))),
            serializer = ListSerializer(RemoteHistory.serializer())
        )

    override suspend fun createCard(server: PairedServer, listId: Long, title: String): RemoteResult<Unit> =
        callMutation(
            server = server,
            requestBody = CallRequest(
                name = "create",
                values = listOf(JsonPrimitive(listId), JsonPrimitive(title))
            )
        )

    override suspend fun moveCard(server: PairedServer, cardId: Long, listId: Long, index: Int): RemoteResult<Unit> =
        callMutation(
            server = server,
            requestBody = CallRequest(
                name = "move",
                values = listOf(JsonPrimitive(cardId), JsonPrimitive(listId), JsonPrimitive(index))
            )
        )

    override suspend fun setDone(server: PairedServer, cardId: Long, isDone: Boolean): RemoteResult<Unit> =
        callMutation(
            server = server,
            requestBody = CallRequest(
                name = "setDone",
                values = listOf(JsonPrimitive(cardId), JsonPrimitive(isDone))
            )
        )

    override suspend fun setArchived(server: PairedServer, cardId: Long, isArchived: Boolean): RemoteResult<Unit> =
        callMutation(
            server = server,
            requestBody = CallRequest(
                name = "setArchived",
                values = listOf(JsonPrimitive(cardId), JsonPrimitive(isArchived))
            )
        )

    override suspend fun editText(
        server: PairedServer,
        cardId: Long,
        title: String?,
        description: String?
    ): RemoteResult<Unit> =
        callMutation(
            server = server,
            requestBody = CallRequest(
                name = "editText",
                values = listOf(
                    JsonPrimitive(cardId),
                    title?.let { JsonPrimitive(it) } ?: JsonNull,
                    description?.let { JsonPrimitive(it) } ?: JsonNull
                )
            )
        )

    override suspend fun removeCard(server: PairedServer, cardId: Long): RemoteResult<Unit> =
        callMutation(
            server = server,
            requestBody = CallRequest(
                name = "remove",
                values = listOf(JsonPrimitive(cardId))
            )
        )

    override suspend fun startAgent(
        server: PairedServer,
        cardId: Long,
        agentId: String,
        note: String
    ): RemoteResult<Unit> =
        callMutation(
            server = server,
            requestBody = CallRequest(
                name = "start",
                values = listOf(JsonPrimitive(cardId), JsonPrimitive(agentId), JsonPrimitive(note))
            )
        )

    override suspend fun handoff(
        server: PairedServer,
        cardId: Long,
        agentId: String,
        note: String
    ): RemoteResult<Unit> =
        callMutation(
            server = server,
            requestBody = CallRequest(
                name = "handoff",
                values = listOf(JsonPrimitive(cardId), JsonPrimitive(agentId), JsonPrimitive(note))
            )
        )

    override suspend fun orchestrateCard(server: PairedServer, cardId: Long, note: String): RemoteResult<Unit> =
        callMutation(
            server = server,
            requestBody = CallRequest(
                name = "orchestrate",
                values = listOf(JsonPrimitive(cardId), JsonPrimitive(note))
            )
        )

    override suspend fun reply(server: PairedServer, cardId: Long, text: String): RemoteResult<Unit> =
        callMutation(
            server = server,
            requestBody = CallRequest(
                name = "reply",
                values = listOf(JsonPrimitive(cardId), JsonPrimitive(text))
            )
        )

    override suspend fun stop(server: PairedServer, cardId: Long): RemoteResult<Unit> =
        callMutation(
            server = server,
            requestBody = CallRequest(
                name = "stop",
                values = listOf(JsonPrimitive(cardId))
            )
        )

    override suspend fun startInList(
        server: PairedServer,
        listId: Long,
        agentId: String,
        prompt: String
    ): RemoteResult<Unit> =
        callMutation(
            server = server,
            requestBody = CallRequest(
                name = "startInList",
                values = listOf(JsonPrimitive(listId), JsonPrimitive(agentId), JsonPrimitive(prompt))
            )
        )

    override suspend fun decide(server: PairedServer, decisionId: Long, isApproved: Boolean): RemoteResult<Unit> =
        callMutation(
            server = server,
            requestBody = CallRequest(
                name = "decide",
                values = listOf(JsonPrimitive(decisionId), JsonPrimitive(isApproved))
            )
        )

    override suspend fun allowAlways(server: PairedServer, decisionId: Long): RemoteResult<Unit> =
        callMutation(
            server = server,
            requestBody = CallRequest(name = "allowAlways", values = listOf(JsonPrimitive(decisionId)))
        )

    override suspend fun refreshQuotas(server: PairedServer): RemoteResult<Unit> =
        callVoidReadOnly(
            server = server,
            requestBody = CallRequest(name = "refreshQuotas", values = emptyList())
        )

    override suspend fun getSkills(server: PairedServer): RemoteResult<List<RemoteProviderSkills>> =
        callReadOnly(
            server = server,
            requestBody = CallRequest(name = "getSkills", values = emptyList()),
            serializer = ListSerializer(RemoteProviderSkills.serializer())
        )

    override suspend fun getStepImage(
        server: PairedServer,
        cardId: Long,
        imageId: String
    ): RemoteResult<String> =
        callReadOnly(
            server = server,
            requestBody = CallRequest(
                name = "getStepImage",
                values = listOf(JsonPrimitive(cardId), JsonPrimitive(imageId))
            ),
            serializer = String.serializer()
        )

    override fun openEventStream(
        server: PairedServer,
        listener: EventStreamListener
    ): EventStreamHandle {
        val hosts = orderedHosts(server)
        val host = hosts.first()
        // SSE heartbeats arrive every 20s. Without a limit, a computer that went to sleep or left
        // the network would look connected forever.
        val client = PinnedTlsFactory.createClient(
            expectedFingerprint = server.fingerprint,
            allowedHosts = server.hosts,
            readTimeoutSeconds = STREAM_SILENCE_SECONDS
        )
        val request = Request.Builder()
            .url("https://$host:${server.port}/v1/events")
            .header("Authorization", "Bearer ${server.token}")
            .header("Accept", "text/event-stream")
            .get()
            .build()

        val source = EventSources.createFactory(client).newEventSource(
            request,
            object : EventSourceListener() {
                override fun onEvent(
                    eventSource: EventSource,
                    id: String?,
                    type: String?,
                    data: String
                ) {
                    val parsed = ProtocolJson.parseEvent(data) ?: return
                    if (parsed is RemoteEvent.Ready) {
                        preferredHost = host
                    }
                    listener.onEvent(parsed)
                }

                override fun onClosed(eventSource: EventSource) {
                    listener.onClosed(null)
                }

                override fun onFailure(
                    eventSource: EventSource,
                    t: Throwable?,
                    response: Response?
                ) {
                    if (response?.code == 401) {
                        listener.onUnauthorized()
                        return
                    }
                    listener.onClosed(t?.message ?: response?.code?.let { "HTTP $it" })
                }
            }
        )

        return object : EventStreamHandle {
            override fun cancel() {
                source.cancel()
                client.dispatcher.executorService.shutdown()
            }
        }
    }

    private suspend fun <T> callReadOnly(
        server: PairedServer,
        requestBody: CallRequest,
        serializer: KSerializer<T>
    ): RemoteResult<T> = withContext(Dispatchers.IO) {
        val client = PinnedTlsFactory.createClient(
            expectedFingerprint = server.fingerprint,
            allowedHosts = server.hosts
        )
        val bodyText = json.encodeToString(CallRequest.serializer(), requestBody)

        var lastError: RemoteResult.NetworkError? = null
        for (host in orderedHosts(server)) {
            val request = Request.Builder()
                .url("https://$host:${server.port}/v1/call")
                .header("Authorization", "Bearer ${server.token}")
                .post(bodyText.toRequestBody(jsonMediaType))
                .build()

            when (val result = executeJson(client, request, serializer)) {
                is RemoteResult.Success -> {
                    preferredHost = host
                    return@withContext RemoteResult.Success(result.value)
                }
                RemoteResult.Unauthorized ->
                    return@withContext RemoteResult.Unauthorized
                is RemoteResult.Refused ->
                    return@withContext RemoteResult.Refused(result.code, result.message)
                is RemoteResult.NetworkError -> {
                    // An old address may belong to another device by now, so the other hosts are
                    // tried too. Each of them has to pass the same certificate check.
                    if (lastError?.reason != NetworkFailure.TLS_MISMATCH) {
                        lastError = RemoteResult.NetworkError(result.reason, result.detail)
                    }
                }
            }
        }

        lastError ?: RemoteResult.NetworkError(NetworkFailure.UNREACHABLE, "No reachable host")
    }

    private suspend fun callVoidReadOnly(
        server: PairedServer,
        requestBody: CallRequest
    ): RemoteResult<Unit> = withContext(Dispatchers.IO) {
        val client = PinnedTlsFactory.createClient(
            expectedFingerprint = server.fingerprint,
            allowedHosts = server.hosts
        )
        val bodyText = json.encodeToString(CallRequest.serializer(), requestBody)

        var lastError: RemoteResult.NetworkError? = null
        for (host in orderedHosts(server)) {
            val request = Request.Builder()
                .url("https://$host:${server.port}/v1/call")
                .header("Authorization", "Bearer ${server.token}")
                .post(bodyText.toRequestBody(jsonMediaType))
                .build()

            when (val result = executeVoid(client, request)) {
                is RemoteResult.Success -> {
                    preferredHost = host
                    return@withContext RemoteResult.Success(Unit)
                }
                RemoteResult.Unauthorized ->
                    return@withContext RemoteResult.Unauthorized
                is RemoteResult.Refused ->
                    return@withContext RemoteResult.Refused(result.code, result.message)
                is RemoteResult.NetworkError -> {
                    if (lastError?.reason != NetworkFailure.TLS_MISMATCH) {
                        lastError = RemoteResult.NetworkError(result.reason, result.detail)
                    }
                }
            }
        }

        lastError ?: RemoteResult.NetworkError(NetworkFailure.UNREACHABLE, "No reachable host")
    }

    /**
     * Executes a mutating command as a single attempt to a single host with OkHttp retries disabled.
     * Prevents duplicate agent starts, replies, or card creations if a connection drops mid-flight.
     */
    private suspend fun callMutation(
        server: PairedServer,
        requestBody: CallRequest
    ): RemoteResult<Unit> = withContext(Dispatchers.IO) {
        val host = orderedHosts(server).firstOrNull()
            ?: return@withContext RemoteResult.NetworkError(NetworkFailure.UNREACHABLE, "No reachable host")

        val client = PinnedTlsFactory.createClient(
            expectedFingerprint = server.fingerprint,
            allowedHosts = server.hosts,
            retryOnConnectionFailure = false
        )
        val bodyText = json.encodeToString(CallRequest.serializer(), requestBody)
        val request = Request.Builder()
            .url("https://$host:${server.port}/v1/call")
            .header("Authorization", "Bearer ${server.token}")
            .post(bodyText.toRequestBody(jsonMediaType))
            .build()

        executeVoid(client, request)
    }

    private fun executeVoid(
        client: OkHttpClient,
        request: Request
    ): RemoteResult<Unit> {
        return try {
            client.newCall(request).execute().use { response ->
                if (response.code == 401) {
                    return RemoteResult.Unauthorized
                }
                parseVoidResponse(
                    httpCode = response.code,
                    isSuccessful = response.isSuccessful,
                    rawBody = response.body.string()
                )
            }
        } catch (e: SSLPeerUnverifiedException) {
            RemoteResult.NetworkError(NetworkFailure.TLS_MISMATCH, e.message ?: "TLS peer mismatch")
        } catch (e: SSLHandshakeException) {
            RemoteResult.NetworkError(NetworkFailure.TLS_MISMATCH, e.message ?: "TLS handshake failed")
        } catch (e: IOException) {
            RemoteResult.NetworkError(NetworkFailure.UNREACHABLE, e.message ?: "Network error")
        }
    }

    internal fun parseVoidResponse(
        httpCode: Int,
        isSuccessful: Boolean,
        rawBody: String
    ): RemoteResult<Unit> {
        val wrapper = try {
            json.decodeFromString(VoidApiResponse.serializer(), rawBody)
        } catch (e: Exception) {
            return RemoteResult.NetworkError(
                NetworkFailure.PROTOCOL_ERROR,
                "Invalid JSON response (HTTP $httpCode): ${e.message}"
            )
        }

        return if (isSuccessful && wrapper.ok) {
            RemoteResult.Success(Unit)
        } else {
            RemoteResult.Refused(
                code = wrapper.code,
                message = wrapper.message ?: "HTTP $httpCode"
            )
        }
    }

    private fun <T> executeJson(
        client: OkHttpClient,
        request: Request,
        serializer: KSerializer<T>
    ): RemoteResult<T> {
        return try {
            client.newCall(request).execute().use { response ->
                if (response.code == 401) {
                    return RemoteResult.Unauthorized
                }
                val rawBody = response.body.string()
                val wrapper = try {
                    json.decodeFromString(ApiResponse.serializer(serializer), rawBody)
                } catch (e: Exception) {
                    return RemoteResult.NetworkError(
                        NetworkFailure.PROTOCOL_ERROR,
                        "Invalid JSON response (HTTP ${response.code}): ${e.message}"
                    )
                }

                if (response.isSuccessful && wrapper.ok && wrapper.value != null) {
                    RemoteResult.Success(wrapper.value)
                } else {
                    RemoteResult.Refused(
                        code = wrapper.code,
                        message = wrapper.message ?: "HTTP ${response.code}"
                    )
                }
            }
        } catch (e: SSLPeerUnverifiedException) {
            RemoteResult.NetworkError(NetworkFailure.TLS_MISMATCH, e.message ?: "TLS peer mismatch")
        } catch (e: SSLHandshakeException) {
            RemoteResult.NetworkError(NetworkFailure.TLS_MISMATCH, e.message ?: "TLS handshake failed")
        } catch (e: IOException) {
            RemoteResult.NetworkError(NetworkFailure.UNREACHABLE, e.message ?: "Network error")
        }
    }

    private fun orderedHosts(server: PairedServer): List<String> {
        val current = preferredHost
        return if (current != null && current in server.hosts) {
            listOf(current) + server.hosts.filterNot { it == current }
        } else {
            server.hosts
        }
    }
}
