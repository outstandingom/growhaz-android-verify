package com.growhaz.verify.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.growhaz.verify.data.AuthSession
import com.growhaz.verify.data.SupabaseService
import com.growhaz.verify.ui.theme.GhBorder
import com.growhaz.verify.ui.theme.GhEmerald
import com.growhaz.verify.ui.theme.GhIceBg
import com.growhaz.verify.ui.theme.GhMuted
import com.growhaz.verify.ui.theme.GhNavy
import com.growhaz.verify.ui.theme.GhPink
import com.growhaz.verify.ui.theme.GhRed
import com.growhaz.verify.ui.theme.GhSoftIce
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(
    supabase: SupabaseService,
    onAuthenticated: (AuthSession) -> Unit,
    onOpenArmorOffline: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var isRegister by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GhIceBg)
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = Color.White,
            border = BorderStroke(1.dp, GhBorder),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(GhSoftIce, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = GhPink,
                        modifier = Modifier.size(34.dp),
                    )
                }

                Text(
                    text = "GROWHAZ VERIFY",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black,
                    color = GhNavy,
                    letterSpacing = 1.sp,
                )
                Text(
                    text = "Database-first document verification with on-device ML Kit OCR, self-hosted OCR & word-hash matching.",
                    fontSize = 13.sp,
                    color = GhMuted,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(4.dp))

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; errorMsg = null },
                    label = { Text("Email address") },
                    leadingIcon = { Icon(Icons.Outlined.Mail, contentDescription = null, tint = GhMuted) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorMsg = null },
                    label = { Text("Password (min 6 chars)") },
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null, tint = GhMuted) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                errorMsg?.let {
                    Text(text = it, color = GhRed, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                infoMsg?.let {
                    Text(text = it, color = GhEmerald, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }

                Button(
                    onClick = {
                        errorMsg = null
                        infoMsg = null
                        if (email.isBlank() || password.length < 6) {
                            errorMsg = "Enter a valid email and password (min 6 characters)."
                            return@Button
                        }
                        loading = true
                        scope.launch {
                            runCatching {
                                if (isRegister) {
                                    infoMsg = supabase.signUp(email, password)
                                    isRegister = false
                                } else {
                                    onAuthenticated(supabase.signIn(email, password))
                                }
                            }.onFailure { err ->
                                errorMsg = err.message ?: "Authentication failed."
                            }
                            loading = false
                        }
                    },
                    enabled = !loading,
                    colors = ButtonDefaults.buttonColors(containerColor = GhPink),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) {
                    if (loading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(
                            text = if (isRegister) "Create Account" else "Sign In",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                    }
                }

                TextButton(onClick = { isRegister = !isRegister; errorMsg = null; infoMsg = null }) {
                    Text(
                        text = if (isRegister) "Already have an account? Sign In" else "New here? Register an account",
                        color = GhNavy,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                TextButton(onClick = onOpenArmorOffline) {
                    Text(
                        text = "Open Mobile Armor (No Login Required)",
                        color = GhPink,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}
