package com.example.floravault.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.floravault.data.local.Plant
import com.example.floravault.databinding.FragmentGroupReminderBinding
import com.example.floravault.databinding.ItemChecklistPlantBinding
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

class GroupReminderFragment : Fragment() {

    private var _binding: FragmentGroupReminderBinding? = null
    private val binding get() = _binding!!
    private val viewModel: HomeViewModel by activityViewModels()

    private val checkedPlantIds = mutableSetOf<Int>()
    private val adapter = ChecklistAdapter()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentGroupReminderBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.recyclerChecklist.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerChecklist.adapter = adapter

        val groupId = arguments?.getLong("groupId", -1L) ?: -1L
        if (groupId <= 0L) {
            findNavController().navigateUp()
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            val group = viewModel.repository.getGroupById(groupId)
            binding.toolbar.title = "${group?.name ?: "Group"} — Watering Checklist"

            val plants = viewModel.repository.getPlantsByGroup(groupId)
            checkedPlantIds.addAll(plants.map { it.id })
            adapter.submitList(plants)
        }

        binding.btnConfirmWatering.setOnClickListener {
            if (checkedPlantIds.isEmpty()) {
                Snackbar.make(binding.root, "Select at least one plant", Snackbar.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            viewLifecycleOwner.lifecycleScope.launch {
                checkedPlantIds.forEach { plantId -> viewModel.repository.logWatering(plantId) }
                Snackbar.make(binding.root, "${checkedPlantIds.size} plant(s) marked as watered", Snackbar.LENGTH_SHORT).show()
                findNavController().navigateUp()
            }
        }
    }

    private inner class ChecklistAdapter : RecyclerView.Adapter<ChecklistViewHolder>() {
        private var plants: List<Plant> = emptyList()

        fun submitList(list: List<Plant>) {
            plants = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChecklistViewHolder {
            val b = ItemChecklistPlantBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return ChecklistViewHolder(b)
        }

        override fun onBindViewHolder(holder: ChecklistViewHolder, position: Int) {
            holder.bind(plants[position])
        }

        override fun getItemCount() = plants.size
    }

    private inner class ChecklistViewHolder(private val b: ItemChecklistPlantBinding) :
        RecyclerView.ViewHolder(b.root) {

        fun bind(plant: Plant) {
            b.tvPlantName.text = plant.name
            b.tvPlantSpecies.text = plant.species
            b.checkboxPlant.isChecked = plant.id in checkedPlantIds

            b.root.setOnClickListener {
                if (plant.id in checkedPlantIds) checkedPlantIds.remove(plant.id)
                else checkedPlantIds.add(plant.id)
                b.checkboxPlant.isChecked = plant.id in checkedPlantIds
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
