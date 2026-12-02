package com.grupo2.sportconnect.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.grupo2.sportconnect.domain.model.Reservation
import com.grupo2.sportconnect.domain.model.CommunityGame
import com.grupo2.sportconnect.domain.model.CommunityGameStatus
import com.grupo2.sportconnect.domain.model.GameMembershipStatus
import com.grupo2.sportconnect.domain.model.ReservationStatus
import com.grupo2.sportconnect.domain.model.ActivityType
import com.grupo2.sportconnect.domain.model.ParticipationStatus
import com.grupo2.sportconnect.domain.model.UserProfile
import com.grupo2.sportconnect.domain.model.activityStartEpochMillis
import com.grupo2.sportconnect.domain.repository.RepositoryException
import com.grupo2.sportconnect.domain.usecase.CancelReservationUseCase
import com.grupo2.sportconnect.domain.usecase.GetMyReservationsUseCase
import com.grupo2.sportconnect.domain.usecase.GetParticipationStatusUseCase
import com.grupo2.sportconnect.domain.usecase.GetMyCommunityGamesUseCase
import com.grupo2.sportconnect.domain.usecase.GetPendingReceiptReviewsUseCase
import com.grupo2.sportconnect.domain.usecase.ReviewReservationReceiptUseCase
import com.grupo2.sportconnect.domain.usecase.SubmitReservationReceiptUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun MyActivitiesScreen(
    profile: UserProfile,
    getMyReservations: GetMyReservationsUseCase,
    getMyCommunityGames: GetMyCommunityGamesUseCase,
    getParticipationStatus: GetParticipationStatusUseCase,
    submitReceipt: SubmitReservationReceiptUseCase,
    cancelReservation: CancelReservationUseCase,
    onCommunityGamesClick: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reservations by remember { mutableStateOf(emptyList<Reservation>()) }
    var communityGames by remember { mutableStateOf(emptyList<CommunityGame>()) }
    var participationStatus by remember { mutableStateOf<ParticipationStatus?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var receiptReservationId by rememberSaveable { mutableStateOf<Long?>(null) }
    var cancellationReservationId by rememberSaveable { mutableStateOf<Long?>(null) }
    val refresh: suspend () -> Unit = {
        try {
            reservations = getMyReservations(profile.email)
            communityGames = getMyCommunityGames(profile.email)
            participationStatus = getParticipationStatus(profile.email)
            error = null
        } catch (exception: RepositoryException) {
            error = exception.userMessage
        }
    }
    val receiptPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val reservationId = receiptReservationId
        receiptReservationId = null
        if (uri != null && reservationId != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (exception: SecurityException) {
                error = "No se pudo conservar el acceso a la imagen seleccionada."
                return@rememberLauncherForActivityResult
            }
            scope.launch {
                try {
                    if (submitReceipt(reservationId, profile.email, uri.toString())) {
                        message = "Comprobante enviado. La reserva quedó en revisión."
                        refresh()
                    } else {
                        message = "No se pudo enviar el comprobante; verifica el plazo y el estado."
                    }
                } catch (exception: RepositoryException) {
                    error = exception.userMessage
                }
            }
        }
    }

    LaunchedEffect(
        profile.email,
        getMyReservations,
        getMyCommunityGames,
        getParticipationStatus
    ) { refresh() }

    WorkflowScaffold(title = "Mis actividades", onBack = onBack) {
        participationStatus?.let { status ->
            ParticipationStatusCard(status)
        }
        if (error != null) {
            WorkflowMessage(error!!)
        }
        if (reservations.isEmpty() && communityGames.isEmpty() && error == null) {
            Text(
                "Todavía no tienes actividades.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        reservations.forEach { reservation ->
            ReservationCard(reservation = reservation) {
                when (reservation.status) {
                    ReservationStatus.PENDING_RECEIPT -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                receiptReservationId = reservation.id
                                receiptPicker.launch(arrayOf("image/*"))
                            }) {
                                Text("Adjuntar comprobante")
                            }
                            if (reservation.isActivityUpcoming()) {
                                OutlinedButton(onClick = {
                                    cancellationReservationId = reservation.id
                                }) {
                                    Text("Cancelar")
                                }
                            } else {
                                Text(
                                    "La actividad ya inició; no se puede cancelar.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    ReservationStatus.IN_REVIEW,
                    ReservationStatus.CONFIRMED -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (reservation.status == ReservationStatus.CONFIRMED &&
                                reservation.passToken != null
                            ) {
                                PassQr(reservation.passToken)
                            }
                            if (reservation.isActivityUpcoming()) {
                                OutlinedButton(onClick = {
                                    cancellationReservationId = reservation.id
                                }) {
                                    Text("Cancelar")
                                }
                            } else {
                                Text(
                                    "La actividad ya inició; no se puede cancelar.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    else -> Unit
                }
                reservation.receiptUri?.let { uri ->
                    Text(
                        "Comprobante adjunto: ${uri.substringAfterLast('/')}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                reservation.reviewReason?.let {
                    Text("Motivo de rechazo: $it", color = MaterialTheme.colorScheme.error)
                }
                reservation.cancellationReason?.let {
                    Text("Motivo de cancelación de la sede: $it", color = MaterialTheme.colorScheme.error)
                }
                if (reservation.cancellationLate) {
                    Text(
                        "Cancelación dentro de las últimas 2 horas.",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
        if (communityGames.isNotEmpty()) {
            Text("Partidas de Busco Equipo", style = MaterialTheme.typography.titleLarge)
            communityGames.forEach { game ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("${game.sport} · ${game.level}", fontWeight = FontWeight.Bold)
                        Text("${game.venue} · ${game.courtName}")
                        Text(
                            "${game.date.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))} · " +
                                "${formatMinutes(game.startMinutes)}–${formatMinutes(game.endMinutes)}"
                        )
                        Text(
                            "Estado: ${game.status.toActivitiesLabel()} · " +
                                game.membershipStatus.toActivitiesLabel(
                                    game.organizerEmail == profile.email
                                )
                        )
                        Text(
                            if (game.contributionPEN == 0) "Sin aporte acordado."
                            else "Aporte informado: ${formatPEN(game.contributionPEN)} por persona; se coordina fuera de la app."
                        )
                    }
                }
            }
            OutlinedButton(onClick = onCommunityGamesClick) {
                Text("Gestionar o explorar partidas")
            }
        }
    }

    message?.let {
        AlertDialog(
            onDismissRequest = { message = null },
            title = { Text("Actualización") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("Aceptar") } }
        )
    }
    cancellationReservationId?.let { reservationId ->
        val reservation = reservations.firstOrNull { it.id == reservationId }
        AlertDialog(
            onDismissRequest = { cancellationReservationId = null },
            title = { Text("Cancelar actividad") },
            text = {
                Text(
                    if (reservation?.isLateCancellation() == true) {
                        "La cancelación quedará marcada como tardía. ¿Deseas continuar?"
                    } else {
                        "La reserva se cancelará y el horario quedará disponible. ¿Deseas continuar?"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    cancellationReservationId = null
                    scope.launch {
                        try {
                            val cancelled =
                                cancelReservation(reservationId, profile.email)
                            message = if (cancelled) {
                                if (reservation?.isLateCancellation() == true) {
                                    "Reserva cancelada fuera del plazo recomendado."
                                } else {
                                    "Reserva cancelada."
                                }
                            } else {
                                "No se pudo cancelar la reserva."
                            }
                            refresh()
                        } catch (exception: RepositoryException) {
                            error = exception.userMessage
                        }
                    }
                }) {
                    Text("Confirmar cancelación")
                }
            },
            dismissButton = {
                TextButton(onClick = { cancellationReservationId = null }) {
                    Text("Volver")
                }
            }
        )
    }
}

private fun CommunityGameStatus.toActivitiesLabel(): String = when (this) {
    CommunityGameStatus.OPEN -> "Convocatoria abierta"
    CommunityGameStatus.CLOSED -> "Convocatoria cerrada"
    CommunityGameStatus.CANCELLED -> "Cancelada"
}

private fun GameMembershipStatus?.toActivitiesLabel(isOrganizer: Boolean): String = when {
    isOrganizer -> "Organizador"
    this == GameMembershipStatus.JOINED -> "Inscrito"
    this == GameMembershipStatus.LEFT -> "Saliste"
    this == GameMembershipStatus.CANCELLED -> "Inscripción cancelada"
    else -> "Participante"
}

@Composable
internal fun ReceiptReviewScreen(
    profile: UserProfile,
    getPendingReviews: GetPendingReceiptReviewsUseCase,
    reviewReceipt: ReviewReservationReceiptUseCase,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var reservations by remember { mutableStateOf(emptyList<Reservation>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val rejectionReasons = remember { mutableStateMapOf<Long, String>() }
    val refresh: suspend () -> Unit = {
        try {
            reservations = getPendingReviews(profile.email)
            error = null
        } catch (exception: RepositoryException) {
            error = exception.userMessage
        }
    }
    LaunchedEffect(profile.email, getPendingReviews) { refresh() }

    WorkflowScaffold(title = "Revisión de comprobantes", onBack = onBack) {
        if (error != null) WorkflowMessage(error!!)
        if (reservations.isEmpty() && error == null) {
            Text("No hay comprobantes pendientes de revisión.")
        }
        reservations.forEach { reservation ->
            ReservationCard(reservation = reservation) {
                reservation.receiptUri?.let { uri ->
                    LocalImage(uri, Modifier.fillMaxWidth().height(220.dp))
                }
                OutlinedTextField(
                    value = rejectionReasons[reservation.id].orEmpty(),
                    onValueChange = { rejectionReasons[reservation.id] = it },
                    label = { Text("Motivo, si se rechaza") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        scope.launch {
                            try {
                                val reviewed = reviewReceipt(
                                    reservation.id,
                                    profile.email,
                                    true,
                                    ""
                                )
                                message = if (reviewed) {
                                    "Comprobante aprobado. Pase generado."
                                } else {
                                    "No se pudo aprobar: la revisión pudo vencer."
                                }
                                refresh()
                            } catch (exception: RepositoryException) {
                                error = exception.userMessage
                            }
                        }
                    }) {
                        Text("Aprobar")
                    }
                    OutlinedButton(
                        enabled = !rejectionReasons[reservation.id].isNullOrBlank(),
                        onClick = {
                            scope.launch {
                                try {
                                    val reviewed = reviewReceipt(
                                        reservation.id,
                                        profile.email,
                                        false,
                                        rejectionReasons[reservation.id].orEmpty()
                                    )
                                    message = if (reviewed) {
                                        "Comprobante rechazado."
                                    } else {
                                        "No se pudo rechazar: verifica el plazo."
                                    }
                                    refresh()
                                } catch (exception: RepositoryException) {
                                    error = exception.userMessage
                                }
                            }
                        }
                    ) {
                        Text("Rechazar")
                    }
                }
            }
        }
    }

    message?.let {
        AlertDialog(
            onDismissRequest = { message = null },
            title = { Text("Revisión") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("Aceptar") } }
        )
    }
}

@Composable
private fun ReservationCard(reservation: Reservation, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                reservation.activityName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (reservation.activityType == ActivityType.WORKSHOP) {
                Text("Taller · ${reservation.courtName}")
            }
            Text(
                "${reservation.date.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.forLanguageTag("es-PE")))} · " +
                    "${formatMinutes(reservation.startMinutes)}–${formatMinutes(reservation.endMinutes)}"
            )
            Text("Estado: ${reservation.status.label}")
            Text("Importe: ${formatPEN(reservation.amountPEN)}")
            reservation.receiptDeadlineEpochMillis?.takeIf {
                reservation.status == ReservationStatus.PENDING_RECEIPT
            }?.let {
                Text("Adjunta el comprobante antes de ${formatDeadline(it)}")
            }
            reservation.reviewDeadlineEpochMillis?.takeIf {
                reservation.status == ReservationStatus.IN_REVIEW
            }?.let {
                Text("Plazo de revisión hasta ${formatDeadline(it)}")
            }
            content()
        }
    }
}

@Composable
private fun PassQr(token: String) {
    val bitmap by produceState<Bitmap?>(initialValue = null, token) {
        value = withContext(Dispatchers.Default) {
            val matrix = QRCodeWriter().encode(token, BarcodeFormat.QR_CODE, 240, 240)
            Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888).also { image ->
                for (x in 0 until 240) {
                    for (y in 0 until 240) {
                        image.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                    }
                }
            }
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = "Código QR de acceso",
                modifier = Modifier.size(144.dp)
            )
        }
        Text("Pase local", style = MaterialTheme.typography.labelMedium)
        Text(token, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun LocalImage(uriString: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val imageState by produceState(
        initialValue = LocalImageState(bitmap = null, error = null),
        uriString
    ) {
        value = withContext(Dispatchers.IO) {
            try {
                val bitmap = context.contentResolver.openInputStream(uriString.toUri())?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
                if (bitmap == null) {
                    LocalImageState(null, "El archivo no contiene una imagen legible.")
                } else {
                    LocalImageState(bitmap, null)
                }
            } catch (_: IOException) {
                LocalImageState(null, "No se pudo leer el archivo del comprobante.")
            } catch (_: SecurityException) {
                LocalImageState(null, "La app ya no tiene permiso para leer este comprobante.")
            }
        }
    }
    imageState.bitmap?.let {
        Image(
            bitmap = it.asImageBitmap(),
            contentDescription = "Imagen del comprobante",
            modifier = modifier
        )
    } ?: Text(imageState.error ?: "Cargando imagen del comprobante...")
}

private data class LocalImageState(
    val bitmap: Bitmap?,
    val error: String?
)

@Composable
private fun WorkflowScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    BackHandler(onBack = onBack)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("← Volver") }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { content() }
        }
    }
}

