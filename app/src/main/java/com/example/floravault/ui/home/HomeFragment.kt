package com.example.floravault.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.GridLayoutManager
import com.example.floravault.R
import com.example.floravault.databinding.FragmentHomeBinding

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private val viewModel: HomeViewModel by activityViewModels()

    private val adapter = PlantAdapter { plant ->
        val bundle = Bundle().apply { putInt("plantId", plant.id) }
        findNavController().navigate(R.id.action_home_to_plant_profile, bundle)
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.recyclerView.layoutManager = GridLayoutManager(requireContext(), 2)
        binding.recyclerView.adapter = adapter

        viewModel.allPlants.observe(viewLifecycleOwner) { plants ->
            adapter.submitList(plants)
            val isEmpty = plants.isEmpty()
            binding.emptyState.isVisible = isEmpty
            binding.recyclerView.isVisible = !isEmpty
        }

        binding.fabAddPlant.setOnClickListener {
            findNavController().navigate(R.id.action_home_to_add_plant)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
