package com.papyrus.app.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.papyrus.app.AppContainer
import com.papyrus.app.data.prefs.AuthSession
import com.papyrus.app.model.FriendInfo
import com.papyrus.app.model.GroupInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream

@Composable
fun FriendsScreen(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val json = remember { Json { ignoreUnknownKeys = true } }

    val auth by container.settings.authSessionFlow.collectAsState(initial = AuthSession())
    val docs by container.db.documentDao().observeAll().collectAsState(initial = emptyList())

    var selectedTab by remember { mutableIntStateOf(0) } // 0=Friends, 1=Groups, 2=Chat, 3=Account
    var friends by remember { mutableStateOf<List<FriendInfo>>(emptyList()) }
    var incomingReqs by remember { mutableStateOf<List<FriendInfo>>(emptyList()) }
    var outgoingReqs by remember { mutableStateOf<List<FriendInfo>>(emptyList()) }
    var groups by remember { mutableStateOf<List<GroupInfo>>(emptyList()) }
    var groupInvites by remember { mutableStateOf<List<GroupInfo>>(emptyList()) }

    var activeChatPeer by remember { mutableStateOf<String?>(null) }

    suspend fun refreshSocial() {
        if (!auth.isSignedIn || auth.serverUrl.isBlank()) return
        val fRes = container.appsScriptClient.friendsList(auth.serverUrl, auth.token)
        if (fRes.ok && fRes.data != null) {
            friends = fRes.data["friends"]?.jsonArray?.map {
                json.decodeFromJsonElement(FriendInfo.serializer(), it)
            }.orEmpty()
            incomingReqs = fRes.data["incoming"]?.jsonArray?.map {
                json.decodeFromJsonElement(FriendInfo.serializer(), it)
            }.orEmpty()
            outgoingReqs = fRes.data["outgoing"]?.jsonArray?.map {
                json.decodeFromJsonElement(FriendInfo.serializer(), it)
            }.orEmpty()
        }
        val gRes = container.appsScriptClient.groupsList(auth.serverUrl, auth.token)
        if (gRes.ok && gRes.data != null) {
            groups = gRes.data["groups"]?.jsonArray?.map {
                json.decodeFromJsonElement(GroupInfo.serializer(), it)
            }.orEmpty()
            groupInvites = gRes.data["invites"]?.jsonArray?.map {
                json.decodeFromJsonElement(GroupInfo.serializer(), it)
            }.orEmpty()
        }
        container.syncManager.refreshGroupsFromServer()
    }

    LaunchedEffect(auth.token, auth.serverUrl) {
        if (auth.isSignedIn) refreshSocial()
    }

    // Chat polling: every 4s with a chat open, every 20s while visible
    LaunchedEffect(auth.token, activeChatPeer) {
        if (!auth.isSignedIn) return@LaunchedEffect
        while (true) {
            container.chatManager.pollAndAck()
            delay(if (activeChatPeer != null) 4_000L else 20_000L)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (!auth.isSignedIn) {
            AccountAuthPanel(
                container = container,
                auth = auth,
                onMessage = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
            )
        } else {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Friends") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Groups") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Chat") })
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Account") })
            }

            when (selectedTab) {
                0 -> {
                    var targetUsername by remember { mutableStateOf("") }
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = targetUsername,
                                    onValueChange = { targetUsername = it },
                                    label = { Text("Add friend by username") },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true
                                )
                                Button(onClick = {
                                    val u = targetUsername.trim()
                                    targetUsername = ""
                                    scope.launch {
                                        val res = container.appsScriptClient.friendRequest(auth.serverUrl, auth.token, u)
                                        snackbar.showSnackbar(if (res.ok) "Request sent to $u" else res.message ?: "Error")
                                        refreshSocial()
                                    }
                                }) { Text("Send") }
                                IconButton(onClick = { scope.launch { refreshSocial() } }) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                                }
                            }
                        }

                        if (incomingReqs.isNotEmpty()) {
                            item { Text("Incoming Requests", style = MaterialTheme.typography.titleSmall) }
                            items(incomingReqs, key = { it.username }) { req ->
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        AvatarCircle(req.avatarBase64)
                                        Spacer(Modifier.width(10.dp))
                                        Text(req.username, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                        IconButton(onClick = {
                                            scope.launch {
                                                container.appsScriptClient.friendRespond(auth.serverUrl, auth.token, req.username, true)
                                                refreshSocial()
                                            }
                                        }) { Icon(Icons.Default.Check, contentDescription = "Accept") }
                                        IconButton(onClick = {
                                            scope.launch {
                                                container.appsScriptClient.friendRespond(auth.serverUrl, auth.token, req.username, false)
                                                refreshSocial()
                                            }
                                        }) { Icon(Icons.Default.Close, contentDescription = "Reject") }
                                    }
                                }
                            }
                        }

                        if (outgoingReqs.isNotEmpty()) {
                            item { Text("Outgoing Requests", style = MaterialTheme.typography.titleSmall) }
                            items(outgoingReqs, key = { it.username }) { out ->
                                Text("Pending: ${out.username}", style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        item { Text("Friends (${friends.size})", style = MaterialTheme.typography.titleSmall) }
                        items(friends, key = { it.username }) { f ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    AvatarCircle(f.avatarBase64)
                                    Spacer(Modifier.width(10.dp))
                                    Text(f.username, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                    IconButton(onClick = {
                                        activeChatPeer = f.username
                                        selectedTab = 2
                                    }) { Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = "Chat") }
                                    IconButton(onClick = {
                                        scope.launch {
                                            container.appsScriptClient.friendRemove(auth.serverUrl, auth.token, f.username)
                                            refreshSocial()
                                        }
                                    }) { Icon(Icons.Default.Close, contentDescription = "Remove friend") }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    GroupsTabContent(
                        container = container,
                        auth = auth,
                        docs = docs.map { it.id to (it.title to (it.contentHash to it.type)) },
                        friends = friends,
                        groups = groups,
                        invites = groupInvites,
                        onRefresh = { scope.launch { refreshSocial() } },
                        onMessage = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
                    )
                }

                2 -> {
                    ChatTabContent(
                        container = container,
                        auth = auth,
                        friends = friends,
                        activePeer = activeChatPeer,
                        onSelectPeer = { activeChatPeer = it },
                        onMessage = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
                    )
                }

                3 -> {
                    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                        if (uri != null) {
                            scope.launch {
                                val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                                if (bmp != null) {
                                    val scaled = Bitmap.createScaledBitmap(bmp, 96, 96, true)
                                    val baos = ByteArrayOutputStream()
                                    scaled.compress(Bitmap.CompressFormat.JPEG, 75, baos)
                                    val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                                    val res = container.appsScriptClient.updateProfile(auth.serverUrl, auth.token, b64)
                                    if (res.ok) {
                                        container.settings.setAuthSession(auth.token, auth.username, auth.role, b64)
                                        snackbar.showSnackbar("Avatar updated")
                                    }
                                }
                            }
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AvatarCircle(auth.avatarBase64, sizeDp = 56)
                            Column {
                                Text(auth.username, style = MaterialTheme.typography.titleLarge)
                                Text("Role: ${auth.role}", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        Button(onClick = { avatarPicker.launch("image/*") }) { Text("Change Profile Picture") }
                        OutlinedButton(onClick = {
                            scope.launch {
                                container.appsScriptClient.logout(auth.serverUrl, auth.token)
                                container.settings.clearAuthSession()
                            }
                        }) { Text("Sign Out") }
                    }
                }
            }
        }
        SnackbarHost(snackbar)
    }
}

@Composable
private fun AccountAuthPanel(
    container: AppContainer,
    auth: AuthSession,
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf("login") } // login | signup | reset
    var serverUrl by remember(auth.serverUrl) { mutableStateOf(auth.serverUrl) }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }
    var otpRequested by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Papyrus Account", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Reading and private notes stay offline without an account. Sign in only for Friends, Groups, and Chat.",
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedTextField(
            value = serverUrl,
            onValueChange = { serverUrl = it },
            label = { Text("Apps Script Web App URL") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = mode == "login", onClick = { mode = "login"; otpRequested = false }, label = { Text("Sign In") })
            FilterChip(selected = mode == "signup", onClick = { mode = "signup"; otpRequested = false }, label = { Text("Create Account") })
            FilterChip(selected = mode == "reset", onClick = { mode = "reset"; otpRequested = false }, label = { Text("Forgot Password") })
        }

        if (mode == "login") {
            OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Button(onClick = {
                scope.launch {
                    container.settings.setServerUrl(serverUrl)
                    val res = container.appsScriptClient.login(serverUrl, username.trim(), password)
                    if (res.ok && res.data != null) {
                        val tok = res.data["token"]?.jsonPrimitive?.content.orEmpty()
                        val uObj = res.data["user"]?.jsonObject
                        val uName = uObj?.get("username")?.jsonPrimitive?.content ?: username.trim()
                        val role = uObj?.get("role")?.jsonPrimitive?.content ?: "user"
                        val avatar = uObj?.get("avatarBase64")?.jsonPrimitive?.content.orEmpty()
                        container.settings.setAuthSession(tok, uName, role, avatar)
                    } else {
                        onMessage(res.message ?: res.errorCode ?: "Sign in failed")
                    }
                }
            }) { Text("Sign In") }
        } else if (mode == "signup") {
            OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email (never shown to others)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Unique Username") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password (min 8 chars)") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            if (!otpRequested) {
                Button(onClick = {
                    scope.launch {
                        container.settings.setServerUrl(serverUrl)
                        val res = container.appsScriptClient.requestSignupOtp(serverUrl, email.trim(), username.trim())
                        if (res.ok) {
                            otpRequested = true
                            onMessage("6-digit OTP sent to your email (expires in 10 min).")
                        } else {
                            onMessage(res.message ?: res.errorCode ?: "OTP failed")
                        }
                    }
                }) { Text("Send 6-Digit OTP") }
            } else {
                OutlinedTextField(value = otpCode, onValueChange = { otpCode = it }, label = { Text("6-Digit OTP") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        scope.launch {
                            val res = container.appsScriptClient.verifySignup(serverUrl, email.trim(), username.trim(), password, otpCode.trim())
                            if (res.ok && res.data != null) {
                                val tok = res.data["token"]?.jsonPrimitive?.content.orEmpty()
                                val uObj = res.data["user"]?.jsonObject
                                val uName = uObj?.get("username")?.jsonPrimitive?.content ?: username.trim()
                                container.settings.setAuthSession(tok, uName, "user", "")
                            } else {
                                onMessage(res.message ?: res.errorCode ?: "Verification failed")
                            }
                        }
                    }) { Text("Verify & Create") }
                    OutlinedButton(onClick = {
                        scope.launch {
                            val res = container.appsScriptClient.requestSignupOtp(serverUrl, email.trim(), username.trim())
                            onMessage(if (res.ok) "OTP resent" else res.message ?: "Cooldown active")
                        }
                    }) { Text("Resend") }
                }
            }
        } else {
            OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Account Email") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            if (!otpRequested) {
                Button(onClick = {
                    scope.launch {
                        container.settings.setServerUrl(serverUrl)
                        val res = container.appsScriptClient.requestResetOtp(serverUrl, email.trim())
                        if (res.ok) {
                            otpRequested = true
                            onMessage("Password reset code sent.")
                        } else {
                            onMessage(res.message ?: "Reset OTP failed")
                        }
                    }
                }) { Text("Send Reset Code") }
            } else {
                OutlinedTextField(value = otpCode, onValueChange = { otpCode = it }, label = { Text("6-Digit OTP") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("New Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Button(onClick = {
                    scope.launch {
                        val res = container.appsScriptClient.verifyResetPassword(serverUrl, email.trim(), otpCode.trim(), password)
                        if (res.ok) {
                            mode = "login"
                            otpRequested = false
                            onMessage("Password reset; existing sessions signed out.")
                        } else {
                            onMessage(res.message ?: "Reset failed")
                        }
                    }
                }) { Text("Reset Password") }
            }
        }
    }
}

