package com.example.floravault.ui.plant

import android.view.LayoutInflater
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
import java.util.concurrent.TimeUnit

class LogEntryAdapter : ListAdapter<LogEntry, LogEntryAdapter.ViewHolder>(DIFF) {

    inner class ViewHolder(parent: ViewGroup) : RecyclerView.ViewHolder(
        LayoutInflater.from(parent.context).inflate(R.layout.item_log_entry, parent, false)
    ) {
        val icon: TextView = itemView.findViewById(R.id.tvActionIcon)
        val action: TextView = itemView.findViewById(R.id.tvActionText)
        val timestamp: TextView = itemView.findViewById(R.id.tvTimestamp)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(parent)

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val entry = getItem(position)
        holder.icon.text = iconFor(entry.action)
        holder.action.text = entry.action
        holder.timestamp.text = formatTimestamp(entry.timestamp)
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

    private fun formatTimestamp(timestamp: Long): String {
        val now = System.currentTimeMillis()
        val diff = now - timestamp
        val days = TimeUnit.MILLISECONDS.toDays(diff)
        val timeFmt = SimpleDateFormat("h:mm a", Locale.US)
        return when {
            days == 0L -> "Today at ${timeFmt.format(Date(timestamp))}"
            days == 1L -> "Yesterday at ${timeFmt.format(Date(timestamp))}"
            days < 7L -> "$days days ago"
            else -> SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(timestamp))
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<LogEntry>() {
            override fun areItemsTheSame(a: LogEntry, b: LogEntry) = a.id == b.id
            override fun areContentsTheSame(a: LogEntry, b: LogEntry) = a == b
        }
    }
}
