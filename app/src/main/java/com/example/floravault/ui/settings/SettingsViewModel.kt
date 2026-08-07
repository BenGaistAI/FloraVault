package com.example.floravault.ui.settings

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.map
import androidx.lifecycle.switchMap
import androidx.lifecycle.viewModelScope
import com.example.floravault.data.local.PlantDatabase
import com.example.floravault.data.repository.CatalogRepository
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

sealed class SettingsEvent {
    data class Success(val message: String) : SettingsEvent()
    data class Error(val message: String) : SettingsEvent()
    object NavigateToLogin : SettingsEvent()
}

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val auth = FirebaseAuth.getInstance()
    private val dbRef = FirebaseDatabase.getInstance().reference
    private val dao = PlantDatabase.getInstance(application).plantDao()
    private val catalogRepository = CatalogRepository(PlantDatabase.getInstance(application).catalogDao())
    private val prefs = application.getSharedPreferences("floravault_prefs", android.content.Context.MODE_PRIVATE)

    // Returns a prefs key namespaced to the current user so accounts never share data.
    private fun prefKey(uid: String, field: String) = "${uid}_$field"

    private val _displayName = MutableLiveData<String>()
    val displayName: LiveData<String> = _displayName

    private val _email = MutableLiveData<String>()
    val email: LiveData<String> = _email

    private val _photoUrl = MutableLiveData<String?>()
    val photoUrl: LiveData<String?> = _photoUrl

    private val _isEmailUser = MutableLiveData<Boolean>()
    val isEmailUser: LiveData<Boolean> = _isEmailUser

    private val _nickname = MutableLiveData<String>()
    val nickname: LiveData<String> = _nickname

    private val _favoritePlantType = MutableLiveData<String>()
    val favoritePlantType: LiveData<String> = _favoritePlantType

    private val _currentUid = MutableLiveData<String?>(auth.currentUser?.uid)

    // Plant count is scoped to the current user via switchMap so it resets on account switch.
    val plantCount: LiveData<Int> = _currentUid.switchMap { uid ->
        if (uid != null) dao.getAllPlants(uid).map { it.size }
        else MutableLiveData<Int>(0)
    }

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _event = MutableLiveData<SettingsEvent?>()
    val event: LiveData<SettingsEvent?> = _event

    fun clearEvent() { _event.value = null }

    init {
        refreshUserInfo()
        loadProfile()
    }

    // Profile photo is stored per-UID so swapping accounts never shows the wrong photo.
    private fun profilePhotoFile(uid: String) =
        File(getApplication<Application>().filesDir, "profile_photo_$uid.jpg")

    fun refreshUserInfo() {
        val user = auth.currentUser ?: return
        _displayName.value = user.displayName.orEmpty()
        _email.value = user.email.orEmpty()
        val localFile = profilePhotoFile(user.uid)
        _photoUrl.value = if (localFile.exists()) localFile.absolutePath
                          else user.photoUrl?.toString()
        _isEmailUser.value = user.providerData.any { it.providerId == "password" }
    }

    fun updateProfilePhoto(uri: Uri) {
        val uid = auth.currentUser?.uid ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                getApplication<Application>().contentResolver
                    .openInputStream(uri)?.use { input ->
                        profilePhotoFile(uid).outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                _photoUrl.postValue(profilePhotoFile(uid).absolutePath)
            } catch (e: Exception) {
                _event.postValue(SettingsEvent.Error("Failed to save photo: ${e.message}"))
            }
        }
    }

    private fun profileRef(uid: String) = dbRef.child("users").child(uid).child("profile")

    // Profile fields are stored in UID-scoped SharedPreferences for instant, offline-safe
    // display. Firebase is fetched afterwards to pick up changes from other devices and
    // keep both stores in sync. Firebase.get() alone is unreliable between sessions because
    // it does not read from the local disk cache after an app restart.
    private fun loadProfile() {
        val uid = auth.currentUser?.uid ?: run {
            _nickname.value = ""
            _favoritePlantType.value = ""
            return
        }
        // Show local data immediately — no loading flash for the user.
        _nickname.value = prefs.getString(prefKey(uid, "nickname"), "").orEmpty()
        _favoritePlantType.value = prefs.getString(prefKey(uid, "favoritePlantType"), "").orEmpty()

        // Fetch from Firebase to pick up edits from other devices.
        profileRef(uid).get()
            .addOnSuccessListener { snapshot ->
                snapshot.child("nickname").getValue(String::class.java)
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { remote ->
                        _nickname.postValue(remote)
                        prefs.edit().putString(prefKey(uid, "nickname"), remote).apply()
                    }
                snapshot.child("favoritePlantType").getValue(String::class.java)
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { remote ->
                        _favoritePlantType.postValue(remote)
                        prefs.edit().putString(prefKey(uid, "favoritePlantType"), remote).apply()
                    }
            }
    }

    fun updateNickname(nickname: String) {
        val uid = auth.currentUser?.uid ?: return
        prefs.edit().putString(prefKey(uid, "nickname"), nickname).apply()
        _nickname.value = nickname
        _event.value = SettingsEvent.Success("Nickname updated!")
        profileRef(uid).child("nickname").setValue(nickname)
    }

    fun updateFavoritePlantType(plantType: String) {
        val uid = auth.currentUser?.uid ?: return
        prefs.edit().putString(prefKey(uid, "favoritePlantType"), plantType).apply()
        _favoritePlantType.value = plantType
        _event.value = SettingsEvent.Success("Favorite plant type saved!")
        profileRef(uid).child("favoritePlantType").setValue(plantType)
    }

    fun updateDisplayName(newName: String) {
        val user = auth.currentUser ?: return
        _isLoading.value = true
        val updates = UserProfileChangeRequest.Builder().setDisplayName(newName).build()
        user.updateProfile(updates)
            .addOnSuccessListener {
                _displayName.postValue(newName)
                _isLoading.postValue(false)
                _event.postValue(SettingsEvent.Success("Display name updated!"))
            }
            .addOnFailureListener { e ->
                _isLoading.postValue(false)
                _event.postValue(SettingsEvent.Error(e.message ?: "Failed to update name"))
            }
    }

    fun updatePassword(currentPassword: String, newPassword: String) {
        val user = auth.currentUser ?: return
        val email = user.email ?: return
        _isLoading.value = true
        user.reauthenticate(EmailAuthProvider.getCredential(email, currentPassword))
            .addOnSuccessListener {
                user.updatePassword(newPassword)
                    .addOnSuccessListener {
                        _isLoading.postValue(false)
                        _event.postValue(SettingsEvent.Success("Password updated!"))
                    }
                    .addOnFailureListener { e ->
                        _isLoading.postValue(false)
                        _event.postValue(SettingsEvent.Error(e.message ?: "Failed to update password"))
                    }
            }
            .addOnFailureListener {
                _isLoading.postValue(false)
                _event.postValue(SettingsEvent.Error("Current password is incorrect"))
            }
    }

    fun updateEmail(newEmail: String, currentPassword: String) {
        val user = auth.currentUser ?: return
        val currentEmail = user.email ?: return
        _isLoading.value = true
        user.reauthenticate(EmailAuthProvider.getCredential(currentEmail, currentPassword))
            .addOnSuccessListener {
                user.verifyBeforeUpdateEmail(newEmail)
                    .addOnSuccessListener {
                        _isLoading.postValue(false)
                        _event.postValue(
                            SettingsEvent.Success("Verification email sent to $newEmail. Check your inbox.")
                        )
                    }
                    .addOnFailureListener { e ->
                        _isLoading.postValue(false)
                        _event.postValue(SettingsEvent.Error(e.message ?: "Failed to update email"))
                    }
            }
            .addOnFailureListener {
                _isLoading.postValue(false)
                _event.postValue(SettingsEvent.Error("Current password is incorrect"))
            }
    }

    fun signOut() {
        // Clear in-memory state only — Room plants are kept on-device so they are
        // immediately visible when the user signs back in (before Firebase sync completes).
        // Account isolation is enforced by userId-scoped queries, not by deleting rows.
        // The Catalog is the exception: it is explicitly cleared from Room on sign-out.
        val uid = auth.currentUser?.uid
        _nickname.value = ""
        _favoritePlantType.value = ""
        _displayName.value = ""
        _email.value = ""
        _photoUrl.value = null
        _currentUid.value = null
        if (uid != null) {
            viewModelScope.launch(Dispatchers.IO) { catalogRepository.clearCatalogForUser(uid) }
        }
        GoogleSignIn.getClient(
            getApplication(),
            GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build()
        ).signOut()
        auth.signOut()
        _event.value = SettingsEvent.NavigateToLogin
    }

    fun deleteAccount() {
        val user = auth.currentUser ?: return
        val uid = user.uid
        _isLoading.value = true
        dbRef.child("users").child(uid).removeValue().addOnCompleteListener {
            viewModelScope.launch(Dispatchers.IO) {
                dao.deleteAllPlantsForUser(uid)
                catalogRepository.clearCatalogForUser(uid)
            }
            user.delete()
                .addOnSuccessListener {
                    GoogleSignIn.getClient(
                        getApplication(),
                        GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build()
                    ).signOut()
                    auth.signOut()
                    _isLoading.postValue(false)
                    _event.postValue(SettingsEvent.NavigateToLogin)
                }
                .addOnFailureListener { e ->
                    _isLoading.postValue(false)
                    _event.postValue(
                        if (e is FirebaseAuthRecentLoginRequiredException)
                            SettingsEvent.Error("Please sign out and sign in again before deleting your account.")
                        else
                            SettingsEvent.Error(e.message ?: "Failed to delete account")
                    )
                }
        }
    }
}
