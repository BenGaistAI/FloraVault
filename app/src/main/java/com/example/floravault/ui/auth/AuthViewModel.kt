package com.example.floravault.ui.auth

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest

sealed class AuthEvent {
    object Success : AuthEvent()
    data class Error(val message: String) : AuthEvent()
}

class AuthViewModel : ViewModel() {

    private val auth = FirebaseAuth.getInstance()

    private val _currentUser = MutableLiveData<FirebaseUser?>(auth.currentUser)
    val currentUser: LiveData<FirebaseUser?> = _currentUser

    private val _authEvent = MutableLiveData<AuthEvent?>()
    val authEvent: LiveData<AuthEvent?> = _authEvent

    private val _loading = MutableLiveData(false)
    val loading: LiveData<Boolean> = _loading

    fun signInWithEmail(email: String, password: String) {
        _loading.value = true
        auth.signInWithEmailAndPassword(email, password)
            .addOnSuccessListener {
                _loading.value = false
                _currentUser.value = auth.currentUser
                _authEvent.value = AuthEvent.Success
            }
            .addOnFailureListener { e ->
                _loading.value = false
                _authEvent.value = AuthEvent.Error(friendlySignInError(e))
            }
    }

    fun registerWithEmail(name: String, email: String, password: String) {
        _loading.value = true
        auth.createUserWithEmailAndPassword(email, password)
            .addOnSuccessListener { result ->
                result.user?.updateProfile(
                    UserProfileChangeRequest.Builder().setDisplayName(name).build()
                )
                _loading.value = false
                _currentUser.value = auth.currentUser
                _authEvent.value = AuthEvent.Success
            }
            .addOnFailureListener { e ->
                _loading.value = false
                _authEvent.value = AuthEvent.Error(friendlyRegisterError(e))
            }
    }

    private fun friendlySignInError(e: Exception): String = when ((e as? FirebaseAuthException)?.errorCode) {
        "ERROR_INVALID_CREDENTIAL",
        "ERROR_WRONG_PASSWORD"      -> "Incorrect email or password. If you signed up with Google, tap 'Continue with Google'."
        "ERROR_USER_NOT_FOUND"      -> "No account found with this email. Please register first, or use Google Sign-In."
        "ERROR_USER_DISABLED"       -> "This account has been disabled. Please contact support."
        "ERROR_TOO_MANY_REQUESTS"   -> "Too many failed attempts. Please try again later."
        "ERROR_INVALID_EMAIL"       -> "Please enter a valid email address."
        else                        -> e.message ?: "Sign in failed. Please try again."
    }

    private fun friendlyRegisterError(e: Exception): String = when ((e as? FirebaseAuthException)?.errorCode) {
        "ERROR_EMAIL_ALREADY_IN_USE" -> "An account already exists with this email. Try signing in, or use 'Continue with Google'."
        "ERROR_INVALID_EMAIL"        -> "Please enter a valid email address."
        "ERROR_WEAK_PASSWORD"        -> "Password is too weak. Use at least 6 characters."
        "ERROR_OPERATION_NOT_ALLOWED" -> "Email/password sign-in is not enabled. Please contact support."
        else                         -> e.message ?: "Registration failed. Please try again."
    }

    fun signInWithGoogle(idToken: String) {
        _loading.value = true
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        auth.signInWithCredential(credential)
            .addOnSuccessListener {
                _loading.value = false
                _currentUser.value = auth.currentUser
                _authEvent.value = AuthEvent.Success
            }
            .addOnFailureListener { e ->
                _loading.value = false
                _authEvent.value = AuthEvent.Error(e.message ?: "Google sign-in failed")
            }
    }

    fun signOut() {
        auth.signOut()
        _currentUser.value = null
    }

    fun clearAuthEvent() {
        _authEvent.value = null
    }
}
