package com.example.floravault.ui.home

import android.app.Dialog
import androidx.appcompat.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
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
    private var selectedSymbol = "CIRCLE"
    private var onGroupCreated: ((name: String, colorHex: String, symbol: String) -> Unit)? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogCreateGroupBinding.inflate(layoutInflater)
        buildColorPicker()
        buildSymbolPicker()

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
                onGroupCreated?.invoke(name, selectedColorHex, selectedSymbol)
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
                setOnClickListener {
                    selectedSymbol = symbolKey
                    refreshSymbolPicker()
                }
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
        iv.setColorFilter(
            if (isSelected) ContextCompat.getColor(requireContext(), R.color.green_500)
            else ContextCompat.getColor(requireContext(), android.R.color.darker_gray),
            android.graphics.PorterDuff.Mode.SRC_IN
        )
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
            "CIRCLE" to R.drawable.ic_group_circle,
            "STAR" to R.drawable.ic_group_star,
            "HEART" to R.drawable.ic_group_heart,
            "DIAMOND" to R.drawable.ic_group_diamond,
            "LEAF" to R.drawable.ic_group_leaf
        )

        fun show(
            fm: FragmentManager,
            onGroupCreated: (name: String, colorHex: String, symbol: String) -> Unit
        ) {
            CreateGroupDialogFragment().apply {
                setOnGroupCreatedListener(onGroupCreated)
            }.show(fm, "CreateGroupDialog")
        }
    }

    fun setOnGroupCreatedListener(listener: (name: String, colorHex: String, symbol: String) -> Unit) {
        onGroupCreated = listener
    }
}