@Composable
private fun GroupsTabContent(
    container: AppContainer,
    auth: AuthSession,
    docs: List<Pair<String, Pair<String, Pair<String, String>>>>, // id -> (title, (hash, type))
    friends: List<FriendInfo>,
    groups: List<GroupInfo>,
    invites: List<GroupInfo>,
    onRefresh: () -> Unit,
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var joinCode by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var pendingJoinConfirm by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // (groupId or code, isInvite)
    var managingGroup by remember { mutableStateOf<GroupInfo?>(null) }
    var leavingGroup by remember { mutableStateOf<GroupInfo?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { showCreateDialog = true }) { Text("New Group") }
                OutlinedTextField(
                    value = joinCode,
                    onValueChange = { joinCode = it },
                    label = { Text("Join Code") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                Button(enabled = joinCode.isNotBlank(), onClick = {
                    pendingJoinConfirm = joinCode.trim() to false
                }) { Text("Join") }
            }
        }

        if (invites.isNotEmpty()) {
            item { Text("Group Invitations", style = MaterialTheme.typography.titleSmall) }
            items(invites, key = { it.groupId }) { inv ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(inv.title, fontWeight = FontWeight.Bold)
                        Text("Admin: ${inv.admin} · ${inv.members.size} member(s)", style = MaterialTheme.typography.bodySmall)
                        val hasMatchingCopy = docs.any { it.second.second.first == inv.docHash }
                        if (!hasMatchingCopy) {
                            Text(
                                "Note: No exact hash match found locally. You need your own copy; differing editions anchor by quoted text.",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { pendingJoinConfirm = inv.groupId to true }) { Text("Accept") }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    container.appsScriptClient.groupRespondInvite(auth.serverUrl, auth.token, inv.groupId, false)
                                    onRefresh()
                                }
                            }) { Text("Reject") }
                        }
                    }
                }
            }
        }

        item { Text("My Groups (${groups.size})", style = MaterialTheme.typography.titleSmall) }
        items(groups, key = { it.groupId }) { g ->
            val exactHashMatch = docs.any { it.second.second.first == g.docHash }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(g.title, fontWeight = FontWeight.Bold)
                    Text(
                        "Admin: ${g.admin} · Mode: ${g.joiningMode}${if (g.joinCode.isNotBlank()) " · Code: ${g.joinCode}" else ""}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (!exactHashMatch) {
                        Text("Edition warning: local hash differs or document not yet imported.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (g.admin == auth.username) {
                            OutlinedButton(onClick = { managingGroup = g }) { Text("Manage") }
                        }
                        TextButton(onClick = { leavingGroup = g }) { Text("Leave") }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Group for Document") },
            text = {
                LazyColumn(modifier = Modifier.height(240.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(docs, key = { it.first }) { (_, info) ->
                        val (title, pair) = info
                        val (hash, type) = pair
                        Card(modifier = Modifier.fillMaxWidth().clickable {
                            showCreateDialog = false
                            scope.launch {
                                val res = container.appsScriptClient.groupCreate(auth.serverUrl, auth.token, title, hash, type)
                                onMessage(if (res.ok) "Created group '$title'" else res.message ?: "Failed")
                                onRefresh()
                            }
                        }) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(title, fontWeight = FontWeight.Medium)
                                Text(type, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Close") } }
        )
    }

    // Required warning before joining: always shares reading progress
    pendingJoinConfirm?.let { (value, isInvite) ->
        AlertDialog(
            onDismissRequest = { pendingJoinConfirm = null },
            title = { Text("Join Reading Group") },
            text = {
                Text("Joining a reading group always shares your reading progress with other members. Note sharing starts off by default.")
            },
            confirmButton = {
                Button(onClick = {
                    pendingJoinConfirm = null
                    scope.launch {
                        val res = if (isInvite) {
                            container.appsScriptClient.groupRespondInvite(auth.serverUrl, auth.token, value, true)
                        } else {
                            container.appsScriptClient.groupJoinCode(auth.serverUrl, auth.token, value)
                        }
                        onMessage(if (res.ok) "Joined group" else res.message ?: "Could not join")
                        onRefresh()
                    }
                }) { Text("Accept & Share Progress") }
            },
            dismissButton = { TextButton(onClick = { pendingJoinConfirm = null }) { Text("Cancel") } }
        )
    }

    managingGroup?.let { g ->
        var inviteName by remember { mutableStateOf("") }
        var transferName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { managingGroup = null },
            title = { Text("Manage ${g.title}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Joining Mode", fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = g.joiningMode == "admin_invites",
                            onClick = {
                                scope.launch {
                                    container.appsScriptClient.groupSettings(auth.serverUrl, auth.token, g.groupId, "admin_invites", false)
                                    managingGroup = null
                                    onRefresh()
                                }
                            },
                            label = { Text("Admin invites") }
                        )
                        FilterChip(
                            selected = g.joiningMode == "share_link",
                            onClick = {
                                scope.launch {
                                    container.appsScriptClient.groupSettings(auth.serverUrl, auth.token, g.groupId, "share_link", false)
                                    managingGroup = null
                                    onRefresh()
                                }
                            },
                            label = { Text("Share link") }
                        )
                    }
                    if (g.joiningMode == "share_link") {
                        Text("Join Code: ${g.joinCode}")
                        OutlinedButton(onClick = {
                            scope.launch {
                                container.appsScriptClient.groupSettings(auth.serverUrl, auth.token, g.groupId, "share_link", true)
                                managingGroup = null
                                onRefresh()
                            }
                        }) { Text("Reset Join Link/Code") }
                    }

                    OutlinedTextField(value = inviteName, onValueChange = { inviteName = it }, label = { Text("Invite friend username") }, singleLine = true)
                    Button(enabled = inviteName.isNotBlank(), onClick = {
                        val u = inviteName.trim()
                        inviteName = ""
                        scope.launch {
                            val res = container.appsScriptClient.groupInvite(auth.serverUrl, auth.token, g.groupId, u)
                            onMessage(if (res.ok) "Invited $u" else res.message ?: "Failed")
                            onRefresh()
                        }
                    }) { Text("Invite") }

                    Text("Members", fontWeight = FontWeight.Bold)
                    g.members.forEach { m ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(m.username, modifier = Modifier.weight(1f))
                            if (m.username != g.admin) {
                                TextButton(onClick = {
                                    scope.launch {
                                        container.appsScriptClient.groupRemoveMember(auth.serverUrl, auth.token, g.groupId, m.username)
                                        managingGroup = null
                                        onRefresh()
                                    }
                                }) { Text("Remove") }
                            }
                        }
                    }

                    OutlinedTextField(value = transferName, onValueChange = { transferName = it }, label = { Text("Transfer ownership to member") }, singleLine = true)
                    OutlinedButton(enabled = transferName.isNotBlank(), onClick = {
                        val u = transferName.trim()
                        scope.launch {
                            val res = container.appsScriptClient.groupTransferAdmin(auth.serverUrl, auth.token, g.groupId, u)
                            managingGroup = null
                            onMessage(if (res.ok) "Ownership transferred" else res.message ?: "Failed")
                            onRefresh()
                        }
                    }) { Text("Transfer Admin") }
                }
            },
            confirmButton = { TextButton(onClick = { managingGroup = null }) { Text("Done") } }
        )
    }

    leavingGroup?.let { g ->
        AlertDialog(
            onDismissRequest = { leavingGroup = null },
            title = { Text("Leave ${g.title}?") },
            text = { Text("Keep your shared notes in the group or remove them when leaving?") },
            confirmButton = {
                Button(onClick = {
                    leavingGroup = null
                    scope.launch {
                        val res = container.appsScriptClient.groupLeave(auth.serverUrl, auth.token, g.groupId, keepNotes = true)
                        onMessage(if (res.ok) "Left group (notes kept)" else res.message ?: "Transfer admin first")
                        onRefresh()
                    }
                }) { Text("Leave & Keep Notes") }
            },
            dismissButton = {
                TextButton(onClick = {
                    leavingGroup = null
                    scope.launch {
                        val res = container.appsScriptClient.groupLeave(auth.serverUrl, auth.token, g.groupId, keepNotes = false)
                        onMessage(if (res.ok) "Left group & removed notes" else res.message ?: "Transfer admin first")
                        onRefresh()
                    }
                }) { Text("Leave & Remove Notes") }
            }
        )
    }
}

