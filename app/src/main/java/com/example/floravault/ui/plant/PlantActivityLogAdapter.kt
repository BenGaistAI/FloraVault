package com.example.floravault.ui.plant

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.floravault.R
import com.example.floravault.data.local.LogEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PlantActivityLogAdapter : ListAdapter<LogEntry, PlantActivityLogAdapter.ViewHolder>(DIFF) {

    inner class ViewHolder(parent: ViewGroup) : RecyclerView.ViewHolder(
        LayoutInflater.from(parent.context).inflate(R.layout.item_timeline_entry, parent, false)
    ) {
        val tvDateHeader: TextView = itemView.findViewById(R.id.tvDateHeader)
        val lineTop: View = itemView.findViewById(R.id.lineTop)
        val lineBottom: View = itemView.findViewById(R.id.lineBottom)
        val tvIcon: TextView = itemView.findViewById(R.id.tvIcon)
        val tvAction: TextView = itemView.findViewById(R.id.tvAction)
        val tvTime: TextView = itemView.findViewById(R.id.tvTime)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(parent)

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val entry = getItem(position)
        val prevEntry = if (position > 0) getItem(position - 1) else null

        // Show date header when the calendar day changes
        val dateStr = formatDate(entry.timestamp)
        val prevDateStr = prevEntry?.let { formatDate(it.timestamp) }
        holder.tvDateHeader.visibility = if (dateStr != prevDateStr) View.VISIBLE else View.GONE
        holder.tvDateHeader.text = dateStr

        // Connector lines: hide top line on first item, bottom line on last item
        holder.lineTop.visibility = if (position == 0) View.INVISIBLE else View.VISIBLE
        holder.lineBottom.visibility = if (position == itemCount - 1) View.INVISIBLE else View.VISIBLE

        holder.tvIcon.text = iconFor(entry.action)
        holder.tvAction.text = entry.action
        holder.tvTime.text = formatTime(entry.timestamp)
    }

    private fun iconFor(action: String): String = when {
        action.contains("water", ignoreCase = true) -> "💧"
        action.contains("fertil", ignoreCase = true) -> "🌱"
        action.contains("repot", ignoreCase = true) -> "🪴"
        action.contains("prun", ignoreCase = true) -> "✂️"
        action.contains("moved", ignoreCase = true) || action.contains("location", ignoreCase = true) -> "📍"
        action.contains("disease", ignoreCase = true) || action.contains("scan", ignoreCase = true) -> "🔍"
        else -> "📝"
    }

    private fun formatDate(timestamp: Long): String =
        SimpleDateFormat("MMMM d, yyyy", Locale.US).format(Date(timestamp))

    private fun formatTime(timestamp: Long): String =
        SimpleDateFormat("h:mm a", Locale.US).format(Date(timestamp))

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<LogEntry>() {
            override fun areItemsTheSame(a: LogEntry, b: LogEntry) = a.id == b.id
            override fun areContentsTheSame(a: LogEntry, b: LogEntry) = a == b
        }
    }
}
