package com.example.sabaygala.fragments

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.example.sabaygala.R
import com.example.sabaygala.databinding.FragmentSafetyDashboardBinding
import com.example.sabaygala.ui.BaseFragment
import com.google.android.material.tabs.TabLayout
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener

class SafetyDashboardFragment : BaseFragment<FragmentSafetyDashboardBinding>(FragmentSafetyDashboardBinding::inflate) {

    private data class Hotline(val name: String, val numbers: String, val logoResId: Int)

    private val hotlinesList = mutableListOf(
        Hotline("Bataan PDRRMO (Provincial)", "0920-949-8478\n(047) 237-2330", R.drawable.mdrrmo_logo),
        Hotline("Command Center", "0968-852-5602", R.drawable.command_center_logo),
        Hotline("MDRRMO Mariveles", "0998-956-7276\n0917-634-4474", R.drawable.mdrrmo_logo),
        Hotline("PNP Mariveles", "0998-598-5362", R.drawable.pnp_mariveles_logo),
        Hotline("Philippine Coast Guard Bataan", "0917-842-6292", R.drawable.maritime_mariveles_logo),
        Hotline("Red Cross Bataan Chapter", "(047) 237-3238", R.drawable.command_center_logo),
        Hotline("Maritime Mariveles", "0945-248-3587", R.drawable.maritime_mariveles_logo),
        Hotline("FAB Public Security", "0917-850-9759\n0917-580-1896", R.drawable.fab_public_security_logo),
        Hotline("Public Safety Office", "0956-440-9125", R.drawable.public_safety_office),
        Hotline("BFP Mariveles (Fire Dept)", "0998-482-9095\n0967-256-6657", R.drawable.bfp_mariveles_logo),
        Hotline("Mariveles Rescue Medics", "0918-241-2937\n0995-117-2855", R.drawable.mariveles_rescue_medics_logo)
    )

    private val safetyTips = """
        1. Share a trip plan with a trusted contact
        2. Pack the Ten Essentials:
           • Navigation
           • Headlamp
           • Sun protection
           • First aid
           • Knife
           • Fire
           • Shelter
           • Extra food
           • Extra water
           • Extra clothes
        3. Hydrate smart (and plan for heat)
        4. Treat water if you don't know it's safe
        5. Respect wildlife distance rules
        6. Have real navigation, not just a phone
        7. Wear the right footwear and prevent blisters
        8. Guard against ticks and biting insects
        9. If you get lost or injured, don't panic—stay put and signal
    """.trimIndent()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        setupTabs()
        loadCustomHotlines()
        populateHotlines(hotlinesList)

        binding.btnSafetyTips.setOnClickListener {
            showSafetyTipsDialog()
        }

