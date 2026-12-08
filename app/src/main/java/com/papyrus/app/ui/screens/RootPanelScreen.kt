package com.papyrus.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.papyrus.app.AppContainer
import com.papyrus.app.data.prefs.AuthSession
import com.papyrus.app.model.GroupInfo
import com.papyrus.app.model.SharedGroupItem
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RootPanelScreen(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val json = remember { Json { ignoreUnknownKeys = true } }
    val auth by container.settings.authSessionFlow.collectAsState(initial = AuthSession())

    if (!auth.isRoot) {
        Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
            Text("Root Access Required", style = MaterialTheme.typography.titleLarge)
            Text("Server-verified Root role is required to view or operate Root tools.")
        }
        return
    }

    var tab by remember { mutableIntStateOf(0) }
    var groups by remember { mutableStateOf<List<GroupInfo>>(emptyList()) }
    var users by remember { mutableStateOf<List<Triple<String, String, Boolean>>>(emptyList()) }
    var pendingConfirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }

    var inspectGroupId by remember { mutableStateOf<String?>(null) }
    var inspectItems by remember { mutableStateOf<List<SharedGroupItem>>(emptyList()) }
    var inspectBackups by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) } // (fileId, name)

    var targetGroupId by remember { mutableStateOf("") }
    var targetNewAdmin by remember { mutableStateOf("") }
    var targetResetPass by remember { mutableStateOf("") }

    suspend fun refresh() {
        val gRes = container.appsScriptClient.rootAction(auth.serverUrl, auth.token, "root_list_groups")
        if (gRes.ok && gRes.data != null) {
            groups = gRes.data["groups"]?.jsonArray?.mapNotNull {
                runCatching { json.decodeFromJsonElement(GroupInfo.serializer(), it) }.getOrNull()
            }.orEmpty()
        }
        val uRes = container.appsScriptClient.rootAction(auth.serverUrl, auth.token, "root_list_users")
        if (uRes.ok && uRes.data != null) {
            users = uRes.data["users"]?.jsonArray?.map { elem ->
                val obj = elem.jsonObject
                Triple(
                    obj["username"]?.jsonPrimitive?.content.orEmpty(),
                    obj["role"]?.jsonPrimitive?.content ?: "user",
                    obj["disabled"]?.jsonPrimitive?.booleanOrNull ?: false
                )
            }.orEmpty()
        }
    }

    suspend fun loadGroupInspector(groupId: String) {
        inspectGroupId = groupId
        val res = container.appsScriptClient.rootAction(
            auth.serverUrl, auth.token, "root_get_group",
            mapOf("groupId" to JsonPrimitive(groupId))
        )
        if (res.ok && res.data != null) {
            val gObj = res.data["group"]?.jsonObject
            inspectItems = gObj?.get("items")?.jsonArray?.mapNotNull {
                runCatching { json.decodeFromJsonElement(SharedGroupItem.serializer(), it) }.getOrNull()
            }?.filter { !it.deleted }.orEmpty()
        }
        val bRes = container.appsScriptClient.rootAction(
            auth.serverUrl, auth.token, "root_list_backups",
            mapOf("groupId" to JsonPrimitive(groupId))
        )
        if (bRes.ok && bRes.data != null) {
            inspectBackups = bRes.data["backups"]?.jsonArray?.map { elem ->
                val o = elem.jsonObject
                o["fileId"]?.jsonPrimitive?.content.orEmpty() to o["name"]?.jsonPrimitive?.content.orEmpty()
            }.orEmpty()
        }
    }

    LaunchedEffect(auth.token) { refresh() }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("All Groups (${groups.size})", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Users (${users.size})", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) })
        }

        if (tab == 0) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(groups, key = { it.groupId }) { g ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(g.title, fontWeight = FontWeight.Bold)
                            Text("ID: ${g.groupId} · Admin: ${g.admin} · Rev: ${g.revision}", style = MaterialTheme.typography.bodySmall)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(onClick = {
                                    scope.launch { loadGroupInspector(g.groupId) }
                                }) { Text("Notes & Backups", maxLines = 1, softWrap = false) }
                                OutlinedButton(onClick = { targetGroupId = g.groupId }) { Text("Edit", maxLines = 1, softWrap = false) }
                                OutlinedButton(onClick = {
                                    pendingConfirm = "Delete group ${g.title}? (Backed up automatically before deletion)" to {
                                        scope.launch {
                                            val res = container.appsScriptClient.rootAction(
                                                auth.serverUrl, auth.token, "root_delete_group",
                                                mapOf("groupId" to JsonPrimitive(g.groupId))
                                            )
                                            snackbar.showSnackbar(if (res.ok) "Deleted & backed up" else res.message ?: "Error")
                                            refresh()
                                        }
                                    }
                                }) { Text("Delete", maxLines = 1, softWrap = false) }
                            }
                        }
                    }
                }
                if (targetGroupId.isNotBlank()) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Modify Group: $targetGroupId", fontWeight = FontWeight.Bold)
                                OutlinedTextField(value = targetNewAdmin, onValueChange = { targetNewAdmin = it }, label = { Text("New Admin Username") }, singleLine = true)
                                Button(onClick = {
                                    pendingConfirm = "Set admin of $targetGroupId to $targetNewAdmin?" to {
                                        scope.launch {
                                            container.appsScriptClient.rootAction(
                                                auth.serverUrl, auth.token, "root_update_group",
                                                mapOf("groupId" to JsonPrimitive(targetGroupId), "newAdmin" to JsonPrimitive(targetNewAdmin.trim()))
                                            )
                                            refresh()
                                        }
                                    }
                                }) { Text("Apply Admin Change") }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    OutlinedTextField(
                        value = targetResetPass,
                        onValueChange = { targetResetPass = it },
                        label = { Text("New password (when resetting a user)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
                items(users, key = { it.first }) { (uname, role, disabled) ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("$uname ($role)${if (disabled) " [DISABLED]" else ""}", fontWeight = FontWeight.Bold)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(onClick = {
                                    val op = if (disabled) "enable" else "disable"
                                    pendingConfirm = "$op user $uname?" to {
                                        scope.launch {
                                            container.appsScriptClient.rootAction(
                                                auth.serverUrl, auth.token, "root_user_action",
                                                mapOf("targetUsername" to JsonPrimitive(uname), "op" to JsonPrimitive(op))
                                            )
                                            refresh()
                                        }
                                    }
                                }) { Text(if (disabled) "Enable" else "Disable", maxLines = 1, softWrap = false) }
                                OutlinedButton(enabled = targetResetPass.length >= 8, onClick = {
                                    pendingConfirm = "Reset password for $uname?" to {
                                        scope.launch {
                                            container.appsScriptClient.rootAction(
                                                auth.serverUrl, auth.token, "root_user_action",
                                                mapOf(
                                                    "targetUsername" to JsonPrimitive(uname),
                                                    "op" to JsonPrimitive("reset_password"),
                                                    "newPassword" to JsonPrimitive(targetResetPass)
                                                )
                                            )
                                            snackbar.showSnackbar("Password reset for $uname")
                                        }
                                    }
                                }) { Text("Reset Pass", maxLines = 1, softWrap = false) }
                                OutlinedButton(onClick = {
                                    pendingConfirm = "Permanently delete user $uname, their friendships, and group memberships?" to {
                                        scope.launch {
                                            container.appsScriptClient.rootAction(
                                                auth.serverUrl, auth.token, "root_user_action",
                                                mapOf("targetUsername" to JsonPrimitive(uname), "op" to JsonPrimitive("delete"))
                                            )
                                            refresh()
                                        }
                                    }
                                }) { Text("Delete", maxLines = 1, softWrap = false) }
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar)
    }

    pendingConfirm?.let { (msg, action) ->
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            title = { Text("Confirm Root Action") },
            text = { Text(msg) },
            confirmButton = {
                Button(onClick = {
                    pendingConfirm = null
                    action()
                }) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { pendingConfirm = null }) { Text("Cancel") } }
        )
    }

    inspectGroupId?.let { gid ->
        AlertDialog(
            onDismissRequest = { inspectGroupId = null },
            title = { Text("Group Inspector: $gid") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Text("Shared Items (${inspectItems.size})", fontWeight = FontWeight.Bold) }
                    items(inspectItems, key = { it.id }) { item ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text("${item.author} (${item.kind})", style = MaterialTheme.typography.labelSmall)
                                Text(item.text.ifBlank { item.anchor?.quotedText.orEmpty() }.take(120), style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = {
                                    pendingConfirm = "Remove item ${item.id} from $gid? (Backed up first)" to {
                                        scope.launch {
                                            container.appsScriptClient.rootAction(
                                                auth.serverUrl, auth.token, "root_remove_item",
                                                mapOf("groupId" to JsonPrimitive(gid), "itemId" to JsonPrimitive(item.id))
                                            )
                                            loadGroupInspector(gid)
                                            snackbar.showSnackbar("Removed item")
                                        }
                                    }
                                }) { Text("Remove Item") }
                            }
                        }
                    }

                    item { Text("Backups (${inspectBackups.size})", fontWeight = FontWeight.Bold) }
                    items(inspectBackups, key = { it.first }) { (fileId, name) ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = {
                                    pendingConfirm = "Restore backup $name for $gid?" to {
                                        scope.launch {
                                            container.appsScriptClient.rootAction(
                                                auth.serverUrl, auth.token, "root_restore_backup",
                                                mapOf("groupId" to JsonPrimitive(gid), "backupFileId" to JsonPrimitive(fileId))
                                            )
                                            loadGroupInspector(gid)
                                            refresh()
                                            snackbar.showSnackbar("Backup restored")
                                        }
                                    }
                                }) { Text("Restore") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { inspectGroupId = null }) { Text("Close") } }
        )
    }
}
