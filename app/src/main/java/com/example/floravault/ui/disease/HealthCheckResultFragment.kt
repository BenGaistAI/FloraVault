package com.example.floravault.ui.disease

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.example.floravault.R
import com.example.floravault.data.local.HealthCheckResult
import com.example.floravault.data.local.HealthIssue
import com.example.floravault.data.local.displayName
import com.example.floravault.data.local.displaySubtitle
import com.example.floravault.databinding.FragmentHealthCheckResultBinding
import com.example.floravault.ui.home.HomeViewModel
import com.google.android.material.chip.Chip
import com.google.android.material.snackbar.Snackbar
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HealthCheckResultFragment : Fragment() {

    private var _binding: FragmentHealthCheckResultBinding? = null
    private val binding get() = _binding!!

    private val homeViewModel: HomeViewModel by activityViewModels()
    private var result: HealthCheckResult? = null
    private var logSaved = false

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHealthCheckResultBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val json = arguments?.getString(ARG_RESULT_JSON) ?: run {
            findNavController().navigateUp()
            return
        }
        val r = try {
            Gson().fromJson(json, HealthCheckResult::class.java)
        } catch (_: Exception) {
            findNavController().navigateUp()
            return
        }
        result = r

        binding.btnBack.setOnClickListener { findNavController().navigateUp() }

        bindPhoto(r)
        bindAssessment(r)
        bindIssues(r)
        bindPrevention(r)
        bindButtons(r)

        // Resolve plant name from HomeViewModel for title
        homeViewModel.allPlants.observe(viewLifecycleOwner) { plants ->
            val plant = plants.firstOrNull { it.id == r.plantId }
            if (plant != null) {
                binding.tvPlantTitle.isVisible = true
                binding.tvPlantTitle.text = plant.displayName()
                if (plant.displaySubtitle().isNotBlank()) {
                    binding.tvDetectedSpecies.isVisible = true
                    binding.tvDetectedSpecies.text = plant.displaySubtitle()
                }
            } else if (!r.detectedSpecies.isNullOrBlank()) {
                binding.tvDetectedSpecies.isVisible = true
                binding.tvDetectedSpecies.text = "Identified as: ${r.detectedSpecies}"
            }
        }
    }

    private fun bindPhoto(r: HealthCheckResult) {
        if (r.photoUri.isNotBlank()) {
            Glide.with(this)
                .load(File(r.photoUri))
                .centerCrop()
                .placeholder(R.drawable.ic_leaf_placeholder)
                .into(binding.ivHealthPhoto)
        }

        val (bgColor, label) = healthStatusStyle(r.overallHealth)
        binding.chipHealthStatus.text = label
        binding.chipHealthStatus.chipBackgroundColor =
            ContextCompat.getColorStateList(requireContext(), bgColor)
        binding.chipHealthStatus.setTextColor(
            ContextCompat.getColor(requireContext(), android.R.color.white)
        )
        if (r.overallHealth == "Critical") startPulse(binding.chipHealthStatus)

        binding.tvHealthScore.text = "${r.healthScore}"
        binding.progressHealthScore.max = 100
        binding.progressHealthScore.setProgressCompat(r.healthScore, true)
        val scoreColor = when {
            r.healthScore >= 70 -> R.color.green_500
            r.healthScore >= 40 -> R.color.orange_500
            else -> R.color.red_500
        }
        binding.progressHealthScore.setIndicatorColor(
            ContextCompat.getColor(requireContext(), scoreColor)
        )
    }

    private fun bindAssessment(r: HealthCheckResult) {
        binding.tvGeneralObservations.text =
            r.generalObservations.ifBlank { "No observations available." }

        val (confColor, confLabel) = when (r.confidence) {
            "High" -> Pair(R.color.green_500, "High Confidence ✓")
            "Medium" -> Pair(R.color.orange_500, "Medium Confidence")
            else -> Pair(R.color.red_500, "Low Confidence ⚠️")
        }
        binding.chipConfidence.text = confLabel
        binding.chipConfidence.chipBackgroundColor =
            ContextCompat.getColorStateList(requireContext(), confColor)
        binding.chipConfidence.setTextColor(
            ContextCompat.getColor(requireContext(), android.R.color.white)
        )
        if (!r.confidenceReason.isNullOrBlank() && r.confidence != "High") {
            binding.tvConfidenceReason.isVisible = true
            binding.tvConfidenceReason.text = r.confidenceReason
        }
    }

    private fun bindIssues(r: HealthCheckResult) {
        if (r.issuesDetected.isEmpty()) {
            binding.tvIssuesTitle.text = "No Issues Found"
            binding.cardNoIssues.isVisible = true
            binding.containerIssues.isVisible = false
        } else {
            binding.tvIssuesTitle.text = "Issues Found (${r.issuesDetected.size})"
            binding.cardNoIssues.isVisible = false
            binding.containerIssues.isVisible = true
            r.issuesDetected.forEach { issue -> addIssueCard(issue) }
        }
    }

    private fun addIssueCard(issue: HealthIssue) {
        val card = layoutInflater.inflate(R.layout.item_health_issue, binding.containerIssues, false)
        card.findViewById<TextView>(R.id.tvIssueName).text = issue.name
        card.findViewById<TextView>(R.id.tvDiagnosis).text = issue.diagnosis
        card.findViewById<TextView>(R.id.tvTreatment).text = issue.treatment
        val chip = card.findViewById<Chip>(R.id.chipSeverity)
        chip.text = issue.severity
        val bg = when (issue.severity) {
            "Severe" -> R.color.red_500
            "Moderate" -> R.color.orange_500
            else -> R.color.amber_700
        }
        chip.chipBackgroundColor = ContextCompat.getColorStateList(requireContext(), bg)
        chip.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.white))
        binding.containerIssues.addView(card)
    }

    private fun bindPrevention(r: HealthCheckResult) {
        if (r.prevention.isEmpty()) {
            binding.cardPrevention.isVisible = false
            return
        }
        r.prevention.forEach { tip ->
            val tv = TextView(requireContext()).apply {
                text = "• $tip"
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                setTextColor(ContextCompat.getColor(requireContext(), R.color.green_900))
                setPadding(0, 4, 0, 4)
                setLineSpacing(0f, 1.3f)
            }
            binding.containerPrevention.addView(tv)
        }
    }

    private fun bindButtons(r: HealthCheckResult) {
        val fromHistory = arguments?.getBoolean(ARG_FROM_HISTORY, false) ?: false

        if (fromHistory) {
            binding.btnSaveToLog.isVisible = false
            binding.btnCheckAgain.isVisible = false
        } else {
            if (r.plantId != null && r.plantId != -1) {
                binding.btnSaveToLog.isVisible = true
                binding.btnSaveToLog.setOnClickListener { saveToLog(r) }
            }

            binding.btnCheckAgain.isVisible = true
            binding.btnCheckAgain.setOnClickListener {
                val popped = findNavController().popBackStack(R.id.diseaseDetectorFragment, false)
                if (!popped) findNavController().navigateUp()
            }
        }

        binding.btnShare.setOnClickListener { shareResults(r) }
    }

    private fun saveToLog(r: HealthCheckResult) {
        if (logSaved) return
        logSaved = true
        val notes = Gson().toJson(r)
        viewLifecycleOwner.lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                homeViewModel.repository.logActivity(
                    plantId = r.plantId!!,
                    action = "Health Check: ${r.overallHealth}",
                    notes = notes
                )
                homeViewModel.repository.updateHealthStatus(
                    plantId = r.plantId!!,
                    isHealthy = r.overallHealth == "Healthy"
                )
            }
        }
        val plant = homeViewModel.allPlants.value?.firstOrNull { it.id == r.plantId }
        val name = plant?.displayName() ?: "your plant"
        Snackbar.make(binding.root, "Saved to $name's log ✅", Snackbar.LENGTH_SHORT).show()
        binding.btnSaveToLog.isEnabled = false
        binding.btnSaveToLog.text = "Saved ✓"
    }

    private fun shareResults(r: HealthCheckResult) {
        val sb = StringBuilder()
        sb.appendLine("🌿 FloraVault Health Check Report")
        sb.appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        sb.appendLine()
        sb.appendLine("Date: ${SimpleDateFormat("MMM d, yyyy 'at' h:mm a", Locale.US).format(Date(r.timestamp))}")
        sb.appendLine("Overall Health: ${r.overallHealth} (${r.healthScore}/100)")
        sb.appendLine()
        if (r.generalObservations.isNotBlank()) {
            sb.appendLine("Observations:")
            sb.appendLine(r.generalObservations)
            sb.appendLine()
        }
        if (r.issuesDetected.isNotEmpty()) {
            sb.appendLine("Issues Found (${r.issuesDetected.size}):")
            r.issuesDetected.forEach { issue ->
                sb.appendLine("  • ${issue.name} [${issue.severity}]")
                sb.appendLine("    Treatment: ${issue.treatment}")
            }
            sb.appendLine()
        }
        if (r.prevention.isNotEmpty()) {
            sb.appendLine("Prevention Tips:")
            r.prevention.forEach { sb.appendLine("  • $it") }
        }
        sb.appendLine()
        sb.appendLine("Analyzed by FloraVault AI")
        startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, sb.toString())
                putExtra(Intent.EXTRA_SUBJECT, "Plant Health Check Report")
            }, "Share Health Report"
        ))
    }

    private fun startPulse(view: View) {
        val anim = android.animation.ValueAnimator.ofFloat(1f, 0.5f, 1f).apply {
            duration = 800
            repeatCount = android.animation.ValueAnimator.INFINITE
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { view.alpha = it.animatedValue as Float }
        }
        anim.start()
        view.tag = anim
    }

    private fun healthStatusStyle(status: String): Pair<Int, String> = when (status) {
        "Healthy" -> Pair(R.color.green_500, "✅ Healthy")
        "Fair" -> Pair(R.color.orange_500, "⚠️ Fair")
        "Poor" -> Pair(R.color.red_500, "🔴 Poor")
        "Critical" -> Pair(R.color.red_500, "🚨 Critical")
        else -> Pair(R.color.green_700, "🌿 $status")
    }

    override fun onDestroyView() {
        (binding.chipHealthStatus.tag as? android.animation.ValueAnimator)?.cancel()
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val ARG_RESULT_JSON = "result_json"
        const val ARG_FROM_HISTORY = "fromHistory"
    }
}
