package com.example.floravault.ui.scanner

import android.Manifest
import android.animation.ArgbEvaluator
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
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.floravault.R
import com.example.floravault.databinding.FragmentPlantScannerBinding
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class PlantScannerFragment : Fragment() {

    private var _binding: FragmentPlantScannerBinding? = null
    private val binding get() = _binding!!

    private val viewModel: PlantScannerViewModel by viewModels()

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
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPlantScannerBinding.inflate(inflater, container, false)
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

    private fun checkCameraPermission() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(requireContext())
        cameraProviderFuture.addListener({
            val provider = cameraProviderFuture.get()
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
                    viewLifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCapture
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
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        }
    }

    private fun toggleFlash() {
        flashEnabled = !flashEnabled
        camera?.cameraControl?.enableTorch(flashEnabled)
        val tint = if (flashEnabled) {
            ContextCompat.getColor(requireContext(), R.color.green_500)
        } else {
            0x33FFFFFF.toInt()
        }
        binding.btnFlash.backgroundTintList = ColorStateList.valueOf(tint)
    }

    private fun takePhoto() {
        val imageCapture = imageCapture ?: return
        val organ = getSelectedOrgan()
        val photoFile = File(requireContext().cacheDir, "scan_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()

        binding.scannerOverlay.pauseScanning()

        imageCapture.takePicture(
            outputOptions,
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    val compressed = compressImage(photoFile)
                    viewModel.identifyPlant(compressed, organ)
                }

                override fun onError(exc: ImageCaptureException) {
                    binding.root.post {
                        binding.scannerOverlay.resumeScanning()
                        showError("Failed to capture photo")
                    }
                }
            }
        )
    }

    private fun openGallery() {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(requireContext(), permission)
            == PackageManager.PERMISSION_GRANTED
        ) {
            galleryLauncher.launch("image/*")
        } else {
            galleryPermissionLauncher.launch(permission)
        }
    }

    private fun handleGalleryImage(uri: Uri) {
        val organ = getSelectedOrgan()
        binding.scannerOverlay.pauseScanning()
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val file = uriToFile(uri) ?: return@launch
            val compressed = compressImage(file)
            viewModel.identifyPlant(compressed, organ)
        }
    }

    private fun uriToFile(uri: Uri): File? = try {
        val inputStream = requireContext().contentResolver.openInputStream(uri) ?: return null
        val tempFile = File(requireContext().cacheDir, "gallery_${System.currentTimeMillis()}.jpg")
        tempFile.outputStream().use { out -> inputStream.use { it.copyTo(out) } }
        tempFile
    } catch (e: Exception) {
        null
    }

    private fun compressImage(file: File): File {
        // Always re-encode to bake in the correct orientation (EXIF is not preserved otherwise)
        var bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return file
        bitmap = applyExifRotation(bitmap, file)

        val maxBytes = 2 * 1024 * 1024L
        val outFile = File(requireContext().cacheDir, "processed_${System.currentTimeMillis()}.jpg")
        var quality = if (file.length() <= maxBytes) 90 else 85
        do {
            outFile.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }
            quality -= 10
        } while (outFile.length() > maxBytes && quality > 10)
        bitmap.recycle()
        return outFile
    }

    private fun applyExifRotation(bitmap: Bitmap, file: File): Bitmap {
        val degrees = try {
            when (
                android.media.ExifInterface(file.absolutePath).getAttributeInt(
                    android.media.ExifInterface.TAG_ORIENTATION,
                    android.media.ExifInterface.ORIENTATION_NORMAL
                )
            ) {
                android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (e: Exception) {
            0f
        }
        if (degrees == 0f) return bitmap
        val m = android.graphics.Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
        if (rotated != bitmap) bitmap.recycle()
        return rotated
    }

    private fun getSelectedOrgan(): String = when (binding.chipGroupOrgan.checkedChipId) {
        R.id.chipLeaf -> "leaf"
        R.id.chipFlower -> "flower"
        R.id.chipFruit -> "fruit"
        R.id.chipBark -> "bark"
        R.id.chipAuto -> "auto"
        else -> "leaf"
    }

    private fun observeViewModel() {
        viewModel.uiState.observe(viewLifecycleOwner) { state ->
            when (state) {
                is PlantScannerViewModel.UiState.Idle -> showLoading(false)
                is PlantScannerViewModel.UiState.Loading -> showLoading(true)
                is PlantScannerViewModel.UiState.Success -> {
                    showLoading(false)
                    viewModel.resetState()
                    val bundle = Bundle().apply {
                        putSerializable(PlantIdentificationResultFragment.ARG_RESPONSE, state.response)
                        putString(PlantIdentificationResultFragment.ARG_IMAGE_PATH, state.imagePath)
                        putBoolean(
                            PlantIdentificationResultFragment.ARG_RETURN_TO_CALLER,
                            arguments?.getBoolean(PlantIdentificationResultFragment.ARG_RETURN_TO_CALLER, false) ?: false
                        )
                    }
                    findNavController().navigate(R.id.action_scanner_to_result, bundle)
                }
                is PlantScannerViewModel.UiState.Error -> {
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
        if (show) {
            pulseLoadingText()
        } else {
            stopPulseAnimator()
        }
    }

    private fun pulseLoadingText() {
        stopPulseAnimator()
        val tv = binding.tvLoadingText
        val animator = ValueAnimator.ofFloat(1f, 0.4f, 1f).apply {
            duration = 1200
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { tv.alpha = it.animatedValue as Float }
        }
        animator.start()
        tv.tag = animator
    }

    private fun stopPulseAnimator() {
        val tv = _binding?.tvLoadingText ?: return
        (tv.tag as? ValueAnimator)?.cancel()
        tv.tag = null
        tv.alpha = 1f
    }

    private fun showError(message: String) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG).show()
    }

    private fun showCameraPermissionRationale() {
        Snackbar.make(
            binding.root,
            "Camera permission is needed to scan plants",
            Snackbar.LENGTH_LONG
        ).setAction("Settings") {
            startActivity(
                Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", requireContext().packageName, null)
                }
            )
        }.show()
    }

    override fun onDestroyView() {
        stopPulseAnimator()
        binding.scannerOverlay.pauseScanning()
        super.onDestroyView()
        cameraExecutor.shutdown()
        _binding = null
    }
}
