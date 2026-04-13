package com.example.sabaygala.services

import android.content.Context
import android.telephony.SmsManager
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import com.example.sabaygala.data.TrailDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SmsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val db = TrailDatabase.getDatabase(applicationContext).trailDao()
        val pendingSms = db.getPendingSms()

        if (pendingSms.isEmpty()) return@withContext Result.success()

        var allSuccessful = true
        val smsManager = applicationContext.getSystemService(SmsManager::class.java)

        for (sms in pendingSms) {
            try {
                smsManager?.sendTextMessage(sms.phoneNumber, null, sms.message, null, null)
                db.updateSms(sms.copy(isSent = true))
                Log.d("SmsWorker", "Successfully sent queued SMS to ${sms.phoneNumber}")
            } catch (e: Exception) {
                Log.e("SmsWorker", "Failed to send queued SMS: ${e.message}")
                allSuccessful = false
            }
        }

        if (allSuccessful) Result.success() else Result.retry()
    }
}
