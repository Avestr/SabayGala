package com.example.sabaygala.adapters

import android.content.Intent
import android.graphics.PorterDuff
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.example.sabaygala.R
import com.example.sabaygala.models.HikePost
import com.google.firebase.auth.FirebaseAuth

class PostAdapter(
    initialPosts: List<HikePost>,
    private val onLikeClick: (HikePost) -> Unit,
    private val onCommentClick: (HikePost) -> Unit,
    private val onPostClick: (HikePost) -> Unit,
    private val onAvatarClick: (HikePost) -> Unit
) : RecyclerView.Adapter<PostAdapter.ViewHolder>() {

    private var posts: List<HikePost> = initialPosts.toList()
    private val currentUserId = FirebaseAuth.getInstance().currentUser?.uid ?: ""

    fun updatePosts(newPosts: List<HikePost>) {
        val oldList = posts
        // Create a copy of the new list to ensure DiffUtil works correctly
        val newList = newPosts.toList()
        
        val diffCallback = PostDiffCallback(oldList, newList)
        val diffResult = DiffUtil.calculateDiff(diffCallback)
        
        posts = newList
        diffResult.dispatchUpdatesTo(this)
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
        private val llActivityMetricsContainer: View = itemView.findViewById(R.id.llActivityMetricsContainer)
        private val tvPostDistance: TextView = itemView.findViewById(R.id.tvPostDistance)
        private val tvPostElevation: TextView = itemView.findViewById(R.id.tvPostElevation)
        private val tvPostDuration: TextView = itemView.findViewById(R.id.tvPostDuration)
        private val mapRoutePreviewContainer: View = itemView.findViewById(R.id.mapRoutePreviewContainer)
        private val ivMapRoutePreview: ImageView = itemView.findViewById(R.id.ivMapRoutePreview)

        fun bind(post: HikePost) {
            tvUserName.text = post.userName
            
            // Format Timestamp or Hike Schedule
            if (post.hikeDate.isNotEmpty()) {
                tvDateTime.text = itemView.context.getString(R.string.hike_schedule_format, post.hikeDate, post.hikeTime)
            } else {
                tvDateTime.text = getRelativeTime(post.getTimestampLong())
            }

            tvContent.text = post.getDisplayContent()

            // Strava-like Activity Metrics & Map Route Preview
            if (post.distanceKm > 0.0 || post.elevationGain > 0 || post.durationMinutes > 0) {
                llActivityMetricsContainer.visibility = View.VISIBLE
                tvPostDistance.text = "%.2f km".format(post.distanceKm)
                tvPostElevation.text = "+%d m".format(post.elevationGain)
                tvPostDuration.text = formatDuration(post.durationMinutes)

                if (post.encodedPolyline.isNotEmpty()) {
                    mapRoutePreviewContainer.visibility = View.VISIBLE
                    val apiKey = itemView.context.getString(R.string.google_maps_key)
                    val staticMapUrl = "https://maps.googleapis.com/maps/api/staticmap?size=600x300&path=enc:${post.encodedPolyline}&key=$apiKey"
                    Glide.with(itemView.context)
                        .load(staticMapUrl)
                        .placeholder(R.drawable.ic_trail_placeholder)
                        .into(ivMapRoutePreview)
                    
                    mapRoutePreviewContainer.setOnClickListener { onPostClick(post) }
                } else {
                    mapRoutePreviewContainer.visibility = View.GONE
                }
            } else {
                llActivityMetricsContainer.visibility = View.GONE
            }

            // Click image to maximize
            heroImageContainer.setOnClickListener { onPostClick(post) }
            tvContent.setOnClickListener { onPostClick(post) }

            // Profile Click Handlers
            ivUserAvatar.setOnClickListener { onAvatarClick(post) }
            tvUserName.setOnClickListener { onAvatarClick(post) }

            // User Avatar
            if (!post.userAvatar.isNullOrEmpty()) {
                Glide.with(itemView.context)
                    .load(post.userAvatar)
                    .placeholder(R.drawable.ic_avatar_placeholder)
                    .error(R.drawable.ic_avatar_placeholder)
                    .diskCacheStrategy(DiskCacheStrategy.NONE)
                    .skipMemoryCache(true)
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
                @Suppress("DEPRECATION")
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
            llShare.setOnClickListener {
                val shareIntent = Intent().apply {
                    action = Intent.ACTION_SEND
                    putExtra(Intent.EXTRA_TEXT, "${post.userName} shared an adventure on SabayGala:\n\n\"${post.getDisplayContent()}\"")
                    type = "text/plain"
                }
                itemView.context.startActivity(Intent.createChooser(shareIntent, "Share Adventure via"))
            }
        }

        private fun getRelativeTime(timestamp: Long): String {
            if (timestamp == 0L) return itemView.context.getString(R.string.just_now)
            val now = System.currentTimeMillis()
            return DateUtils.getRelativeTimeSpanString(timestamp, now, DateUtils.MINUTE_IN_MILLIS).toString()
        }

        private fun formatDuration(minutes: Long): String {
            if (minutes <= 0) return "0m"
            val hours = minutes / 60
            val mins = minutes % 60
            return if (hours > 0) "${hours}h ${mins}m" else "${mins}m"
        }
    }

    class PostDiffCallback(
        private val oldList: List<HikePost>,
        private val newList: List<HikePost>
    ) : DiffUtil.Callback() {
        override fun getOldListSize(): Int = oldList.size
        override fun getNewListSize(): Int = newList.size

        override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
            return oldList[oldItemPosition].postId == newList[newItemPosition].postId
        }

        override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
            return oldList[oldItemPosition] == newList[newItemPosition]
        }
    }
}
