package com.sabaygala.app.fragments

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.util.Log
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.sabaygala.app.data.TrailDatabase
import com.sabaygala.app.databinding.FragmentEditProfileBinding
import com.sabaygala.app.ui.BaseFragment
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

class EditProfileFragment : BaseFragment<FragmentEditProfileBinding>(FragmentEditProfileBinding::inflate) {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase
    // Unified URL format (no trailing slash)
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"

    private var selectedImageUri: Uri? = null
    private var currentProfileImageUrl: String? = null

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            selectedImageUri = it
            binding.editProfileImage.setImageURI(it)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)

        setupSpinnersAndLoadData()

        binding.btnChangePhoto.setOnClickListener {
            pickImage.launch("image/*")
        }

        binding.saveProfileBtn.setOnClickListener {
            binding.saveProfileBtn.isEnabled = false // Prevent double clicks
            if (selectedImageUri != null) {
                processAndSaveBase64Image()
            } else {
                saveProfileChanges(currentProfileImageUrl)
            }
        }

        binding.cancelEditBtn.setOnClickListener {
            parentFragmentManager.popBackStack()
        }
    }

    private fun setupSpinnersAndLoadData() {
        val genders = arrayOf("Male", "Female", "Other")
        val genderAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, genders)
        genderAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.editGender.adapter = genderAdapter

        val skills = arrayOf("Beginner", "Intermediate", "Advanced", "Expert")
        val skillAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, skills)
        skillAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.editSkill.adapter = skillAdapter

        val pacing = arrayOf("Chill", "Moderate", "Fast")
        val pacingAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, pacing)
        pacingAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.editPacing.adapter = pacingAdapter

        lifecycleScope.launch(Dispatchers.IO) {
            val db = TrailDatabase.getDatabase(requireContext()).trailDao()
            val trails = db.getAllTrailsWithNodesAndEdges()
            val trailNames = trails.map { it.trail.name }.toMutableList()
            if (trailNames.isEmpty()) trailNames.add("Mount Tarak Ridge")

            withContext(Dispatchers.Main) {
                val destAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, trailNames)
                destAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                binding.editDestination.adapter = destAdapter
                
                loadCurrentData()
            }
        }
    }

    private fun loadCurrentData() {
        val userId = auth.currentUser?.uid ?: return
        // FIXED: Changed "users" to "hikers"
        database.reference.child("hikers").child(userId).get().addOnSuccessListener { snapshot ->
            if (!isAdded) return@addOnSuccessListener
            
            Log.d("EditProfile", "Data loaded for hiker: $userId")
            
            val name = snapshot.child("fullname").value?.toString() ?: ""
            binding.editName.setText(name)
            binding.editAge.setText(snapshot.child("age").value?.toString() ?: "")
            binding.editLocationFrom.setText(snapshot.child("locationFrom").value?.toString() ?: "")
            binding.editBio.setText(snapshot.child("bio").value?.toString() ?: snapshot.child("caption").value?.toString() ?: "")
            
            val interestsList = snapshot.child("interests").children.map { it.value.toString() }
            binding.editInterests.setText(interestsList.joinToString(", "))

            currentProfileImageUrl = snapshot.child("profileImageUrl").value?.toString()
            if (!currentProfileImageUrl.isNullOrEmpty()) {
                Glide.with(this).load(currentProfileImageUrl).into(binding.editProfileImage)
            }

            setSpinnerSelection(binding.editGender, snapshot.child("gender").value?.toString() ?: "")
            setSpinnerSelection(binding.editDestination, snapshot.child("destination").value?.toString() ?: "")
            setSpinnerSelection(binding.editSkill, snapshot.child("skillLevel").value?.toString() ?: "")
            setSpinnerSelection(binding.editPacing, snapshot.child("pacing").value?.toString() ?: "")
        }.addOnFailureListener {
            Log.e("EditProfile", "Failed to load data: ${it.message}")
        }
    }

    private fun setSpinnerSelection(spinner: android.widget.Spinner, value: String) {
        val adapter = spinner.adapter as? ArrayAdapter<String> ?: return
        val position = adapter.getPosition(value)
        if (position >= 0) spinner.setSelection(position)
    }

    private fun processAndSaveBase64Image() {
        val uri = selectedImageUri ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val inputStream = requireContext().contentResolver.openInputStream(uri)
                val originalBitmap = BitmapFactory.decodeStream(inputStream)
                val scaledBitmap = Bitmap.createScaledBitmap(originalBitmap, 300, 300, true)
                val outputStream = ByteArrayOutputStream()
                scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 70, outputStream)
                val byteArray = outputStream.toByteArray()
                val base64String = "data:image/jpeg;base64," + Base64.encodeToString(byteArray, Base64.DEFAULT)
                withContext(Dispatchers.Main) { saveProfileChanges(base64String) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { 
                    binding.saveProfileBtn.isEnabled = true
                    Toast.makeText(requireContext(), "Image failed", Toast.LENGTH_SHORT).show() 
                }
            }
        }
    }

    private fun saveProfileChanges(profileImageUrl: String?) {
        val userId = auth.currentUser?.uid ?: return
        val name = binding.editName.text.toString().trim()
        val age = binding.editAge.text.toString().trim()
        val locationFrom = binding.editLocationFrom.text.toString().trim()
        val bio = binding.editBio.text.toString().trim()
        val gender = binding.editGender.selectedItem?.toString() ?: ""
        val destination = binding.editDestination.selectedItem?.toString() ?: ""
        val skillLevel = binding.editSkill.selectedItem?.toString() ?: ""
        val pacing = binding.editPacing.selectedItem?.toString() ?: ""
        
        val interestsStr = binding.editInterests.text.toString().trim()
        val interestsList = if (interestsStr.isNotEmpty()) interestsStr.split(",").map { it.trim() } else emptyList()

        if (name.isEmpty()) {
            binding.saveProfileBtn.isEnabled = true
            Toast.makeText(requireContext(), "Name is required", Toast.LENGTH_SHORT).show()
            return
        }

        val updates = mutableMapOf<String, Any>(
            "fullname" to name,
            "age" to age,
            "locationFrom" to locationFrom,
            "bio" to bio,
            "caption" to bio,
            "gender" to gender,
            "interests" to interestsList,
            "destination" to destination,
            "skillLevel" to skillLevel,
            "pacing" to pacing
        )
        
        profileImageUrl?.let { updates["profileImageUrl"] = it }
        
        Log.d("EditProfile", "Saving changes for hiker: $userId")
        // FIXED: Changed "users" to "hikers"
        database.reference.child("hikers").child(userId).updateChildren(updates)
            .addOnSuccessListener {
                Log.d("EditProfile", "Save Successful")
                if (isAdded) {
                    Toast.makeText(requireContext(), "Profile updated!", Toast.LENGTH_SHORT).show()
                    parentFragmentManager.popBackStack()
                }
            }
            .addOnFailureListener {
                Log.e("EditProfile", "Save Failed: ${it.message}")
                if (isAdded) {
                    binding.saveProfileBtn.isEnabled = true
                    Toast.makeText(requireContext(), "Update failed: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            }
    }
}
