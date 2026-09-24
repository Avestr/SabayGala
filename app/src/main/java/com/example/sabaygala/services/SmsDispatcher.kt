package com.example.sabaygala.services

import android.util.Log
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.tasks.await

/**
 * Centralized SMS Dispatcher that fetches all registered admin and responders 
 * dynamically from Firebase Realtime Database (/responders) and sends emergency 
 * SMS notifications to all of them via Semaphore SMS API.
 */
object SmsDispatcher {
    private const val TAG = "SmsDispatcher"
    private const val DEFAULT_RESPONDER = "09707643545"

    /**
     * Fetches all active responders from Firebase Realtime Database (/responders) 
     * and dispatches the emergency SMS message to each phone number.
     */
    suspend fun dispatchSosToAllResponders(message: String) {
        val firebaseDb = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/").reference
        val phoneNumbers = mutableSetOf<String>()
        
        // Always include default fallback admin/responder number
        phoneNumbers.add(DEFAULT_RESPONDER)

        try {
            val snapshot = firebaseDb.child("responders").get().await()
            for (child in snapshot.children) {
                val phone = child.child("phoneNumber").value?.toString()
                    ?: child.child("phone").value?.toString()
                    ?: child.child("number").value?.toString()
                if (!phone.isNullOrBlank()) {
                    phoneNumbers.add(phone.trim())
                }
            }
            Log.d(TAG, "Successfully fetched ${phoneNumbers.size} responder numbers from Firebase (/responders).")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch responders from Firebase: ${e.message}")
        }

        // Dispatch SMS to every responder concurrently or sequentially via UniSMS Gateway
        for (number in phoneNumbers) {
            try {
                UniSmsGateway.sendSms(number, message)
                Log.i(TAG, "SOS SMS successfully dispatched to responder: $number")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to dispatch SOS SMS to responder $number: ${e.message}")
            }
        }
    }
}
