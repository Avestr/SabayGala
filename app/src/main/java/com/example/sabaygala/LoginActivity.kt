package com.example.sabaygala

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.ProgressBar
import android.widget.Toast
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.CustomCredential
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var progressBar: ProgressBar

    // Unified URL format (no trailing slash)
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        auth = FirebaseAuth.getInstance()
        
        // Check if user is already logged in
        if (auth.currentUser != null) {
            checkUserRoleAndNavigate(auth.currentUser!!.uid)
        }

        val emailInput = findViewById<EditText>(R.id.login_email)
        val passwordInput = findViewById<EditText>(R.id.login_password)
        val loginBtn = findViewById<Button>(R.id.login_btn)
        val signupLink = findViewById<TextView>(R.id.signup_link)
        progressBar = findViewById(R.id.login_progress)

        loginBtn.setOnClickListener {
            val email = emailInput.text.toString().trim()
            val password = passwordInput.text.toString().trim()

            if (email.isEmpty() || password.isEmpty()) {
                Toast.makeText(this, "Please enter email and password", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            setLoading(true)
            auth.signInWithEmailAndPassword(email, password).addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val user = auth.currentUser
                    
                    user?.reload()?.addOnCompleteListener { reloadTask ->
                        if (user != null) {
                            if (!user.isEmailVerified) {
                                setLoading(false)
                                showVerificationDialog(user)
                                auth.signOut()
                            } else {
                                checkUserRoleAndNavigate(user.uid)
                            }
                        }
                    }
                } else {
                    setLoading(false)
                    Toast.makeText(this, "Login failed: ${task.exception?.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

        signupLink.setOnClickListener {
            val intent = Intent(this, SignupActivity::class.java)
            startActivity(intent)
        }

        val googleBtn = findViewById<Button>(R.id.google_login_btn)
        googleBtn.setOnClickListener {
            setLoading(true)
            triggerGoogleSignIn()
        }
    }

    private fun triggerGoogleSignIn() {
        val credentialManager = CredentialManager.create(this)

        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(getString(R.string.default_web_client_id))
            .setAutoSelectEnabled(false)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        lifecycleScope.launch {
            try {
                val result = credentialManager.getCredential(this@LoginActivity, request)
                val credential = result.credential

                if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                    val idToken = googleIdTokenCredential.idToken
                    firebaseAuthWithGoogle(idToken)
                } else {
                    setLoading(false)
                    Toast.makeText(this@LoginActivity, "Unexpected credential type", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                setLoading(false)
                Toast.makeText(this@LoginActivity, "Google Sign-In failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setLoading(isLoading: Boolean) {
        progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
        findViewById<View>(R.id.login_btn).isEnabled = !isLoading
        findViewById<View>(R.id.google_login_btn).isEnabled = !isLoading
        findViewById<View>(R.id.login_email).isEnabled = !isLoading
        findViewById<View>(R.id.login_password).isEnabled = !isLoading
    }

    private fun firebaseAuthWithGoogle(idToken: String) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        auth.signInWithCredential(credential).addOnCompleteListener(this) { task ->
            if (task.isSuccessful) {
                val user = auth.currentUser
                if (user != null) {
                    // Check if they have a database profile in hikers node
                    val database = FirebaseDatabase.getInstance(DB_URL).reference
                    database.child("hikers").child(user.uid).get().addOnSuccessListener { userSnap ->
                        if (userSnap.exists()) {
                            // Fully onboarded user, go to main
                            navigateToMain()
                        } else {
                            // New Google user: Redirect to SignupActivity to complete personal information
                            val intent = Intent(this, SignupActivity::class.java).apply {
                                putExtra("IS_GOOGLE_ONBOARDING", true)
                                putExtra("GOOGLE_EMAIL", user.email)
                                putExtra("GOOGLE_NAME", user.displayName)
                                putExtra("GOOGLE_PHOTO", user.photoUrl?.toString())
                            }
                            startActivity(intent)
                            finish()
                        }
                    }.addOnSuccessListener {
                        // Handled above
                    }.addOnFailureListener {
                        setLoading(false)
                        Toast.makeText(this, "Database error. Please try again.", Toast.LENGTH_SHORT).show()
                    }
                }
            } else {
                setLoading(false)
                Toast.makeText(this, "Authentication Failed: ${task.exception?.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun checkUserRoleAndNavigate(userId: String) {
        val database = FirebaseDatabase.getInstance(DB_URL).reference
        
        // 1. Check if user exists in 'admins' node
        database.child("admins").child(userId).get().addOnSuccessListener { adminSnap ->
            if (adminSnap.exists()) {
                navigateToMain()
            } else {
                // 2. Check if user exists in 'hikers' node
                database.child("hikers").child(userId).get().addOnSuccessListener { userSnap ->
                    if (userSnap.exists()) {
                        navigateToMain()
                    } else {
                        // User is logged into Firebase but missing database profile
                        val user = auth.currentUser
                        if (user != null && user.providerData.any { it.providerId == "google.com" }) {
                            // Google user whose onboarding was interrupted: redirect to finish profile
                            val intent = Intent(this@LoginActivity, SignupActivity::class.java).apply {
                                putExtra("IS_GOOGLE_ONBOARDING", true)
                                putExtra("GOOGLE_EMAIL", user.email)
                                putExtra("GOOGLE_NAME", user.displayName)
                                putExtra("GOOGLE_PHOTO", user.photoUrl?.toString())
                            }
                            startActivity(intent)
                            finish()
                        } else {
                            setLoading(false)
                            Toast.makeText(this@LoginActivity, "Account data not found in hikers profile.", Toast.LENGTH_LONG).show()
                            auth.signOut()
                        }
                    }
                }.addOnFailureListener {
                    setLoading(false)
                    Toast.makeText(this@LoginActivity, "Database error: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }.addOnFailureListener { e ->
            setLoading(false)
            Toast.makeText(this@LoginActivity, "Database error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun navigateToMain() {
        val intent = Intent(this, MainActivity::class.java)
        startActivity(intent)
        finish()
    }

    private fun showVerificationDialog(user: FirebaseUser) {
        AlertDialog.Builder(this)
            .setTitle("Email Not Verified")
            .setMessage("Your account is not verified yet. Please check your email (${user.email}) for the verification link.")
            .setPositiveButton("Resend Link") { _, _ ->
                user.sendEmailVerification().addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        Toast.makeText(this, "Verification email sent!", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "Failed to send email: ${task.exception?.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("OK", null)
            .show()
    }
}
