package com.example.sabaygala

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.sabaygala.databinding.ActivityMainBinding
import com.example.sabaygala.fragments.*
import com.google.firebase.auth.FirebaseAuth

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.bottomNav.itemIconTintList = null // removes tint, shows original drawable colors

        // Default: Load Map logic (Center icon is now nav_map)
        if (savedInstanceState == null) {
            navigateToMap(null)
        }

        binding.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    supportFragmentManager.beginTransaction()
                        .replace(R.id.fragment_container, HomeFragment())
                        .commit()
                    true
                }
                R.id.nav_matching -> {
                    if (FirebaseAuth.getInstance().currentUser != null) {
                        supportFragmentManager.beginTransaction()
                            .replace(R.id.fragment_container, MatchingFragment())
                            .commit()
                    } else {
                        startActivity(Intent(this, LoginActivity::class.java))
                    }
                    true
                }
                R.id.nav_map -> {
                    navigateToMap(null)
                    true
                }
                R.id.nav_dashboard -> {
                    supportFragmentManager.beginTransaction()
                        .replace(R.id.fragment_container, DashboardFragment())
                        .commit()
                    true
                }
                R.id.nav_safety -> {
                    supportFragmentManager.beginTransaction()
                        .replace(R.id.fragment_container, SafetyDashboardFragment())
                        .commit()
                    true
                }
                else -> false
            }
        }
    }

    /**
     * Navigates to the Map tab and optionally focuses on a specific trail.
     */
    fun navigateToMap(trailId: String?) {
        val bundle = Bundle().apply {
            putString("trailId", trailId)
        }
        val mapFragment = MapFragment().apply {
            arguments = bundle
        }

        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_container, mapFragment)
            .commit()

        // Update Bottom Nav selection without re-triggering the listener
        if (binding.bottomNav.selectedItemId != R.id.nav_map) {
            binding.bottomNav.post {
                binding.bottomNav.setOnItemSelectedListener(null)
                binding.bottomNav.selectedItemId = R.id.nav_map
                reattachBottomNavListener()
            }
        }
    }

    private fun reattachBottomNavListener() {
        binding.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> {
                    supportFragmentManager.beginTransaction().replace(R.id.fragment_container, HomeFragment()).commit()
                    true
                }
                R.id.nav_matching -> {
                    if (FirebaseAuth.getInstance().currentUser != null) {
                        supportFragmentManager.beginTransaction().replace(R.id.fragment_container, MatchingFragment()).commit()
                    } else {
                        startActivity(Intent(this, LoginActivity::class.java))
                    }
                    true
                }
                R.id.nav_map -> {
                    navigateToMap(null)
                    true
                }
                R.id.nav_dashboard -> {
                    supportFragmentManager.beginTransaction().replace(R.id.fragment_container, DashboardFragment()).commit()
                    true
                }
                R.id.nav_safety -> {
                    supportFragmentManager.beginTransaction().replace(R.id.fragment_container, SafetyDashboardFragment()).commit()
                    true
                }
                else -> false
            }
        }
    }
}
