// ✅ CORREGIDO - ConnectivityService.kt con debugging completo
package com.draken.app_movil_pm.core.connectivity_service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.draken.app_movil_pm.R
import com.draken.app_movil_pm.core.connectivity_monitor.data.ConnectivityMonitor
import com.draken.app_movil_pm.core.connectivity_monitor.domain.ConnectivityMonitorRepository
import com.draken.app_movil_pm.core.add_cliente_service.di.AddClienteModule
import com.draken.app_movil_pm.core.add_cliente_service.domain.usecase.AddClienteUseCase
import com.draken.app_movil_pm.core.di.LocalClientesModule
import com.draken.app_movil_pm.core.domain.model.CharacterIcon
import com.draken.app_movil_pm.core.domain.model.Cliente
import com.draken.app_movil_pm.core.domain.model.QueryType
import com.draken.app_movil_pm.core.rooms.domain.usecase.DeleteLocalClienteUseCase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class ConnectivityService : Service() {

    companion object {
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "connectivity_channel"
        private const val CHANNEL_NAME = "Estado de Conectividad"
        private const val TAG = "ConnectivityService"

        private const val MAX_RETRY_ATTEMPTS = 3
        private const val RETRY_DELAY_MS = 2000L
        private const val BATCH_SIZE = 3
        private const val BATCH_DELAY_MS = 1500L
    }

    private lateinit var connectivityMonitorRepository: ConnectivityMonitorRepository
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var isConnected = true
    private var isSyncInProgress = false

    private var totalClientsToSync = 0
    private var syncedCount = 0
    private var failedCount = 0

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "🟢 ConnectivityService.onCreate() - Iniciando servicio")

        try {
            connectivityMonitorRepository = ConnectivityMonitor(context = this)
            createNotificationChannel()
            startForeground(NOTIFICATION_ID, createNotification(true, "Iniciando monitoreo..."))

            // Verificar estado inicial de la base de datos
            checkInitialDatabaseState()

            monitorConnectivity()
            Log.d(TAG, "✅ Servicio iniciado correctamente")
        } catch (e: Exception) {
            Log.e(TAG, "❌ Error en onCreate", e)
        }
    }

    override fun onDestroy() {
        Log.d(TAG, "🔴 ConnectivityService.onDestroy() - Destruyendo servicio")
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "🔄 ConnectivityService.onStartCommand() - Comando recibido")
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun checkInitialDatabaseState() {
        serviceScope.launch {
            try {
                Log.d(TAG, "🔍 Verificando estado inicial de la base de datos...")

                val getAllLocalClientesPageUseCase = LocalClientesModule.getAllLocalClientesPageUseCase
                Log.d(TAG, "📋 UseCase obtenido: $getAllLocalClientesPageUseCase")

                // Verificar si hay datos de inmediato
                getAllLocalClientesPageUseCase()
                    .take(1)
                    .collect { responseRooms ->
                        Log.d(TAG, "📊 Estado inicial DB - ResponseRooms: $responseRooms")
                        Log.d(TAG, "📊 Estado inicial DB - Cantidad: ${responseRooms.data.size}")
                        Log.d(TAG, "📊 Estado inicial DB - Error: ${responseRooms.error}")
                        Log.d(TAG, "📊 Estado inicial DB - Message: ${responseRooms.message}")

                        if (responseRooms.data.isNotEmpty()) {
                            responseRooms.data.forEachIndexed { index, cliente ->
                                Log.d(TAG, "  [$index] ${cliente.claveCliente} - ${cliente.queryType} - ${cliente.nombre}")
                            }
                        }
                    }
            } catch (e: Exception) {
                Log.e(TAG, "❌ Error verificando estado inicial DB", e)
            }
        }
    }

    private fun monitorConnectivity() {
        serviceScope.launch {
            try {
                Log.d(TAG, "📡 Iniciando monitoreo de conectividad...")

                connectivityMonitorRepository.observeConnectivity()
                    .distinctUntilChanged()
                    .collect { connected ->
                        Log.d(TAG, "📶 Cambio de conectividad detectado: $connected")

                        if (isConnected != connected) {
                            isConnected = connected
                            handleConnectivityChange(connected)
                        } else {
                            Log.d(TAG, "📶 Estado de conectividad sin cambios: $connected")
                        }
                    }
            } catch (e: Exception) {
                Log.e(TAG, "❌ Error en monitoreo de conectividad", e)
                updateNotificationError("Error de monitoreo: ${e.message}")
            }
        }
    }

    private fun handleConnectivityChange(connected: Boolean) {
        serviceScope.launch {
            if (connected) {
                Log.i(TAG, "🌐 Conexión restaurada - iniciando sincronización")
                updateNotification(true, "Conexión restaurada, verificando datos...")

                delay(2000)
                startDataSynchronization()
            } else {
                Log.i(TAG, "📴 Conexión perdida - modo offline activado")
                updateNotification(false, "Sin conexión - datos se guardan localmente")
                pauseDataSynchronization()
            }
        }
    }

    private suspend fun startDataSynchronization() {
        if (isSyncInProgress) {
            Log.d(TAG, "⏳ Sincronización ya en progreso, omitiendo...")
            return
        }

        try {
            isSyncInProgress = true
            syncedCount = 0
            failedCount = 0

            Log.d(TAG, "🚀 =================================")
            Log.d(TAG, "🚀 INICIANDO PROCESO DE SINCRONIZACIÓN")
            Log.d(TAG, "🚀 =================================")

            updateNotification(true, "Buscando datos para sincronizar...")

            // Obtener los use cases
            val getAllLocalClientesPageUseCase = LocalClientesModule.getAllLocalClientesPageUseCase
            val addClienteUseCase = AddClienteModule.addClienteUseCase
            val deleteLocalClienteUseCase = LocalClientesModule.deleteLocalClienteUseCase

            Log.d(TAG, "📋 UseCases obtenidos:")
            Log.d(TAG, "   - getAllLocalClientesPageUseCase: $getAllLocalClientesPageUseCase")
            Log.d(TAG, "   - addClienteUseCase: $addClienteUseCase")
            Log.d(TAG, "   - deleteLocalClienteUseCase: $deleteLocalClienteUseCase")

            // Obtener datos locales
            Log.d(TAG, "📡 Llamando a getAllLocalClientesPageUseCase()...")

            getAllLocalClientesPageUseCase()
                .take(1)
                .collect { responseRooms ->
                    Log.d(TAG, "📦 ResponseRooms recibido:")
                    Log.d(TAG, "   - data.size: ${responseRooms.data.size}")
                    Log.d(TAG, "   - error: ${responseRooms.error}")
                    Log.d(TAG, "   - message: ${responseRooms.message}")
                    Log.d(TAG, "   - isLoading: ${responseRooms.isLoading}")

                    when {
                        responseRooms.error != null -> {
                            Log.e(TAG, "❌ Error obteniendo clientes locales: ${responseRooms.error}")
                            updateNotificationError("Error accediendo datos locales")
                        }

                        responseRooms.data.isEmpty() -> {
                            Log.d(TAG, "ℹ️ No hay clientes locales para sincronizar")
                            updateNotification(true, "No hay datos pendientes de sincronización")
                        }

                        else -> {
                            Log.d(TAG, "📋 Clientes encontrados, convirtiendo a domain...")
                            val clientes = responseRooms.toDomain()
                            Log.d(TAG, "🔄 Clientes convertidos: ${clientes.size}")

                            clientes.forEachIndexed { index, cliente ->
                                Log.d(TAG, "   [$index] ${cliente.claveCliente} - ${cliente.queryType} - ${cliente.nombre}")
                            }

                            val clientesToSync = clientes.filter { it.queryType == QueryType.ADD }
                            Log.d(TAG, "🎯 Clientes para sincronizar (QueryType.ADD): ${clientesToSync.size}")

                            totalClientsToSync = clientesToSync.size

                            if (clientesToSync.isEmpty()) {
                                Log.d(TAG, "✅ No hay clientes nuevos para sincronizar")
                                updateNotification(true, "No hay clientes nuevos para sincronizar")
                            } else {
                                Log.d(TAG, "🚀 Iniciando sincronización de $totalClientsToSync clientes")
                                syncClientesInBatches(clientesToSync, addClienteUseCase, deleteLocalClienteUseCase)
                            }
                        }
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "💥 Error crítico en sincronización", e)
            updateNotificationError("Error crítico: ${e.message}")
        } finally {
            isSyncInProgress = false
            Log.d(TAG, "🏁 Proceso de sincronización finalizado")
        }
    }

    private suspend fun syncClientesInBatches(
        clientes: List<Cliente>,
        addClienteUseCase: AddClienteUseCase,
        deleteLocalClienteUseCase: DeleteLocalClienteUseCase
    ) {
        Log.d(TAG, "🎯 Iniciando sincronización en lotes de $totalClientsToSync clientes")
        updateNotification(true, "Sincronizando $totalClientsToSync clientes...")

        val batches = clientes.chunked(BATCH_SIZE)
        Log.d(TAG, "📦 Dividiendo en ${batches.size} lotes de máximo $BATCH_SIZE clientes")

        batches.forEachIndexed { batchIndex, batch ->
            val batchNumber = batchIndex + 1
            Log.d(TAG, "🔄 ===== PROCESANDO LOTE $batchNumber/${batches.size} =====")
            Log.d(TAG, "🔄 Lote contiene ${batch.size} clientes:")

            batch.forEachIndexed { clienteIndex, cliente ->
                Log.d(TAG, "   [$clienteIndex] ${cliente.claveCliente} - ${cliente.nombre}")
            }

            updateNotification(
                true,
                "Lote $batchNumber/${batches.size}: sincronizando ${batch.size} clientes..."
            )

            batch.forEach { cliente ->
                syncSingleCliente(cliente, addClienteUseCase, deleteLocalClienteUseCase)
            }

            val totalProcessed = syncedCount + failedCount
            Log.d(TAG, "📊 Progreso del lote: $totalProcessed/$totalClientsToSync ($syncedCount exitosos, $failedCount fallidos)")

            updateNotification(
                true,
                "Progreso: $totalProcessed/$totalClientsToSync ($syncedCount exitosos, $failedCount fallidos)"
            )

            if (batchIndex < batches.size - 1) {
                Log.d(TAG, "⏸️ Pausa de ${BATCH_DELAY_MS}ms entre lotes...")
                delay(BATCH_DELAY_MS)
            }
        }

        showFinalSyncResult()
    }

    // ✅ MEJORADO - syncSingleCliente con manejo de error 409
    private suspend fun syncSingleCliente(
        cliente: Cliente,
        addClienteUseCase: AddClienteUseCase,
        deleteLocalClienteUseCase: DeleteLocalClienteUseCase
    ) {
        var retryCount = 0
        var lastError: String? = null

        Log.d(TAG, "📤 ===== SINCRONIZANDO CLIENTE: ${cliente.claveCliente} =====")

        while (retryCount < MAX_RETRY_ATTEMPTS) {
            try {
                val attemptMsg = if (retryCount == 0) "" else " (reintento ${retryCount})"
                Log.d(TAG, "🔄 Intento ${retryCount + 1}/$MAX_RETRY_ATTEMPTS para '${cliente.claveCliente}'$attemptMsg")

                Log.d(TAG, "📋 Datos del cliente:")
                Log.d(TAG, "   - claveCliente: ${cliente.claveCliente}")
                Log.d(TAG, "   - nombre: ${cliente.nombre}")
                Log.d(TAG, "   - celular: ${cliente.celular}")
                Log.d(TAG, "   - email: ${cliente.email}")
                Log.d(TAG, "   - characterIcon: ${cliente.characterIcon.characterIconNumber}")

                // Llamar al UseCase para agregar cliente
                Log.d(TAG, "🚀 Llamando a addClienteUseCase...")
                val response = addClienteUseCase(
                    claveCliente = cliente.claveCliente,
                    nombre = cliente.nombre,
                    celular = cliente.celular,
                    email = cliente.email,
                    characterIcon = CharacterIcon(
                        characterIconNumber = cliente.characterIcon.characterIconNumber
                    )
                )

                Log.d(TAG, "📥 Response recibido: $response")
                Log.d(TAG, "📥 Response tipo: ${response?.javaClass?.simpleName}")

                // Analizar la respuesta para detectar diferentes escenarios
                val syncResult = analyzeSyncResponse(response, cliente.claveCliente)

                when (syncResult.status) {
                    SyncResultStatus.SUCCESS -> {
                        // ✅ Éxito: eliminar del almacenamiento local
                        try {
                            Log.d(TAG, "🗑️ Eliminando cliente del almacenamiento local (éxito)...")
                            val deleteResponse = deleteLocalClienteUseCase(claveCliente = cliente.claveCliente)
                            Log.d(TAG, "🗑️ Delete response: $deleteResponse")

                            Log.d(TAG, "✅ Cliente '${cliente.claveCliente}' sincronizado y eliminado localmente")
                            syncedCount++
                            return // Éxito completo

                        } catch (deleteError: Exception) {
                            Log.e(TAG, "⚠️ Cliente sincronizado pero error al eliminar localmente", deleteError)
                            syncedCount++ // Contar como éxito porque se subió al servidor
                            return
                        }
                    }

                    SyncResultStatus.ALREADY_EXISTS -> {
                        // 🔄 409 Conflict: Cliente ya existe en servidor, eliminar local
                        try {
                            Log.d(TAG, "🔄 Cliente ya existe en servidor (409), eliminando de local...")
                            val deleteResponse = deleteLocalClienteUseCase(claveCliente = cliente.claveCliente)
                            Log.d(TAG, "🗑️ Delete response: $deleteResponse")

                            Log.d(TAG, "✅ Cliente '${cliente.claveCliente}' ya existía en servidor, eliminado de local")
                            syncedCount++ // Contar como éxito porque el objetivo se cumplió
                            return // Éxito: cliente ya estaba en servidor

                        } catch (deleteError: Exception) {
                            Log.e(TAG, "❌ Error eliminando cliente que ya existe en servidor", deleteError)
                            // Intentar de nuevo en el siguiente retry
                            lastError = "Error eliminando cliente duplicado: ${deleteError.message}"
                        }
                    }

                    SyncResultStatus.RETRYABLE_ERROR -> {
                        // ⏳ Error temporal: reintentar
                        lastError = syncResult.errorMessage ?: "Error temporal"
                        Log.w(TAG, "⏳ Error temporal para '${cliente.claveCliente}': $lastError")
                        // Continúa al retry
                    }

                    SyncResultStatus.PERMANENT_ERROR -> {
                        // ❌ Error permanente: no reintentar
                        lastError = syncResult.errorMessage ?: "Error permanente"
                        Log.e(TAG, "❌ Error permanente para '${cliente.claveCliente}': $lastError")
                        failedCount++
                        return // No reintentar errores permanentes
                    }
                }

            } catch (e: Exception) {
                lastError = e.message ?: "Excepción desconocida"
                Log.e(TAG, "💥 Excepción sincronizando '${cliente.claveCliente}'", e)

                // Verificar si la excepción indica que el cliente ya existe
                if (isAlreadyExistsException(e)) {
                    try {
                        Log.d(TAG, "🔄 Excepción indica cliente duplicado, eliminando de local...")
                        val deleteResponse = deleteLocalClienteUseCase(claveCliente = cliente.claveCliente)
                        Log.d(TAG, "🗑️ Delete response: $deleteResponse")

                        Log.d(TAG, "✅ Cliente '${cliente.claveCliente}' duplicado eliminado de local")
                        syncedCount++
                        return

                    } catch (deleteError: Exception) {
                        Log.e(TAG, "❌ Error eliminando cliente duplicado tras excepción", deleteError)
                    }
                }
            }

            // Preparar siguiente intento
            retryCount++
            if (retryCount < MAX_RETRY_ATTEMPTS) {
                val retryDelay = RETRY_DELAY_MS * retryCount
                Log.d(TAG, "⏳ Reintentando '${cliente.claveCliente}' en ${retryDelay}ms...")
                delay(retryDelay)
            }
        }

        // Si llegamos aquí, falló todos los reintentos
        failedCount++
        Log.e(TAG, "💥 Cliente '${cliente.claveCliente}' falló definitivamente después de $MAX_RETRY_ATTEMPTS intentos. Último error: $lastError")
    }

    // ✅ NUEVO - Enum para estados de sincronización
    enum class SyncResultStatus {
        SUCCESS,           // ✅ Sincronizado correctamente
        ALREADY_EXISTS,    // 🔄 Cliente ya existe (409)
        RETRYABLE_ERROR,   // ⏳ Error temporal, reintentar
        PERMANENT_ERROR    // ❌ Error permanente, no reintentar
    }

    // ✅ NUEVO - Clase para resultado de análisis
    data class SyncAnalysisResult(
        val status: SyncResultStatus,
        val errorMessage: String? = null
    )

    // ✅ NUEVO - Función para analizar la respuesta del servidor
    private fun analyzeSyncResponse(response: Any?, claveCliente: String): SyncAnalysisResult {
        if (response == null) {
            return SyncAnalysisResult(
                status = SyncResultStatus.RETRYABLE_ERROR,
                errorMessage = "Response nulo"
            )
        }

        val responseStr = response.toString()
        Log.d(TAG, "🔍 Analizando response para $claveCliente: $responseStr")

        // ✅ Verificar éxito (ajustar según tu estructura de respuesta)
        when {
            // Caso 1: Respuesta exitosa
            responseStr.contains("success", ignoreCase = true) ||
                    responseStr.contains("exitoso", ignoreCase = true) ||
                    responseStr.contains("creado correctamente", ignoreCase = true) -> {
                Log.d(TAG, "✅ Respuesta indica éxito")
                return SyncAnalysisResult(status = SyncResultStatus.SUCCESS)
            }

            // Caso 2: Cliente ya existe (409 Conflict)
            responseStr.contains("409", ignoreCase = true) ||
                    responseStr.contains("conflict", ignoreCase = true) ||
                    responseStr.contains("ya existe", ignoreCase = true) ||
                    responseStr.contains("already exists", ignoreCase = true) ||
                    responseStr.contains("duplicated", ignoreCase = true) -> {
                Log.d(TAG, "🔄 Respuesta indica cliente duplicado (409)")
                return SyncAnalysisResult(
                    status = SyncResultStatus.ALREADY_EXISTS,
                    errorMessage = "Cliente ya existe en servidor"
                )
            }

            // Caso 3: Errores permanentes (400 Bad Request, etc.)
            responseStr.contains("400", ignoreCase = true) ||
                    responseStr.contains("bad request", ignoreCase = true) ||
                    responseStr.contains("invalid", ignoreCase = true) ||
                    responseStr.contains("forbidden", ignoreCase = true) ||
                    responseStr.contains("unauthorized", ignoreCase = true) -> {
                Log.d(TAG, "❌ Respuesta indica error permanente")
                return SyncAnalysisResult(
                    status = SyncResultStatus.PERMANENT_ERROR,
                    errorMessage = "Error de validación o permisos"
                )
            }

            // Caso 4: Errores temporales (500, timeout, etc.)
            responseStr.contains("500", ignoreCase = true) ||
                    responseStr.contains("timeout", ignoreCase = true) ||
                    responseStr.contains("network", ignoreCase = true) ||
                    responseStr.contains("connection", ignoreCase = true) -> {
                Log.d(TAG, "⏳ Respuesta indica error temporal")
                return SyncAnalysisResult(
                    status = SyncResultStatus.RETRYABLE_ERROR,
                    errorMessage = "Error temporal de servidor o red"
                )
            }

            // Caso 5: Error genérico
            responseStr.contains("error", ignoreCase = true) -> {
                Log.d(TAG, "⚠️ Respuesta contiene error genérico")
                return SyncAnalysisResult(
                    status = SyncResultStatus.RETRYABLE_ERROR,
                    errorMessage = "Error genérico"
                )
            }

            // Caso 6: Respuesta desconocida (asumir error temporal)
            else -> {
                Log.d(TAG, "❓ Respuesta desconocida, asumiendo error temporal")
                return SyncAnalysisResult(
                    status = SyncResultStatus.RETRYABLE_ERROR,
                    errorMessage = "Respuesta desconocida del servidor"
                )
            }
        }
    }

    // ✅ NUEVO - Función para detectar excepciones de cliente duplicado
    private fun isAlreadyExistsException(exception: Exception): Boolean {
        val message = exception.message?.lowercase() ?: ""

        return message.contains("409") ||
                message.contains("conflict") ||
                message.contains("ya existe") ||
                message.contains("already exists") ||
                message.contains("duplicate") ||
                message.contains("duplicated")
    }

    // ✅ MEJORADO - Actualizar showFinalSyncResult para ser más específico
    private fun showFinalSyncResult() {
        val message = when {
            failedCount == 0 && syncedCount > 0 ->
                "✅ $syncedCount clientes procesados (sincronizados y duplicados eliminados)"
            failedCount == 0 && syncedCount == 0 ->
                "ℹ️ No había clientes para sincronizar"
            syncedCount == 0 && failedCount > 0 ->
                "❌ $failedCount clientes fallaron en la sincronización"
            else ->
                "⚠️ $syncedCount procesados correctamente, $failedCount fallidos"
        }

        Log.i(TAG, "🏆 =================================")
        Log.i(TAG, "🏆 SINCRONIZACIÓN COMPLETADA: $message")
        Log.i(TAG, "🏆 Detalles:")
        Log.i(TAG, "🏆   - Sincronizados/Duplicados: $syncedCount")
        Log.i(TAG, "🏆   - Fallidos: $failedCount")
        Log.i(TAG, "🏆 =================================")
        updateNotification(true, message)

        if (failedCount == 0) {
            serviceScope.launch {
                delay(8000)
                updateNotification(true, "Esperando nuevos datos...")
            }
        }
    }

    private fun pauseDataSynchronization() {
        Log.d(TAG, "⏸️ Pausando sincronización - modo offline")
        isSyncInProgress = false
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Monitoreo automático de sincronización de datos"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }

        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager?.createNotificationChannel(channel)
    }

    private fun createNotification(connected: Boolean, statusText: String): Notification {
        val title = if (connected) "🌐 Conectado" else "📴 Sin Conexión"
        val color = if (connected) 0xFF4CAF50.toInt() else 0xFFFF9800.toInt()

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(statusText)
            .setSmallIcon(R.drawable.logo)
            .setColorized(true)
            .setColor(color)
            .setOngoing(true)
            .setAutoCancel(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setStyle(NotificationCompat.BigTextStyle().bigText(statusText))
            .build()
    }

    private fun updateNotification(connected: Boolean, statusText: String) {
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager?.notify(NOTIFICATION_ID, createNotification(connected, statusText))
    }

    private fun updateNotificationError(errorText: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("❌ Error de Sincronización")
            .setContentText(errorText)
            .setSmallIcon(R.drawable.logo)
            .setColorized(true)
            .setColor(0xFFF44336.toInt())
            .setOngoing(true)
            .setAutoCancel(false)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setStyle(NotificationCompat.BigTextStyle().bigText(errorText))
            .build()

        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager?.notify(NOTIFICATION_ID, notification)
    }
}