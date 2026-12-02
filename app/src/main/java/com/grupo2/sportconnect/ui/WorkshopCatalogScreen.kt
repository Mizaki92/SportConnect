package com.grupo2.sportconnect.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.grupo2.sportconnect.domain.model.ReservationStatus
import com.grupo2.sportconnect.domain.model.UserProfile
import com.grupo2.sportconnect.domain.model.UserRole
import com.grupo2.sportconnect.domain.model.WorkshopSession
import com.grupo2.sportconnect.domain.model.WorkshopSessionDraft
import com.grupo2.sportconnect.domain.model.WorkshopSessionStatus
import com.grupo2.sportconnect.domain.model.activityStartEpochMillis
import com.grupo2.sportconnect.domain.repository.RepositoryException
import com.grupo2.sportconnect.domain.usecase.CloseWorkshopSessionUseCase
import com.grupo2.sportconnect.domain.usecase.CreateWorkshopSessionUseCase
import com.grupo2.sportconnect.domain.usecase.EnrollWorkshopSessionUseCase
import com.grupo2.sportconnect.domain.usecase.GetCourtsUseCase
import com.grupo2.sportconnect.domain.usecase.GetMyReservationsUseCase
import com.grupo2.sportconnect.domain.usecase.GetWorkshopSessionsUseCase
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

@Composable
internal fun WorkshopCatalogScreen(
    profile: UserProfile?,
    getCourts: GetCourtsUseCase,
    getWorkshopSessions: GetWorkshopSessionsUseCase,
    getMyReservations: GetMyReservationsUseCase,
    createWorkshopSession: CreateWorkshopSessionUseCase,
    enrollWorkshopSession: EnrollWorkshopSessionUseCase,
    closeWorkshopSession: CloseWorkshopSessionUseCase,
    onLoginClick: () -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var courts by remember { mutableStateOf(emptyList<com.grupo2.sportconnect.domain.model.Court>()) }
    var sessions by remember { mutableStateOf(emptyList<WorkshopSession>()) }
    var myReservations by remember { mutableStateOf(emptyList<com.grupo2.sportconnect.domain.model.Reservation>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    val refresh: suspend () -> Unit = {
        try {
            courts = getCourts()
            sessions = getWorkshopSessions().filter {
                it.status != WorkshopSessionStatus.CANCELLED &&
                    it.activityStartEpochMillis() > System.currentTimeMillis()
            }
            myReservations = profile?.let { getMyReservations(it.email) }.orEmpty()
            error = null
        } catch (exception: RepositoryException) {
            error = exception.userMessage
        }
    }

    LaunchedEffect(profile?.email, getWorkshopSessions) { refresh() }
    BackHandler(onBack = onBack)

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onBack) { Text("← Volver") }
            if (profile?.role == UserRole.VENUE_ADMIN) {
                Button(onClick = { showCreateDialog = true }) {
                    Text("Crear sesión")
                }
            }
        }
        Text(
            "Talleres y sesiones",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.headlineSmall
        )
        if (error != null) {
            WorkshopMessage(error!!)
        }
        if (sessions.isEmpty() && error == null) {
            Text(
                "No hay sesiones disponibles.",
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(sessions, key = { it.id }) { session ->
                val existingEnrollment = myReservations.any {
                    it.workshopSessionId == session.id &&
                        it.status in ACTIVE_STATUSES
                }
                WorkshopSessionCard(
                    session = session,
                    isAdmin = profile?.role == UserRole.VENUE_ADMIN,
                    isEnrolled = existingEnrollment,
                    onEnroll = {
                        if (profile == null) {
                            onLoginClick()
                        } else {
                            scope.launch {
                                try {
                                    val enrolled = enrollWorkshopSession(session.id, profile.email)
                                    message = if (enrolled) {
                                        if (session.workshop.pricePEN == 0) {
                                            "Inscripción confirmada. El pase está en Mis actividades."
                                        } else {
                                            "Solicitud registrada. Adjunta el comprobante desde Mis actividades."
                                        }
                                    } else {
                                        "No se pudo inscribir: revisa los cupos y el estado de la sesión."
                                    }
                                    refresh()
                                } catch (exception: RepositoryException) {
                                    error = exception.userMessage
                                }
                            }
                        }
                    },
                    onClose = {
                        scope.launch {
                            try {
                                val closed = closeWorkshopSession(session.id, profile!!.email)
                                message = if (closed) {
                                    "Inscripciones cerradas. La sesión mantiene ocupado el espacio."
                                } else {
                                    "No se pudo cerrar la sesión."
                                }
                                refresh()
                            } catch (exception: RepositoryException) {
                                error = exception.userMessage
                            }
                        }
                    }
                )
            }
        }
    }

    message?.let {
        AlertDialog(
            onDismissRequest = { message = null },
            title = { Text("Talleres") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("Aceptar") } }
        )
    }

    if (showCreateDialog && profile?.role == UserRole.VENUE_ADMIN) {
        CreateWorkshopSessionDialog(
            courtNames = courts.map { it.name },
            onDismiss = { showCreateDialog = false },
            onCreate = { draft ->
                scope.launch {
                    try {
                        val created = createWorkshopSession(draft, profile.email)
                        message = if (created) {
                            "Sesión creada."
                        } else {
                            "No se pudo crear: revisa fecha, horario, capacidad y conflictos de espacio."
                        }
                        if (created) showCreateDialog = false
                        refresh()
                    } catch (exception: RepositoryException) {
                        error = exception.userMessage
                    }
                }
            }
        )
    }
}

