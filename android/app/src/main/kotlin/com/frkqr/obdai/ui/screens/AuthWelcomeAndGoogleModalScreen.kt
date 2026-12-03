package com.frkqr.obdai.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.frkqr.obdai.R
import com.frkqr.obdai.ui.components.AmbientObsidianBackground
import com.frkqr.obdai.ui.components.GlassCard
import com.frkqr.obdai.ui.components.GlassGradientButton
import com.frkqr.obdai.ui.components.GoogleColorGIcon
import com.frkqr.obdai.ui.theme.CockpitPalette
import com.frkqr.obdai.ui.viewmodel.CockpitMasterUiState

@Composable
private fun glassFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = CockpitPalette.ElectricCyan,
    unfocusedBorderColor = CockpitPalette.SubtleBorder,
    focusedLabelColor = CockpitPalette.ElectricCyan,
    unfocusedLabelColor = CockpitPalette.TextSecondary,
    focusedTextColor = CockpitPalette.TextPrimary,
    unfocusedTextColor = CockpitPalette.TextPrimary,
    cursorColor = CockpitPalette.ElectricCyan,
    focusedContainerColor = Color(0x5508101E),
    unfocusedContainerColor = Color(0x4008101E)
)

@Composable
fun AuthWelcomeScreen(
    uiState: CockpitMasterUiState,
    onContinueWithGoogle: () -> Unit,
    onSignInWithEmail: (String, String) -> Unit,
    onOpenRegistrationModal: () -> Unit,
    onEnterLocalOfflineMode: () -> Unit,
    onDismissError: () -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    AmbientObsidianBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(10.dp))

            // Official brand horizontal logo
            Image(
                painter = painterResource(id = R.drawable.obdai_logo_wordmark),
                contentDescription = "obdAI",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .height(92.dp)
            )

            Text(
                text = "Copiloto Automotriz Multi-Tenant con IA",
                color = CockpitPalette.TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            uiState.errorBannerMessage?.let { err ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CockpitPalette.CriticalStopRed.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, CockpitPalette.CriticalStopRed.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .clickable { onDismissError() }
                ) {
                    Text(
                        text = err,
                        color = Color(0xFFFFD8DF),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Google-style centered frosted Glass card
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                accentGlowColor = CockpitPalette.ElectricCyan,
                contentPadding = PaddingValues(22.dp)
            ) {
                Text(
                    text = "Inicia sesión",
                    style = MaterialTheme.typography.headlineMedium,
                    color = CockpitPalette.TextPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Usa tu cuenta de Google o crea tu acceso obdAI en segundos.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CockpitPalette.TextSecondary
                )

                Spacer(modifier = Modifier.height(18.dp))

                // Authentic Google Sign-In pill button
                Button(
                    onClick = onContinueWithGoogle,
                    enabled = !uiState.isAuthBusy,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFF6F8FC),
                        contentColor = Color(0xFF1A202C)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("btn_continue_with_google")
                ) {
                    GoogleColorGIcon(size = 20.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Continuar con Google",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HorizontalDivider(
                        modifier = Modifier.weight(1f),
                        color = Color.White.copy(alpha = 0.14f)
                    )
                    Text(
                        text = "  o con tu correo  ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CockpitPalette.TextMuted
                    )
                    HorizontalDivider(
                        modifier = Modifier.weight(1f),
                        color = Color.White.copy(alpha = 0.14f)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Correo electrónico") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Email, contentDescription = null, tint = CockpitPalette.ElectricCyan)
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = glassFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_login_email")
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Contraseña") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = CockpitPalette.ElectricCyan)
                    },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Mostrar contraseña",
                                tint = CockpitPalette.TextSecondary
                            )
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = glassFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_login_password")
                )

                Spacer(modifier = Modifier.height(18.dp))

                if (uiState.isAuthBusy) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = CockpitPalette.ElectricCyan, modifier = Modifier.size(30.dp))
                    }
                } else {
                    GlassGradientButton(
                        text = "Iniciar sesión",
                        onClick = { onSignInWithEmail(email, password) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_auth_sign_in")
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "¿Nuevo en obdAI?",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CockpitPalette.TextSecondary
                    )
                    TextButton(
                        onClick = onOpenRegistrationModal,
                        modifier = Modifier.testTag("btn_open_register_modal")
                    ) {
                        Text(
                            text = "Crear cuenta",
                            color = CockpitPalette.ElectricCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            TextButton(
                onClick = onEnterLocalOfflineMode,
                modifier = Modifier.testTag("btn_enter_local_mode")
            ) {
                Text(
                    text = "Continuar sin cuenta (Solo escáner OBD local)",
                    color = CockpitPalette.TextSecondary,
                    fontSize = 13.sp
                )
            }
        }
    }
}

private data class TenantOptionItem(
    val id: String,
    val label: String,
    val icon: ImageVector
)

@Composable
fun GoogleStyleRegistrationModal(
    uiState: CockpitMasterUiState,
    onSubmitRegistration: (email: String, password: String, fullName: String, tenantType: String, tenantName: String) -> Unit,
    onDismiss: () -> Unit
) {
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var tenantType by remember { mutableStateOf("personal") }
    var orgName by remember { mutableStateOf("") }

    val tenantOptions = listOf(
        TenantOptionItem("personal", "Personal", Icons.Rounded.DirectionsCar),
        TenantOptionItem("workshop", "Taller", Icons.Rounded.Build),
        TenantOptionItem("fleet", "Flotilla", Icons.Rounded.LocalShipping)
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .testTag("modal_google_registration"),
            cornerRadius = 28.dp,
            accentGlowColor = CockpitPalette.ElectricCyan,
            contentPadding = PaddingValues(22.dp)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cerrar", tint = CockpitPalette.TextSecondary)
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.obdai_logo_emblem),
                        contentDescription = "Logo obdAI",
                        modifier = Modifier.size(64.dp),
                        contentScale = ContentScale.Fit
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    val pendingEmail = uiState.pendingEmailConfirmationAddress
                    if (pendingEmail != null) {
                        Icon(
                            imageVector = Icons.Rounded.MarkEmailRead,
                            contentDescription = null,
                            tint = CockpitPalette.SafeEmerald,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Confirma tu correo",
                            style = MaterialTheme.typography.headlineMedium,
                            color = CockpitPalette.TextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Enviamos un enlace de activación a $pendingEmail. Ábrelo desde tu bandeja y luego toca 'Iniciar sesión'.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = CockpitPalette.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        GlassGradientButton(
                            text = "Entendido, volver al acceso",
                            onClick = onDismiss,
                            startColor = CockpitPalette.SafeEmerald,
                            endColor = CockpitPalette.ElectricCyan,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            text = "Crea tu cuenta obdAI",
                            style = MaterialTheme.typography.headlineMedium,
                            color = CockpitPalette.TextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tu bóveda y espacio se aprovisionan en automático",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CockpitPalette.TextSecondary,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        uiState.errorBannerMessage?.let { err ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = CockpitPalette.CriticalStopRed.copy(alpha = 0.20f),
                                border = BorderStroke(1.dp, CockpitPalette.CriticalStopRed.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp)
                            ) {
                                Text(
                                    text = err,
                                    color = Color(0xFFFFD8DF),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = fullName,
                            onValueChange = { fullName = it },
                            label = { Text("Nombre completo") },
                            leadingIcon = {
                                Icon(Icons.Rounded.Person, contentDescription = null, tint = CockpitPalette.ElectricCyan)
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = glassFieldColors(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_reg_name")
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Correo electrónico") },
                            leadingIcon = {
                                Icon(Icons.Rounded.Email, contentDescription = null, tint = CockpitPalette.ElectricCyan)
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = glassFieldColors(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_reg_email")
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Contraseña (mín. 8 caracteres)") },
                            leadingIcon = {
                                Icon(Icons.Rounded.Lock, contentDescription = null, tint = CockpitPalette.ElectricCyan)
                            },
                            trailingIcon = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Ver contraseña",
                                        tint = CockpitPalette.TextSecondary
                                    )
                                }
                            },
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = glassFieldColors(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_reg_password")
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "Tipo de espacio",
                            style = MaterialTheme.typography.labelLarge,
                            color = CockpitPalette.TextSecondary,
                            modifier = Modifier.align(Alignment.Start)
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            tenantOptions.forEach { opt ->
                                val selected = tenantType == opt.id
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { tenantType = opt.id }
                                        .testTag("chip_reg_type_${opt.id}"),
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) {
                                        CockpitPalette.ElectricCyan.copy(alpha = 0.16f)
                                    } else {
                                        Color(0x5508101E)
                                    },
                                    border = BorderStroke(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) CockpitPalette.ElectricCyan else CockpitPalette.SubtleBorder
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Icon(
                                            imageVector = opt.icon,
                                            contentDescription = opt.label,
                                            tint = if (selected) CockpitPalette.ElectricCyan else CockpitPalette.TextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = opt.label,
                                            color = if (selected) CockpitPalette.TextPrimary else CockpitPalette.TextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }

                        if (tenantType != "personal") {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = orgName,
                                onValueChange = { orgName = it },
                                label = {
                                    Text(if (tenantType == "workshop") "Nombre del taller" else "Nombre de la flotilla")
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                colors = glassFieldColors(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = onDismiss) {
                                Text("Cancelar", color = CockpitPalette.TextSecondary)
                            }
                            GlassGradientButton(
                                text = if (uiState.isAuthBusy) "Creando..." else "Crear cuenta",
                                enabled = !uiState.isAuthBusy,
                                onClick = {
                                    onSubmitRegistration(email, password, fullName, tenantType, orgName)
                                },
                                modifier = Modifier
                                    .width(170.dp)
                                    .testTag("btn_submit_registration")
                            )
                        }
                    }
                }
            }
        }
    }
}
