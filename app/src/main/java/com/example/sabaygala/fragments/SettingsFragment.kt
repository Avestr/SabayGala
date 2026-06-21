package com.sabaygala.app.fragments

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.navigation.fragment.findNavController
import com.sabaygala.app.LoginActivity
import com.sabaygala.app.R
import com.sabaygala.app.databinding.FragmentSettingsBinding
import com.sabaygala.app.ui.BaseFragment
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
            auth.signOut()
            val intent = Intent(requireContext(), LoginActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
        }
    }
}