@Composable
private fun WorkshopSessionCard(
    session: WorkshopSession,
    isAdmin: Boolean,
    isEnrolled: Boolean,
    onEnroll: () -> Unit,
    onClose: () -> Unit
) {
    val startsAt = session.activityStartEpochMillis()
    val hasStarted = startsAt <= System.currentTimeMillis()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(session.workshop.name, style = MaterialTheme.typography.titleLarge)
            Text("${session.workshop.sport} · Nivel ${session.workshop.level}")
            Text(session.workshop.description)
            Text("Requisitos: ${session.workshop.requirements}")
            if (session.workshop.instructor.isNotBlank()) {
                Text("Instructor: ${session.workshop.instructor}")
            }
            Text("${session.date.format(SPANISH_DATE)} · ${formatSessionTime(session.startMinutes)}–${formatSessionTime(session.endMinutes)}")
            Text("Espacio: ${session.courtName}")
            Text(
                "Cupos: ${session.availableSeats} disponibles de ${session.capacity}" +
                    " · ${session.enrolledCount} ocupados"
            )
            Text(
                if (session.workshop.pricePEN == 0) "Gratis"
                else "${formatPEN(session.workshop.pricePEN)} por participante"
            )
            Text("Estado: ${session.status.label}")
            session.cancellationReason?.let {
                Text("Motivo de cancelación de la sede: $it", color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    isEnrolled -> Text("Ya estás inscrito")
                    session.status != WorkshopSessionStatus.OPEN -> Text("Inscripciones cerradas")
                    session.availableSeats <= 0 -> Text("Sesión completa")
                    hasStarted -> Text("La sesión ya inició")
                    else -> Button(onClick = onEnroll) { Text("Inscribirme") }
                }
                if (isAdmin && session.status == WorkshopSessionStatus.OPEN && !hasStarted) {
                    OutlinedButton(onClick = onClose) { Text("Cerrar inscripciones") }
                }
            }
        }
    }
}

