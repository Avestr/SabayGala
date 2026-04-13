package com.example.sabaygala

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.sabaygala.data.TrailDatabase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SignupActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_signup)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)

        val fullnameInput = findViewById<EditText>(R.id.signup_fullname)
        val emailInput = findViewById<EditText>(R.id.signup_email)
        val ageInput = findViewById<EditText>(R.id.signup_age)
        val locationInput = findViewById<EditText>(R.id.signup_location)
        val passwordInput = findViewById<EditText>(R.id.signup_password)
        val confirmPasswordInput = findViewById<EditText>(R.id.signup_confirm_password)

        val genderSpinner = findViewById<Spinner>(R.id.signup_gender)
        val destinationSpinner = findViewById<Spinner>(R.id.signup_destination)
        val skillLevelSpinner = findViewById<Spinner>(R.id.signup_skill_level)
        val signupBtn = findViewById<Button>(R.id.signup_btn)
        val loginLink = findViewById<android.widget.TextView>(R.id.login_link)

        // Setup Spinners
        setupSpinner(genderSpinner, arrayOf("Male", "Female", "Other"))
        loadDestinations(destinationSpinner)
        setupSpinner(skillLevelSpinner, arrayOf("Beginner", "Intermediate", "Advanced"))

        signupBtn.setOnClickListener {
            val fullname = fullnameInput.text.toString().trim()
            val email = emailInput.text.toString().trim()
            val age = ageInput.text.toString().trim()
            val location = locationInput.text.toString().trim()
            val password = passwordInput.text.toString().trim()
            val confirmPassword = confirmPasswordInput.text.toString().trim()
            val gender = genderSpinner.selectedItem.toString()
            val destination = destinationSpinner.selectedItem?.toString() ?: ""
            val skillLevel = skillLevelSpinner.selectedItem.toString()

            if (fullname.isEmpty() || email.isEmpty() || password.isEmpty() || age.isEmpty() || location.isEmpty()) {
                Toast.makeText(this, "Please fill all fields", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (password != confirmPassword) {
                Toast.makeText(this, "Passwords don't match", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (password.length < 6) {
                Toast.makeText(this, "Password must be at least 6 characters", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Create Firebase account
            auth.createUserWithEmailAndPassword(email, password).addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val user = auth.currentUser ?: return@addOnCompleteListener
                    val userId = user.uid

                    // Update Firebase Auth Profile Name immediately
                    val profileUpdates = userProfileChangeRequest {
                        displayName = fullname
                    }
                    user.updateProfile(profileUpdates)

                    // Save user profile to Realtime Database
                    val userProfile = mapOf(
                        "fullname" to fullname,
                        "email" to email,
                        "age" to age,
                        "gender" to gender,
                        "locationFrom" to location,
                        "destination" to destination,
                        "skillLevel" to skillLevel,
                        "caption" to "Nature lover 🌿",
                        "userId" to userId
                    )

                    database.getReference("users").child(userId).setValue(userProfile).addOnCompleteListener { profileTask ->
                        if (profileTask.isSuccessful) {
                            Toast.makeText(this, "Account created successfully!", Toast.LENGTH_SHORT).show()
                            val intent = Intent(this, MainActivity::class.java)
                            startActivity(intent)
                            finish()
                        } else {
                            Toast.makeText(this, "Error saving profile to database", Toast.LENGTH_SHORT).show()
                        }
                    }
                } else {
                    Toast.makeText(this, "Signup failed: ${task.exception?.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

        loginLink.setOnClickListener {
            val intent = Intent(this, LoginActivity::class.java)
            startActivity(intent)
            finish()
        }
    }

    private fun loadDestinations(spinner: Spinner) {
        lifecycleScope.launch(Dispatchers.IO) {
            val db = TrailDatabase.getDatabase(applicationContext).trailDao()
            val trails = db.getAllTrailsWithNodesAndEdges()
            val trailNames = trails.map { it.trail.name }.toMutableList()
            if (trailNames.isEmpty()) {
                trailNames.add("Mount Tarak Ridge")
            }
            withContext(Dispatchers.Main) {
                setupSpinner(spinner, trailNames.toTypedArray())
            }
        }
    }

    private fun setupSpinner(spinner: Spinner, items: Array<String>) {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, items)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter
    }
}
