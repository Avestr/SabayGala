package com.example.sabaygala.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.sabaygala.adapters.MatchesAdapter
import com.example.sabaygala.databinding.FragmentMatchesBinding
import com.example.sabaygala.models.UserMatch
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*

class MatchesFragment : Fragment() {

    private var _binding: FragmentMatchesBinding? = null
    private val binding get() = _binding!!
    private val matchesList = mutableListOf<UserMatch>()
    private lateinit var adapter: MatchesAdapter
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/"

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMatchesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        adapter = MatchesAdapter(matchesList)
        binding.matchesRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.matchesRecyclerView.adapter = adapter

        loadMatches()
    }

    private fun loadMatches() {
        val currentUserId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val database = FirebaseDatabase.getInstance(DB_URL).reference
        
        // A "Match" is when both users have liked each other
        database.child("likes").child(currentUserId).addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                matchesList.clear()
                val totalLikes = snapshot.childrenCount.toInt()
                if (totalLikes == 0) {
                    adapter.notifyDataSetChanged()
                    return
                }

                for (likeSnap in snapshot.children) {
                    val targetUserId = likeSnap.key ?: continue
                    
                    // Check if they liked me back
                    database.child("likes").child(targetUserId).child(currentUserId).get().addOnSuccessListener { backLikeSnap ->
                        if (backLikeSnap.exists()) {
                            // It's a match! Fetch their name
                            database.child("users").child(targetUserId).child("fullname").get().addOnSuccessListener { nameSnap ->
                                val name = nameSnap.getValue(String::class.java) ?: "User"
                                matchesList.add(UserMatch(targetUserId, name, "Tap to chat", 0L))
                                adapter.notifyDataSetChanged()
                            }
                        }
                    }
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}