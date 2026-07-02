package com.example.floravault.ui.home

import android.graphics.Color
import android.graphics.PorterDuff
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.floravault.R
import com.example.floravault.data.local.Plant
import com.example.floravault.data.local.PlantGroup
import com.example.floravault.data.local.displayName
import com.example.floravault.data.local.displaySubtitle
import com.example.floravault.databinding.PlantCardItemBinding
import com.google.android.material.card.MaterialCardView

class PlantAdapter(
    private val onPlantClick: (Plant) -> Unit,
    private val onPlantLongPress: (Plant) -> Unit
) : ListAdapter<Plant, PlantAdapter.PlantViewHolder>(PlantDiffCallback()) {

    var groupMap: Map<Long, PlantGroup> = emptyMap()
    var selectedIds: Set<Int> = emptySet()
    var isSelectionMode: Boolean = false

    fun updateSelectionState(isSelection: Boolean, selected: Set<Int>) {
        val modeChanged = isSelectionMode != isSelection
        val oldSelected = selectedIds
        isSelectionMode = isSelection
        selectedIds = selected

        if (modeChanged) {
            notifyDataSetChanged()
            return
        }
        val changedIds = (oldSelected + selected).filter { id ->
            (id in oldSelected) != (id in selected)
        }.toSet()
        val list = currentList
        for (i in list.indices) {
            if (list[i].id in changedIds) notifyItemChanged(i)
        }
    }

    fun updateGroups(groups: Map<Long, PlantGroup>) {
        groupMap = groups
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PlantViewHolder {
        val binding = PlantCardItemBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return PlantViewHolder(binding)
    }

    override fun onBindViewHolder(holder: PlantViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class PlantViewHolder(
        private val binding: PlantCardItemBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(plant: Plant) {
            binding.tvPlantName.text = plant.displayName()
            binding.tvSpecies.text = plant.displaySubtitle().ifEmpty { "Unknown species" }
            bindPhoto(plant)
            bindGroupSymbol(plant)
            bindSelectionState(plant)
            bindClickListeners(plant)
        }

        private fun bindPhoto(plant: Plant) {
            if (plant.photoUri.isNotEmpty()) {
                binding.ivPlantPhoto.scaleType = ImageView.ScaleType.CENTER_CROP
                binding.ivPlantPhoto.setBackgroundColor(0)
                // Bare paths (e.g. from scanner cache) have no URI scheme, so Uri.parse() produces
                // a scheme-less URI that Glide can't load. Load as File instead.
                val source: Any = if (plant.photoUri.startsWith("/")) {
                    java.io.File(plant.photoUri)
                } else {
                    plant.photoUri.toUri()
                }
                Glide.with(binding.ivPlantPhoto.context)
                    .load(source)
                    .centerCrop()
                    .placeholder(R.drawable.ic_leaf_placeholder)
                    .into(binding.ivPlantPhoto)
            } else {
                binding.ivPlantPhoto.scaleType = ImageView.ScaleType.CENTER
                binding.ivPlantPhoto.setBackgroundColor(
                    ContextCompat.getColor(binding.ivPlantPhoto.context, R.color.green_100)
                )
                binding.ivPlantPhoto.setImageResource(R.drawable.ic_leaf_placeholder)
            }
        }

        private fun bindGroupSymbol(plant: Plant) {
            val group = plant.groupId?.let { groupMap[it] }
            if (group != null) {
                binding.ivGroupSymbol.visibility = View.VISIBLE
                binding.ivGroupSymbol.setImageResource(symbolToDrawable(group.symbol))
                try {
                    binding.ivGroupSymbol.setColorFilter(
                        Color.parseColor(group.colorHex), PorterDuff.Mode.SRC_IN
                    )
                } catch (_: IllegalArgumentException) {
                    binding.ivGroupSymbol.setColorFilter(
                        ContextCompat.getColor(binding.root.context, R.color.green_500),
                        PorterDuff.Mode.SRC_IN
                    )
                }
            } else {
                binding.ivGroupSymbol.visibility = View.GONE
                binding.ivGroupSymbol.clearColorFilter()
            }
        }

        private fun symbolToDrawable(symbol: String): Int = when (symbol) {
            "STAR"    -> R.drawable.ic_group_star
            "HEART"   -> R.drawable.ic_group_heart
            "DIAMOND" -> R.drawable.ic_group_diamond
            "LEAF"    -> R.drawable.ic_group_leaf
            else      -> R.drawable.ic_group_circle
        }

        private fun bindSelectionState(plant: Plant) {
            val isSelected = plant.id in selectedIds
            if (isSelectionMode) {
                binding.ivSelectionBadge.visibility = View.VISIBLE
                binding.ivSelectionBadge.setImageResource(
                    if (isSelected) R.drawable.ic_selection_checked
                    else R.drawable.ic_selection_unchecked
                )
                val dp = binding.root.resources.displayMetrics.density
                val card = binding.root as MaterialCardView
                if (isSelected) {
                    card.strokeWidth = (2 * dp).toInt()
                    card.strokeColor = ContextCompat.getColor(binding.root.context, R.color.green_500)
                    card.cardElevation = 4 * dp
                } else {
                    card.strokeWidth = 0
                    card.strokeColor = 0
                    card.cardElevation = 2 * dp
                }
            } else {
                binding.ivSelectionBadge.visibility = View.GONE
                val card = binding.root as MaterialCardView
                card.strokeWidth = 0
                card.strokeColor = 0
                card.cardElevation = 2 * binding.root.resources.displayMetrics.density
            }
        }

        private fun bindClickListeners(plant: Plant) {
            binding.root.setOnClickListener { onPlantClick(plant) }
            binding.root.setOnLongClickListener {
                if (!isSelectionMode) {
                    binding.root.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                }
                onPlantLongPress(plant)
                true
            }
        }
    }
}

private class PlantDiffCallback : DiffUtil.ItemCallback<Plant>() {
    override fun areItemsTheSame(oldItem: Plant, newItem: Plant) = oldItem.id == newItem.id
    override fun areContentsTheSame(oldItem: Plant, newItem: Plant) = oldItem == newItem
}
