package com.example.floravault.ui.marketplace

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.floravault.R
import com.example.floravault.data.local.CachedStore
import com.example.floravault.databinding.ItemStoreResultBinding
import com.google.android.material.chip.Chip
import java.util.Locale

class StoreResultsAdapter(
    private val distanceKmFor: (CachedStore) -> Double,
    private val onCallClick: (CachedStore) -> Unit,
    private val onWebsiteClick: (CachedStore) -> Unit,
    private val onDirectionsClick: (CachedStore) -> Unit,
    private val onNeedsDetails: (CachedStore) -> Unit
) : ListAdapter<CachedStore, StoreResultsAdapter.StoreViewHolder>(StoreDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StoreViewHolder {
        val binding = ItemStoreResultBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return StoreViewHolder(binding)
    }

    override fun onBindViewHolder(holder: StoreViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    fun indexOfPlaceId(placeId: String): Int = currentList.indexOfFirst { it.placeId == placeId }

    inner class StoreViewHolder(
        private val binding: ItemStoreResultBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(store: CachedStore) {
            val context = binding.root.context
            binding.tvStoreName.text = store.name.ifBlank { "Unnamed store" }
            binding.chipStoreType.text = storeTypeLabel(store.storeType)

            binding.tvRating.isVisible = store.rating > 0f
            binding.tvRating.text = "★ %.1f (%d reviews)".format(Locale.US, store.rating, store.userRatingsTotal)

            binding.tvDistance.text = "%.1f km away".format(Locale.US, distanceKmFor(store))

            when (store.isOpen) {
                true -> {
                    binding.chipOpenStatus.isVisible = true
                    binding.chipOpenStatus.text = "Open Now"
                    binding.chipOpenStatus.chipBackgroundColor =
                        ContextCompat.getColorStateList(context, R.color.green_500)
                }
                false -> {
                    binding.chipOpenStatus.isVisible = true
                    binding.chipOpenStatus.text = "Closed"
                    binding.chipOpenStatus.chipBackgroundColor =
                        ContextCompat.getColorStateList(context, R.color.red_500)
                }
                null -> binding.chipOpenStatus.isVisible = false
            }

            val products = store.likelyProducts.take(4)
            binding.tvLikelyCarriesLabel.isVisible = products.isNotEmpty()
            binding.scrollLikelyProducts.isVisible = products.isNotEmpty()
            binding.chipGroupLikelyProducts.removeAllViews()
            products.forEach { product ->
                val chip = Chip(context).apply {
                    text = product
                    isCheckable = false
                    isClickable = false
                    textSize = 11f
                }
                binding.chipGroupLikelyProducts.addView(chip)
            }

            binding.btnCall.isVisible = !store.phoneNumber.isNullOrBlank()
            binding.btnCall.setOnClickListener { onCallClick(store) }

            binding.btnWebsite.isVisible = !store.website.isNullOrBlank()
            binding.btnWebsite.setOnClickListener { onWebsiteClick(store) }

            binding.btnDirections.setOnClickListener { onDirectionsClick(store) }

            if (store.phoneNumber == null && store.website == null) {
                onNeedsDetails(store)
            }
        }

        private fun storeTypeLabel(storeType: String): String {
            val emoji = when {
                storeType.contains("pet", true) -> "🐾"
                storeType.contains("garden", true) || storeType.contains("nursery", true) -> "🌱"
                storeType.contains("hardware", true) || storeType.contains("home improvement", true) -> "🔨"
                storeType.contains("aquarium", true) -> "🐠"
                storeType.contains("pharmacy", true) -> "💊"
                storeType.contains("florist", true) -> "💐"
                storeType.contains("farmers", true) -> "🧺"
                storeType.contains("supermarket", true) -> "🛒"
                else -> "🏬"
            }
            return "$emoji ${storeType.replaceFirstChar { it.uppercase() }}"
        }
    }
}

private class StoreDiffCallback : DiffUtil.ItemCallback<CachedStore>() {
    override fun areItemsTheSame(oldItem: CachedStore, newItem: CachedStore) = oldItem.placeId == newItem.placeId
    override fun areContentsTheSame(oldItem: CachedStore, newItem: CachedStore) = oldItem == newItem
}
