package com.example.sabaygala.services

import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Production-ready Gateway for UniSMS API.
 * Endpoint: https://unismsapi.com/api
 * Sender ID: Unisoft
 */
object UniSmsGateway {
    private const val TAG = "UniSmsGateway"
    private const val ENDPOINT = "https://unismsapi.com/api"
    private const val API_KEY = "sk_0AyweaY-dVyvcTVOxSWDZVkSj6pEIMml-cXjcaX5hGpI3-puQExhJLPIl5XajLLTkU9svLo4OLBXF__HT5rN3g-2315"
    private const val SENDER_ID = "Unisoft"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val MEDIA_TYPE_JSON = "application/json; charset=utf-8".toMediaType()

    /**
     * Validates and formats a phone number to E.164 format required by UniSMS (e.g. +639123456789).
     */
    fun formatPhoneNumber(rawNumber: String): String {
        val clean = rawNumber.replace(Regex("[^0-9+]"), "")
        return when {
            clean.startsWith("+") -> clean
            clean.startsWith("00") -> "+" + clean.substring(2)
            clean.startsWith("0") && clean.length == 11 -> "+63" + clean.substring(1) // PH local 09xx to +639xx
            clean.length == 10 && clean.startsWith("9") -> "+63$clean"
            else -> if (clean.startsWith("63")) "+$clean" else "+$clean"
        }
    }

    /**
     * Sends an SMS via UniSMS API.
     * Throws an Exception on failure to allow WorkManager to handle exponential backoff and retry.
     */
    fun sendSms(to: String, message: String) {
        val formattedTo = formatPhoneNumber(to)
        Log.d(TAG, "Attempting to send SMS via UniSMS to: $formattedTo (Raw: $to)")

        val jsonBody = JSONObject().apply {
            put("content", message)
            put("recipient", formattedTo)
            put("sender_id", SENDER_ID)
        }

        val requestBody = jsonBody.toString().toRequestBody(MEDIA_TYPE_JSON)

        val request = Request.Builder()
            .url(ENDPOINT)
            .post(requestBody)
            .addHeader("Authorization", "Bearer $API_KEY")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "application/json")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val responseBody = response.body?.string() ?: ""
                Log.d(TAG, "UniSMS HTTP Response Code: ${response.code}, Body: $responseBody")

                if (!response.isSuccessful) {
                    Log.e(TAG, "Failed to send SMS via UniSMS. Code: ${response.code}, Body: $responseBody")
                    throw Exception("UniSMS API error: HTTP ${response.code} - $responseBody")
                }

                Log.i(TAG, "SMS successfully dispatched via UniSMS to $formattedTo")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception during UniSMS transmission: ${e.message}", e)
            throw e
        }
    }
}