@Composable
private fun CreateWorkshopSessionDialog(
    courtNames: List<String>,
    onDismiss: () -> Unit,
    onCreate: (WorkshopSessionDraft) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var sport by rememberSaveable { mutableStateOf("Fútbol 7") }
    var description by rememberSaveable { mutableStateOf("") }
    var level by rememberSaveable { mutableStateOf("Inicial") }
    var requirements by rememberSaveable { mutableStateOf("") }
    var instructor by rememberSaveable { mutableStateOf("") }
    var courtName by rememberSaveable(courtNames) {
        mutableStateOf(courtNames.firstOrNull().orEmpty())
    }
    var date by rememberSaveable {
        mutableStateOf(LocalDate.now(ZoneId.of("America/Lima")).plusDays(7).toString())
    }
    var startTime by rememberSaveable { mutableStateOf("16:00") }
    var endTime by rememberSaveable { mutableStateOf("17:00") }
    var capacity by rememberSaveable { mutableStateOf("8") }
    var price by rememberSaveable { mutableStateOf("0") }
    var courtMenuExpanded by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Crear taller y sesión") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WorkshopInput("Nombre", name) { name = it }
                WorkshopInput("Deporte", sport) { sport = it }
                WorkshopInput("Descripción", description) { description = it }
                WorkshopInput("Nivel", level) { level = it }
                WorkshopInput("Requisitos", requirements) { requirements = it }
                WorkshopInput("Instructor (opcional)", instructor) { instructor = it }
                Box {
                    OutlinedButton(onClick = { courtMenuExpanded = true }) {
                        Text(courtName.ifBlank { "Seleccionar espacio" })
                    }
                    DropdownMenu(
                        expanded = courtMenuExpanded,
                        onDismissRequest = { courtMenuExpanded = false }
                    ) {
                        courtNames.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    courtName = option
                                    courtMenuExpanded = false
                                }
                            )
                        }
                    }
                }
                WorkshopInput("Fecha (AAAA-MM-DD)", date) { date = it }
                WorkshopInput("Hora inicio (HH:mm)", startTime) { startTime = it }
                WorkshopInput("Hora fin (HH:mm)", endTime) { endTime = it }
                WorkshopInput("Capacidad", capacity) { capacity = it }
                WorkshopInput("Importe por participante (S/)", price) { price = it }
                validationError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val draft = try {
                    val parsedDate = LocalDate.parse(date.trim())
                    val parsedStart = LocalTime.parse(startTime.trim()).toMinutes()
                    val parsedEnd = LocalTime.parse(endTime.trim()).toMinutes()
                    val parsedCapacity = capacity.toIntOrNull()
                    val parsedPrice = price.toIntOrNull()
                    if (parsedCapacity == null || parsedPrice == null) {
                        validationError = "Capacidad e importe deben ser números enteros."
                        return@TextButton
                    }
                    WorkshopSessionDraft(
                        workshopName = name,
                        sport = sport,
                        description = description,
                        level = level,
                        requirements = requirements,
                        instructor = instructor,
                        courtName = courtName,
                        date = parsedDate,
                        startMinutes = parsedStart,
                        endMinutes = parsedEnd,
                        capacity = parsedCapacity,
                        pricePEN = parsedPrice
                    )
                } catch (_: DateTimeParseException) {
                    validationError = "Usa fecha AAAA-MM-DD y horas HH:mm válidas."
                    return@TextButton
                }
                if (name.isBlank() || description.isBlank() || courtName.isBlank()) {
                    validationError = "Completa nombre, descripción y espacio."
                } else if (draft.capacity <= 0 || draft.pricePEN < 0 ||
                    draft.startMinutes >= draft.endMinutes
                ) {
                    validationError = "Revisa horario, capacidad e importe."
                } else {
                    validationError = null
                    onCreate(draft)
                }
            }) {
                Text("Crear")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
private fun WorkshopInput(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = label != "Descripción" && label != "Requisitos"
    )
}

@Composable
private fun WorkshopMessage(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp)
    ) {
        Text(text, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

private fun LocalTime.toMinutes(): Int = hour * 60 + minute

private fun formatSessionTime(minutes: Int): String =
    "%02d:%02d".format(Locale.ROOT, minutes / 60, minutes % 60)

private val SPANISH_DATE = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.forLanguageTag("es-PE"))

private val ACTIVE_STATUSES = setOf(
    ReservationStatus.PENDING_RECEIPT,
    ReservationStatus.IN_REVIEW,
    ReservationStatus.CONFIRMED
)
