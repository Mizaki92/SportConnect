package com.grupo2.sportconnect.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.ReaderException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.grupo2.sportconnect.domain.model.ActivityType
import com.grupo2.sportconnect.domain.model.AdminAgendaItem
import com.grupo2.sportconnect.domain.model.AdminAttendee
import com.grupo2.sportconnect.domain.model.AttendanceAuditEntry
import com.grupo2.sportconnect.domain.model.AttendanceStatus
import com.grupo2.sportconnect.domain.model.Court
import com.grupo2.sportconnect.domain.model.ReservationStatus
import com.grupo2.sportconnect.domain.model.SpaceBlock
import com.grupo2.sportconnect.domain.model.SpaceBlockDraft
import com.grupo2.sportconnect.domain.model.UserProfile
import com.grupo2.sportconnect.domain.model.WorkshopSession
import com.grupo2.sportconnect.domain.model.WorkshopSessionStatus
import com.grupo2.sportconnect.domain.model.activityStartEpochMillis
import com.grupo2.sportconnect.domain.repository.RepositoryException
import com.grupo2.sportconnect.domain.usecase.CancelReservationByAdminUseCase
import com.grupo2.sportconnect.domain.usecase.CancelWorkshopSessionByAdminUseCase
import com.grupo2.sportconnect.domain.usecase.CheckInWithPassUseCase
import com.grupo2.sportconnect.domain.usecase.CloseAttendanceUseCase
import com.grupo2.sportconnect.domain.usecase.CloseWorkshopAttendanceUseCase
import com.grupo2.sportconnect.domain.usecase.CorrectAttendanceUseCase
import com.grupo2.sportconnect.domain.usecase.GetAdminAgendaUseCase
import com.grupo2.sportconnect.domain.usecase.GetAdminWorkshopSessionsUseCase
import com.grupo2.sportconnect.domain.usecase.GetAttendanceAuditUseCase
import com.grupo2.sportconnect.domain.usecase.GetCourtsUseCase
import com.grupo2.sportconnect.domain.usecase.GetSpaceBlocksUseCase
import com.grupo2.sportconnect.domain.usecase.CreateSpaceBlockUseCase
import com.grupo2.sportconnect.domain.usecase.RemoveSpaceBlockUseCase
import com.grupo2.sportconnect.domain.usecase.RecordManualAttendanceUseCase
import com.grupo2.sportconnect.domain.usecase.UpdateCourtCapacityUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun VenueAdminScreen(
    profile: UserProfile,
    getCourts: GetCourtsUseCase,
    getAgenda: GetAdminAgendaUseCase,
    getWorkshopSessions: GetAdminWorkshopSessionsUseCase,
    getAttendanceAudit: GetAttendanceAuditUseCase,
    checkInWithPass: CheckInWithPassUseCase,
    recordManualAttendance: RecordManualAttendanceUseCase,
    correctAttendance: CorrectAttendanceUseCase,
    closeAttendance: CloseAttendanceUseCase,
    closeWorkshopAttendance: CloseWorkshopAttendanceUseCase,
    cancelReservation: CancelReservationByAdminUseCase,
    cancelWorkshopSession: CancelWorkshopSessionByAdminUseCase,
    getSpaceBlocks: GetSpaceBlocksUseCase,
    createSpaceBlock: CreateSpaceBlockUseCase,
    removeSpaceBlock: RemoveSpaceBlockUseCase,
    updateCourtCapacity: UpdateCourtCapacityUseCase,
    onReceiptReview: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var courts by remember { mutableStateOf(emptyList<Court>()) }
    var agenda by remember { mutableStateOf(emptyList<AdminAgendaItem>()) }
    var sessions by remember { mutableStateOf(emptyList<WorkshopSession>()) }
    var audit by remember { mutableStateOf(emptyList<AttendanceAuditEntry>()) }
    var spaceBlocks by remember { mutableStateOf(emptyList<SpaceBlock>()) }
    var selectedVenue by rememberSaveable { mutableStateOf("Todas") }
    var selectedCourtName by rememberSaveable { mutableStateOf("") }
    var capacityValue by rememberSaveable { mutableStateOf("") }
    var blockDate by rememberSaveable { mutableStateOf(LocalDate.now(SPORTCONNECT_ZONE).plusDays(1).toString()) }
    var blockStart by rememberSaveable { mutableStateOf("08:00") }
    var blockEnd by rememberSaveable { mutableStateOf("09:00") }
    var blockReason by rememberSaveable { mutableStateOf("") }
    var showAllDates by rememberSaveable { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var attendanceAction by remember { mutableStateOf<AttendanceAction?>(null) }
    var cancellationAction by remember { mutableStateOf<CancellationAction?>(null) }
    var blockRemovalAction by remember { mutableStateOf<SpaceBlock?>(null) }
    var blockRemovalReason by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }

    val refresh: suspend () -> Unit = {
        loading = true
        try {
            courts = getCourts()
            if (selectedCourtName.isBlank() && courts.isNotEmpty()) {
                selectedCourtName = courts.first().name
                capacityValue = courts.first().capacity.toString()
            }
            agenda = getAgenda(profile.email)
            sessions = getWorkshopSessions(profile.email)
            audit = getAttendanceAudit(profile.email).take(30)
            spaceBlocks = getSpaceBlocks(profile.email)
            error = null
        } catch (exception: RepositoryException) {
            error = exception.userMessage
        } finally {
            loading = false
        }
    }

    LaunchedEffect(profile.email) {
        refresh()
    }

    val venueOptions = listOf("Todas") + courts.map(Court::venue).distinct().sorted()
    val today = LocalDate.now(SPORTCONNECT_ZONE).toString()
    val selectedAgenda = agenda.filter { item ->
        (selectedVenue == "Todas" || item.venue == selectedVenue) &&
            (showAllDates || item.reservation.date.toString() == today)
    }
    val selectedSessions = sessions.filter { session ->
        val venue = courts.firstOrNull { it.name == session.courtName }?.venue
        (selectedVenue == "Todas" || venue == selectedVenue) &&
            (showAllDates || session.date.toString() == today)
    }
    val selectedCourtReservations =
        selectedAgenda.filter { it.reservation.activityType == ActivityType.COURT }

    val qrPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    if (selectedVenue == "Todas") {
                        error = "Selecciona una sede antes de validar el pase."
                        return@launch
                    }
                    val token = withContext(Dispatchers.IO) { readQrToken(context, uri) }
                    val checkedIn = checkInWithPass(profile.email, selectedVenue, token)
                    if (checkedIn) {
                        message = "Ingreso registrado. El pase queda marcado como usado."
                        refresh()
                    } else {
                        error = "Pase no válido para esta sede, actividad u horario, o ya utilizado."
                    }
                } catch (exception: RepositoryException) {
                    error = exception.userMessage
                } catch (exception: IOException) {
                    error = exception.message ?: "No se pudo leer la imagen seleccionada."
                } catch (exception: IllegalArgumentException) {
                    error = exception.message ?: "La imagen no contiene un QR legible."
                }
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp,
                top = 16.dp,
                end = 16.dp,
                bottom = 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Administración de sede", style = MaterialTheme.typography.headlineSmall)
                    TextButton(onClick = onBack) { Text("Volver") }
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Demo local · una cuenta administrativa puede consultar las sedes de demostración.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onReceiptReview,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Comprobantes")
                            }
                            OutlinedButton(
                                onClick = { qrPicker.launch(arrayOf("image/*")) },
                                modifier = Modifier.weight(1f),
                                enabled = selectedVenue != "Todas"
                            ) {
                                Text("Leer QR de imagen")
                            }
                        }
                    }
                }
            }
            if (error != null) {
                item { AdminNotice(text = error!!, isError = true) }
            }
            if (message != null) {
                item { AdminNotice(text = message!!, isError = false) }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Sede", fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        venueOptions.forEach { venue ->
                            FilterChip(
                                selected = selectedVenue == venue,
                                onClick = { selectedVenue = venue },
                                label = { Text(venue) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !showAllDates,
                            onClick = { showAllDates = false },
                            label = { Text("Hoy") }
                        )
                        FilterChip(
                            selected = showAllDates,
                            onClick = { showAllDates = true },
                            label = { Text("Todas las fechas") }
                        )
                    }
                }
            }
            item {
                Card {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Capacidad de canchas", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            courts.forEach { court ->
                                FilterChip(
                                    selected = selectedCourtName == court.name,
                                    onClick = {
                                        selectedCourtName = court.name
                                        capacityValue = court.capacity.toString()
                                    },
                                    label = { Text(court.name) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = capacityValue,
                            onValueChange = { capacityValue = it },
                            label = { Text("Capacidad máxima de personas") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                val capacity = capacityValue.toIntOrNull()
                                if (capacity == null) {
                                    error = "Ingresa una capacidad entera válida."
                                } else {
                                    scope.launch {
                                        try {
                                            val updated = updateCourtCapacity(
                                                profile.email,
                                                selectedCourtName,
                                                capacity
                                            )
                                            message = if (updated) {
                                                "Capacidad actualizada."
                                            } else {
                                                "No se puede reducir: existen actividades o participantes que exceden esa capacidad."
                                            }
                                            refresh()
                                        } catch (exception: RepositoryException) {
                                            error = exception.userMessage
                                        }
                                    }
                                }
                            },
                            enabled = selectedCourtName.isNotBlank()
                        ) {
                            Text("Guardar capacidad")
                        }
                    }
                }
            }
            item {
                Card {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Bloquear intervalo", style = MaterialTheme.typography.titleMedium)
                        Text("La clausura cancela reservas o sesiones afectadas y libera sus pases.")
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            courts.forEach { court ->
                                FilterChip(
                                    selected = selectedCourtName == court.name,
                                    onClick = {
                                        selectedCourtName = court.name
                                        capacityValue = court.capacity.toString()
                                    },
                                    label = { Text(court.name) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = blockDate,
                            onValueChange = { blockDate = it },
                            label = { Text("Fecha (AAAA-MM-DD)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = blockStart,
                                onValueChange = { blockStart = it },
                                label = { Text("Inicio (HH:mm)") },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = blockEnd,
                                onValueChange = { blockEnd = it },
                                label = { Text("Fin (HH:mm)") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = blockReason,
                            onValueChange = { blockReason = it },
                            label = { Text("Motivo obligatorio") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                try {
                                    val date = LocalDate.parse(blockDate.trim())
                                    val start = LocalTime.parse(blockStart.trim())
                                    val end = LocalTime.parse(blockEnd.trim())
                                    val draft = SpaceBlockDraft(
                                        courtName = selectedCourtName,
                                        date = date,
                                        startMinutes = start.hour * 60 + start.minute,
                                        endMinutes = end.hour * 60 + end.minute,
                                        reason = blockReason.trim()
                                    )
                                    scope.launch {
                                        try {
                                            val created = createSpaceBlock(profile.email, draft)
                                            message = if (created) {
                                                "Intervalo bloqueado; las actividades afectadas fueron canceladas."
                                            } else {
                                                "No se creó el bloqueo: revisa la fecha, horario y que no exista otro bloqueo superpuesto."
                                            }
                                            if (created) {
                                                blockReason = ""
                                                refresh()
                                            }
                                        } catch (exception: RepositoryException) {
                                            error = exception.userMessage
                                        }
                                    }
                                } catch (exception: DateTimeException) {
                                    error = "Usa una fecha válida (AAAA-MM-DD) y horas válidas (HH:mm)."
                                }
                            },
                            enabled = selectedCourtName.isNotBlank() && blockReason.isNotBlank()
                        ) {
                            Text("Crear bloqueo")
                        }
                    }
                }
            }
            item {
                Text("Bloqueos de horario (${spaceBlocks.size})", style = MaterialTheme.typography.titleLarge)
            }
            if (spaceBlocks.isEmpty() && !loading) {
                item { Text("No hay bloqueos registrados.") }
            }
            items(spaceBlocks, key = { "space-block-${it.id}" }) { block ->
                Card {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "${block.courtName} · ${block.date} · ${minutesToTime(block.startMinutes)}–${minutesToTime(block.endMinutes)}",
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(block.reason)
                        Text(if (block.isActive) "Activo" else "Retirado")
                        if (block.isActive) {
                            OutlinedButton(
                                onClick = {
                                    blockRemovalAction = block
                                    blockRemovalReason = ""
                                }
                            ) {
                                Text("Retirar bloqueo")
                            }
                        } else {
                            block.removalReason?.let { Text("Retiro: $it") }
                        }
                    }
                }
            }
            item {
                Text(
                    "Reservas y asistencia (${selectedCourtReservations.size})",
                    style = MaterialTheme.typography.titleLarge
                )
            }
            if (loading) {
                item { Text("Cargando agenda…") }
            } else if (selectedCourtReservations.isEmpty()) {
                item { Text("No hay reservas de cancha para estos filtros.") }
            }
            items(
                selectedCourtReservations,
                key = { "reservation-${it.reservation.id}" }
            ) { item ->
                AdminReservationCard(
                    item = item,
                    onAttendanceAction = { attendee ->
                        attendanceAction = AttendanceAction(
                            reservationId = item.reservation.id,
                            attendee = attendee
                        )
                        reason = ""
                    },
                    onCloseAttendance = {
                        scope.launch {
                            try {
                                val closed = closeAttendance(profile.email, item.reservation.id)
                                message = if (closed) {
                                    "Asistencia cerrada para ${item.reservation.activityName}."
                                } else {
                                    "No se pudo cerrar: la actividad debe haber terminado y estar confirmada."
                                }
                                refresh()
                            } catch (exception: RepositoryException) {
                                error = exception.userMessage
                            }
                        }
                    },
                    onCancel = {
                        cancellationAction = CancellationAction(
                            reservationId = item.reservation.id,
                            title = item.reservation.activityName
                        )
                        reason = ""
                    }
                )
            }
            item {
                Text("Sesiones de talleres (${selectedSessions.size})", style = MaterialTheme.typography.titleLarge)
            }
            if (!loading && selectedSessions.isEmpty()) {
                item { Text("No hay sesiones para estos filtros.") }
            }
            items(selectedSessions, key = { "session-${it.id}" }) { session ->
                val enrollments = selectedAgenda.filter {
                    it.reservation.workshopSessionId == session.id
                }
                AdminWorkshopCard(
                    session = session,
                    venue = courts.firstOrNull { it.name == session.courtName }?.venue.orEmpty(),
                    enrollments = enrollments,
                    onAttendanceAction = { item, attendee ->
                        attendanceAction = AttendanceAction(
                            reservationId = item.reservation.id,
                            attendee = attendee
                        )
                        reason = ""
                    },
                    onCloseAttendance = {
                        scope.launch {
                            try {
                                val closed = closeWorkshopAttendance(profile.email, session.id)
                                message = if (closed) {
                                    "Asistencia de la sesión cerrada."
                                } else {
                                    "No se pudo cerrar: la sesión debe haber terminado y no estar cancelada."
                                }
                                refresh()
                            } catch (exception: RepositoryException) {
                                error = exception.userMessage
                            }
                        }
                    },
                    onCancel = {
                        cancellationAction = CancellationAction(
                            workshopSessionId = session.id,
                            title = session.workshop.name
                        )
                        reason = ""
                    }
                )
            }
            item { Text("Historial de asistencia", style = MaterialTheme.typography.titleLarge) }
            if (audit.isEmpty() && !loading) {
                item { Text("Aún no hay registros administrativos.") }
            }
            items(audit, key = { "audit-${it.id}" }) { entry ->
                AttendanceAuditCard(entry)
            }
            item {
                OutlinedButton(
                    onClick = { scope.launch { refresh() } },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Actualizar agenda")
                }
            }
        }
    }

    attendanceAction?.let { action ->
        val correctionStatus = action.attendee.attendanceStatus?.let { current ->
            if (current == AttendanceStatus.PRESENT) AttendanceStatus.ABSENT
            else AttendanceStatus.PRESENT
        }
        AlertDialog(
            onDismissRequest = { attendanceAction = null },
            title = {
                Text(
                    if (correctionStatus == null) "Registrar llegada manual"
                    else "Corregir asistencia"
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${action.attendee.displayName} · ${action.attendee.email}")
                    if (correctionStatus != null) {
                        Text("Nuevo estado: ${correctionStatus.label}")
                    }
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Motivo") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = reason.isNotBlank(),
                    onClick = {
                        val currentAction = action
                        val currentReason = reason.trim()
                        attendanceAction = null
                        scope.launch {
                            try {
                                val saved = if (correctionStatus == null) {
                                    recordManualAttendance(
                                        profile.email,
                                        currentAction.reservationId,
                                        currentAction.attendee.email,
                                        currentReason
                                    )
                                } else {
                                    correctAttendance(
                                        profile.email,
                                        currentAction.reservationId,
                                        currentAction.attendee.email,
                                        correctionStatus,
                                        currentReason
                                    )
                                }
                                message = if (saved) {
                                    "Asistencia actualizada y registrada en el historial."
                                } else {
                                    "No se guardó: verifica el estado de la reserva y el horario de ingreso."
                                }
                                refresh()
                            } catch (exception: RepositoryException) {
                                error = exception.userMessage
                            }
                        }
                    }
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { attendanceAction = null }) { Text("Cancelar") }
            }
        )
    }

    cancellationAction?.let { action ->
        AlertDialog(
            onDismissRequest = { cancellationAction = null },
            title = { Text("Cancelar actividad") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${action.title}: el motivo se mostrará en el historial del deportista.")
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Motivo obligatorio") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = reason.isNotBlank(),
                    onClick = {
                        cancellationAction = null
                        val currentReason = reason.trim()
                        scope.launch {
                            try {
                                val cancelled = action.workshopSessionId?.let { sessionId ->
                                    cancelWorkshopSession(profile.email, sessionId, currentReason)
                                } ?: action.reservationId?.let { reservationId ->
                                    cancelReservation(profile.email, reservationId, currentReason)
                                } ?: false
                                message = if (cancelled) {
                                    "Actividad cancelada sin penalizar a los deportistas."
                                } else {
                                    "No se pudo cancelar: verifica que siga activa y no haya comenzado."
                                }
                                refresh()
                            } catch (exception: RepositoryException) {
                                error = exception.userMessage
                            }
                        }
                    }
                ) { Text("Confirmar cancelación") }
            },
            dismissButton = {
                TextButton(onClick = { cancellationAction = null }) { Text("Volver") }
            }
        )
    }

    blockRemovalAction?.let { block ->
        AlertDialog(
            onDismissRequest = { blockRemovalAction = null },
            title = { Text("Retirar bloqueo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Retirar el bloqueo no restaura actividades previamente canceladas.")
                    OutlinedTextField(
                        value = blockRemovalReason,
                        onValueChange = { blockRemovalReason = it },
                        label = { Text("Motivo obligatorio") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = blockRemovalReason.isNotBlank(),
                    onClick = {
                        val removalReason = blockRemovalReason.trim()
                        blockRemovalAction = null
                        scope.launch {
                            try {
                                val removed = removeSpaceBlock(profile.email, block.id, removalReason)
                                message = if (removed) "Bloqueo retirado."
                                else "No se pudo retirar el bloqueo; quizá ya inició o fue retirado."
                                refresh()
                            } catch (exception: RepositoryException) {
                                error = exception.userMessage
                            }
                        }
                    }
                ) { Text("Retirar") }
            },
            dismissButton = {
                TextButton(onClick = { blockRemovalAction = null }) { Text("Cancelar") }
            }
        )
    }
}

