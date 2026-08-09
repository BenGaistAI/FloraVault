package com.example.floravault.ui.settings

import android.Manifest
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.Patterns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.widget.doOnTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.bumptech.glide.Glide
import com.example.floravault.R
import com.example.floravault.databinding.FragmentSettingsBinding
import com.example.floravault.notifications.ReminderScheduler
import com.example.floravault.ui.home.HomeViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private val viewModel: SettingsViewModel by viewModels()
    private val homeViewModel: HomeViewModel by activityViewModels()

    private var cameraImageUri: Uri? = null
    private lateinit var prefs: SharedPreferences

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            prefs.edit().putBoolean("location_feature_enabled", true).apply()
            Snackbar.make(binding.root, "Location enabled! 📍", Snackbar.LENGTH_SHORT).show()
        }
        updateLocationUI()
    }

    private val galleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { viewModel.updateProfilePhoto(it) }
    }

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        if (success) cameraImageUri?.let { viewModel.updateProfilePhoto(it) }
    }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted: Boolean ->
        if (granted) launchCamera() else snack("Camera permission is required to take a photo")
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = requireContext().getSharedPreferences("floravault_prefs", Context.MODE_PRIVATE)
        observeViewModel()
        setupClickListeners()
        setupNotificationsSwitch()
        setupLocationSection()
        setupPrivacySection()
    }

    override fun onResume() {
        super.onResume()
        if (::prefs.isInitialized) updateLocationUI()
    }

    // ── Observers ─────────────────────────────────────────────────────────────

    private fun observeViewModel() {
        viewModel.displayName.observe(viewLifecycleOwner) { name ->
            binding.tvDisplayName.text = name.ifEmpty { "User" }
            binding.tvInitial.text = name.firstOrNull()?.uppercaseChar()?.toString() ?: "U"
        }

        viewModel.email.observe(viewLifecycleOwner) { email ->
            binding.tvEmail.text = email
        }

        viewModel.photoUrl.observe(viewLifecycleOwner) { urlStr ->
            if (!urlStr.isNullOrEmpty()) {
                binding.tvInitial.visibility = View.INVISIBLE
                // Use File for local paths so Glide doesn't treat them as URLs
                val source: Any = if (urlStr.startsWith("/")) File(urlStr) else urlStr
                Glide.with(this).load(source).circleCrop().into(binding.ivProfilePhoto)
            } else {
                binding.tvInitial.visibility = View.VISIBLE
                binding.ivProfilePhoto.setImageDrawable(null)
            }
        }

        viewModel.isEmailUser.observe(viewLifecycleOwner) { isEmail ->
            val v = if (isEmail) View.VISIBLE else View.GONE
            binding.rowChangePassword.visibility = v
            binding.dividerChangePassword.visibility = v
            binding.rowChangeEmail.visibility = v
            binding.dividerChangeEmail.visibility = v
        }

        viewModel.favoritePlantType.observe(viewLifecycleOwner) { type ->
            binding.tvFavoritePlantValue.text = type.ifEmpty { "Not set" }
        }

        // No-op body: this just keeps the switchMap LiveData active so catalogSpecies.value
        // is populated on demand when showFavoriteSpeciesPickerDialog() reads it.
        viewModel.catalogSpecies.observe(viewLifecycleOwner) {}

        viewModel.plantCount.observe(viewLifecycleOwner) { count ->
            binding.tvPlantCount.text =
                "🌿 $count plant${if (count == 1) "" else "s"} in your garden"
        }

        viewModel.isLoading.observe(viewLifecycleOwner) { loading ->
            binding.progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        }

        viewModel.event.observe(viewLifecycleOwner) { event ->
            event ?: return@observe
            when (event) {
                is SettingsEvent.Success ->
                    Snackbar.make(binding.root, event.message, Snackbar.LENGTH_SHORT).show()
                is SettingsEvent.Error ->
                    Snackbar.make(binding.root, event.message, Snackbar.LENGTH_LONG).show()
                SettingsEvent.NavigateToLogin ->
                    findNavController().navigate(
                        R.id.loginFragment, null,
                        NavOptions.Builder().setPopUpTo(R.id.nav_graph, true).build()
                    )
            }
            viewModel.clearEvent()
        }
    }

    // ── Click listeners ───────────────────────────────────────────────────────

    private fun setupClickListeners() {
        binding.layoutProfilePhoto.setOnClickListener { showPhotoSourceDialog() }

        binding.rowFavoritePlant.setOnClickListener { showFavoriteSpeciesPickerDialog() }
        binding.rowDisplayName.setOnClickListener {
            showSingleInputDialog(
                title = "Change Display Name",
                hint = "Display name",
                currentValue = viewModel.displayName.value.orEmpty(),
                onConfirm = viewModel::updateDisplayName
            )
        }
        binding.rowChangePassword.setOnClickListener { showChangePasswordDialog() }
        binding.rowChangeEmail.setOnClickListener { showChangeEmailDialog() }
        binding.rowAbout.setOnClickListener { showAboutDialog() }
        binding.rowSignOut.setOnClickListener { showSignOutDialog() }
        binding.rowDeleteAccount.setOnClickListener { showDeleteAccountDialog() }

        binding.rowSnoozeDuration.setOnClickListener { showSnoozeDurationDialog() }

        binding.rowGroupChecklist.setOnClickListener {
            binding.switchGroupChecklist.isChecked = !binding.switchGroupChecklist.isChecked
        }

        binding.rowManageGroups.setOnClickListener { showManageGroupsDialog() }
    }

    private fun setupNotificationsSwitch() {
        val prefs = requireContext().getSharedPreferences("floravault_prefs", Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean("notifications_enabled", true)

        binding.switchNotifications.isChecked = enabled
        applyNotifSubItemsState(enabled)

        binding.rowNotifications.setOnClickListener {
            binding.switchNotifications.isChecked = !binding.switchNotifications.isChecked
        }

        binding.switchNotifications.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("notifications_enabled", checked).apply()
            applyNotifSubItemsState(checked)
            if (!checked) {
                androidx.work.WorkManager.getInstance(requireContext()).cancelAllWork()
            } else {
                val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
                if (uid != null) {
                    CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
                        ReminderScheduler.runStartupReminderAudit(requireContext(), uid)
                    }
                }
            }
        }

        val snoozeMinutes = prefs.getInt("snooze_duration_minutes", 30)
        binding.tvSnoozeDurationValue.text = "$snoozeMinutes minutes"

        binding.switchGroupChecklist.isChecked = prefs.getBoolean("group_checklist_mode", false)
        binding.switchGroupChecklist.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("group_checklist_mode", checked).apply()
        }
    }

    private fun applyNotifSubItemsState(enabled: Boolean) {
        binding.layoutNotifSubItems.alpha = if (enabled) 1f else 0.4f
        setViewAndChildrenEnabled(binding.layoutNotifSubItems, enabled)
    }

    private fun setViewAndChildrenEnabled(view: View, enabled: Boolean) {
        view.isEnabled = enabled
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) setViewAndChildrenEnabled(view.getChildAt(i), enabled)
        }
    }

    // ── Location ──────────────────────────────────────────────────────────────

    private fun setupLocationSection() {
        updateLocationUI()

        binding.rowLocationAccess.setOnClickListener {
            val isGranted = ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val featureEnabled = prefs.getBoolean("location_feature_enabled", true)

            if (isGranted && featureEnabled) {
                // Currently ON — show disable dialog
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Disable Location?")
                    .setMessage(
                        "FloraVault will stop recording where you identify plants. " +
                        "You can re-enable this anytime. FloraVault will not use your " +
                        "location for anything else."
                    )
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Disable") { _, _ ->
                        prefs.edit().putBoolean("location_feature_enabled", false).apply()
                        updateLocationUI()
                    }
                    .show()
            } else {
                // Currently OFF — try to enable
                if (shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
                    // Show rationale then request
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Location Access 📍")
                        .setMessage(
                            "FloraVault uses your location to record where you discovered " +
                            "plants. Your location is never shared, and FloraVault will not " +
                            "use it for anything else."
                        )
                        .setNegativeButton("Not Now", null)
                        .setPositiveButton("Allow") { _, _ ->
                            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                        }
                        .show()
                } else if (!isGranted) {
                    // Check if permanently denied
                    val askedBefore = prefs.getBoolean("location_permission_asked", false)
                    if (askedBefore) {
                        // Permanently denied — send to settings
                        MaterialAlertDialogBuilder(requireContext())
                            .setTitle("Location Permission Required")
                            .setMessage(
                                "You've previously denied location access. Please enable it " +
                                "in your device Settings."
                            )
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Open Settings") { _, _ ->
                                startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", requireContext().packageName, null)
                                    )
                                )
                            }
                            .show()
                    } else {
                        prefs.edit().putBoolean("location_permission_asked", true).apply()
                        locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                    }
                } else {
                    // Permission granted but feature disabled — re-enable
                    prefs.edit().putBoolean("location_feature_enabled", true).apply()
                    updateLocationUI()
                }
            }
        }

        binding.tvLocationPrecisionValue.text = prefs.getString("location_precision", "Precise")

        binding.rowLocationPrecision.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("Location Precision")
                .setSingleChoiceItems(
                    arrayOf("Precise (city + country)", "Approximate (country only)"),
                    if (prefs.getString("location_precision", "Precise") == "Precise") 0 else 1
                ) { dialog, which ->
                    val value = if (which == 0) "Precise" else "Approximate"
                    prefs.edit().putString("location_precision", value).apply()
                    binding.tvLocationPrecisionValue.text = value
                    dialog.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun updateLocationUI() {
        val isGranted = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val featureEnabled = prefs.getBoolean("location_feature_enabled", true)
        val isOn = isGranted && featureEnabled

        binding.switchLocation.isChecked = isOn
        binding.tvLocationSubtitle.text = when {
            isOn -> "Location is enabled ✓"
            !isGranted && prefs.getBoolean("location_permission_asked", false) ->
                "Open Settings to enable location"
            else -> "Tap to enable location access"
        }
        binding.tvLocationSubtitle.setTextColor(
            ContextCompat.getColor(
                requireContext(),
                if (isOn) R.color.green_600 else android.R.color.darker_gray
            )
        )
        binding.layoutLocationSubItems.visibility = if (isOn) View.VISIBLE else View.GONE
    }

    // ── Privacy ───────────────────────────────────────────────────────────────

    private fun setupPrivacySection() {
        binding.switchPrivacyLocationCatalog.isChecked = prefs.getBoolean("privacy_show_location", true)
        binding.switchPrivacyDatesCatalog.isChecked = prefs.getBoolean("privacy_show_dates", true)
        binding.switchPrivacyLocationPlants.isChecked = prefs.getBoolean("privacy_show_plant_location", true)
        binding.switchPrivacyDatesPlants.isChecked = prefs.getBoolean("privacy_show_plant_dates", true)

        binding.switchPrivacyLocationCatalog.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("privacy_show_location", isChecked).apply()
        }
        binding.switchPrivacyDatesCatalog.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("privacy_show_dates", isChecked).apply()
        }
        binding.switchPrivacyLocationPlants.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("privacy_show_plant_location", isChecked).apply()
        }
        binding.switchPrivacyDatesPlants.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("privacy_show_plant_dates", isChecked).apply()
        }
    }

    private fun showManageGroupsDialog() {
        val groups = homeViewModel.allGroups.value ?: emptyList()
        if (groups.isEmpty()) {
            Snackbar.make(binding.root, "You have no groups yet. Create one from My Garden.", Snackbar.LENGTH_SHORT).show()
            return
        }
        val names = groups.map { it.name }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Select Group")
            .setItems(names) { _, which ->
                val groupId = groups[which].id
                findNavController().navigate(
                    R.id.groupSettingsFragment,
                    Bundle().apply { putLong("groupId", groupId) }
                )
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showFavoriteSpeciesPickerDialog() {
        val species = viewModel.catalogSpecies.value.orEmpty()
        if (species.isEmpty()) {
            snack("Identify or add a plant to your catalog first to pick a favorite species.")
            return
        }
        val labels = species.map { it.commonName.ifBlank { it.scientificName } }.toTypedArray()
        val currentIndex = labels.indexOf(viewModel.favoritePlantType.value).takeIf { it >= 0 } ?: -1

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Favorite Species")
            .setSingleChoiceItems(labels, currentIndex) { dialog, which ->
                viewModel.updateFavoritePlantType(labels[which])
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSnoozeDurationDialog() {
        val prefs = requireContext().getSharedPreferences("floravault_prefs", Context.MODE_PRIVATE)
        val current = prefs.getInt("snooze_duration_minutes", 30)
        val values = listOf(5, 10, 15, 30, 45, 60, 90, 120)
        val options = values.map { "$it minutes" }.toTypedArray()
        val currentIndex = values.indexOf(current).takeIf { it >= 0 } ?: 3

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Snooze Duration")
            .setSingleChoiceItems(options, currentIndex) { dialog, which ->
                val chosen = values[which]
                prefs.edit().putInt("snooze_duration_minutes", chosen).apply()
                binding.tvSnoozeDurationValue.text = "$chosen minutes"
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ── Dialog helpers ────────────────────────────────────────────────────────

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    /** Creates a LinearLayout container with horizontal padding suitable for dialog views. */
    private fun dialogContainer() = LinearLayout(requireContext()).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(24), dp(8), dp(24), 0)
    }

    /** Creates an outlined TextInputLayout + EditText pair. */
    private fun outlinedInput(
        hint: String,
        inputType: Int = InputType.TYPE_CLASS_TEXT,
        passwordToggle: Boolean = false
    ): Pair<TextInputLayout, TextInputEditText> {
        val layout = TextInputLayout(
            requireContext(), null,
            com.google.android.material.R.attr.textInputOutlinedStyle
        ).apply {
            this.hint = hint
            if (passwordToggle) endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { it.bottomMargin = dp(8) }
        }
        val edit = TextInputEditText(layout.context).apply { this.inputType = inputType }
        layout.addView(edit)
        return layout to edit
    }

    private fun showSingleInputDialog(
        title: String, hint: String, currentValue: String,
        onConfirm: (String) -> Unit
    ) {
        val container = dialogContainer()
        val (layout, input) = outlinedInput(hint)
        container.addView(layout)
        input.setText(currentValue)
        input.setSelection(currentValue.length)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val text = input.text?.toString()?.trim().orEmpty()
                if (text.isNotEmpty()) onConfirm(text)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showChangePasswordDialog() {
        val container = dialogContainer()
        val passwordType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val (currentLayout, currentInput) = outlinedInput("Current password", passwordType, true)
        val (newLayout, newInput) = outlinedInput("New password", passwordType, true)
        val (confirmLayout, confirmInput) = outlinedInput("Confirm new password", passwordType, true)
        container.addView(currentLayout)
        container.addView(newLayout)
        container.addView(confirmLayout)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Change Password")
            .setView(container)
            .setPositiveButton("Update") { _, _ ->
                val current = currentInput.text?.toString().orEmpty()
                val new = newInput.text?.toString().orEmpty()
                val confirm = confirmInput.text?.toString().orEmpty()
                when {
                    current.isEmpty() -> snack("Enter your current password")
                    new.length < 6 -> snack("New password must be at least 6 characters")
                    new != confirm -> snack("Passwords do not match")
                    else -> viewModel.updatePassword(current, new)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showChangeEmailDialog() {
        val container = dialogContainer()
        val emailType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        val passwordType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val (emailLayout, emailInput) = outlinedInput("New email address", emailType)
        val (passLayout, passInput) = outlinedInput("Current password", passwordType, true)
        container.addView(emailLayout)
        container.addView(passLayout)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Change Email")
            .setMessage("A verification link will be sent to your new address.")
            .setView(container)
            .setPositiveButton("Send Verification") { _, _ ->
                val email = emailInput.text?.toString()?.trim().orEmpty()
                val pass = passInput.text?.toString().orEmpty()
                when {
                    !Patterns.EMAIL_ADDRESS.matcher(email).matches() ->
                        snack("Enter a valid email address")
                    pass.isEmpty() -> snack("Enter your current password")
                    else -> viewModel.updateEmail(email, pass)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAboutDialog() {
        AboutDialogFragment().show(childFragmentManager, AboutDialogFragment.TAG)
    }

    private fun showSignOutDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Sign Out")
            .setMessage("Are you sure you want to sign out?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Sign Out") { _, _ -> viewModel.signOut() }
            .show()
    }

    private fun showDeleteAccountDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Delete Account")
            .setMessage(
                "This will permanently delete your account and all your plants. " +
                "This cannot be undone."
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Continue") { _, _ -> showDeleteConfirmDialog() }
            .show()
    }

    private fun showDeleteConfirmDialog() {
        val container = dialogContainer()
        val (layout, input) = outlinedInput("Type DELETE to confirm")
        container.addView(layout)

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle("Are you absolutely sure?")
            .setMessage("This action is irreversible. All your data will be permanently lost.")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete Forever", null) // null → prevents auto-dismiss
            .create()

        dialog.show()

        val deleteBtn = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
        deleteBtn.isEnabled = false

        input.doOnTextChanged { text, _, _, _ ->
            deleteBtn.isEnabled = text?.toString() == "DELETE"
        }

        deleteBtn.setOnClickListener {
            dialog.dismiss()
            viewModel.deleteAccount()
        }
    }

    // ── Photo picker ──────────────────────────────────────────────────────────

    private fun showPhotoSourceDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Change Profile Photo")
            .setItems(arrayOf("Take Photo", "Choose from Gallery")) { _, which ->
                when (which) {
                    0 -> checkCameraAndLaunch()
                    1 -> galleryLauncher.launch("image/*")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun checkCameraAndLaunch() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            launchCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun launchCamera() {
        val photoFile = File(
            requireContext().filesDir,
            "camera_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg"
        )
        val uri = FileProvider.getUriForFile(
            requireContext(),
            "${requireContext().packageName}.provider",
            photoFile
        )
        cameraImageUri = uri
        cameraLauncher.launch(uri)
    }

    private fun snack(message: String) =
        Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).show()

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
