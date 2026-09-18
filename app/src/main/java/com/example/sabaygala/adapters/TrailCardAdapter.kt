package com.example.sabaygala.adapters

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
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
        val diffCallback = object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = trails.size
            override fun getNewListSize(): Int = newTrails.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return trails[oldItemPosition].trail.id == newTrails[newItemPosition].trail.id
            }
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                return trails[oldItemPosition] == newTrails[newItemPosition]
            }
        }
        val diffResult = DiffUtil.calculateDiff(diffCallback)
        trails = newTrails
        diffResult.dispatchUpdatesTo(this)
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
                
                // Requirement: Improved Elevation Gain labels
                trailElevation.text = itemView.context.getString(R.string.elevation_format, trail.elevation)
                trailDistance.text = itemView.context.getString(R.string.distance_km_format, trail.distanceKm.toString())
                trailTime.text = trail.estimatedTime
                
                // Requirement: Detailed Difficulty Badges (1/9 to 9/9 scale)
                trailDifficulty.text = itemView.context.getString(R.string.difficulty_scale_format, trail.difficulty, trail.difficultyScale)

                // Requirement: Standardized Difficulty Color Coding
                val difficultyColor = when {
                    trail.difficultyScale <= 3 -> R.color.forest_green
                    trail.difficultyScale <= 6 -> R.color.difficulty_intermediate
                    trail.difficultyScale <= 8 -> R.color.difficulty_advanced
                    else -> android.R.color.black
                }

                trailDifficulty.backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(itemView.context, difficultyColor)
                )

                // Requirement: Distinguish between LGU-validated and user-recorded trails
                ivValidatedBadge.visibility = if (trail.isValidated) View.VISIBLE else View.GONE
                
                // Requirement: Show if trail is available offline
                ivOfflineBadge.visibility = if (trail.isDownloaded) View.VISIBLE else View.GONE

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
