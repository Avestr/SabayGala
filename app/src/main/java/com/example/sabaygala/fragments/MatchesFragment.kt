package com.example.sabaygala.fragments

import android.os.Bundle
import android.view.View
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.sabaygala.adapters.MatchesAdapter
import com.example.sabaygala.databinding.FragmentMatchesBinding
import com.example.sabaygala.models.UserMatch
import com.example.sabaygala.ui.BaseFragment
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import java.util.concurrent.ConcurrentHashMap

class MatchesFragment : BaseFragment<FragmentMatchesBinding>(FragmentMatchesBinding::inflate) {

    private val matchesList = mutableListOf<UserMatch>()
    private lateinit var adapter: MatchesAdapter
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.matchesToolbar.setNavigationOnClickListener {
            findNavController().navigateUp()
        }

        adapter = MatchesAdapter(matchesList)
        binding.matchesRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.matchesRecyclerView.adapter = adapter

        loadMatches()
    }

    private fun loadMatches() {
        val currentUserId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val database = FirebaseDatabase.getInstance(DB_URL).reference
        
        // Listen to the complete likes structure under the current user in real-time
        database.child("likes").child(currentUserId).addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded) return
                
                // Track matches via separate listeners to dynamically trigger list refreshes
                val matchesMap = ConcurrentHashMap<String, UserMatch>()
                val targetUserIds = snapshot.children.mapNotNull { it.key }
                
                if (targetUserIds.isEmpty()) {
                    matchesList.clear()
                    adapter.updateMatches(emptyList())
                    return
                }

                for (targetUserId in targetUserIds) {
                    // Check if they like us back
                    database.child("likes").child(targetUserId).child(currentUserId).addValueEventListener(object : ValueEventListener {
                        override fun onDataChange(backLikeSnap: DataSnapshot) {
                            if (!isAdded) return
                            
                            if (backLikeSnap.exists() && backLikeSnap.value == true) {
                                // Fetch target user details
                                database.child("hikers").child(targetUserId).addListenerForSingleValueEvent(object : ValueEventListener {
                                    override fun onDataChange(hikerSnap: DataSnapshot) {
                                        if (!isAdded) return
                                        val name = hikerSnap.child("fullname").value?.toString() ?: "Hiker"
                                        val profileUrl = hikerSnap.child("profileImageUrl").value?.toString()
                                        
                                        matchesMap[targetUserId] = UserMatch(
                                            userId = targetUserId, 
                                            fullname = name, 
                                            lastMessage = "Tap to chat", 
                                            timestamp = 0L,
                                            profileImageUrl = profileUrl
                                        )
                                        
                                        // Update active main list safely
                                        matchesList.clear()
                                        matchesList.addAll(matchesMap.values)
                                        adapter.updateMatches(matchesList.toList())
                                    }
                                    override fun onCancelled(error: DatabaseError) {}
                                })
                            } else {
                                // Remove if match unliked
                                matchesMap.remove(targetUserId)
                                matchesList.clear()
                                matchesList.addAll(matchesMap.values)
                                adapter.updateMatches(matchesList.toList())
                            }
                        }
                        override fun onCancelled(error: DatabaseError) {}
                    })
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }
}
