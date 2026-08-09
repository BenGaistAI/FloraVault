package com.example.floravault.ui.plant

import android.Manifest
import android.app.AlarmManager
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.app.Dialog
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.example.floravault.R
import com.example.floravault.data.local.LogEntry
import com.example.floravault.data.local.Plant
import com.example.floravault.data.local.displayName
import com.example.floravault.data.local.displaySubtitle
import com.example.floravault.databinding.FragmentPlantProfileBinding
import com.example.floravault.notifications.ReminderScheduler
import com.example.floravault.ui.disease.HealthCheckResultFragment
import com.example.floravault.ui.editor.PhotoEditorFragment
import com.example.floravault.ui.home.HomeViewModel
import com.example.floravault.ui.settings.PrivacySettings
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class PlantProfileFragment : Fragment() {

    private var _binding: FragmentPlantProfileBinding? = null
    private val binding get() = _binding!!

    private val homeViewModel: HomeViewModel by activityViewModels()

    private val viewModel: PlantProfileViewModel by viewModels {
        val plantId = arguments?.getInt("plantId", -1) ?: -1
        PlantProfileViewModel.Factory(requireActivity().application, homeViewModel.repository, plantId)
    }

    private var cameraImageUri: Uri? = null
    private var reminderSectionPrefilled = false
    private var lastTapTime = 0L
    private var currentPlant: Plant? = null
    private var fullScreenPhotoDialog: Dialog? = null

    // Reminder state (mirrors AddPlantFragment)
    private var wateringDays = 7
    private var fertilizingDays = 30
    private var waterTimeHour = 9
    private var waterTimeMinute = 0
    private var fertTimeHour = 9
    private var fertTimeMinute = 0

    private val galleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> uri?.let { onPhotoPicked(it) } }

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success -> if (success) cameraImageUri?.let { onPhotoPicked(it) } }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCamera()
        else Snackbar.make(binding.root, "Camera permission required", Snackbar.LENGTH_SHORT).show()
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* silently accepted or ignored */ }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPlantProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupToolbar()
        observeViewModel()
        setupButtons()
        setupReminderSection()
        setupHeroDoubleTap()
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_take_photo -> { checkCameraPermissionAndLaunch(); true }
                R.id.action_pick_gallery -> { galleryLauncher.launch("image/*"); true }
                R.id.action_scan_identify -> {
                    findNavController().navigate(R.id.action_profile_to_scanner)
                    true
                }
                R.id.action_edit_photo -> { openPhotoEditor(); true }
                else -> false
            }
        }
    }

    private fun observeViewModel() {
        viewModel.plant.observe(viewLifecycleOwner) { plant ->
            plant ?: return@observe
            bindPlantHeader(plant)
            bindCareSchedule(plant)
            bindPlantInfo(plant)
            if (!reminderSectionPrefilled) {
                reminderSectionPrefilled = true
                prefillReminderSection(plant)
            }
        }

        viewModel.logs.observe(viewLifecycleOwner) { logs ->
            binding.tvActivitySummary.text = when (logs.size) {
                0 -> "No activity recorded yet"
                1 -> "1 activity recorded"
                else -> "${logs.size} activities recorded"
            }
            val lastCheck = logs.firstOrNull { it.action.startsWith("Health Check:") }
            bindLastHealthCheck(lastCheck)
        }

        viewModel.navigateBack.observe(viewLifecycleOwner) { should ->
            if (should) {
                viewModel.onNavigatedBack()
                findNavController().popBackStack()
            }
        }

        homeViewModel.pendingEditedPhotoPath.observe(viewLifecycleOwner) { path ->
            if (!path.isNullOrBlank()) {
                homeViewModel.setPendingEditedPhotoPath(null)
                lifecycleScope.launch {
                    val permanentPath = copyCacheImageToPermanent(path) ?: path
                    viewModel.updatePlantPhoto(permanentPath)
                }
            }
        }
    }

    private fun setupButtons() {
        binding.chipLogWatering.setOnClickListener {
            viewModel.logWatering()
            Snackbar.make(binding.root, "Watering logged! 💧", Snackbar.LENGTH_SHORT).show()
        }

        binding.chipLogFertilizing.setOnClickListener {
            viewModel.logFertilizing()
            Snackbar.make(binding.root, "Fertilizing logged! 🌱", Snackbar.LENGTH_SHORT).show()
        }

        binding.btnEditPlantInfo.setOnClickListener { showEditPlantInfoDialog() }

        binding.btnViewFullLog.setOnClickListener { showActivityLogSheet() }

        binding.btnLogActivity.setOnClickListener { showLogActivityDialog() }

        binding.btnScanForDisease.setOnClickListener {
            val bundle = Bundle().apply { putInt("plantId", viewModel.plantId) }
            findNavController().navigate(R.id.action_profile_to_disease_detector, bundle)
        }

        binding.btnViewHealthHistory.setOnClickListener { showHealthHistoryDialog() }

        binding.btnDeletePlant.setOnClickListener { showDeleteDialog() }
    }

    private fun setupReminderSection() {
        viewModel.reminderSectionExpanded.observe(viewLifecycleOwner) { expanded ->
            binding.layoutReminderContent.isVisible = expanded
            binding.ivReminderChevron.rotation = if (expanded) 90f else 0f
        }

        binding.headerReminderSettings.setOnClickListener {
            viewModel.reminderSectionExpanded.value = !(viewModel.reminderSectionExpanded.value ?: false)
        }

        binding.toggleReminderMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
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
            when (getReminderMode()) {
                "CYCLE" -> binding.layoutWateringInterval.isVisible = checked
                "TIME_BASED" -> binding.layoutWaterScheduled.isVisible = checked
            }
        }

        binding.switchFertilizing.setOnCheckedChangeListener { _, checked ->
            when (getReminderMode()) {
                "CYCLE" -> binding.layoutFertilizingInterval.isVisible = checked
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

        binding.btnWaterMinus.setOnClickListener {
            if (wateringDays > 1) { wateringDays--; binding.tvWateringDays.text = "$wateringDays days" }
        }
        binding.btnWaterPlus.setOnClickListener {
            if (wateringDays < 365) { wateringDays++; binding.tvWateringDays.text = "$wateringDays days" }
        }
        binding.btnFertMinus.setOnClickListener {
            if (fertilizingDays > 1) { fertilizingDays--; binding.tvFertilizingDays.text = "$fertilizingDays days" }
        }
        binding.btnFertPlus.setOnClickListener {
            if (fertilizingDays < 365) { fertilizingDays++; binding.tvFertilizingDays.text = "$fertilizingDays days" }
        }

        binding.btnSaveReminders.setOnClickListener { saveReminderSettings() }
    }

    private fun setupHeroDoubleTap() {
        binding.ivPlantHero.setOnClickListener {
            val now = System.currentTimeMillis()
            if (now - lastTapTime < 300) {
                showFullScreenPhoto()
            }
            lastTapTime = now
        }
    }

    private fun showFullScreenPhoto() {
        val photoUri = currentPlant?.photoUri ?: return
        val dialog = Dialog(requireContext(), android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.setContentView(R.layout.dialog_fullscreen_photo)
        val imageView = dialog.findViewById<ImageView>(R.id.ivFullPhoto)
        Glide.with(this).load(photoUri).into(imageView)
        dialog.findViewById<View>(R.id.btnClose).setOnClickListener { dialog.dismiss() }
        imageView.setOnClickListener { dialog.dismiss() }
        dialog.setOnDismissListener { if (fullScreenPhotoDialog == dialog) fullScreenPhotoDialog = null }
        dialog.show()
        fullScreenPhotoDialog = dialog
    }

    // ── Dialog / sheet helpers ────────────────────────────────────────────────

    private fun showEditPlantInfoDialog() {
        EditPlantInfoDialogFragment.newInstance(viewModel.plantId)
            .show(childFragmentManager, EditPlantInfoDialogFragment.TAG)
    }

    private fun showActivityLogSheet() {
        val plantName = viewModel.plant.value?.displayName() ?: ""
        ActivityLogBottomSheetFragment.newInstance(viewModel.plantId, plantName)
            .show(childFragmentManager, ActivityLogBottomSheetFragment.TAG)
    }

    // ── Data binding helpers ─────────────────────────────────────────────────

    private fun bindPlantHeader(plant: Plant) {
        currentPlant = plant
        binding.toolbar.title = plant.displayName()
        binding.tvPlantName.text = plant.displayName()
        binding.tvSpeciesName.text = plant.displaySubtitle()
        binding.tvSpeciesName.isVisible = plant.displaySubtitle().isNotBlank()

        if (plant.photoUri.isNotBlank()) {
            val source = if (plant.photoUri.startsWith("content://")) Uri.parse(plant.photoUri)
                         else File(plant.photoUri)
            Glide.with(this)
                .load(source)
                .skipMemoryCache(true)
                .diskCacheStrategy(DiskCacheStrategy.NONE)
                .centerCrop()
                .placeholder(R.drawable.ic_leaf_placeholder)
                .into(binding.ivPlantHero)
        } else {
            binding.ivPlantHero.setImageResource(R.drawable.ic_leaf_placeholder)
        }

        if (plant.isHealthy) {
            binding.chipHealth.text = "Healthy 💚"
            binding.chipHealth.chipBackgroundColor =
                ContextCompat.getColorStateList(requireContext(), R.color.green_500)
            binding.chipHealth.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.white))
        } else {
            binding.chipHealth.text = "Needs Attention 🔴"
            binding.chipHealth.chipBackgroundColor =
                ContextCompat.getColorStateList(requireContext(), R.color.red_500)
            binding.chipHealth.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.white))
        }
    }

    private fun bindCareSchedule(plant: Plant) {
        val now = System.currentTimeMillis()
        val wateringActive = (plant.reminderMode == "CYCLE" || plant.reminderMode == "TIME_BASED") && plant.wateringIntervalDays > 0

        if (wateringActive) {
            if (plant.reminderMode == "TIME_BASED") {
                val nextMs = ReminderScheduler.nextAlarmMs(
                    plant.waterReminderTimeHour, plant.waterReminderTimeMinute, plant.waterReminderDays
                )
                binding.tvWateringSchedule.text = "💧 Next watering reminder: ${formatTimeUntil(nextMs - now)}"
                binding.progressWatering.setProgressCompat(0, false)
                binding.progressWatering.setIndicatorColor(
                    ContextCompat.getColor(requireContext(), R.color.green_500)
                )
            } else {
                binding.tvWateringSchedule.text = "💧 Water every ${plant.wateringIntervalDays} days"
                val waterProgress = careProgress(plant.lastWatered, plant.wateringIntervalDays, now)
                binding.progressWatering.setProgressCompat(waterProgress.coerceAtMost(100), true)
                binding.progressWatering.setIndicatorColor(progressColor(waterProgress))
            }
            binding.progressWatering.isVisible = true
        } else {
            binding.progressWatering.isVisible = false
        }
        binding.tvWateringSchedule.isVisible = wateringActive
        binding.chipLogWatering.isVisible = wateringActive
        binding.tvLastWatered.text = if (plant.lastWatered == 0L) "Never watered"
            else "Last watered: ${formatDaysAgo(now - plant.lastWatered)}"

        val fertEnabled = plant.fertilizingIntervalDays > 0
        binding.layoutFertilizingSection.isVisible = fertEnabled
        if (fertEnabled) {
            val fertActive = plant.reminderMode == "CYCLE" || plant.reminderMode == "TIME_BASED"
            if (fertActive) {
                if (plant.reminderMode == "TIME_BASED") {
                    val nextMs = ReminderScheduler.nextAlarmMs(
                        plant.fertilizeReminderTimeHour, plant.fertilizeReminderTimeMinute,
                        plant.fertilizeReminderDays
                    )
                    binding.tvFertilizingSchedule.text =
                        "🌱 Next fertilizing reminder: ${formatTimeUntil(nextMs - now)}"
                    binding.progressFertilizing.setProgressCompat(0, false)
                    binding.progressFertilizing.setIndicatorColor(
                        ContextCompat.getColor(requireContext(), R.color.green_500)
                    )
                } else {
                    binding.tvFertilizingSchedule.text =
                        "🌱 Fertilize every ${plant.fertilizingIntervalDays} days"
                    val fertilizeProgress =
                        careProgress(plant.lastFertilized, plant.fertilizingIntervalDays, now)
                    binding.progressFertilizing.setProgressCompat(
                        fertilizeProgress.coerceAtMost(100), true
                    )
                    binding.progressFertilizing.setIndicatorColor(progressColor(fertilizeProgress))
                }
                binding.progressFertilizing.isVisible = true
            } else {
                binding.progressFertilizing.isVisible = false
            }
            binding.tvFertilizingSchedule.isVisible = fertActive
            binding.chipLogFertilizing.isVisible = fertActive
            binding.tvLastFertilized.text = if (plant.lastFertilized == 0L) "Never fertilized"
                else "Last fertilized: ${formatDaysAgo(now - plant.lastFertilized)}"
        }
    }

    private fun bindPlantInfo(plant: Plant) {
        binding.tvInfoCommonName.text = "🌿 Common Name: ${plant.name.ifBlank { "Unknown" }}"
        binding.tvInfoScientificName.text = "🔬 Scientific Name: ${plant.species.ifBlank { "Unknown" }}"
        binding.tvInfoLight.text = "☀️ Light: ${plant.lightRequirement}"
        binding.tvInfoGoal.text = "📏 Goal: ${plant.sizeGoal}"
        binding.tvInfoAdded.isVisible = PrivacySettings.showDatesInPlants(requireContext())
        binding.tvInfoAdded.text = "📅 Added: ${formatDate(plant.dateAdded)}"
        binding.tvInfoNotes.text = if (plant.notes.isBlank()) "📝 No notes added"
            else "📝 ${plant.notes}"
    }

    // ── Reminder section ─────────────────────────────────────────────────────

    private fun prefillReminderSection(plant: Plant) {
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

        wateringDays = plant.wateringIntervalDays.coerceAtLeast(1)
        fertilizingDays = plant.fertilizingIntervalDays.coerceAtLeast(1)
        binding.tvWateringDays.text = "$wateringDays days"
        binding.tvFertilizingDays.text = "$fertilizingDays days"

        binding.switchWatering.isChecked = plant.wateringIntervalDays > 0
        binding.switchFertilizing.isChecked = plant.fertilizingIntervalDays > 0

        restoreDayChips(plant.waterReminderDays, isWater = true)
        restoreDayChips(plant.fertilizeReminderDays, isWater = false)

        when (plant.reminderMode) {
            "CYCLE" -> {
                binding.layoutCareOptions.isVisible = true
                applyCycleSubViews()
            }
            "TIME_BASED" -> {
                binding.layoutCareOptions.isVisible = true
                applyScheduledSubViews()
            }
            else -> binding.layoutCareOptions.isVisible = false
        }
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
        days.forEach { day ->
            chipMap[day]?.let { id ->
                binding.root.findViewById<com.google.android.material.chip.Chip>(id)?.isChecked = true
            }
        }
    }

    private fun saveReminderSettings() {
        val mode = getReminderMode()
        val waterInterval = if (mode != "NONE" && binding.switchWatering.isChecked) wateringDays else 0
        val fertInterval = if (mode != "NONE" && binding.switchFertilizing.isChecked) fertilizingDays else 0
        val waterDays = getCheckedDays(binding.chipGroupWaterDays)
        val fertDays = getCheckedDays(binding.chipGroupFertDays)

        viewModel.updateReminderSettings(
            reminderMode = mode,
            wateringIntervalDays = waterInterval,
            fertilizingIntervalDays = fertInterval,
            waterReminderTimeHour = waterTimeHour,
            waterReminderTimeMinute = waterTimeMinute,
            waterReminderDays = waterDays,
            fertilizeReminderTimeHour = fertTimeHour,
            fertilizeReminderTimeMinute = fertTimeMinute,
            fertilizeReminderDays = fertDays
        )

        viewModel.reminderSectionExpanded.value = false
        Snackbar.make(binding.root, "Reminder settings saved", Snackbar.LENGTH_SHORT).show()
    }

    private fun getReminderMode(): String = when (binding.toggleReminderMode.checkedButtonId) {
        R.id.btnReminderCycle -> "CYCLE"
        R.id.btnReminderScheduled -> "TIME_BASED"
        else -> "NONE"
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

    private fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun requestExactAlarmIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val am = requireContext().getSystemService(AlarmManager::class.java)
        if (!am.canScheduleExactAlarms()) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Allow Exact Alarms")
                .setMessage("To deliver scheduled reminders at the exact time you choose, FloraVault needs permission to schedule exact alarms.")
                .setPositiveButton("Open Settings") { _, _ ->
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.fromParts("package", requireContext().packageName, null)
                    })
                }
                .setNegativeButton("Not Now", null)
                .show()
        }
    }

    // ── Photo picking ─────────────────────────────────────────────────────────

    private fun onPhotoPicked(uri: Uri) {
        lifecycleScope.launch {
            val permanentPath = if (uri.scheme == "content") {
                val cached = resolveUriToFilePath(uri)
                if (cached != null) copyCacheImageToPermanent(cached) ?: cached else null
            } else {
                val path = uri.path ?: return@launch
                if (path.contains("/cache/")) copyCacheImageToPermanent(path) ?: path else path
            } ?: return@launch
            viewModel.updatePlantPhoto(permanentPath)
        }
    }

    private fun openPhotoEditor() {
        val currentUri = viewModel.plant.value?.photoUri?.takeIf { it.isNotBlank() } ?: run {
            Snackbar.make(binding.root, "No photo to edit", Snackbar.LENGTH_SHORT).show()
            return
        }
        val sourcePath = if (currentUri.startsWith("content://"))
            resolveUriToFilePath(Uri.parse(currentUri))
        else
            currentUri
        if (sourcePath.isNullOrBlank()) return
        findNavController().navigate(R.id.action_profile_to_photo_editor, Bundle().apply {
            putString(PhotoEditorFragment.ARG_IMAGE_PATH, sourcePath)
        })
    }

    private fun checkCameraPermissionAndLaunch() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED) launchCamera()
        else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun launchCamera() {
        val photoFile = createImageFile() ?: return
        cameraImageUri = FileProvider.getUriForFile(
            requireContext(), "${requireContext().packageName}.provider", photoFile
        )
        cameraLauncher.launch(cameraImageUri)
    }

    private fun createImageFile(): File? = try {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        File.createTempFile(
            "PLANT_${ts}_", ".jpg",
            requireContext().getExternalFilesDir(Environment.DIRECTORY_PICTURES)
        )
    } catch (_: IOException) { null }

    private fun resolveUriToFilePath(uri: Uri): String? {
        if (uri.scheme != "content") return uri.path
        return try {
            val tmp = File(requireContext().cacheDir, "profile_src_${System.currentTimeMillis()}.jpg")
            requireContext().contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            tmp.absolutePath
        } catch (_: Exception) { null }
    }

    private fun copyCacheImageToPermanent(cachePath: String): String? {
        return try {
            val src = File(cachePath)
            if (!src.exists()) return null
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val dst = File(
                requireContext().getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                "PLANT_EDITED_${ts}.jpg"
            )
            src.copyTo(dst, overwrite = true)
            dst.absolutePath
        } catch (_: Exception) { null }
    }

    // ── Dialogs ──────────────────────────────────────────────────────────────

    private fun showLogActivityDialog() {
        val options = arrayOf("Watered", "Fertilized", "Repotted", "Pruned", "Moved location", "Other")
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Log Activity")
            .setItems(options) { _, which ->
                viewModel.logActivity(options[which])
                Snackbar.make(binding.root, "${options[which]} logged", Snackbar.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showDeleteDialog() {
        val name = viewModel.plant.value?.displayName() ?: "this plant"
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Delete $name?")
            .setMessage("This will permanently remove $name from your garden.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ -> viewModel.deletePlant() }
            .show()
    }

    // ── Utilities ────────────────────────────────────────────────────────────

    private fun careProgress(lastTimestamp: Long, intervalDays: Int, now: Long): Int {
        if (lastTimestamp == 0L) return 100
        val daysSince = TimeUnit.MILLISECONDS.toDays(now - lastTimestamp).toInt()
        return (daysSince * 100) / intervalDays.coerceAtLeast(1)
    }

    private fun progressColor(progress: Int): Int {
        val colorRes = when {
            progress >= 100 -> R.color.red_500
            progress >= 70 -> R.color.orange_500
            else -> R.color.green_500
        }
        return ContextCompat.getColor(requireContext(), colorRes)
    }

    private fun formatDaysAgo(millis: Long): String {
        val days = TimeUnit.MILLISECONDS.toDays(millis)
        return when (days) {
            0L -> "today"
            1L -> "yesterday"
            else -> "$days days ago"
        }
    }

    private fun formatTimeUntil(millis: Long): String {
        val hours = TimeUnit.MILLISECONDS.toHours(millis)
        if (hours < 1) return "less than an hour"
        if (hours < 24) return "in $hours hour${if (hours == 1L) "" else "s"}"
        val days = TimeUnit.MILLISECONDS.toDays(millis)
        return "in $days day${if (days == 1L) "" else "s"}"
    }

    private fun formatDate(millis: Long): String =
        SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(millis))

    private fun formatTime(hour: Int, minute: Int): String {
        val amPm = if (hour < 12) "AM" else "PM"
        val h = if (hour == 0) 12 else if (hour > 12) hour - 12 else hour
        return "%d:%02d %s".format(h, minute, amPm)
    }

    private fun bindLastHealthCheck(entry: LogEntry?) {
        if (entry == null) {
            binding.tvNoHealthHistory.isVisible = true
            binding.layoutLastHealthCheck.isVisible = false
            binding.btnViewHealthHistory.isVisible = false
            return
        }
        binding.tvNoHealthHistory.isVisible = false
        binding.layoutLastHealthCheck.isVisible = true
        binding.btnViewHealthHistory.isVisible = true

        val status = entry.action.removePrefix("Health Check: ")
        binding.tvLastHealthDate.text = "Last checked: ${formatDate(entry.timestamp)}"
        binding.tvLastHealthSummary.text = when (status) {
            "Healthy" -> "No issues detected"
            "Unknown" -> "Analysis result unclear"
            else -> "Status: $status"
        }
        val (bgColor, label) = when (status) {
            "Healthy" -> Pair(R.color.green_500, "✅ Healthy")
            "Fair" -> Pair(R.color.orange_500, "⚠️ Fair")
            "Poor" -> Pair(R.color.red_500, "🔴 Poor")
            "Critical" -> Pair(R.color.red_500, "🚨 Critical")
            else -> Pair(R.color.green_700, status)
        }
        binding.chipLastHealthStatus.text = label
        binding.chipLastHealthStatus.chipBackgroundColor =
            ContextCompat.getColorStateList(requireContext(), bgColor)
        binding.chipLastHealthStatus.setTextColor(
            ContextCompat.getColor(requireContext(), android.R.color.white)
        )
    }

    private fun showHealthHistoryDialog() {
        val healthLogs = viewModel.logs.value
            ?.filter { it.action.startsWith("Health Check:") }
            ?: return
        if (healthLogs.isEmpty()) return
        val items = healthLogs.map { entry ->
            val status = entry.action.removePrefix("Health Check: ")
            "${formatDate(entry.timestamp)} — $status"
        }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Health Check History")
            .setItems(items) { dialog, which ->
                dialog.dismiss()
                val entry = healthLogs[which]
                if (entry.notes.isNotBlank()) {
                    findNavController().navigate(
                        R.id.action_profile_to_health_result,
                        Bundle().apply {
                            putString(HealthCheckResultFragment.ARG_RESULT_JSON, entry.notes)
                            putBoolean(HealthCheckResultFragment.ARG_FROM_HISTORY, true)
                        }
                    )
                } else {
                    Snackbar.make(binding.root, "Details not available for this entry", Snackbar.LENGTH_SHORT).show()
                }
            }
            .setPositiveButton("Close", null)
            .show()
    }

    override fun onPause() {
        super.onPause()
        fullScreenPhotoDialog?.dismiss()
        fullScreenPhotoDialog = null
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
