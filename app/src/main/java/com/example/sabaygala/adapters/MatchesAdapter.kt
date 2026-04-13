package com.example.sabaygala.adapters

import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.sabaygala.ChatActivity
import com.example.sabaygala.R
import com.example.sabaygala.models.UserMatch

class MatchesAdapter(private val matches: List<UserMatch>) :
    RecyclerView.Adapter<MatchesAdapter.MatchViewHolder>() {

    class MatchViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val name: TextView = itemView.findViewById(R.id.match_name)
        val lastMessage: TextView = itemView.findViewById(R.id.last_message)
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

        holder.itemView.setOnClickListener {
            val intent = Intent(holder.itemView.context, ChatActivity::class.java)
            intent.putExtra("otherUserId", match.userId)
            intent.putExtra("otherUserName", match.fullname)
            holder.itemView.context.startActivity(intent)
        }
    }

    override fun getItemCount() = matches.size
}