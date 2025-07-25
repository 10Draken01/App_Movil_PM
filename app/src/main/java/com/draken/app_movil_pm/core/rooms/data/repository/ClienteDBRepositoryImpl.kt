// ✅ CORREGIDO - ClienteDBRepositoryImpl.kt
package com.draken.app_movil_pm.core.rooms.data.repository

import com.draken.app_movil_pm.core.rooms.data.service.ClientesAppDatabase
import com.draken.app_movil_pm.core.rooms.domain.model.ClienteEntitie
import com.draken.app_movil_pm.core.rooms.domain.repository.ClienteDBRepository
import kotlinx.coroutines.flow.Flow

class ClienteDBRepositoryImpl(
    private val database: ClientesAppDatabase
): ClienteDBRepository {

    override fun getClientesPage(limit: Int, offset: Int): Flow<List<ClienteEntitie>> {
        return database.clienteDao().getClientesPage(limit = limit, offset = offset)
    }

    // ✅ CORREGIDO: Removido suspend
    override fun getAllClientes(): Flow<List<ClienteEntitie>> {
        return database.clienteDao().getAllClientes()
    }

    override suspend fun getClienteByClaveCliente(claveCliente: String): ClienteEntitie? {
        return database.clienteDao().getClienteByClaveCliente(claveCliente = claveCliente)
    }

    override suspend fun insertCliente(cliente: ClienteEntitie): Boolean {
        return try {
            val response = database.clienteDao().insertCliente(cliente = cliente)
            response > 0
        } catch (e: Exception) {
            android.util.Log.e("ClienteDBRepo", "Error insertando cliente", e)
            false
        }
    }

    override suspend fun updateCliente(cliente: ClienteEntitie): Boolean {
        return try {
            val response = database.clienteDao().updateCliente(
                claveCliente = cliente.claveCliente,
                nombre = cliente.nombre,
                celular = cliente.celular,
                email = cliente.email,
                characterIcon = cliente.characterIcon
            )
            response > 0
        } catch (e: Exception) {
            android.util.Log.e("ClienteDBRepo", "Error actualizando cliente", e)
            false
        }
    }

    override suspend fun deleteClienteByCliente(claveCliente: String): Boolean {
        return try {
            val response = database.clienteDao().deleteClienteByClaveCliente(claveCliente = claveCliente)
            response > 0
        } catch (e: Exception) {
            android.util.Log.e("ClienteDBRepo", "Error eliminando cliente", e)
            false
        }
    }

    override suspend fun getClienteCount(): Int {
        return try {
            database.clienteDao().getClienteCount()
        } catch (e: Exception) {
            android.util.Log.e("ClienteDBRepo", "Error contando clientes", e)
            0
        }
    }
}