package com.example.sabaygala.adapters

import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.example.sabaygala.R
import com.example.sabaygala.databinding.ItemSosAlertBinding
import com.example.sabaygala.models.SosAlert

class AlertAdapter(
    private var alerts: List<SosAlert>,
    private val onLocateClick: (SosAlert) -> Unit,
    private val onAcknowledgeClick: (SosAlert) -> Unit
) : RecyclerView.Adapter<AlertAdapter.AlertViewHolder>() {

    class AlertViewHolder(val binding: ItemSosAlertBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AlertViewHolder {
        val binding = ItemSosAlertBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return AlertViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AlertViewHolder, position: Int) {
        val alert = alerts[position]
        holder.binding.apply {
            tvHikerName.text = alert.userName
            tvAlertType.text = root.context.getString(R.string.alert_type_format, alert.type)
            
            val timeAgo = DateUtils.getRelativeTimeSpanString(
                alert.timestamp,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS
            )
            tvAlertTime.text = timeAgo

            // If already acknowledged, hide the button or change state
            if (alert.status == "ACKNOWLEDGED") {
                btnAcknowledge.visibility = View.GONE
                tvAlertType.text = root.context.getString(R.string.alert_type_responding_format, alert.type)
            } else {
                btnAcknowledge.visibility = View.VISIBLE
            }
            
            btnViewOnMap.setOnClickListener { onLocateClick(alert) }
            btnAcknowledge.setOnClickListener { onAcknowledgeClick(alert) }
        }
    }

    override fun getItemCount(): Int = alerts.size

    fun updateAlerts(newAlerts: List<SosAlert>) {
        val diffCallback = object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = alerts.size
            override fun getNewListSize(): Int = newAlerts.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return alerts[oldItemPosition].userId == newAlerts[newItemPosition].userId
            }
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return alerts[oldItemPosition] == newAlerts[newItemPosition]
            }
        }
        val diffResult = DiffUtil.calculateDiff(diffCallback)
        alerts = newAlerts
        diffResult.dispatchUpdatesTo(this)
    }
}