private fun minutesToTime(minutes: Int): String =
    "%02d:%02d".format(Locale.ROOT, minutes / 60, minutes % 60)

@Composable
private fun AdminReservationCard(
    item: AdminAgendaItem,
    onAttendanceAction: (AdminAttendee) -> Unit,
    onCloseAttendance: () -> Unit,
    onCancel: () -> Unit
) {
    val reservation = item.reservation
    Card {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(reservation.activityName, style = MaterialTheme.typography.titleMedium)
            Text("${item.venue} · ${item.sport} · ${reservation.courtName}")
            Text("${reservation.date} · ${formatMinutes(reservation.startMinutes)}–${formatMinutes(reservation.endMinutes)}")
            Text("Estado: ${reservation.status.label} · Responsable: ${reservation.ownerEmail}")
            reservation.cancellationReason?.let { Text("Motivo de cancelación: $it") }
            reservation.cancelledAtEpochMillis?.let { cancelledAt ->
                Text(
                    "Canceló ${reservation.cancelledByEmail.orEmpty()} · " +
                        formatTimestamp(cancelledAt)
                )
            }
            item.attendees.forEach { attendee ->
                AttendeeRow(attendee = attendee, onAction = { onAttendanceAction(attendee) })
            }
            if (reservation.status == ReservationStatus.CONFIRMED) {
                OutlinedButton(onClick = onCloseAttendance, modifier = Modifier.fillMaxWidth()) {
                    Text("Cerrar asistencia")
                }
            }
            if (reservation.status in ACTIVE_RESERVATION_STATUSES &&
                reservation.activityStartEpochMillis() > System.currentTimeMillis()
            ) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancelar reserva (sede)")
                }
            }
        }
    }
}

