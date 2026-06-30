package com.example.floravault.ui.home

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.setFragmentResultListener
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.example.floravault.R
import com.example.floravault.data.local.Plant
import com.example.floravault.databinding.FragmentAddPlantBinding
import com.example.floravault.ui.editor.PhotoEditorFragment
import com.example.floravault.ui.scanner.PlantIdentificationResultFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AddPlantFragment : Fragment() {

    private var _binding: FragmentAddPlantBinding? = null
    private val binding get() = _binding!!
    private val viewModel: HomeViewModel by activityViewModels()

    private var selectedPhotoUri: Uri? = null
    private var existingPhotoUri: String = ""
    private var editingPlant: Plant? = null
    private var cameraImageUri: Uri? = null
    private var pendingScanResult: Bundle? = null

    private var wateringDays = 7
    private var fertilizingDays = 30
    private var notesExpanded = false

    private val galleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> uri?.let { loadPhoto(it) } }

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success -> if (success) cameraImageUri?.let { loadPhoto(it) } }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCamera()
        else Snackbar.make(binding.root, "Camera permission required", Snackbar.LENGTH_SHORT).show()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAddPlantBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        // Receive edited photo from PhotoEditorFragment
        setFragmentResultListener(PhotoEditorFragment.REQUEST_KEY) { _, bundle ->
            val path = bundle.getString(PhotoEditorFragment.RESULT_IMAGE_PATH) ?: return@setFragmentResultListener
            selectedPhotoUri = null
            existingPhotoUri = path
            loadPhotoFromUri(path)
        }

        // Receive scan results when returning from scan during edit mode (SavedStateHandle pattern)
        findNavController().currentBackStackEntry?.savedStateHandle
            ?.getLiveData<Bundle>(PlantIdentificationResultFragment.SCAN_FROM_EDITOR_KEY)
            ?.observe(viewLifecycleOwner) { scanBundle ->
                if (scanBundle != null) {
                    findNavController().currentBackStackEntry?.savedStateHandle
                        ?.remove<Bundle>(PlantIdentificationResultFragment.SCAN_FROM_EDITOR_KEY)
                    pendingScanResult = scanBundle
                    applyPendingScanResult()
                }
            }

        setupSteppers()
        setupFertilizingSwitch()
        setupNotesToggle()

        val plantId = arguments?.getInt(ARG_PLANT_ID, -1) ?: -1
        if (plantId > 0) {
            enterEditMode(plantId)
        } else {
            applyPrefillArgs()
        }

        binding.photoContainer.setOnClickListener { showPhotoSourceDialog() }
        binding.btnSavePlant.setOnClickListener { savePlant() }
    }

    private fun setupSteppers() {
        updateWateringLabel()
        updateFertilizingLabel()

        binding.btnWaterMinus.setOnClickListener {
            if (wateringDays > 1) { wateringDays--; updateWateringLabel() }
        }
        binding.btnWaterPlus.setOnClickListener {
            if (wateringDays < 365) { wateringDays++; updateWateringLabel() }
        }
        binding.btnFertMinus.setOnClickListener {
            if (fertilizingDays > 1) { fertilizingDays--; updateFertilizingLabel() }
        }
        binding.btnFertPlus.setOnClickListener {
            if (fertilizingDays < 365) { fertilizingDays++; updateFertilizingLabel() }
        }
    }

    private fun updateWateringLabel() { binding.tvWateringDays.text = "$wateringDays days" }
    private fun updateFertilizingLabel() { binding.tvFertilizingDays.text = "$fertilizingDays days" }

    private fun setupFertilizingSwitch() {
        binding.switchFertilizing.setOnCheckedChangeListener { _, checked ->
            TransitionManager.beginDelayedTransition(binding.cardCareSchedule, AutoTransition())
            binding.layoutFertilizingInterval.isVisible = checked
        }
    }

    private fun setupNotesToggle() {
        binding.headerNotes.setOnClickListener {
            notesExpanded = !notesExpanded
            TransitionManager.beginDelayedTransition(binding.cardNotes, AutoTransition())
            binding.layoutNotesContent.isVisible = notesExpanded
            binding.ivNotesArrow.animate()
                .rotation(if (notesExpanded) 90f else 0f)
                .setDuration(250)
                .start()
        }
    }

    private fun enterEditMode(plantId: Int) {
        binding.toolbar.title = "Edit Plant"
        binding.btnSavePlant.text = "Update Plant"
        viewLifecycleOwner.lifecycleScope.launch {
            val plant = viewModel.repository.getPlantById(plantId) ?: return@launch
            editingPlant = plant
            existingPhotoUri = plant.photoUri
            populateEditFields(plant)
            // Apply any pending scan result that arrived before plant loaded
            applyPendingScanResult()
        }
    }

    private fun populateEditFields(plant: Plant) {
        binding.etPlantName.setText(plant.name)
        binding.etSpecies.setText(plant.species)
        binding.etNotes.setText(plant.notes)

        wateringDays = plant.wateringIntervalDays
        fertilizingDays = plant.fertilizingIntervalDays
        updateWateringLabel()
        updateFertilizingLabel()

        if (plant.fertilizingIntervalDays > 0) {
            binding.switchFertilizing.isChecked = true
            binding.layoutFertilizingInterval.isVisible = true
        }

        when (plant.sizeGoal) {
            "Grow" -> binding.chipSizeGrow.isChecked = true
            "Trim back" -> binding.chipSizeTrim.isChecked = true
            else -> binding.chipSizeMaintain.isChecked = true
        }

        when (plant.lightRequirement) {
            "Full sun" -> binding.chipLightFull.isChecked = true
            "Shade" -> binding.chipLightShade.isChecked = true
            else -> binding.chipLightPartial.isChecked = true
        }

        if (plant.notes.isNotBlank()) {
            notesExpanded = true
            binding.layoutNotesContent.isVisible = true
            binding.ivNotesArrow.rotation = 90f
        }

        if (plant.photoUri.isNotBlank()) {
            loadPhotoFromUri(plant.photoUri)
        }
    }

    private fun applyPendingScanResult() {
        val bundle = pendingScanResult ?: return
        val plantId = arguments?.getInt(ARG_PLANT_ID, -1) ?: -1
        // In edit mode, wait until the existing plant data has loaded before overwriting
        if (plantId > 0 && editingPlant == null) return
        pendingScanResult = null

        val name = bundle.getString(ARG_PREFILL_NAME)?.takeIf { it.isNotBlank() }
        val species = bundle.getString(ARG_PREFILL_SPECIES)?.takeIf { it.isNotBlank() }
        val photoPath = bundle.getString(ARG_PREFILL_PHOTO_PATH)?.takeIf { it.isNotBlank() }

        name?.let { binding.etPlantName.setText(it) }
        species?.let { binding.etSpecies.setText(it) }
        photoPath?.let {
            selectedPhotoUri = null
            existingPhotoUri = it
            loadPhotoFromUri(it)
        }
        if (name != null || species != null) {
            binding.cardScanBanner.isVisible = true
            binding.tvScanBannerName.text = name ?: species ?: ""
        }
    }

    private fun applyPrefillArgs() {
        val name = arguments?.getString(ARG_PREFILL_NAME)?.takeIf { it.isNotBlank() }
        val species = arguments?.getString(ARG_PREFILL_SPECIES)?.takeIf { it.isNotBlank() }
        val photoPath = arguments?.getString(ARG_PREFILL_PHOTO_PATH)?.takeIf { it.isNotBlank() }

        name?.let { binding.etPlantName.setText(it) }
        species?.let { binding.etSpecies.setText(it) }

        if (photoPath != null) {
            existingPhotoUri = photoPath
            loadPhotoFromUri(photoPath)
        }

        if (name != null || species != null) {
            binding.cardScanBanner.isVisible = true
            binding.tvScanBannerName.text = name ?: species ?: ""
        }
    }

    private fun showPhotoSourceDialog() {
        val hasPhoto = selectedPhotoUri != null || existingPhotoUri.isNotBlank()
        val options = buildList {
            add("Take Photo")
            add("Choose from Gallery")
            add("Scan & Identify Plant")
            if (hasPhoto) add("Edit Photo")
        }.toTypedArray()

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Add Photo")
            .setItems(options) { _, which ->
                when (options[which]) {
                    "Take Photo" -> checkCameraPermissionAndLaunch()
                    "Choose from Gallery" -> galleryLauncher.launch("image/*")
                    "Scan & Identify Plant" -> navigateToScanner()
                    "Edit Photo" -> openPhotoEditor()
                }
            }
            .show()
    }

    private fun navigateToScanner() {
        val plantId = arguments?.getInt(ARG_PLANT_ID, -1) ?: -1
        if (plantId > 0) {
            // Edit mode: keep AddPlant on the back stack so scan result returns here
            val bundle = Bundle().apply {
                putBoolean(PlantIdentificationResultFragment.ARG_RETURN_TO_CALLER, true)
            }
            findNavController().navigate(R.id.action_add_plant_to_scanner_keepback, bundle)
        } else {
            // New plant: pop AddPlant and create a fresh one with scan prefill
            findNavController().navigate(R.id.action_add_plant_to_scanner)
        }
    }

    private fun openPhotoEditor() {
        val rawPath = when {
            selectedPhotoUri != null -> selectedPhotoUri.toString()
            existingPhotoUri.isNotBlank() -> existingPhotoUri
            else -> return
        }
        // BitmapFactory.decodeFile can't handle content:// URIs — copy to a temp file first
        val sourcePath: String? = if (rawPath.startsWith("content://")) {
            resolveUriToFilePath(Uri.parse(rawPath))
        } else {
            rawPath
        }
        if (sourcePath.isNullOrBlank()) return

        val bundle = Bundle().apply {
            putString(PhotoEditorFragment.ARG_IMAGE_PATH, sourcePath)
        }
        findNavController().navigate(R.id.action_add_plant_to_photo_editor, bundle)
    }

    private fun resolveUriToFilePath(uri: Uri): String? {
        if (uri.scheme != "content") return uri.path
        return try {
            val tmp = File(requireContext().cacheDir, "edit_src_${System.currentTimeMillis()}.jpg")
            requireContext().contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { input.copyTo(it) }
            }
            tmp.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    private fun checkCameraPermissionAndLaunch() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            launchCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun launchCamera() {
        val photoFile = createImageFile() ?: return
        cameraImageUri = androidx.core.content.FileProvider.getUriForFile(
            requireContext(),
            "${requireContext().packageName}.provider",
            photoFile
        )
        cameraLauncher.launch(cameraImageUri)
    }

    private fun createImageFile(): File? = try {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val storageDir = requireContext().getExternalFilesDir(Environment.DIRECTORY_PICTURES)
        File.createTempFile("PLANT_${timestamp}_", ".jpg", storageDir)
    } catch (e: IOException) {
        null
    }

    private fun loadPhoto(uri: Uri) {
        selectedPhotoUri = uri
        binding.layoutPhotoPlaceholder.isVisible = false
        binding.ivPlantPhoto.isVisible = true
        Glide.with(this).load(uri).centerCrop().into(binding.ivPlantPhoto)
    }

    private fun loadPhotoFromUri(uriString: String) {
        binding.layoutPhotoPlaceholder.isVisible = false
        binding.ivPlantPhoto.isVisible = true
        Glide.with(this)
            .load(
                if (uriString.startsWith("content://")) Uri.parse(uriString)
                else File(uriString)
            )
            .centerCrop()
            .into(binding.ivPlantPhoto)
    }

    private fun getSizeGoal(): String = when (binding.chipGroupSizeGoal.checkedChipId) {
        R.id.chipSizeGrow -> "Grow"
        R.id.chipSizeTrim -> "Trim back"
        else -> "Maintain"
    }

    private fun getLightRequirement(): String = when (binding.chipGroupLight.checkedChipId) {
        R.id.chipLightFull -> "Full sun"
        R.id.chipLightShade -> "Shade"
        else -> "Partial shade"
    }

    private fun savePlant() {
        val name = binding.etPlantName.text?.toString()?.trim().takeIf { !it.isNullOrBlank() } ?: "Nameless"
        val photoUri = selectedPhotoUri?.toString() ?: existingPhotoUri
        val fertInterval = if (binding.switchFertilizing.isChecked) fertilizingDays else 0

        val existing = editingPlant
        if (existing != null) {
            val updated = existing.copy(
                name = name,
                species = binding.etSpecies.text?.toString()?.trim().orEmpty(),
                photoUri = photoUri,
                wateringIntervalDays = wateringDays,
                fertilizingIntervalDays = fertInterval,
                sizeGoal = getSizeGoal(),
                lightRequirement = getLightRequirement(),
                notes = binding.etNotes.text?.toString()?.trim().orEmpty()
            )
            viewModel.updatePlant(updated)
        } else {
            val plant = Plant(
                name = name,
                species = binding.etSpecies.text?.toString()?.trim().orEmpty(),
                photoUri = photoUri,
                wateringIntervalDays = wateringDays,
                fertilizingIntervalDays = fertInterval,
                sizeGoal = getSizeGoal(),
                lightRequirement = getLightRequirement(),
                notes = binding.etNotes.text?.toString()?.trim().orEmpty()
            )
            viewModel.insertPlant(plant)
        }

        binding.btnSavePlant.text = "Saved! ✓"
        binding.btnSavePlant.isEnabled = false
        binding.root.postDelayed({ findNavController().navigateUp() }, 600)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val ARG_PREFILL_NAME = "prefill_name"
        const val ARG_PREFILL_SPECIES = "prefill_species"
        const val ARG_PREFILL_PHOTO_PATH = "prefill_photo_path"
        const val ARG_PLANT_ID = "plantId"
    }
}
