// ✅ CORREGIDO - GetAllLocalClientesPageUseCase.kt
package com.draken.app_movil_pm.core.rooms.domain.usecase

import android.util.Log
import com.draken.app_movil_pm.core.rooms.domain.model.ResponseRooms
import com.draken.app_movil_pm.core.rooms.domain.repository.ClienteDBRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.onEach

class GetAllLocalClientesPageUseCase(
    private val reposiClienteDBRepository: ClienteDBRepository
) {
    companion object {
        private const val TAG = "GetAllLocalClientesUseCase"
    }

    // ✅ CORREGIDO: operator fun (no suspend) que devuelve Flow<ResponseRooms>
    operator fun invoke(): Flow<ResponseRooms> {
        Log.d(TAG, "🚀 Iniciando GetAllLocalClientesPageUseCase")

        return reposiClienteDBRepository.getAllClientes()
            .onStart {
                Log.d(TAG, "📡 Iniciando flujo de datos desde Repository")
            }
            .onEach { clientesList ->
                Log.d(TAG, "📊 Recibidos ${clientesList.size} clientes desde Repository")
                clientesList.forEachIndexed { index, cliente ->
                    Log.d(TAG, "  [$index] Cliente: ${cliente.claveCliente} - ${cliente.queryType}")
                }
            }
            .map { clientesList ->
                when {
                    clientesList.isNotEmpty() -> {
                        Log.d(TAG, "✅ Transformando ${clientesList.size} clientes a ResponseRooms SUCCESS")
                        ResponseRooms(
                            data = clientesList,
                            message = "Clientes obtenidos correctamente",
                            isLoading = false
                        )
                    }
                    else -> {
                        Log.d(TAG, "⚠️ No se encontraron clientes en la base de datos")
                        ResponseRooms(
                            error = "No se encontraron clientes",
                            isLoading = false
                        )
                    }
                }
            }
            .catch { exception ->
                Log.e(TAG, "❌ Error en el flow: ${exception.message}", exception)
                emit(ResponseRooms(
                    error = "Error al obtener clientes: ${exception.message}",
                    isLoading = false
                ))
            }
    }
}