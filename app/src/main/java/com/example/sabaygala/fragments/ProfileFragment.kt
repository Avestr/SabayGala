package com.example.sabaygala.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.Glide
import com.example.sabaygala.R
import com.example.sabaygala.adapters.PostAdapter
import com.example.sabaygala.databinding.FragmentProfileBinding
import com.example.sabaygala.models.HikePost
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*

class ProfileFragment : Fragment() {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!
    private lateinit var auth: FirebaseAuth
    private lateinit var database: DatabaseReference
    private lateinit var timelineAdapter: PostAdapter
    private val userPostsList = mutableListOf<HikePost>()
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/"
    
    private var targetUserId: String? = null
    private var targetUserName: String? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL).reference

        // Get target user from arguments (if any)
        targetUserId = arguments?.getString("userId") ?: auth.currentUser?.uid
        targetUserName = arguments?.getString("userName")

        val isOwnProfile = targetUserId == auth.currentUser?.uid

        setupUI(isOwnProfile)
        setupRecyclerView()
        loadUserData()
        loadUserTimeline()
        
        if (isOwnProfile) {
            binding.profilePostBtn.setOnClickListener {
                val content = binding.profilePostInput.text.toString().trim()
                if (content.isNotEmpty()) createPost(content)
            }
        }
    }

    private fun setupUI(isOwnProfile: Boolean) {
        if (isOwnProfile) {
            binding.profileToolbar.title = "My Profile"
            binding.profilePostComposer.visibility = View.VISIBLE
            binding.tvTimelineTitle.text = "Your Recent Adventures"
        } else {
            binding.profileToolbar.title = targetUserName ?: "Hiker Profile"
            binding.profilePostComposer.visibility = View.GONE
            binding.tvTimelineTitle.text = "${targetUserName ?: "User"}'s Adventures"
        }
    }

    private fun setupRecyclerView() {
        timelineAdapter = PostAdapter(
            posts = userPostsList,
            onLikeClick = { post -> toggleLike(post) },
            onCommentClick = { /* Show comments */ },
            onShareClick = { /* Share post */ },
            onAvatarClick = { post ->
                if (post.userId != targetUserId) {
                    val fragment = ProfileFragment.newInstance(post.userId, post.userName)
                    parentFragmentManager.beginTransaction()
                        .replace(R.id.fragment_container, fragment)
                        .addToBackStack(null)
                        .commit()
                }
            }
        )
        binding.timelineRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.timelineRecyclerView.adapter = timelineAdapter
    }

    private fun loadUserData() {
        val userId = targetUserId ?: return
        database.child("users").child(userId).addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded || _binding == null) return
                
                val fullname = snapshot.child("fullname").value?.toString() 
                    ?: snapshot.child("fullName").value?.toString() 
                    ?: "User Name"
                
                val caption = snapshot.child("caption").value?.toString() ?: "Nature lover 🌿"
                val destination = snapshot.child("destination").value?.toString() ?: "Not set"
                val skill = snapshot.child("skillLevel").value?.toString() ?: "Beginner"
                val age = snapshot.child("age").value?.toString() ?: "?"
                val gender = snapshot.child("gender").value?.toString() ?: "Hiker"
                val locationFrom = snapshot.child("locationFrom").value?.toString() ?: "Unknown"
                val profilePic = snapshot.child("profileImageUrl").value?.toString()

                binding.profileName.text = fullname
                binding.profileCaption.text = caption
                binding.profileAgeGender.text = "$age | $gender"
                binding.profileLocationFrom.text = "From $locationFrom"
                binding.profileDestination.text = "📍 $destination"
                binding.profileSkill.text = "⛏️ $skill"
                
                if (!profilePic.isNullOrEmpty()) {
                    Glide.with(this@ProfileFragment).load(profilePic).into(binding.profileImageLarge)
                }

                binding.statsBuddies.text = snapshot.child("buddiesCount").value?.toString() ?: "0"
                binding.statsTrails.text = snapshot.child("trailsCount").value?.toString() ?: "0"
            }

            override fun onCancelled(error: DatabaseError) {}
        })
    }

    private fun loadUserTimeline() {
        val userId = targetUserId ?: return
        database.child("posts").orderByChild("userId").equalTo(userId)
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (!isAdded || _binding == null) return
                    userPostsList.clear()
                    for (postSnapshot in snapshot.children) {
                        val post = postSnapshot.getValue(HikePost::class.java)?.copy(postId = postSnapshot.key ?: "")
                        post?.let { userPostsList.add(0, it) }
                    }
                    timelineAdapter.updatePosts(userPostsList)
                    binding.statsPosts.text = userPostsList.size.toString()
                }

                override fun onCancelled(error: DatabaseError) {}
            })
    }

    private fun createPost(content: String) {
        val currentUser = auth.currentUser ?: return
        val postId = database.child("posts").push().key ?: return

        database.child("users").child(currentUser.uid).get().addOnSuccessListener { userSnapshot ->
            val name = userSnapshot.child("fullname").value?.toString() ?: currentUser.displayName ?: "Anonymous"
            val avatar = userSnapshot.child("profileImageUrl").value?.toString()

            val post = HikePost(
                postId = postId,
                userId = currentUser.uid,
                userName = name,
                userAvatar = avatar,
                content = content,
                timestamp = ServerValue.TIMESTAMP
            )

            database.child("posts").child(postId).setValue(post)
                .addOnSuccessListener {
                    binding.profilePostInput.text.clear()
                    Toast.makeText(requireContext(), "Post shared!", Toast.LENGTH_SHORT).show()
                }
        }
    }

    private fun toggleLike(post: HikePost) {
        val currentUserId = auth.currentUser?.uid ?: return
        val postRef = database.child("posts").child(post.postId)
        val likes = post.likes.toMutableMap()

        if (likes.containsKey(currentUserId)) {
            likes.remove(currentUserId)
        } else {
            likes[currentUserId] = true
        }
        postRef.child("likes").setValue(likes)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        fun newInstance(userId: String, userName: String): ProfileFragment {
            val fragment = ProfileFragment()
            val args = Bundle()
            args.putString("userId", userId)
            args.putString("userName", userName)
            fragment.arguments = args
            return fragment
        }
    }
}
