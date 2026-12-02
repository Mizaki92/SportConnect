package com.grupo2.sportconnect

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.grupo2.sportconnect.data.local.SportConnectDatabase
import com.grupo2.sportconnect.data.repository.InMemorySportConnectRepository
import com.grupo2.sportconnect.data.repository.RoomSportConnectRepository
import com.grupo2.sportconnect.domain.model.ReservationRequest
import com.grupo2.sportconnect.domain.model.SportLevel
import com.grupo2.sportconnect.domain.model.SportProfile
import com.grupo2.sportconnect.domain.model.UserRole
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomSportConnectRepositoryTest {
    private val database = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext,
        SportConnectDatabase::class.java
    ).allowMainThreadQueries().build()

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun seededDataAndReservationsAreAvailableToNewRepositoryInstances() = runBlocking {
        val firstRepository = RoomSportConnectRepository(database)
        val court = firstRepository.getCourts().first()
        val slot = court.scheduleByDay.getValue("Hoy").first()
        val request = ReservationRequest(court, "Hoy", LocalDate.now(), slot)

        assertTrue(firstRepository.requestReservation(request))

        val secondRepository = RoomSportConnectRepository(database)
        assertEquals(1, secondRepository.getReservations().size)
        val profile = secondRepository.authenticate(
            InMemorySportConnectRepository.DEMO_EMAIL,
            InMemorySportConnectRepository.DEMO_PASSWORD
        )
        assertEquals(UserRole.ATHLETE, profile?.role)
        assertEquals(
            listOf(SportProfile("Fútbol 7", SportLevel.INTERMEDIATE)),
            profile?.sports
        )
        val updatedAthlete = requireNotNull(profile).copy(
            firstName = "Perfil actualizado",
            role = UserRole.VENUE_ADMIN,
            sports = listOf(SportProfile("Tenis", SportLevel.ADVANCED))
        )
        assertTrue(secondRepository.updateProfile(updatedAthlete))
        val reloadedProfile = RoomSportConnectRepository(database)
            .getProfile(InMemorySportConnectRepository.DEMO_EMAIL)
        assertEquals("Perfil actualizado", reloadedProfile?.firstName)
        assertEquals(UserRole.ATHLETE, reloadedProfile?.role)
        assertEquals(
            listOf(SportProfile("Tenis", SportLevel.ADVANCED)),
            reloadedProfile?.sports
        )

        val adminProfile = secondRepository.authenticate(
            InMemorySportConnectRepository.DEMO_ADMIN_EMAIL,
            InMemorySportConnectRepository.DEMO_ADMIN_PASSWORD
        )
        assertEquals(UserRole.VENUE_ADMIN, adminProfile?.role)
    }
}
