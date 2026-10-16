package pe.edu.upeu.pharmamobil.domain.usecase

import pe.edu.upeu.pharmamobil.domain.model.Cliente
import pe.edu.upeu.pharmamobil.domain.repository.ClienteRepository

private val CORREO_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
private val TELEFONO_REGEX = Regex("^[0-9]{6,9}$")
private val DNI_REGEX = Regex("^[0-9]{8}$")

data class ErroresDeCliente(
    val nombre: String? = null,
    val correo: String? = null,
    val telefono: String? = null,
    val dni: String? = null
) {
    val hayErrores: Boolean
        get() = nombre != null || correo != null || telefono != null || dni != null
}

class ClienteInvalidoException(
    val errores: ErroresDeCliente
) : IllegalArgumentException("Los datos del cliente no cumplen las reglas del negocio")

class RegistrarClienteUseCase(
    private val clienteRepository: ClienteRepository
) {
    suspend operator fun invoke(
        nombre: String,
        correo: String,
        telefono: String,
        dni: String = "",
        apellidos: String = ""
    ): Result<Cliente> {
        val errores = ErroresDeCliente(
            nombre = validarNombre(nombre),
            correo = validarCorreo(correo),
            telefono = validarTelefono(telefono),
            dni = validarDni(dni)
        )

        if (errores.hayErrores) {
            return Result.failure(ClienteInvalidoException(errores))
        }

        return resultadoDe {
            clienteRepository.registrar(
                Cliente(
                    id = 0L,
                    nombre = nombre.trim(),
                    correo = correo.trim(),
                    telefono = telefono.trim().ifBlank { null },
                    dni = dni.trim(),
                    apellidos = apellidos.trim()
                )
            )
        }
    }

    private fun validarNombre(nombre: String): String? =
        if (nombre.isBlank()) "El nombre es obligatorio" else null

    private fun validarCorreo(correo: String): String? = when {
        correo.isBlank() -> "El correo es obligatorio"
        !CORREO_REGEX.matches(correo.trim()) -> "El correo no tiene un formato válido"
        else -> null
    }

    private fun validarTelefono(telefono: String): String? =
        if (telefono.isNotBlank() && !TELEFONO_REGEX.matches(telefono.trim())) {
            "El teléfono debe tener entre 6 y 9 dígitos"
        } else {
            null
        }

    private fun validarDni(dni: String): String? =
        if (dni.isNotBlank() && !DNI_REGEX.matches(dni.trim())) {
            "El DNI debe tener exactamente 8 dígitos"
        } else {
            null
        }
}
