package com.example.floravault.ui.plant

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.example.floravault.R
import com.example.floravault.data.local.LogEntry
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class RootTimelineAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    sealed class TimelineItem {
        data class Header(val label: String) : TimelineItem()
        data class Entry(val log: LogEntry) : TimelineItem()
    }

    private var items = listOf<TimelineItem>()

    fun submitLogs(logs: List<LogEntry>) {
        items = buildTimeline(logs)
        notifyDataSetChanged()
    }

    fun getItems(): List<TimelineItem> = items

    private fun buildTimeline(logs: List<LogEntry>): List<TimelineItem> {
        val result = mutableListOf<TimelineItem>()
        val now = System.currentTimeMillis()
        var currentGroup = ""
        for (log in logs) {
            val group = getDateGroup(log.timestamp, now)
            if (group != currentGroup) {
                currentGroup = group
                result.add(TimelineItem.Header(group))
            }
            result.add(TimelineItem.Entry(log))
        }
        return result
    }

    private fun getDateGroup(timestamp: Long, now: Long): String {
        val daysDiff = TimeUnit.MILLISECONDS.toDays(now - timestamp)
        val nowCal = Calendar.getInstance()
        val logCal = Calendar.getInstance().also { it.timeInMillis = timestamp }
        return when {
            daysDiff < 7 -> "This Week"
            daysDiff < 14 -> "Last Week"
            nowCal.get(Calendar.YEAR) == logCal.get(Calendar.YEAR) &&
                nowCal.get(Calendar.MONTH) == logCal.get(Calendar.MONTH) -> "This Month"
            else -> "Older"
        }
    }

    override fun getItemViewType(position: Int): Int = when (items[position]) {
        is TimelineItem.Header -> VIEW_TYPE_DATE_HEADER
        is TimelineItem.Entry -> VIEW_TYPE_LOG_ENTRY
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            VIEW_TYPE_DATE_HEADER -> HeaderViewHolder(
                inflater.inflate(R.layout.item_log_date_header, parent, false)
            )
            else -> EntryViewHolder(
                inflater.inflate(R.layout.item_log_entry, parent, false)
            )
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is TimelineItem.Header -> (holder as HeaderViewHolder).bind(item)
            is TimelineItem.Entry -> (holder as EntryViewHolder).bind(item.log)
        }
    }

    override fun getItemCount(): Int = items.size

    inner class HeaderViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val tvDateGroup: TextView = view.findViewById(R.id.tvDateGroup)
        fun bind(item: TimelineItem.Header) { tvDateGroup.text = item.label }
    }

    inner class EntryViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val tvIcon: TextView = view.findViewById(R.id.tvActionIcon)
        private val tvAction: TextView = view.findViewById(R.id.tvActionText)
        private val tvTimestamp: TextView = view.findViewById(R.id.tvTimestamp)
        private val tvNotes: TextView = view.findViewById(R.id.tvNotes)

        fun bind(log: LogEntry) {
            tvIcon.text = iconFor(log.action)
            tvAction.text = log.action
            tvTimestamp.text = formatTimestamp(log.timestamp)
            // Health check notes hold the full serialized result (JSON) for the detail screen —
            // the action text ("Health Check: Healthy") already summarizes it for the timeline.
            val isHealthCheck = log.action.startsWith("Health Check")
            if (log.notes.isNotBlank() && !isHealthCheck) {
                tvNotes.isVisible = true
                tvNotes.text = log.notes
            } else {
                tvNotes.isVisible = false
            }
        }
    }

    private fun iconFor(action: String): String = when {
        action.contains("water", ignoreCase = true) -> "💧"
        action.contains("fertil", ignoreCase = true) -> "🌱"
        action.contains("repot", ignoreCase = true) -> "🪴"
        action.contains("prun", ignoreCase = true) -> "✂️"
        action.contains("moved", ignoreCase = true) || action.contains("location", ignoreCase = true) -> "📍"
        action.startsWith("Health Check") -> "🔍"
        else -> "📝"
    }

    private fun formatTimestamp(timestamp: Long): String {
        val now = System.currentTimeMillis()
        val days = TimeUnit.MILLISECONDS.toDays(now - timestamp)
        val timeFmt = SimpleDateFormat("h:mm a", Locale.US)
        return when {
            days == 0L -> "Today at ${timeFmt.format(Date(timestamp))}"
            days == 1L -> "Yesterday at ${timeFmt.format(Date(timestamp))}"
            days < 7L -> "$days days ago at ${timeFmt.format(Date(timestamp))}"
            else -> SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(timestamp))
        }
    }

    companion object {
        const val VIEW_TYPE_DATE_HEADER = 0
        const val VIEW_TYPE_LOG_ENTRY = 1
    }
}
