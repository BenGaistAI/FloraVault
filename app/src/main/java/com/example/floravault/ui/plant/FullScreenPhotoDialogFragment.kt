package com.example.floravault.ui.plant

import android.net.Uri
import android.os.Bundle
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.example.floravault.databinding.FragmentFullscreenPhotoBinding
import java.io.File

class FullScreenPhotoDialogFragment : DialogFragment() {

    private var _binding: FragmentFullscreenPhotoBinding? = null
    private val binding get() = _binding!!

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NO_FRAME, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFullscreenPhotoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val uri = requireArguments().getString(ARG_URI) ?: ""

        if (uri.startsWith("content://")) {
            Glide.with(this).load(Uri.parse(uri)).into(binding.ivFullScreen)
        } else {
            Glide.with(this)
                .load(File(uri))
                .skipMemoryCache(true)
                .diskCacheStrategy(DiskCacheStrategy.NONE)
                .into(binding.ivFullScreen)
        }

        val gestureDetector = GestureDetector(requireContext(),
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    dismiss()
                    return true
                }
            })
        binding.ivFullScreen.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            true
        }

        binding.btnCloseFullscreen.setOnClickListener { dismiss() }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_URI = "uri"
        const val TAG = "FullScreenPhoto"

        fun newInstance(uri: String) = FullScreenPhotoDialogFragment().apply {
            arguments = Bundle().apply { putString(ARG_URI, uri) }
        }
    }
}
