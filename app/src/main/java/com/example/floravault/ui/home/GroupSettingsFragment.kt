package com.example.floravault.ui.home

import android.app.AlarmManager
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.example.floravault.R
import com.example.floravault.data.local.Plant
import com.example.floravault.databinding.FragmentGroupSettingsBinding
import com.example.floravault.databinding.ItemGroupPlantBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch

class GroupSettingsFragment : Fragment() {

    private var _binding: FragmentGroupSettingsBinding? = null
    private val binding get() = _binding!!
    private val viewModel: GroupSettingsViewModel by viewModels()

    private val plantAdapter = PlantListAdapter()

    private var groupId: Long = -1L

    // Time-based schedule state
    private var waterHour = 9
    private var waterMinute = 0

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentGroupSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        groupId = arguments?.getLong("groupId", -1L) ?: -1L
        if (groupId <= 0L) { findNavController().navigateUp(); return }

        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.recyclerPlants.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerPlants.adapter = plantAdapter

        viewModel.load(groupId)
        observeViewModel()
        setupClickListeners()
    }

    // ── Observers ─────────────────────────────────────────────────────────────

    private fun observeViewModel() {
        viewModel.isLoading.observe(viewLifecycleOwner) { loading ->
            binding.progressBar.isVisible = loading
        }

        viewModel.group.observe(viewLifecycleOwner) { group ->
            group ?: return@observe
            binding.tvGroupName.text = group.name
            applyColorCircle(group.colorHex)

            // Notifications switch (suppress listener temporarily)
            binding.switchNotificationsEnabled.setOnCheckedChangeListener(null)
            binding.switchNotificationsEnabled.isChecked = group.notificationsEnabled
            binding.switchNotificationsEnabled.setOnCheckedChangeListener { _, checked ->
                viewModel.toggleNotifications(checked)
            }
            updateNotifHelperText(group.notificationsEnabled)
            updateReminderConfigAlpha(group.notificationsEnabled)

            // Mode toggle
            val checkedId = when (group.reminderMode) {
                "CYCLE" -> R.id.btnModeCycle
                "TIME_BASED" -> R.id.btnModeScheduled
                else -> R.id.btnModeNone
            }
            binding.toggleReminderMode.check(checkedId)
            applyModeVisibility(group.reminderMode)

            // Cycle stepper
            binding.tvCycleDays.text = "${group.groupWateringIntervalDays} days"

            // Time-based state
            waterHour = group.groupWaterReminderTimeHour
            waterMinute = group.groupWaterReminderTimeMinute
            updateWaterTimeButton()
            applyDayChips(group.groupWaterReminderDays)
        }

        viewModel.plants.observe(viewLifecycleOwner) { plants ->
            val count = plants.size
            binding.tvPlantCountSubtitle.text = "$count plant${if (count == 1) "" else "s"} in this group"
            binding.tvEmptyPlants.isVisible = plants.isEmpty()
            binding.recyclerPlants.isVisible = plants.isNotEmpty()
            plantAdapter.submitList(plants)
        }

        viewModel.nextReminderText.observe(viewLifecycleOwner) { text ->
            binding.tvNextReminder.isVisible = text.isNotEmpty()
            binding.tvNextReminder.text = text
        }

        viewModel.event.observe(viewLifecycleOwner) { event ->
            event ?: return@observe
            when (event) {
                is GroupSettingsEvent.Deleted -> {
                    Snackbar.make(requireActivity().findViewById(android.R.id.content),
                        "Group deleted", Snackbar.LENGTH_SHORT).show()
                    findNavController().navigateUp()
                }
                is GroupSettingsEvent.Error ->
                    Snackbar.make(binding.root, event.message, Snackbar.LENGTH_LONG).show()
            }
            viewModel.clearEvent()
        }
    }

    // ── Click listeners ───────────────────────────────────────────────────────

    private fun setupClickListeners() {
        binding.colorCircleContainer.setOnClickListener { showColorPickerDialog() }
        binding.rowGroupName.setOnClickListener { showRenameDialog() }

        binding.toggleReminderMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val mode = when (checkedId) {
                R.id.btnModeCycle -> "CYCLE"
                R.id.btnModeScheduled -> "TIME_BASED"
                else -> "NONE"
            }
            if (mode == "TIME_BASED") requestExactAlarmIfNeeded()
            applyModeVisibility(mode)
            viewModel.updateReminderMode(mode)
        }

        binding.btnCycleDecrement.setOnClickListener {
            val current = viewModel.group.value?.groupWateringIntervalDays ?: 7
            if (current > 1) {
                val newVal = current - 1
                binding.tvCycleDays.text = "$newVal days"
                viewModel.updateCycleInterval(newVal)
            }
        }

        binding.btnCycleIncrement.setOnClickListener {
            val current = viewModel.group.value?.groupWateringIntervalDays ?: 7
            val newVal = current + 1
            binding.tvCycleDays.text = "$newVal days"
            viewModel.updateCycleInterval(newVal)
        }

        binding.btnWaterTime.setOnClickListener {
            TimePickerDialog(requireContext(), { _, hour, minute ->
                waterHour = hour
                waterMinute = minute
                updateWaterTimeButton()
                saveTimeBasedSchedule()
            }, waterHour, waterMinute, false).show()
        }

        // Day chips update schedule on change
        listOf(
            binding.chipMon, binding.chipTue, binding.chipWed, binding.chipThu,
            binding.chipFri, binding.chipSat, binding.chipSun
        ).forEachIndexed { _, chip ->
            chip.setOnCheckedChangeListener { _, _ -> saveTimeBasedSchedule() }
        }

        binding.btnAddPlants.setOnClickListener { showAddPlantsDialog() }

        binding.btnDeleteGroup.setOnClickListener { showDeleteGroupDialog() }
    }

    // ── UI helpers ────────────────────────────────────────────────────────────

    private fun applyColorCircle(colorHex: String) {
        val dp = resources.displayMetrics.density
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            try { setColor(Color.parseColor(colorHex)) }
            catch (_: Exception) { setColor(ContextCompat.getColor(requireContext(), R.color.green_500)) }
            setStroke((2 * dp).toInt(), 0x33000000)
        }.also { binding.viewGroupColor.background = it }
    }

    private fun applyModeVisibility(mode: String) {
        binding.layoutCycleSettings.isVisible = mode == "CYCLE"
        binding.layoutScheduledSettings.isVisible = mode == "TIME_BASED"
    }

    private fun updateNotifHelperText(enabled: Boolean) {
        binding.tvNotifHelperText.text = if (enabled)
            "Plants in this group will not send individual reminders — you'll get one combined notification"
        else
            "Each plant in this group will send its own individual reminder"
    }

    private fun updateReminderConfigAlpha(enabled: Boolean) {
        binding.layoutReminderConfig.alpha = if (enabled) 1f else 0.4f
        binding.layoutReminderConfig.isEnabled = enabled
        setChildrenEnabled(binding.layoutReminderConfig, enabled)
    }

    private fun setChildrenEnabled(view: View, enabled: Boolean) {
        view.isEnabled = enabled
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) setChildrenEnabled(view.getChildAt(i), enabled)
        }
    }

    private fun applyDayChips(daysStr: String) {
        val days = daysStr.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        val chips = listOf(
            binding.chipMon to 1, binding.chipTue to 2, binding.chipWed to 3,
            binding.chipThu to 4, binding.chipFri to 5, binding.chipSat to 6,
            binding.chipSun to 7
        )
        chips.forEach { (chip, day) ->
            chip.setOnCheckedChangeListener(null)
            chip.isChecked = day in days
        }
        chips.forEach { (chip, _) ->
            chip.setOnCheckedChangeListener { _, _ -> saveTimeBasedSchedule() }
        }
    }

    private fun updateWaterTimeButton() {
        val amPm = if (waterHour < 12) "AM" else "PM"
        val h = if (waterHour % 12 == 0) 12 else waterHour % 12
        binding.btnWaterTime.text = "💧 %d:%02d %s".format(h, waterMinute, amPm)
    }

    private fun saveTimeBasedSchedule() {
        val chips = listOf(
            binding.chipMon to 1, binding.chipTue to 2, binding.chipWed to 3,
            binding.chipThu to 4, binding.chipFri to 5, binding.chipSat to 6,
            binding.chipSun to 7
        )
        val days = chips.filter { (chip, _) -> chip.isChecked }.map { (_, day) -> day.toString() }
        viewModel.updateTimeBasedSchedule(waterHour, waterMinute, days.joinToString(","))
    }

    // ── Dialogs ───────────────────────────────────────────────────────────────

    private fun showRenameDialog() {
        val group = viewModel.group.value ?: return
        val dp = resources.displayMetrics.density
        val container = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((24 * dp).toInt(), (8 * dp).toInt(), (24 * dp).toInt(), 0)
        }
        val tilName = TextInputLayout(requireContext(), null,
            com.google.android.material.R.attr.textInputOutlinedStyle).apply {
            hint = "Group name"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val etName = TextInputEditText(tilName.context).apply { setText(group.name) }
        tilName.addView(etName)
        container.addView(tilName)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Rename Group")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val name = etName.text?.toString()?.trim().orEmpty()
                if (name.isNotEmpty()) viewModel.updateGroupName(name)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showColorPickerDialog() {
        val dp = resources.displayMetrics.density
        val colorSize = (40 * dp).toInt()
        val colorMargin = (8 * dp).toInt()
        val symbolSize = (36 * dp).toInt()
        val symbolMargin = (10 * dp).toInt()
        val padding = (16 * dp).toInt()
        var selectedHex = viewModel.group.value?.colorHex ?: "#4CAF50"
        var selectedSymbol = viewModel.group.value?.symbol ?: "CIRCLE"

        val container = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
        }

        // ── Color label + row ─────────────────────────────────────────────────
        container.addView(TextView(requireContext()).apply {
            text = "Color"
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
        })

        val colorRow = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        fun buildOval(hex: String, selected: Boolean) = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            try { setColor(Color.parseColor(hex)) }
            catch (_: Exception) { setColor(ContextCompat.getColor(requireContext(), R.color.green_500)) }
            setStroke(
                if (selected) (2.5f * dp).toInt() else (1f * dp).toInt(),
                if (selected) 0xFF000000.toInt() else 0x44000000
            )
        }

        val colorCircles = mutableListOf<View>()
        val colors = CreateGroupDialogFragment.GROUP_COLORS
        // Declared early so refreshSymbols() can be defined before the color click listeners
        val symbolViews = mutableListOf<ImageView>()

        fun applySymbolTint(iv: ImageView, isSelected: Boolean) {
            iv.alpha = if (isSelected) 1f else 0.3f
            val color = if (isSelected) {
                try { Color.parseColor(selectedHex) }
                catch (_: Exception) { ContextCompat.getColor(requireContext(), R.color.green_500) }
            } else {
                ContextCompat.getColor(requireContext(), android.R.color.darker_gray)
            }
            iv.setColorFilter(color, PorterDuff.Mode.SRC_IN)
        }

        fun refreshSymbols() = CreateGroupDialogFragment.GROUP_SYMBOLS.forEachIndexed { i, (key, _) ->
            applySymbolTint(symbolViews[i], key == selectedSymbol)
        }

        fun refreshColors() = colors.forEachIndexed { i, hex ->
            colorCircles[i].background = buildOval(hex, hex == selectedHex)
        }

        colors.forEach { hex ->
            val circle = View(requireContext()).apply {
                layoutParams = ViewGroup.MarginLayoutParams(colorSize, colorSize).apply {
                    setMargins(colorMargin, colorMargin, colorMargin, colorMargin)
                }
                background = buildOval(hex, hex == selectedHex)
                setOnClickListener { selectedHex = hex; refreshColors(); refreshSymbols() }
            }
            colorCircles.add(circle)
            colorRow.addView(circle)
        }
        container.addView(colorRow)

        // ── Symbol label + row ────────────────────────────────────────────────
        container.addView(TextView(requireContext()).apply {
            text = "Symbol"
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (16 * dp).toInt() }
            layoutParams = lp
        })

        val symbolRow = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        CreateGroupDialogFragment.GROUP_SYMBOLS.forEach { (key, drawableRes) ->
            val iv = ImageView(requireContext()).apply {
                layoutParams = ViewGroup.MarginLayoutParams(symbolSize, symbolSize).apply {
                    setMargins(symbolMargin, symbolMargin, symbolMargin, symbolMargin)
                }
                setImageResource(drawableRes)
                applySymbolTint(this, key == selectedSymbol)
                setOnClickListener { selectedSymbol = key; refreshSymbols() }
            }
            symbolViews.add(iv)
            symbolRow.addView(iv)
        }
        container.addView(symbolRow)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Appearance")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                viewModel.updateGroupColor(selectedHex)
                viewModel.updateGroupSymbol(selectedSymbol)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAddPlantsDialog() {
        val allPlants = viewModel.allUserPlants.value ?: emptyList()
        val currentIds = viewModel.plants.value?.map { it.id }?.toSet() ?: emptySet()
        val currentGroupId = viewModel.group.value?.id
        val available = allPlants.filter { it.id !in currentIds }

        if (available.isEmpty()) {
            Snackbar.make(binding.root, "All your plants are already in this group", Snackbar.LENGTH_SHORT).show()
            return
        }

        val names = available.map { plant ->
            if (plant.groupId != null && plant.groupId != currentGroupId)
                "${plant.name} (will be moved from another group)"
            else plant.name
        }.toTypedArray()

        val checked = BooleanArray(available.size) { false }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Add Plants to Group")
            .setMultiChoiceItems(names, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("Add Selected") { _, _ ->
                val selected = available.filterIndexed { i, _ -> checked[i] }.map { it.id.toLong() }
                if (selected.isNotEmpty()) viewModel.addPlantsToGroup(selected)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showDeleteGroupDialog() {
        val name = viewModel.group.value?.name ?: "this group"
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Delete \"$name\"?")
            .setMessage(
                "Plants in this group will keep their data but will need new reminder " +
                "settings configured individually. This cannot be undone."
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ -> viewModel.deleteGroup() }
            .show()
    }

    private fun showRemovePlantDialog(plant: Plant) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Remove ${plant.name} from this group?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Remove") { _, _ -> viewModel.removePlantFromGroup(plant.id.toLong()) }
            .show()
    }

    // ── Plant list adapter ────────────────────────────────────────────────────

    private inner class PlantListAdapter : RecyclerView.Adapter<PlantListAdapter.VH>() {
        private var plants: List<Plant> = emptyList()

        fun submitList(list: List<Plant>) { plants = list; notifyDataSetChanged() }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = VH(
            ItemGroupPlantBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )

        override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(plants[position])
        override fun getItemCount() = plants.size

        inner class VH(private val b: ItemGroupPlantBinding) : RecyclerView.ViewHolder(b.root) {
            fun bind(plant: Plant) {
                b.tvPlantName.text = plant.name
                b.tvPlantSpecies.text = plant.species.ifEmpty { "Unknown species" }
                if (plant.photoUri.isNotEmpty()) {
                    Glide.with(b.ivPlantThumb).load(plant.photoUri)
                        .circleCrop().placeholder(R.drawable.ic_leaf_placeholder)
                        .into(b.ivPlantThumb)
                } else {
                    b.ivPlantThumb.setImageResource(R.drawable.ic_leaf_placeholder)
                }
                b.btnRemovePlant.setOnClickListener { showRemovePlantDialog(plant) }
            }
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
                .setMessage("To deliver group reminders at the exact time you choose, FloraVault needs permission to schedule exact alarms. Tap 'Open Settings' and enable 'Alarms & Reminders'.")
                .setPositiveButton("Open Settings") { _, _ ->
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.fromParts("package", requireContext().packageName, null)
                    })
                }
                .setNegativeButton("Not Now", null)
                .show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
