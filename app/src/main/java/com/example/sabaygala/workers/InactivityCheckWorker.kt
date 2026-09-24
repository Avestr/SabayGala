package com.example.sabaygala.workers

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.example.sabaygala.R
import com.example.sabaygala.services.RestingStatusReceiver
import com.example.sabaygala.services.SmsDispatcher
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Background WorkManager job that checks for hiker inactivity every minute.
 * Pushes a verification notification at 5 minutes to confirm if they are resting.
 * If approved/resting, the automated SMS is suppressed. If ignored or not approved,
 * sends automated SMS alerts to the assigned responders after 15 minutes.
 */
class InactivityCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "InactivityCheckWorker"
        private const val NOTIFY_THRESHOLD_MS = 5 * 60 * 1000 // 5 minutes to trigger pre-alert prompt
        private const val INACTIVITY_THRESHOLD_MS = 15 * 60 * 1000 // 15 minutes to trigger responder SMS
        private const val COOLDOWN_MS = 15 * 60 * 1000 // 15 minutes cooldown between SMS alerts
        private const val UNIQUE_WORK_NAME = "InactivityCheckJob"
        private const val CHANNEL_ID = "inactivity_alerts_channel"

        /**
         * Enqueues the one-time self-scheduling worker immediately or after a delay.
         */
        fun scheduleNextCheck(context: Context, delayMinutes: Long = 1) {
            val workRequest = OneTimeWorkRequestBuilder<InactivityCheckWorker>()
                .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, WorkRequest.MIN_BACKOFF_MILLIS, TimeUnit.MILLISECONDS)
                .addTag(TAG)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                workRequest
            )
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val auth = FirebaseAuth.getInstance()
        val currentUserId = auth.currentUser?.uid

        if (currentUserId == null) {
            Log.d(TAG, "No user logged in. Rescheduling in 1 minute.")
            scheduleNextCheck(applicationContext, 1)
            return@withContext Result.success()
        }

        val database = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app").reference
        
        try {
            val snapshot = database.child("active_hikes").child(currentUserId).get().await()
            if (!snapshot.exists()) {
                Log.d(TAG, "No active hike found for user $currentUserId.")
                scheduleNextCheck(applicationContext, 1)
                return@withContext Result.success()
            }

            val fullname = snapshot.child("fullname").value?.toString() ?: "Active Hiker"
            val trailName = snapshot.child("trailName").value?.toString() ?: "Unknown Trail"
            val lastUpdateTimestamp = snapshot.child("timestamp").value as? Long ?: 0L
            val lastAlertTimestamp = snapshot.child("lastInactivityAlertTime").value as? Long ?: 0L
            val responderPhone = snapshot.child("responderPhone").value?.toString() ?: "09707643545"
            
            // Check if user has approved that they are resting
            val isResting = snapshot.child("isResting").value as? Boolean ?: false
            val lastRestingPromptTime = snapshot.child("lastRestingPromptTime").value as? Long ?: 0L

            val currentTime = System.currentTimeMillis()
            val elapsedInactivity = currentTime - lastUpdateTimestamp

            if (lastUpdateTimestamp > 0L) {
                // 1. At 5 minutes of inactivity, push a confirmation prompt notification if not prompted yet for this segment
                if (elapsedInactivity >= NOTIFY_THRESHOLD_MS && lastRestingPromptTime <= lastUpdateTimestamp) {
                    Log.d(TAG, "Hiker $fullname stationary for 5+ minutes. Triggering rest confirmation check.")
                    showRestingPromptNotification()
                    database.child("active_hikes").child(currentUserId).child("lastRestingPromptTime").setValue(currentTime).await()
                }

                // 2. At 15+ minutes of inactivity, trigger SMS unless the user approved that they are resting
                if (elapsedInactivity >= INACTIVITY_THRESHOLD_MS) {
                    if (isResting) {
                        Log.i(TAG, "User $fullname is inactive but marked as RESTING (approved). SMS alert suppressed.")
                    } else {
                        // Trigger the automatic SMS messaging for admin and responders because they didn't approve the rest notification
                        if (currentTime - lastAlertTimestamp >= COOLDOWN_MS) {
                            Log.w(TAG, "Inactivity detected for $fullname on $trailName with no rest approval. Sending SMS alert.")
                            
                            val mapsLink = "https://maps.google.com/?q=${snapshot.child("lat").value ?: 0.0},${snapshot.child("lon").value ?: 0.0}"
                            val message = "🚨 SABAYGALA AUTOMATIC ALERT!\nHiker: $fullname\nTrail: $trailName\nStatus: Inactive for 15+ minutes with NO REST APPROVAL.\nLocation: $mapsLink"

                            // Dispatch to all registered responders via SmsDispatcher (Semaphore)
                            SmsDispatcher.dispatchSosToAllResponders(message)

                            // Update the alert log and timestamp to prevent immediate duplicates
                            val alertUpdate = mapOf<String, Any>(
                                "lastInactivityAlertTime" to currentTime,
                                "status" to "STATIONARY_ALERT",
                                "online" to true,
                                "isOnline" to true,
                                "lastUpdate" to currentTime,
                                "lastHeartbeat" to currentTime,
                                "timestamp" to currentTime
                            )
                            database.child("active_hikes").child(currentUserId).updateChildren(alertUpdate).await()
                            database.child("hikers").child(currentUserId).updateChildren(alertUpdate).await()
                            
                            // Log SMS attempt to custom activity log node for debugging
                            val logId = "log_${System.currentTimeMillis()}"
                            val smsLog = mapOf(
                                "userId" to currentUserId,
                                "hikerName" to fullname,
                                "responderPhone" to responderPhone,
                                "message" to message,
                                "timestamp" to currentTime,
                                "status" to "SUCCESS"
                            )
                            database.child("sms_activity_logs").child(logId).setValue(smsLog).await()
                        } else {
                            Log.d(TAG, "Inactivity alert skipped due to cooldown period.")
                        }
                    }
                } else {
                    Log.d(TAG, "User $fullname within safe activity range. Inactive for ${elapsedInactivity / 1000}s.")
                }
            }

            // Reschedule to run again in 1 minute
            scheduleNextCheck(applicationContext, 1)
            Result.success()

        } catch (e: Exception) {
            Log.e(TAG, "Error checking inactivity: ${e.message}", e)
            val logId = "log_${System.currentTimeMillis()}"
            val errorLog = mapOf(
                "userId" to currentUserId,
                "timestamp" to System.currentTimeMillis(),
                "status" to "FAILED",
                "error" to (e.message ?: "Unknown error")
            )
            database.child("sms_activity_logs").child(logId).setValue(errorLog)

            if (e.message?.contains("rate limit") == true || runAttemptCount < 3) {
                Result.retry()
            } else {
                scheduleNextCheck(applicationContext, 1)
                Result.failure()
            }
        }
    }

    private fun showRestingPromptNotification() {
        val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "SabayGala Inactivity Verification", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 500, 300, 500)
            }
            notificationManager.createNotificationChannel(channel)
        }

        // Action intent to handle user approval click
        val confirmIntent = Intent(applicationContext, RestingStatusReceiver::class.java).apply {
            action = "ACTION_CONFIRM_RESTING"
        }
        val pendingConfirmIntent = PendingIntent.getBroadcast(
            applicationContext,
            0,
            confirmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notifications)
            .setContentTitle("Are you resting?")
            .setContentText("We noticed you haven't moved in 5 minutes. Tap below if you are just resting, otherwise an alert will be dispatched to responders.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVibrate(longArrayOf(0, 500, 300, 500))
            .setAutoCancel(true)
            .addAction(R.drawable.ic_notifications, "Yes, I am resting", pendingConfirmIntent)
            .build()

        notificationManager.notify(1001, notification)
    }
}
