package com.example.sabaygala.adapters

import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.sabaygala.ChatActivity
import com.example.sabaygala.R
import com.example.sabaygala.models.UserMatch

class MatchesAdapter(private var matches: List<UserMatch>) :
    RecyclerView.Adapter<MatchesAdapter.MatchViewHolder>() {

    fun updateMatches(newMatches: List<UserMatch>) {
        val diffCallback = object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = matches.size
            override fun getNewListSize(): Int = newMatches.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return matches[oldItemPosition].userId == newMatches[newItemPosition].userId
            }
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return matches[oldItemPosition] == newMatches[newItemPosition]
            }
        }
        val diffResult = DiffUtil.calculateDiff(diffCallback)
        matches = newMatches.toList()
        diffResult.dispatchUpdatesTo(this)
    }

    class MatchViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val name: TextView = itemView.findViewById(R.id.match_name)
        val lastMessage: TextView = itemView.findViewById(R.id.last_message)
        val profileImage: ImageView = itemView.findViewById(R.id.match_profile_image)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MatchViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_match, parent, false)
        return MatchViewHolder(view)
    }

    override fun onBindViewHolder(holder: MatchViewHolder, position: Int) {
        val match = matches[position]
        holder.name.text = match.fullname
        holder.lastMessage.text = match.lastMessage

        Glide.with(holder.itemView.context)
            .load(match.profileImageUrl)
            .placeholder(R.drawable.ic_avatar_placeholder)
            .into(holder.profileImage)

        holder.itemView.setOnClickListener {
            val intent = Intent(holder.itemView.context, ChatActivity::class.java)
            intent.putExtra("otherUserId", match.userId)
            intent.putExtra("otherUserName", match.fullname)
            holder.itemView.context.startActivity(intent)
        }
    }

    override fun getItemCount() = matches.size
}
