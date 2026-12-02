package com.grupo2.sportconnect

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.grupo2.sportconnect.data.local.SportConnectDatabase
import com.grupo2.sportconnect.data.repository.InMemorySportConnectRepository
import com.grupo2.sportconnect.data.repository.RoomSportConnectRepository
import com.grupo2.sportconnect.domain.model.ReservationRequest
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
        assertTrue(
            secondRepository.authenticate(
                InMemorySportConnectRepository.DEMO_EMAIL,
                InMemorySportConnectRepository.DEMO_PASSWORD
            )
        )
    }
}
