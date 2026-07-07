package com.example.floravault.ui.plant

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.floravault.R
import com.example.floravault.data.local.LogEntry
import com.example.floravault.databinding.FragmentActivityLogSheetBinding
import com.example.floravault.ui.home.HomeViewModel
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar

class ActivityLogBottomSheetFragment : BottomSheetDialogFragment() {

    private var _binding: FragmentActivityLogSheetBinding? = null
    private val binding get() = _binding!!

    private val homeViewModel: HomeViewModel by activityViewModels()
    private val plantId by lazy { requireArguments().getInt(ARG_PLANT_ID, -1) }
    private val plantName by lazy { requireArguments().getString(ARG_PLANT_NAME, "") ?: "" }

    private val timelineAdapter = RootTimelineAdapter()
    private var allLogs = listOf<LogEntry>()
    private var activeFilter = "All"

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentActivityLogSheetBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(
                com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let {
                val behavior = BottomSheetBehavior.from(it)
                val maxHeight = (resources.displayMetrics.heightPixels * 0.75).toInt()
                it.layoutParams.height = maxHeight
                behavior.peekHeight = maxHeight
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
            }
        }
        return dialog
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.tvSheetTitle.text = if (plantName.isNotBlank()) "$plantName's Activity Log"
            else "Activity Log"

        binding.rvTimeline.layoutManager = LinearLayoutManager(requireContext())
        binding.rvTimeline.adapter = timelineAdapter
        binding.rvTimeline.addItemDecoration(RootTimelineDecoration(requireContext()))

        homeViewModel.repository.getLogsForPlant(plantId).observe(viewLifecycleOwner) { logs ->
            allLogs = logs
            applyFilter(activeFilter)
        }

        binding.chipGroupFilter.setOnCheckedStateChangeListener { _, checkedIds ->
            activeFilter = when (checkedIds.firstOrNull()) {
                R.id.chipFilterWater -> "Water"
                R.id.chipFilterFertilize -> "Fertilize"
                R.id.chipFilterHealth -> "Health"
                R.id.chipFilterOther -> "Other"
                else -> "All"
            }
            applyFilter(activeFilter)
        }

        binding.btnLogActivitySheet.setOnClickListener { showLogActivityDialog() }
    }

    private fun applyFilter(filter: String) {
        val filtered = when (filter) {
            "Water" -> allLogs.filter { it.action.contains("water", ignoreCase = true) }
            "Fertilize" -> allLogs.filter { it.action.contains("fertil", ignoreCase = true) }
            "Health" -> allLogs.filter { it.action.startsWith("Health Check") }
            "Other" -> allLogs.filter {
                !it.action.contains("water", ignoreCase = true) &&
                    !it.action.contains("fertil", ignoreCase = true) &&
                    !it.action.startsWith("Health Check")
            }
            else -> allLogs
        }
        val isEmpty = filtered.isEmpty()
        binding.layoutEmpty.isVisible = isEmpty
        binding.rvTimeline.isVisible = !isEmpty
        timelineAdapter.submitLogs(filtered)
    }

    private fun showLogActivityDialog() {
        val options = arrayOf("Watered", "Fertilized", "Repotted", "Pruned", "Moved location", "Other")
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Log Activity")
            .setItems(options) { _, which ->
                homeViewModel.logActivity(plantId, options[which])
                Snackbar.make(binding.root, "${options[which]} logged", Snackbar.LENGTH_SHORT).show()
            }
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "ActivityLogSheet"
        private const val ARG_PLANT_ID = "plantId"
        private const val ARG_PLANT_NAME = "plantName"

        fun newInstance(plantId: Int, plantName: String = "") = ActivityLogBottomSheetFragment().apply {
            arguments = Bundle().apply {
                putInt(ARG_PLANT_ID, plantId)
                putString(ARG_PLANT_NAME, plantName)
            }
        }
    }
}
