package com.example.floravault.ui.onboarding

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.viewpager2.widget.ViewPager2
import com.example.floravault.R
import com.example.floravault.databinding.FragmentOnboardingBinding

class OnboardingFragment : Fragment() {

    private var _binding: FragmentOnboardingBinding? = null
    private val binding get() = _binding!!

    private lateinit var dots: Array<View>

    private val pages = listOf(
        OnboardingPage(
            icon = "🌱",
            title = "Welcome to FloraVault",
            subtitle = "Your personal plant companion"
        ),
        OnboardingPage(
            icon = "🔍",
            title = "Identify Any Plant",
            subtitle = "Point your camera at any plant and instantly know what it is"
        ),
        OnboardingPage(
            icon = "💚",
            title = "Keep Your Plants Healthy",
            subtitle = "Get care reminders, detect diseases, and get AI-powered advice"
        )
    )

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentOnboardingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.viewPager.adapter = OnboardingAdapter(pages)
        setupDots()

        binding.viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateDots(position)
                updateButtonState(position)
            }
        })

        binding.btnNext.setOnClickListener {
            val current = binding.viewPager.currentItem
            if (current < pages.lastIndex) {
                binding.viewPager.currentItem = current + 1
            } else {
                finishOnboarding()
            }
        }

        binding.btnSkip.setOnClickListener { finishOnboarding() }
    }

    private fun setupDots() {
        val dp = resources.displayMetrics.density
        val inactivePx = (8 * dp).toInt()
        val marginPx = (5 * dp).toInt()

        dots = Array(pages.size) {
            View(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(inactivePx, inactivePx).apply {
                    leftMargin = marginPx
                    rightMargin = marginPx
                }
                background = ContextCompat.getDrawable(requireContext(), R.drawable.dot_inactive)
                binding.dotsContainer.addView(this)
            }
        }
        updateDots(0)
    }

    private fun updateDots(selectedPosition: Int) {
        val dp = resources.displayMetrics.density
        val activePx = (12 * dp).toInt()
        val inactivePx = (8 * dp).toInt()

        dots.forEachIndexed { index, dot ->
            val isActive = index == selectedPosition
            val lp = dot.layoutParams as LinearLayout.LayoutParams
            lp.width = if (isActive) activePx else inactivePx
            lp.height = if (isActive) activePx else inactivePx
            dot.layoutParams = lp
            dot.background = ContextCompat.getDrawable(
                requireContext(),
                if (isActive) R.drawable.dot_active else R.drawable.dot_inactive
            )
        }
    }

    private fun updateButtonState(position: Int) {
        val isLast = position == pages.lastIndex
        binding.btnNext.text = if (isLast) "Get Started" else "Next"
        binding.btnSkip.isVisible = !isLast
    }

    private fun finishOnboarding() {
        requireContext()
            .getSharedPreferences("floravault_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("onboarding_complete", true)
            .apply()
        findNavController().navigate(R.id.action_onboarding_to_login)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
