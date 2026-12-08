package com.papyrus.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

object AppsScriptClient {
    const val DEFAULT_SERVER_URL =
        "https://script.google.com/macros/s/AKfycbyt-X9Z7QIhIV5SIGa0yP95v706DYxgoScxh-vx_biHK6i_Suuy4THupT5efTjILLD7/exec"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun post(
        action: String,
        token: String = "",
        payload: Map<String, JsonElement> = emptyMap(),
        serverUrl: String = DEFAULT_SERVER_URL
    ): ApiResponse = withContext(Dispatchers.IO) {
        val bodyObj = buildJsonObject {
            put("action", JsonPrimitive(action))
            if (token.isNotBlank()) put("token", JsonPrimitive(token))
            payload.forEach { (k, v) -> put(k, v) }
        }
        runCatching {
            val req = Request.Builder()
                .url(serverUrl)
                .post(bodyObj.toString().toRequestBody(mediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    ApiResponse(ok = false, errorCode = "HTTP_${resp.code}", message = raw.ifBlank { resp.message })
                } else {
                    json.decodeFromString(ApiResponse.serializer(), raw)
                }
            }
        }.getOrElse { err ->
            ApiResponse(ok = false, errorCode = "NETWORK_ERROR", message = err.message ?: "Network error")
        }
    }

    suspend fun login(username: String, password: String): ApiResponse =
        post("login", payload = mapOf("username" to JsonPrimitive(username), "password" to JsonPrimitive(password)))

    suspend fun requestSignupOtp(email: String, username: String): ApiResponse =
        post("request_signup_otp", payload = mapOf("email" to JsonPrimitive(email), "username" to JsonPrimitive(username)))

    suspend fun verifySignup(email: String, username: String, password: String, otp: String): ApiResponse =
        post(
            "verify_signup",
            payload = mapOf(
                "email" to JsonPrimitive(email),
                "username" to JsonPrimitive(username),
                "password" to JsonPrimitive(password),
                "otp" to JsonPrimitive(otp)
            )
        )

    suspend fun logout(token: String): ApiResponse = post("logout", token = token)

    suspend fun groupsList(token: String): ApiResponse = post("groups_list", token = token)

    suspend fun friendsList(token: String): ApiResponse = post("friends_list", token = token)

    suspend fun friendRequest(token: String, targetUsername: String): ApiResponse =
        post("friend_request", token = token, payload = mapOf("targetUsername" to JsonPrimitive(targetUsername)))

    suspend fun groupCreate(token: String, title: String, docHash: String, docType: String): ApiResponse =
        post(
            "group_create",
            token = token,
            payload = mapOf(
                "title" to JsonPrimitive(title),
                "docHash" to JsonPrimitive(docHash),
                "docType" to JsonPrimitive(docType)
            )
        )

    suspend fun groupJoinCode(token: String, joinCode: String): ApiResponse =
        post("group_join_code", token = token, payload = mapOf("joinCode" to JsonPrimitive(joinCode)))

    suspend fun groupSync(token: String, groupId: String, sinceRevision: Long): ApiResponse =
        post(
            "group_sync",
            token = token,
            payload = mapOf(
                "groupId" to JsonPrimitive(groupId),
                "sinceRevision" to JsonPrimitive(sinceRevision)
            )
        )
}
