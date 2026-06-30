package com.example.floravault.ui.home

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.floravault.R
import com.example.floravault.data.local.PlantGroup
import com.example.floravault.databinding.ItemGroupPickerBinding

class GroupPickerAdapter(
    private val groups: List<PlantGroup>,
    private val onGroupClick: (PlantGroup) -> Unit
) : RecyclerView.Adapter<GroupPickerAdapter.ViewHolder>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemGroupPickerBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(groups[position])
    }

    override fun getItemCount() = groups.size

    inner class ViewHolder(private val binding: ItemGroupPickerBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(group: PlantGroup) {
            binding.tvGroupName.text = group.name
            val dp = binding.root.resources.displayMetrics.density
            val drawable = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                try {
                    setColor(Color.parseColor(group.colorHex))
                } catch (_: IllegalArgumentException) {
                    setColor(ContextCompat.getColor(binding.root.context, R.color.green_500))
                }
            }
            binding.groupColorDot.background = drawable
            binding.root.setOnClickListener { onGroupClick(group) }
        }
    }
}
