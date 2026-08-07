package com.example.floravault.ui.catalog

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.floravault.R
import com.example.floravault.data.local.CatalogSpecies
import com.example.floravault.databinding.ItemCatalogSpeciesBinding
import com.example.floravault.ui.settings.PrivacySettings
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CatalogSpeciesAdapter(
    private val onSpeciesClick: (CatalogSpecies) -> Unit
) : ListAdapter<CatalogSpecies, CatalogSpeciesAdapter.SpeciesViewHolder>(SpeciesDiffCallback()) {

    private val dateFormat = SimpleDateFormat("d MMM yyyy", Locale.US)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SpeciesViewHolder {
        val binding = ItemCatalogSpeciesBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return SpeciesViewHolder(binding)
    }

    override fun onBindViewHolder(holder: SpeciesViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class SpeciesViewHolder(
        private val binding: ItemCatalogSpeciesBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(species: CatalogSpecies) {
            val context = binding.root.context
            binding.tvScientificName.text = species.scientificName
            binding.tvCommonName.text = species.commonName.ifBlank { "No common name" }

            val showDates = PrivacySettings.showDatesInCatalog(context)
            binding.tvDateIdentified.isVisible = showDates
            binding.tvDateIdentified.text = "📅 ${dateFormat.format(Date(species.dateFirstIdentified))}"

            val showLocation = PrivacySettings.showLocationInCatalog(context)
            if (showLocation && !species.locationName.isNullOrBlank()) {
                binding.tvLocation.isVisible = true
                binding.tvLocation.text = "📍 ${species.locationName}"
            } else {
                binding.tvLocation.isVisible = false
            }

            if (species.profilePhotoUri.isNotBlank()) {
                val source: Any = if (species.profilePhotoUri.startsWith("/")) {
                    File(species.profilePhotoUri)
                } else {
                    species.profilePhotoUri.toUri()
                }
                Glide.with(binding.ivSpeciesPhoto.context)
                    .load(source)
                    .centerCrop()
                    .placeholder(R.drawable.ic_leaf_placeholder)
                    .into(binding.ivSpeciesPhoto)
            } else {
                binding.ivSpeciesPhoto.setImageResource(R.drawable.ic_leaf_placeholder)
            }

            binding.rowContent.setOnClickListener { onSpeciesClick(species) }
        }
    }
}

private class SpeciesDiffCallback : DiffUtil.ItemCallback<CatalogSpecies>() {
    override fun areItemsTheSame(oldItem: CatalogSpecies, newItem: CatalogSpecies) = oldItem.id == newItem.id
    override fun areContentsTheSame(oldItem: CatalogSpecies, newItem: CatalogSpecies) = oldItem == newItem
}