@Composable
private fun AdminWorkshopCard(
    session: WorkshopSession,
    venue: String,
    enrollments: List<AdminAgendaItem>,
    onAttendanceAction: (AdminAgendaItem, AdminAttendee) -> Unit,
    onCloseAttendance: () -> Unit,
    onCancel: () -> Unit
) {
    Card {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(session.workshop.name, style = MaterialTheme.typography.titleMedium)
            Text("$venue · ${session.courtName} · ${session.workshop.sport}")
            Text("${session.date} · ${formatMinutes(session.startMinutes)}–${formatMinutes(session.endMinutes)}")
            Text("Estado: ${session.status.label} · Inscritos: ${session.enrolledCount}/${session.capacity}")
            session.cancellationReason?.let { Text("Motivo de cancelación: $it") }
            session.cancelledAtEpochMillis?.let { cancelledAt ->
                Text("Canceló ${session.cancelledByEmail.orEmpty()} · ${formatTimestamp(cancelledAt)}")
            }
            if (enrollments.isEmpty()) {
                Text("Sin inscripciones registradas.")
            } else {
                enrollments.forEach { enrollment ->
                    enrollment.attendees.forEach { attendee ->
                        AttendeeRow(attendee) { onAttendanceAction(enrollment, attendee) }
                    }
                }
            }
            if (session.status != WorkshopSessionStatus.CANCELLED) {
                OutlinedButton(onClick = onCloseAttendance, modifier = Modifier.fillMaxWidth()) {
                    Text("Cerrar asistencia de la sesión")
                }
            }
            if (session.status != WorkshopSessionStatus.CANCELLED &&
                session.activityStartEpochMillis() > System.currentTimeMillis()
            ) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancelar sesión (sede)")
                }
            }
        }
    }
}

