package com.example.floravault.ui.marketplace

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.Animation
import android.view.animation.RotateAnimation
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.example.floravault.R
import com.example.floravault.databinding.FragmentMarketplaceBinding
import com.google.android.material.snackbar.Snackbar
import java.time.DayOfWeek
import java.time.LocalDate

class MarketplaceFragment : Fragment() {

    private var _binding: FragmentMarketplaceBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMarketplaceBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupBannerAnimation()
        setupTip()
        setupButtons()
    }

    private fun setupBannerAnimation() {
        val rotate = RotateAnimation(
            -10f, 10f,
            Animation.RELATIVE_TO_SELF, 0.5f,
            Animation.RELATIVE_TO_SELF, 0.5f
        ).apply {
            duration = 3000
            repeatCount = Animation.INFINITE
            repeatMode = Animation.REVERSE
        }
        binding.tvBannerLeaf.startAnimation(rotate)
    }

    private fun setupTip() {
        val tips = resources.getStringArray(R.array.daily_plant_tips)
        val dayIndex = (LocalDate.now().dayOfWeek.value - 1) % tips.size
        binding.tvDailyTip.text = tips[dayIndex]
    }

    private fun setupButtons() {
        binding.btnScanNow.setOnClickListener {
            findNavController().navigate(R.id.plantScannerFragment)
        }

        binding.btnCheckHealth.setOnClickListener {
            val bundle = Bundle().apply { putInt("plantId", -1) }
            findNavController().navigate(R.id.diseaseDetectorFragment, bundle)
        }

        binding.btnFindStores.setOnClickListener {
            findNavController().navigate(R.id.findNearbyFragment)
        }
    }

    override fun onDestroyView() {
        binding.tvBannerLeaf.clearAnimation()
        super.onDestroyView()
        _binding = null
    }
}
