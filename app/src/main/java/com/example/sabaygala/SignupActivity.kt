package com.example.sabaygala

import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.TextView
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
import java.util.Calendar
import java.util.Locale

class SignupActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase

    companion object {
        private const val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"
    }

    private var isGoogleOnboarding = false
    private var googlePhotoUrl: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_signup)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)

        val fullnameInput = findViewById<EditText>(R.id.signup_fullname)
        val emailInput = findViewById<EditText>(R.id.signup_email)
        val phoneInput = findViewById<EditText>(R.id.signup_phone)
        val birthdateInput = findViewById<EditText>(R.id.signup_birthdate)
        val emergencyNameInput = findViewById<EditText>(R.id.signup_emergency_name)
        val emergencyPhoneInput = findViewById<EditText>(R.id.signup_emergency_phone)
        val locationInput = findViewById<EditText>(R.id.signup_location)
        val passwordInput = findViewById<EditText>(R.id.signup_password)
        val confirmPasswordInput = findViewById<EditText>(R.id.signup_confirm_password)

        val genderSpinner = findViewById<Spinner>(R.id.signup_gender)
        val destinationSpinner = findViewById<Spinner>(R.id.signup_destination)
        val skillLevelSpinner = findViewById<Spinner>(R.id.signup_skill_level)
        val signupBtn = findViewById<Button>(R.id.signup_btn)
        val loginLink = findViewById<TextView>(R.id.login_link)

        var selectedAge = 0

        birthdateInput.setOnClickListener {
            val calendar = Calendar.getInstance()
            val year = calendar.get(Calendar.YEAR)
            val month = calendar.get(Calendar.MONTH)
            val day = calendar.get(Calendar.DAY_OF_MONTH)

            DatePickerDialog(this, { _, selectedYear, selectedMonth, selectedDay ->
                val date = String.format(Locale.getDefault(), "%d-%02d-%02d", selectedYear, selectedMonth + 1, selectedDay)
                birthdateInput.setText(date)
                selectedAge = calculateAge(selectedYear, selectedMonth, selectedDay)

                if (selectedAge < 18) {
                    birthdateInput.setBackgroundColor(Color.parseColor("#FFEBEE"))
                    birthdateInput.setTextColor(Color.RED)
                    triggerVibrationWarning()
                    Toast.makeText(this, "Warning: You must be at least 18 years old to register.", Toast.LENGTH_LONG).show()
                } else {
                    birthdateInput.setBackgroundColor(Color.WHITE)
                    birthdateInput.setTextColor(Color.BLACK)
                }
            }, year, month, day).show()
        }

        setupSpinner(genderSpinner, arrayOf(getString(R.string.gender_male), getString(R.string.gender_female), getString(R.string.gender_any)))
        loadDestinations(destinationSpinner)
        setupSpinner(skillLevelSpinner, arrayOf(getString(R.string.beginner_label), getString(R.string.intermediate_label), getString(R.string.expert_label)))

        // Check for Google Onboarding Extras
        val intentIsGoogle = intent.getBooleanExtra("IS_GOOGLE_ONBOARDING", false)
        val intentEmail = intent.getStringExtra("GOOGLE_EMAIL")
        val intentName = intent.getStringExtra("GOOGLE_NAME")
        val intentPhoto = intent.getStringExtra("GOOGLE_PHOTO")

        if (intentIsGoogle && intentEmail != null) {
            setupGoogleOnboarding(intentEmail, intentName, intentPhoto)
        }

        signupBtn.setOnClickListener {
            val fullname = fullnameInput.text.toString().trim()
            val email = emailInput.text.toString().trim()
            val phone = phoneInput.text.toString().trim()
            val birthdate = birthdateInput.text.toString().trim()
            val emergencyName = emergencyNameInput.text.toString().trim()
            val emergencyPhone = emergencyPhoneInput.text.toString().trim()
            val location = locationInput.text.toString().trim()
            val password = passwordInput.text.toString().trim()
            val confirmPassword = confirmPasswordInput.text.toString().trim()
            val gender = genderSpinner.selectedItem.toString()
            val destination = destinationSpinner.selectedItem?.toString() ?: ""
            val skillLevel = skillLevelSpinner.selectedItem.toString()

            if (fullname.isEmpty() || email.isEmpty() || password.isEmpty() || birthdate.isEmpty() || 
                location.isEmpty() || phone.isEmpty() || emergencyName.isEmpty() || emergencyPhone.isEmpty()) {
                Toast.makeText(this, getString(R.string.error_fill_all_fields), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (selectedAge < 18) {
                Toast.makeText(this, getString(R.string.error_age_requirement), Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            if (password != confirmPassword) {
                Toast.makeText(this, getString(R.string.error_password_mismatch), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val nodeName = "hikers"

            if (isGoogleOnboarding) {
                // If Google onboarding, the Auth user already exists. We only need to write the hiker record.
                val user = auth.currentUser
                if (user != null) {
                    val userId = user.uid
                    val userProfile = mapOf<String, Any>(
                        "fullname" to fullname,
                        "email" to email,
                        "phone" to phone,
                        "birthdate" to birthdate,
                        "age" to selectedAge,
                        "gender" to gender,
                        "emergencyContactName" to emergencyName,
                        "emergencyContactPhone" to emergencyPhone,
                        "locationFrom" to location,
                        "destination" to destination,
                        "skillLevel" to skillLevel,
                        "role" to "hiker",
                        "userId" to userId,
                        "profileImageUrl" to (googlePhotoUrl ?: "")
                    )
                    database.getReference(nodeName).child(userId).setValue(userProfile).addOnCompleteListener { profileTask ->
                        if (profileTask.isSuccessful) {
                            Toast.makeText(this, getString(R.string.msg_google_profile_completed), Toast.LENGTH_LONG).show()
                            val intent = Intent(this, MainActivity::class.java)
                            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                            startActivity(intent)
                            finish()
                        }
                    }
                } else {
                    Toast.makeText(this, "Authentication session lost. Please login again.", Toast.LENGTH_SHORT).show()
                }
            } else {
                // Standard Signup Flow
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
                            "birthdate" to birthdate,
                            "age" to selectedAge,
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
                                Toast.makeText(this, getString(R.string.msg_hiker_account_created), Toast.LENGTH_SHORT).show()
                                startActivity(Intent(this, LoginActivity::class.java))
                                finish()
                            }
                        }
                    } else {
                        Toast.makeText(this, getString(R.string.error_signup_failed_format, task.exception?.message), Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        loginLink.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }
    }

    private fun setupGoogleOnboarding(email: String, name: String?, photo: String?) {
        isGoogleOnboarding = true
        googlePhotoUrl = photo

        val titleText = findViewById<TextView>(R.id.signup_title_text)
        titleText.text = "Complete Your Profile"
        
        val signupBtn = findViewById<Button>(R.id.signup_btn)
        signupBtn.text = "Complete Profile"
        
        val emailInput = findViewById<EditText>(R.id.signup_email)
        emailInput.setText(email)
        emailInput.isEnabled = false
        
        val fullnameInput = findViewById<EditText>(R.id.signup_fullname)
        fullnameInput.setText(name ?: "")
        
        val passwordInput = findViewById<EditText>(R.id.signup_password)
        passwordInput.setText("google_authenticated")
        passwordInput.visibility = View.GONE
        findViewById<TextView>(R.id.label_password).visibility = View.GONE

        val confirmPasswordInput = findViewById<EditText>(R.id.signup_confirm_password)
        confirmPasswordInput.setText("google_authenticated")
        confirmPasswordInput.visibility = View.GONE
        findViewById<TextView>(R.id.label_confirm_password).visibility = View.GONE
        
        findViewById<TextView>(R.id.login_link).visibility = View.GONE
    }

    private fun calculateAge(year: Int, month: Int, day: Int): Int {
        val dob = Calendar.getInstance()
        dob.set(year, month, day)
        val today = Calendar.getInstance()
        var age = today.get(Calendar.YEAR) - dob.get(Calendar.YEAR)
        if (today.get(Calendar.DAY_OF_YEAR) < dob.get(Calendar.DAY_OF_YEAR)) {
            age--
        }
        return age
    }

    private fun triggerVibrationWarning() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vibratorManager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(VIBRATOR_SERVICE) as? Vibrator
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator?.vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(400)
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
