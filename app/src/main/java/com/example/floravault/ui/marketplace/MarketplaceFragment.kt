package com.example.floravault.ui.marketplace

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.Animation
import android.view.animation.RotateAnimation
import android.view.inputmethod.EditorInfo
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.example.floravault.R
import com.example.floravault.data.local.GardenSuggestion
import com.example.floravault.data.repository.SuppliesRepository
import com.example.floravault.databinding.FragmentMarketplaceBinding
import com.google.android.material.chip.Chip
import com.google.android.material.snackbar.Snackbar
import com.google.gson.Gson
import java.time.DayOfWeek
import java.time.LocalDate

class MarketplaceFragment : Fragment() {

    private var _binding: FragmentMarketplaceBinding? = null
    private val binding get() = _binding!!

    private val viewModel: SuppliesViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMarketplaceBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupBannerAnimation()
        setupTip()
        setupButtons()
        setupSuppliesSearch()
        observeViewModel()
    }

    private fun setupBannerAnimation() {
        val rotate = RotateAnimation(
            -10f, 10f,
            Animation.RELATIVE_TO_SELF, 0.5f,
            Animation.RELATIVE_TO_SELF, 0.5f
        ).apply {
            duration = 3000
            repeatCount = Animation.INFINITE
            repeatMode = Animation.REVERSE
        }
        binding.tvBannerLeaf.startAnimation(rotate)
    }

    private fun setupTip() {
        val tips = resources.getStringArray(R.array.daily_plant_tips)
        val dayIndex = (LocalDate.now().dayOfWeek.value - 1) % tips.size
        binding.tvDailyTip.text = tips[dayIndex]
    }

    private fun setupButtons() {
        binding.btnScanNow.setOnClickListener {
            findNavController().navigate(R.id.plantScannerFragment)
        }

        binding.btnCheckHealth.setOnClickListener {
            val bundle = Bundle().apply { putInt("plantId", -1) }
            findNavController().navigate(R.id.diseaseDetectorFragment, bundle)
        }
    }

    // ── Supplies search ──────────────────────────────────────────────────

    private fun setupSuppliesSearch() {
        binding.etSuppliesSearch.setOnEditorActionListener { textView, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                submitSearch(textView.text?.toString().orEmpty())
                true
            } else false
        }

        val categoryChips = mapOf(
            binding.chipCatWater to "water",
            binding.chipCatSoil to "potting soil",
            binding.chipCatFeeding to "fertilizer",
            binding.chipCatPots to "plant pots",
            binding.chipCatTools to "gardening tools",
            binding.chipCatLighting to "grow light",
            binding.chipCatPestControl to "pest control",
            binding.chipCatClimate to "humidifier"
        )
        categoryChips.forEach { (chip, term) ->
            chip.setOnClickListener {
                chip.isChecked = false
                submitSearch(term)
            }
        }

        binding.btnRefreshSuggestions.setOnClickListener { viewModel.loadSuggestions(forceRefresh = true) }
    }

    private fun submitSearch(term: String) {
        if (term.isBlank()) return
        binding.etSuppliesSearch.setText(term)
        viewModel.searchForProduct(term)
    }

    // ── Observers ─────────────────────────────────────────────────────────

    private fun observeViewModel() {
        viewModel.suggestionsState.observe(viewLifecycleOwner) { state ->
            when (state) {
                is SuppliesUiState.Loading -> {
                    binding.progressSuggestions.isVisible = true
                    binding.scrollSuggestions.isVisible = false
                    binding.tvSuggestionsCached.isVisible = false
                }
                is SuppliesUiState.Success -> {
                    binding.progressSuggestions.isVisible = false
                    binding.tvSuggestionsCached.isVisible = state.isFromCache && !state.isStale
                    bindSuggestionChips(state.suggestions)
                }
                is SuppliesUiState.Error -> {
                    binding.progressSuggestions.isVisible = false
                    binding.tvSuggestionsCached.isVisible = false
                    bindSuggestionChips(SuppliesRepository.FALLBACK_SUGGESTIONS)
                }
            }
        }

        viewModel.searchState.observe(viewLifecycleOwner) { state ->
            when (state) {
                is SearchUiState.Idle -> binding.progressSearch.isVisible = false
                is SearchUiState.Loading -> binding.progressSearch.isVisible = true
                is SearchUiState.Success -> {
                    binding.progressSearch.isVisible = false
                    navigateToResults(state.stores)
                    viewModel.resetSearchState()
                }
                is SearchUiState.Error -> {
                    binding.progressSearch.isVisible = false
                    Snackbar.make(binding.root, state.message, Snackbar.LENGTH_LONG).show()
                    viewModel.resetSearchState()
                }
            }
        }
    }

    private fun bindSuggestionChips(suggestions: List<GardenSuggestion>) {
        binding.chipGroupSuggestions.removeAllViews()
        suggestions.forEach { suggestion ->
            val chip = Chip(requireContext()).apply {
                text = "${suggestion.emoji} ${suggestion.productName}"
                isCheckable = false
                setOnClickListener { submitSearch(suggestion.searchQuery.ifBlank { suggestion.productName }) }
            }
            binding.chipGroupSuggestions.addView(chip)
        }
        binding.scrollSuggestions.isVisible = suggestions.isNotEmpty()
    }

    private fun navigateToResults(stores: List<com.example.floravault.data.local.CachedStore>) {
        val searchTerm = viewModel.currentSearchTerm.value.orEmpty()
        val (lat, lng) = viewModel.lastSearchLocation ?: (0.0 to 0.0)
        val bundle = Bundle().apply {
            putString("searchTerm", searchTerm)
            putString("storesJson", Gson().toJson(stores))
            putFloat("latitude", lat.toFloat())
            putFloat("longitude", lng.toFloat())
        }
        findNavController().navigate(R.id.storeResultsFragment, bundle)
    }

    override fun onDestroyView() {
        binding.tvBannerLeaf.clearAnimation()
        super.onDestroyView()
        _binding = null
    }
}
