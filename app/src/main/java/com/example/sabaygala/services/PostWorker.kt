package com.example.sabaygala.services

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.sabaygala.models.HikePost
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import kotlinx.coroutines.tasks.await
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

class PostWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val caption = inputData.getString("caption") ?: ""
        val visibility = inputData.getString("visibility") ?: "public"
        val imageUriString = inputData.getString("imageUri")
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return Result.failure()

        return try {
            var imageUrl: String? = null

            if (imageUriString != null) {
                val imageUri = Uri.parse(imageUriString)
                imageUrl = processImageToBase64(imageUri)
            }

            val database = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app").reference
            
            // FIXED: Changed "users" to "hikers" to match your Firebase structure
            val userSnapshot = database.child("hikers").child(userId).get().await()
            
            val name = userSnapshot.child("fullname").value?.toString() 
                ?: userSnapshot.child("fullName").value?.toString() 
                ?: "Anonymous Hiker"
            val avatar = userSnapshot.child("profileImageUrl").value?.toString()
            val postId = database.child("posts").push().key ?: return Result.failure()

            val post = HikePost(
                postId = postId,
                userId = userId,
                userName = name,
                userAvatar = avatar,
                content = caption,
                imageUrl = imageUrl,
                visibility = visibility,
                timestamp = ServerValue.TIMESTAMP
            )

            database.child("posts").child(postId).setValue(post).await()
            Log.d("PostWorker", "Post successfully uploaded with ID: $postId")
            Result.success()
        } catch (e: Exception) {
            Log.e("PostWorker", "Work failed: ${e.message}", e)
            Result.retry()
        }
    }

    private fun processImageToBase64(uri: Uri): String? {
        return try {
            val inputStream = applicationContext.contentResolver.openInputStream(uri) ?: return null
            val originalBitmap = BitmapFactory.decodeStream(inputStream)
            
            val maxDimension = 600
            val width: Int
            val height: Int

            if (originalBitmap.width > originalBitmap.height) {
                width = maxDimension
                height = (maxDimension.toDouble() / originalBitmap.width * originalBitmap.height).roundToInt()
            } else {
                height = maxDimension
                width = (maxDimension.toDouble() / originalBitmap.height * originalBitmap.width).roundToInt()
            }

            val scaledBitmap = Bitmap.createScaledBitmap(originalBitmap, width, height, true)
            
            val outputStream = ByteArrayOutputStream()
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 70, outputStream)
            val byteArray = outputStream.toByteArray()
            return "data:image/jpeg;base64," + Base64.encodeToString(byteArray, Base64.DEFAULT)
        } catch (e: Exception) {
            Log.e("PostWorker", "Image process error: ${e.message}")
            null
        }
    }
}
