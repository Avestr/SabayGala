package com.example.sabaygala.services

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.ServiceState
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.sabaygala.data.TrailDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Robust SMS Worker that handles queued messages from the local database.
 * Requirement: Signal-Aware Retry logic for Bataan mountain coverage.
 */
class SmsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        private const val MAX_RETRY_COUNT = 15 // High retry limit for remote mountain areas
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        // Check for required permissions first
        if (ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            Log.e("SmsWorker", "Missing required permissions (SEND_SMS or READ_PHONE_STATE).")
            return@withContext Result.failure()
        }

        val dao = TrailDatabase.getDatabase(applicationContext).trailDao()
        val pendingSms = dao.getPendingSms()

        if (pendingSms.isEmpty()) return@withContext Result.success()

        // 1. Check for Telephony Service Availability
        val telephonyManager = applicationContext.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        
        // Use ServiceState if available (API 26+) for more accurate SMS availability check
        val isVoiceInService = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                telephonyManager.serviceState?.state == ServiceState.STATE_IN_SERVICE
            } catch (e: SecurityException) {
                // Fallback to networkType if permission is restricted
                @Suppress("DEPRECATION")
                telephonyManager.networkType != TelephonyManager.NETWORK_TYPE_UNKNOWN
            }
        } else {
            @Suppress("DEPRECATION")
            telephonyManager.networkType != TelephonyManager.NETWORK_TYPE_UNKNOWN
        }

        if (!isVoiceInService) {
            Log.w("SmsWorker", "No cellular voice service detected. Deferring SMS queue.")
            return@withContext Result.retry()
        }

        val smsManager = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                applicationContext.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
        } catch (e: Exception) {
            null
        }

        if (smsManager == null) {
            Log.e("SmsWorker", "SmsManager initialization failed.")
            return@withContext Result.retry()
        }

        var hasFailures = false

        for (sms in pendingSms) {
            // Stop retrying if we've reached the absolute limit to avoid battery drain
            if (sms.retryCount >= MAX_RETRY_COUNT) {
                Log.e("SmsWorker", "Permanent failure for SMS to ${sms.phoneNumber}. Max retries reached.")
                // We keep it in DB for history but won't retry again in this worker
                continue
            }

            try {
                // FIXED: Support for long messages (Multipart)
                // Critical for coordinates and detailed hazard descriptions
                val parts = smsManager.divideMessage(sms.message)
                if (parts.size > 1) {
                    smsManager.sendMultipartTextMessage(sms.phoneNumber, null, parts, null, null)
                } else {
                    smsManager.sendTextMessage(sms.phoneNumber, null, sms.message, null, null)
                }
                
                // Success: Mark as sent to remove from pending queue
                dao.updateSms(sms.copy(isSent = true))
                Log.d("SmsWorker", "SMS Sent Successfully to ${sms.phoneNumber}")
            } catch (e: Exception) {
                // FAILURE: Increment retry count and trigger backoff
                Log.e("SmsWorker", "Send failure (Attempt ${sms.retryCount}): ${e.message}")
                dao.updateSms(sms.copy(retryCount = sms.retryCount + 1))
                hasFailures = true
            }
        }

        return@withContext if (hasFailures) {
            // Trigger WorkManager's exponential backoff policy
            Result.retry()
        } else {
            Result.success()
        }
    }
}
