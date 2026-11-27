package pe.edu.upeu.pharmamobil.data.repository

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import pe.edu.upeu.pharmamobil.data.local.ProductoLocal
import pe.edu.upeu.pharmamobil.data.mapper.toDomain
import pe.edu.upeu.pharmamobil.data.remote.ProductoApi
import pe.edu.upeu.pharmamobil.domain.model.OperacionProducto
import pe.edu.upeu.pharmamobil.domain.model.Producto
import pe.edu.upeu.pharmamobil.domain.model.ResultadoEnvio
import pe.edu.upeu.pharmamobil.domain.model.ResumenSync
import pe.edu.upeu.pharmamobil.domain.port.Notificador
import pe.edu.upeu.pharmamobil.domain.port.Telemetria
import pe.edu.upeu.pharmamobil.domain.repository.ProductoRepository
import pe.edu.upeu.pharmamobil.domain.usecase.ErroresDeProducto
import pe.edu.upeu.pharmamobil.domain.usecase.ProductoInvalidoException
import pe.edu.upeu.pharmamobil.domain.usecase.SinPrivilegioException

class ProductoRepositorioOffline(
    private val local: ProductoLocal,
    private val remoto: ProductoApi,
    private val telemetria: Telemetria? = null,
    private val notificador: Notificador? = null
) : ProductoRepository {

    override fun observar(): Flow<List<Producto>> = local.observar()

    override fun observarPendientes(): Flow<Int> = local.observarPendientes(MAX_INTENTOS)

    override fun observarFallidas(): Flow<Int> = local.observarFallidas(MAX_INTENTOS)

    override suspend fun registrar(producto: Producto): Producto {
        val guardado = local.guardarPendiente(producto)
        return enviarInmediatoOConsiderarOffline(guardado, esNuevo = true)
    }

    override suspend fun actualizar(producto: Producto): Producto {
        val previo = local.porId(producto.id)?.producto
        val actualizado = local.guardarActualizacionPendiente(producto)
        return try {
            enviarInmediatoOConsiderarOffline(actualizado, esNuevo = false)
        } catch (e: ProductoInvalidoException) {
            previo?.let { local.marcarComoSubido(it) }
            throw e
        } catch (e: SinPrivilegioException) {
            previo?.let { local.marcarComoSubido(it) }
            throw e
        }
    }

    override suspend fun eliminar(id: Long) {
        val previo = local.porId(id)?.producto
        local.marcarEliminadoPendiente(id)
        if (id <= 0L) return

        when (val r = remoto.enviarEliminacion(id)) {
            is ResultadoEnvio.Exito -> local.borrarPorId(id)
            is ResultadoEnvio.Permanente -> {
                if (r.codigoHttp == 403) {
                    previo?.let { local.marcarComoSubido(it) }
                    throw SinPrivilegioException(r.motivo)
                }
                if (r.codigoHttp == 404) {
                    local.borrarPorId(id)
                } else {
                    local.marcarFallida(id, r.motivo, MAX_INTENTOS)
                    throw IllegalStateException(r.motivo)
                }
            }
            is ResultadoEnvio.Transitorio -> {
                // Queda marcado pendiente para sincronizarse al recuperar conexion
            }
        }
    }

    private suspend fun enviarInmediatoOConsiderarOffline(
        productoLocal: Producto,
        esNuevo: Boolean
    ): Producto {
        when (val r = remoto.enviar(productoLocal)) {
            is ResultadoEnvio.Exito -> {
                val resultadoFinal = if (r.idServidor > 0L && productoLocal.id < 0L) {
                    local.confirmar(productoLocal.id, r.idServidor)
                    productoLocal.copy(id = r.idServidor, pendiente = false)
                } else {
                    local.marcarComoSubido(productoLocal)
                    productoLocal.copy(pendiente = false)
                }
                intentar {
                    val descargados = remoto.obtenerProductos()
                        .filter { it.estado }
                        .map { it.toDomain() }
                    local.reemplazarSincronizados(descargados)
                }
                return resultadoFinal
            }

            is ResultadoEnvio.Permanente -> {
                if (r.codigoHttp == 403) {
                    if (esNuevo) local.borrarPorId(productoLocal.id)
                    throw SinPrivilegioException(r.motivo)
                }
                if (r.erroresPorCampo.isNotEmpty()) {
                    if (esNuevo) local.borrarPorId(productoLocal.id)
                    throw ProductoInvalidoException(
                        ErroresDeProducto(
                            nombre = r.erroresPorCampo["nombre"],
                            precio = r.erroresPorCampo["precio"],
                            stock = r.erroresPorCampo["stock"]
                        )
                    )
                }
                local.marcarFallida(productoLocal.id, r.motivo, MAX_INTENTOS)
                return productoLocal.copy(fallida = true, ultimoError = r.motivo)
            }

            is ResultadoEnvio.Transitorio -> {
                // Sin conexión: permanece en cola local pendiente sin consumir reintentos
                return productoLocal
            }
        }
    }

    override suspend fun sincronizar(): ResumenSync {
        var enviadas = 0
        var fallidas = 0
        var huboFalloTransitorio = false

        local.pendientesConEstado(MAX_INTENTOS).forEach { fila ->
            when (val r = remoto.enviar(fila.producto)) {
                is ResultadoEnvio.Exito -> {
                    when {
                        fila.producto.operacion == OperacionProducto.ELIMINAR ->
                            local.borrarPorId(fila.producto.id)
                        r.idServidor > 0L && fila.producto.id < 0L ->
                            local.confirmar(fila.producto.id, r.idServidor)
                        else ->
                            local.marcarComoSubido(fila.producto)
                    }
                    enviadas++
                }
                is ResultadoEnvio.Permanente -> {
                    local.marcarFallida(fila.producto.id, r.motivo, MAX_INTENTOS)
                    telemetria?.registrarError(
                        IllegalStateException(r.motivo),
                        mapOf("operacion" to "sincronizar_producto", "tipo" to "permanente")
                    )
                    fallidas++
                }
                is ResultadoEnvio.Transitorio -> {
                    local.sumarIntento(fila.producto.id, r.motivo)
                    telemetria?.registrarError(
                        IllegalStateException(r.motivo),
                        mapOf(
                            "operacion" to "sincronizar_producto",
                            "tipo" to "transitorio",
                            "intento" to (fila.intentos + 1).toString()
                        )
                    )
                    huboFalloTransitorio = true
                    delay(espera(fila.intentos))
                }
            }
        }

        // Solo después de subir se baja: invertirlo borra lo pendiente.
        var conflictos = 0
        val bajada = runCatching {
            remoto.obtenerProductos()
                .filter { it.estado }
                .map { it.toDomain() }
        }
        if (bajada.isSuccess) {
            val productosActivos = bajada.getOrThrow()
            conflictos = local.reemplazarSincronizados(productosActivos)
            val stockBajo = productosActivos.count { it.requiereReposicion }
            if (enviadas > 0) {
                notificador?.notificarSincronizacion(enviadas = enviadas, stockBajo = stockBajo)
            }
            telemetria?.registrarEvento(
                "sincronizacion_exitosa",
                mapOf(
                    "enviadas" to enviadas.toString(),
                    "fallidas" to fallidas.toString(),
                    "conflictos" to conflictos.toString()
                )
            )
        }

        if (huboFalloTransitorio || (bajada.isFailure && enviadas == 0 && fallidas == 0)) {
            throw IllegalStateException("Fallo transitorio al sincronizar pendientes")
        }

        return ResumenSync(
            enviadas = enviadas,
            fallidas = fallidas,
            pendientes = local.contarPendientes(MAX_INTENTOS),
            conflictos = conflictos
        )
    }

    override suspend fun reintentarFallidas() {
        local.reintentarFallidas(MAX_INTENTOS)
    }

    override suspend fun limpiarAlCerrarSesion() {
        local.limpiarSincronizados()
    }

    private fun espera(intentos: Int): Long =
        (1000L shl intentos.coerceAtMost(4)) // 1s, 2s, 4s, 8s, 16s

    private suspend fun intentar(bloque: suspend () -> Unit) {
        try {
            bloque()
        } catch (_: Exception) {
            // Queda pendiente; se reintentará al sincronizar.
        }
    }

    companion object {
        const val MAX_INTENTOS = 5
    }
}
