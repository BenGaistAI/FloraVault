package com.example.floravault.ui.plant

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.floravault.databinding.FragmentPlantActivityLogBinding
import com.example.floravault.ui.home.HomeViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar

class PlantActivityLogFragment : Fragment() {

    private var _binding: FragmentPlantActivityLogBinding? = null
    private val binding get() = _binding!!

    private val homeViewModel: HomeViewModel by activityViewModels()
    private val plantId by lazy { arguments?.getInt("plantId", -1) ?: -1 }
    private val timelineAdapter = PlantActivityLogAdapter()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPlantActivityLogBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        binding.rvTimeline.layoutManager = LinearLayoutManager(requireContext())
        binding.rvTimeline.adapter = timelineAdapter

        homeViewModel.repository.getLogsForPlant(plantId)
            .observe(viewLifecycleOwner) { logs ->
                val isEmpty = logs.isEmpty()
                binding.layoutEmpty.isVisible = isEmpty
                binding.rvTimeline.isVisible = !isEmpty
                // Logs come ordered newest-first from the DAO; display in that order
                // so the timeline reads top = most recent
                timelineAdapter.submitList(logs)
            }

        binding.fabLogActivity.setOnClickListener { showLogActivityDialog() }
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
}
