package com.example.floravault.ui.plant

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.example.floravault.R
import com.example.floravault.data.local.LogEntry
import com.example.floravault.data.local.Plant
import com.example.floravault.data.local.displayName
import com.example.floravault.data.local.displaySubtitle
import com.example.floravault.databinding.FragmentPlantProfileBinding
import com.example.floravault.notifications.ReminderScheduler
import com.example.floravault.ui.home.HomeViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import java.io.File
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
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_edit_plant -> { navigateToEdit(); true }
                R.id.action_delete_plant -> { showDeleteDialog(); true }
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
            bindGeminiPlaceholder(plant)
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

        viewModel.geminiState.observe(viewLifecycleOwner) { state ->
            when (state) {
                is PlantProfileViewModel.GeminiState.Idle -> { /* placeholder already set */ }
                is PlantProfileViewModel.GeminiState.Loading -> {
                    binding.progressGemini.isVisible = true
                    binding.btnGetAdvice.isEnabled = false
                    binding.tvGeminiAdvice.text = "Getting advice…"
                }
                is PlantProfileViewModel.GeminiState.Success -> {
                    binding.progressGemini.isVisible = false
                    binding.btnGetAdvice.isEnabled = true
                    binding.tvGeminiAdvice.text = state.advice
                }
                is PlantProfileViewModel.GeminiState.Error -> {
                    binding.progressGemini.isVisible = false
                    binding.btnGetAdvice.isEnabled = true
                    Snackbar.make(binding.root, state.message, Snackbar.LENGTH_LONG).show()
                }
            }
        }

        viewModel.navigateBack.observe(viewLifecycleOwner) { should ->
            if (should) {
                viewModel.onNavigatedBack()
                findNavController().popBackStack()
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

        binding.btnGetAdvice.setOnClickListener { viewModel.getGeminiAdvice() }
        binding.btnEditPlantInfo.setOnClickListener { navigateToEdit() }

        binding.btnViewFullLog.setOnClickListener {
            val bundle = Bundle().apply { putInt("plantId", viewModel.plantId) }
            findNavController().navigate(R.id.action_profile_to_activity_log, bundle)
        }

        binding.btnLogActivity.setOnClickListener { showLogActivityDialog() }

        binding.btnScanForDisease.setOnClickListener {
            val bundle = Bundle().apply { putInt("plantId", viewModel.plantId) }
            findNavController().navigate(R.id.action_profile_to_disease_detector, bundle)
        }

        binding.btnViewHealthHistory.setOnClickListener { showHealthHistoryDialog() }
    }

    // ── Data binding helpers ─────────────────────────────────────────────────

    private fun bindPlantHeader(plant: Plant) {
        binding.toolbar.title = plant.displayName()
        binding.tvPlantName.text = plant.displayName()
        binding.tvSpeciesName.text = plant.displaySubtitle()
        binding.tvSpeciesName.isVisible = plant.displaySubtitle().isNotBlank()

        if (plant.photoUri.isNotBlank()) {
            Glide.with(this)
                .load(
                    if (plant.photoUri.startsWith("content://")) Uri.parse(plant.photoUri)
                    else File(plant.photoUri)
                )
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

        if (plant.reminderMode == "TIME_BASED") {
            val nextMs = ReminderScheduler.nextAlarmMs(
                plant.waterReminderTimeHour, plant.waterReminderTimeMinute, plant.waterReminderDays
            )
            binding.tvWateringSchedule.text = "💧 Next watering reminder: ${formatTimeUntil(nextMs - now)}"
            binding.tvLastWatered.text = if (plant.lastWatered == 0L) "Never watered"
                else "Last watered: ${formatDaysAgo(now - plant.lastWatered)}"
            binding.progressWatering.setProgressCompat(0, false)
            binding.progressWatering.setIndicatorColor(ContextCompat.getColor(requireContext(), R.color.green_500))
        } else {
            binding.tvWateringSchedule.text = "💧 Water every ${plant.wateringIntervalDays} days"
            binding.tvLastWatered.text = if (plant.lastWatered == 0L) "Never watered"
                else "Last watered: ${formatDaysAgo(now - plant.lastWatered)}"
            val waterProgress = careProgress(plant.lastWatered, plant.wateringIntervalDays, now)
            binding.progressWatering.setProgressCompat(waterProgress.coerceAtMost(100), true)
            binding.progressWatering.setIndicatorColor(progressColor(waterProgress))
        }

        val fertEnabled = plant.fertilizingIntervalDays > 0
        binding.layoutFertilizingSection.isVisible = fertEnabled
        if (fertEnabled) {
            if (plant.reminderMode == "TIME_BASED") {
                val nextMs = ReminderScheduler.nextAlarmMs(
                    plant.fertilizeReminderTimeHour, plant.fertilizeReminderTimeMinute, plant.fertilizeReminderDays
                )
                binding.tvFertilizingSchedule.text = "🌱 Next fertilizing reminder: ${formatTimeUntil(nextMs - now)}"
                binding.tvLastFertilized.text = if (plant.lastFertilized == 0L) "Never fertilized"
                    else "Last fertilized: ${formatDaysAgo(now - plant.lastFertilized)}"
                binding.progressFertilizing.setProgressCompat(0, false)
                binding.progressFertilizing.setIndicatorColor(ContextCompat.getColor(requireContext(), R.color.green_500))
            } else {
                binding.tvFertilizingSchedule.text = "🌱 Fertilize every ${plant.fertilizingIntervalDays} days"
                binding.tvLastFertilized.text = if (plant.lastFertilized == 0L) "Never fertilized"
                    else "Last fertilized: ${formatDaysAgo(now - plant.lastFertilized)}"
                val fertilizeProgress = careProgress(plant.lastFertilized, plant.fertilizingIntervalDays, now)
                binding.progressFertilizing.setProgressCompat(fertilizeProgress.coerceAtMost(100), true)
                binding.progressFertilizing.setIndicatorColor(progressColor(fertilizeProgress))
            }
        }
    }

    private fun bindPlantInfo(plant: Plant) {
        binding.tvInfoCommonName.text = "🌿 Common Name: ${plant.name.ifBlank { "Unknown" }}"
        binding.tvInfoScientificName.text = "🔬 Scientific Name: ${plant.species.ifBlank { "Unknown" }}"
        binding.tvInfoLight.text = "☀️ Light: ${plant.lightRequirement}"
        binding.tvInfoGoal.text = "📏 Goal: ${plant.sizeGoal}"
        binding.tvInfoAdded.text = "📅 Added: ${formatDate(plant.dateAdded)}"
        binding.tvInfoNotes.text = if (plant.notes.isBlank()) "📝 No notes added"
            else "📝 ${plant.notes}"
    }

    private fun bindGeminiPlaceholder(plant: Plant) {
        if (viewModel.geminiState.value == PlantProfileViewModel.GeminiState.Idle) {
            binding.tvGeminiAdvice.text =
                if (plant.geminiAdvice.isNotBlank()) plant.geminiAdvice
                else "Tap \"Get AI Advice\" to get personalized care tips for this plant."
        }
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

    private fun navigateToEdit() {
        val bundle = Bundle().apply { putInt("plantId", viewModel.plantId) }
        findNavController().navigate(R.id.action_profile_to_add_plant, bundle)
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
        com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle("Health Check History")
            .setItems(items, null)
            .setPositiveButton("Close", null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
