package com.example.floravault.ui.catalog

import android.app.Dialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.example.floravault.databinding.BottomSheetAddManualCatalogEntryBinding
import com.example.floravault.ui.home.HomeViewModel
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class AddManualCatalogEntryDialogFragment : BottomSheetDialogFragment() {

    private var _binding: BottomSheetAddManualCatalogEntryBinding? = null
    private val binding get() = _binding!!

    private val homeViewModel: HomeViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetAddManualCatalogEntryBinding.inflate(inflater, container, false)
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
                val maxHeight = (resources.displayMetrics.heightPixels * 0.60).toInt()
                it.layoutParams.height = maxHeight
                behavior.peekHeight = maxHeight
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
            }
        }
        return dialog
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.etScientificName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                binding.btnAddToCatalog.isEnabled = !s.isNullOrBlank()
            }
        })

        binding.btnAddToCatalog.setOnClickListener { submit() }
    }

    private fun submit() {
        val scientificName = binding.etScientificName.text?.toString()?.trim().orEmpty()
        if (scientificName.isBlank()) return
        val commonName = binding.etCommonName.text?.toString()?.trim().orEmpty()
        val familyName = binding.etFamily.text?.toString()?.trim().orEmpty()

        binding.btnAddToCatalog.isEnabled = false

        lifecycleScope.launch {
            val alreadyExists = homeViewModel.catalogRepository.speciesExists(scientificName)
            if (alreadyExists) {
                binding.btnAddToCatalog.isEnabled = true
                showAlreadyInCatalogDialog(commonName.ifBlank { scientificName })
            } else {
                homeViewModel.catalogRepository.addToCatalog(
                    scientificName = scientificName,
                    commonName = commonName,
                    familyName = familyName,
                    genusName = "",
                    photoUri = "",
                    latitude = null,
                    longitude = null,
                    locationName = null,
                    fromGarden = false
                )
                parentFragmentManager.setFragmentResult(
                    CatalogFragment.RESULT_KEY,
                    bundleOf(CatalogFragment.RESULT_MESSAGE to "${commonName.ifBlank { scientificName }} added to your catalog!")
                )
                dismiss()
            }
        }
    }

    private fun showAlreadyInCatalogDialog(label: String) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Already in your catalog 📚")
            .setMessage("$label is already in your catalog.")
            .setCancelable(false)
            .setPositiveButton("OK") { _, _ -> dismiss() }
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "AddManualCatalogEntry"
    }
}