@Composable
private fun AttendeeRow(attendee: AdminAttendee, onAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("${attendee.displayName} · ${attendee.roleLabel}", fontWeight = FontWeight.Medium)
            Text(
                "${attendee.attendanceStatus?.label ?: "Sin registrar"} · ${attendee.email}",
                style = MaterialTheme.typography.bodySmall
            )
        }
        TextButton(onClick = onAction) {
            Text(if (attendee.attendanceStatus == null) "Marcar" else "Corregir")
        }
    }
}

@Composable
private fun AttendanceAuditCard(entry: AttendanceAuditEntry) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text("${entry.action} · ${entry.newStatus.label}", fontWeight = FontWeight.Medium)
            Text("${entry.attendeeEmail} · reserva ${entry.reservationId}")
            Text("Por ${entry.actorEmail} · ${formatTimestamp(entry.createdAtEpochMillis)}")
            Text("Motivo: ${entry.reason}")
        }
    }
}

@Composable
private fun AdminNotice(text: String, isError: Boolean) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isError) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.primaryContainer
            }
        )
    ) {
        Text(text, modifier = Modifier.padding(12.dp))
    }
}

private fun readQrToken(context: Context, uri: Uri): String {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val boundsStream = resolver.openInputStream(uri)
        ?: throw IOException("No se pudo abrir la imagen seleccionada.")
    boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        throw IllegalArgumentException("El archivo seleccionado no es una imagen válida.")
    }
    val sample = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / 2048)
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap: Bitmap = resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: throw IOException("No se pudo decodificar la imagen seleccionada.")
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val source = RGBLuminanceSource(width, height, pixels)
    bitmap.recycle()
    return try {
        MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    } catch (exception: ReaderException) {
        throw IllegalArgumentException("La imagen no contiene un QR legible.", exception)
    }
}

private fun formatMinutes(minutes: Int): String =
    "%02d:%02d".format(Locale.getDefault(), minutes / 60, minutes % 60)

private fun formatTimestamp(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis)
        .atZone(SPORTCONNECT_ZONE)
        .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.getDefault()))

private data class AttendanceAction(
    val reservationId: Long,
    val attendee: AdminAttendee
)

private data class CancellationAction(
    val title: String,
    val reservationId: Long? = null,
    val workshopSessionId: Long? = null
)

private val ACTIVE_RESERVATION_STATUSES = setOf(
    ReservationStatus.PENDING_RECEIPT,
    ReservationStatus.IN_REVIEW,
    ReservationStatus.CONFIRMED
)

private val SPORTCONNECT_ZONE: ZoneId = ZoneId.of("America/Lima")
