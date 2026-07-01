package com.example.floravault

import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import com.example.floravault.databinding.ActivityMainBinding
import com.example.floravault.ui.TabViewModel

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val navHostFragment = supportFragmentManager
            .findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        navController = navHostFragment.navController

        setupInsets()
        setupBottomNav()
        observeNavController()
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
        // Default selection: Garden (position 1)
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
            binding.bottomNavigationView.isVisible = isMain
            binding.root.updatePadding(bottom = if (isMain) 0 else navBarHeight)
        }
    }

    companion object {
        const val EXTRA_OPEN_PLANT_ID = "open_plant_id"
    }
}
