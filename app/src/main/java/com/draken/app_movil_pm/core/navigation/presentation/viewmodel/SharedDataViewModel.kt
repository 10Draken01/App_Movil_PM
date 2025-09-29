package com.draken.app_movil_pm.core.navigation.presentation.viewmodel

import android.app.Activity
import android.view.WindowManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import com.draken.app_movil_pm.core.connectivity_monitor.domain.ConnectivityMonitorRepository
import com.draken.app_movil_pm.core.domain.model.Cliente
import com.draken.app_movil_pm.core.navigation.data.NavigationRoutes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

class SharedDataViewModel(
    private val connectivityMonitorRepository: ConnectivityMonitorRepository
) : ViewModel() {
    private val _navController = MutableStateFlow<NavHostController?>(null)
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
    private val _selectedCliente = MutableStateFlow<Cliente?>(null)
    val selectedCliente: StateFlow<Cliente?> = _selectedCliente.asStateFlow()
    private val _navigationRoutes = MutableStateFlow<NavigationRoutes>(NavigationRoutes)
    val navigationRoutes: StateFlow<NavigationRoutes> = _navigationRoutes.asStateFlow()
    private val _screenshotProtectedScreens = MutableStateFlow<Set<String>>(emptySet())
    private var currentActivity: Activity? = null

    fun setActivity(activity: Activity) {
        currentActivity = activity
    }

    fun enableScreenshotProtection(screenId: String) {
        _screenshotProtectedScreens.value = _screenshotProtectedScreens.value + screenId
        updateScreenshotProtection()
    }

    fun disableScreenshotProtection(screenId: String) {
        _screenshotProtectedScreens.value = _screenshotProtectedScreens.value - screenId
        updateScreenshotProtection()
    }

    private fun updateScreenshotProtection() {
        currentActivity?.window?.let { window ->
            if (_screenshotProtectedScreens.value.isNotEmpty()) {
                // Al menos una pantalla protegida activa
                window.setFlags(
                    WindowManager.LayoutParams.FLAG_SECURE,
                    WindowManager.LayoutParams.FLAG_SECURE
                )
            } else {
                // Ninguna pantalla protegida activa
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
    init{
        // Estado inicial
        _isConnected.value = connectivityMonitorRepository.isCurrentlyConnected()
        viewModelScope.launch {
            connectivityMonitorRepository.observeConnectivity().collect { isConnected ->
                _isConnected.value = isConnected
                if (isConnected) {
                    _navController.value?.navigate(NavigationRoutes.LOGIN)
                } else {
                    _navController.value?.navigate(NavigationRoutes.CLIENTES)
                }
            }
        }
    }
    fun setSelectedCliente(cliente: Cliente) {
        _selectedCliente.value = cliente
    }

    fun clearSelectedCliente() {
        _selectedCliente.value = null
    }

    fun setNavController(navController: NavHostController){
        _navController.value = navController
    }
}