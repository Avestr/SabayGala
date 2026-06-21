package com.sabaygala.app

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.sabaygala.app.data.TrailDatabase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SignupActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase

    companion object {
        private const val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_signup)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)

        val fullnameInput = findViewById<EditText>(R.id.signup_fullname)
        val emailInput = findViewById<EditText>(R.id.signup_email)
        val phoneInput = findViewById<EditText>(R.id.signup_phone)
        val ageInput = findViewById<EditText>(R.id.signup_age)
        val emergencyNameInput = findViewById<EditText>(R.id.signup_emergency_name)
        val emergencyPhoneInput = findViewById<EditText>(R.id.signup_emergency_phone)
        val locationInput = findViewById<EditText>(R.id.signup_location)
        val passwordInput = findViewById<EditText>(R.id.signup_password)
        val confirmPasswordInput = findViewById<EditText>(R.id.signup_confirm_password)

        val genderSpinner = findViewById<Spinner>(R.id.signup_gender)
        val destinationSpinner = findViewById<Spinner>(R.id.signup_destination)
        val skillLevelSpinner = findViewById<Spinner>(R.id.signup_skill_level)
        val signupBtn = findViewById<Button>(R.id.signup_btn)
        val loginLink = findViewById<android.widget.TextView>(R.id.login_link)

        setupSpinner(genderSpinner, arrayOf("Male", "Female", "Other"))
        loadDestinations(destinationSpinner)
        setupSpinner(skillLevelSpinner, arrayOf("Beginner", "Intermediate", "Advanced"))

        signupBtn.setOnClickListener {
            val fullname = fullnameInput.text.toString().trim()
            val email = emailInput.text.toString().trim()
            val phone = phoneInput.text.toString().trim()
            val ageStr = ageInput.text.toString().trim()
            val emergencyName = emergencyNameInput.text.toString().trim()
            val emergencyPhone = emergencyPhoneInput.text.toString().trim()
            val location = locationInput.text.toString().trim()
            val password = passwordInput.text.toString().trim()
            val confirmPassword = confirmPasswordInput.text.toString().trim()
            val gender = genderSpinner.selectedItem.toString()
            val destination = destinationSpinner.selectedItem?.toString() ?: ""
            val skillLevel = skillLevelSpinner.selectedItem.toString()

            if (fullname.isEmpty() || email.isEmpty() || password.isEmpty() || ageStr.isEmpty() || 
                location.isEmpty() || phone.isEmpty() || emergencyName.isEmpty() || emergencyPhone.isEmpty()) {
                Toast.makeText(this, "Please fill all fields", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val age = ageStr.toIntOrNull() ?: 0
            if (age < 18) {
                Toast.makeText(this, "You must be at least 18 years old.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            if (password != confirmPassword) {
                Toast.makeText(this, "Passwords don't match", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Fixed Node Name: "hikers" to match database structure
            val nodeName = "hikers"

            auth.createUserWithEmailAndPassword(email, password).addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val user = auth.currentUser ?: return@addOnCompleteListener
                    val userId = user.uid

                    val profileUpdates = userProfileChangeRequest { displayName = fullname }
                    user.updateProfile(profileUpdates)

                    val userProfile = mapOf<String, Any>(
                        "fullname" to fullname,
                        "email" to email,
                        "phone" to phone,
                        "age" to age,
                        "gender" to gender,
                        "emergencyContactName" to emergencyName,
                        "emergencyContactPhone" to emergencyPhone,
                        "locationFrom" to location,
                        "destination" to destination,
                        "skillLevel" to skillLevel,
                        "role" to "hiker",
                        "userId" to userId
                    )

                    database.getReference(nodeName).child(userId).setValue(userProfile).addOnCompleteListener { profileTask ->
                        if (profileTask.isSuccessful) {
                            Toast.makeText(this, "Hiker Account Created!", Toast.LENGTH_LONG).show()
                            startActivity(Intent(this, LoginActivity::class.java))
                            finish()
                        }
                    }
                } else {
                    Toast.makeText(this, "Signup failed: ${task.exception?.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

        loginLink.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }
    }

    private fun loadDestinations(spinner: Spinner) {
        lifecycleScope.launch(Dispatchers.IO) {
            val db = TrailDatabase.getDatabase(applicationContext).trailDao()
            val trails = db.getAllTrailsWithNodesAndEdges().filter { it.trail.isValidated }
            val trailNames = trails.map { it.trail.name }.toMutableList()
            if (trailNames.isEmpty()) trailNames.add("Mount Tarak Ridge")
            withContext(Dispatchers.Main) { setupSpinner(spinner, trailNames.toTypedArray()) }
        }
    }

    private fun setupSpinner(spinner: Spinner, items: Array<String>) {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, items)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter
    }
}
