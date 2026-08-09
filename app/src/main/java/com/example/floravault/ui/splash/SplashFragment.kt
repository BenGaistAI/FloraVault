package com.example.floravault.ui.splash

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Animatable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.example.floravault.R
import com.example.floravault.databinding.FragmentSplashBinding
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

class SplashFragment : Fragment() {

    private var _binding: FragmentSplashBinding? = null
    private val binding get() = _binding!!

    private val activeAnimators = mutableListOf<ObjectAnimator>()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSplashBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupInitialState()
        viewLifecycleOwner.lifecycleScope.launch {
            runAnimationSequence()
        }
    }

    private fun setupInitialState() {
        binding.tvFlora.apply { alpha = 0f; translationY = dpToPx(30f) }
        binding.viewDivider.alpha = 0f
        binding.tvVault.apply { alpha = 0f; translationY = dpToPx(20f) }
        binding.tvTagline.alpha = 0f
    }

    private suspend fun runAnimationSequence() {
        delay(200)

        // Flora rises and fades in
        binding.tvFlora.animate()
            .alpha(1f).translationY(0f)
            .setDuration(500)
            .setInterpolator(AccelerateDecelerateInterpolator())
            .start()
        binding.viewDivider.animate()
            .alpha(0.8f).setDuration(400).setStartDelay(200).start()

        delay(300) // 0.5 s

        // Vault fades in
        binding.tvVault.animate()
            .alpha(1f).translationY(0f)
            .setDuration(450)
            .setInterpolator(AccelerateDecelerateInterpolator())
            .start()

        delay(200) // 0.7 s

        // Vines draw themselves (AnimatedVectorDrawable trimPathEnd 0→1)
        (binding.ivVines.drawable as? Animatable)?.start()

        delay(300) // 1.0 s

        // Leaves pop in, staggered
        val vineLeaves = listOf(
            binding.leafC1, binding.leafL1, binding.leafR1,
            binding.leafC2, binding.leafL2, binding.leafR2
        )
        vineLeaves.forEachIndexed { i, leaf ->
            leaf.animate()
                .alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(350)
                .setStartDelay((i * 80).toLong())
                .setInterpolator(OvershootInterpolator(2f))
                .start()
        }

        delay(500) // 1.5 s

        // Flowers bloom at vine tips
        listOf(binding.flowerLeft, binding.flowerCenter, binding.flowerRight)
            .forEachIndexed { i, flower ->
                flower.animate()
                    .alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(400)
                    .setStartDelay((i * 140).toLong())
                    .setInterpolator(OvershootInterpolator(1.5f))
                    .start()
            }

        delay(300) // 1.8 s

        // Side leaves appear and begin infinite sway
        animateSideLeaves()

        delay(400) // 2.2 s

        // Tagline fades in
        binding.tvTagline.animate().alpha(1f).setDuration(600).start()

        delay(300) // 2.5 s

        // Spore particles begin drifting upward
        startSporeParticles()

        delay(500) // 3.0 s

        if (isAdded) navigate()
    }

    private fun animateSideLeaves() {
        val density = resources.displayMetrics.density
        // All leaves are 90dp wide, margin -45dp → screen edge is 45dp into each view
        val pivotX = 45f * density
        // All leaves are 130dp tall → pivot at vertical centre
        val pivotY = 65f * density
        // How far each leaf slides in from its edge on appear
        val slideX = 30f * density

        data class LeafPair(
            val left: View, val right: View,
            val angle: Float,         // base rotation for left leaf; right = negative mirror
            val swayRange: Float,     // ± degrees around the base angle
            val swayDuration: Long,
            val pairDelay: Long       // ms after animateSideLeaves() is called
        )

        val pairs = listOf(
            LeafPair(binding.sideLeafL1, binding.sideLeafR1, 88f, 8f, 1900,   0L),
            LeafPair(binding.sideLeafL2, binding.sideLeafR2, 84f, 9f, 2100, 150L),
            LeafPair(binding.sideLeafL3, binding.sideLeafR3, 90f, 7f, 1700, 300L),
            LeafPair(binding.sideLeafL4, binding.sideLeafR4, 86f, 9f, 2000, 450L),
            LeafPair(binding.sideLeafL5, binding.sideLeafR5, 92f, 7f, 1850, 600L)
        )

        for (p in pairs) {
            val leftFrom  = p.angle - p.swayRange
            val leftTo    = p.angle + p.swayRange
            // Right mirror: same magnitude, negative sign → in-phase visual sway
            val rightFrom = -(p.angle - p.swayRange)
            val rightTo   = -(p.angle + p.swayRange)

            // Set initial state so the ObjectAnimator starts without a jump
            p.left.apply {
                this.pivotX = pivotX; this.pivotY = pivotY
                rotation = leftFrom; alpha = 0f; translationX = -slideX
            }
            p.right.apply {
                this.pivotX = pivotX; this.pivotY = pivotY
                rotation = rightFrom; alpha = 0f; translationX = slideX
            }

            // Fade in + slide in from respective screen edge simultaneously
            p.left.animate()
                .alpha(0.9f).translationX(0f)
                .setDuration(500).setStartDelay(p.pairDelay)
                .setInterpolator(AccelerateDecelerateInterpolator())
                .start()
            p.right.animate()
                .alpha(0.9f).translationX(0f)
                .setDuration(500).setStartDelay(p.pairDelay)
                .setInterpolator(AccelerateDecelerateInterpolator())
                .start()

            // Infinite sway — same startDelay keeps both leaves in phase
            val leftSway = ObjectAnimator.ofFloat(p.left, "rotation", leftFrom, leftTo).apply {
                startDelay = p.pairDelay; duration = p.swayDuration
                repeatMode = ObjectAnimator.REVERSE; repeatCount = ObjectAnimator.INFINITE
                interpolator = AccelerateDecelerateInterpolator()
            }
            val rightSway = ObjectAnimator.ofFloat(p.right, "rotation", rightFrom, rightTo).apply {
                startDelay = p.pairDelay; duration = p.swayDuration
                repeatMode = ObjectAnimator.REVERSE; repeatCount = ObjectAnimator.INFINITE
                interpolator = AccelerateDecelerateInterpolator()
            }
            leftSway.start(); rightSway.start()
            activeAnimators += listOf(leftSway, rightSway)
        }
    }

    private fun startSporeParticles() {
        val container = binding.sporeContainer
        val metrics = resources.displayMetrics
        val density = metrics.density
        val screenWidth = metrics.widthPixels
        val screenHeight = metrics.heightPixels
        val sporeSize = (4 * density).toInt().coerceAtLeast(4)

        val sporeColors = listOf("#81c784", "#a5d6a7", "#66bb6a", "#4caf50", "#c8e6c9")

        repeat(8) { i ->
            val spore = View(requireContext()).apply {
                layoutParams = FrameLayout.LayoutParams(sporeSize, sporeSize).also { lp ->
                    lp.gravity = Gravity.START or Gravity.TOP
                    lp.leftMargin = Random.nextInt(screenWidth)
                    lp.topMargin = screenHeight / 2 + Random.nextInt(screenHeight / 2)
                }
                background = GradientDrawable().also { gd ->
                    gd.shape = GradientDrawable.OVAL
                    gd.setColor(Color.parseColor(sporeColors[i % sporeColors.size]))
                    gd.alpha = 200
                }
                alpha = 0f
            }
            container.addView(spore)

            val floatDist = (120f + Random.nextInt(180)) * density
            val startDelay = (i * 250).toLong()
            val duration = (2800L + Random.nextInt(1800))

            val moveAnim = ObjectAnimator.ofFloat(spore, "translationY", 0f, -floatDist).apply {
                this.startDelay = startDelay
                this.duration = duration
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.RESTART
                interpolator = AccelerateDecelerateInterpolator()
            }
            val fadeAnim = ObjectAnimator.ofFloat(spore, "alpha", 0f, 0.65f, 0f).apply {
                this.startDelay = startDelay
                this.duration = duration
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.RESTART
            }
            moveAnim.start()
            fadeAnim.start()
            activeAnimators.add(moveAnim)
            activeAnimators.add(fadeAnim)
        }
    }

    private fun dpToPx(dp: Float): Float = dp * resources.displayMetrics.density

    private fun navigate() {
        val navController = findNavController()
        val currentUser = FirebaseAuth.getInstance().currentUser

        if (currentUser != null) {
            navController.navigate(R.id.action_splash_to_home)
            return
        }

        val prefs = requireContext()
            .getSharedPreferences("floravault_prefs", Context.MODE_PRIVATE)
        val onboardingDone = prefs.getBoolean("onboarding_complete", false)

        if (onboardingDone) {
            navController.navigate(
                R.id.loginFragment,
                null,
                NavOptions.Builder()
                    .setEnterAnim(R.anim.fade_in)
                    .setExitAnim(R.anim.fade_out)
                    .setPopUpTo(R.id.splashFragment, inclusive = true)
                    .build()
            )
        } else {
            navController.navigate(R.id.action_splash_to_onboarding)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        activeAnimators.forEach { it.cancel() }
        activeAnimators.clear()
        _binding = null
    }
}
