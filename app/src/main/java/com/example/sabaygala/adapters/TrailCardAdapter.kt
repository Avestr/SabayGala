package com.example.sabaygala.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.sabaygala.R
import com.example.sabaygala.data.TrailWithNodesAndEdges
import com.example.sabaygala.databinding.ItemTrailCardBinding

class TrailCardAdapter(
    private var trails: List<TrailWithNodesAndEdges>,
    private val onItemClick: (TrailWithNodesAndEdges) -> Unit
) : RecyclerView.Adapter<TrailCardAdapter.ViewHolder>() {

    fun updateTrails(newTrails: List<TrailWithNodesAndEdges>) {
        trails = newTrails
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemTrailCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(trails[position])
    }

    override fun getItemCount(): Int = trails.size

    inner class ViewHolder(private val binding: ItemTrailCardBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(trailWithNodes: TrailWithNodesAndEdges) {
            binding.apply {
                val trail = trailWithNodes.trail
                trailName.text = trail.name
                trailLocation.text = trail.location
                trailElevation.text = "${trail.elevation}m"
                trailDistance.text = "${trail.distanceKm} km"
                trailTime.text = trail.estimatedTime
                trailDifficulty.text = trail.difficulty

                Glide.with(itemView.context)
                    .load(trail.imageUrl ?: R.drawable.ic_trail_placeholder)
                    .placeholder(R.drawable.ic_trail_placeholder)
                    .into(trailImage)

                root.setOnClickListener {
                    onItemClick(trailWithNodes)
                }
            }
        }
    }
}
