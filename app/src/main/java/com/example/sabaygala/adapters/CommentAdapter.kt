package com.example.sabaygala.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.sabaygala.R
import com.example.sabaygala.models.Comment

class CommentAdapter(
    private var comments: List<Comment>,
    private val onAvatarClick: (Comment) -> Unit
) : RecyclerView.Adapter<CommentAdapter.CommentViewHolder>() {

    fun updateComments(newComments: List<Comment>) {
        val diffCallback = object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = comments.size
            override fun getNewListSize(): Int = newComments.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return comments[oldItemPosition].commentId == newComments[newItemPosition].commentId
            }
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return comments[oldItemPosition] == newComments[newItemPosition]
            }
        }
        val diffResult = DiffUtil.calculateDiff(diffCallback)
        comments = newComments
        diffResult.dispatchUpdatesTo(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CommentViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_comment, parent, false)
        return CommentViewHolder(view)
    }

    override fun onBindViewHolder(holder: CommentViewHolder, position: Int) {
        holder.bind(comments[position], onAvatarClick)
    }

    override fun getItemCount(): Int = comments.size

    class CommentViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val ivAvatar: ImageView = itemView.findViewById(R.id.comment_user_avatar)
        private val tvName: TextView = itemView.findViewById(R.id.comment_user_name)
        private val tvText: TextView = itemView.findViewById(R.id.comment_text)

        fun bind(comment: Comment, onAvatarClick: (Comment) -> Unit) {
            tvName.text = comment.userName
            tvText.text = comment.text
            
            Glide.with(itemView.context)
                .load(comment.profileImageUrl ?: R.drawable.ic_avatar_placeholder)
                .circleCrop()
                .placeholder(R.drawable.ic_avatar_placeholder)
                .into(ivAvatar)

            ivAvatar.setOnClickListener { onAvatarClick(comment) }
        }
    }
}
