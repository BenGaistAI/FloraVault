package com.example.floravault.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.addCallback
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import com.example.floravault.R
import com.example.floravault.databinding.FragmentHomeBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private val viewModel: HomeViewModel by activityViewModels()

    private val adapter = PlantAdapter(
        onPlantClick = { plant ->
            if (viewModel.isSelectionMode.value == true) {
                viewModel.toggleSelection(plant.id)
            } else {
                val bundle = Bundle().apply { putInt("plantId", plant.id) }
                findNavController().navigate(R.id.plantProfileFragment, bundle)
            }
        },
        onPlantLongPress = { plant ->
            if (viewModel.isSelectionMode.value != true) {
                viewModel.enterSelectionMode(plant.id)
            } else {
                viewModel.toggleSelection(plant.id)
            }
        }
    )

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.recyclerView.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.recyclerView.adapter = adapter

        setupObservers()
        setupSelectionToolbar()
        setupBottomActionBar()
        setupBackPress()

        binding.fabAddPlant.setOnClickListener {
            findNavController().navigate(R.id.addPlantFragment)
        }

        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_catalog -> {
                    findNavController().navigate(R.id.catalogFragment)
                    true
                }
                R.id.action_sort -> {
                    showSortDialog()
                    true
                }
                R.id.action_manage_plants -> {
                    viewModel.enterSelectionMode()
                    true
                }
                R.id.action_manage_groups -> {
                    showManageGroupsDialog()
                    true
                }
                else -> false
            }
        }
    }

    private fun setupObservers() {
        viewModel.sortedPlants.observe(viewLifecycleOwner) { plants ->
            adapter.submitList(plants)
            val isSelection = viewModel.isSelectionMode.value == true
            binding.emptyState.isVisible = plants.isEmpty() && !isSelection
            binding.recyclerView.isVisible = plants.isNotEmpty()
        }

        viewModel.groupMap.observe(viewLifecycleOwner) { groups ->
            adapter.updateGroups(groups)
        }

        viewModel.isSelectionMode.observe(viewLifecycleOwner) { isSelection ->
            applySelectionMode(isSelection)
        }

        viewModel.selectedPlantIds.observe(viewLifecycleOwner) { selectedIds ->
            val isSelection = viewModel.isSelectionMode.value == true
            adapter.updateSelectionState(isSelection, selectedIds)
            binding.tvSelectionCount.text = "${selectedIds.size} selected"
        }

        viewModel.selectedGroupId.observe(viewLifecycleOwner) { groupId ->
            binding.btnManageGroup.visibility = if (groupId != null) View.VISIBLE else View.GONE
        }

        viewModel.currentSortOrder.observe(viewLifecycleOwner) { order ->
            updateSortIconTint(order != SortOrder.DATE_DESC)
        }
    }

    private fun setupSelectionToolbar() {
        binding.btnCancelSelection.setOnClickListener { viewModel.clearSelection() }
        binding.btnSelectAll.setOnClickListener { viewModel.selectAll() }
        binding.btnManageGroup.setOnClickListener {
            val groupId = viewModel.selectedGroupId.value ?: return@setOnClickListener
            viewModel.clearSelection()
            findNavController().navigate(
                R.id.groupSettingsFragment,
                Bundle().apply { putLong("groupId", groupId) }
            )

        }
    }

    private fun setupBottomActionBar() {
        binding.btnDeleteSelected.setOnClickListener {
            val selectedIds = viewModel.selectedPlantIds.value ?: emptySet()
            val toDelete = viewModel.allPlants.value?.filter { it.id in selectedIds } ?: emptyList()
            if (toDelete.isEmpty()) return@setOnClickListener
            val count = toDelete.size
            val label = if (count == 1) "\"${toDelete[0].name}\"" else "$count plants"
            com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("Delete $label?")
                .setMessage("This will permanently remove them from your garden.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete") { _, _ ->
                    viewModel.deleteSelected()
                    Snackbar.make(binding.root, "$count plant(s) deleted", Snackbar.LENGTH_LONG)
                        .setAction("Undo") { toDelete.forEach { viewModel.insertPlant(it) } }
                        .show()
                }
                .show()
        }

        binding.btnAssignGroup.setOnClickListener {
            val groups = viewModel.allGroups.value ?: emptyList()
            JoinGroupDialogFragment.show(
                childFragmentManager,
                groups,
                onGroupSelected = { groupId -> viewModel.assignSelectedToGroup(groupId) },
                onCreateNew = { showCreateGroupThenAssign() },
                onRemoveFromGroup = { viewModel.removeSelectedFromGroup() }
            )
        }
    }

    private fun showCreateGroupThenAssign() {
        CreateGroupDialogFragment.show(childFragmentManager) { result ->
            viewModel.createGroupAndAssignSelected(
                name = result.name,
                colorHex = result.colorHex,
                symbol = result.symbol,
                notificationsEnabled = result.notificationsEnabled,
                reminderMode = result.reminderMode,
                intervalDays = result.intervalDays,
                hour = result.hour,
                minute = result.minute,
                reminderDays = result.reminderDays
            )
        }
    }

    private fun showManageGroupsDialog() {
        val groups = viewModel.allGroups.value ?: emptyList()
        if (groups.isEmpty()) {
            Snackbar.make(binding.root, "No groups yet — create one by selecting plants", Snackbar.LENGTH_SHORT).show()
            return
        }
        val names = groups.map { it.name }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Manage Groups")
            .setItems(names) { _, which ->
                val group = groups[which]
                findNavController().navigate(
                    R.id.groupSettingsFragment,
                    Bundle().apply { putLong("groupId", group.id) }
                )
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun setupBackPress() {
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) {
            if (viewModel.isSelectionMode.value == true) {
                viewModel.clearSelection()
            } else {
                isEnabled = false
                requireActivity().onBackPressedDispatcher.onBackPressed()
            }
        }
    }

    private fun applySelectionMode(isSelection: Boolean) {
        if (isSelection) {
            animateIn(binding.selectionToolbar)
            animateIn(binding.bottomActionBar)
            animateOut(binding.appBarLayout)
            animateOut(binding.fabAddPlant)
            // Pad the list so the bottom action bar doesn't cover the last row
            binding.bottomActionBar.post {
                val extra = (8 * resources.displayMetrics.density).toInt()
                binding.recyclerView.updatePadding(bottom = binding.bottomActionBar.height + extra)
            }
        } else {
            animateOut(binding.selectionToolbar)
            animateOut(binding.bottomActionBar)
            animateIn(binding.appBarLayout)
            animateIn(binding.fabAddPlant)
            adapter.updateSelectionState(false, emptySet())
            // Restore default padding
            binding.recyclerView.updatePadding(bottom = (8 * resources.displayMetrics.density).toInt())
        }
    }

    private fun animateIn(view: View) {
        if (view.visibility == View.VISIBLE && view.alpha == 1f) return
        view.alpha = 0f
        view.visibility = View.VISIBLE
        view.animate().alpha(1f).setDuration(180).start()
    }

    private fun animateOut(view: View) {
        if (view.visibility == View.GONE) return
        view.animate().alpha(0f).setDuration(180).withEndAction {
            view.visibility = View.GONE
            view.alpha = 1f
        }.start()
    }

    private fun showSortDialog() {
        val options = SortOrder.entries.toTypedArray()
        val labels = options.map { it.label }.toTypedArray()
        val current = viewModel.currentSortOrder.value ?: SortOrder.DATE_DESC
        var selectedIndex = options.indexOf(current)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Sort by")
            .setSingleChoiceItems(labels, selectedIndex) { _, which ->
                selectedIndex = which
            }
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Apply") { _, _ ->
                val chosen = options[selectedIndex]
                viewModel.setSortOrder(chosen)
                Snackbar.make(binding.root, "Sorted by ${chosen.label}", Snackbar.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun updateSortIconTint(isCustomSort: Boolean) {
        val item = binding.toolbar.menu.findItem(R.id.action_sort) ?: return
        val icon = item.icon ?: return
        if (isCustomSort) {
            icon.setTint(ContextCompat.getColor(requireContext(), R.color.green_500))
        } else {
            icon.clearColorFilter()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
