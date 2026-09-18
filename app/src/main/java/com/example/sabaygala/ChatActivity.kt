package com.example.sabaygala

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.sabaygala.adapters.ChatAdapter
import com.example.sabaygala.databinding.ActivityChatBinding
import com.example.sabaygala.models.ChatMessage
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*

class ChatActivity : AppCompatActivity() {

    private lateinit var binding: ActivityChatBinding
    private lateinit var adapter: ChatAdapter
    private val messagesList = mutableListOf<ChatMessage>()
    private var chatRoomId: String = ""
    private var otherUserId: String = ""
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityChatBinding.inflate(layoutInflater)
        setContentView(binding.root)

        otherUserId = intent.getStringExtra("otherUserId") ?: ""
        val otherUserName = intent.getStringExtra("otherUserName") ?: "Chat"
        val currentUserId = FirebaseAuth.getInstance().currentUser?.uid ?: ""

        if (otherUserId.isEmpty() || currentUserId.isEmpty()) {
            finish()
            return
        }

        // Clean up the name if it contains "SabayGala"
        val displayName = if (otherUserName.startsWith("SabayGala ")) {
            otherUserName.replaceFirst("SabayGala ", "")
        } else {
            otherUserName
        }
        binding.chatUserName.text = displayName
        
        // Consistent ChatRoom ID generation
        chatRoomId = if (currentUserId < otherUserId) "${currentUserId}_${otherUserId}" else "${otherUserId}_${currentUserId}"

        adapter = ChatAdapter(messagesList)
        binding.chatRecyclerView.layoutManager = LinearLayoutManager(this).apply {
            stackFromEnd = true
        }
        binding.chatRecyclerView.adapter = adapter

        loadMessages()

        binding.chatSendBtn.setOnClickListener {
            val text = binding.chatInput.text.toString().trim()
            if (text.isNotEmpty()) {
                sendMessage(text, currentUserId)
            }
        }
        
        setSupportActionBar(binding.chatToolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.chatToolbar.setNavigationOnClickListener { finish() }
    }

    private fun loadMessages() {
        val database = FirebaseDatabase.getInstance(DB_URL).reference
        database.child("chats").child(chatRoomId).child("messages")
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    messagesList.clear()
                    for (messageSnap in snapshot.children) {
                        val message = messageSnap.getValue(ChatMessage::class.java)
                        if (message != null) {
                            messagesList.add(message)
                        }
                    }
                    adapter.updateMessages(messagesList)
                    if (messagesList.isNotEmpty()) {
                        binding.chatRecyclerView.scrollToPosition(messagesList.size - 1)
                    }
                }

                override fun onCancelled(error: DatabaseError) {
                    Toast.makeText(this@ChatActivity, "Failed to load messages", Toast.LENGTH_SHORT).show()
                }
            })
    }

    private fun sendMessage(text: String, senderId: String) {
        val database = FirebaseDatabase.getInstance(DB_URL).reference
        val messageId = database.child("chats").child(chatRoomId).child("messages").push().key ?: return
        
        val message = ChatMessage(messageId, senderId, text, System.currentTimeMillis())
        
        database.child("chats").child(chatRoomId).child("messages").child(messageId).setValue(message)
            .addOnSuccessListener {
                binding.chatInput.text.clear()
            }
            .addOnFailureListener {
                Toast.makeText(this, "Failed to send message", Toast.LENGTH_SHORT).show()
            }
    }
}
