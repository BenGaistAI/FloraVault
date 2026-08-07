package com.example.floravault.ui.catalog

import android.app.Dialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.floravault.data.local.Plant
import com.example.floravault.databinding.BottomSheetAddFromGardenBinding
import com.example.floravault.ui.home.HomeViewModel
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.snackbar.Snackbar

class AddFromGardenDialogFragment : BottomSheetDialogFragment() {

    private var _binding: BottomSheetAddFromGardenBinding? = null
    private val binding get() = _binding!!

    private val homeViewModel: HomeViewModel by activityViewModels()

    private val viewModel: AddFromGardenViewModel by viewModels {
        AddFromGardenViewModel.Factory(
            requireActivity().application,
            homeViewModel.repository,
            homeViewModel.catalogRepository
        )
    }

    private val adapter = GardenCatalogPlantAdapter(
        onAddClick = { state -> onAddClick(state) },
        onViewInCatalogClick = { state -> onViewInCatalogClick(state.plant) },
        onBlankSpeciesClick = {
            Snackbar.make(binding.root, "Add a species name to this plant first in its profile", Snackbar.LENGTH_LONG).show()
        }
    )

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetAddFromGardenBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(
                com.google.android.material.R.id.design_bottom_sheet
            )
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

        binding.rvGardenPlants.layoutManager = LinearLayoutManager(requireContext())
        binding.rvGardenPlants.adapter = adapter

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                viewModel.filterPlants(s?.toString().orEmpty())
            }
        })

        binding.btnGoToGarden.setOnClickListener { dismiss() }
        binding.btnDone.setOnClickListener { dismiss() }

        viewModel.gardenPlantStates.observe(viewLifecycleOwner) { states ->
            adapter.submitList(states)
            val gardenIsEmpty = viewModel.allGardenPlants.value?.isEmpty() != false
            binding.emptyGardenState.isVisible = gardenIsEmpty
            binding.rvGardenPlants.isVisible = !gardenIsEmpty
        }
    }

    private fun onAddClick(state: GardenPlantCatalogState) {
        viewModel.addPlantToCatalog(state.plant)
        Snackbar.make(binding.root, "${state.plant.species} added to catalog!", Snackbar.LENGTH_SHORT).show()
    }

    private fun onViewInCatalogClick(plant: Plant) {
        Snackbar.make(binding.root, "Already in your catalog — tap to view", Snackbar.LENGTH_LONG)
            .setAction("View") {
                val speciesId = viewModel.findCatalogSpeciesId(plant)
                if (speciesId != null) {
                    parentFragmentManager.setFragmentResult(
                        CatalogFragment.RESULT_KEY,
                        bundleOf(CatalogFragment.RESULT_NAVIGATE_SPECIES_ID to speciesId)
                    )
                }
                dismiss()
            }
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "AddFromGarden"
    }
}
