package com.example.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.auth.AuthRepository
import com.example.data.auth.AuthResult
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val showSplash: Boolean = true,
    val user: FirebaseUser? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
) {
    val displayName: String
        get() = user?.displayName?.takeIf { it.isNotBlank() }
            ?: user?.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
            ?: "Trader"

    val avatarInitial: String
        get() = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "X"
}

class AuthViewModel(application: Application) : AndroidViewModel(application) {

    private val authRepo = AuthRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(AuthUiState(user = authRepo.currentUser))
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            authRepo.observeAuthUser().collect { user ->
                _uiState.update { it.copy(user = user) }
            }
        }
        viewModelScope.launch {
            delay(2100L)
            _uiState.update { it.copy(showSplash = false) }
        }
    }

    fun trySilentSignIn(activityContext: Context) {
        if (_uiState.value.user != null) {
            viewModelScope.launch {
                _uiState.value.user?.let { authRepo.updatePresence(it, true) }
            }
            return
        }
        viewModelScope.launch {
            when (val res = authRepo.attemptSilentSignIn(activityContext)) {
                is AuthResult.Success -> _uiState.update { it.copy(user = res.user, errorMessage = null) }
                else -> Unit
            }
        }
    }

    fun signInWithGoogle(activityContext: Context) {
        if (_uiState.value.isLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = authRepo.signInWithGoogle(activityContext)) {
                is AuthResult.Success -> _uiState.update {
                    it.copy(user = res.user, isLoading = false, errorMessage = null)
                }
                is AuthResult.Cancelled -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = "Sign-in was cancelled. Tap Continue with Google to retry.")
                }
                is AuthResult.Failure -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = res.message)
                }
            }
        }
    }

    fun signOut(activityContext: Context) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            authRepo.signOut(activityContext)
            _uiState.update { it.copy(user = null, isLoading = false, errorMessage = null) }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
