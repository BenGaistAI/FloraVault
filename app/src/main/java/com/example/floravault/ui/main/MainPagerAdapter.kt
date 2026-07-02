package com.example.floravault.ui.main

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.example.floravault.ui.home.HomeFragment
import com.example.floravault.ui.marketplace.MarketplaceFragment
import com.example.floravault.ui.settings.SettingsFragment

class MainPagerAdapter(
    fragmentManager: FragmentManager,
    lifecycle: Lifecycle
) : FragmentStateAdapter(fragmentManager, lifecycle) {

    override fun getItemCount() = 3

    override fun createFragment(position: Int): Fragment = when (position) {
        0 -> MarketplaceFragment()
        1 -> HomeFragment()
        2 -> SettingsFragment()
        else -> HomeFragment()
    }
}
