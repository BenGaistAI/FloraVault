package com.example.floravault.ui.home

import android.app.Dialog
import android.app.TimePickerDialog
import androidx.appcompat.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import com.example.floravault.R
import com.example.floravault.databinding.DialogCreateGroupBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

data class GroupCreationResult(
    val name: String,
    val colorHex: String,
    val symbol: String,
    val notificationsEnabled: Boolean,
    val reminderMode: String,
    val intervalDays: Int,
    val hour: Int,
    val minute: Int,
    val reminderDays: String
)

class CreateGroupDialogFragment : DialogFragment() {

    private var _binding: DialogCreateGroupBinding? = null
    private val binding get() = _binding!!

    private var selectedColorHex = GROUP_COLORS[4]
    private var selectedSymbol = "CIRCLE"

    private var intervalDays = 7
    private var waterHour = 9
    private var waterMinute = 0

    private var onGroupCreated: ((GroupCreationResult) -> Unit)? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogCreateGroupBinding.inflate(layoutInflater)
        buildColorPicker()
        buildSymbolPicker()
        setupReminderSection()

        return MaterialAlertDialogBuilder(requireContext())
            .setTitle("Create Group")
            .setView(binding.root)
            .setPositiveButton("Create", null)
            .setNegativeButton("Cancel", null)
            .create()
    }

    override fun onStart() {
        super.onStart()
        (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            val name = binding.etGroupName.text?.toString()?.trim().orEmpty()
            if (name.isBlank()) {
                binding.tilGroupName.error = "Enter a group name"
            } else {
                binding.tilGroupName.error = null
                onGroupCreated?.invoke(buildResult(name))
                dismiss()
            }
        }
    }

    private fun buildResult(name: String): GroupCreationResult {
        val notifEnabled = binding.switchNotifications.isChecked
        val mode = if (!notifEnabled) "NONE" else when (binding.toggleReminderMode.checkedButtonId) {
            R.id.btnModeCycle -> "CYCLE"
            R.id.btnModeScheduled -> "TIME_BASED"
            else -> "NONE"
        }
        val days = listOf(
            binding.chipMon to 1, binding.chipTue to 2, binding.chipWed to 3,
            binding.chipThu to 4, binding.chipFri to 5, binding.chipSat to 6,
            binding.chipSun to 7
        ).filter { (chip, _) -> chip.isChecked }.joinToString(",") { (_, d) -> d.toString() }

        return GroupCreationResult(
            name = name,
            colorHex = selectedColorHex,
            symbol = selectedSymbol,
            notificationsEnabled = notifEnabled,
            reminderMode = mode,
            intervalDays = intervalDays,
            hour = waterHour,
            minute = waterMinute,
            reminderDays = days
        )
    }

    // ── Color picker ──────────────────────────────────────────────────────────

    private fun buildColorPicker() {
        val dp = resources.displayMetrics.density
        val size = (32 * dp).toInt()
        val margin = (8 * dp).toInt()
        GROUP_COLORS.forEach { colorHex ->
            val circle = View(requireContext()).apply {
                layoutParams = ViewGroup.MarginLayoutParams(size, size).apply {
                    setMargins(margin, margin, margin, margin)
                }
                background = buildCircleDrawable(colorHex, colorHex == selectedColorHex)
                setOnClickListener { selectedColorHex = colorHex; refreshColorPicker(); refreshSymbolPicker() }
            }
            binding.colorPickerRow.addView(circle)
        }
    }

    private fun refreshColorPicker() {
        GROUP_COLORS.forEachIndexed { i, colorHex ->
            binding.colorPickerRow.getChildAt(i)?.background =
                buildCircleDrawable(colorHex, colorHex == selectedColorHex)
        }
    }

    private fun buildCircleDrawable(colorHex: String, isSelected: Boolean): GradientDrawable {
        val dp = resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            try { setColor(Color.parseColor(colorHex)) }
            catch (_: IllegalArgumentException) {
                setColor(ContextCompat.getColor(requireContext(), R.color.green_500))
            }
            setStroke(
                if (isSelected) (2.5f * dp).toInt() else (1f * dp).toInt(),
                if (isSelected) 0xFF000000.toInt() else 0x44000000
            )
        }
    }

    // ── Symbol picker ─────────────────────────────────────────────────────────

    private fun buildSymbolPicker() {
        val dp = resources.displayMetrics.density
        val size = (36 * dp).toInt()
        val margin = (10 * dp).toInt()
        GROUP_SYMBOLS.forEach { (symbolKey, drawableRes) ->
            val iv = ImageView(requireContext()).apply {
                layoutParams = ViewGroup.MarginLayoutParams(size, size).apply {
                    setMargins(margin, margin, margin, margin)
                }
                setImageResource(drawableRes)
                applySymbolTint(this, symbolKey == selectedSymbol)
                setOnClickListener { selectedSymbol = symbolKey; refreshSymbolPicker() }
            }
            binding.symbolPickerRow.addView(iv)
        }
    }

    private fun refreshSymbolPicker() {
        GROUP_SYMBOLS.forEachIndexed { i, (symbolKey, _) ->
            val iv = binding.symbolPickerRow.getChildAt(i) as? ImageView ?: return@forEachIndexed
            applySymbolTint(iv, symbolKey == selectedSymbol)
        }
    }

    private fun applySymbolTint(iv: ImageView, isSelected: Boolean) {
        iv.alpha = if (isSelected) 1f else 0.3f
        val color = if (isSelected) {
            try { Color.parseColor(selectedColorHex) }
            catch (_: IllegalArgumentException) { ContextCompat.getColor(requireContext(), R.color.green_500) }
        } else {
            ContextCompat.getColor(requireContext(), android.R.color.darker_gray)
        }
        iv.setColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN)
    }

    // ── Reminder section ──────────────────────────────────────────────────────

    private fun setupReminderSection() {
        binding.toggleReminderMode.check(R.id.btnModeNone)
        updateTimeButton()

        binding.switchNotifications.setOnCheckedChangeListener { _, checked ->
            binding.layoutReminderConfig.isVisible = checked
        }

        binding.toggleReminderMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            binding.layoutCycleSettings.isVisible = checkedId == R.id.btnModeCycle
            binding.layoutScheduledSettings.isVisible = checkedId == R.id.btnModeScheduled
        }

        binding.btnCycleDecrement.setOnClickListener {
            if (intervalDays > 1) { intervalDays--; binding.tvCycleDays.text = "$intervalDays days" }
        }
        binding.btnCycleIncrement.setOnClickListener {
            intervalDays++; binding.tvCycleDays.text = "$intervalDays days"
        }

        binding.btnWaterTime.setOnClickListener {
            TimePickerDialog(requireContext(), { _, h, m ->
                waterHour = h; waterMinute = m; updateTimeButton()
            }, waterHour, waterMinute, false).show()
        }
    }

    private fun updateTimeButton() {
        val amPm = if (waterHour < 12) "AM" else "PM"
        val h = if (waterHour % 12 == 0) 12 else waterHour % 12
        binding.btnWaterTime.text = "💧 %d:%02d %s".format(h, waterMinute, amPm)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        val GROUP_COLORS = listOf(
            "#F44336", "#E91E63", "#9C27B0", "#673AB7",
            "#4CAF50", "#2196F3", "#FF9800", "#795548"
        )

        val GROUP_SYMBOLS = listOf(
            "CIRCLE"  to R.drawable.ic_group_circle,
            "STAR"    to R.drawable.ic_group_star,
            "HEART"   to R.drawable.ic_group_heart,
            "DIAMOND" to R.drawable.ic_group_diamond,
            "LEAF"    to R.drawable.ic_group_leaf
        )

        fun show(fm: FragmentManager, onGroupCreated: (GroupCreationResult) -> Unit) {
            CreateGroupDialogFragment().apply {
                setOnGroupCreatedListener(onGroupCreated)
            }.show(fm, "CreateGroupDialog")
        }
    }

    fun setOnGroupCreatedListener(listener: (GroupCreationResult) -> Unit) {
        onGroupCreated = listener
    }
}
