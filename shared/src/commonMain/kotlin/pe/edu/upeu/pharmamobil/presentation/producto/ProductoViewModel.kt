package pe.edu.upeu.pharmamobil.presentation.producto

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.edu.upeu.pharmamobil.data.local.AlmacenSeguro
import pe.edu.upeu.pharmamobil.data.local.BorradorProducto
import pe.edu.upeu.pharmamobil.domain.repository.ProductoRepository
import pe.edu.upeu.pharmamobil.domain.usecase.ActualizarProductoUseCase
import pe.edu.upeu.pharmamobil.domain.usecase.EliminarProductoUseCase
import pe.edu.upeu.pharmamobil.domain.usecase.ListarProductosUseCase
import pe.edu.upeu.pharmamobil.domain.usecase.ProductoInvalidoException
import pe.edu.upeu.pharmamobil.domain.usecase.RegistrarProductoUseCase
import pe.edu.upeu.pharmamobil.domain.usecase.SinPrivilegioException
import pe.edu.upeu.pharmamobil.domain.usecase.SincronizarProductosUseCase
import pe.edu.upeu.pharmamobil.platform.tiempoActualMillis

class ProductoViewModel(
    private val registrarProducto: RegistrarProductoUseCase,
    private val listarProductos: ListarProductosUseCase,
    private val sincronizarProductos: SincronizarProductosUseCase,
    private val repository: ProductoRepository,
    private val actualizarProducto: ActualizarProductoUseCase? = null,
    private val eliminarProducto: EliminarProductoUseCase? = null,
    private val almacenSeguro: AlmacenSeguro? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProductoUiState())
    val uiState: StateFlow<ProductoUiState> = _uiState.asStateFlow()

    private val _enCurso = MutableStateFlow(false)
    private val _ultimaSync = MutableStateFlow(almacenSeguro?.leerUltimaSync())

    val syncState: StateFlow<SincronizacionUiState> = combine(
        repository.observarPendientes(),
        repository.observarFallidas(),
        _enCurso,
        _ultimaSync
    ) { pend, fall, curso, ultima ->
        SincronizacionUiState(
            enCurso = curso,
            pendientes = pend,
            fallidas = fall,
            ultimaSync = ultima
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SincronizacionUiState())

    init {
        restaurarBorradorSiExiste()
        observarInventarioLocal()
        sincronizar()
    }

    private fun restaurarBorradorSiExiste() {
        val borrador = almacenSeguro?.leerBorradorProducto() ?: return
        _uiState.update {
            it.copy(
                formulario = it.formulario.copy(
                    nombre = borrador.nombre,
                    precio = borrador.precio,
                    stock = borrador.stock
                )
            )
        }
    }

    private fun persistirBorrador(formulario: FormularioProducto) {
        if (formulario.editandoId != null) return
        if (formulario.nombre.isBlank() && formulario.precio.isBlank() && formulario.stock.isBlank()) {
            almacenSeguro?.limpiarBorradorProducto()
        } else {
            almacenSeguro?.guardarBorradorProducto(
                BorradorProducto(
                    nombre = formulario.nombre,
                    precio = formulario.precio,
                    stock = formulario.stock
                )
            )
        }
    }

    private fun observarInventarioLocal() {
        viewModelScope.launch {
            try {
                listarProductos().collect { productos ->
                    val fase = if (productos.isEmpty()) {
                        ProductoUiState.Fase.SinProductos
                    } else {
                        ProductoUiState.Fase.ConProductos(productos.map { it.aUi() })
                    }
                    _uiState.update { it.copy(fase = fase) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        fase = ProductoUiState.Fase.Error(
                            e.message ?: "No se pudo cargar el inventario"
                        )
                    )
                }
            }
        }
    }

    fun sincronizar() {
        viewModelScope.launch {
            _enCurso.value = true
            _uiState.update { it.copy(sincronizando = true, avisoConflicto = null, avisoPermiso = null) }

            val resultado = sincronizarProductos()
            if (resultado.isSuccess) {
                val ahora = tiempoActualMillis()
                _ultimaSync.value = ahora
                almacenSeguro?.guardarUltimaSync(ahora)
            }

            val resumen = resultado.getOrNull()
            val avisoConflicto = if (resumen != null && resumen.conflictos > 0) {
                "Se actualizaron ${resumen.conflictos} registros con la versión más reciente del servidor"
            } else null

            _uiState.update {
                it.copy(
                    sincronizando = false,
                    avisoRed = resultado.exceptionOrNull()?.let {
                        "Sin conexión: mostrando datos guardados"
                    },
                    avisoConflicto = avisoConflicto
                )
            }
            _enCurso.value = false
        }
    }

    fun reintentarFallidas() {
        viewModelScope.launch {
            repository.reintentarFallidas()
            sincronizar()
        }
    }

    fun cargarProductos() = sincronizar()

    fun onNombreChange(nombre: String) {
        _uiState.update { estado ->
            val nuevoForm = estado.formulario.copy(nombre = nombre, nombreError = null)
            persistirBorrador(nuevoForm)
            estado.copy(formulario = nuevoForm, mensajeExito = null, avisoPermiso = null)
        }
    }

    fun onPrecioChange(precio: String) {
        _uiState.update { estado ->
            val nuevoForm = estado.formulario.copy(precio = precio, precioError = null)
            persistirBorrador(nuevoForm)
            estado.copy(formulario = nuevoForm, mensajeExito = null, avisoPermiso = null)
        }
    }

    fun onStockChange(stock: String) {
        _uiState.update { estado ->
            val nuevoForm = estado.formulario.copy(stock = stock, stockError = null)
            persistirBorrador(nuevoForm)
            estado.copy(formulario = nuevoForm, mensajeExito = null, avisoPermiso = null)
        }
    }

    fun iniciarEdicion(producto: ProductoUi) {
        val precioLimpio = producto.precio
            .replace("S/", "")
            .replace(",", "")
            .trim()
        val stockLimpio = producto.stock
            .replace("u.", "")
            .trim()
        _uiState.update {
            it.copy(
                formulario = FormularioProducto(
                    editandoId = producto.id,
                    nombre = producto.nombre,
                    precio = precioLimpio,
                    stock = stockLimpio
                ),
                mensajeExito = null,
                avisoPermiso = null
            )
        }
    }

    fun cancelarEdicion() {
        _uiState.update {
            it.copy(formulario = FormularioProducto(), avisoPermiso = null)
        }
        restaurarBorradorSiExiste()
    }

    fun registrar() = guardar()

    fun guardar() {
        if (_uiState.value.registrando) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(registrando = true, mensajeExito = null, avisoPermiso = null)
            }

            val formulario = _uiState.value.formulario
            val editandoId = formulario.editandoId

            val resultado = if (editandoId != null && actualizarProducto != null) {
                actualizarProducto(
                    id = editandoId,
                    nombre = formulario.nombre,
                    precio = formulario.precio,
                    stock = formulario.stock
                )
            } else {
                registrarProducto(
                    nombre = formulario.nombre,
                    precio = formulario.precio,
                    stock = formulario.stock
                )
            }

            resultado.fold(
                onSuccess = { producto ->
                    if (editandoId == null) {
                        almacenSeguro?.limpiarBorradorProducto()
                    }
                    val accion = if (editandoId != null) "actualizado" else "registrado"
                    _uiState.update {
                        it.copy(
                            registrando = false,
                            formulario = FormularioProducto(),
                            mensajeExito = "Producto \"${producto.nombre}\" $accion correctamente"
                        )
                    }
                    sincronizar()
                },
                onFailure = { fallo ->
                    when (fallo) {
                        is ProductoInvalidoException -> _uiState.update {
                            it.copy(
                                registrando = false,
                                formulario = it.formulario.copy(
                                    nombreError = fallo.errores.nombre,
                                    precioError = fallo.errores.precio,
                                    stockError = fallo.errores.stock
                                )
                            )
                        }
                        is SinPrivilegioException -> _uiState.update {
                            it.copy(
                                registrando = false,
                                avisoPermiso = fallo.message ?: "No tienes privilegios para esta operación"
                            )
                        }
                        else -> _uiState.update {
                            it.copy(
                                registrando = false,
                                fase = ProductoUiState.Fase.Error(
                                    fallo.message ?: "No se pudo guardar el producto"
                                )
                            )
                        }
                    }
                }
            )
        }
    }

    fun eliminar(id: Long) {
        val casoEliminar = eliminarProducto ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(avisoPermiso = null, mensajeExito = null) }
            casoEliminar(id).fold(
                onSuccess = {
                    if (_uiState.value.formulario.editandoId == id) {
                        cancelarEdicion()
                    }
                    _uiState.update { it.copy(mensajeExito = "Producto eliminado") }
                    sincronizar()
                },
                onFailure = { fallo ->
                    if (fallo is SinPrivilegioException) {
                        _uiState.update {
                            it.copy(avisoPermiso = fallo.message ?: "Sin privilegios para eliminar productos")
                        }
                    } else {
                        _uiState.update {
                            it.copy(avisoRed = fallo.message ?: "No se pudo eliminar el producto")
                        }
                    }
                }
            )
        }
    }

    fun limpiarMensajeExito() {
        _uiState.update { it.copy(mensajeExito = null) }
    }
}
