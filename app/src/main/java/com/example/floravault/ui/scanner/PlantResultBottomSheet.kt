package com.example.floravault.ui.scanner

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.example.floravault.R
import com.example.floravault.data.remote.PlantNetResponse
import com.example.floravault.databinding.FragmentPlantResultBottomSheetBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import java.io.File

class PlantResultBottomSheet : BottomSheetDialogFragment() {

    private var _binding: FragmentPlantResultBottomSheetBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPlantResultBottomSheetBinding.inflate(inflater, container, false)
        return binding.root
    }

    @Suppress("DEPRECATION")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val response = arguments?.getSerializable(ARG_RESPONSE) as? PlantNetResponse ?: run {
            dismiss()
            return
        }
        val imagePath = arguments?.getString(ARG_IMAGE_PATH)

        setupImage(imagePath)
        setupTopResult(response)
        setupOtherResults(response)
        setupButtons(response)
    }

    private fun setupImage(imagePath: String?) {
        imagePath?.let { path ->
            Glide.with(this)
                .load(File(path))
                .centerCrop()
                .placeholder(R.drawable.ic_leaf_placeholder)
                .into(binding.ivCapturedPlant)
        }
    }

    private fun setupTopResult(response: PlantNetResponse) {
        val results = response.results
        if (results.isEmpty()) return

        val top = results[0]
        val confidence = (top.score * 100).toInt()
        val commonName = top.species.commonNames.firstOrNull() ?: "Unknown"

        binding.tvScientificName.text = top.species.scientificName
        binding.tvCommonName.text = commonName

        binding.tvFamilyGenus.text = buildString {
            if (top.species.family.name.isNotEmpty()) append("Family: ${top.species.family.name}")
            if (top.species.genus.name.isNotEmpty()) {
                if (isNotEmpty()) append("  ·  ")
                append("Genus: ${top.species.genus.name}")
            }
        }

        binding.tvConfidenceLabel.text = "$confidence% match"
        binding.confidenceBar.progress = confidence

        val indicatorColor = when {
            confidence >= 70 -> ContextCompat.getColor(requireContext(), R.color.green_500)
            confidence >= 40 -> ContextCompat.getColor(requireContext(), R.color.orange_500)
            else -> ContextCompat.getColor(requireContext(), R.color.red_500)
        }
        binding.confidenceBar.setIndicatorColor(indicatorColor)

        if (confidence < 30) {
            binding.cardLowConfidence.visibility = View.VISIBLE
        }
    }

    private fun setupOtherResults(response: PlantNetResponse) {
        val others = response.results.drop(1).take(3)
        if (others.isEmpty()) {
            binding.tvOtherPossibilitiesLabel.visibility = View.GONE
            return
        }

        others.forEach { result ->
            val itemView = layoutInflater.inflate(
                R.layout.item_plant_result_other,
                binding.containerOtherResults,
                false
            )
            itemView.findViewById<TextView>(R.id.tvOtherScientificName).text =
                result.species.scientificName
            itemView.findViewById<TextView>(R.id.tvOtherCommonName).text =
                result.species.commonNames.firstOrNull() ?: ""
            itemView.findViewById<TextView>(R.id.tvOtherScore).text =
                "${(result.score * 100).toInt()}%"
            binding.containerOtherResults.addView(itemView)
        }
    }

    private fun setupButtons(response: PlantNetResponse) {
        val top = response.results.firstOrNull()

        binding.btnAddToGarden.setOnClickListener {
            val bundle = Bundle().apply {
                putString(ARG_PREFILL_NAME, top?.species?.commonNames?.firstOrNull() ?: "")
                putString(ARG_PREFILL_SPECIES, top?.species?.scientificName ?: "")
            }
            dismiss()
            requireParentFragment().findNavController()
                .navigate(R.id.action_scanner_to_add_plant, bundle)
        }

        binding.btnScanAgain.setOnClickListener { dismiss() }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "plant_result"
        const val ARG_PREFILL_NAME = "prefill_name"
        const val ARG_PREFILL_SPECIES = "prefill_species"

        private const val ARG_RESPONSE = "plant_response"
        private const val ARG_IMAGE_PATH = "image_path"

        fun newInstance(response: PlantNetResponse, imagePath: String): PlantResultBottomSheet =
            PlantResultBottomSheet().apply {
                arguments = Bundle().apply {
                    putSerializable(ARG_RESPONSE, response)
                    putString(ARG_IMAGE_PATH, imagePath)
                }
            }
    }
}