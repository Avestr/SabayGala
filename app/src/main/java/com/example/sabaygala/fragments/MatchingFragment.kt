package com.example.sabaygala.fragments

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.bumptech.glide.Glide
import com.example.sabaygala.ChatActivity
import com.example.sabaygala.R
import com.example.sabaygala.algorithms.HikerProfile
import com.example.sabaygala.algorithms.KNNMatcher
import com.example.sabaygala.databinding.FragmentMatchingBinding
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*

class MatchingFragment : Fragment() {

    private var _binding: FragmentMatchingBinding? = null
    private val binding get() = _binding!!
    
    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase
    private var currentUserId = ""
    private var currentUserProfile: HikerProfile? = null

    private var matchedUsers = mutableListOf<HikerProfile>()
    private var currentMatchIndex = 0
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/"

    private val knnMatcher = KNNMatcher()

    // Filters
    private var filterDestination: String? = null
    private var filterGender: String? = null
    private var filterAge: Int? = null
    private var filterCity: String? = null
    private var filterSkill: String? = null
    private var filterPace: String? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMatchingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)
        currentUserId = auth.currentUser?.uid ?: ""

        setClickListeners()

        loadCurrentUserData {
            loadMatchingHikers()
        }
    }

    private fun setClickListeners() {
        binding.passBtn.setOnClickListener {
            currentMatchIndex++
            displayNextMatch()
        }

        binding.likeBtn.setOnClickListener {
            if (currentMatchIndex < matchedUsers.size) {
                val hiker = matchedUsers[currentMatchIndex]
                saveLike(hiker.userId, hiker.fullname)
            }
        }

        binding.btnMessage.setOnClickListener {
            if (currentMatchIndex < matchedUsers.size) {
                val hiker = matchedUsers[currentMatchIndex]
                val intent = Intent(requireContext(), ChatActivity::class.java).apply {
                    putExtra("otherUserId", hiker.userId)
                    putExtra("otherUserName", hiker.fullname)
                }
                startActivity(intent)
            }
        }

        binding.filterBtn.setOnClickListener {
            showFilterBottomSheet()
        }
    }

    private fun showFilterBottomSheet() {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_sheet_filter, null)
        
        val destEt = view.findViewById<EditText>(R.id.filter_destination_et)
        val genderGroup = view.findViewById<ChipGroup>(R.id.gender_filter_group)
        val ageEt = view.findViewById<EditText>(R.id.filter_age_et)
        val cityEt = view.findViewById<EditText>(R.id.filter_city_et)
        val skillGroup = view.findViewById<ChipGroup>(R.id.skill_filter_group)
        val paceGroup = view.findViewById<ChipGroup>(R.id.pace_filter_group)
        val applyBtn = view.findViewById<Button>(R.id.apply_filter_btn)

        // Pre-fill current filters
        filterDestination?.let { destEt.setText(it) }
        filterAge?.let { ageEt.setText(it.toString()) }
        filterCity?.let { cityEt.setText(it) }

        applyBtn.setOnClickListener {
            filterDestination = destEt.text.toString().takeIf { it.isNotBlank() }
            
            val selectedGenderId = genderGroup.checkedChipId
            filterGender = if (selectedGenderId != -1) {
                val chip = view.findViewById<Chip>(selectedGenderId)
                if (chip.text == "Any") null else chip.text.toString()
            } else null
            
            filterAge = ageEt.text.toString().toIntOrNull()
            filterCity = cityEt.text.toString().takeIf { it.isNotBlank() }
            
            val selectedSkillId = skillGroup.checkedChipId
            filterSkill = if (selectedSkillId != -1) view.findViewById<Chip>(selectedSkillId).text.toString() else null
            
            val selectedPaceId = paceGroup.checkedChipId
            filterPace = if (selectedPaceId != -1) view.findViewById<Chip>(selectedPaceId).text.toString() else null
            
            currentMatchIndex = 0
            loadMatchingHikers()
            dialog.dismiss()
        }

        dialog.setContentView(view)
        dialog.show()
    }

    private fun loadCurrentUserData(callback: () -> Unit) {
        database.getReference("users").child(currentUserId).addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded) return
                val skillStr = snapshot.child("skillLevel").value?.toString() ?: "Beginner"
                val skillInt = when(skillStr) {
                    "Expert" -> 5
                    "Advanced" -> 4
                    "Intermediate" -> 3
                    else -> 1
                }
                
                currentUserProfile = HikerProfile(
                    userId = currentUserId,
                    fullname = snapshot.child("fullname").value?.toString() ?: "Me",
                    skillLevel = skillInt,
                    experienceYears = (snapshot.child("experience").value?.toString()?.toIntOrNull() ?: 1),
                    preferredPace = 2,
                    destination = snapshot.child("destination").value?.toString() ?: "",
                    timelineTimestamp = System.currentTimeMillis(),
                    gender = snapshot.child("gender").value?.toString() ?: "Unknown",
                    age = snapshot.child("age").value?.toString()?.toIntOrNull() ?: 0,
                    city = snapshot.child("city").value?.toString() ?: "Unknown"
                )
                callback()
            }

            override fun onCancelled(error: DatabaseError) {}
        })
    }

    private fun loadMatchingHikers() {
        val user = currentUserProfile ?: return
        database.getReference("users").addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded) return
                val candidates = mutableListOf<HikerProfile>()

                for (userSnapshot in snapshot.children) {
                    val id = userSnapshot.key ?: continue
                    if (id == currentUserId) continue

                    val dest = userSnapshot.child("destination").value?.toString() ?: ""
                    
                    // Loosen destination filter: if either is empty, or they match, or if no filter set
                    val targetDest = filterDestination ?: user.destination
                    if (targetDest.isNotEmpty() && dest.isNotEmpty() && !dest.contains(targetDest, ignoreCase = true) && !targetDest.contains(dest, ignoreCase = true)) {
                         // Don't hard skip, let KNN calculate distance penalty instead
                    }

                    val gender = userSnapshot.child("gender").value?.toString() ?: "Unknown"
                    if (filterGender != null && gender != filterGender) continue

                    val city = userSnapshot.child("city").value?.toString() ?: "Unknown"
                    if (filterCity != null && !city.contains(filterCity!!, ignoreCase = true)) continue

                    val age = userSnapshot.child("age").value?.toString()?.toIntOrNull() ?: 0
                    if (filterAge != null && (age < filterAge!! - 10 || age > filterAge!! + 10)) continue

                    val skillStr = userSnapshot.child("skillLevel").value?.toString() ?: "Beginner"
                    if (filterSkill != null && skillStr != filterSkill) continue
                    
                    val skillInt = when(skillStr) {
                        "Expert" -> 5
                        "Advanced" -> 4
                        "Intermediate" -> 3
                        else -> 1
                    }

                    candidates.add(HikerProfile(
                        userId = id,
                        fullname = userSnapshot.child("fullname").value?.toString() ?: "Hiker",
                        skillLevel = skillInt,
                        experienceYears = (userSnapshot.child("experience").value?.toString()?.toIntOrNull() ?: 1),
                        preferredPace = 2,
                        destination = dest,
                        timelineTimestamp = System.currentTimeMillis(),
                        gender = gender,
                        age = age,
                        city = city,
                        profileImageUrl = userSnapshot.child("profileImageUrl").value?.toString(),
                        bio = userSnapshot.child("bio").value?.toString() ?: userSnapshot.child("caption").value?.toString(),
                        interests = userSnapshot.child("interests").children.map { it.value.toString() }.takeIf { it.isNotEmpty() }
                    ))
                }

                matchedUsers = knnMatcher.findMatches(user, candidates, k = 20).toMutableList()
                displayNextMatch()
            }

            override fun onCancelled(error: DatabaseError) {}
        })
    }

    private fun displayNextMatch() {
        if (!isAdded) return
        if (currentMatchIndex >= matchedUsers.size) {
            binding.cardView.visibility = View.GONE
            binding.emptyState.visibility = View.VISIBLE
            return
        } else {
            binding.cardView.visibility = View.VISIBLE
            binding.emptyState.visibility = View.GONE
        }

        val hiker = matchedUsers[currentMatchIndex]

        binding.profileName.text = "${hiker.fullname}${if (hiker.age > 0) ", ${hiker.age}" else ""}"
        binding.profileLocation.text = hiker.city.takeIf { it != "Unknown" } ?: "Location not set"
        binding.profileDestination.text = if (hiker.destination.isNotEmpty()) "Wants to hike: ${hiker.destination}" else "Open to any trail"

        val skillLabel = when (hiker.skillLevel) {
            5 -> "Expert"
            4 -> "Advanced"
            3 -> "Intermediate"
            else -> "Beginner"
        }
        binding.profileSkill.text = "Skill: $skillLabel"
        binding.profileBio.text = hiker.bio ?: "Loves sunrise hikes and trail runs. Looking for a buddy this weekend!"

        Glide.with(this)
            .load(hiker.profileImageUrl)
            .placeholder(R.drawable.ic_avatar_placeholder)
            .into(binding.profileImage)

        binding.chipGroupInterests.removeAllViews()
        val interests = hiker.interests ?: listOf("Sunrise", "Camping", "Trail Run", "Photography")
        interests.forEach { interest ->
            val chip = Chip(requireContext()).apply {
                text = interest
                isCheckable = false
                chipBackgroundColor = ContextCompat.getColorStateList(requireContext(), R.color.chip_background_overlay)
                setTextColor(ContextCompat.getColor(requireContext(), android.R.color.white))
            }
            binding.chipGroupInterests.addView(chip)
        }
    }

    private fun saveLike(targetUserId: String, targetUserName: String) {
        val likeData = mapOf("timestamp" to ServerValue.TIMESTAMP)
        database.getReference("likes").child(currentUserId).child(targetUserId).setValue(likeData)
            .addOnSuccessListener {
                Toast.makeText(requireContext(), "Connection request sent to $targetUserName!", Toast.LENGTH_SHORT).show()
                checkIfMatch(targetUserId)
                currentMatchIndex++
                displayNextMatch()
            }
    }

    private fun checkIfMatch(targetUserId: String) {
        database.getReference("likes").child(targetUserId).child(currentUserId).get().addOnSuccessListener { snapshot ->
            if (snapshot.exists()) {
                Toast.makeText(requireContext(), "It's a Match! 🤝 Check your messages.", Toast.LENGTH_LONG).show()
                val chatRoomId = if (currentUserId < targetUserId) "${currentUserId}_${targetUserId}" else "${targetUserId}_${currentUserId}"
                database.getReference("chats").child(chatRoomId).child("status").setValue("active")
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
