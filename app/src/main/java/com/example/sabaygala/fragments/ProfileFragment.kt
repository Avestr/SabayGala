package com.example.sabaygala.fragments

import android.graphics.PorterDuff
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.example.sabaygala.R
import com.example.sabaygala.adapters.PostAdapter
import com.example.sabaygala.databinding.FragmentProfileBinding
import com.example.sabaygala.models.HikePost
import com.example.sabaygala.ui.BaseFragment
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*

class ProfileFragment : BaseFragment<FragmentProfileBinding>(FragmentProfileBinding::inflate) {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: DatabaseReference
    private lateinit var timelineAdapter: PostAdapter
    private val userPostsList = mutableListOf<HikePost>()
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"
    
    private var targetUserId: String? = null
    private var targetUserName: String? = null
    private var latestProfilePic: String = ""
    private var latestFullname: String = ""
    
    private var profileListener: ValueEventListener? = null
    private var timelineListener: ValueEventListener? = null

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
        
        // Handle Back Button
        binding.profileToolbar.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }
        
        // Show/hide back button based on whether we can go back
        if (parentFragmentManager.backStackEntryCount > 0) {
            binding.profileToolbar.setNavigationIcon(R.drawable.ic_arrow_back)
        } else {
            binding.profileToolbar.navigationIcon = null
        }
        
        if (isOwnProfile) {
            binding.profilePostBtn.setOnClickListener {
                val content = binding.profilePostInput.text.toString().trim()
                if (content.isNotEmpty()) createPost(content)
            }
            
            binding.btnEditProfileMain.visibility = View.VISIBLE
            binding.btnEditProfileMain.setOnClickListener {
                findNavController().navigate(R.id.nav_edit_profile)
            }
        } else {
            binding.btnEditProfileMain.visibility = View.GONE
        }
    }

    private fun setupUI(isOwnProfile: Boolean) {
        if (isOwnProfile) {
            binding.profileToolbar.title = getString(R.string.my_profile)
            binding.profilePostComposer.visibility = View.VISIBLE
            binding.tvTimelineTitle.text = getString(R.string.recent_adventures_title)
        } else {
            binding.profileToolbar.title = targetUserName ?: getString(R.string.hiker_profile)
            binding.profilePostComposer.visibility = View.GONE
            binding.tvTimelineTitle.text = getString(R.string.user_adventures_title_format, targetUserName ?: "User")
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
                    val bundle = Bundle().apply {
                        putString("userId", post.userId)
                        putString("userName", post.userName)
                    }
                    findNavController().navigate(R.id.nav_profile, bundle)
                }
            }
        )
        binding.timelineRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.timelineRecyclerView.adapter = timelineAdapter
    }

    private fun openPostDetail(postId: String) {
        val bundle = Bundle().apply { putString("postId", postId) }
        findNavController().navigate(R.id.nav_post_detail, bundle)
    }

    private fun loadUserData() {
        val userId = targetUserId ?: return
        Log.d("ProfileFragment", "Loading data for user: $userId")
        
        // Remove existing listener if any
        profileListener?.let { database.child("hikers").child(userId).removeEventListener(it) }
        
        profileListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded || _binding == null) return
                
                Log.d("ProfileFragment", "Data snapshot exists: ${snapshot.exists()}")
                
                if (snapshot.exists()) {
                    val fullname = snapshot.child("fullname").value?.toString() 
                        ?: snapshot.child("fullName").value?.toString() 
                        ?: snapshot.child("name").value?.toString()
                        ?: targetUserName
                        ?: "Unknown Hiker"
                    
                    val bio = snapshot.child("bio").value?.toString() 
                        ?: snapshot.child("caption").value?.toString() 
                        ?: snapshot.child("about").value?.toString()
                        ?: getString(R.string.exploring_peaks_bio)
                        
                    val destination = snapshot.child("destination").value?.toString() ?: getString(R.string.undecided_label)
                    val skill = snapshot.child("skillLevel").value?.toString() ?: getString(R.string.beginner_label)
                    val age = snapshot.child("age").value?.toString() ?: ""
                    val gender = snapshot.child("gender").value?.toString() ?: ""
                    val locationFrom = snapshot.child("locationFrom").value?.toString() 
                        ?: snapshot.child("location").value?.toString() 
                        ?: snapshot.child("address").value?.toString()
                        ?: getString(R.string.philippines_label)
                        
                    val profilePic = snapshot.child("profileImageUrl").value?.toString()
                        ?: snapshot.child("profilePic").value?.toString()
                        ?: snapshot.child("photoUrl").value?.toString()
                        ?: snapshot.child("avatar").value?.toString()
                        ?: ""
                        
                    val pacing = snapshot.child("pacing").value?.toString() ?: getString(R.string.moderate_label)

                    latestProfilePic = profilePic
                    latestFullname = fullname

                    binding.profileName.text = fullname
                    binding.profileToolbar.title = if (userId == auth.currentUser?.uid) getString(R.string.my_profile) else fullname
                    binding.profileCaption.text = bio
                    binding.profileAgeGender.text = if (age.isNotEmpty() && gender.isNotEmpty()) getString(R.string.age_gender_format, age, gender) else if (age.isNotEmpty()) age else gender
                    binding.profileLocationFrom.text = getString(R.string.from_location_format, locationFrom)
                    binding.profileDestination.text = getString(R.string.destination_pill_format, destination)
                    binding.profileSkill.text = getString(R.string.skill_pacing_format, skill, pacing)
                    
                    // Update timeline title if it's not our own profile
                    if (targetUserId != auth.currentUser?.uid) {
                        binding.tvTimelineTitle.text = getString(R.string.user_adventures_title_format, fullname)
                    }
                    
                    if (!profilePic.isNullOrEmpty()) {
                        Glide.with(this@ProfileFragment)
                            .load(profilePic)
                            .placeholder(R.drawable.ic_avatar_placeholder)
                            .error(R.drawable.ic_avatar_placeholder)
                            .diskCacheStrategy(DiskCacheStrategy.NONE)
                            .skipMemoryCache(true)
                            .circleCrop()
                            .into(binding.profileImageLarge)
                    } else if (userId == auth.currentUser?.uid) {
                        // Fallback to Auth photo if database is empty for own profile
                        val authPhoto = auth.currentUser?.photoUrl
                        if (authPhoto != null) {
                            Glide.with(this@ProfileFragment)
                                .load(authPhoto)
                                .placeholder(R.drawable.ic_avatar_placeholder)
                                .error(R.drawable.ic_avatar_placeholder)
                                .diskCacheStrategy(DiskCacheStrategy.NONE)
                                .skipMemoryCache(true)
                                .circleCrop()
                                .into(binding.profileImageLarge)
                        } else {
                            binding.profileImageLarge.setImageResource(R.drawable.ic_avatar_placeholder)
                        }
                    } else {
                        binding.profileImageLarge.setImageResource(R.drawable.ic_avatar_placeholder)
                    }

                    binding.statsBuddies.text = snapshot.child("buddiesCount").value?.toString() ?: "0"
                    binding.statsTrails.text = snapshot.child("trailsCount").value?.toString() ?: "0"

                    loadAchievements(snapshot.child("achievements"))
                } else {
                    // Fallback: If not found under "hikers", try checking "users" node
                    database.child("users").child(userId).get().addOnSuccessListener { userSnap ->
                        if (userSnap.exists() && isAdded && _binding != null) {
                            val fullname = userSnap.child("fullname").value?.toString() ?: userSnap.child("fullName").value?.toString() ?: targetUserName ?: "Hiker"
                            val profilePic = userSnap.child("profileImageUrl").value?.toString() ?: userSnap.child("profilePic").value?.toString() ?: userSnap.child("photoUrl").value?.toString() ?: ""
                            binding.profileName.text = fullname
                            if (!profilePic.isNullOrEmpty()) {
                                Glide.with(this@ProfileFragment).load(profilePic).placeholder(R.drawable.ic_avatar_placeholder).error(R.drawable.ic_avatar_placeholder).circleCrop().into(binding.profileImageLarge)
                            } else {
                                binding.profileImageLarge.setImageResource(R.drawable.ic_avatar_placeholder)
                            }
                        } else {
                            binding.profileName.text = targetUserName ?: "Hiker"
                            binding.profileImageLarge.setImageResource(R.drawable.ic_avatar_placeholder)
                        }
                    }
                }
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        database.child("hikers").child(userId).addValueEventListener(profileListener!!)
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
        
        timelineListener?.let { database.child("posts").removeEventListener(it) }
        
        timelineListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded || _binding == null) return
                userPostsList.clear()
                for (postSnapshot in snapshot.children) {
                    val post = postSnapshot.getValue(HikePost::class.java)?.copy(postId = postSnapshot.key ?: "")
                    if (post != null && post.userId == userId) {
                        val updatedPost = post.copy(
                            userAvatar = if (latestProfilePic.isNotEmpty()) latestProfilePic else post.userAvatar,
                            userName = if (latestFullname.isNotEmpty()) latestFullname else post.userName
                        )
                        userPostsList.add(0, updatedPost)
                    }
                }
                timelineAdapter.updatePosts(userPostsList)
                binding.statsPosts.text = userPostsList.size.toString()
            }

            override fun onCancelled(error: DatabaseError) {}
        }
        database.child("posts").addValueEventListener(timelineListener!!)
    }

    override fun onDestroyView() {
        val userId = targetUserId
        if (userId != null) {
            profileListener?.let { database.child("hikers").child(userId).removeEventListener(it) }
        }
        timelineListener?.let { database.child("posts").removeEventListener(it) }
        super.onDestroyView()
    }

    private fun createPost(content: String) {
        val currentUser = auth.currentUser ?: return
        val postId = database.child("posts").push().key ?: return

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
                    Toast.makeText(requireContext(), getString(R.string.adventure_shared), Toast.LENGTH_SHORT).show()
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
