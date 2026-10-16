package pe.edu.upeu.pharmamobil.domain.session

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import pe.edu.upeu.pharmamobil.domain.model.ErrorSesion

/** Canal compartido para notificar eventos de sesión (401/403) desde la capa de datos hacia la UI. */
class CoordinadorSesion {
    private val _eventos = MutableSharedFlow<ErrorSesion>(extraBufferCapacity = 4)
    val eventos: SharedFlow<ErrorSesion> = _eventos.asSharedFlow()

    fun notificar(error: ErrorSesion) {
        _eventos.tryEmit(error)
    }
}
