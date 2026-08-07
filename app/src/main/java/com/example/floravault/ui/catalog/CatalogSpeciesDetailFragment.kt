package com.example.floravault.ui.catalog

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import com.bumptech.glide.Glide
import com.example.floravault.R
import com.example.floravault.data.local.CatalogPhoto
import com.example.floravault.data.local.CatalogSpecies
import com.example.floravault.databinding.FragmentCatalogSpeciesDetailBinding
import com.example.floravault.ui.TabViewModel
import com.example.floravault.ui.home.HomeViewModel
import com.example.floravault.ui.plant.FullScreenPhotoDialogFragment
import com.example.floravault.ui.settings.PrivacySettings
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CatalogSpeciesDetailFragment : Fragment() {

    private var _binding: FragmentCatalogSpeciesDetailBinding? = null
    private val binding get() = _binding!!

    private val homeViewModel: HomeViewModel by activityViewModels()
    private val tabViewModel: TabViewModel by activityViewModels()

    private val viewModel: CatalogSpeciesDetailViewModel by viewModels {
        val speciesId = arguments?.getLong(ARG_SPECIES_ID, -1L) ?: -1L
        CatalogSpeciesDetailViewModel.Factory(requireActivity().application, homeViewModel.catalogRepository, speciesId)
    }

    private val photoAdapter = CatalogPhotoAdapter(
        onPhotoClick = { photo ->
            FullScreenPhotoDialogFragment.newInstance(photo.photoUri)
                .show(childFragmentManager, FullScreenPhotoDialogFragment.TAG)
        },
        onPhotoLongPress = { photo -> showPhotoOptionsSheet(photo) }
    )

    private var cameraImageUri: Uri? = null
    private var hasLoadedOnce = false
    private val dateFormat = SimpleDateFormat("d MMM yyyy", Locale.US)

    private val galleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri -> uri?.let { viewModel.addPhoto(it.toString()) } }

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success -> if (success) cameraImageUri?.let { viewModel.addPhoto(it.toString()) } }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCamera()
        else Snackbar.make(binding.root, "Camera permission required", Snackbar.LENGTH_SHORT).show()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCatalogSpeciesDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.rvPhotos.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.rvPhotos.adapter = photoAdapter

        setupToolbar()
        setupObservers()

        binding.btnAddPhoto.setOnClickListener { showAddPhotoChooser() }
        binding.btnAddPhotoEmpty.setOnClickListener { showAddPhotoChooser() }
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        val deleteItem = binding.toolbar.menu.findItem(R.id.action_delete_species)
        deleteItem?.title = SpannableString(deleteItem.title).apply {
            setSpan(ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.red_500)), 0, length, 0)
        }

        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_delete_species -> { confirmDeleteSpecies(); true }
                else -> false
            }
        }
    }

    private fun setupObservers() {
        viewModel.species.observe(viewLifecycleOwner) { species ->
            if (species == null) {
                if (hasLoadedOnce) {
                    Snackbar.make(binding.root, "Species removed from catalog", Snackbar.LENGTH_SHORT).show()
                }
                findNavController().navigateUp()
                return@observe
            }
            hasLoadedOnce = true
            bindSpecies(species)
        }

        viewModel.photos.observe(viewLifecycleOwner) { photos ->
            photoAdapter.submitList(photos)
            binding.tvPhotosTitle.text = "My Photos (${photos.size}) 📸"
            binding.rvPhotos.isVisible = photos.isNotEmpty()
            binding.emptyPhotosState.isVisible = photos.isEmpty()
        }
    }

    private fun bindSpecies(species: CatalogSpecies) {
        binding.tvHeroScientificName.text = species.scientificName
        binding.tvHeroCommonName.text = species.commonName.ifBlank { "No common name" }
        binding.tvHeroCommonName.isVisible = species.commonName.isNotBlank()

        if (species.profilePhotoUri.isNotBlank()) {
            val source: Any = if (species.profilePhotoUri.startsWith("/")) {
                File(species.profilePhotoUri)
            } else {
                Uri.parse(species.profilePhotoUri)
            }
            Glide.with(this)
                .load(source)
                .centerCrop()
                .placeholder(R.drawable.ic_leaf_placeholder)
                .into(binding.ivHeroPhoto)
        } else {
            binding.ivHeroPhoto.setImageResource(R.drawable.ic_leaf_placeholder)
        }

        binding.tvInfoCommonName.text = "🌿 Common Name: ${species.commonName.ifBlank { "Unknown" }}"
        binding.tvInfoScientificName.text = "🔬 Scientific Name: ${species.scientificName}"
        binding.tvInfoFamily.text = "🌳 Family: ${species.familyName.ifBlank { "Unknown" }}"
        binding.tvInfoGenus.text = "🌱 Genus: ${species.genusName.ifBlank { "Unknown" }}"
        binding.tvInfoDateIdentified.isVisible = PrivacySettings.showDatesInCatalog(requireContext())
        binding.tvInfoDateIdentified.text =
            "📅 First Identified: ${dateFormat.format(Date(species.dateFirstIdentified))}"
        binding.tvInfoLocation.isVisible = PrivacySettings.showLocationInCatalog(requireContext())
        binding.tvInfoLocation.text =
            "📍 First Location: ${species.locationName?.takeIf { it.isNotBlank() } ?: "Location not recorded"}"

        if (species.inGarden) {
            binding.tvInfoInGarden.text = "🌿 In Your Garden: Yes — tap to view"
            binding.tvInfoInGarden.setOnClickListener {
                tabViewModel.setTab(1)
                findNavController().popBackStack(R.id.mainPagerFragment, false)
            }
        } else {
            binding.tvInfoInGarden.text = "🌿 In Your Garden: No"
            binding.tvInfoInGarden.setOnClickListener(null)
            binding.tvInfoInGarden.isClickable = false
        }
    }

    // ── Delete species ───────────────────────────────────────────────────────

    private fun confirmDeleteSpecies() {
        val species = viewModel.species.value ?: return
        val label = species.commonName.ifBlank { species.scientificName }
        val photoCount = viewModel.photos.value?.size ?: species.photoCount
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Delete $label from your catalog?")
            .setMessage("This will remove all $photoCount photos. This cannot be undone.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ -> viewModel.deleteSpecies() }
            .show()
    }

    // ── Photo options bottom sheet ───────────────────────────────────────────

    private fun showPhotoOptionsSheet(photo: CatalogPhoto) {
        val sheet = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_sheet_catalog_photo_options, null)
        sheet.setContentView(view)

        val rowSetProfile = view.findViewById<android.widget.TextView>(R.id.rowSetProfile)
        val rowDateInfo = view.findViewById<android.widget.TextView>(R.id.rowDateInfo)
        val rowLocationInfo = view.findViewById<android.widget.TextView>(R.id.rowLocationInfo)
        val rowDelete = view.findViewById<android.widget.TextView>(R.id.rowDelete)

        rowDateInfo.text = "📅 ${dateFormat.format(Date(photo.dateTaken))}"
        rowLocationInfo.isVisible = !photo.locationName.isNullOrBlank()
        rowLocationInfo.text = "📍 ${photo.locationName}"

        if (photo.isProfilePhoto) {
            rowSetProfile.isEnabled = false
            rowSetProfile.alpha = 0.5f
        } else {
            rowSetProfile.setOnClickListener {
                viewModel.setProfilePhoto(photo)
                sheet.dismiss()
            }
        }

        rowDelete.setOnClickListener {
            sheet.dismiss()
            confirmDeletePhoto(photo)
        }

        sheet.show()
    }

    private fun confirmDeletePhoto(photo: CatalogPhoto) {
        val isOnlyPhoto = (viewModel.photos.value?.size ?: 0) <= 1
        val message = if (isOnlyPhoto) {
            "Delete this photo? This will also delete the species from your catalog."
        } else {
            "Delete this photo?"
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Delete Photo")
            .setMessage(message)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ -> viewModel.deletePhoto(photo) }
            .show()
    }

    // ── Add photo ─────────────────────────────────────────────────────────────

    private fun showAddPhotoChooser() {
        val options = arrayOf("Take Photo", "Choose from Gallery")
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Add Photo")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> checkCameraPermissionAndLaunch()
                    1 -> galleryLauncher.launch("image/*")
                }
            }.show()
    }

    private fun checkCameraPermissionAndLaunch() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            launchCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun launchCamera() {
        val photoFile = createImageFile() ?: return
        cameraImageUri = FileProvider.getUriForFile(
            requireContext(), "${requireContext().packageName}.provider", photoFile
        )
        cameraLauncher.launch(cameraImageUri)
    }

    private fun createImageFile(): File? = try {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        File.createTempFile(
            "CATALOG_${ts}_", ".jpg", requireContext().getExternalFilesDir(Environment.DIRECTORY_PICTURES)
        )
    } catch (_: IOException) { null }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_SPECIES_ID = "speciesId"
    }
}