@Composable
private fun WorkflowMessage(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp)
    ) {
        Text(text, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

@Composable
private fun ParticipationStatusCard(status: ParticipationStatus) {
    val now = System.currentTimeMillis()
    val activeRestriction = status.activeRestrictionAt(now)
    if (status.recentNoShows.isEmpty() && activeRestriction == null) return

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (activeRestriction != null) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Asistencia e inasistencias", fontWeight = FontWeight.Bold)
            Text("Inasistencias confirmadas en los últimos 30 días: ${status.recentNoShows.size}")
            status.recentNoShows.forEach { incident ->
                Text(
                    "• ${incident.activityName} · " +
                        "${incident.activityDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))} · " +
                        "confirmada ${formatDeadline(incident.confirmedAtEpochMillis)}"
                )
            }
            when {
                activeRestriction != null -> Text(
                    activeRestriction.userMessage(),
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                status.recentNoShows.size >= 2 &&
                    status.latestRestriction != null -> Text(
                    "La restricción por las inasistencias anteriores terminó " +
                        "${formatDeadline(status.latestRestriction.expiresAtEpochMillis)}. " +
                        "Estas mismas incidencias no activan otra."
                )
                else -> Text("No tienes una restricción activa.")
            }
        }
    }
}

private fun formatMinutes(minutes: Int): String =
    "%02d:%02d".format(Locale.ROOT, minutes / 60, minutes % 60)

private fun Reservation.isLateCancellation(): Boolean =
    System.currentTimeMillis() > activityStartEpochMillis() - TWO_HOURS_MILLIS

private fun Reservation.isActivityUpcoming(): Boolean =
    activityStartEpochMillis() > System.currentTimeMillis()

private const val TWO_HOURS_MILLIS = 2 * 60 * 60 * 1000L

private fun formatDeadline(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis)
        .atZone(ZoneId.of("America/Lima"))
        .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.forLanguageTag("es-PE")))
