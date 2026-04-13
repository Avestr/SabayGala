package com.example.sabaygala.fragments

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.sabaygala.R
import com.example.sabaygala.data.TrailDatabase
import com.example.sabaygala.databinding.FragmentEditProfileBinding
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.*

class EditProfileFragment : Fragment() {

    private var _binding: FragmentEditProfileBinding? = null
    private val binding get() = _binding!!
    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase
    private lateinit var storage: FirebaseStorage
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/"
    private val STORAGE_BUCKET = "gs://sabaygala.firebasestorage.app"

    private var selectedImageUri: Uri? = null
    private var currentProfileImageUrl: String? = null

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            selectedImageUri = it
            binding.editProfileImage.setImageURI(it)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEditProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)
        storage = FirebaseStorage.getInstance(STORAGE_BUCKET)

        setupSpinners()
        loadCurrentData()

        binding.btnChangePhoto.setOnClickListener {
            pickImage.launch("image/*")
        }

        binding.saveProfileBtn.setOnClickListener {
            if (selectedImageUri != null) {
                uploadImageAndSaveProfile()
            } else {
                saveProfileChanges(currentProfileImageUrl)
            }
        }

        binding.cancelEditBtn.setOnClickListener {
            parentFragmentManager.popBackStack()
        }
    }

    private fun setupSpinners() {
        lifecycleScope.launch(Dispatchers.IO) {
            val db = TrailDatabase.getDatabase(requireContext()).trailDao()
            val trails = db.getAllTrailsWithNodesAndEdges()
            val trailNames = trails.map { it.trail.name }.toMutableList()
            if (trailNames.isEmpty()) trailNames.add("Mount Tarak Ridge")

            withContext(Dispatchers.Main) {
                if (_binding == null) return@withContext
                val destAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, trailNames)
                destAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                binding.editDestination.adapter = destAdapter
                loadCurrentData()
            }
        }

        val skills = arrayOf("Beginner", "Intermediate", "Advanced", "Expert")
        val skillAdapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, skills)
        skillAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.editSkill.adapter = skillAdapter
    }

    private fun loadCurrentData() {
        val userId = auth.currentUser?.uid ?: return
        database.reference.child("users").child(userId).get().addOnSuccessListener { snapshot ->
            if (!isAdded || _binding == null) return@addOnSuccessListener
            
            val name = snapshot.child("fullname").value?.toString() 
                ?: snapshot.child("fullName").value?.toString() 
                ?: ""
            binding.editName.setText(name)
            binding.editAge.setText(snapshot.child("age").value?.toString() ?: "")
            binding.editLocationFrom.setText(snapshot.child("locationFrom").value?.toString() ?: "")
            binding.editBio.setText(snapshot.child("caption").value?.toString() ?: snapshot.child("bio").value?.toString() ?: "")

            currentProfileImageUrl = snapshot.child("profileImageUrl").value?.toString()
            if (!currentProfileImageUrl.isNullOrEmpty()) {
                Glide.with(this).load(currentProfileImageUrl).into(binding.editProfileImage)
            }

            val currentDest = snapshot.child("destination").value?.toString() ?: ""
            val currentSkill = snapshot.child("skillLevel").value?.toString() ?: ""

            val destAdapter = binding.editDestination.adapter as? ArrayAdapter<String>
            if (destAdapter != null) {
                for (i in 0 until destAdapter.count) {
                    if (destAdapter.getItem(i) == currentDest) {
                        binding.editDestination.setSelection(i)
                        break
                    }
                }
            }
            
            val skills = arrayOf("Beginner", "Intermediate", "Advanced", "Expert")
            val skillIndex = skills.indexOf(currentSkill)
            if (skillIndex >= 0) binding.editSkill.setSelection(skillIndex)
        }
    }

    private fun uploadImageAndSaveProfile() {
        val userId = auth.currentUser?.uid ?: return
        val imageUri = selectedImageUri ?: return
        
        val ref = storage.reference.child("profile_images/${userId}.jpg")
        Toast.makeText(requireContext(), "Uploading photo...", Toast.LENGTH_SHORT).show()
        
        val uploadTask = ref.putFile(imageUri)
        uploadTask.continueWithTask { task ->
            if (!task.isSuccessful) {
                task.exception?.let { throw it }
            }
            ref.downloadUrl
        }.addOnCompleteListener { task ->
            if (task.isSuccessful) {
                val downloadUri = task.result
                saveProfileChanges(downloadUri.toString())
            } else {
                Toast.makeText(requireContext(), "Photo upload failed: ${task.exception?.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun saveProfileChanges(profileImageUrl: String?) {
        val userId = auth.currentUser?.uid ?: return
        val name = binding.editName.text.toString().trim()
        val age = binding.editAge.text.toString().trim()
        val locationFrom = binding.editLocationFrom.text.toString().trim()
        val bio = binding.editBio.text.toString().trim()
        val destination = binding.editDestination.selectedItem?.toString() ?: ""
        val skillLevel = binding.editSkill.selectedItem?.toString() ?: ""

        if (name.isEmpty()) {
            Toast.makeText(requireContext(), "Name is required", Toast.LENGTH_SHORT).show()
            return
        }

        val updates = mutableMapOf<String, Any>(
            "fullname" to name,
            "age" to age,
            "locationFrom" to locationFrom,
            "caption" to bio,
            "bio" to bio,
            "destination" to destination,
            "skillLevel" to skillLevel
        )
        
        profileImageUrl?.let { updates["profileImageUrl"] = it }
        
        database.reference.child("users").child(userId).updateChildren(updates)
            .addOnSuccessListener {
                if (isAdded) {
                    Toast.makeText(requireContext(), "Profile updated!", Toast.LENGTH_SHORT).show()
                    parentFragmentManager.popBackStack()
                }
            }
            .addOnFailureListener {
                Toast.makeText(requireContext(), "Update failed", Toast.LENGTH_SHORT).show()
            }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
