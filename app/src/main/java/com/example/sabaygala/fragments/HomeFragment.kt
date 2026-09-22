package com.example.sabaygala.fragments

import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.bumptech.glide.Glide
import com.example.sabaygala.R
import com.example.sabaygala.adapters.PostAdapter
import com.example.sabaygala.data.PostEntity
import com.example.sabaygala.data.TrailRepository
import com.example.sabaygala.databinding.FragmentHomeBinding
import com.example.sabaygala.models.HikePost
import com.example.sabaygala.services.PostWorker
import com.example.sabaygala.ui.BaseFragment
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.tabs.TabLayout
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class HomeFragment : BaseFragment<FragmentHomeBinding>(FragmentHomeBinding::inflate) {

    private lateinit var auth: FirebaseAuth
    private lateinit var database: DatabaseReference
    private lateinit var repository: TrailRepository
    private lateinit var postAdapter: PostAdapter
    
    private val allPostsList = mutableListOf<HikePost>()
    private val filteredPostsList = mutableListOf<HikePost>()
    private val userMatches = mutableSetOf<String>()
    
    private val databaseUrl = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"

    private var selectedImageUri: Uri? = null

    private var ivPreview: ImageView? = null
    private var cvPreview: View? = null

    private var chatsListener: ValueEventListener? = null
    private var postsListener: ValueEventListener? = null

    private val pickImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let {
            selectedImageUri = it
            ivPreview?.let { view ->
                cvPreview?.visibility = View.VISIBLE
                Glide.with(this).load(it).into(view)
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(databaseUrl).reference
        repository = TrailRepository(requireContext())

        setupRecyclerView()
        observeCachedPosts()
        loadMatches()
        setupRealtimePostListener()

        binding.tabLayoutFeed.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                filterPosts(tab?.position ?: 0)
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })

        setupNavigation()
        
        binding.composerAvatar.setOnClickListener {
            val uid = auth.currentUser?.uid ?: return@setOnClickListener
            val bundle = Bundle().apply {
                putString("userId", uid)
                putString("userName", auth.currentUser?.displayName ?: "User")
            }
            findNavController().navigate(R.id.nav_profile, bundle)
        }

        val currentUserId = auth.currentUser?.uid
        if (currentUserId != null) {
            database.child("hikers").child(currentUserId).child("profileImageUrl").get()
                .addOnSuccessListener { snapshot ->
                    if (isAdded && _binding != null) {
                        val profilePic = snapshot.value?.toString()
                        if (!profilePic.isNullOrEmpty()) {
                            Glide.with(this)
                                .load(profilePic)
                                .placeholder(R.drawable.ic_avatar_placeholder)
                                .circleCrop()
                                .into(binding.composerAvatar)
                        }
                    }
                }
        }
        
        binding.postTriggerText.setOnClickListener { showCreatePostBottomSheet() }
        binding.postButtonTrigger.setOnClickListener { showCreatePostBottomSheet() }
        binding.imagePickerTrigger.setOnClickListener { 
            showCreatePostBottomSheet(immediatePickImage = true) 
        }

        // Trigger background sync (Offline support)
        lifecycleScope.launch {
            repository.syncPosts()
        }
    }

    private fun setupRecyclerView() {
        postAdapter = PostAdapter(filteredPostsList, 
            onLikeClick = { toggleLike(it) },
            onCommentClick = { openPostDetail(it.postId) },
            onPostClick = { openPostDetail(it.postId) },
            onAvatarClick = { openProfile(it.userId, it.userName) }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerView.adapter = postAdapter
    }

    private fun observeCachedPosts() {
        viewLifecycleOwner.lifecycleScope.launch {
            repository.getCachedPosts().collectLatest { cachedPosts ->
                Log.d("HomeFragment", "Cache update: ${cachedPosts.size} posts")
                // Only use cache if real-time list is empty to prevent flicker
                if (allPostsList.isEmpty()) {
                    allPostsList.clear()
                    allPostsList.addAll(cachedPosts.map { it.toHikePost() })
                    filterPosts(binding.tabLayoutFeed.selectedTabPosition)
                }
            }
        }
    }

    private fun setupRealtimePostListener() {
        postsListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded) return
                val newPosts = mutableListOf<HikePost>()
                snapshot.children.forEach { snap ->
                    snap.getValue(HikePost::class.java)?.let { post ->
                        newPosts.add(post.copy(postId = snap.key ?: ""))
                    }
                }
                // Sort by timestamp if available
                newPosts.sortByDescending { it.getTimestampLong() }
                
                allPostsList.clear()
                allPostsList.addAll(newPosts)
                filterPosts(binding.tabLayoutFeed.selectedTabPosition)
                Log.d("HomeFragment", "Real-time update: ${newPosts.size} posts")
            }

            override fun onCancelled(error: DatabaseError) {
                Log.e("HomeFragment", "Posts listener failed: ${error.message}")
            }
        }
        // Requirement: Removing complex sorting to ensure it works without indices initially
        database.child("posts").limitToLast(50).addValueEventListener(postsListener!!)
    }

    private fun PostEntity.toHikePost() = HikePost(
        postId = postId,
        userId = userId,
        userName = userName,
        userAvatar = userAvatar,
        trailName = trailName,
        trailLocation = trailLocation,
        content = content,
        imageUrl = imageUrl,
        timestamp = timestamp,
        visibility = visibility
    )

    private fun openPostDetail(postId: String) {
        val bundle = Bundle().apply {
            putString("postId", postId)
        }
        findNavController().navigate(R.id.nav_post_detail, bundle)
    }

    private fun loadMatches() {
        val currentUserId = auth.currentUser?.uid ?: return

        chatsListener?.let { database.child("likes").removeEventListener(it) }

        // Observe likes node in real-time to find bidirectional matches
        chatsListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded) return
                userMatches.clear()
                userMatches.add(currentUserId) // Always see own posts
                
                val currentLikes = snapshot.child(currentUserId).children.mapNotNull { it.key }
                for (targetUserId in currentLikes) {
                    val targetLikesMe = snapshot.child(targetUserId).child(currentUserId).exists()
                    if (targetLikesMe) {
                        userMatches.add(targetUserId)
                    }
                }
                filterPosts(binding.tabLayoutFeed.selectedTabPosition)
            }
            override fun onCancelled(error: DatabaseError) {}
        }
        database.child("likes").addValueEventListener(chatsListener!!)
    }

    private fun filterPosts(tabIndex: Int) {
        filteredPostsList.clear()
        when (tabIndex) {
            0 -> {
                // Community Tab: Public posts
                filteredPostsList.addAll(allPostsList.filter { 
                    it.visibility.lowercase() == "public" || it.visibility.isEmpty()
                })
            }
            1 -> {
                // Buddies Tab: Posts from people who are mutually matched, or current user's own posts
                filteredPostsList.addAll(allPostsList.filter { 
                    it.visibility.lowercase() == "matches" && it.userId in userMatches
                })
            }
        }
        postAdapter.updatePosts(filteredPostsList)
    }

    private fun showCreatePostBottomSheet(immediatePickImage: Boolean = false) {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_sheet_create_post, binding.root as? ViewGroup, false)
        dialog.setContentView(view)

        val etCaption = view.findViewById<EditText>(R.id.et_post_caption)
        val spinnerVisibility = view.findViewById<Spinner>(R.id.spinner_visibility)
        val btnSubmit = view.findViewById<Button>(R.id.btn_submit_post)
        val btnSelectImage = view.findViewById<Button>(R.id.btn_select_image)
        ivPreview = view.findViewById(R.id.iv_post_preview)
        cvPreview = view.findViewById(R.id.cv_preview_image)
        val btnRemoveImage = view.findViewById<ImageButton>(R.id.btn_remove_image)

        val options = arrayOf("Public Community", "Matches Only")
        val adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, options)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerVisibility.adapter = adapter

        btnSelectImage.setOnClickListener { 
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) 
        }
        btnRemoveImage.setOnClickListener { 
            selectedImageUri = null
            cvPreview?.visibility = View.GONE
        }

        btnSubmit.setOnClickListener {
            val caption = etCaption.text.toString().trim()
            val visibility = if (spinnerVisibility.selectedItemPosition == 0) "public" else "matches"

            if (caption.isEmpty() && selectedImageUri == null) {
                Toast.makeText(requireContext(), "Please add content or an image", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val inputData = Data.Builder()
                .putString("caption", caption)
                .putString("visibility", visibility)
                .putString("imageUri", selectedImageUri?.toString())
                .build()

            val postWorkRequest = OneTimeWorkRequestBuilder<PostWorker>().setInputData(inputData).build()
            WorkManager.getInstance(requireContext()).enqueue(postWorkRequest)

            selectedImageUri = null 
            dialog.dismiss()
            Toast.makeText(requireContext(), "Posting...", Toast.LENGTH_SHORT).show()
        }

        if (immediatePickImage) {
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        dialog.show()
    }

    private fun setupNavigation() {
        binding.actionSearch.setOnClickListener { findNavController().navigate(R.id.nav_search) }
        binding.actionMessages.setOnClickListener { if (auth.currentUser != null) findNavController().navigate(R.id.nav_matches) }
        binding.actionSettings.setOnClickListener { findNavController().navigate(R.id.nav_settings) }
    }

    private fun openProfile(userId: String, userName: String) {
        val bundle = Bundle().apply {
            putString("userId", userId)
            putString("userName", userName)
        }
        findNavController().navigate(R.id.nav_profile, bundle)
    }

    private fun toggleLike(post: HikePost) {
        val currentUserId = auth.currentUser?.uid ?: return
        val postRef = database.child("posts").child(post.postId).child("likes")
        postRef.child(currentUserId).get().addOnSuccessListener { snapshot ->
            if (snapshot.exists()) postRef.child(currentUserId).removeValue()
            else postRef.child(currentUserId).setValue(true)
        }
    }

    override fun onDestroyView() {
        chatsListener?.let { database.child("chats").removeEventListener(it) }
        postsListener?.let { database.child("posts").removeEventListener(it) }
        super.onDestroyView()
        ivPreview = null
        cvPreview = null
    }
}
