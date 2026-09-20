package com.example.sabaygala.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.sabaygala.R
import com.example.sabaygala.adapters.PostAdapter
import com.example.sabaygala.databinding.FragmentUserTimelineBinding
import com.example.sabaygala.models.HikePost
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*

class UserTimelineFragment : Fragment() {

    private var _binding: FragmentUserTimelineBinding? = null
    private val binding get() = _binding!!
    private val postsList = mutableListOf<HikePost>()
    private lateinit var postAdapter: PostAdapter
    private lateinit var auth: FirebaseAuth
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/"

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentUserTimelineBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        auth = FirebaseAuth.getInstance()
        val currentUserId = auth.currentUser?.uid ?: ""
        val targetUserId = arguments?.getString("userId") ?: currentUserId
        val userName = arguments?.getString("userName") ?: "User"

        binding.timelineTitle.text = if (targetUserId == currentUserId) "User Profile Timeline" else userName

        binding.timelineToolbar.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }

        postAdapter = PostAdapter(
            initialPosts = postsList,
            onLikeClick = { post -> toggleLike(post) },
            onCommentClick = { post -> openPostDetail(post.postId) },
            onPostClick = { post -> openPostDetail(post.postId) },
            onAvatarClick = { post ->
                // Robust: Allow clicking avatars to go to that person's timeline/profile
                val fragment = newInstance(post.userId, post.userName)
                parentFragmentManager.beginTransaction()
                    .replace(R.id.fragment_container, fragment)
                    .addToBackStack(null)
                    .commit()
            }
        )
        binding.timelineRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.timelineRecyclerView.adapter = postAdapter

        loadUserPosts(targetUserId)
    }

    private fun openPostDetail(postId: String) {
        val fragment = PostDetailFragment.newInstance(postId)
        parentFragmentManager.beginTransaction()
            .replace(R.id.fragment_container, fragment)
            .addToBackStack(null)
            .commit()
    }

    private fun loadUserPosts(userId: String) {
        val database = FirebaseDatabase.getInstance(DB_URL).reference
        database.child("posts").orderByChild("userId").equalTo(userId)
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (_binding == null) return
                    postsList.clear()
                    for (postSnapshot in snapshot.children) {
                        val post = postSnapshot.getValue(HikePost::class.java)?.copy(postId = postSnapshot.key ?: "")
                        if (post != null) {
                            postsList.add(post)
                        }
                    }
                    postsList.sortByDescending { it.getTimestampLong() }
                    postAdapter.updatePosts(postsList)
                }

                override fun onCancelled(error: DatabaseError) {
                    if (isAdded) Toast.makeText(requireContext(), "Failed to load posts", Toast.LENGTH_SHORT).show()
                }
            })
    }

    private fun toggleLike(post: HikePost) {
        val currentUserId = auth.currentUser?.uid ?: return
        val database = FirebaseDatabase.getInstance(DB_URL).reference
        val postRef = database.child("posts").child(post.postId).child("likes")
        postRef.child(currentUserId).get().addOnSuccessListener { snapshot ->
            if (snapshot.exists()) postRef.child(currentUserId).removeValue()
            else postRef.child(currentUserId).setValue(true)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        fun newInstance(userId: String, userName: String): UserTimelineFragment {
            val fragment = UserTimelineFragment()
            val args = Bundle()
            args.putString("userId", userId)
            args.putString("userName", userName)
            fragment.arguments = args
            return fragment
        }
    }
}
