package com.example.floravault.ui.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.example.floravault.R
import com.example.floravault.databinding.FragmentLoginBinding
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.material.snackbar.Snackbar

class LoginFragment : Fragment() {

    private var _binding: FragmentLoginBinding? = null
    private val binding get() = _binding!!
    private val viewModel: AuthViewModel by activityViewModels()

    private val googleSignInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            val idToken = account.idToken
            if (idToken != null) {
                viewModel.signInWithGoogle(idToken)
            } else {
                showError("Google sign-in failed: missing token")
            }
        } catch (e: ApiException) {
            showError("Google sign-in failed (code ${e.statusCode})")
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLoginBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        observeViewModel()
        setupClickListeners()
    }

    private fun observeViewModel() {
        viewModel.loading.observe(viewLifecycleOwner) { isLoading ->
            binding.progressBar.isVisible = isLoading
            binding.btnSignIn.isEnabled = !isLoading
            binding.btnGoogleSignIn.isEnabled = !isLoading
        }
        viewModel.authEvent.observe(viewLifecycleOwner) { event ->
            event ?: return@observe
            viewModel.clearAuthEvent()
            when (event) {
                is AuthEvent.Success -> findNavController().navigate(R.id.action_login_to_home)
                is AuthEvent.Error -> showError(event.message)
            }
        }
    }

    private fun setupClickListeners() {
        binding.btnSignIn.setOnClickListener { attemptSignIn() }
        binding.btnGoogleSignIn.setOnClickListener { startGoogleSignIn() }
        binding.tvRegister.setOnClickListener {
            findNavController().navigate(R.id.action_login_to_register)
        }
    }

    private fun attemptSignIn() {
        val email = binding.etEmail.text?.toString()?.trim().orEmpty()
        val password = binding.etPassword.text?.toString().orEmpty()
        var valid = true

        if (email.isBlank()) {
            binding.tilEmail.error = "Email is required"
            valid = false
        } else {
            binding.tilEmail.error = null
        }

        if (password.isBlank()) {
            binding.tilPassword.error = "Password is required"
            valid = false
        } else {
            binding.tilPassword.error = null
        }

        if (valid) viewModel.signInWithEmail(email, password)
    }

    private fun startGoogleSignIn() {
        val webClientId = getString(R.string.default_web_client_id)
        if (webClientId.isBlank()) {
            showError("Google Sign-In is not configured yet. Enable it in Firebase Console → Authentication → Sign-in method.")
            return
        }
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .build()
        googleSignInLauncher.launch(GoogleSignIn.getClient(requireActivity(), gso).signInIntent)
    }

    private fun showError(message: String) {
        Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG).show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
