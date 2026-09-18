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
        
        database.child("likes").child(currentUserId).addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded) return
                matchesList.clear()
                val totalLikes = snapshot.childrenCount.toInt()
                if (totalLikes == 0) {
                    adapter.updateMatches(matchesList)
                    return
                }

                for (likeSnap in snapshot.children) {
                    val targetUserId = likeSnap.key ?: continue
                    
                    database.child("likes").child(targetUserId).child(currentUserId).get().addOnSuccessListener { backLikeSnap ->
                        if (!isAdded) return@addOnSuccessListener
                        if (backLikeSnap.exists()) {
                            // FIXED: Changed "users" to "hikers"
                            database.child("hikers").child(targetUserId).child("fullname").get().addOnSuccessListener { nameSnap ->
                                if (!isAdded) return@addOnSuccessListener
                                val name = nameSnap.getValue(String::class.java) ?: "Hiker"
                                matchesList.add(UserMatch(targetUserId, name, "Tap to chat", 0L))
                                adapter.updateMatches(matchesList)
                            }
                        }
                    }
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }
}