@Composable
private fun ChatTabContent(
    container: AppContainer,
    auth: AuthSession,
    friends: List<FriendInfo>,
    activePeer: String?,
    onSelectPeer: (String?) -> Unit,
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val peer = activePeer ?: friends.firstOrNull()?.username

    if (peer == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Add a friend to start 1:1 relayed chat.")
        }
        return
    }

    val messages by container.db.chatDao().observeConversation(peer).collectAsState(initial = emptyList())
    var draft by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            friends.forEach { f ->
                FilterChip(selected = peer == f.username, onClick = { onSelectPeer(f.username) }, label = { Text(f.username) })
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(messages, key = { it.messageId }) { msg ->
                val isMine = msg.fromUsername == auth.username
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(if (isMine) "You" else msg.fromUsername, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        Text(msg.text)
                        if (msg.failed) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(msg.errorText ?: "Unable to connect to the other device", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                TextButton(onClick = {
                                    scope.launch {
                                        val res = container.chatManager.sendMessage(peer, msg.text, existingMessageId = msg.messageId)
                                        if (res.isFailure) onMessage(res.exceptionOrNull()?.message ?: "Retry failed")
                                    }
                                }) { Text("Retry") }
                            }
                        } else if (isMine && !msg.delivered) {
                            Text("Sending...", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                label = { Text("Message $peer") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            IconButton(enabled = draft.isNotBlank(), onClick = {
                val txt = draft.trim()
                draft = ""
                scope.launch {
                    val res = container.chatManager.sendMessage(peer, txt)
                    if (res.isFailure) onMessage(res.exceptionOrNull()?.message ?: "Unable to connect to the other device")
                }
            }) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
            }
        }
    }
}

@Composable
private fun AvatarCircle(base64: String, sizeDp: Int = 36) {
    val bmp = remember(base64) {
        if (base64.isBlank()) null
        else runCatching {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Avatar",
            modifier = Modifier.size(sizeDp.dp).clip(CircleShape)
        )
    } else {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(Color(0xFFD6CFC5)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Person, contentDescription = null)
        }
    }
}
