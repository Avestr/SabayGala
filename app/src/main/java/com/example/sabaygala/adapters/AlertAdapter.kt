package com.sabaygala.app.adapters

import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.sabaygala.app.databinding.ItemSosAlertBinding
import com.sabaygala.app.models.SosAlert

class AlertAdapter(
    private var alerts: List<SosAlert>,
    private val onLocateClick: (SosAlert) -> Unit,
    private val onAcknowledgeClick: (SosAlert) -> Unit
) : RecyclerView.Adapter<AlertAdapter.AlertViewHolder>() {

    inner class AlertViewHolder(val binding: ItemSosAlertBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AlertViewHolder {
        val binding = ItemSosAlertBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return AlertViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AlertViewHolder, position: Int) {
        val alert = alerts[position]
        holder.binding.apply {
            tvHikerName.text = alert.userName
            tvAlertType.text = "Type: ${alert.type}"
            
            val timeAgo = DateUtils.getRelativeTimeSpanString(
                alert.timestamp,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS
            )
            tvAlertTime.text = timeAgo

            // If already acknowledged, hide the button or change state
            if (alert.status == "ACKNOWLEDGED") {
                btnAcknowledge.visibility = View.GONE
                tvAlertType.text = "Type: ${alert.type} (Responding...)"
            } else {
                btnAcknowledge.visibility = View.VISIBLE
            }
            
            btnViewOnMap.setOnClickListener { onLocateClick(alert) }
            btnAcknowledge.setOnClickListener { onAcknowledgeClick(alert) }
        }
    }

    override fun getItemCount(): Int = alerts.size

    fun updateAlerts(newAlerts: List<SosAlert>) {
        alerts = newAlerts
        notifyDataSetChanged()
    }
}
