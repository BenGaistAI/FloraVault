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
import com.example.floravault.data.local.CatalogPhoto
import com.example.floravault.databinding.ItemCatalogPhotoBinding
import com.example.floravault.ui.settings.PrivacySettings
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CatalogPhotoAdapter(
    private val onPhotoClick: (CatalogPhoto) -> Unit,
    private val onPhotoLongPress: (CatalogPhoto) -> Unit
) : ListAdapter<CatalogPhoto, CatalogPhotoAdapter.PhotoViewHolder>(PhotoDiffCallback()) {

    private val dateFormat = SimpleDateFormat("d MMM yyyy", Locale.US)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PhotoViewHolder {
        val binding = ItemCatalogPhotoBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return PhotoViewHolder(binding)
    }

    override fun onBindViewHolder(holder: PhotoViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class PhotoViewHolder(
        private val binding: ItemCatalogPhotoBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(photo: CatalogPhoto) {
            binding.tvPhotoDate.isVisible = PrivacySettings.showDatesInCatalog(binding.root.context)
            binding.tvPhotoDate.text = dateFormat.format(Date(photo.dateTaken))
            binding.tvProfileBadge.isVisible = photo.isProfilePhoto

            val source: Any = if (photo.photoUri.startsWith("/")) {
                File(photo.photoUri)
            } else {
                photo.photoUri.toUri()
            }
            Glide.with(binding.ivPhoto.context)
                .load(source)
                .centerCrop()
                .placeholder(R.drawable.ic_leaf_placeholder)
                .into(binding.ivPhoto)

            binding.root.setOnClickListener { onPhotoClick(photo) }
            binding.root.setOnLongClickListener { onPhotoLongPress(photo); true }
        }
    }
}

private class PhotoDiffCallback : DiffUtil.ItemCallback<CatalogPhoto>() {
    override fun areItemsTheSame(oldItem: CatalogPhoto, newItem: CatalogPhoto) = oldItem.id == newItem.id
    override fun areContentsTheSame(oldItem: CatalogPhoto, newItem: CatalogPhoto) = oldItem == newItem
}
