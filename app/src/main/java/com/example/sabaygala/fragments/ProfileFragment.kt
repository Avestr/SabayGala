package com.sabaygala.app.fragments

import android.graphics.PorterDuff
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.Glide
import com.sabaygala.app.R
import com.sabaygala.app.adapters.PostAdapter
import com.sabaygala.app.databinding.FragmentProfileBinding
import com.sabaygala.app.models.HikePost
import com.sabaygala.app.ui.BaseFragment
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*

class ProfileFragment : BaseFragment<FragmentProfileBinding>(FragmentProfileBinding::inflate) {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: DatabaseReference
    private lateinit var timelineAdapter: PostAdapter
    private val userPostsList = mutableListOf<HikePost>()
    // Unified URL format (no trailing slash)
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"
    
    private var targetUserId: String? = null
    private var targetUserName: String? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL).reference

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
            
            binding.btnEditProfileMain.visibility = View.VISIBLE
            binding.btnEditProfileMain.setOnClickListener {
                parentFragmentManager.beginTransaction()
                    .replace(R.id.fragment_container, EditProfileFragment())
                    .addToBackStack(null)
                    .commit()
            }
        } else {
            binding.btnEditProfileMain.visibility = View.GONE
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
            initialPosts = userPostsList,
            onLikeClick = { post -> toggleLike(post) },
            onCommentClick = { post -> openPostDetail(post.postId) },
            onPostClick = { post -> openPostDetail(post.postId) },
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

    private fun openPostDetail(postId: String) {
        val fragment = PostDetailFragment.newInstance(postId)
        parentFragmentManager.beginTransaction()
            .replace(R.id.fragment_container, fragment)
            .addToBackStack(null)
            .commit()
    }

    private fun loadUserData() {
        val userId = targetUserId ?: return
        // FIXED: Changed "users" to "hikers"
        database.child("hikers").child(userId).addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded) return
                
                if (snapshot.exists()) {
                    val fullname = snapshot.child("fullname").value?.toString() 
                        ?: snapshot.child("fullName").value?.toString() 
                        ?: "Unknown Hiker"
                    
                    val bio = snapshot.child("bio").value?.toString() 
                        ?: snapshot.child("caption").value?.toString() 
                        ?: "Exploring the peaks 🏔️"
                        
                    val destination = snapshot.child("destination").value?.toString() ?: "Undecided"
                    val skill = snapshot.child("skillLevel").value?.toString() ?: "Beginner"
                    val age = snapshot.child("age").value?.toString() ?: ""
                    val gender = snapshot.child("gender").value?.toString() ?: ""
                    val locationFrom = snapshot.child("locationFrom").value?.toString() ?: "Philippines"
                    val profilePic = snapshot.child("profileImageUrl").value?.toString()
                    val pacing = snapshot.child("pacing").value?.toString() ?: "Moderate"

                    binding.profileName.text = fullname
                    binding.profileCaption.text = bio
                    binding.profileAgeGender.text = if (age.isNotEmpty()) "$age | $gender" else gender
                    binding.profileLocationFrom.text = "From $locationFrom"
                    binding.profileDestination.text = "📍 $destination"
                    binding.profileSkill.text = "⛏️ $skill • ⚡ $pacing"
                    
                    if (!profilePic.isNullOrEmpty()) {
                        Glide.with(this@ProfileFragment)
                            .load(profilePic)
                            .placeholder(R.drawable.ic_avatar_placeholder)
                            .into(binding.profileImageLarge)
                    }

                    binding.statsBuddies.text = snapshot.child("buddiesCount").value?.toString() ?: "0"
                    binding.statsTrails.text = snapshot.child("trailsCount").value?.toString() ?: "0"

                    loadAchievements(snapshot.child("achievements"))
                }
            }

            override fun onCancelled(error: DatabaseError) {}
        })
    }

    private fun loadAchievements(achievementsSnapshot: DataSnapshot) {
        binding.achievementsContainer.removeAllViews()
        
        if (achievementsSnapshot.exists() && achievementsSnapshot.childrenCount > 0) {
            binding.tvAchievementsTitle.visibility = View.VISIBLE
            binding.achievementsCard.visibility = View.VISIBLE
            
            for (badgeSnap in achievementsSnapshot.children) {
                val badgeName = badgeSnap.value?.toString() ?: continue
                addBadgeToUI(badgeName)
            }
        } else {
            binding.tvAchievementsTitle.visibility = View.GONE
            binding.achievementsCard.visibility = View.GONE
        }
    }

    private fun addBadgeToUI(name: String) {
        val badgeView = layoutInflater.inflate(R.layout.item_achievement_badge, binding.achievementsContainer, false)
        val ivBadge = badgeView.findViewById<ImageView>(R.id.iv_badge_icon)
        val tvBadge = badgeView.findViewById<TextView>(R.id.tv_badge_name)
        
        tvBadge.text = name
        
        val iconRes = when {
            name.contains("Tarak") -> R.drawable.ic_shield_24dp 
            name.contains("Natib") -> R.drawable.ic_checkpoint_flag
            name.contains("Pantingan") -> R.drawable.ic_hazard_warning
            else -> R.drawable.ic_shield_24dp
        }
        
        ivBadge.setImageResource(iconRes)
        ivBadge.setColorFilter(ContextCompat.getColor(requireContext(), R.color.forest_green), PorterDuff.Mode.SRC_IN)
        
        binding.achievementsContainer.addView(badgeView)
    }

    private fun loadUserTimeline() {
        val userId = targetUserId ?: return
        // Requirement: Removing complex sorting/filtering to bypass index requirements if needed
        database.child("posts").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded) return
                userPostsList.clear()
                for (postSnapshot in snapshot.children) {
                    val post = postSnapshot.getValue(HikePost::class.java)?.copy(postId = postSnapshot.key ?: "")
                    if (post != null && post.userId == userId) {
                        userPostsList.add(0, post)
                    }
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

        // FIXED: Changed "users" to "hikers"
        database.child("hikers").child(currentUser.uid).get().addOnSuccessListener { userSnapshot ->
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
                    Toast.makeText(requireContext(), "Adventure shared!", Toast.LENGTH_SHORT).show()
                }
        }
    }

    private fun toggleLike(post: HikePost) {
        val currentUserId = auth.currentUser?.uid ?: return
        val postRef = database.child("posts").child(post.postId).child("likes")
        postRef.child(currentUserId).get().addOnSuccessListener { snapshot ->
            if (snapshot.exists()) postRef.child(currentUserId).removeValue()
            else postRef.child(currentUserId).setValue(true)
        }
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
