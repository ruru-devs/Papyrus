package com.papyrus.app.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.papyrus.app.AppContainer
import com.papyrus.app.data.prefs.AuthSession
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountScreen(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val auth by container.settings.authSessionFlow.collectAsState(initial = AuthSession())
    val serverUrl = AppContainer.DEFAULT_SERVER_URL

    Column(modifier = Modifier.fillMaxSize()) {
        if (auth.isSignedIn) {
            val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                if (uri != null) {
                    scope.launch {
                        val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                        if (bmp != null) {
                            val scaled = Bitmap.createScaledBitmap(bmp, 96, 96, true)
                            val baos = ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, 75, baos)
                            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                            val res = container.appsScriptClient.updateProfile(serverUrl, auth.token, b64)
                            if (res.ok) {
                                container.settings.setAuthSession(auth.token, auth.username, auth.role, b64)
                                snackbar.showSnackbar("Profile picture updated")
                            } else {
                                snackbar.showSnackbar(res.message ?: "Update failed")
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
                Text("Account", style = MaterialTheme.typography.headlineSmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val bmp = remember(auth.avatarBase64) {
                        if (auth.avatarBase64.isBlank()) null
                        else runCatching {
                            val bytes = Base64.decode(auth.avatarBase64, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }.getOrNull()
                    }
                    if (bmp != null) {
                        Image(bitmap = bmp.asImageBitmap(), contentDescription = "Avatar", modifier = Modifier.size(56.dp).clip(CircleShape))
                    } else {
                        Box(
                            modifier = Modifier.size(56.dp).clip(CircleShape).background(Color(0xFF3A3530)),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Default.Person, contentDescription = null) }
                    }
                    Column {
                        Text(auth.username, style = MaterialTheme.typography.titleLarge)
                        Text("Role: ${auth.role}", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Button(onClick = { avatarPicker.launch("image/*") }) { Text("Change Profile Picture") }
                OutlinedButton(onClick = {
                    scope.launch {
                        container.appsScriptClient.logout(serverUrl, auth.token)
                        container.settings.clearAuthSession()
                        snackbar.showSnackbar("Signed out")
                    }
                }) { Text("Sign Out") }
            }
        } else {
            var mode by remember { mutableStateOf("login") } // login | signup | reset
            var username by remember { mutableStateOf("") }
            var email by remember { mutableStateOf("") }
            var password by remember { mutableStateOf("") }
            var otpCode by remember { mutableStateOf("") }
            var otpRequested by remember { mutableStateOf(false) }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Papyrus Account", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Reading and private annotations stay offline without an account. Sign in to use Friends, Reading Groups, and Chat.",
                    style = MaterialTheme.typography.bodySmall
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = mode == "login",
                        onClick = { mode = "login"; otpRequested = false },
                        label = { Text("Sign In", maxLines = 1, softWrap = false) }
                    )
                    FilterChip(
                        selected = mode == "signup",
                        onClick = { mode = "signup"; otpRequested = false },
                        label = { Text("Sign Up", maxLines = 1, softWrap = false) }
                    )
                    FilterChip(
                        selected = mode == "reset",
                        onClick = { mode = "reset"; otpRequested = false },
                        label = { Text("Forgot Password", maxLines = 1, softWrap = false) }
                    )
                }

                when (mode) {
                    "login" -> {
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
                                val res = container.appsScriptClient.login(serverUrl, username.trim(), password)
                                if (res.ok && res.data != null) {
                                    val tok = res.data["token"]?.jsonPrimitive?.content.orEmpty()
                                    val uObj = res.data["user"]?.jsonObject
                                    val uName = uObj?.get("username")?.jsonPrimitive?.content ?: username.trim()
                                    val role = uObj?.get("role")?.jsonPrimitive?.content ?: "user"
                                    val avatar = uObj?.get("avatarBase64")?.jsonPrimitive?.content.orEmpty()
                                    container.settings.setAuthSession(tok, uName, role, avatar)
                                } else {
                                    snackbar.showSnackbar(res.message ?: res.errorCode ?: "Sign in failed")
                                }
                            }
                        }) { Text("Sign In") }
                    }

                    "signup" -> {
                        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email (never shown to others)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Unique Username (3-24 chars)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password (min 8 characters)") },
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        if (!otpRequested) {
                            Button(onClick = {
                                scope.launch {
                                    // Validate password length BEFORE sending OTP so user does not burn an OTP
                                    if (password.length < 8 || password.length > 128) {
                                        snackbar.showSnackbar("Password must be 8–128 characters before requesting OTP.")
                                        return@launch
                                    }
                                    if (!Regex("^[a-zA-Z0-9_.-]{3,24}$").matches(username.trim())) {
                                        snackbar.showSnackbar("Username must be 3–24 chars (letters, numbers, _, ., -).")
                                        return@launch
                                    }
                                    val res = container.appsScriptClient.requestSignupOtp(serverUrl, email.trim(), username.trim())
                                    if (res.ok) {
                                        otpRequested = true
                                        snackbar.showSnackbar("6-digit OTP sent to your email (expires in 10 min).")
                                    } else {
                                        snackbar.showSnackbar(res.message ?: res.errorCode ?: "OTP failed")
                                    }
                                }
                            }) { Text("Send 6-Digit OTP") }
                        } else {
                            OutlinedTextField(value = otpCode, onValueChange = { otpCode = it }, label = { Text("6-Digit OTP") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    scope.launch {
                                        if (password.length < 8 || password.length > 128) {
                                            snackbar.showSnackbar("Password must be 8–128 characters.")
                                            return@launch
                                        }
                                        val res = container.appsScriptClient.verifySignup(serverUrl, email.trim(), username.trim(), password, otpCode.trim())
                                        if (res.ok && res.data != null) {
                                            val tok = res.data["token"]?.jsonPrimitive?.content.orEmpty()
                                            val uObj = res.data["user"]?.jsonObject
                                            val uName = uObj?.get("username")?.jsonPrimitive?.content ?: username.trim()
                                            container.settings.setAuthSession(tok, uName, "user", "")
                                        } else {
                                            snackbar.showSnackbar(res.message ?: res.errorCode ?: "Verification failed")
                                        }
                                    }
                                }) { Text("Verify & Create") }
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        val res = container.appsScriptClient.requestSignupOtp(serverUrl, email.trim(), username.trim())
                                        snackbar.showSnackbar(if (res.ok) "OTP resent" else res.message ?: "Cooldown active")
                                    }
                                }) { Text("Resend") }
                            }
                        }
                    }

                    else -> {
                        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Account Email") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("New Password (min 8 characters)") },
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        if (!otpRequested) {
                            Button(onClick = {
                                scope.launch {
                                    if (password.length < 8 || password.length > 128) {
                                        snackbar.showSnackbar("New password must be 8–128 characters before requesting OTP.")
                                        return@launch
                                    }
                                    val res = container.appsScriptClient.requestResetOtp(serverUrl, email.trim())
                                    if (res.ok) {
                                        otpRequested = true
                                        snackbar.showSnackbar("Password reset code sent.")
                                    } else {
                                        snackbar.showSnackbar(res.message ?: "Reset OTP failed")
                                    }
                                }
                            }) { Text("Send Reset Code") }
                        } else {
                            OutlinedTextField(value = otpCode, onValueChange = { otpCode = it }, label = { Text("6-Digit OTP") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            Button(onClick = {
                                scope.launch {
                                    if (password.length < 8 || password.length > 128) {
                                        snackbar.showSnackbar("New password must be 8–128 characters.")
                                        return@launch
                                    }
                                    val res = container.appsScriptClient.verifyResetPassword(serverUrl, email.trim(), otpCode.trim(), password)
                                    if (res.ok) {
                                        mode = "login"
                                        otpRequested = false
                                        snackbar.showSnackbar("Password reset; existing sessions signed out.")
                                    } else {
                                        snackbar.showSnackbar(res.message ?: "Reset failed")
                                    }
                                }
                            }) { Text("Reset Password") }
                        }
                    }
                }
                Spacer(Modifier.size(8.dp))
            }
        }
        SnackbarHost(snackbar)
    }
}
