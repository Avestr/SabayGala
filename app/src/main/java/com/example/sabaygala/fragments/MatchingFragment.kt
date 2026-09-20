package com.example.sabaygala.fragments

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.content.ContextCompat
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.example.sabaygala.ChatActivity
import com.example.sabaygala.R
import com.example.sabaygala.algorithms.KNNMatcher
import com.example.sabaygala.models.HikerProfile
import com.example.sabaygala.databinding.FragmentMatchingBinding
import com.example.sabaygala.ui.BaseFragment
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*

class MatchingFragment : BaseFragment<FragmentMatchingBinding>(FragmentMatchingBinding::inflate) {
    
    private lateinit var auth: FirebaseAuth
    private lateinit var database: FirebaseDatabase
    private var currentUserId = ""
    private var currentUserProfile: HikerProfile? = null

    private var matchedUsers = mutableListOf<HikerProfile>()
    private var currentMatchIndex = 0
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"

    private val knnMatcher = KNNMatcher()

    // Filters
    private var filterDestination: String? = null
    private var filterGender: String? = null
    private var filterAge: Int? = null
    private var filterCity: String? = null
    private var filterSkill: String? = null
    private var filterPace: String? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL)
        currentUserId = auth.currentUser?.uid ?: ""

        binding.matchingToolbar.setNavigationOnClickListener {
            findNavController().popBackStack()
        }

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
        val view = layoutInflater.inflate(R.layout.bottom_sheet_filter, binding.root as? ViewGroup, false)
        
        val destEt = view.findViewById<EditText>(R.id.filter_destination_et)
        val genderGroup = view.findViewById<ChipGroup>(R.id.gender_filter_group)
        val ageEt = view.findViewById<EditText>(R.id.filter_age_et)
        val cityEt = view.findViewById<EditText>(R.id.filter_city_et)
        val skillGroup = view.findViewById<ChipGroup>(R.id.skill_filter_group)
        val paceGroup = view.findViewById<ChipGroup>(R.id.pace_filter_group)
        val applyBtn = view.findViewById<Button>(R.id.apply_filter_btn)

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
        // FIXED: Changed "users" to "hikers"
        database.getReference("hikers").child(currentUserId).addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded) return
                val skillStr = snapshot.child("skillLevel").value?.toString() ?: "Beginner"
                val skillInt = when(skillStr) {
                    "Expert" -> 5
                    "Advanced" -> 4
                    "Intermediate" -> 3
                    else -> 1
                }
                
                val paceStr = snapshot.child("pacing").value?.toString() ?: "Moderate"
                val paceInt = when(paceStr) {
                    "Chill" -> 1
                    "Fast" -> 3
                    else -> 2
                }
                
                val location = snapshot.child("locationFrom").value?.toString() ?: snapshot.child("city").value?.toString() ?: "Unknown"
                
                currentUserProfile = HikerProfile(
                    userId = currentUserId,
                    fullname = snapshot.child("fullname").value?.toString() ?: "Me",
                    skillLevel = skillInt,
                    experienceYears = (snapshot.child("experience").value?.toString()?.toIntOrNull() ?: 1),
                    preferredPace = paceInt,
                    destination = snapshot.child("destination").value?.toString() ?: "",
                    timelineTimestamp = System.currentTimeMillis(),
                    gender = snapshot.child("gender").value?.toString() ?: "Unknown",
                    age = snapshot.child("age").value?.toString()?.toIntOrNull() ?: 0,
                    city = location
                )
                callback()
            }

            override fun onCancelled(error: DatabaseError) {}
        })
    }

    private fun loadMatchingHikers() {
        val user = currentUserProfile ?: return
        // Fetch current user's likes first to filter them out from the matching pool
        database.getReference("likes").child(currentUserId).addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(likesSnapshot: DataSnapshot) {
                val likedUserIds = HashSet<String>()
                for (likeChild in likesSnapshot.children) {
                    likedUserIds.add(likeChild.key ?: continue)
                }

                database.getReference("hikers").addListenerForSingleValueEvent(object : ValueEventListener {
                    override fun onDataChange(snapshot: DataSnapshot) {
                        if (!isAdded) return
                        val candidates = mutableListOf<HikerProfile>()

                        for (userSnapshot in snapshot.children) {
                            val id = userSnapshot.key ?: continue
                            if (id == currentUserId) continue
                            if (likedUserIds.contains(id)) continue // Skip already liked/matched users

                            val dest = userSnapshot.child("destination").value?.toString() ?: ""
                            val gender = userSnapshot.child("gender").value?.toString() ?: "Unknown"
                            if (filterGender != null && gender != filterGender) continue

                            val location = userSnapshot.child("locationFrom").value?.toString() ?: userSnapshot.child("city").value?.toString() ?: "Unknown"
                            if (filterCity != null && !location.contains(filterCity!!, ignoreCase = true)) continue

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
                            
                            val paceStr = userSnapshot.child("pacing").value?.toString() ?: "Moderate"
                            val paceInt = when(paceStr) {
                                "Chill" -> 1
                                "Fast" -> 3
                                else -> 2
                            }

                            candidates.add(HikerProfile(
                                userId = id,
                                fullname = userSnapshot.child("fullname").value?.toString() ?: "Hiker",
                                skillLevel = skillInt,
                                experienceYears = (userSnapshot.child("experience").value?.toString()?.toIntOrNull() ?: 1),
                                preferredPace = paceInt,
                                destination = dest,
                                timelineTimestamp = System.currentTimeMillis(),
                                gender = gender,
                                age = age,
                                city = location,
                                profileImageUrl = userSnapshot.child("profileImageUrl").value?.toString(),
                                bio = userSnapshot.child("bio").value?.toString() ?: userSnapshot.child("caption").value?.toString(),
                                interests = userSnapshot.child("interests").children.map { it.value.toString() }.takeIf { it.isNotEmpty() }
                            ))
                        }

                        matchedUsers = knnMatcher.findMatches(user, candidates, k = 20).map { it.first }.toMutableList()
                        displayNextMatch()
                    }

                    override fun onCancelled(error: DatabaseError) {}
                })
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

        binding.profileName.text = if (hiker.age > 0) getString(R.string.name_age_format, hiker.fullname, hiker.age) else hiker.fullname
        binding.profileLocation.text = hiker.city.takeIf { it != "Unknown" } ?: getString(R.string.location_not_set)
        binding.profileDestination.text = if (hiker.destination.isNotEmpty()) getString(R.string.wants_to_hike_format, hiker.destination) else getString(R.string.open_to_any_trail)

        val skillLabel = when (hiker.skillLevel) {
            5 -> getString(R.string.expert_label)
            4 -> getString(R.string.advanced_label)
            3 -> getString(R.string.intermediate_label)
            else -> getString(R.string.beginner_label)
        }
        binding.profileSkill.text = getString(R.string.skill_label_format, skillLabel)
        binding.profileBio.text = hiker.bio ?: ""

        Glide.with(this)
            .load(hiker.profileImageUrl)
            .placeholder(R.drawable.ic_avatar_placeholder)
            .into(binding.profileImage)

        binding.chipGroupInterests.removeAllViews()
        val interests = hiker.interests ?: emptyList()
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
        val likeRef = database.getReference("likes").child(currentUserId).child(targetUserId)
        likeRef.setValue(true).addOnSuccessListener {
            // Push profile like notification to the target user's notifications node
            val currentUserName = currentUserProfile?.fullname ?: "A Hiker"
            val notifRef = database.getReference("notifications").child(targetUserId).push()
            val notifId = notifRef.key ?: ""
            notifRef.setValue(mapOf(
                "id" to notifId,
                "title" to getString(R.string.notif_profile_liked_title),
                "message" to getString(R.string.notif_profile_liked_msg_format, currentUserName),
                "timestamp" to System.currentTimeMillis(),
                "type" to "buddy_invite"
            ))

            checkMatch(targetUserId, targetUserName)
        }
    }

    private fun checkMatch(targetUserId: String, targetUserName: String) {
        database.getReference("likes").child(targetUserId).child(currentUserId)
            .addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (snapshot.exists()) {
                        Toast.makeText(requireContext(), getString(R.string.match_congrats_format, targetUserName), Toast.LENGTH_LONG).show()
                        
                        // Push mutual match notification to the Database for NotificationsFragment to show
                        val notifRef1 = database.getReference("notifications").child(currentUserId).push()
                        val notifId1 = notifRef1.key ?: ""
                        notifRef1.setValue(mapOf(
                            "id" to notifId1,
                            "title" to getString(R.string.notif_new_match_title),
                            "message" to getString(R.string.notif_new_match_msg_format, targetUserName),
                            "timestamp" to System.currentTimeMillis(),
                            "type" to "buddy_invite"
                        ))

                        val currentUserName = currentUserProfile?.fullname ?: "A Hiker"
                        val notifRef2 = database.getReference("notifications").child(targetUserId).push()
                        val notifId2 = notifRef2.key ?: ""
                        notifRef2.setValue(mapOf(
                            "id" to notifId2,
                            "title" to getString(R.string.notif_new_match_title),
                            "message" to getString(R.string.notif_new_match_msg_format, currentUserName),
                            "timestamp" to System.currentTimeMillis(),
                            "type" to "buddy_invite"
                        ))
                    }
                    currentMatchIndex++
                    displayNextMatch()
                }
                override fun onCancelled(error: DatabaseError) {}
            })
    }
}
