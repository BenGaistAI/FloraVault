package com.example.floravault.ui.catalog

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.floravault.R
import com.example.floravault.data.local.CatalogSortOrder
import com.example.floravault.databinding.FragmentCatalogBinding
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar

class CatalogFragment : Fragment() {

    private var _binding: FragmentCatalogBinding? = null
    private val binding get() = _binding!!
    private val viewModel: CatalogViewModel by viewModels()

    private val adapter = CatalogSpeciesAdapter(
        onSpeciesClick = { species ->
            findNavController().navigate(
                R.id.action_catalog_to_species_detail,
                Bundle().apply { putLong("speciesId", species.id) }
            )
        }
    )

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCatalogBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerView.adapter = adapter

        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_sort -> { showSortDialog(); true }
                R.id.action_search -> { toggleSearch(); true }
                else -> false
            }
        }

        binding.btnCloseSearch.setOnClickListener {
            binding.etSearch.setText("")
            toggleSearch(forceHide = true)
        }

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                viewModel.setSearchQuery(s?.toString().orEmpty())
            }
        })

        binding.btnStartScanning.setOnClickListener {
            findNavController().navigate(R.id.plantScannerFragment)
        }

        binding.fabAddToCatalog.setOnClickListener { showAddToCatalogOptions() }

        childFragmentManager.setFragmentResultListener(RESULT_KEY, viewLifecycleOwner) { _, bundle ->
            bundle.getString(RESULT_MESSAGE)?.let { message ->
                Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG).show()
            }
            val speciesId = bundle.getLong(RESULT_NAVIGATE_SPECIES_ID, -1L)
            if (speciesId > 0) {
                findNavController().navigate(
                    R.id.action_catalog_to_species_detail,
                    Bundle().apply { putLong("speciesId", speciesId) }
                )
            }
        }

        setupObservers()
    }

    private fun showAddToCatalogOptions() {
        val sheet = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_sheet_add_to_catalog, null)
        sheet.setContentView(view)

        view.findViewById<View>(R.id.rowScan).setOnClickListener {
            sheet.dismiss()
            findNavController().navigate(R.id.plantScannerFragment)
        }
        view.findViewById<View>(R.id.rowManual).setOnClickListener {
            sheet.dismiss()
            AddManualCatalogEntryDialogFragment().show(childFragmentManager, AddManualCatalogEntryDialogFragment.TAG)
        }
        view.findViewById<View>(R.id.rowGarden).setOnClickListener {
            sheet.dismiss()
            AddFromGardenDialogFragment().show(childFragmentManager, AddFromGardenDialogFragment.TAG)
        }
        sheet.show()
    }

    private fun setupObservers() {
        viewModel.allSpecies.observe(viewLifecycleOwner) { species ->
            adapter.submitList(species)
            val query = viewModel.searchQuery.value.orEmpty()
            val isSearching = query.isNotBlank()
            binding.recyclerView.isVisible = species.isNotEmpty()
            binding.emptyState.isVisible = species.isEmpty() && !isSearching
        }

        viewModel.totalSpecies.observe(viewLifecycleOwner) { count ->
            binding.tvSpeciesCount.text = "📚 $count species identified"
        }

        viewModel.speciesInGarden.observe(viewLifecycleOwner) { count ->
            binding.tvInGardenCount.text = "🌿 $count in your garden"
        }
    }

    private fun toggleSearch(forceHide: Boolean = false) {
        val show = if (forceHide) false else !binding.layoutSearch.isVisible
        binding.layoutSearch.isVisible = show
        if (!show) {
            binding.etSearch.setText("")
            viewModel.setSearchQuery("")
        }
    }

    private fun showSortDialog() {
        val options = CatalogSortOrder.entries.toTypedArray()
        val labels = options.map { it.label }.toTypedArray()
        val current = viewModel.sortOrder.value ?: CatalogSortOrder.RECENT_FIRST
        var selectedIndex = options.indexOf(current)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Sort by")
            .setSingleChoiceItems(labels, selectedIndex) { _, which -> selectedIndex = which }
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Apply") { _, _ -> viewModel.setSortOrder(options[selectedIndex]) }
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        // Shared fragment-result contract used by AddManualCatalogEntryDialogFragment
        // and AddFromGardenDialogFragment to report back to this screen.
        const val RESULT_KEY = "catalog_add_result"
        const val RESULT_MESSAGE = "message"
        const val RESULT_NAVIGATE_SPECIES_ID = "navigateToSpeciesId"
    }
}
