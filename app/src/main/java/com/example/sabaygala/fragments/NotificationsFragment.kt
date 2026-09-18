package com.example.sabaygala.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.sabaygala.R
import com.example.sabaygala.databinding.FragmentNotificationsBinding
import com.example.sabaygala.ui.BaseFragment
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*

/**
 * Fragment that displays a list of personalized notifications for the hiker.
 * Includes SOS responses, hazard confirmations, and buddy invites.
 */
class NotificationsFragment : BaseFragment<FragmentNotificationsBinding>(FragmentNotificationsBinding::inflate) {

    private val notificationsList = mutableListOf<NotificationModel>()
    private lateinit var adapter: NotificationsAdapter
    private val DB_URL = "https://sabaygala-default-rtdb.asia-southeast1.firebasedatabase.app/"

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        adapter = NotificationsAdapter(notificationsList)
        binding.notificationsRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.notificationsRecyclerView.adapter = adapter

        loadNotifications()
    }

    private fun loadNotifications() {
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val database = FirebaseDatabase.getInstance(DB_URL).reference.child("notifications").child(userId)

        database.addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!isAdded) return
                notificationsList.clear()
                for (notifSnap in snapshot.children) {
                    val notif = notifSnap.getValue(NotificationModel::class.java)
                    notif?.let { notificationsList.add(0, it) }
                }
                
                // Requirement: Modern UI Empty State
                if (notificationsList.isEmpty()) {
                    binding.emptyNotificationsLayout.visibility = View.VISIBLE
                    binding.notificationsRecyclerView.visibility = View.GONE
                } else {
                    binding.emptyNotificationsLayout.visibility = View.GONE
                    binding.notificationsRecyclerView.visibility = View.VISIBLE
                }
                adapter.updateNotifications(notificationsList)
            }

            override fun onCancelled(error: DatabaseError) {}
        })
    }

    data class NotificationModel(
        val id: String = "",
        val title: String = "",
        val message: String = "",
        val timestamp: Long = 0,
        val type: String = "info" // types: 'sos_reply', 'hazard_alert', 'buddy_invite', 'info'
    )

    inner class NotificationsAdapter(private var list: List<NotificationModel>) :
        RecyclerView.Adapter<NotificationsAdapter.NotifViewHolder>() {

        fun updateNotifications(newList: List<NotificationModel>) {
            val diffCallback = object : DiffUtil.Callback() {
                override fun getOldListSize(): Int = list.size
                override fun getNewListSize(): Int = newList.size
                override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                    return list[oldItemPosition].id == newList[newItemPosition].id
                }
                override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                    return list[oldItemPosition] == newList[newItemPosition]
                }
            }
            val diffResult = DiffUtil.calculateDiff(diffCallback)
            list = newList.toList()
            diffResult.dispatchUpdatesTo(this)
        }

        inner class NotifViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val title: TextView = v.findViewById(R.id.notif_title)
            val msg: TextView = v.findViewById(R.id.notif_message)
            val time: TextView = v.findViewById(R.id.notif_time)
            val icon: ImageView = v.findViewById(R.id.notif_icon)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NotifViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_notification, parent, false)
            return NotifViewHolder(view)
        }

        override fun onBindViewHolder(holder: NotifViewHolder, position: Int) {
            val item = list[position]
            holder.title.text = item.title
            holder.msg.text = item.message
            holder.time.text = android.text.format.DateFormat.format("MMM dd, hh:mm a", item.timestamp)
            
            // Requirement: Visual cue for different alert types
            val iconRes = when (item.type) {
                "sos_reply" -> R.drawable.ic_safety
                "hazard_alert" -> R.drawable.ic_hazard_warning
                "buddy_invite" -> R.drawable.ic_hiker_buddy
                else -> R.drawable.ic_notifications
            }
            holder.icon.setImageResource(iconRes)
        }

        override fun getItemCount() = list.size
    }
}
