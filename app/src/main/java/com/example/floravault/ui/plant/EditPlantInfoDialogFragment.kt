package com.example.floravault.ui.plant

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import com.example.floravault.R
import com.example.floravault.data.local.Plant
import com.example.floravault.databinding.FragmentEditPlantInfoBinding
import com.example.floravault.ui.home.HomeViewModel
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class EditPlantInfoDialogFragment : BottomSheetDialogFragment() {

    private var _binding: FragmentEditPlantInfoBinding? = null
    private val binding get() = _binding!!

    private val homeViewModel: HomeViewModel by activityViewModels()
    private val viewModel: PlantProfileViewModel by viewModels {
        val plantId = requireArguments().getInt(ARG_PLANT_ID)
        PlantProfileViewModel.Factory(requireActivity().application, homeViewModel.repository, plantId)
    }

    private var prefilled = false
    private var lightTooltipEnabled = false
    private var lightTooltipHideRunnable: Runnable? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEditPlantInfoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.let {
                it.layoutParams.height = (resources.displayMetrics.heightPixels * 0.87).toInt()
                it.requestLayout()
                val behavior = BottomSheetBehavior.from(it)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
            }
        }
        return dialog
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        view.post {
            val maxHeight = (resources.displayMetrics.heightPixels * 0.70).toInt()
            (view.parent as? View)?.layoutParams?.height = maxHeight
        }

        binding.toggleLight.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked && lightTooltipEnabled) {
                lightTooltipHideRunnable?.let { binding.root.removeCallbacks(it) }
                binding.tvTipFullSun.isVisible = checkedId == R.id.btnFullSun
                binding.tvTipPartial.isVisible = checkedId == R.id.btnPartial
                binding.tvTipShade.isVisible = checkedId == R.id.btnShade
                binding.tvTipIndoor.isVisible = checkedId == R.id.btnIndoor
                lightTooltipHideRunnable = Runnable {
                    binding.tvTipFullSun.isVisible = false
                    binding.tvTipPartial.isVisible = false
                    binding.tvTipShade.isVisible = false
                    binding.tvTipIndoor.isVisible = false
                }.also { binding.root.postDelayed(it, 1000) }
            }
        }

        viewModel.plant.observe(viewLifecycleOwner) { plant ->
            plant ?: return@observe
            if (!prefilled) {
                prefilled = true
                prefillFrom(plant)
                view.post { lightTooltipEnabled = true }
            }
        }

        binding.btnSaveChanges.setOnClickListener { saveAndDismiss() }
    }

    private fun prefillFrom(plant: Plant) {
        binding.etNickname.setText(plant.nickname ?: "")
        binding.etPlantName.setText(plant.name)
        binding.etSpecies.setText(plant.species)
        binding.etNotes.setText(plant.notes)

        when (plant.sizeGoal) {
            "Grow" -> binding.toggleSizeGoal.check(R.id.btnGrow)
            "Trim back" -> binding.toggleSizeGoal.check(R.id.btnTrim)
            else -> binding.toggleSizeGoal.check(R.id.btnMaintain)
        }
        when (plant.lightRequirement) {
            "Full sun" -> binding.toggleLight.check(R.id.btnFullSun)
            "Shade" -> binding.toggleLight.check(R.id.btnShade)
            "Indoor" -> binding.toggleLight.check(R.id.btnIndoor)
            else -> binding.toggleLight.check(R.id.btnPartial)
        }
    }

    private fun saveAndDismiss() {
        val name = binding.etPlantName.text?.toString()?.trim() ?: ""
        if (name.isBlank()) {
            binding.tilPlantName.error = "Plant name is required"
            return
        }
        binding.tilPlantName.error = null

        val sizeGoal = when (binding.toggleSizeGoal.checkedButtonId) {
            R.id.btnGrow -> "Grow"
            R.id.btnTrim -> "Trim back"
            else -> "Maintain"
        }
        val lightReq = when (binding.toggleLight.checkedButtonId) {
            R.id.btnFullSun -> "Full sun"
            R.id.btnShade -> "Shade"
            R.id.btnIndoor -> "Indoor"
            else -> "Partial shade"
        }

        val current = viewModel.plant.value ?: run { dismiss(); return }

        viewModel.updatePlantInfo(
            nickname = binding.etNickname.text?.toString()?.trim()?.takeIf { it.isNotBlank() },
            name = name,
            species = binding.etSpecies.text?.toString()?.trim() ?: "",
            sizeGoal = sizeGoal,
            lightRequirement = lightReq,
            wateringIntervalDays = current.wateringIntervalDays,
            fertilizingIntervalDays = current.fertilizingIntervalDays,
            notes = binding.etNotes.text?.toString()?.trim() ?: ""
        )
        dismiss()
    }

    override fun onDestroyView() {
        lightTooltipHideRunnable?.let { binding.root.removeCallbacks(it) }
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "EditPlantInfoDialog"
        private const val ARG_PLANT_ID = "plantId"

        fun newInstance(plantId: Int) = EditPlantInfoDialogFragment().apply {
            arguments = Bundle().apply { putInt(ARG_PLANT_ID, plantId) }
        }
    }
}
