package com.example.sabaygala.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.example.sabaygala.data.TrailRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Requirement: Offline Safety Response
 * This receiver listens for SMS commands from the LGU Admin to update trail safety
 * even when the hiker has zero data/internet.
 * Corrected: Uses goAsync() for robust background processing.
 */
class SmsCommandReceiver : BroadcastReceiver() {

    private val TAG = "SmsCommandReceiver"
    private val COMMAND_PREFIX = "SABAY_CMD:"

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        try {
            val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            for (sms in messages) {
                val messageBody = sms.displayMessageBody ?: ""
                val sender = sms.originatingAddress

                if (messageBody.startsWith(COMMAND_PREFIX)) {
                    Log.d(TAG, "Command received from $sender: $messageBody")
                    processCommand(context, messageBody.removePrefix(COMMAND_PREFIX))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error processing SMS command: ${e.message}")
        }
    }

    private fun processCommand(context: Context, command: String) {
        // Format expected: BLOCK|START_NODE_ID|END_NODE_ID|MULTIPLIER
        val parts = command.split("|")
        if (parts.size < 4) return

        val action = parts[0]
        val startNodeId = parts[1]
        val endNodeId = parts[2]
        val multiplier = parts[3].toDoubleOrNull() ?: 1.0

        if (action == "BLOCK" || action == "MAINTENANCE") {
            updateTrailSafety(context, startNodeId, endNodeId, multiplier)
        }
    }

    private fun updateTrailSafety(context: Context, startId: String, endId: String, multiplier: Double) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = TrailRepository(context)
                
                // Corrected: Repository now handles the bidirectional logic and Firebase sync internally
                // ensuring Room and Firebase are updated in a single coordinated effort.
                repository.updateHazardMultiplier(startId, endId, multiplier)

                Log.d(TAG, "Database Updated via SMS: Segment $startId-$endId now has hazard $multiplier")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update safety from SMS: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }
}
