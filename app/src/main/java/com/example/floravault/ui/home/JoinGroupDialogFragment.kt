package com.example.floravault.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.floravault.data.local.PlantGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class JoinGroupDialogFragment : DialogFragment() {

    private var groups: List<PlantGroup> = emptyList()
    private var onGroupSelected: ((Long) -> Unit)? = null
    private var onCreateNew: (() -> Unit)? = null
    private var onRemoveFromGroup: (() -> Unit)? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): android.app.Dialog {
        val context = requireContext()
        val items = buildList {
            add("➕  Create new group")
            if (groups.isNotEmpty()) add("✕  Remove from group")
            groups.forEach { add("${it.name}") }
        }.toTypedArray()

        return MaterialAlertDialogBuilder(context)
            .setTitle("Add to Group")
            .setItems(items) { _, which ->
                when {
                    which == 0 -> {
                        dismiss()
                        onCreateNew?.invoke()
                    }
                    groups.isNotEmpty() && which == 1 -> {
                        dismiss()
                        onRemoveFromGroup?.invoke()
                    }
                    else -> {
                        val groupIndex = if (groups.isNotEmpty()) which - 2 else which - 1
                        if (groupIndex >= 0 && groupIndex < groups.size) {
                            dismiss()
                            onGroupSelected?.invoke(groups[groupIndex].id)
                        }
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .create()
    }

    companion object {
        private const val TAG = "JoinGroupDialog"

        fun show(
            fm: FragmentManager,
            groups: List<PlantGroup>,
            onGroupSelected: (Long) -> Unit,
            onCreateNew: () -> Unit,
            onRemoveFromGroup: () -> Unit
        ) {
            val dialog = JoinGroupDialogFragment().apply {
                this.groups = groups
                this.onGroupSelected = onGroupSelected
                this.onCreateNew = onCreateNew
                this.onRemoveFromGroup = onRemoveFromGroup
            }
            dialog.show(fm, TAG)
        }
    }
}
