package com.example.sabaygala.adapters

import android.graphics.PorterDuff
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.sabaygala.R
import com.example.sabaygala.models.HikePost
import com.google.firebase.auth.FirebaseAuth

class PostAdapter(
    private var posts: List<HikePost>,
    private val onLikeClick: (HikePost) -> Unit,
    private val onCommentClick: (HikePost) -> Unit,
    private val onShareClick: (HikePost) -> Unit,
    private val onAvatarClick: (HikePost) -> Unit
) : RecyclerView.Adapter<PostAdapter.ViewHolder>() {

    private val currentUserId = FirebaseAuth.getInstance().currentUser?.uid ?: ""

    fun updatePosts(newPosts: List<HikePost>) {
        posts = newPosts
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_post, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(posts[position])
    }

    override fun getItemCount(): Int = posts.size

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val ivUserAvatar: ImageView = itemView.findViewById(R.id.ivUserAvatar)
        private val tvUserName: TextView = itemView.findViewById(R.id.tvUserName)
        private val tvDateTime: TextView = itemView.findViewById(R.id.tvDateTime)
        private val tvDifficulty: TextView = itemView.findViewById(R.id.tvDifficulty)
        private val tvContent: TextView = itemView.findViewById(R.id.tvContent)
        private val ivPostImage: ImageView = itemView.findViewById(R.id.ivPostImage)
        private val heroImageContainer: View = itemView.findViewById(R.id.heroImageContainer)
        private val tvTrailName: TextView = itemView.findViewById(R.id.tvTrailName)
        private val tvTrailLocation: TextView = itemView.findViewById(R.id.tvTrailLocation)
        private val ivLike: ImageView = itemView.findViewById(R.id.ivLike)
        private val tvLikeCount: TextView = itemView.findViewById(R.id.tvLikeCount)
        private val tvCommentCount: TextView = itemView.findViewById(R.id.tvCommentCount)
        private val llLike: LinearLayout = itemView.findViewById(R.id.llLike)
        private val llComment: LinearLayout = itemView.findViewById(R.id.llComment)
        private val llShare: LinearLayout = itemView.findViewById(R.id.llShare)

        fun bind(post: HikePost) {
            tvUserName.text = post.userName
            tvDateTime.text = if (post.hikeDate.isNotEmpty()) "${post.hikeDate} · ${post.hikeTime}" else "Just now"
            tvContent.text = post.getDisplayContent()

            // Profile Click Handlers
            ivUserAvatar.setOnClickListener { onAvatarClick(post) }
            tvUserName.setOnClickListener { onAvatarClick(post) }

            // User Avatar
            if (!post.userAvatar.isNullOrEmpty()) {
                Glide.with(itemView.context)
                    .load(post.userAvatar)
                    .placeholder(R.drawable.ic_avatar_placeholder)
                    .circleCrop()
                    .into(ivUserAvatar)
            } else {
                ivUserAvatar.setImageResource(R.drawable.ic_avatar_placeholder)
            }

            // Handle image
            val imageUrl = post.getDisplayImageUrl()
            if (!imageUrl.isNullOrEmpty()) {
                heroImageContainer.visibility = View.VISIBLE
                Glide.with(itemView.context)
                    .load(imageUrl)
                    .placeholder(R.drawable.ic_trail_placeholder)
                    .into(ivPostImage)
                
                tvTrailName.text = post.trailName
                tvTrailLocation.text = post.trailLocation
                
                tvDifficulty.visibility = if (post.difficulty.isNotEmpty()) View.VISIBLE else View.GONE
                tvDifficulty.text = post.difficulty
                
                val difficultyColor = when (post.difficulty) {
                    "Advanced", "Expert" -> R.color.difficulty_advanced
                    "Intermediate" -> R.color.difficulty_intermediate
                    else -> R.color.difficulty_beginner
                }
                tvDifficulty.setBackgroundResource(R.drawable.bg_difficulty_chip)
                tvDifficulty.background?.setColorFilter(
                    ContextCompat.getColor(itemView.context, difficultyColor),
                    PorterDuff.Mode.SRC_IN
                )
            } else {
                heroImageContainer.visibility = View.GONE
                tvDifficulty.visibility = View.GONE
            }

            // Like state
            val isLiked = post.isUserLiked(currentUserId)
            ivLike.setImageResource(if (isLiked) R.drawable.ic_like_filled else R.drawable.ic_like_border)
            ivLike.setColorFilter(
                ContextCompat.getColor(itemView.context,
                    if (isLiked) R.color.like_red else R.color.gray),
                PorterDuff.Mode.SRC_IN
            )
            tvLikeCount.text = post.getLikeCount().toString()

            tvCommentCount.text = post.getCommentCount().toString()

            llLike.setOnClickListener { onLikeClick(post) }
            llComment.setOnClickListener { onCommentClick(post) }
            llShare.setOnClickListener { onShareClick(post) }
        }
    }
}
