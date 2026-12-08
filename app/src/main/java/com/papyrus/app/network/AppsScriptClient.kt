package com.papyrus.app.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

@Serializable
data class ApiResponse(
    val ok: Boolean = false,
    val errorCode: String? = null,
    val message: String? = null,
    val data: JsonObject? = null
)

class AppsScriptClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val mediaTypeJson = "application/json; charset=utf-8".toMediaType()

    suspend fun post(baseUrl: String, payload: JsonObject): ApiResponse = withContext(Dispatchers.IO) {
        val trimmed = baseUrl.trim()
        if (trimmed.isEmpty()) {
            return@withContext ApiResponse(ok = false, errorCode = "NO_SERVER_URL", message = "Apps Script URL not configured.")
        }
        runCatching {
            val bodyStr = payload.toString()
            val request = Request.Builder()
                .url(trimmed)
                .post(bodyStr.toRequestBody(mediaTypeJson))
                .build()
            httpClient.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    ApiResponse(ok = false, errorCode = "HTTP_${resp.code}", message = "HTTP ${resp.code}: ${text.take(200)}")
                } else {
                    json.decodeFromString(ApiResponse.serializer(), text)
                }
            }
        }.getOrElse { err ->
            ApiResponse(ok = false, errorCode = "NETWORK_ERROR", message = err.message ?: "Network error")
        }
    }

    suspend fun ping(baseUrl: String): ApiResponse =
        post(baseUrl, buildJsonObject { put("action", JsonPrimitive("ping")) })

    suspend fun requestSignupOtp(baseUrl: String, email: String, username: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("request_signup_otp"))
            put("email", JsonPrimitive(email))
            put("username", JsonPrimitive(username))
        })

    suspend fun verifySignup(baseUrl: String, email: String, username: String, password: String, code: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("verify_signup"))
            put("email", JsonPrimitive(email))
            put("username", JsonPrimitive(username))
            put("password", JsonPrimitive(password))
            put("code", JsonPrimitive(code))
        })

    suspend fun requestResetOtp(baseUrl: String, email: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("request_reset_otp"))
            put("email", JsonPrimitive(email))
        })

    suspend fun verifyResetPassword(baseUrl: String, email: String, code: String, newPassword: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("verify_reset_password"))
            put("email", JsonPrimitive(email))
            put("code", JsonPrimitive(code))
            put("newPassword", JsonPrimitive(newPassword))
        })

    suspend fun login(baseUrl: String, username: String, password: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("login"))
            put("username", JsonPrimitive(username))
            put("password", JsonPrimitive(password))
        })

    suspend fun logout(baseUrl: String, token: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("logout"))
            put("token", JsonPrimitive(token))
        })

    suspend fun updateProfile(baseUrl: String, token: String, avatarBase64: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("update_profile"))
            put("token", JsonPrimitive(token))
            put("avatarBase64", JsonPrimitive(avatarBase64))
        })

    suspend fun friendsList(baseUrl: String, token: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("friends_list"))
            put("token", JsonPrimitive(token))
        })

    suspend fun friendRequest(baseUrl: String, token: String, targetUsername: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("friend_request"))
            put("token", JsonPrimitive(token))
            put("targetUsername", JsonPrimitive(targetUsername))
        })

    suspend fun friendRespond(baseUrl: String, token: String, username: String, accept: Boolean): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("friend_respond"))
            put("token", JsonPrimitive(token))
            put("username", JsonPrimitive(username))
            put("accept", JsonPrimitive(accept))
        })

    suspend fun friendRemove(baseUrl: String, token: String, username: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("friend_remove"))
            put("token", JsonPrimitive(token))
            put("username", JsonPrimitive(username))
        })

    suspend fun groupsList(baseUrl: String, token: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("groups_list"))
            put("token", JsonPrimitive(token))
        })

    suspend fun groupCreate(baseUrl: String, token: String, title: String, docHash: String, docType: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("group_create"))
            put("token", JsonPrimitive(token))
            put("title", JsonPrimitive(title))
            put("docHash", JsonPrimitive(docHash))
            put("docType", JsonPrimitive(docType))
        })

    suspend fun groupJoinCode(baseUrl: String, token: String, joinCode: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("group_join_code"))
            put("token", JsonPrimitive(token))
            put("joinCode", JsonPrimitive(joinCode))
        })

    suspend fun groupInvite(baseUrl: String, token: String, groupId: String, targetUsername: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("group_invite"))
            put("token", JsonPrimitive(token))
            put("groupId", JsonPrimitive(groupId))
            put("targetUsername", JsonPrimitive(targetUsername))
        })

    suspend fun groupRespondInvite(baseUrl: String, token: String, groupId: String, accept: Boolean): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("group_respond_invite"))
            put("token", JsonPrimitive(token))
            put("groupId", JsonPrimitive(groupId))
            put("accept", JsonPrimitive(accept))
        })

    suspend fun groupSettings(baseUrl: String, token: String, groupId: String, joiningMode: String, resetJoinCode: Boolean): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("group_settings"))
            put("token", JsonPrimitive(token))
            put("groupId", JsonPrimitive(groupId))
            put("joiningMode", JsonPrimitive(joiningMode))
            put("resetJoinCode", JsonPrimitive(resetJoinCode))
        })

    suspend fun groupRemoveMember(baseUrl: String, token: String, groupId: String, targetUsername: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("group_remove_member"))
            put("token", JsonPrimitive(token))
            put("groupId", JsonPrimitive(groupId))
            put("targetUsername", JsonPrimitive(targetUsername))
        })

    suspend fun groupTransferAdmin(baseUrl: String, token: String, groupId: String, newAdmin: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("group_transfer_admin"))
            put("token", JsonPrimitive(token))
            put("groupId", JsonPrimitive(groupId))
            put("newAdmin", JsonPrimitive(newAdmin))
        })

    suspend fun groupLeave(baseUrl: String, token: String, groupId: String, keepNotes: Boolean): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("group_leave"))
            put("token", JsonPrimitive(token))
            put("groupId", JsonPrimitive(groupId))
            put("keepNotes", JsonPrimitive(keepNotes))
        })

    suspend fun groupSync(
        baseUrl: String,
        token: String,
        groupId: String,
        lastRevision: Long,
        mutations: List<JsonObject>,
        progress: Double? = null,
        progressLabel: String? = null
    ): ApiResponse = post(baseUrl, buildJsonObject {
        put("action", JsonPrimitive("group_sync"))
        put("token", JsonPrimitive(token))
        put("groupId", JsonPrimitive(groupId))
        put("lastRevision", JsonPrimitive(lastRevision))
        put("mutations", buildJsonArray { mutations.forEach { add(it) } })
        if (progress != null) {
            put("progressUpdate", buildJsonObject {
                put("progress", JsonPrimitive(progress))
                put("progressLabel", JsonPrimitive(progressLabel.orEmpty()))
            })
        }
    })

    suspend fun chatPoll(baseUrl: String, token: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("chat_poll"))
            put("token", JsonPrimitive(token))
        })

    suspend fun chatSend(baseUrl: String, token: String, toUsername: String, messageId: String, text: String, quotePayload: JsonElement? = null): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("chat_send"))
            put("token", JsonPrimitive(token))
            put("toUsername", JsonPrimitive(toUsername))
            put("messageId", JsonPrimitive(messageId))
            put("text", JsonPrimitive(text))
            if (quotePayload != null) put("quotePayload", quotePayload)
        })

    suspend fun chatAck(baseUrl: String, token: String, messageIds: List<String>): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("chat_ack"))
            put("token", JsonPrimitive(token))
            put("messageIds", buildJsonArray { messageIds.forEach { add(JsonPrimitive(it)) } })
        })

    suspend fun voiceUpload(baseUrl: String, token: String, groupId: String, noteId: String, base64Data: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("voice_upload"))
            put("token", JsonPrimitive(token))
            put("groupId", JsonPrimitive(groupId))
            put("noteId", JsonPrimitive(noteId))
            put("base64Data", JsonPrimitive(base64Data))
        })

    suspend fun voiceDownload(baseUrl: String, token: String, groupId: String, driveFileId: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("voice_download"))
            put("token", JsonPrimitive(token))
            put("groupId", JsonPrimitive(groupId))
            put("driveFileId", JsonPrimitive(driveFileId))
        })

    suspend fun voiceDelete(baseUrl: String, token: String, groupId: String, driveFileId: String): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive("voice_delete"))
            put("token", JsonPrimitive(token))
            put("groupId", JsonPrimitive(groupId))
            put("driveFileId", JsonPrimitive(driveFileId))
        })

    suspend fun rootAction(baseUrl: String, token: String, action: String, extra: Map<String, JsonElement> = emptyMap()): ApiResponse =
        post(baseUrl, buildJsonObject {
            put("action", JsonPrimitive(action))
            put("token", JsonPrimitive(token))
            extra.forEach { (k, v) -> put(k, v) }
        })
}
