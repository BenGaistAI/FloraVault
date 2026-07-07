package com.example.floravault.ui.disease

import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.floravault.R
import com.example.floravault.data.local.displayName
import com.example.floravault.databinding.FragmentDiseaseDetectorBinding
import com.example.floravault.ui.home.HomeViewModel
import com.google.android.material.snackbar.Snackbar
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class DiseaseDetectorFragment : Fragment() {

    private var _binding: FragmentDiseaseDetectorBinding? = null
    private val binding get() = _binding!!

    private val viewModel: HealthCheckViewModel by viewModels()
    private val homeViewModel: HomeViewModel by activityViewModels()

    private var imageCapture: ImageCapture? = null
    private var camera: Camera? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var flashEnabled = false
    private lateinit var cameraExecutor: ExecutorService

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera() else showCameraPermissionRationale()
    }

    private val galleryPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> galleryLauncher.launch("image/*") }

    private val galleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> uri?.let { handleGalleryImage(it) } }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDiseaseDetectorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        cameraExecutor = Executors.newSingleThreadExecutor()

        applyWindowInsets()
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.btnCapture.setOnClickListener { takePhoto() }
        binding.btnGallery.setOnClickListener { openGallery() }
        binding.btnFlash.setOnClickListener { toggleFlash() }

        setupPlantChip()
        observeViewModel()
        checkCameraPermission()

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) {
            cameraProvider?.unbindAll()
            findNavController().popBackStack()
        }
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomPanel) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(bottom = bars.bottom + 12)
            insets
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.toolbar) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(top = bars.top)
            insets
        }
    }

    private fun setupPlantChip() {
        val plantId = arguments?.getInt("plantId", -1) ?: -1
        if (plantId == -1) return
        homeViewModel.allPlants.observe(viewLifecycleOwner) { plants ->
            val plant = plants.firstOrNull { it.id == plantId }
            if (plant != null) {
                binding.chipCheckingPlant.isVisible = true
                binding.chipCheckingPlant.text = "Checking: ${plant.displayName()}"
            }
        }
    }

    private fun checkCameraPermission() {
        if (ContextCompat.checkSelfPermission(requireContext(), android.Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(requireContext())
        future.addListener({
            val provider = future.get()
            cameraProvider = provider
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(binding.previewView.surfaceProvider)
            }
            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
            try {
                provider.unbindAll()
                camera = provider.bindToLifecycle(
                    viewLifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture
                )
                binding.scannerOverlay.startScanning()
            } catch (e: Exception) {
                showError("Camera initialization failed: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(requireContext()))
    }

    override fun onPause() {
        super.onPause()
        cameraProvider?.unbindAll()
        _binding?.scannerOverlay?.pauseScanning()
    }

    override fun onResume() {
        super.onResume()
        if (ContextCompat.checkSelfPermission(requireContext(), android.Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        }
    }

    private fun toggleFlash() {
        flashEnabled = !flashEnabled
        camera?.cameraControl?.enableTorch(flashEnabled)
        val tint = if (flashEnabled) ContextCompat.getColor(requireContext(), R.color.green_500)
                   else 0x33FFFFFF.toInt()
        binding.btnFlash.backgroundTintList = ColorStateList.valueOf(tint)
    }

    private fun takePhoto() {
        val capture = imageCapture ?: return
        val photoFile = File(requireContext().cacheDir, "health_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()
        binding.scannerOverlay.pauseScanning()
        capture.takePicture(outputOptions, cameraExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                val compressed = compressImage(photoFile)
                val bitmap = BitmapFactory.decodeFile(compressed.absolutePath) ?: run {
                    binding.root.post {
                        binding.scannerOverlay.resumeScanning()
                        showError("Failed to decode image")
                    }
                    return
                }
                val plantId = arguments?.getInt("plantId", -1)
                viewModel.analyzeHealth(requireContext(), bitmap, plantId, compressed.absolutePath)
            }
            override fun onError(exc: ImageCaptureException) {
                binding.root.post {
                    binding.scannerOverlay.resumeScanning()
                    showError("Failed to capture photo")
                }
            }
        })
    }

    private fun openGallery() {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            android.Manifest.permission.READ_MEDIA_IMAGES
        else android.Manifest.permission.READ_EXTERNAL_STORAGE
        if (ContextCompat.checkSelfPermission(requireContext(), permission)
            == PackageManager.PERMISSION_GRANTED
        ) galleryLauncher.launch("image/*")
        else galleryPermissionLauncher.launch(permission)
    }

    private fun handleGalleryImage(uri: Uri) {
        binding.scannerOverlay.pauseScanning()
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val file = uriToFile(uri) ?: return@launch
            val compressed = compressImage(file)
            val bitmap = BitmapFactory.decodeFile(compressed.absolutePath) ?: return@launch
            val plantId = arguments?.getInt("plantId", -1)
            viewModel.analyzeHealth(requireContext(), bitmap, plantId, compressed.absolutePath)
        }
    }

    private fun uriToFile(uri: Uri): File? = try {
        val input = requireContext().contentResolver.openInputStream(uri) ?: return null
        val tmp = File(requireContext().cacheDir, "gallery_hc_${System.currentTimeMillis()}.jpg")
        tmp.outputStream().use { out -> input.use { it.copyTo(out) } }
        tmp
    } catch (_: Exception) { null }

    private fun compressImage(file: File): File {
        var bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return file
        bitmap = applyExifRotation(bitmap, file)
        val maxBytes = 2 * 1024 * 1024L
        val out = File(requireContext().cacheDir, "hc_processed_${System.currentTimeMillis()}.jpg")
        var quality = if (file.length() <= maxBytes) 90 else 85
        do {
            out.outputStream().use { o -> bitmap.compress(Bitmap.CompressFormat.JPEG, quality, o) }
            quality -= 10
        } while (out.length() > maxBytes && quality > 10)
        bitmap.recycle()
        return out
    }

    private fun applyExifRotation(bitmap: Bitmap, file: File): Bitmap {
        val degrees = try {
            when (android.media.ExifInterface(file.absolutePath).getAttributeInt(
                android.media.ExifInterface.TAG_ORIENTATION,
                android.media.ExifInterface.ORIENTATION_NORMAL
            )) {
                android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (_: Exception) { 0f }
        if (degrees == 0f) return bitmap
        val m = android.graphics.Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
        if (rotated != bitmap) bitmap.recycle()
        return rotated
    }

    private fun observeViewModel() {
        viewModel.uiState.observe(viewLifecycleOwner) { state ->
            when (state) {
                is HealthCheckViewModel.UiState.Idle -> showLoading(false)
                is HealthCheckViewModel.UiState.Loading -> showLoading(true)
                is HealthCheckViewModel.UiState.Success -> {
                    showLoading(false)
                    viewModel.resetState()
                    val bundle = Bundle().apply {
                        putString(HealthCheckResultFragment.ARG_RESULT_JSON, Gson().toJson(state.result))
                    }
                    findNavController().navigate(R.id.action_disease_to_result, bundle)
                }
                is HealthCheckViewModel.UiState.Error -> {
                    showLoading(false)
                    binding.scannerOverlay.resumeScanning()
                    showError(state.message)
                    viewModel.resetState()
                }
            }
        }
    }

    private fun showLoading(show: Boolean) {
        binding.loadingOverlay.visibility = if (show) View.VISIBLE else View.GONE
        if (show) pulseLoadingText() else stopPulseAnimator()
    }

    private fun pulseLoadingText() {
        stopPulseAnimator()
        val tv = binding.tvLoadingText
        val anim = ValueAnimator.ofFloat(1f, 0.4f, 1f).apply {
            duration = 1200
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { tv.alpha = it.animatedValue as Float }
        }
        anim.start()
        tv.tag = anim
    }

    private fun stopPulseAnimator() {
        val tv = _binding?.tvLoadingText ?: return
        (tv.tag as? ValueAnimator)?.cancel()
        tv.tag = null
        tv.alpha = 1f
    }

    private fun showError(msg: String) =
        Snackbar.make(binding.root, msg, Snackbar.LENGTH_LONG).show()

    private fun showCameraPermissionRationale() {
        Snackbar.make(binding.root, "Camera permission is needed for health checks", Snackbar.LENGTH_LONG)
            .setAction("Settings") {
                startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", requireContext().packageName, null)
                })
            }.show()
    }

    override fun onDestroyView() {
        stopPulseAnimator()
        _binding?.scannerOverlay?.pauseScanning()
        super.onDestroyView()
        cameraExecutor.shutdown()
        _binding = null
    }
}