        binding.fabAddHotline.setOnClickListener {
            showAddCustomContactDialog()
        }
    }

    private fun setupTabs() {
        binding.safetyTabLayout.removeAllTabs()
        binding.safetyTabLayout.addTab(binding.safetyTabLayout.newTab().setText("Emergency Hotlines"))
        binding.safetyTabLayout.addTab(binding.safetyTabLayout.newTab().setText("Assigned Responders"))

        binding.safetyTabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                when (tab?.position) {
                    0 -> {
                        loadCustomHotlines()
                        populateHotlines(hotlinesList)
                        binding.fabAddHotline.visibility = View.VISIBLE
                    }
                    1 -> {
                        loadFirebaseResponders()
                        binding.fabAddHotline.visibility = View.GONE
                    }
                }
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })
    }

    private fun populateHotlines(list: List<Hotline>) {
        binding.hotlinesContainer.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())

        if (list.isEmpty()) {
            val emptyView = TextView(requireContext()).apply {
                text = "No custom contacts added yet."
                setTextColor(resources.getColor(R.color.gray, null))
                setPadding(16, 32, 16, 32)
                textAlignment = View.TEXT_ALIGNMENT_CENTER
            }
            binding.hotlinesContainer.addView(emptyView)
            return
        }

        for (hotline in list) {
            val itemView = inflater.inflate(R.layout.item_hotline, binding.hotlinesContainer, false)
            
            itemView.findViewById<TextView>(R.id.tv_hotline_name).text = hotline.name
            itemView.findViewById<TextView>(R.id.tv_hotline_numbers).text = hotline.numbers
            
            val ivLogo = itemView.findViewById<ImageView>(R.id.iv_hotline_logo)
            ivLogo.setImageResource(hotline.logoResId)
            ivLogo.imageTintList = null

            itemView.setOnClickListener {
                val numberToDial = hotline.numbers.split("\n")[0].replace("-", "").trim()
                val dialIntent = Intent(Intent.ACTION_DIAL)
                dialIntent.data = Uri.parse("tel:$numberToDial")
                startActivity(dialIntent)
            }

            binding.hotlinesContainer.addView(itemView)
        }
    }

    private fun loadFirebaseResponders() {
        binding.hotlinesContainer.removeAllViews()
        val loadingView = TextView(requireContext()).apply {
            text = "Loading assigned responders from admin..."
            setTextColor(resources.getColor(R.color.forest_green, null))
            setPadding(16, 32, 16, 32)
            textAlignment = View.TEXT_ALIGNMENT_CENTER
        }
        binding.hotlinesContainer.addView(loadingView)

        val firebaseDb = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/").reference
        firebaseDb.child("responders").addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded || _binding == null) return
                binding.hotlinesContainer.removeAllViews()
                
                if (!snapshot.exists() || !snapshot.hasChildren()) {
                    val emptyView = TextView(requireContext()).apply {
                        text = "No assigned responders currently registered in admin."
                        setTextColor(resources.getColor(R.color.gray, null))
                        setPadding(16, 32, 16, 32)
                        textAlignment = View.TEXT_ALIGNMENT_CENTER
                    }
                    binding.hotlinesContainer.addView(emptyView)
                    return
                }

                val inflater = LayoutInflater.from(requireContext())
                for (child in snapshot.children) {
                    val name = child.child("name").value?.toString() 
                        ?: child.child("responderName").value?.toString() 
                        ?: "Responder"
                    val phone = child.child("phoneNumber").value?.toString()
                        ?: child.child("phone").value?.toString()
                        ?: child.child("number").value?.toString()
                        ?: "N/A"
                    val trail = child.child("trail").value?.toString()
                        ?: child.child("destinedArea").value?.toString()
                        ?: "Bataan Area"
                    val status = child.child("status").value?.toString() 
                        ?: child.child("availability").value?.toString()
                        ?: "Available"

                    val itemView = inflater.inflate(R.layout.item_hotline, binding.hotlinesContainer, false)
                    itemView.findViewById<TextView>(R.id.tv_hotline_name).text = "$name ($trail)"
                    itemView.findViewById<TextView>(R.id.tv_hotline_numbers).text = "📱 $phone\nStatus: $status"
                    
                    val ivLogo = itemView.findViewById<ImageView>(R.id.iv_hotline_logo)
                    ivLogo.setImageResource(R.drawable.ic_hiker_buddy)

                    itemView.setOnClickListener {
                        val dialIntent = Intent(Intent.ACTION_DIAL)
                        dialIntent.data = Uri.parse("tel:${phone.replace("-", "").trim()}")
                        startActivity(dialIntent)
                    }

                    binding.hotlinesContainer.addView(itemView)
                }
            }

            override fun onCancelled(error: DatabaseError) {
                if (!isAdded || _binding == null) return
                binding.hotlinesContainer.removeAllViews()
                val errorView = TextView(requireContext()).apply {
                    text = "Failed to load responders: ${error.message}"
                    setTextColor(resources.getColor(android.R.color.holo_red_dark, null))
                    setPadding(16, 32, 16, 32)
                    textAlignment = View.TEXT_ALIGNMENT_CENTER
                }
                binding.hotlinesContainer.addView(errorView)
            }
        })
    }

    private fun showAddCustomContactDialog() {
        val context = requireContext()
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }

        val etName = EditText(context).apply { hint = "Contact / Agency Name" }
        val etPhone = EditText(context).apply { 
            hint = "Phone Number"
            inputType = InputType.TYPE_CLASS_PHONE
        }

        layout.addView(etName)
        layout.addView(etPhone)

        AlertDialog.Builder(context)
            .setTitle("Add Emergency Contact")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                val name = etName.text.toString().trim()
                val phone = etPhone.text.toString().trim()
                if (name.isNotEmpty() && phone.isNotEmpty()) {
                    saveCustomHotline(name, phone)
                    loadCustomHotlines()
                    if (binding.safetyTabLayout.selectedTabPosition == 0) {
                        populateHotlines(hotlinesList)
                    }
                    Toast.makeText(context, "Contact added successfully", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Name and Phone are required", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun saveCustomHotline(name: String, phone: String) {
        val prefs = requireContext().getSharedPreferences("custom_hotlines", Context.MODE_PRIVATE)
        val count = prefs.getInt("count", 0)
        prefs.edit().apply {
            putString("name_$count", name)
            putString("phone_$count", phone)
            putInt("count", count + 1)
            apply()
        }
        hotlinesList.add(Hotline(name, phone, R.drawable.ic_shield_24dp))
    }

    private fun loadCustomHotlines() {
        val prefs = requireContext().getSharedPreferences("custom_hotlines", Context.MODE_PRIVATE)
        val count = prefs.getInt("count", 0)
        for (i in 0 until count) {
            val name = prefs.getString("name_$i", null)
            val phone = prefs.getString("phone_$i", null)
            if (name != null && phone != null) {
                val exists = hotlinesList.any { it.name == name && it.numbers == phone }
                if (!exists) {
                    hotlinesList.add(Hotline(name, phone, R.drawable.ic_shield_24dp))
                }
            }
        }
    }

    private fun showSafetyTipsDialog() {
        AlertDialog.Builder(requireContext())
            .setTitle("Journey Safety Measures")
            .setMessage(safetyTips)
            .setPositiveButton("Got it", null)
            .show()
    }
}
