package com.example.floravault.ui.home

import android.app.Dialog
import androidx.appcompat.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import com.example.floravault.R
import com.example.floravault.databinding.DialogCreateGroupBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class CreateGroupDialogFragment : DialogFragment() {

    private var _binding: DialogCreateGroupBinding? = null
    private val binding get() = _binding!!

    private var selectedColorHex = GROUP_COLORS[4] // default green
    private var onGroupCreated: ((name: String, colorHex: String) -> Unit)? = null

    // Use onCreateDialog only — do NOT override onCreateView, which would overwrite _binding
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogCreateGroupBinding.inflate(layoutInflater)
        buildColorPicker()

        return MaterialAlertDialogBuilder(requireContext())
            .setTitle("Create Group")
            .setView(binding.root)
            .setPositiveButton("Create", null) // null — we override in onStart to prevent auto-dismiss on error
            .setNegativeButton("Cancel", null)
            .create()
    }

    override fun onStart() {
        super.onStart()
        // Override positive button click here to control dismiss manually
        (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            val name = binding.etGroupName.text?.toString()?.trim().orEmpty()
            if (name.isBlank()) {
                binding.tilGroupName.error = "Enter a group name"
            } else {
                binding.tilGroupName.error = null
                onGroupCreated?.invoke(name, selectedColorHex)
                dismiss()
            }
        }
    }

    private fun buildColorPicker() {
        val dp = resources.displayMetrics.density
        val size = (32 * dp).toInt()
        val margin = (8 * dp).toInt()

        GROUP_COLORS.forEach { colorHex ->
            val circle = View(requireContext()).apply {
                layoutParams = ViewGroup.MarginLayoutParams(size, size).apply {
                    setMargins(margin, margin, margin, margin)
                }
                background = buildCircleDrawable(colorHex, isSelected = colorHex == selectedColorHex)
                setOnClickListener {
                    selectedColorHex = colorHex
                    refreshColorPicker()
                }
            }
            binding.colorPickerRow.addView(circle)
        }
    }

    private fun refreshColorPicker() {
        GROUP_COLORS.forEachIndexed { i, colorHex ->
            val child = binding.colorPickerRow.getChildAt(i) ?: return@forEachIndexed
            child.background = buildCircleDrawable(colorHex, isSelected = colorHex == selectedColorHex)
        }
    }

    private fun buildCircleDrawable(colorHex: String, isSelected: Boolean): GradientDrawable {
        val dp = resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            try {
                setColor(Color.parseColor(colorHex))
            } catch (_: IllegalArgumentException) {
                setColor(ContextCompat.getColor(requireContext(), R.color.green_500))
            }
            if (isSelected) {
                setStroke((2.5f * dp).toInt(), 0xFF000000.toInt())
            } else {
                setStroke((1f * dp).toInt(), 0x44000000)
            }
        }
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

        fun show(
            fm: FragmentManager,
            onGroupCreated: (name: String, colorHex: String) -> Unit
        ) {
            CreateGroupDialogFragment().apply {
                setOnGroupCreatedListener(onGroupCreated)
            }.show(fm, "CreateGroupDialog")
        }
    }

    fun setOnGroupCreatedListener(listener: (name: String, colorHex: String) -> Unit) {
        onGroupCreated = listener
    }
}
