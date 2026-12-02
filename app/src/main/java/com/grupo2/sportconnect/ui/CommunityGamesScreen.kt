package com.grupo2.sportconnect.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.unit.dp
import com.grupo2.sportconnect.domain.model.CommunityGame
import com.grupo2.sportconnect.domain.model.CommunityGameDraft
import com.grupo2.sportconnect.domain.model.CommunityGameStatus
import com.grupo2.sportconnect.domain.model.GameMembershipStatus
import com.grupo2.sportconnect.domain.model.Reservation
import com.grupo2.sportconnect.domain.model.ReservationStatus
import com.grupo2.sportconnect.domain.model.ActivityType
import com.grupo2.sportconnect.domain.model.Court
import com.grupo2.sportconnect.domain.model.UserProfile
import com.grupo2.sportconnect.domain.model.UserRole
import com.grupo2.sportconnect.domain.model.activityStartEpochMillis
import com.grupo2.sportconnect.domain.repository.RepositoryException
import com.grupo2.sportconnect.domain.usecase.CloseCommunityGameUseCase
import com.grupo2.sportconnect.domain.usecase.CreateCommunityGameUseCase
import com.grupo2.sportconnect.domain.usecase.GetMyCommunityGamesUseCase
import com.grupo2.sportconnect.domain.usecase.GetMyReservationsUseCase
import com.grupo2.sportconnect.domain.usecase.GetOpenCommunityGamesUseCase
import com.grupo2.sportconnect.domain.usecase.GetCourtsUseCase
import com.grupo2.sportconnect.domain.usecase.JoinCommunityGameUseCase
import com.grupo2.sportconnect.domain.usecase.LeaveCommunityGameUseCase
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun CommunityGamesScreen(
    profile: UserProfile?,
    getCourts: GetCourtsUseCase,
    getMyReservations: GetMyReservationsUseCase,
    getOpenGames: GetOpenCommunityGamesUseCase,
    getMyGames: GetMyCommunityGamesUseCase,
    createGame: CreateCommunityGameUseCase,
    joinGame: JoinCommunityGameUseCase,
    leaveGame: LeaveCommunityGameUseCase,
    closeGame: CloseCommunityGameUseCase,
    onLoginClick: () -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var courts by remember { mutableStateOf(emptyList<Court>()) }
    var reservations by remember { mutableStateOf(emptyList<Reservation>()) }
    var openGames by remember { mutableStateOf(emptyList<CommunityGame>()) }
    var myGames by remember { mutableStateOf(emptyList<CommunityGame>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedSport by rememberSaveable { mutableStateOf("Todos") }
    var showingMyGames by rememberSaveable { mutableStateOf(false) }
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }

    val refresh: suspend () -> Unit = {
        isLoading = true
        try {
            courts = getCourts()
            openGames = getOpenGames()
            reservations = profile?.let { getMyReservations(it.email) }.orEmpty()
            myGames = profile?.let { getMyGames(it.email) }.orEmpty()
            error = null
        } catch (exception: RepositoryException) {
            error = exception.userMessage
        } finally {
            isLoading = false
        }
    }

    LaunchedEffect(profile?.email, getOpenGames) { refresh() }
    BackHandler(onBack = onBack)

    val sports = listOf("Todos") + openGames.map { it.sport }.distinct().sorted()
    val sourceGames = if (showingMyGames) myGames else openGames
    val visibleGames = sourceGames.filter { game ->
        (selectedSport == "Todos" || game.sport == selectedSport) &&
            listOf(
                game.sport,
                game.courtName,
                game.venue,
                game.level,
                game.description,
                game.organizerName
            ).any { it.contains(query.trim(), ignoreCase = true) }
    }
    val availableReservations = reservations.filter { reservation ->
        reservation.activityType == ActivityType.COURT &&
            reservation.status == ReservationStatus.CONFIRMED &&
            reservation.activityStartEpochMillis() > System.currentTimeMillis() &&
            myGames.none { it.reservationId == reservation.id }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onBack) { Text("← Volver") }
            if (profile?.role == UserRole.ATHLETE) {
                Button(
                    onClick = { showCreateDialog = true },
                    enabled = availableReservations.isNotEmpty()
                ) {
                    Text("Publicar partida")
                }
            }
        }
        Text(
            "Busco Equipo",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.headlineSmall
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !showingMyGames,
                onClick = { showingMyGames = false },
                label = { Text("Explorar") }
            )
            if (profile != null) {
                FilterChip(
                    selected = showingMyGames,
                    onClick = { showingMyGames = true },
                    label = { Text("Mis partidas") }
                )
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Buscar deporte, espacio o nivel") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            singleLine = true
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            sports.forEach { sport ->
                FilterChip(
                    selected = selectedSport == sport,
                    onClick = { selectedSport = sport },
                    label = { Text(sport) }
                )
            }
        }
        if (error != null) {
            GameMessage(error!!)
        }
        if (visibleGames.isEmpty() && error == null) {
            Text(
                when {
                    isLoading -> "Cargando partidas..."
                    showingMyGames -> "Aún no tienes partidas publicadas o inscritas."
                    else -> "No hay partidas abiertas para esos filtros."
                },
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(visibleGames, key = { it.id }) { game ->
                val isOrganizer = profile?.email.equals(game.organizerEmail, ignoreCase = true)
                val membership = myGames.firstOrNull { it.id == game.id }?.membershipStatus
                CommunityGameCard(
                    game = game,
                    isOrganizer = isOrganizer,
                    allowJoin = profile == null || profile.role == UserRole.ATHLETE,
                    membership = membership,
                    onJoin = {
                        if (profile == null) {
                            onLoginClick()
                        } else {
                            scope.launch {
                                try {
                                    message = if (joinGame(game.id, profile.email)) {
                                        "Te uniste a la partida. El aporte se coordina fuera de la app."
                                    } else {
                                        "No se pudo unir: la convocatoria puede estar cerrada o sin plazas."
                                    }
                                    refresh()
                                } catch (exception: RepositoryException) {
                                    error = exception.userMessage
                                }
                            }
                        }
                    },
                    onLeave = {
                        scope.launch {
                            try {
                                message = if (leaveGame(game.id, profile!!.email)) {
                                    "Saliste de la partida y liberaste tu plaza."
                                } else {
                                    "No se pudo salir de la partida."
                                }
                                refresh()
                            } catch (exception: RepositoryException) {
                                error = exception.userMessage
                            }
                        }
                    },
                    onClose = {
                        scope.launch {
                            try {
                                message = if (closeGame(game.id, profile!!.email)) {
                                    "Convocatoria cerrada. La reserva de cancha sigue vigente."
                                } else {
                                    "No se pudo cerrar la convocatoria."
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

    if (showCreateDialog && profile != null) {
        CreateCommunityGameDialog(
            reservations = availableReservations,
            courts = courts,
            onDismiss = { showCreateDialog = false },
            onCreate = { draft ->
                scope.launch {
                    try {
                        message = if (createGame(draft, profile.email)) {
                            showCreateDialog = false
                            "Partida publicada. La tarifa de cancha la paga el organizador; los aportes se acuerdan fuera de la app."
                        } else {
                            "No se pudo publicar: verifica que la reserva esté confirmada y que los lugares no superen la capacidad."
                        }
                        refresh()
                    } catch (exception: RepositoryException) {
                        error = exception.userMessage
                    }
                }
            }
        )
    }

    message?.let {
        AlertDialog(
            onDismissRequest = { message = null },
            title = { Text("Busco Equipo") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("Aceptar") } }
        )
    }
}

@Composable
private fun CommunityGameCard(
    game: CommunityGame,
    isOrganizer: Boolean,
    allowJoin: Boolean,
    membership: GameMembershipStatus?,
    onJoin: () -> Unit,
    onLeave: () -> Unit,
    onClose: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text("${game.sport} · ${game.level}", style = MaterialTheme.typography.titleLarge)
            Text("${game.venue} · ${game.courtName}")
            Text("${game.date.format(GAME_DATE)} · ${formatGameTime(game.startMinutes)}–${formatGameTime(game.endMinutes)}")
            Text(game.description)
            Text("Organiza: ${game.organizerName}")
            Text(
                "Lugares comprometidos: ${game.committedPlaces}/${game.courtCapacity}" +
                    " · ${game.availablePlaces} plazas abiertas"
            )
            Text("Amigos confirmados: ${game.confirmedFriends} · Jugadores inscritos: ${game.participants.size}")
            Text(
                if (game.contributionPEN == 0) "Gratuito"
                else "Aporte acordado: ${formatPEN(game.contributionPEN)} por persona"
            )
            Text(
                "El organizador paga la cancha. Los aportes se coordinan entre jugadores fuera de SportConnect."
            )
            if (game.participants.isNotEmpty()) {
                Text(
                    "Participantes inscritos: " +
                        game.participants.joinToString { it.displayName }
                )
            }
            Text("Convocatoria: ${game.status.toSpanishLabel()}")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    isOrganizer && game.status == CommunityGameStatus.OPEN -> {
                        OutlinedButton(onClick = onClose) { Text("Cerrar convocatoria") }
                    }
                    isOrganizer -> Text("Eres el organizador")
                    membership == GameMembershipStatus.JOINED -> {
                        OutlinedButton(onClick = onLeave) { Text("Salir de la partida") }
                    }
                    allowJoin && game.status == CommunityGameStatus.OPEN &&
                        membership == GameMembershipStatus.LEFT -> {
                        Button(onClick = onJoin, enabled = game.availablePlaces > 0) {
                            Text("Unirme de nuevo")
                        }
                    }
                    allowJoin && game.status == CommunityGameStatus.OPEN && game.availablePlaces > 0 -> {
                        Button(onClick = onJoin) { Text("Unirme") }
                    }
                    allowJoin && game.status == CommunityGameStatus.OPEN -> Text("Partida completa")
                }
            }
        }
    }
}

@Composable
private fun CreateCommunityGameDialog(
    reservations: List<Reservation>,
    courts: List<Court>,
    onDismiss: () -> Unit,
    onCreate: (CommunityGameDraft) -> Unit
) {
    var selectedReservationId by rememberSaveable(reservations) {
        mutableStateOf(reservations.firstOrNull()?.id)
    }
    var level by rememberSaveable { mutableStateOf("Inicial") }
    var description by rememberSaveable { mutableStateOf("") }
    var friends by rememberSaveable { mutableStateOf("0") }
    var openSlots by rememberSaveable { mutableStateOf("1") }
    var contribution by rememberSaveable { mutableStateOf("0") }
    var expanded by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }
    val reservation = reservations.firstOrNull { it.id == selectedReservationId }
    val court = reservation?.let { selected ->
        courts.firstOrNull { it.name == selected.courtName }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Publicar partida") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box {
                    OutlinedButton(
                        onClick = { expanded = true },
                        enabled = reservations.isNotEmpty()
                    ) {
                        Text(
                            reservation?.let {
                                "${it.courtName} · ${it.date.format(GAME_DATE)}"
                            } ?: "No tienes reservas confirmadas"
                        )
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        reservations.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text("${option.courtName} · ${option.date.format(GAME_DATE)}")
                                },
                                onClick = {
                                    selectedReservationId = option.id
                                    expanded = false
                                }
                            )
                        }
                    }
                }
                Text("Capacidad del espacio: ${court?.capacity ?: 0}")
                GameInput("Nivel", level) { level = it }
                GameInput("Descripción", description) { description = it }
                GameInput("Amigos confirmados", friends) { friends = it }
                GameInput("Plazas abiertas", openSlots) { openSlots = it }
                GameInput("Aporte por persona (S/)", contribution) { contribution = it }
                Text(
                    "El organizador paga la reserva completa. Los aportes se acuerdan fuera de la app; no se registran pagos ni deudas.",
                    style = MaterialTheme.typography.bodySmall
                )
                validationError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val friendCount = friends.toIntOrNull()
                val openCount = openSlots.toIntOrNull()
                val contributionAmount = contribution.toIntOrNull()
                when {
                    selectedReservationId == null -> validationError = "Selecciona una reserva confirmada."
                    level.isBlank() || description.isBlank() -> validationError = "Completa nivel y descripción."
                    friendCount == null || openCount == null || contributionAmount == null ->
                        validationError = "Amigos, plazas y aporte deben ser números enteros."
                    friendCount < 0 || openCount <= 0 || contributionAmount < 0 ->
                        validationError = "Revisa amigos, plazas y aporte."
                    court == null ||
                        1L + friendCount.toLong() + openCount.toLong() > court.capacity.toLong() ->
                        validationError = "Los lugares comprometidos superan la capacidad de la cancha."
                    else -> {
                        validationError = null
                        onCreate(
                            CommunityGameDraft(
                                reservationId = selectedReservationId!!,
                                level = level.trim(),
                                description = description.trim(),
                                confirmedFriends = friendCount,
                                openSlots = openCount,
                                contributionPEN = contributionAmount
                            )
                        )
                    }
                }
            }) {
                Text("Publicar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun GameInput(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = label != "Descripción"
    )
}

@Composable
private fun GameMessage(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(12.dp)
    ) {
        Text(text, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

private fun CommunityGameStatus.toSpanishLabel(): String = when (this) {
    CommunityGameStatus.OPEN -> "Abierta"
    CommunityGameStatus.CLOSED -> "Cerrada"
    CommunityGameStatus.CANCELLED -> "Cancelada"
}

private fun formatGameTime(minutes: Int): String =
    "%02d:%02d".format(Locale.ROOT, minutes / 60, minutes % 60)

private val GAME_DATE = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.forLanguageTag("es-PE"))
