package com.example.floravault.ui.catalog

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.floravault.R
import com.example.floravault.data.local.displayName
import com.example.floravault.databinding.ItemGardenCatalogPlantBinding
import java.io.File

class GardenCatalogPlantAdapter(
    private val onAddClick: (GardenPlantCatalogState) -> Unit,
    private val onViewInCatalogClick: (GardenPlantCatalogState) -> Unit,
    private val onBlankSpeciesClick: () -> Unit
) : ListAdapter<GardenPlantCatalogState, GardenCatalogPlantAdapter.PlantViewHolder>(StateDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PlantViewHolder {
        val binding = ItemGardenCatalogPlantBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return PlantViewHolder(binding)
    }

    override fun onBindViewHolder(holder: PlantViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class PlantViewHolder(
        private val binding: ItemGardenCatalogPlantBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(state: GardenPlantCatalogState) {
            val plant = state.plant
            val context = binding.root.context

            binding.tvPlantName.text = plant.displayName()

            val hasSpecies = plant.species.isNotBlank()
            binding.tvPlantSpecies.text = if (hasSpecies) plant.species else "No species info"

            if (plant.photoUri.isNotBlank()) {
                val source: Any = if (plant.photoUri.startsWith("/")) {
                    File(plant.photoUri)
                } else {
                    plant.photoUri.toUri()
                }
                Glide.with(binding.ivPlantPhoto.context)
                    .load(source)
                    .centerCrop()
                    .placeholder(R.drawable.ic_leaf_placeholder)
                    .into(binding.ivPlantPhoto)
            } else {
                binding.ivPlantPhoto.setImageResource(R.drawable.ic_leaf_placeholder)
            }

            if (!hasSpecies) {
                binding.rowContent.alpha = 0.5f
                binding.chipStatus.visibility = android.view.View.GONE
                binding.rowContent.setOnClickListener { onBlankSpeciesClick() }
            } else {
                binding.rowContent.alpha = 1f
                binding.chipStatus.visibility = android.view.View.VISIBLE
                if (state.isInCatalog) {
                    binding.chipStatus.text = "✓ In Catalog"
                    binding.chipStatus.chipBackgroundColor =
                        ContextCompat.getColorStateList(context, android.R.color.transparent)
                    binding.chipStatus.chipStrokeWidth = 1.5f * context.resources.displayMetrics.density
                    binding.chipStatus.chipStrokeColor =
                        ContextCompat.getColorStateList(context, R.color.green_500)
                    binding.chipStatus.setTextColor(ContextCompat.getColor(context, R.color.green_700))
                    binding.rowContent.setOnClickListener { onViewInCatalogClick(state) }
                } else {
                    binding.chipStatus.text = "Add"
                    binding.chipStatus.chipBackgroundColor =
                        ContextCompat.getColorStateList(context, R.color.green_500)
                    binding.chipStatus.chipStrokeWidth = 0f
                    binding.chipStatus.setTextColor(ContextCompat.getColor(context, android.R.color.white))
                    binding.rowContent.setOnClickListener { onAddClick(state) }
                }
            }
        }
    }
}

private class StateDiffCallback : DiffUtil.ItemCallback<GardenPlantCatalogState>() {
    override fun areItemsTheSame(oldItem: GardenPlantCatalogState, newItem: GardenPlantCatalogState) =
        oldItem.plant.id == newItem.plant.id

    override fun areContentsTheSame(oldItem: GardenPlantCatalogState, newItem: GardenPlantCatalogState) =
        oldItem == newItem
}
