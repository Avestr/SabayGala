package com.example.sabaygala.fragments

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.navigation.fragment.findNavController
import com.example.sabaygala.LoginActivity
import com.example.sabaygala.R
import com.example.sabaygala.databinding.FragmentSettingsBinding
import com.example.sabaygala.services.TrackingService
import com.example.sabaygala.ui.BaseFragment
import com.google.firebase.auth.FirebaseAuth

class SettingsFragment : BaseFragment<FragmentSettingsBinding>(FragmentSettingsBinding::inflate) {

    private lateinit var auth: FirebaseAuth

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        auth = FirebaseAuth.getInstance()

        // Setup Toolbar Navigation
        binding.settingsToolbar.setNavigationOnClickListener {
            findNavController().popBackStack()
        }

        binding.btnEditProfileSettings.setOnClickListener {
            findNavController().navigate(R.id.nav_edit_profile)
        }

        binding.btnLogoutSettings.setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle("Log Out")
                .setMessage("Are you sure you want to log out of your SabayGala account? This will stop any active trail tracking session.")
                .setPositiveButton("Log Out") { _, _ ->
                    // Safely stop tracking service if active before signing out
                    try {
                        val stopIntent = Intent(requireContext(), TrackingService::class.java)
                        requireContext().stopService(stopIntent)
                    } catch (e: Exception) {
                        // Service wasn't running or handled gracefully
                    }

                    auth.signOut()
                    val intent = Intent(requireContext(), LoginActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }
}
