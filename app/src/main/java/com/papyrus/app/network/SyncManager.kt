package com.papyrus.app.network

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.papyrus.app.PapyrusApplication
import com.papyrus.app.data.db.GroupEntity
import com.papyrus.app.data.db.PapyrusDatabase
import com.papyrus.app.data.db.PendingSyncMutationEntity
import com.papyrus.app.data.db.SharedItemEntity
import com.papyrus.app.data.prefs.SettingsRepository
import com.papyrus.app.model.DocumentAnchor
import com.papyrus.app.model.GroupInfo
import com.papyrus.app.model.GroupMemberInfo
import com.papyrus.app.model.SharedGroupItem
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

class SyncManager(
    private val context: Context,
    private val db: PapyrusDatabase,
    private val settings: SettingsRepository,
    private val api: AppsScriptClient
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun refreshGroupsFromServer(): Result<List<GroupInfo>> {
        val auth = settings.authSessionFlow.first()
        if (!auth.isSignedIn || auth.serverUrl.isBlank()) {
            return Result.failure(IllegalStateException("Sign in to sync groups."))
        }
        val res = api.groupsList(auth.serverUrl, auth.token)
        if (!res.ok || res.data == null) {
            return Result.failure(IllegalStateException(res.message ?: res.errorCode ?: "Sync failed"))
        }
        val groupsArr = res.data["groups"]?.jsonArray ?: return Result.success(emptyList())
        val parsed = groupsArr.map { json.decodeFromJsonElement(GroupInfo.serializer(), it) }
        val allDocs = db.documentDao().getAll()
        parsed.forEach { g ->
            val existing = db.groupDao().getById(g.groupId)
            val matchingDoc = allDocs.firstOrNull { it.contentHash == g.docHash }
            db.groupDao().upsert(
                GroupEntity(
                    groupId = g.groupId,
                    docId = matchingDoc?.id ?: existing?.docId,
                    title = g.title,
                    docHash = g.docHash,
                    docType = g.docType,
                    admin = g.admin,
                    joiningMode = g.joiningMode,
                    joinCode = g.joinCode,
                    revision = g.revision,
                    lastSyncedRevision = existing?.lastSyncedRevision ?: 0L,
                    membersJson = json.encodeToString(g.members),
                    updatedAt = g.updatedAt
                )
            )
        }
        return Result.success(parsed)
    }

    suspend fun queueUpsertItem(
        groupId: String,
        item: SharedGroupItem,
        voiceLocalPath: String? = null
    ) {
        val mutId = UUID.randomUUID().toString()
        val payload = buildJsonObject {
            put("mutationId", JsonPrimitive(mutId))
            put("itemId", JsonPrimitive(item.id))
            put("op", JsonPrimitive("upsert"))
            put("item", json.encodeToJsonElement(SharedGroupItem.serializer(), item))
        }
        db.pendingSyncDao().enqueue(
            PendingSyncMutationEntity(
                mutationId = mutId,
                groupId = groupId,
                itemId = item.id,
                op = "upsert",
                payloadJson = payload.toString(),
                voiceLocalPath = voiceLocalPath,
                createdAt = System.currentTimeMillis()
            )
        )
        // Also optimistically save locally
        db.sharedItemDao().upsertAll(
            listOf(
                SharedItemEntity(
                    id = item.id,
                    groupId = groupId,
                    kind = item.kind,
                    parentItemId = item.parentItemId,
                    author = item.author,
                    createdAt = item.createdAt,
                    updatedAt = item.updatedAt,
                    revision = item.revision,
                    deleted = false,
                    text = item.text,
                    color = item.color,
                    anchorJson = item.anchor?.let { json.encodeToString(it) },
                    voiceDriveFileId = item.voiceDriveFileId,
                    voiceDurationMs = item.voiceDurationMs,
                    voiceSizeBytes = item.voiceSizeBytes,
                    localVoicePath = voiceLocalPath
                )
            )
        )
        scheduleRetryWork()
    }

    suspend fun queueDeleteItem(groupId: String, itemId: String, voiceDriveFileId: String? = null) {
        val mutId = UUID.randomUUID().toString()
        val payload = buildJsonObject {
            put("mutationId", JsonPrimitive(mutId))
            put("itemId", JsonPrimitive(itemId))
            put("op", JsonPrimitive("delete"))
        }
        db.pendingSyncDao().enqueue(
            PendingSyncMutationEntity(
                mutationId = mutId,
                groupId = groupId,
                itemId = itemId,
                op = "delete",
                payloadJson = payload.toString(),
                voiceLocalPath = null,
                createdAt = System.currentTimeMillis()
            )
        )
        val existing = db.sharedItemDao().getActiveForGroup(groupId).firstOrNull { it.id == itemId }
        if (existing != null) {
            db.sharedItemDao().upsertAll(listOf(existing.copy(deleted = true, updatedAt = System.currentTimeMillis())))
            existing.localVoicePath?.let { runCatching { File(it).delete() } }
        }
        if (!voiceDriveFileId.isNullOrBlank()) {
            val auth = settings.authSessionFlow.first()
            if (auth.isSignedIn) {
                api.voiceDelete(auth.serverUrl, auth.token, groupId, voiceDriveFileId)
            }
        }
        scheduleRetryWork()
    }

    suspend fun syncGroup(
        groupId: String,
        progress: Double? = null,
        progressLabel: String? = null
    ): Result<GroupInfo> {
        val auth = settings.authSessionFlow.first()
        if (!auth.isSignedIn || auth.serverUrl.isBlank()) {
            return Result.failure(IllegalStateException("Not signed in."))
        }
        val groupRow = db.groupDao().getById(groupId)
        val lastRev = groupRow?.lastSyncedRevision ?: 0L

        val pendingAll = db.pendingSyncDao().getAll().filter { it.groupId == groupId }
        val mutations = mutableListOf<JsonObject>()
        val processedIds = mutableListOf<String>()

        for (mut in pendingAll) {
            var obj = json.parseToJsonElement(mut.payloadJson).jsonObject
            // Upload queued voice recording before posting its metadata
            if (mut.op == "upsert" && !mut.voiceLocalPath.isNullOrBlank()) {
                val file = File(mut.voiceLocalPath)
                if (file.exists()) {
                    val b64 = android.util.Base64.encodeToString(file.readBytes(), android.util.Base64.NO_WRAP)
                    val upRes = api.voiceUpload(auth.serverUrl, auth.token, groupId, mut.itemId, b64)
                    if (upRes.ok && upRes.data != null) {
                        val driveId = upRes.data["driveFileId"]?.jsonPrimitive?.content.orEmpty()
                        val itemObj = obj["item"]?.jsonObject?.toMutableMap()
                        if (itemObj != null && driveId.isNotBlank()) {
                            itemObj["voiceDriveFileId"] = JsonPrimitive(driveId)
                            obj = buildJsonObject {
                                obj.forEach { (k, v) ->
                                    if (k == "item") put("item", JsonObject(itemObj)) else put(k, v)
                                }
                            }
                        }
                    } else {
                        // Retry later via WorkManager
                        scheduleRetryWork()
                        continue
                    }
                }
            }
            mutations.add(obj)
            processedIds.add(mut.mutationId)
        }

        val res = api.groupSync(
            baseUrl = auth.serverUrl,
            token = auth.token,
            groupId = groupId,
            lastRevision = lastRev,
            mutations = mutations,
            progress = progress,
            progressLabel = progressLabel
        )
        if (!res.ok || res.data == null) {
            if (res.errorCode == "NOT_A_MEMBER") {
                db.groupDao().deleteById(groupId)
                db.sharedItemDao().deleteForGroup(groupId)
            }
            return Result.failure(IllegalStateException(res.message ?: res.errorCode ?: "Group sync error"))
        }

        processedIds.forEach { db.pendingSyncDao().deleteById(it) }

        val groupJson = res.data["group"]?.jsonObject
            ?: return Result.failure(IllegalStateException("Missing group payload"))
        val updatedGroup = json.decodeFromJsonElement(GroupInfo.serializer(), groupJson)
        val matchingDoc = db.documentDao().getAll().firstOrNull { it.contentHash == updatedGroup.docHash }

        db.groupDao().upsert(
            GroupEntity(
                groupId = updatedGroup.groupId,
                docId = matchingDoc?.id ?: groupRow?.docId,
                title = updatedGroup.title,
                docHash = updatedGroup.docHash,
                docType = updatedGroup.docType,
                admin = updatedGroup.admin,
                joiningMode = updatedGroup.joiningMode,
                joinCode = updatedGroup.joinCode,
                revision = updatedGroup.revision,
                lastSyncedRevision = updatedGroup.revision,
                membersJson = json.encodeToString(updatedGroup.members),
                updatedAt = updatedGroup.updatedAt
            )
        )

        val deltaArr = res.data["items"]?.jsonArray.orEmpty()
        if (deltaArr.isNotEmpty()) {
            val existingLocal = db.sharedItemDao().getActiveForGroup(groupId).associateBy { it.id }
            val entities = deltaArr.map { elem ->
                val item = json.decodeFromJsonElement(SharedGroupItem.serializer(), elem)
                val old = existingLocal[item.id]
                if (item.deleted && old?.localVoicePath != null) {
                    runCatching { File(old.localVoicePath).delete() }
                }
                SharedItemEntity(
                    id = item.id,
                    groupId = groupId,
                    kind = item.kind,
                    parentItemId = item.parentItemId,
                    author = item.author,
                    createdAt = item.createdAt,
                    updatedAt = item.updatedAt,
                    revision = item.revision,
                    deleted = item.deleted,
                    text = item.text,
                    color = item.color,
                    anchorJson = item.anchor?.let { json.encodeToString(it) },
                    voiceDriveFileId = item.voiceDriveFileId,
                    voiceDurationMs = item.voiceDurationMs,
                    voiceSizeBytes = item.voiceSizeBytes,
                    localVoicePath = if (item.deleted) null else old?.localVoicePath
                )
            }
            db.sharedItemDao().upsertAll(entities)
        }

        return Result.success(updatedGroup)
    }

    suspend fun downloadSharedVoice(groupId: String, item: SharedItemEntity): Result<File> {
        val existingPath = item.localVoicePath
        if (!existingPath.isNullOrBlank()) {
            val f = File(existingPath)
            if (f.exists()) return Result.success(f)
        }
        val driveId = item.voiceDriveFileId
            ?: return Result.failure(IllegalStateException("Missing voice recording ID"))
        val auth = settings.authSessionFlow.first()
        if (!auth.isSignedIn) return Result.failure(IllegalStateException("Sign in required"))

        val res = api.voiceDownload(auth.serverUrl, auth.token, groupId, driveId)
        if (!res.ok || res.data == null) {
            return Result.failure(IllegalStateException(res.message ?: "Download failed"))
        }
        val b64 = res.data["base64Data"]?.jsonPrimitive?.content
            ?: return Result.failure(IllegalStateException("Empty voice payload"))
        val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
        val outDir = File(context.filesDir, "papyrus_shared_voice/$groupId").apply { mkdirs() }
        val outFile = File(outDir, "${item.id}.m4a")
        outFile.writeBytes(bytes)
        db.sharedItemDao().setLocalVoicePath(item.id, outFile.absolutePath)
        return Result.success(outFile)
    }

    fun scheduleRetryWork() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "papyrus_sync_retry",
            ExistingWorkPolicy.KEEP,
            req
        )
    }
}

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? PapyrusApplication ?: return Result.failure()
        val container = app.container
        val groupIds = container.db.pendingSyncDao().getAll().map { it.groupId }.distinct()
        var anyFailed = false
        groupIds.forEach { gid ->
            val res = container.syncManager.syncGroup(gid)
            if (res.isFailure) anyFailed = true
        }
        return if (anyFailed) Result.retry() else Result.success()
    }
}
