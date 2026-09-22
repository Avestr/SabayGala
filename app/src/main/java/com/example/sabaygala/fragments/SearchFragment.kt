package com.example.sabaygala.fragments

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.sabaygala.R
import com.example.sabaygala.adapters.UserAdapter
import com.example.sabaygala.adapters.UserSearchModel
import com.example.sabaygala.databinding.FragmentSearchBinding
import com.example.sabaygala.ui.BaseFragment
import com.google.firebase.database.*

/**
 * Fragment that allows users to search for other hikers.
 * Requirement: Smart Search & Zero-State UI (Phase 5)
 */
class SearchFragment : BaseFragment<FragmentSearchBinding>(FragmentSearchBinding::inflate) {

    private lateinit var userAdapter: UserAdapter
    private val userList = mutableListOf<UserSearchModel>()
    // Unified URL format (no trailing slash)
    private val database = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app").reference

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.searchToolbar.setNavigationOnClickListener {
            findNavController().popBackStack()
        }

        setupRecyclerView()

        binding.etSearchQuery.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchUsers(s.toString().trim())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun setupRecyclerView() {
        userAdapter = UserAdapter(userList) { user ->
            val bundle = Bundle().apply {
                putString("userId", user.userId)
                putString("userName", user.fullname)
            }
            findNavController().navigate(R.id.nav_profile, bundle)
        }
        binding.rvSearchResults.layoutManager = LinearLayoutManager(requireContext())
        binding.rvSearchResults.adapter = userAdapter
    }

    /**
     * Performs a prefix search on the 'fullname' field in Firebase.
     * Toggles visibility of the empty state based on results.
     */
    private fun searchUsers(query: String) {
        if (query.isEmpty()) {
            userList.clear()
            userAdapter.updateUsers(userList)
            binding.searchEmptyState.visibility = View.GONE
            return
        }

        // FIXED: Changed "users" to "hikers"
        database.child("hikers").orderByChild("fullname")
            .startAt(query)
            .endAt(query + "\uf8ff")
            .addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (!isAdded) return
                    
                    userList.clear()
                    for (userSnapshot in snapshot.children) {
                        val name = userSnapshot.child("fullname").getValue(String::class.java) ?: ""
                        val userId = userSnapshot.key ?: ""
                        val dest = userSnapshot.child("destination").getValue(String::class.java)
                        val avatar = userSnapshot.child("userAvatar").getValue(String::class.java)
                        
                        userList.add(UserSearchModel(userId, name, avatar, dest))
                    }
                    
                    userAdapter.updateUsers(userList)
                    
                    if (userList.isEmpty()) {
                        binding.searchEmptyState.visibility = View.VISIBLE
                        binding.rvSearchResults.visibility = View.GONE
                    } else {
                        binding.searchEmptyState.visibility = View.GONE
                        binding.rvSearchResults.visibility = View.VISIBLE
                    }
                }

                override fun onCancelled(error: DatabaseError) {
                    binding.searchEmptyState.visibility = View.VISIBLE
                }
            })
    }
}
