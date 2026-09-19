package com.example.sabaygala.fragments

import android.os.Bundle
import android.view.View
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.Glide
import com.example.sabaygala.R
import com.example.sabaygala.adapters.CommentAdapter
import com.example.sabaygala.databinding.FragmentPostDetailBinding
import com.example.sabaygala.models.Comment
import com.example.sabaygala.models.HikePost
import com.example.sabaygala.ui.BaseFragment
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import java.util.*

class PostDetailFragment : BaseFragment<FragmentPostDetailBinding>(FragmentPostDetailBinding::inflate) {
    
    private lateinit var auth: FirebaseAuth
    private lateinit var database: DatabaseReference
    private lateinit var commentAdapter: CommentAdapter
    private val commentsList = mutableListOf<Comment>()
    
    private var postId: String? = null
    // Unified URL format (no trailing slash)
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        postId = arguments?.getString("postId")
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        
        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL).reference

        setupRecyclerView()
        loadPostDetails()
        loadComments()

        binding.toolbarDetail.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.btnDetailSendComment.setOnClickListener {
            val content = binding.etDetailCommentInput.text.toString().trim()
            if (content.isNotEmpty()) postComment(content)
        }
    }

    private fun setupRecyclerView() {
        commentAdapter = CommentAdapter(commentsList, onAvatarClick = { comment ->
            openProfile(comment.userId)
        })
        binding.rvDetailComments.layoutManager = LinearLayoutManager(requireContext())
        binding.rvDetailComments.adapter = commentAdapter
    }

    private fun openProfile(userId: String) {
        // Updated profile navigation if using NavController
        val bundle = Bundle().apply { putString("userId", userId) }
        // Note: PostDetailFragment seems to use manual fragment transactions in some places 
        // but HomeFragment uses NavController. Consider standardizing if navigation fails.
        val fragment = ProfileFragment().apply {
            arguments = bundle
        }
        parentFragmentManager.beginTransaction()
            .replace(R.id.fragment_container, fragment)
            .addToBackStack(null)
            .commit()
    }

    private fun loadPostDetails() {
        val id = postId ?: return
        database.child("posts").child(id).addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded) return
                val post = snapshot.getValue(HikePost::class.java) ?: return
                
                binding.tvDetailUserName.text = post.userName
                binding.tvDetailDate.text = if (post.hikeDate.isNotEmpty()) "${post.hikeDate} · ${post.hikeTime}" else "Just now"
                binding.tvDetailContent.text = post.getDisplayContent()

                Glide.with(this@PostDetailFragment)
                    .load(post.userAvatar)
                    .placeholder(R.drawable.ic_avatar_placeholder)
                    .circleCrop()
                    .into(binding.ivDetailAvatar)

                val imageUrl = post.getDisplayImageUrl()
                if (!imageUrl.isNullOrEmpty()) {
                    Glide.with(this@PostDetailFragment)
                        .load(imageUrl)
                        .into(binding.ivMaximizedPostImage)
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    private fun loadComments() {
        val id = postId ?: return
        database.child("posts").child(id).child("comments")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (!isAdded) return
                    commentsList.clear()
                    for (commentSnapshot in snapshot.children) {
                        val comment = commentSnapshot.getValue(Comment::class.java)
                        comment?.let { commentsList.add(it) }
                    }
                    commentAdapter.updateComments(commentsList)
                }
                override fun onCancelled(error: DatabaseError) {}
            })
    }

    private fun postComment(content: String) {
        val id = postId ?: return
        val currentUserId = auth.currentUser?.uid ?: return
        val commentId = database.child("posts").child(id).child("comments").push().key ?: return

        // FIXED: Changed "users" to "hikers" to match Firebase structure
        database.child("hikers").child(currentUserId).get().addOnSuccessListener { userSnapshot ->
            val name = userSnapshot.child("fullname").value?.toString() ?: "Hiker"
            val avatar = userSnapshot.child("profileImageUrl").value?.toString()

            val comment = Comment(
                commentId = commentId,
                userId = currentUserId,
                userName = name,
                profileImageUrl = avatar,
                text = content,
                timestamp = System.currentTimeMillis()
            )

            database.child("posts").child(id).child("comments").child(commentId).setValue(comment)
                .addOnSuccessListener {
                    if (isAdded && _binding != null) {
                        binding.etDetailCommentInput.text?.clear()
                    }
                }
        }
    }

    companion object {
        fun newInstance(postId: String): PostDetailFragment {
            val fragment = PostDetailFragment()
            val args = Bundle()
            args.putString("postId", postId)
            fragment.arguments = args
            return fragment
        }
    }
}
