package com.example.sabaygala.fragments

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.sabaygala.R
import com.example.sabaygala.adapters.UserAdapter
import com.example.sabaygala.adapters.UserSearchModel
import com.example.sabaygala.databinding.FragmentSearchBinding
import com.google.firebase.database.*

class SearchFragment : Fragment() {

    private var _binding: FragmentSearchBinding? = null
    private val binding get() = _binding!!
    private lateinit var userAdapter: UserAdapter
    private val userList = mutableListOf<UserSearchModel>()
    private val database = FirebaseDatabase.getInstance("https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/").reference

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSearchBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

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
            val fragment = UserTimelineFragment.newInstance(user.userId, user.fullname)
            parentFragmentManager.beginTransaction()
                .replace(R.id.fragment_container, fragment)
                .addToBackStack(null)
                .commit()
        }
        binding.rvSearchResults.layoutManager = LinearLayoutManager(requireContext())
        binding.rvSearchResults.adapter = userAdapter
    }

    private fun searchUsers(query: String) {
        if (query.isEmpty()) {
            userList.clear()
            userAdapter.updateUsers(userList)
            return
        }

        database.child("users").orderByChild("fullname")
            .startAt(query)
            .endAt(query + "\uf8ff")
            .addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    userList.clear()
                    for (userSnapshot in snapshot.children) {
                        val name = userSnapshot.child("fullname").getValue(String::class.java) ?: ""
                        val userId = userSnapshot.key ?: ""
                        val dest = userSnapshot.child("destination").getValue(String::class.java)
                        val avatar = userSnapshot.child("userAvatar").getValue(String::class.java)
                        
                        userList.add(UserSearchModel(userId, name, avatar, dest))
                    }
                    userAdapter.updateUsers(userList)
                }

                override fun onCancelled(error: DatabaseError) {}
            })
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
