package pe.edu.upeu.pharmamobil.data.local

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import pe.edu.upeu.pharmamobil.db.PharmaDb
import pe.edu.upeu.pharmamobil.domain.model.OperacionProducto
import pe.edu.upeu.pharmamobil.domain.model.Producto
import pe.edu.upeu.pharmamobil.platform.tiempoActualMillis

data class FilaPendienteProducto(
    val producto: Producto,
    val intentos: Int,
    val ultimoError: String?
)

class ProductoLocal(
    private val base: PharmaDb
) {
    private val consultas get() = base.productoQueries

    private fun parsearOperacion(valor: String): OperacionProducto =
        runCatching { OperacionProducto.valueOf(valor) }.getOrDefault(OperacionProducto.CREAR)

    fun observar(maxIntentos: Int = MAX_INTENTOS_POR_DEFECTO): Flow<List<Producto>> =
        consultas.todos { id, nombre, precio, stock, pendiente, intentos, ultimoError, operacion, _, actualizadoEn ->
            val esPendiente = pendiente == 1L
            Producto(
                id = id,
                nombre = nombre,
                precio = precio,
                stock = stock.toInt(),
                pendiente = esPendiente,
                fallida = esPendiente && intentos >= maxIntentos,
                ultimoError = ultimoError,
                operacion = parsearOperacion(operacion),
                actualizadoEn = actualizadoEn
            )
        }.asFlow().mapToList(Dispatchers.Default)

    fun observarPendientes(maxIntentos: Int = MAX_INTENTOS_POR_DEFECTO): Flow<Int> =
        consultas.contarPendientes(maxIntentos.toLong())
            .asFlow()
            .mapToOne(Dispatchers.Default)
            .map { it.toInt() }

    fun observarFallidas(maxIntentos: Int = MAX_INTENTOS_POR_DEFECTO): Flow<Int> =
        consultas.contarFallidas(maxIntentos.toLong())
            .asFlow()
            .mapToOne(Dispatchers.Default)
            .map { it.toInt() }

    fun contarPendientes(maxIntentos: Int = MAX_INTENTOS_POR_DEFECTO): Int =
        consultas.contarPendientes(maxIntentos.toLong()).executeAsOne().toInt()

    fun contarFallidas(maxIntentos: Int = MAX_INTENTOS_POR_DEFECTO): Int =
        consultas.contarFallidas(maxIntentos.toLong()).executeAsOne().toInt()

    fun porId(id: Long, maxIntentos: Int = MAX_INTENTOS_POR_DEFECTO): FilaPendienteProducto? =
        consultas.porId(id) { prodId, nombre, precio, stock, pendiente, intentos, ultimoError, operacion, _, actualizadoEn ->
            val esPendiente = pendiente == 1L
            FilaPendienteProducto(
                producto = Producto(
                    id = prodId,
                    nombre = nombre,
                    precio = precio,
                    stock = stock.toInt(),
                    pendiente = esPendiente,
                    fallida = esPendiente && intentos >= maxIntentos,
                    ultimoError = ultimoError,
                    operacion = parsearOperacion(operacion),
                    actualizadoEn = actualizadoEn
                ),
                intentos = intentos.toInt(),
                ultimoError = ultimoError
            )
        }.executeAsOneOrNull()

    fun pendientes(maxIntentos: Int = MAX_INTENTOS_POR_DEFECTO): List<Producto> =
        consultas.pendientesPorEnviar(maxIntentos.toLong()) { id, nombre, precio, stock, _, _, _, operacion, _, actualizadoEn ->
            Producto(
                id = id,
                nombre = nombre,
                precio = precio,
                stock = stock.toInt(),
                pendiente = true,
                operacion = parsearOperacion(operacion),
                actualizadoEn = actualizadoEn
            )
        }.executeAsList()

    fun pendientesConEstado(maxIntentos: Int = MAX_INTENTOS_POR_DEFECTO): List<FilaPendienteProducto> =
        consultas.pendientesPorEnviar(maxIntentos.toLong()) { id, nombre, precio, stock, _, intentos, ultimoError, operacion, _, actualizadoEn ->
            FilaPendienteProducto(
                producto = Producto(
                    id = id,
                    nombre = nombre,
                    precio = precio,
                    stock = stock.toInt(),
                    pendiente = true,
                    ultimoError = ultimoError,
                    operacion = parsearOperacion(operacion),
                    actualizadoEn = actualizadoEn
                ),
                intentos = intentos.toInt(),
                ultimoError = ultimoError
            )
        }.executeAsList()

    fun guardarPendiente(producto: Producto, ahora: Long = tiempoActualMillis()): Producto =
        base.transactionWithResult {
            val minimoActual = consultas.menorId().executeAsOne()
            val idTemporal = if (minimoActual <= 0L) minimoActual - 1L else -1L
            consultas.insertar(
                idTemporal,
                producto.nombre,
                producto.precio,
                producto.stock.toLong(),
                1L,
                0L,
                null,
                OperacionProducto.CREAR.name,
                0L,
                ahora
            )
            producto.copy(
                id = idTemporal,
                pendiente = true,
                operacion = OperacionProducto.CREAR,
                actualizadoEn = ahora
            )
        }

    fun guardarActualizacionPendiente(producto: Producto, ahora: Long = tiempoActualMillis()): Producto =
        base.transactionWithResult {
            val existente = consultas.porId(producto.id).executeAsOneOrNull()
            val operacion = if (
                producto.id < 0 ||
                (existente != null && existente.pendiente == 1L && existente.operacion == OperacionProducto.CREAR.name)
            ) {
                OperacionProducto.CREAR
            } else {
                OperacionProducto.ACTUALIZAR
            }
            consultas.insertar(
                producto.id,
                producto.nombre,
                producto.precio,
                producto.stock.toLong(),
                1L,
                0L,
                null,
                operacion.name,
                0L,
                ahora
            )
            producto.copy(
                pendiente = true,
                fallida = false,
                ultimoError = null,
                operacion = operacion,
                actualizadoEn = ahora
            )
        }

    fun marcarEliminadoPendiente(id: Long, ahora: Long = tiempoActualMillis()) {
        base.transaction {
            if (id <= 0L) {
                consultas.borrarPorId(id)
                return@transaction
            }
            val existente = consultas.porId(id).executeAsOneOrNull() ?: return@transaction
            consultas.insertar(
                existente.id,
                existente.nombre,
                existente.precio,
                existente.stock,
                1L,
                0L,
                null,
                OperacionProducto.ELIMINAR.name,
                1L,
                ahora
            )
        }
    }

    fun borrarPorId(id: Long) {
        consultas.borrarPorId(id)
    }

    fun confirmar(idLocal: Long, idServidor: Long) {
        base.transaction {
            val fila = consultas.porId(idLocal).executeAsOneOrNull() ?: return@transaction
            consultas.borrarPorId(idLocal)
            consultas.insertar(
                idServidor,
                fila.nombre,
                fila.precio,
                fila.stock,
                0L,
                0L,
                null,
                OperacionProducto.CREAR.name,
                0L,
                fila.actualizadoEn
            )
        }
    }

    fun marcarComoSubido(producto: Producto) {
        if (producto.operacion == OperacionProducto.ELIMINAR) {
            consultas.borrarPorId(producto.id)
            return
        }
        consultas.insertar(
            producto.id,
            producto.nombre,
            producto.precio,
            producto.stock.toLong(),
            0L,
            0L,
            null,
            OperacionProducto.CREAR.name,
            0L,
            producto.actualizadoEn
        )
    }

    fun sumarIntento(id: Long, motivo: String) {
        consultas.sumarIntento(motivo, id)
    }

    fun marcarFallida(id: Long, motivo: String, maxIntentos: Int = MAX_INTENTOS_POR_DEFECTO) {
        consultas.marcarFallida(maxIntentos.toLong(), motivo, id)
    }

    fun reintentarFallidas(maxIntentos: Int = MAX_INTENTOS_POR_DEFECTO) {
        consultas.reintentarFallidas(maxIntentos.toLong())
    }

    /**
     * Reconcilia los datos descargados del servidor contra la base local.
     * Si una fila local pendiente tiene conflicto y el servidor posee una marca de tiempo
     * mas reciente, gana el servidor y se contabiliza el conflicto para avisar al usuario.
     */
    fun reemplazarSincronizados(productos: List<Producto>): Int {
        var conflictos = 0
        base.transaction {
            val pendientesLocales = consultas.pendientes().executeAsList().associateBy { it.id }
            consultas.borrarSincronizados()
            productos.forEach { remoto ->
                val pendienteLocal = pendientesLocales[remoto.id]
                if (pendienteLocal != null) {
                    if (remoto.actualizadoEn > 0L && pendienteLocal.actualizadoEn in 1 until remoto.actualizadoEn) {
                        // Servidor más reciente gana la resolución de conflicto y se reemplaza avisando
                        consultas.insertar(
                            remoto.id,
                            remoto.nombre,
                            remoto.precio,
                            remoto.stock.toLong(),
                            0L,
                            0L,
                            null,
                            OperacionProducto.CREAR.name,
                            0L,
                            remoto.actualizadoEn
                        )
                        conflictos++
                    }
                    // Si el cambio local es más reciente, se conserva pendiente sin descartarlo en silencio
                } else {
                    consultas.insertar(
                        remoto.id,
                        remoto.nombre,
                        remoto.precio,
                        remoto.stock.toLong(),
                        0L,
                        0L,
                        null,
                        OperacionProducto.CREAR.name,
                        0L,
                        remoto.actualizadoEn
                    )
                }
            }
        }
        return conflictos
    }

    fun limpiarSincronizados() {
        consultas.borrarSincronizados()
    }

    companion object {
        const val MAX_INTENTOS_POR_DEFECTO = 5
    }
}
