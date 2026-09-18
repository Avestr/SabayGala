package com.example.sabaygala.services

import android.content.Context
import androidx.work.*
import com.example.sabaygala.data.SmsQueueEntity
import com.example.sabaygala.data.TrailDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Manager responsible for enqueuing and triggering SMS transmissions.
 * It ensures that messages are sent reliably by leveraging WorkManager.
 */
class SmsQueueManager(private val context: Context) {

    private val dao = TrailDatabase.getDatabase(context).trailDao()

    /**
     * Enqueues an SMS to be sent. If signal is unavailable, it will wait 
     * in the local Room database until signal is restored.
     */
    fun sendSms(phoneNumber: String, message: String, isHighPriority: Boolean = false) {
        CoroutineScope(Dispatchers.IO).launch {
            val sms = SmsQueueEntity(
                phoneNumber = phoneNumber,
                message = message,
                timestamp = System.currentTimeMillis(),
                isSent = false,
                isHighPriority = isHighPriority
            )
            dao.enqueueSms(sms)
            
            // Trigger the worker to attempt sending
            triggerSmsWorker(isHighPriority)
        }
    }

    /**
     * Schedules the SmsWorker. 
     * For SOS (high priority), we try immediately. 
     * For routine updates, we use standard constraints.
     */
    private fun triggerSmsWorker(isHighPriority: Boolean) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED) 
            .build()

        val workRequest = OneTimeWorkRequestBuilder<SmsWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .addTag("SMS_SEND_JOB")
            .build()

        // FIXED: Using REPLACE for High Priority ensures immediate interruption of lower-priority 
        // batching if a critical SOS comes in.
        val policy = if (isHighPriority) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        
        WorkManager.getInstance(context).enqueueUniqueWork(
            "sms_dispatch",
            policy,
            workRequest
        )
    }
}
