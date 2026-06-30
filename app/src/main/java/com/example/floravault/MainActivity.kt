package com.example.floravault

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.example.floravault.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController

    private val bottomNavDestinations = setOf(
        R.id.homeFragment,
        R.id.exploreFragment,
        R.id.settingsFragment
    )

    // Stored so the nav-change listener can apply correct bottom inset
    // even if it fires before the first window-insets callback.
    private var navBarHeight = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            navBarHeight = bars.bottom

            // Left/right always; top always — keeps every fragment below the status bar
            binding.root.updatePadding(
                top = bars.top,
                left = bars.left,
                right = bars.right
            )
            // When the bottom nav is visible it handles its own bottom inset.
            // When it is hidden (detail screens) the root itself must consume it
            // so fragments cannot render behind the system navigation bar.
            val isMainScreen = navController.currentDestination?.id in bottomNavDestinations
            binding.root.updatePadding(bottom = if (isMainScreen) 0 else bars.bottom)
            binding.bottomNavigationView.updatePadding(bottom = bars.bottom)

            insets
        }

        val navHostFragment = supportFragmentManager
            .findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        navController = navHostFragment.navController

        binding.bottomNavigationView.setupWithNavController(navController)

        navController.addOnDestinationChangedListener { _, destination, _ ->
            val isMain = destination.id in bottomNavDestinations
            binding.bottomNavigationView.isVisible = isMain
            // Switch root bottom padding so detail screens clear the nav bar
            binding.root.updatePadding(bottom = if (isMain) 0 else navBarHeight)
        }
    }
}
