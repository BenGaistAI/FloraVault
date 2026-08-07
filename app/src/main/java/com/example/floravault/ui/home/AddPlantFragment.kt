package com.example.floravault.ui.home

import android.Manifest
import android.app.AlarmManager
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.example.floravault.R
import com.example.floravault.data.local.Plant
import com.example.floravault.databinding.FragmentAddPlantBinding
import com.example.floravault.notifications.ReminderScheduler
import com.example.floravault.ui.editor.PhotoEditorFragment
import com.example.floravault.ui.scanner.PlantIdentificationResultFragment
import com.google.android.material.chip.ChipGroup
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
    private var lightTooltipHideRunnable: Runnable? = null

    // Reminder state
    private var waterTimeHour = 9
    private var waterTimeMinute = 0
    private var fertTimeHour = 9
    private var fertTimeMinute = 0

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

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* permission handled silently */ }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAddPlantBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        Log.d(TAG, "onViewCreated: registering pendingEditedPhotoPath observer")
        viewModel.pendingEditedPhotoPath.observe(viewLifecycleOwner) { path ->
            Log.d(TAG, "pendingEditedPhotoPath observer fired: path=$path")
            if (!path.isNullOrBlank()) {
                Log.d(TAG, "pendingEditedPhotoPath: applying edited photo, clearing ViewModel value")
                viewModel.setPendingEditedPhotoPath(null)
                selectedPhotoUri = null
                existingPhotoUri = path
                loadPhotoFromUri(path)
            }
        }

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

        // Observe new plant insert to schedule its reminder
        viewModel.lastInsertedPlant.observe(viewLifecycleOwner) { plant ->
            if (plant != null) {
                lifecycleScope.launch {
                    ReminderScheduler.schedulePlantReminders(requireContext(), plant)
                }
                viewModel.clearLastInsertedPlant()
            }
        }

        setupSteppers()
        setupNotesToggle()
        setupReminderUI()

        binding.toggleSizeGoal.check(R.id.btnMaintain)
        binding.toggleLight.check(R.id.btnPartial)
        setupLightTooltips()

        val plantId = arguments?.getInt(ARG_PLANT_ID, -1) ?: -1
        if (plantId > 0) {
            enterEditMode(plantId)
        } else {
            applyPrefillArgs()
        }

        binding.photoContainer.setOnClickListener { showPhotoSourceDialog() }
        binding.btnSavePlant.setOnClickListener { savePlant() }
    }

    // ── Light tooltip ─────────────────────────────────────────────────────────

    private fun setupLightTooltips() {
        binding.toggleLight.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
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

    // ── Reminder UI ───────────────────────────────────────────────────────────

    private fun setupReminderUI() {
        binding.toggleReminderMode.check(R.id.btnReminderNone)

        binding.toggleReminderMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            TransitionManager.beginDelayedTransition(binding.cardReminders, AutoTransition())
            when (checkedId) {
                R.id.btnReminderNone -> {
                    binding.layoutCareOptions.isVisible = false
                }
                R.id.btnReminderCycle -> {
                    binding.layoutCareOptions.isVisible = true
                    applyCycleSubViews()
                    requestNotifPermissionIfNeeded()
                }
                R.id.btnReminderScheduled -> {
                    binding.layoutCareOptions.isVisible = true
                    applyScheduledSubViews()
                    requestNotifPermissionIfNeeded()
                    requestExactAlarmIfNeeded()
                }
            }
        }

        binding.switchWatering.setOnCheckedChangeListener { _, checked ->
            TransitionManager.beginDelayedTransition(binding.cardReminders, AutoTransition())
            when (getReminderMode()) {
                "CYCLE"      -> binding.layoutWateringInterval.isVisible = checked
                "TIME_BASED" -> binding.layoutWaterScheduled.isVisible = checked
            }
        }

        binding.switchFertilizing.setOnCheckedChangeListener { _, checked ->
            TransitionManager.beginDelayedTransition(binding.cardReminders, AutoTransition())
            when (getReminderMode()) {
                "CYCLE"      -> binding.layoutFertilizingInterval.isVisible = checked
                "TIME_BASED" -> binding.layoutFertReminder.isVisible = checked
            }
        }

        binding.btnWaterTime.setOnClickListener {
            TimePickerDialog(requireContext(), { _, h, m ->
                waterTimeHour = h; waterTimeMinute = m
                binding.btnWaterTime.text = formatTime(h, m)
            }, waterTimeHour, waterTimeMinute, false).show()
        }

        binding.btnFertTime.setOnClickListener {
            TimePickerDialog(requireContext(), { _, h, m ->
                fertTimeHour = h; fertTimeMinute = m
                binding.btnFertTime.text = formatTime(h, m)
            }, fertTimeHour, fertTimeMinute, false).show()
        }
    }

    private fun applyCycleSubViews() {
        binding.layoutWateringInterval.isVisible = binding.switchWatering.isChecked
        binding.layoutWaterScheduled.isVisible = false
        binding.layoutFertilizingInterval.isVisible = binding.switchFertilizing.isChecked
        binding.layoutFertReminder.isVisible = false
    }

    private fun applyScheduledSubViews() {
        binding.layoutWateringInterval.isVisible = false
        binding.layoutWaterScheduled.isVisible = binding.switchWatering.isChecked
        binding.layoutFertilizingInterval.isVisible = false
        binding.layoutFertReminder.isVisible = binding.switchFertilizing.isChecked
    }

    private fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // On Android 12 (API 31-32), SCHEDULE_EXACT_ALARM can be revoked by the user.
    // On API 33+, USE_EXACT_ALARM is auto-granted so this prompt never shows.
    private fun requestExactAlarmIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val am = requireContext().getSystemService(AlarmManager::class.java)
        if (!am.canScheduleExactAlarms()) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Allow Exact Alarms")
                .setMessage("To deliver scheduled plant reminders at the exact time you choose, FloraVault needs permission to schedule exact alarms. Tap 'Open Settings' and enable 'Alarms & Reminders'.")
                .setPositiveButton("Open Settings") { _, _ ->
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.fromParts("package", requireContext().packageName, null)
                    })
                }
                .setNegativeButton("Not Now", null)
                .show()
        }
    }

    private fun formatTime(hour: Int, minute: Int): String {
        val amPm = if (hour < 12) "AM" else "PM"
        val h = if (hour == 0) 12 else if (hour > 12) hour - 12 else hour
        return "%d:%02d %s".format(h, minute, amPm)
    }

    private fun getReminderMode(): String = when (binding.toggleReminderMode.checkedButtonId) {
        R.id.btnReminderCycle -> "CYCLE"
        R.id.btnReminderScheduled -> "TIME_BASED"
        else -> "NONE"
    }

    private fun getCheckedDays(chipGroup: ChipGroup): String {
        val dayIds = listOf(
            R.id.chipWaterMon to 1, R.id.chipWaterTue to 2, R.id.chipWaterWed to 3,
            R.id.chipWaterThu to 4, R.id.chipWaterFri to 5,
            R.id.chipWaterSat to 6, R.id.chipWaterSun to 7
        ) + listOf(
            R.id.chipFertMon to 1, R.id.chipFertTue to 2, R.id.chipFertWed to 3,
            R.id.chipFertThu to 4, R.id.chipFertFri to 5,
            R.id.chipFertSat to 6, R.id.chipFertSun to 7
        )
        return chipGroup.checkedChipIds.mapNotNull { chipId ->
            dayIds.firstOrNull { it.first == chipId }?.second
        }.sorted().joinToString(",")
    }

    private fun populateReminderFields(plant: Plant) {
        when (plant.reminderMode) {
            "CYCLE" -> binding.toggleReminderMode.check(R.id.btnReminderCycle)
            "TIME_BASED" -> binding.toggleReminderMode.check(R.id.btnReminderScheduled)
            else -> binding.toggleReminderMode.check(R.id.btnReminderNone)
        }

        waterTimeHour = plant.waterReminderTimeHour
        waterTimeMinute = plant.waterReminderTimeMinute
        fertTimeHour = plant.fertilizeReminderTimeHour
        fertTimeMinute = plant.fertilizeReminderTimeMinute

        binding.btnWaterTime.text = formatTime(waterTimeHour, waterTimeMinute)
        binding.btnFertTime.text = formatTime(fertTimeHour, fertTimeMinute)

        // Restore selected day chips from stored days string
        restoreDayChips(plant.waterReminderDays, isWater = true)
        restoreDayChips(plant.fertilizeReminderDays, isWater = false)
    }

    private fun restoreDayChips(daysStr: String, isWater: Boolean) {
        if (daysStr.isBlank()) return
        val days = daysStr.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        val chipMap = if (isWater) mapOf(
            1 to R.id.chipWaterMon, 2 to R.id.chipWaterTue, 3 to R.id.chipWaterWed,
            4 to R.id.chipWaterThu, 5 to R.id.chipWaterFri,
            6 to R.id.chipWaterSat, 7 to R.id.chipWaterSun
        ) else mapOf(
            1 to R.id.chipFertMon, 2 to R.id.chipFertTue, 3 to R.id.chipFertWed,
            4 to R.id.chipFertThu, 5 to R.id.chipFertFri,
            6 to R.id.chipFertSat, 7 to R.id.chipFertSun
        )
        days.forEach { day -> chipMap[day]?.let { binding.root.findViewById<com.google.android.material.chip.Chip>(it)?.isChecked = true } }
    }

    // ── Steppers ──────────────────────────────────────────────────────────────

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

    private fun setupNotesToggle() {
        binding.headerNotes.setOnClickListener {
            notesExpanded = !notesExpanded
            TransitionManager.beginDelayedTransition(binding.cardNotes, AutoTransition())
            binding.layoutNotesContent.isVisible = notesExpanded
            binding.ivNotesArrow.animate()
                .rotation(if (notesExpanded) 90f else 0f)
                .setDuration(250).start()
        }
    }

    // ── Edit mode ─────────────────────────────────────────────────────────────

    private fun enterEditMode(plantId: Int) {
        binding.toolbar.title = "Edit Plant"
        binding.btnSavePlant.text = "Update Plant"
        viewLifecycleOwner.lifecycleScope.launch {
            val plant = viewModel.repository.getPlantById(plantId) ?: return@launch
            editingPlant = plant
            // Only use the DB photo if the observer hasn't already applied an edited photo.
            // When Navigation recreates the view on back-nav, the observer fires before this
            // coroutine resumes, so existingPhotoUri may already be the edited cache path.
            if (existingPhotoUri.isBlank()) {
                existingPhotoUri = plant.photoUri
            }
            Log.d(TAG, "enterEditMode: existingPhotoUri=$existingPhotoUri (plant.photoUri=${plant.photoUri})")
            populateEditFields(plant)
            applyPendingScanResult()
        }
    }

    private fun populateEditFields(plant: Plant) {
        binding.etNickname.setText(plant.nickname ?: "")
        binding.etPlantName.setText(plant.name)
        binding.etSpecies.setText(plant.species)
        binding.etNotes.setText(plant.notes)

        if (plant.wateringIntervalDays > 0) wateringDays = plant.wateringIntervalDays
        binding.switchWatering.isChecked = plant.wateringIntervalDays > 0
        updateWateringLabel()

        if (plant.fertilizingIntervalDays > 0) fertilizingDays = plant.fertilizingIntervalDays
        binding.switchFertilizing.isChecked = plant.fertilizingIntervalDays > 0
        updateFertilizingLabel()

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

        if (plant.notes.isNotBlank()) {
            notesExpanded = true
            binding.layoutNotesContent.isVisible = true
            binding.ivNotesArrow.rotation = 90f
        }

        // existingPhotoUri is already set to either the edited path or plant.photoUri
        if (existingPhotoUri.isNotBlank()) loadPhotoFromUri(existingPhotoUri)

        populateReminderFields(plant)
    }

    // ── Scan result ───────────────────────────────────────────────────────────

    private fun applyPendingScanResult() {
        val bundle = pendingScanResult ?: return
        val plantId = arguments?.getInt(ARG_PLANT_ID, -1) ?: -1
        if (plantId > 0 && editingPlant == null) return
        pendingScanResult = null

        val name = bundle.getString(ARG_PREFILL_NAME)?.takeIf { it.isNotBlank() }
        val species = bundle.getString(ARG_PREFILL_SPECIES)?.takeIf { it.isNotBlank() }
        val photoPath = bundle.getString(ARG_PREFILL_PHOTO_PATH)?.takeIf { it.isNotBlank() }

        // Nickname intentionally left blank — user fills it themselves
        name?.let { binding.etPlantName.setText(it) }
        species?.let { binding.etSpecies.setText(it) }
        photoPath?.let { selectedPhotoUri = null; existingPhotoUri = it; loadPhotoFromUri(it) }
        if (name != null || species != null) {
            binding.cardScanBanner.isVisible = true
            binding.tvScanBannerName.text = "🔍 Identified as ${species ?: name} — customize below"
        }
    }

    private fun applyPrefillArgs() {
        val name = arguments?.getString(ARG_PREFILL_NAME)?.takeIf { it.isNotBlank() }
        val species = arguments?.getString(ARG_PREFILL_SPECIES)?.takeIf { it.isNotBlank() }
        val photoPath = arguments?.getString(ARG_PREFILL_PHOTO_PATH)?.takeIf { it.isNotBlank() }

        // Nickname intentionally left blank — user fills it themselves
        name?.let { binding.etPlantName.setText(it) }
        species?.let { binding.etSpecies.setText(it) }
        // Only apply prefill photo if the observer hasn't already set an edited photo
        if (photoPath != null && existingPhotoUri.isBlank()) {
            existingPhotoUri = photoPath
            loadPhotoFromUri(photoPath)
        }
        if (name != null || species != null) {
            binding.cardScanBanner.isVisible = true
            binding.tvScanBannerName.text = "🔍 Identified as ${species ?: name} — customize below"
        }
    }

    // ── Photo ─────────────────────────────────────────────────────────────────

    private fun showPhotoSourceDialog() {
        val hasPhoto = selectedPhotoUri != null || existingPhotoUri.isNotBlank()
        val options = buildList {
            add("Take Photo"); add("Choose from Gallery"); add("Scan & Identify Plant")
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
            }.show()
    }

    private fun navigateToScanner() {
        val plantId = arguments?.getInt(ARG_PLANT_ID, -1) ?: -1
        if (plantId > 0) {
            findNavController().navigate(R.id.action_add_plant_to_scanner_keepback, Bundle().apply {
                putBoolean(PlantIdentificationResultFragment.ARG_RETURN_TO_CALLER, true)
            })
        } else {
            findNavController().navigate(R.id.action_add_plant_to_scanner)
        }
    }

    private fun openPhotoEditor() {
        val rawPath = when {
            selectedPhotoUri != null -> selectedPhotoUri.toString()
            existingPhotoUri.isNotBlank() -> existingPhotoUri
            else -> { Log.w(TAG, "openPhotoEditor: no photo source available"); return }
        }
        Log.d(TAG, "openPhotoEditor: rawPath=$rawPath")
        val sourcePath = if (rawPath.startsWith("content://")) resolveUriToFilePath(Uri.parse(rawPath)) else rawPath
        Log.d(TAG, "openPhotoEditor: sourcePath=$sourcePath")
        if (sourcePath.isNullOrBlank()) {
            Log.e(TAG, "openPhotoEditor: sourcePath is null/blank – aborting navigation")
            return
        }
        val f = File(sourcePath)
        Log.d(TAG, "openPhotoEditor: file exists=${f.exists()} size=${f.length()}")
        findNavController().navigate(R.id.action_add_plant_to_photo_editor, Bundle().apply {
            putString(PhotoEditorFragment.ARG_IMAGE_PATH, sourcePath)
        })
    }

    private fun resolveUriToFilePath(uri: Uri): String? {
        if (uri.scheme != "content") return uri.path
        return try {
            val tmp = File(requireContext().cacheDir, "edit_src_${System.currentTimeMillis()}.jpg")
            val stream = requireContext().contentResolver.openInputStream(uri)
            if (stream == null) {
                Log.e(TAG, "resolveUriToFilePath: openInputStream returned null for uri=$uri")
                return null
            }
            stream.use { input ->
                tmp.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            Log.d(TAG, "resolveUriToFilePath: copied uri=$uri to ${tmp.absolutePath} size=${tmp.length()}")
            tmp.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "resolveUriToFilePath: exception for uri=$uri: $e")
            null
        }
    }

    private fun checkCameraPermissionAndLaunch() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED) launchCamera()
        else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun launchCamera() {
        val photoFile = createImageFile() ?: return
        cameraImageUri = androidx.core.content.FileProvider.getUriForFile(
            requireContext(), "${requireContext().packageName}.provider", photoFile)
        cameraLauncher.launch(cameraImageUri)
    }

    private fun createImageFile(): File? = try {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        File.createTempFile("PLANT_${ts}_", ".jpg", requireContext().getExternalFilesDir(Environment.DIRECTORY_PICTURES))
    } catch (_: IOException) { null }

    private fun loadPhoto(uri: Uri) {
        selectedPhotoUri = uri
        binding.layoutPhotoPlaceholder.isVisible = false
        binding.ivPlantPhoto.isVisible = true
        Glide.with(this).load(uri).centerCrop().into(binding.ivPlantPhoto)
    }

    private fun loadPhotoFromUri(uriString: String) {
        Log.d(TAG, "loadPhotoFromUri: uriString=$uriString")
        binding.layoutPhotoPlaceholder.isVisible = false
        binding.ivPlantPhoto.isVisible = true
        if (uriString.startsWith("content://")) {
            Glide.with(this)
                .load(Uri.parse(uriString))
                .centerCrop()
                .listener(makeGlideLogListener("content-uri: $uriString"))
                .into(binding.ivPlantPhoto)
        } else {
            val file = File(uriString)
            Log.d(TAG, "loadPhotoFromUri: file exists=${file.exists()} size=${file.length()}")
            Glide.with(this)
                .load(file)
                .skipMemoryCache(true)
                .diskCacheStrategy(DiskCacheStrategy.NONE)
                .centerCrop()
                .listener(makeGlideLogListener("file: $uriString"))
                .into(binding.ivPlantPhoto)
        }
    }

    private fun makeGlideLogListener(label: String) = object : RequestListener<Drawable> {
        override fun onLoadFailed(
            e: GlideException?,
            model: Any?,
            target: Target<Drawable>,
            isFirstResource: Boolean
        ): Boolean {
            Log.e(TAG, "Glide FAILED ($label): ${e?.message} causes=${e?.rootCauses?.map { it.message }}")
            return false
        }
        override fun onResourceReady(
            resource: Drawable,
            model: Any,
            target: Target<Drawable>,
            dataSource: DataSource,
            isFirstResource: Boolean
        ): Boolean {
            Log.d(TAG, "Glide SUCCESS ($label) dataSource=$dataSource")
            return false
        }
    }

    // ── Save ──────────────────────────────────────────────────────────────────

    private fun getSizeGoal(): String = when (binding.toggleSizeGoal.checkedButtonId) {
        R.id.btnGrow -> "Grow"
        R.id.btnTrim -> "Trim back"
        else -> "Maintain"
    }

    private fun getLightRequirement(): String = when (binding.toggleLight.checkedButtonId) {
        R.id.btnFullSun -> "Full sun"
        R.id.btnShade -> "Shade"
        R.id.btnIndoor -> "Indoor"
        else -> "Partial shade"
    }

    private fun copyCacheImageToPermanent(cachePath: String): String? {
        return try {
            val src = File(cachePath)
            if (!src.exists()) return null
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val dst = File(
                requireContext().getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                "PLANT_SCAN_${ts}.jpg"
            )
            src.copyTo(dst, overwrite = true)
            dst.absolutePath
        } catch (_: Exception) { null }
    }

    private fun savePlant() {
        val name = binding.etPlantName.text?.toString()?.trim().takeIf { !it.isNullOrBlank() } ?: "Nameless"
        val nickname = binding.etNickname.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
        // Scanner images land in cache as bare paths; copy to permanent storage before saving
        var photoUri = selectedPhotoUri?.toString() ?: existingPhotoUri
        Log.d(TAG, "savePlant: selectedPhotoUri=$selectedPhotoUri existingPhotoUri=$existingPhotoUri → photoUri=$photoUri")
        if (photoUri.startsWith("/") && photoUri.contains("/cache/")) {
            val permanent = copyCacheImageToPermanent(photoUri)
            Log.d(TAG, "savePlant: copyCacheImageToPermanent($photoUri) → $permanent")
            photoUri = permanent ?: photoUri
        }
        Log.d(TAG, "savePlant: final photoUri=$photoUri")
        val reminderMode = getReminderMode()
        val waterInterval = if (reminderMode != "NONE" && binding.switchWatering.isChecked) wateringDays else 0
        val fertInterval = if (reminderMode != "NONE" && binding.switchFertilizing.isChecked) fertilizingDays else 0
        val waterDays = getCheckedDays(binding.chipGroupWaterDays)
        val fertDays = getCheckedDays(binding.chipGroupFertDays)

        val existing = editingPlant
        if (existing != null) {
            val updated = existing.copy(
                nickname = nickname,
                name = name,
                species = binding.etSpecies.text?.toString()?.trim().orEmpty(),
                photoUri = photoUri,
                wateringIntervalDays = waterInterval,
                fertilizingIntervalDays = fertInterval,
                sizeGoal = getSizeGoal(),
                lightRequirement = getLightRequirement(),
                notes = binding.etNotes.text?.toString()?.trim().orEmpty(),
                reminderMode = reminderMode,
                waterReminderTimeHour = waterTimeHour,
                waterReminderTimeMinute = waterTimeMinute,
                waterReminderDays = waterDays,
                fertilizeReminderTimeHour = fertTimeHour,
                fertilizeReminderTimeMinute = fertTimeMinute,
                fertilizeReminderDays = fertDays
            )
            viewModel.updatePlant(updated)
            lifecycleScope.launch {
                ReminderScheduler.schedulePlantReminders(requireContext(), updated)
            }
            addToCatalogSilently(updated.species, photoUri)
        } else {
            val plant = Plant(
                nickname = nickname,
                name = name,
                species = binding.etSpecies.text?.toString()?.trim().orEmpty(),
                photoUri = photoUri,
                wateringIntervalDays = waterInterval,
                fertilizingIntervalDays = fertInterval,
                sizeGoal = getSizeGoal(),
                lightRequirement = getLightRequirement(),
                notes = binding.etNotes.text?.toString()?.trim().orEmpty(),
                reminderMode = reminderMode,
                waterReminderTimeHour = waterTimeHour,
                waterReminderTimeMinute = waterTimeMinute,
                waterReminderDays = waterDays,
                fertilizeReminderTimeHour = fertTimeHour,
                fertilizeReminderTimeMinute = fertTimeMinute,
                fertilizeReminderDays = fertDays
            )
            viewModel.insertPlant(plant) // triggers lastInsertedPlant → schedules reminder
            addToCatalogSilently(plant.species, photoUri)
        }

        binding.btnSavePlant.setText(R.string.btn_saved)
        binding.btnSavePlant.isEnabled = false
        binding.root.postDelayed({ findNavController().navigateUp() }, 600)
    }

    private fun addToCatalogSilently(species: String, photoUri: String) {
        val scientificName = species.trim().takeIf { it.isNotBlank() } ?: return
        if (photoUri.isBlank()) return
        viewModel.addToCatalog(
            scientificName = scientificName,
            commonName = scientificName,
            photoUri = photoUri,
            fromGarden = true
        )
    }

    override fun onDestroyView() {
        lightTooltipHideRunnable?.let { binding.root.removeCallbacks(it) }
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val TAG = "AddPlantFrag"
        const val ARG_PREFILL_NAME = "prefill_name"
        const val ARG_PREFILL_SPECIES = "prefill_species"
        const val ARG_PREFILL_PHOTO_PATH = "prefill_photo_path"
        const val ARG_PLANT_ID = "plantId"
    }
}
