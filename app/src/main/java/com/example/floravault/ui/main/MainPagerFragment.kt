package com.example.floravault.ui.main

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.viewpager2.widget.ViewPager2
import com.example.floravault.databinding.FragmentMainPagerBinding
import com.example.floravault.ui.TabViewModel
import com.example.floravault.ui.ZoomOutPageTransformer

class MainPagerFragment : Fragment() {

    private var _binding: FragmentMainPagerBinding? = null
    private val binding get() = _binding!!

    private val tabViewModel: TabViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMainPagerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val adapter = MainPagerAdapter(childFragmentManager, viewLifecycleOwner.lifecycle)
        binding.mainViewPager.adapter = adapter
        binding.mainViewPager.setPageTransformer(ZoomOutPageTransformer())
        binding.mainViewPager.offscreenPageLimit = 2

        // Jump to the correct starting tab immediately (no animation) before attaching the observer
        binding.mainViewPager.setCurrentItem(tabViewModel.selectedTab.value ?: 1, false)

        binding.mainViewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                tabViewModel.setTab(position)
            }
        })

        tabViewModel.selectedTab.observe(viewLifecycleOwner) { position ->
            if (binding.mainViewPager.currentItem != position) {
                binding.mainViewPager.setCurrentItem(position, true)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
