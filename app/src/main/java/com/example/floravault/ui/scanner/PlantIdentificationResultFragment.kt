package com.example.floravault.ui.scanner

import android.Manifest
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.example.floravault.R
import com.example.floravault.data.remote.PlantNetResponse
import com.example.floravault.data.remote.PlantResult
import com.example.floravault.databinding.FragmentPlantIdentificationResultBinding
import com.example.floravault.location.CatalogLocationHelper
import com.example.floravault.ui.home.HomeViewModel
import com.google.android.material.card.MaterialCardView
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import java.io.File

class PlantIdentificationResultFragment : Fragment() {

    private var _binding: FragmentPlantIdentificationResultBinding? = null
    private val binding get() = _binding!!

    private val homeViewModel: HomeViewModel by activityViewModels()

    private var selectedResult: PlantResult? = null

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* proceed regardless — addToCatalog() falls back to null location if denied */ }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPlantIdentificationResultBinding.inflate(inflater, container, false)
        return binding.root
    }

    @Suppress("DEPRECATION")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val response = arguments?.getSerializable(ARG_RESPONSE) as? PlantNetResponse ?: run {
            findNavController().navigateUp()
            return
        }
        val imagePath = arguments?.getString(ARG_IMAGE_PATH)

        selectedResult = response.results.firstOrNull()

        applyWindowInsets()
        setupImage(imagePath)
        setupResults(response)
        setupButtons()
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.btnBack) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(top = bars.top + 8)
            insets
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomActionBar) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(bottom = bars.bottom + 12)
            insets
        }
    }

    private fun setupImage(imagePath: String?) {
        if (!imagePath.isNullOrBlank()) {
            Glide.with(this)
                .load(File(imagePath))
                .centerCrop()
                .placeholder(R.drawable.ic_leaf_placeholder)
                .into(binding.ivResultPlantImage)
        }
    }

    private fun setupResults(response: PlantNetResponse) {
        if (response.results.isEmpty()) {
            binding.cardTopResult.isVisible = false
            binding.chipBestMatch.isVisible = false
            binding.tvOtherPossibilitiesLabel.isVisible = false
            binding.layoutError.isVisible = true
            return
        }

        bindTopResult(response.results[0])
        setupOtherResults(response)
    }

    private fun bindTopResult(result: PlantResult) {
        val confidence = (result.score * 100).toInt()
        val commonName = result.species.commonNames.firstOrNull()
        val extraCount = result.species.commonNames.size - 1
        binding.tvTopCommonName.text = when {
            commonName == null -> "No common name available"
            extraCount > 0 -> "🌿 $commonName  +$extraCount more"
            else -> "🌿 $commonName"
        }
        binding.tvTopScientificName.text = result.species.scientificName
        binding.tvTopScientificName.setTypeface(binding.tvTopScientificName.typeface, android.graphics.Typeface.BOLD_ITALIC)

        val familyGenus = buildString {
            if (result.species.family.name.isNotEmpty()) append("Family: ${result.species.family.name}")
            if (result.species.genus.name.isNotEmpty()) {
                if (isNotEmpty()) append("  ·  ")
                append("Genus: ${result.species.genus.name}")
            }
        }
        binding.tvTopFamilyGenus.text = familyGenus
        binding.tvTopFamilyGenus.isVisible = familyGenus.isNotBlank()

        binding.progressConfidence.setProgressCompat(confidence.coerceAtMost(100), true)
        binding.tvConfidenceLabel.text = "$confidence% confidence"

        val colorRes = when {
            confidence >= 70 -> R.color.green_500
            confidence >= 40 -> R.color.orange_500
            else -> R.color.red_500
        }
        binding.progressConfidence.setIndicatorColor(
            ContextCompat.getColor(requireContext(), colorRes)
        )

        binding.cardLowConfidence.isVisible = confidence < 20
    }

    private fun setupOtherResults(response: PlantNetResponse) {
        // Include ALL results (including best match at index 0) so any can be re-selected
        val allResults = response.results.take(4)
        if (allResults.isEmpty()) {
            binding.tvOtherPossibilitiesLabel.isVisible = false
            return
        }

        binding.tvOtherPossibilitiesLabel.text = "All Matches"

        val colorOutline = resolveAttrColor(com.google.android.material.R.attr.colorOutline)
        val colorGreen = ContextCompat.getColor(requireContext(), R.color.green_500)
        val dp = resources.displayMetrics.density

        allResults.forEach { result ->
            val card = layoutInflater.inflate(
                R.layout.item_plant_result_other_card,
                binding.containerOtherResults,
                false
            ) as MaterialCardView

            val cn = result.species.commonNames.firstOrNull()
            val extras = result.species.commonNames.size - 1
            card.findViewById<TextView>(R.id.tvOtherCommonName).text = when {
                cn == null -> "No common name available"
                extras > 0 -> "🌿 $cn  +$extras more"
                else -> "🌿 $cn"
            }
            val sciView = card.findViewById<TextView>(R.id.tvOtherScientificName)
            sciView.text = result.species.scientificName
            sciView.setTypeface(sciView.typeface, android.graphics.Typeface.BOLD_ITALIC)
            card.findViewById<TextView>(R.id.tvOtherScore).text =
                "${(result.score * 100).toInt()}%"

            // Highlight the currently selected result
            if (result === selectedResult) {
                card.strokeWidth = (2 * dp).toInt()
                card.strokeColor = colorGreen
            }

            card.setOnClickListener {
                selectedResult = result
                // Reset all cards
                for (i in 0 until binding.containerOtherResults.childCount) {
                    (binding.containerOtherResults.getChildAt(i) as? MaterialCardView)?.apply {
                        strokeWidth = dp.toInt()
                        strokeColor = colorOutline
                    }
                }
                // Highlight selected card
                card.strokeWidth = (2 * dp).toInt()
                card.strokeColor = colorGreen
                // Update top summary card
                bindTopResult(result)
            }

            binding.containerOtherResults.addView(card)
        }
    }

    private fun setupButtons() {
        val returnToCaller = arguments?.getBoolean(ARG_RETURN_TO_CALLER, false) ?: false

        binding.btnBack.setOnClickListener { findNavController().navigateUp() }
        binding.btnScanAgain.setOnClickListener { findNavController().navigateUp() }

        binding.btnCatalog.setOnClickListener {
            requestLocationPermissionIfNeeded()
            addSelectedResultToCatalog()
        }

        if (returnToCaller) {
            binding.btnAddToGarden.text = "Apply to Plant"
            binding.btnAddToGarden.setOnClickListener {
                val result = selectedResult
                val scanBundle = Bundle().apply {
                    putString(ARG_PREFILL_NAME, result?.species?.commonNames?.firstOrNull()
                        ?: result?.species?.scientificName ?: "")
                    putString(ARG_PREFILL_SPECIES, result?.species?.scientificName ?: "")
                    putString(ARG_PREFILL_PHOTO_PATH, arguments?.getString(ARG_IMAGE_PATH) ?: "")
                }
                // Pass data via SavedStateHandle — the canonical NavComponent back-result pattern
                try {
                    findNavController().getBackStackEntry(R.id.addPlantFragment)
                        .savedStateHandle[SCAN_FROM_EDITOR_KEY] = scanBundle
                } catch (_: IllegalArgumentException) { }
                findNavController().popBackStack(R.id.addPlantFragment, false)
            }
        } else {
            binding.btnAddToGarden.setOnClickListener {
                requestLocationPermissionIfNeeded()
                val result = selectedResult
                val bundle = Bundle().apply {
                    putString(ARG_PREFILL_NAME, result?.species?.commonNames?.firstOrNull()
                        ?: result?.species?.scientificName ?: "")
                    putString(ARG_PREFILL_SPECIES, result?.species?.scientificName ?: "")
                    putString(ARG_PREFILL_PHOTO_PATH, arguments?.getString(ARG_IMAGE_PATH) ?: "")
                }
                findNavController().navigate(R.id.action_result_to_add_plant, bundle)
            }
        }
    }

    private fun requestLocationPermissionIfNeeded() {
        val hasFine = ContextCompat.checkSelfPermission(
            requireContext(), Manifest.permission.ACCESS_FINE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            locationPermissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    private fun addSelectedResultToCatalog() {
        val result = selectedResult ?: return
        val imagePath = arguments?.getString(ARG_IMAGE_PATH)?.takeIf { it.isNotBlank() } ?: return
        val scientificName = result.species.scientificName.takeIf { it.isNotBlank() } ?: return

        lifecycleScope.launch {
            val (lat, lng, locationName) = CatalogLocationHelper.getCurrentLocationName(requireContext())
            homeViewModel.addToCatalog(
                scientificName = scientificName,
                commonName = result.species.commonNames.firstOrNull() ?: scientificName,
                familyName = result.species.family.name,
                genusName = result.species.genus.name,
                photoUri = imagePath,
                latitude = lat,
                longitude = lng,
                locationName = locationName,
                fromGarden = false
            ) { isNewSpecies, speciesLabel ->
                if (!isBinding()) return@addToCatalog
                val message = if (isNewSpecies) "Added to your catalog! 📚"
                else "New photo added to $speciesLabel in your catalog!"
                Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG).show()
            }
        }
    }

    private fun isBinding() = _binding != null

    private fun resolveAttrColor(attrResId: Int): Int {
        val typedValue = TypedValue()
        return if (requireContext().theme.resolveAttribute(attrResId, typedValue, true)) {
            typedValue.data
        } else {
            Color.GRAY
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val ARG_RESPONSE = "plant_response"
        const val ARG_IMAGE_PATH = "image_path"
        const val ARG_PREFILL_NAME = "prefill_name"
        const val ARG_PREFILL_SPECIES = "prefill_species"
        const val ARG_PREFILL_PHOTO_PATH = "prefill_photo_path"
        const val ARG_RETURN_TO_CALLER = "return_to_caller"
        const val SCAN_FROM_EDITOR_KEY = "scan_from_editor"
    }
}
