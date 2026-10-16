package pe.edu.upeu.pharmamobil.domain.usecase

import pe.edu.upeu.pharmamobil.data.local.AlmacenSeguro
import pe.edu.upeu.pharmamobil.domain.model.Credenciales
import pe.edu.upeu.pharmamobil.domain.model.Sesion
import pe.edu.upeu.pharmamobil.domain.repository.AuthRepository
import pe.edu.upeu.pharmamobil.domain.repository.ProductoRepository

class IniciarSesionUseCase(private val repositorio: AuthRepository) {
    suspend operator fun invoke(usuario: String, clave: String): Sesion {
        require(usuario.isNotBlank()) { "El usuario es obligatorio" }
        require(clave.isNotBlank()) { "La contraseña es obligatoria" }
        return repositorio.iniciarSesion(Credenciales(usuario.trim(), clave))
    }
}

class ObtenerSesionGuardadaUseCase(private val repositorio: AuthRepository) {
    suspend operator fun invoke(): Sesion? = repositorio.sesionGuardada()
}

class CerrarSesionUseCase(
    private val repositorio: AuthRepository,
    private val productoRepository: ProductoRepository? = null,
    private val almacenSeguro: AlmacenSeguro? = null
) {
    suspend operator fun invoke(preservarBorrador: Boolean = false) {
        repositorio.cerrarSesion()
        if (!preservarBorrador) {
            productoRepository?.limpiarAlCerrarSesion()
            almacenSeguro?.limpiarBorradorProducto()
            almacenSeguro?.limpiarUltimaSync()
        }
    }
}
