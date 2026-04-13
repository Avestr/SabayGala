package com.example.sabaygala.fragments

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.example.sabaygala.R
import com.example.sabaygala.databinding.FragmentSafetyBinding

class SafetyDashboardFragment : Fragment() {

    private var _binding: FragmentSafetyBinding? = null
    private val binding get() = _binding!!

    private data class Hotline(val name: String, val numbers: String, val logoResId: Int)

    private val hotlinesList = listOf(
        Hotline("Command Center", "0968-852-5602", R.drawable.command_center_logo),
        Hotline("MDRRMO", "0998-956-7276\n0917-634-4474", R.drawable.mdrrmo_logo),
        Hotline("PNP Mariveles", "0998-598-5362", R.drawable.pnp_mariveles_logo),
        Hotline("Maritime Mariveles", "0945-248-3587", R.drawable.maritime_mariveles_logo),
        Hotline("FAB Public Security", "0917-850-9759\n0917-580-1896", R.drawable.fab_public_security_logo),
        Hotline("Public Safety Office", "0956-440-9125", R.drawable.public_safety_office),
        Hotline("BFP Mariveles", "0998-482-9095\n0967-256-6657", R.drawable.bfp_mariveles_logo),
        Hotline("Mariveles rescue Medics", "0918-241-2937\n0995-117-2855", R.drawable.mariveles_rescue_medics_logo)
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
        3. Check weather and make a storm plan
        4. Hydrate smart (and plan for heat)
        5. Treat water if you don't know it's safe
        6. Respect wildlife distance rules
        7. Have real navigation, not just a phone
        8. Wear the right footwear and prevent blisters
        9. Guard against ticks and biting insects
        10. If you get lost or injured, don't panic—stay put and signal
    """.trimIndent()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSafetyBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        populateHotlines()
        
        binding.btnSafetyTips.setOnClickListener {
            showSafetyTipsDialog()
        }
    }

    private fun populateHotlines() {
        binding.hotlinesContainer.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())

        for (hotline in hotlinesList) {
            val itemView = inflater.inflate(R.layout.item_hotline, binding.hotlinesContainer, false)
            
            itemView.findViewById<TextView>(R.id.tv_hotline_name).text = hotline.name
            itemView.findViewById<TextView>(R.id.tv_hotline_numbers).text = hotline.numbers
            
            val ivLogo = itemView.findViewById<ImageView>(R.id.iv_hotline_logo)
            ivLogo.setImageResource(hotline.logoResId)
            // Remove tint since these are full-color logos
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

    private fun showSafetyTipsDialog() {
        AlertDialog.Builder(requireContext())
            .setTitle("Journey Safety Measures")
            .setMessage(safetyTips)
            .setPositiveButton("Got it", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
