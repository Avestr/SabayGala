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

data class UserSearchModel(
    val userId: String = "",
    val fullname: String = "",
    val avatarUrl: String? = null,
    val destination: String? = null
)

class UserAdapter(
    private var users: List<UserSearchModel>,
    private val onUserClick: (UserSearchModel) -> Unit
) : RecyclerView.Adapter<UserAdapter.ViewHolder>() {

    fun updateUsers(newUsers: List<UserSearchModel>) {
        val diffCallback = object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = users.size
            override fun getNewListSize(): Int = newUsers.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return users[oldItemPosition].userId == newUsers[newItemPosition].userId
            }
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return users[oldItemPosition] == newUsers[newItemPosition]
            }
        }
        val diffResult = DiffUtil.calculateDiff(diffCallback)
        users = newUsers
        diffResult.dispatchUpdatesTo(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_user_search, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val user = users[position]
        holder.tvName.text = user.fullname
        holder.tvDest.text = user.destination ?: "No destination set"
        
        Glide.with(holder.itemView.context)
            .load(user.avatarUrl)
            .placeholder(R.drawable.ic_avatar_placeholder)
            .circleCrop()
            .into(holder.ivAvatar)

        holder.itemView.setOnClickListener { onUserClick(user) }
    }

    override fun getItemCount() = users.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivAvatar: ImageView = view.findViewById(R.id.iv_user_avatar)
        val tvName: TextView = view.findViewById(R.id.tv_user_name)
        val tvDest: TextView = view.findViewById(R.id.tv_user_destination)
    }
}
