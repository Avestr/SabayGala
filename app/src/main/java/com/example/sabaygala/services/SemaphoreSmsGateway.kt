package com.example.sabaygala.services

import android.util.Log
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Production-ready Gateway for Semaphore SMS API v4.
 * API Key: e6b70256ce31cddd88ff747dec3aafa5
 */
object SemaphoreSmsGateway {
    private const val TAG = "SemaphoreSmsGateway"
    private const val ENDPOINT = "https://api.semaphore.co/api/v4/messages"
    private const val API_KEY = "e6b70256ce31cddd88ff747dec3aafa5"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /**
     * Validates and formats a phone number to the international format required by Semaphore.
     */
    fun formatPhoneNumber(rawNumber: String): String {
        val clean = rawNumber.replace(Regex("[^0-9+]"), "")
        return when {
            clean.startsWith("+") -> clean.substring(1)
            clean.startsWith("00") -> clean.substring(2)
            clean.startsWith("0") && clean.length == 11 -> "63" + clean.substring(1) // Default to PH country code if local 09xx
            else -> clean
        }
    }

    /**
     * Sends an SMS via Semaphore SMS API v4.
     * Throws an Exception on failure to allow WorkManager to handle exponential backoff and retry.
     */
    fun sendSms(to: String, message: String) {
        val formattedTo = formatPhoneNumber(to)
        Log.d(TAG, "Attempting to send SMS via Semaphore to: $formattedTo (Raw: $to)")

        val formBody = FormBody.Builder()
            .add("apikey", API_KEY)
            .add("number", formattedTo)
            .add("message", message)
            .build()

        val request = Request.Builder()
            .url(ENDPOINT)
            .post(formBody)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val responseBody = response.body?.string() ?: ""
                Log.d(TAG, "Semaphore HTTP Response Code: ${response.code}, Body: $responseBody")

                if (!response.isSuccessful) {
                    Log.e(TAG, "Failed to send SMS via Semaphore. Code: ${response.code}, Body: $responseBody")
                    throw Exception("Semaphore API error: HTTP ${response.code}")
                }

                Log.i(TAG, "SMS successfully dispatched via Semaphore to $formattedTo")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception during Semaphore SMS transmission: ${e.message}", e)
            throw e
        }
    }
}
