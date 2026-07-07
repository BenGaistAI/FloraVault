package com.example.floravault.ui.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.media.ExifInterface
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.addCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.example.floravault.databinding.FragmentPhotoEditorBinding
import com.example.floravault.ui.home.HomeViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File

class PhotoEditorFragment : Fragment() {

    private var _binding: FragmentPhotoEditorBinding? = null
    private val binding get() = _binding!!

    private val sharedViewModel: HomeViewModel by activityViewModels()

    private var currentBitmap: Bitmap? = null
    private var photoLoaded = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentPhotoEditorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        applyWindowInsets()
        binding.toolbar.setNavigationOnClickListener { onBackPressed() }
        binding.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == com.example.floravault.R.id.action_done) { applyEdits(); true }
            else false
        }

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) {
            onBackPressed()
        }

        binding.btnRotateLeft.setOnClickListener { rotate(-90f) }
        binding.btnRotateRight.setOnClickListener { rotate(90f) }

        val path = arguments?.getString(ARG_IMAGE_PATH) ?: run {
            findNavController().navigateUp()
            return
        }
        loadBitmap(path)
    }

    private fun onBackPressed() {
        if (photoLoaded) {
            showSaveDialog()
        } else {
            findNavController().navigateUp()
        }
    }

    private fun showSaveDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Save changes?")
            .setMessage("Do you want to save your edits to this photo?")
            .setPositiveButton("Save") { _, _ -> applyEdits() }
            .setNegativeButton("Discard") { _, _ -> findNavController().navigateUp() }
            .setNeutralButton("Cancel", null)
            .show()
    }

    private fun applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.toolbar) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(top = bars.top)
            insets
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomControls) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(bottom = bars.bottom + 8)
            insets
        }
    }

    private fun loadBitmap(path: String) {
        val f = File(path)
        Log.d(TAG, "loadBitmap: path=$path exists=${f.exists()} size=${f.length()}")
        val bitmap = loadAndCorrectOrientation(path)
        if (bitmap == null) {
            Log.e(TAG, "loadBitmap: FAILED to decode bitmap – file exists=${f.exists()} size=${f.length()}")
            return
        }
        Log.d(TAG, "loadBitmap: decoded ${bitmap.width}x${bitmap.height}")
        displayBitmap(bitmap)
    }

    private fun displayBitmap(bitmap: Bitmap) {
        currentBitmap = bitmap
        photoLoaded = true
        binding.ivEditPhoto.setImageBitmap(bitmap)
        binding.ivEditPhoto.post { updateCropOverlay() }
    }

    private fun updateCropOverlay() {
        val drawable = binding.ivEditPhoto.drawable ?: return
        val matrix = binding.ivEditPhoto.imageMatrix ?: return
        val rect = RectF(0f, 0f, drawable.intrinsicWidth.toFloat(), drawable.intrinsicHeight.toFloat())
        matrix.mapRect(rect)
        binding.cropOverlay.setImageBounds(rect)
    }

    private fun rotate(degrees: Float) {
        val bmp = currentBitmap ?: return
        val m = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        if (rotated != bmp) bmp.recycle()
        displayBitmap(rotated)
    }

    private fun applyEdits() {
        Log.d(TAG, "applyEdits() called")
        val bmp = currentBitmap ?: run {
            Log.e(TAG, "applyEdits: currentBitmap is NULL – navigating up without saving")
            findNavController().navigateUp()
            return
        }
        Log.d(TAG, "applyEdits: bitmap=${bmp.width}x${bmp.height} recycled=${bmp.isRecycled}")

        val cropInImage = binding.cropOverlay.getCropRectInImageCoords(binding.ivEditPhoto)
        Log.d(TAG, "applyEdits: cropInImage=$cropInImage w=${cropInImage.width()} h=${cropInImage.height()}")
        val w = cropInImage.width().takeIf { it > 0 } ?: bmp.width
        val h = cropInImage.height().takeIf { it > 0 } ?: bmp.height
        val left = cropInImage.left.coerceIn(0, bmp.width - w)
        val top = cropInImage.top.coerceIn(0, bmp.height - h)
        Log.d(TAG, "applyEdits: crop region left=$left top=$top w=$w h=$h (bmp=${bmp.width}x${bmp.height})")

        val cropped = try {
            val c = Bitmap.createBitmap(bmp, left, top, w, h)
            Log.d(TAG, "applyEdits: cropped=${c.width}x${c.height}")
            c
        } catch (e: Exception) {
            Log.e(TAG, "applyEdits: createBitmap failed: $e – using full bitmap")
            bmp
        }

        val outFile = File(requireContext().cacheDir, "edited_${System.currentTimeMillis()}.jpg")
        val compressOk = outFile.outputStream().use { out ->
            cropped.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        val fileSize = outFile.length()
        Log.d(TAG, "applyEdits: compress=$compressOk fileSize=$fileSize path=${outFile.absolutePath}")
        if (!compressOk || fileSize == 0L) {
            Log.e(TAG, "applyEdits: COMPRESS FAILED or zero-byte file! compressOk=$compressOk fileSize=$fileSize")
        }
        if (cropped != bmp) cropped.recycle()

        Log.d(TAG, "applyEdits: calling setPendingEditedPhotoPath → ${outFile.absolutePath}")
        sharedViewModel.setPendingEditedPhotoPath(outFile.absolutePath)
        Log.d(TAG, "applyEdits: navigating up")
        findNavController().navigateUp()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        currentBitmap?.recycle()
        currentBitmap = null
        _binding = null
    }

    companion object {
        private const val TAG = "PhotoEditorFrag"
        const val ARG_IMAGE_PATH = "editor_image_path"
        const val REQUEST_KEY = "photo_editor_result"
        const val RESULT_IMAGE_PATH = "edited_image_path"

        fun loadAndCorrectOrientation(path: String): Bitmap? {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            if (opts.outWidth <= 0) return null

            val maxDim = 1920
            val scale = maxOf(opts.outWidth, opts.outHeight).toFloat() / maxDim
            opts.inSampleSize = if (scale > 1f) scale.toInt() else 1
            opts.inJustDecodeBounds = false

            var bmp = BitmapFactory.decodeFile(path, opts) ?: return null

            val degrees = try {
                when (
                    ExifInterface(path).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                    )
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } catch (e: Exception) {
                0f
            }

            if (degrees != 0f) {
                val m = Matrix().apply { postRotate(degrees) }
                val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                if (rotated != bmp) bmp.recycle()
                bmp = rotated
            }
            return bmp
        }
    }
}
