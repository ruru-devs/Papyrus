package com.papyrus.app.network

import com.papyrus.app.data.db.ChatMessageEntity
import com.papyrus.app.data.db.PapyrusDatabase
import com.papyrus.app.data.prefs.SettingsRepository
import com.papyrus.app.model.QuoteItem
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.UUID

class ChatManager(
    private val db: PapyrusDatabase,
    private val settings: SettingsRepository,
    private val api: AppsScriptClient
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /**
     * Polls Apps Script CacheService for incoming messages and acknowledges them immediately.
     */
    suspend fun pollAndAck(): Result<Int> {
        val auth = settings.authSessionFlow.first()
        if (!auth.isSignedIn || auth.serverUrl.isBlank()) return Result.success(0)

        val res = api.chatPoll(auth.serverUrl, auth.token)
        if (!res.ok || res.data == null) {
            return Result.failure(IllegalStateException(res.message ?: "Poll failed"))
        }
        val arr = res.data["messages"]?.jsonArray ?: return Result.success(0)
        if (arr.isEmpty()) return Result.success(0)

        val ackIds = mutableListOf<String>()
        val entities = mutableListOf<ChatMessageEntity>()
        arr.forEach { elem ->
            val obj = elem.jsonObject
            val msgId = obj["messageId"]?.jsonPrimitive?.content ?: return@forEach
            val from = obj["from"]?.jsonPrimitive?.content ?: return@forEach
            val text = obj["text"]?.jsonPrimitive?.content.orEmpty()
            val quoteJson = obj["quotePayload"]?.toString()?.takeIf { it != "null" }
            val sentAt = obj["sentAt"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis()
            ackIds.add(msgId)
            entities.add(
                ChatMessageEntity(
                    messageId = msgId,
                    peerUsername = from,
                    fromUsername = from,
                    text = text,
                    quoteJson = quoteJson,
                    sentAt = sentAt,
                    delivered = true,
                    failed = false,
                    errorText = null
                )
            )
        }
        if (entities.isNotEmpty()) {
            db.chatDao().upsertAll(entities)
            api.chatAck(auth.serverUrl, auth.token, ackIds)
        }
        return Result.success(entities.size)
    }

    suspend fun sendMessage(
        peerUsername: String,
        text: String,
        quote: QuoteItem? = null,
        existingMessageId: String? = null
    ): Result<Unit> {
        val auth = settings.authSessionFlow.first()
        if (!auth.isSignedIn || auth.serverUrl.isBlank()) {
            return Result.failure(IllegalStateException("Sign in to send messages."))
        }
        val msgId = existingMessageId ?: UUID.randomUUID().toString()
        val quoteElement = quote?.let { json.encodeToJsonElement(QuoteItem.serializer(), it) }
        val localMsg = ChatMessageEntity(
            messageId = msgId,
            peerUsername = peerUsername,
            fromUsername = auth.username,
            text = text,
            quoteJson = quote?.let { json.encodeToString(it) },
            sentAt = System.currentTimeMillis(),
            delivered = false,
            failed = false,
            errorText = null
        )
        db.chatDao().upsert(localMsg)

        val res = api.chatSend(
            baseUrl = auth.serverUrl,
            token = auth.token,
            toUsername = peerUsername,
            messageId = msgId,
            text = text,
            quotePayload = quoteElement
        )
        return if (res.ok) {
            db.chatDao().markDelivered(msgId)
            Result.success(Unit)
        } else {
            val errMsg = if (res.errorCode == "RECIPIENT_OFFLINE") {
                "Unable to connect to the other device"
            } else {
                res.message ?: "Unable to connect to the other device"
            }
            db.chatDao().markFailed(msgId, errMsg)
            Result.failure(IllegalStateException(errMsg))
        }
    }
}
