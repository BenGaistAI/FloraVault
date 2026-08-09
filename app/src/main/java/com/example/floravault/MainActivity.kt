package com.example.floravault

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import com.example.floravault.databinding.ActivityMainBinding
import com.example.floravault.ui.TabViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController
    private val tabViewModel: TabViewModel by viewModels()

    private var navBarHeight = 0
    private var isUpdatingBottomNav = false

    private val tabToNavId = mapOf(
        0 to R.id.nav_marketplace,
        1 to R.id.nav_garden,
        2 to R.id.nav_profile
    )
    private val navIdToTab = mapOf(
        R.id.nav_marketplace to 0,
        R.id.nav_garden to 1,
        R.id.nav_profile to 2
    )

    private val tabBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (tabViewModel.selectedTab.value != 1) {
                tabViewModel.setTab(1)
            } else {
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
            }
        }
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* result handled silently; user can grant later via reminder settings */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val navHostFragment = supportFragmentManager
            .findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        navController = navHostFragment.navController

        onBackPressedDispatcher.addCallback(this, tabBackCallback)

        setupInsets()
        setupBottomNav()
        observeNavController()
        requestNotifPermissionIfNeeded()
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            navBarHeight = bars.bottom
            binding.root.updatePadding(top = bars.top, left = bars.left, right = bars.right)
            val isMainScreen = navController.currentDestination?.id == R.id.mainPagerFragment
            binding.root.updatePadding(bottom = if (isMainScreen) 0 else bars.bottom)
            binding.bottomNavigationView.updatePadding(bottom = bars.bottom)
            insets
        }
    }

    private fun setupBottomNav() {
        binding.bottomNavigationView.selectedItemId = R.id.nav_garden

        binding.bottomNavigationView.setOnItemSelectedListener { item ->
            if (!isUpdatingBottomNav) {
                navIdToTab[item.itemId]?.let { tabViewModel.setTab(it) }
            }
            true
        }

        tabViewModel.selectedTab.observe(this) { position ->
            val navId = tabToNavId[position] ?: return@observe
            if (binding.bottomNavigationView.selectedItemId != navId) {
                isUpdatingBottomNav = true
                binding.bottomNavigationView.selectedItemId = navId
                isUpdatingBottomNav = false
            }
        }
    }

    private fun observeNavController() {
        navController.addOnDestinationChangedListener { _, destination, _ ->
            val isMain = destination.id == R.id.mainPagerFragment
            tabBackCallback.isEnabled = isMain
            // Deferred to the next frame so this resize lands after the fragment transaction's
            // own view swap instead of resizing the outgoing screen's container mid-transition
            // (which was visible as a one-frame "jump" right before the new screen appeared).
            binding.root.post {
                binding.bottomNavigationView.isVisible = isMain
                binding.root.updatePadding(bottom = if (isMain) 0 else navBarHeight)
            }
        }
    }

    private fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED) return

        val prefs = getSharedPreferences("floravault_prefs", MODE_PRIVATE)
        if (prefs.getBoolean("notification_permission_asked", false)) return

        prefs.edit().putBoolean("notification_permission_asked", true).apply()

        MaterialAlertDialogBuilder(this)
            .setTitle("Stay on top of plant care")
            .setMessage("FloraVault sends reminders when your plants need watering or fertilizing. Allow notifications to get timely alerts.")
            .setPositiveButton("Allow") { _, _ ->
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            .setNegativeButton("Not now", null)
            .show()
    }

    companion object {
        const val EXTRA_OPEN_PLANT_ID = "open_plant_id"
    }
}
