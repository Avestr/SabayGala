package com.example.sabaygala.fragments

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.sabaygala.R
import com.example.sabaygala.adapters.CommentAdapter
import com.example.sabaygala.adapters.PostAdapter
import com.example.sabaygala.databinding.FragmentHomeBinding
import com.example.sabaygala.models.Comment
import com.example.sabaygala.models.HikePost
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import com.google.firebase.storage.FirebaseStorage
import java.util.*

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private lateinit var database: DatabaseReference
    private lateinit var auth: FirebaseAuth
    private lateinit var storage: FirebaseStorage
    private val postsList = mutableListOf<HikePost>()
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/"
    private val STORAGE_BUCKET = "gs://sabaygala.firebasestorage.app"

    private var selectedImageUri: Uri? = null
    private lateinit var postAdapter: PostAdapter

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            selectedImageUri = it
            updatePostPreviewUI(it)
        }
    }

    // Reference to active BottomSheet views
    private var ivPostPreview: ImageView? = null
    private var cvPreviewImage: MaterialCardView? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        auth = FirebaseAuth.getInstance()
        database = FirebaseDatabase.getInstance(DB_URL).reference
        storage = FirebaseStorage.getInstance(STORAGE_BUCKET)

        setupRecyclerView()
        loadPosts()

        // Navigation for Top Bar Icons
        binding.actionSearch.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace(R.id.fragment_container, SearchFragment())
                .addToBackStack(null)
                .commit()
        }

        binding.actionMessages.setOnClickListener {
            if (auth.currentUser != null) {
                parentFragmentManager.beginTransaction()
                    .replace(R.id.fragment_container, MatchesFragment())
                    .addToBackStack(null)
                    .commit()
            } else {
                Toast.makeText(requireContext(), "Please login to see messages", Toast.LENGTH_SHORT).show()
            }
        }

        binding.actionNotifications.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace(R.id.fragment_container, NotificationsFragment())
                .addToBackStack(null)
                .commit()
        }

        binding.actionSettings.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace(R.id.fragment_container, SettingsFragment())
                .addToBackStack(null)
                .commit()
        }

        binding.composerAvatar.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .replace(R.id.fragment_container, ProfileFragment())
                .addToBackStack(null)
                .commit()
        }

        // Trigger the new Post UI
        binding.postInput.setOnClickListener { showCreatePostBottomSheet() }
        binding.imagePickerBtn.setOnClickListener { showCreatePostBottomSheet(true) }
        binding.postBtn.setOnClickListener { showCreatePostBottomSheet() }
    }

    private fun setupRecyclerView() {
        postAdapter = PostAdapter(
            posts = postsList,
            onLikeClick = { post -> toggleLike(post) },
            onCommentClick = { post -> openComments(post) },
            onShareClick = { post -> sharePost(post) },
            onAvatarClick = { post ->
                val fragment = ProfileFragment.newInstance(post.userId, post.userName)
                parentFragmentManager.beginTransaction()
                    .replace(R.id.fragment_container, fragment)
                    .addToBackStack(null)
                    .commit()
            }
        )
        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerView.adapter = postAdapter
    }

    private fun showCreatePostBottomSheet(immediatePickImage: Boolean = false) {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_sheet_create_post, null)
        dialog.setContentView(view)

        cvPreviewImage = view.findViewById(R.id.cv_preview_image)
        ivPostPreview = view.findViewById(R.id.iv_post_preview)
        val btnSelectImage = view.findViewById<Button>(R.id.btn_select_image)
        val btnRemoveImage = view.findViewById<ImageButton>(R.id.btn_remove_image)
        val etCaption = view.findViewById<EditText>(R.id.et_post_caption)
        val btnSubmit = view.findViewById<Button>(R.id.btn_submit_post)

        selectedImageUri = null

        btnSelectImage.setOnClickListener {
            pickImage.launch("image/*")
        }

        btnRemoveImage.setOnClickListener {
            selectedImageUri = null
            cvPreviewImage?.visibility = View.GONE
        }

        btnSubmit.setOnClickListener {
            val caption = etCaption.text.toString().trim()
            if (caption.isEmpty() && selectedImageUri == null) {
                Toast.makeText(requireContext(), "Please add a photo or a caption", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (selectedImageUri != null) {
                uploadImageAndCreatePost(selectedImageUri!!, caption, dialog)
            } else {
                createPost(caption, null, dialog)
            }
        }

        if (immediatePickImage) {
            pickImage.launch("image/*")
        }

        dialog.show()
    }

    private fun updatePostPreviewUI(uri: Uri) {
        cvPreviewImage?.visibility = View.VISIBLE
        ivPostPreview?.setImageURI(uri)
    }

    private fun loadPosts() {
        database.child("posts").orderByChild("timestamp")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (!isAdded) return
                    postsList.clear()
                    for (postSnapshot in snapshot.children) {
                        val post = postSnapshot.getValue(HikePost::class.java)?.copy(postId = postSnapshot.key ?: "")
                        if (post != null) {
                            postsList.add(0, post)
                        }
                    }
                    postAdapter.updatePosts(postsList)
                }

                override fun onCancelled(error: DatabaseError) {
                    if (isAdded) Toast.makeText(requireContext(), "Failed to load posts", Toast.LENGTH_SHORT).show()
                }
            })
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

    private fun openComments(post: HikePost) {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_sheet_comments, null)
        dialog.setContentView(view)

        val rvComments = view.findViewById<RecyclerView>(R.id.comments_recycler_view)
        val etComment = view.findViewById<EditText>(R.id.comment_input)
        val btnSend = view.findViewById<ImageButton>(R.id.send_comment_btn)

        val commentsList = mutableListOf<Comment>()
        val commentAdapter = CommentAdapter(commentsList) { comment ->
            dialog.dismiss()
            val fragment = ProfileFragment.newInstance(comment.userId, comment.userName)
            parentFragmentManager.beginTransaction()
                .replace(R.id.fragment_container, fragment)
                .addToBackStack(null)
                .commit()
        }
        rvComments.layoutManager = LinearLayoutManager(requireContext())
        rvComments.adapter = commentAdapter

        database.child("posts").child(post.postId).child("comments")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    commentsList.clear()
                    for (commentSnapshot in snapshot.children) {
                        val comment = commentSnapshot.getValue(Comment::class.java)
                        comment?.let { commentsList.add(it) }
                    }
                    commentAdapter.updateComments(commentsList)
                }
                override fun onCancelled(error: DatabaseError) {}
            })

        btnSend.setOnClickListener {
            val text = etComment.text.toString().trim()
            if (text.isNotEmpty()) {
                val currentUser = auth.currentUser ?: return@setOnClickListener
                database.child("users").child(currentUser.uid).get().addOnSuccessListener { userSnapshot ->
                    val name = userSnapshot.child("fullname").value?.toString() ?: currentUser.displayName ?: "User"
                    val avatar = userSnapshot.child("profileImageUrl").value?.toString()
                    
                    val commentId = database.child("posts").child(post.postId).child("comments").push().key ?: return@addOnSuccessListener
                    val comment = Comment(
                        commentId = commentId,
                        userId = currentUser.uid,
                        userName = name,
                        profileImageUrl = avatar,
                        text = text,
                        timestamp = System.currentTimeMillis()
                    )
                    database.child("posts").child(post.postId).child("comments").child(commentId).setValue(comment)
                    etComment.text.clear()
                }
            }
        }
        dialog.show()
    }

    private fun sharePost(post: HikePost) {
        val shareIntent = Intent().apply {
            action = Intent.ACTION_SEND
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "${post.userName} posted: ${post.getDisplayContent()}\nJoin SabayGala to see more!")
        }
        startActivity(Intent.createChooser(shareIntent, "Share post via"))
    }

    private fun uploadImageAndCreatePost(imageUri: Uri, caption: String, dialog: BottomSheetDialog) {
        val fileName = "${UUID.randomUUID()}.jpg"
        val ref = storage.reference.child("post_images/$fileName")
        
        Toast.makeText(requireContext(), "Sharing your adventure...", Toast.LENGTH_SHORT).show()
        
        ref.putFile(imageUri).continueWithTask { task ->
            if (!task.isSuccessful) task.exception?.let { throw it }
            ref.downloadUrl
        }.addOnCompleteListener { task ->
            if (task.isSuccessful) {
                createPost(caption, task.result.toString(), dialog)
            } else {
                Toast.makeText(requireContext(), "Upload failed: ${task.exception?.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun createPost(content: String, imageUrl: String? = null, dialog: BottomSheetDialog? = null) {
        val currentUser = auth.currentUser ?: return
        
        database.child("users").child(currentUser.uid).get().addOnSuccessListener { userSnapshot ->
            val name = userSnapshot.child("fullname").value?.toString() ?: currentUser.displayName ?: "Anonymous"
            val avatar = userSnapshot.child("profileImageUrl").value?.toString()
            val postId = database.child("posts").push().key ?: return@addOnSuccessListener

            val post = HikePost(
                postId = postId,
                userId = currentUser.uid,
                userName = name,
                userAvatar = avatar,
                content = content,
                imageUrl = imageUrl,
                timestamp = ServerValue.TIMESTAMP
            )

            database.child("posts").child(postId).setValue(post)
                .addOnSuccessListener {
                    dialog?.dismiss()
                    Toast.makeText(requireContext(), "Adventure shared!", Toast.LENGTH_SHORT).show()
                }
                .addOnFailureListener {
                    Toast.makeText(requireContext(), "Error: ${it.message}", Toast.LENGTH_SHORT).show()
                }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
