package com.example.floravault.ui.marketplace

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.floravault.data.local.CachedStore
import com.example.floravault.databinding.FragmentStoreResultsBinding
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class StoreResultsFragment : Fragment() {

    private var _binding: FragmentStoreResultsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: StoreResultsViewModel by viewModels()
    private lateinit var adapter: StoreResultsAdapter
    private var googleMap: GoogleMap? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStoreResultsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.mapView.onCreate(savedInstanceState)

        val searchTerm = arguments?.getString("searchTerm").orEmpty()
        val storesJson = arguments?.getString("storesJson") ?: "[]"
        val latitude = arguments?.getFloat("latitude", 0f)?.toDouble() ?: 0.0
        val longitude = arguments?.getFloat("longitude", 0f)?.toDouble() ?: 0.0

        val stores: List<CachedStore> = try {
            val type = object : TypeToken<List<CachedStore>>() {}.type
            Gson().fromJson(storesJson, type)
        } catch (_: Exception) {
            emptyList()
        }
        viewModel.setStores(stores, latitude, longitude)

        binding.toolbar.subtitle = "Results for \"$searchTerm\""
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        setupList()
        setupSortChips()
        setupMap(latitude, longitude)
        observeViewModel()
    }

    private fun setupList() {
        adapter = StoreResultsAdapter(
            distanceKmFor = { viewModel.distanceKmFor(it) },
            onCallClick = { store ->
                store.phoneNumber?.let { startActivity(Intent(Intent.ACTION_DIAL, "tel:$it".toUri())) }
            },
            onWebsiteClick = { store ->
                store.website?.let { startActivity(Intent(Intent.ACTION_VIEW, it.toUri())) }
            },
            onDirectionsClick = { store -> openDirections(store) },
            onNeedsDetails = { store -> viewModel.loadMissingDetails(store) }
        )
        binding.recyclerStores.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerStores.adapter = adapter
    }

    private fun openDirections(store: CachedStore) {
        val navIntent = Intent(
            Intent.ACTION_VIEW,
            "google.navigation:q=${store.latitude},${store.longitude}".toUri()
        ).apply { setPackage("com.google.android.apps.maps") }

        if (navIntent.resolveActivity(requireContext().packageManager) != null) {
            startActivity(navIntent)
        } else {
            val webUri = "https://maps.google.com/?daddr=${store.latitude},${store.longitude}".toUri()
            startActivity(Intent(Intent.ACTION_VIEW, webUri))
        }
    }

    private fun setupSortChips() {
        binding.chipSortNearest.setOnClickListener { viewModel.sortBy(SortOrder.NEAREST) }
        binding.chipSortRating.setOnClickListener { viewModel.sortBy(SortOrder.HIGHEST_RATED) }
        binding.chipSortOpenNow.setOnClickListener { viewModel.sortBy(SortOrder.OPEN_NOW) }
    }

    private fun setupMap(latitude: Double, longitude: Double) {
        binding.mapView.getMapAsync { map ->
            googleMap = map
            map.uiSettings.isMapToolbarEnabled = false
            if (latitude != 0.0 || longitude != 0.0) {
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(latitude, longitude), 12f))
            }
            renderMarkers(viewModel.stores.value.orEmpty())
            map.setOnMarkerClickListener { marker ->
                val placeId = marker.tag as? String
                val index = placeId?.let { adapter.indexOfPlaceId(it) } ?: -1
                if (index >= 0) binding.recyclerStores.smoothScrollToPosition(index)
                true
            }
        }
    }

    private fun renderMarkers(stores: List<CachedStore>) {
        val map = googleMap ?: return
        map.clear()
        stores.forEach { store ->
            if (store.latitude == 0.0 && store.longitude == 0.0) return@forEach
            val marker = map.addMarker(
                MarkerOptions()
                    .position(LatLng(store.latitude, store.longitude))
                    .title(store.name)
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN))
            )
            marker?.tag = store.placeId
        }
    }

    private fun observeViewModel() {
        viewModel.stores.observe(viewLifecycleOwner) { stores ->
            adapter.submitList(stores)
            binding.tvResultsCount.text = "${stores.size} store${if (stores.size == 1) "" else "s"} found within 10km"
            val hasResults = stores.isNotEmpty()
            binding.recyclerStores.isVisible = hasResults
            binding.layoutEmptyState.isVisible = !hasResults
            renderMarkers(stores)
        }

        binding.btnSearchAgain.setOnClickListener { findNavController().navigateUp() }
    }

    override fun onStart() {
        super.onStart()
        binding.mapView.onStart()
    }

    override fun onResume() {
        super.onResume()
        binding.mapView.onResume()
    }

    override fun onPause() {
        _binding?.mapView?.onPause()
        super.onPause()
    }

    override fun onStop() {
        _binding?.mapView?.onStop()
        super.onStop()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        _binding?.mapView?.onLowMemory()
    }

    override fun onDestroyView() {
        binding.mapView.onDestroy()
        googleMap = null
        super.onDestroyView()
        _binding = null
    }
}
