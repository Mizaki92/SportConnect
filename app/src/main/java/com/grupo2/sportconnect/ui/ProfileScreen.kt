package com.grupo2.sportconnect.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.grupo2.sportconnect.domain.model.ProfileUpdateResult
import com.grupo2.sportconnect.domain.model.SportLevel
import com.grupo2.sportconnect.domain.model.SportProfile
import com.grupo2.sportconnect.domain.model.UserProfile
import com.grupo2.sportconnect.domain.repository.RepositoryException
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(
    profile: UserProfile,
    onSave: suspend (UserProfile) -> ProfileUpdateResult,
    onBack: () -> Unit,
    onLogout: () -> Unit
) {
    var firstName by rememberSaveable(profile.email) { mutableStateOf(profile.firstName) }
    var lastName by rememberSaveable(profile.email) { mutableStateOf(profile.lastName) }
    var phone by rememberSaveable(profile.email) { mutableStateOf(profile.phone) }
    var district by rememberSaveable(profile.email) { mutableStateOf(profile.district) }
    var sports by remember(profile.email) { mutableStateOf(profile.sports) }
    var message by rememberSaveable(profile.email) { mutableStateOf<String?>(null) }
    var messageIsError by rememberSaveable(profile.email) { mutableStateOf(false) }
    var isSaving by rememberSaveable(profile.email) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val sportsOptions = listOf("Fútbol 7", "Básquet", "Tenis", "Vóley", "Natación")

    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Mi perfil", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            text = profile.role.label,
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleMedium
        )
        OutlinedTextField(
            value = profile.email,
            onValueChange = {},
            label = { Text("Correo") },
            readOnly = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = profile.document,
            onValueChange = {},
            label = { Text("Documento") },
            readOnly = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = firstName,
            onValueChange = { firstName = it; message = null },
            label = { Text("Nombres") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = lastName,
            onValueChange = { lastName = it; message = null },
            label = { Text("Apellidos") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it; message = null },
            label = { Text("Teléfono") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = district,
            onValueChange = { district = it; message = null },
            label = { Text("Distrito de preferencia") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Text("Deportes y nivel", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        sportsOptions.forEach { sport ->
            val selected = sports.firstOrNull { it.sport == sport }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = selected != null,
                            onCheckedChange = { checked ->
                                sports = if (checked) {
                                    sports + SportProfile(sport, SportLevel.BEGINNER)
                                } else {
                                    sports.filterNot { it.sport == sport }
                                }
                                message = null
                            }
                        )
                        Text(sport, style = MaterialTheme.typography.titleMedium)
                    }
                    if (selected != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SportLevel.entries.forEach { level ->
                                FilterChip(
                                    selected = selected.level == level,
                                    onClick = {
                                        sports = sports.map {
                                            if (it.sport == sport) it.copy(level = level) else it
                                        }
                                        message = null
                                    },
                                    label = { Text(level.label) }
                                )
                            }
                        }
                    }
                }
            }
        }

        message?.let {
            Text(
                it,
                color = if (messageIsError) MaterialTheme.colorScheme.error else {
                    MaterialTheme.colorScheme.primary
                }
            )
        }
        Button(
            enabled = !isSaving,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                if (!isSaving) {
                    scope.launch {
                        isSaving = true
                        try {
                            when (
                                onSave(
                                    profile.copy(
                                        firstName = firstName,
                                        lastName = lastName,
                                        phone = phone,
                                        district = district,
                                        sports = sports
                                    )
                                )
                            ) {
                                ProfileUpdateResult.UPDATED -> {
                                    messageIsError = false
                                    message = "Perfil guardado en este dispositivo."
                                }
                                ProfileUpdateResult.INVALID_DATA -> {
                                    messageIsError = true
                                    message = "Revisa los nombres, teléfono, distrito y deportes."
                                }
                                ProfileUpdateResult.ACCOUNT_NOT_FOUND -> {
                                    messageIsError = true
                                    message = "No se encontró la cuenta local."
                                }
                            }
                        } catch (exception: RepositoryException) {
                            messageIsError = true
                            message = exception.userMessage
                        } finally {
                            isSaving = false
                        }
                    }
                }
            }
        ) {
            Text(if (isSaving) "Guardando..." else "Guardar cambios")
        }
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = onBack
        ) {
            Text("Volver")
        }
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = onLogout
        ) {
            Text("Cerrar sesión")
        }
        Spacer(Modifier.height(8.dp))
    }
}
