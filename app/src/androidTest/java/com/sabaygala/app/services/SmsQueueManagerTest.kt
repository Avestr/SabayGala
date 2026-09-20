package com.example.sabaygala.services

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.sabaygala.data.TrailDao
import com.example.sabaygala.data.TrailDatabase
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.ExperimentalCoroutinesApi

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SmsQueueManagerTest {

    private lateinit var db: TrailDatabase
    private lateinit var dao: TrailDao
    private lateinit var smsQueueManager: SmsQueueManager

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, TrailDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.trailDao()
        
        // Use UnconfinedTestDispatcher to execute launch immediately in tests
        smsQueueManager = SmsQueueManager(context, UnconfinedTestDispatcher())
    }

    @After
    fun closeDb() {
        db.close()
    }

    @Test
    fun enqueueSms_shouldSaveToDatabase() = runTest {
        val phoneNumber = "09123456789"
        val message = "Test SOS Message from Tarak Ridge"
        
        smsQueueManager.sendSms(phoneNumber, message)
        
        val pending = dao.getPendingSms()
        assertEquals(1, pending.size)
        assertEquals(phoneNumber, pending[0].phoneNumber)
        assertEquals(message, pending[0].message)
    }
}
