package com.example.sabaygala.services

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.sabaygala.data.TrailDao
import com.example.sabaygala.data.TrailDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SmsQueueManagerTest {

    private lateinit var db: TrailDatabase
    private lateinit var dao: TrailDao
    private lateinit var smsQueueManager: SmsQueueManager

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, TrailDatabase::class.java).build()
        dao = db.trailDao()
        smsQueueManager = SmsQueueManager(context)
        // Note: In a real test, we would inject the DAO into the manager. 
        // For now, we are testing the actual singleton database interaction.
    }

    @After
    fun closeDb() {
        db.close()
    }

    @Test
    fun enqueueSms_shouldSaveToDatabase() = runBlocking {
        val phoneNumber = "09123456789"
        val message = "Test SOS Message from Tarak Ridge"
        
        smsQueueManager.sendSms(phoneNumber, message)
        
        // Wait a moment for the coroutine in SmsQueueManager to finish
        Thread.sleep(500)
        
        val pending = dao.getPendingSms()
        assertEquals(1, pending.size)
        assertEquals(phoneNumber, pending[0].phoneNumber)
        assertEquals(message, pending[0].message)
    }
}
