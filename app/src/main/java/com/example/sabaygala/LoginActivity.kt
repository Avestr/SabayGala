package com.example.sabaygala

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.ProgressBar
import android.widget.Toast
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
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
import timber.log.Timber
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException

class LoginActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var progressBar: ProgressBar

    // Unified URL format (no trailing slash)
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        auth = FirebaseAuth.getInstance()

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
                        if (!user.isEmailVerified) {
                            setLoading(false)
                            showVerificationDialog(user)
                            auth.signOut()
                        } else {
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

        val forgotPasswordLink = findViewById<TextView>(R.id.forgot_password_link)
        forgotPasswordLink.setOnClickListener {
            showForgotPasswordDialog()
        }

        val googleBtn = findViewById<Button>(R.id.google_login_btn)
        googleBtn.setOnClickListener {
            setLoading(true)
            triggerGoogleSignIn()
        }
    }

    @Suppress("DEPRECATION")
    private val googleSignInLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        setLoading(false)
        if (result.resultCode == RESULT_OK) {
            val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
            try {
                val account = task.getResult(ApiException::class.java)
                val idToken = account.idToken

                if (idToken != null) {
                    setLoading(true)
                    firebaseAuthWithGoogle(idToken)
                } else {
                    showErrorDialog("Google Sign-In Error", "Missing ID token. Please verify your Web Client ID in Firebase.")
                }
            } catch (e: ApiException) {
                Timber.e(e, "Google Sign-In ApiException status code: ${e.statusCode}")
                val tip = if (e.statusCode == 10) " (Developer Error: Ensure your debug SHA-1 fingerprint is added to Firebase Console)" else ""
                showErrorDialog("Google Sign-In Error", "Code ${e.statusCode}${tip}: ${e.message}")
            }
        } else {
            Timber.d("Google Sign-In canceled or result code: ${result.resultCode}")
        }
    }

    @Suppress("DEPRECATION")
    private fun launchStandardGoogleSignIn() {
        try {
            val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(getString(R.string.default_web_client_id))
                .requestEmail()
                .build()
            val googleSignInClient = GoogleSignIn.getClient(this, gso)
            googleSignInLauncher.launch(googleSignInClient.signInIntent)
        } catch (e: Exception) {
            setLoading(false)
            Toast.makeText(this, "Google Sign-In error: ${e.message}", Toast.LENGTH_SHORT).show()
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
                    launchStandardGoogleSignIn()
                }
            } catch (e: Exception) {
                Timber.d("Credential Manager One Tap failed (${e.message}), falling back to GoogleSignInClient")
                launchStandardGoogleSignIn()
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
        try {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            auth.signInWithCredential(credential).addOnCompleteListener(this) { task ->
                try {
                    if (task.isSuccessful) {
                        val user = auth.currentUser
                        if (user != null) {
                            Timber.d("Google auth successful for: ${user.email}")
                            
                            val database = FirebaseDatabase.getInstance(DB_URL).reference
                            val profileCheck = database.child("hikers").child(user.uid).get()
                            
                            profileCheck.addOnSuccessListener { userSnap ->
                                Timber.d("Profile check completed. Exists: ${userSnap.exists()}")
                                
                                if (userSnap.exists()) {
                                    Timber.d("Returning user, navigating to MainActivity")
                                    navigateToMain()
                                } else {
                                    Timber.d("New user, redirecting to account creation form")
                                    setLoading(false)
                                    
                                    val intent = Intent(this, SignupActivity::class.java).apply {
                                        putExtra("IS_GOOGLE_ONBOARDING", true)
                                        putExtra("GOOGLE_EMAIL", user.email ?: "")
                                        putExtra("GOOGLE_NAME", user.displayName ?: "")
                                        putExtra("GOOGLE_PHOTO", user.photoUrl?.toString())
                                    }
                                    startActivity(intent)
                                    finish()
                                }
                            }.addOnFailureListener { e ->
                                Timber.e(e, "Database error during profile check")
                                setLoading(false)
                                showErrorDialog("Database Error", "Failed to check profile: ${e.message}")
                            }
                        }
                    } else {
                        Timber.e(task.exception, "Firebase auth failed")
                        setLoading(false)
                        showErrorDialog("Auth Error", "Authentication failed: ${task.exception?.message}")
                    }
                } finally {
                    // Let async callbacks handle resetting loading when network operations complete
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Exception in firebaseAuthWithGoogle")
            setLoading(false)
            showErrorDialog("Error", "An unexpected error occurred: ${e.message}")
        }
    }

    private fun showErrorDialog(title: String, message: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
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

    private fun showForgotPasswordDialog() {
        val emailInput = findViewById<EditText>(R.id.login_email)
        val currentEmail = emailInput.text.toString().trim()

        val builder = AlertDialog.Builder(this)
        builder.setTitle(getString(R.string.reset_password_title))
        builder.setMessage(getString(R.string.reset_password_msg))

        val input = EditText(this)
        input.inputType = InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        input.hint = getString(R.string.hint_email)
        if (currentEmail.isNotEmpty()) {
            input.setText(currentEmail)
        }

        val container = FrameLayout(this)
        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        val marginPixels = (20 * resources.displayMetrics.density).toInt()
        params.leftMargin = marginPixels
        params.rightMargin = marginPixels
        input.layoutParams = params
        container.addView(input)
        builder.setView(container)

        builder.setPositiveButton(getString(R.string.btn_send_reset_link)) { _, _ ->
            val email = input.text.toString().trim()
            if (email.isEmpty()) {
                Toast.makeText(this, "Please enter your email address", Toast.LENGTH_SHORT).show()
                return@setPositiveButton
            }

            setLoading(true)
            auth.sendPasswordResetEmail(email).addOnCompleteListener { task ->
                setLoading(false)
                if (task.isSuccessful) {
                    AlertDialog.Builder(this)
                        .setTitle("Email Sent")
                        .setMessage("Password reset email sent to $email. Please check your inbox or spam folder.")
                        .setPositiveButton("OK", null)
                        .show()
                } else {
                    showErrorDialog("Reset Failed", "Failed to send reset email: ${task.exception?.message}")
                }
            }
        }
        builder.setNegativeButton("Cancel", null)
        builder.show()
    }
}
