package com.example.sabaygala

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.ProgressBar
import android.widget.Toast
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.database.FirebaseDatabase

class LoginActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var googleSignInClient: GoogleSignInClient
    private lateinit var progressBar: ProgressBar

    // Unified URL format (no trailing slash)
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"

    private val googleSignInLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            try {
                val account = task.getResult(ApiException::class.java)!!
                firebaseAuthWithGoogle(account.idToken!!)
            } catch (e: ApiException) {
                Toast.makeText(this, "Google Sign-In failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        auth = FirebaseAuth.getInstance()
        
        // Check if user is already logged in
        if (auth.currentUser != null) {
            checkUserRoleAndNavigate(auth.currentUser!!.uid)
        }

        // Configure Google Sign-In
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()
        googleSignInClient = GoogleSignIn.getClient(this, gso)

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
                        if (user != null && !user.isEmailVerified) {
                            setLoading(false)
                            showVerificationDialog(user)
                            auth.signOut()
                        } else if (user != null) {
                            checkUserRoleAndNavigate(user.uid)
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
            googleSignInClient.signOut().addOnCompleteListener {
                val signInIntent = googleSignInClient.signInIntent
                googleSignInLauncher.launch(signInIntent)
            }
        }
    }

    private fun setLoading(isLoading: Boolean) {
        progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
        findViewById<Button>(R.id.login_btn).isEnabled = !isLoading
        findViewById<Button>(R.id.google_login_btn).isEnabled = !isLoading
        findViewById<EditText>(R.id.login_email).isEnabled = !isLoading
        findViewById<EditText>(R.id.login_password).isEnabled = !isLoading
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
                            // Automatically create profile for new Google user
                            val userProfile = mapOf(
                                "fullname" to (user.displayName ?: "Google User"),
                                "email" to (user.email ?: ""),
                                "role" to "hiker",
                                "userId" to user.uid,
                                "profileImageUrl" to (user.photoUrl?.toString() ?: "")
                            )
                            database.child("hikers").child(user.uid).setValue(userProfile).addOnCompleteListener { profileTask ->
                                if (profileTask.isSuccessful) {
                                    Toast.makeText(this, "Welcome to SabayGala!", Toast.LENGTH_SHORT).show()
                                    navigateToMain()
                                } else {
                                    setLoading(false)
                                    // Fallback to manual onboarding if auto-creation fails
                                    val intent = Intent(this, SignupActivity::class.java).apply {
                                        putExtra("IS_GOOGLE_ONBOARDING", true)
                                        putExtra("GOOGLE_EMAIL", user.email)
                                    }
                                    startActivity(intent)
                                }
                            }
                        }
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
                // 2. FIXED: Check if user exists in 'hikers' node (was 'users')
                database.child("hikers").child(userId).get().addOnSuccessListener { userSnap ->
                    if (userSnap.exists()) {
                        navigateToMain()
                    } else {
                        setLoading(false)
                        Toast.makeText(this, "Account data not found in hikers profile.", Toast.LENGTH_LONG).show()
                        auth.signOut()
                    }
                }.addOnFailureListener {
                    setLoading(false)
                    Toast.makeText(this, "Database error: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }.addOnFailureListener { e ->
            setLoading(false)
            Toast.makeText(this, "Database error: ${e.message}", Toast.LENGTH_SHORT).show()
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
