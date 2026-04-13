package com.example.sabaygala.adapters

import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.sabaygala.R
import com.example.sabaygala.models.ChatMessage
import com.google.firebase.auth.FirebaseAuth

class ChatAdapter(private val messages: List<ChatMessage>) :
    RecyclerView.Adapter<ChatAdapter.ChatViewHolder>() {

    class ChatViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val text: TextView = itemView.findViewById(R.id.message_text)
        val container: LinearLayout = itemView.findViewById(R.id.message_container)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChatViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_chat_message, parent, false)
        return ChatViewHolder(view)
    }

    override fun onBindViewHolder(holder: ChatViewHolder, position: Int) {
        val message = messages[position]
        holder.text.text = message.text
        
        val currentUserId = FirebaseAuth.getInstance().currentUser?.uid
        if (message.senderId == currentUserId) {
            holder.container.gravity = Gravity.END
            holder.text.setBackgroundResource(R.drawable.my_message_background)
        } else {
            holder.container.gravity = Gravity.START
            holder.text.setBackgroundResource(R.drawable.comment_background)
        }
    }

    override fun getItemCount() = messages.size
}