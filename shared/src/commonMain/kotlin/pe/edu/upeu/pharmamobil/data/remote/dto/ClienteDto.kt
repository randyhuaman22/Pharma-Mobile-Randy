package pe.edu.upeu.pharmamobil.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
data class ClienteRequestDto(
    val dni: String,
    val nombres: String,
    val apellidos: String,
    val email: String,
    val telefono: String? = null,
    val direccion: String? = null,
    val estado: Boolean = true
)

@Serializable
data class ClienteResponseDto(
    val id: Long,
    val dni: String = "",
    val nombres: String,
    val apellidos: String = "",
    val email: String,
    val telefono: String? = null,
    val direccion: String? = null,
    val estado: Boolean = true
)

@Serializable
data class PaginaClienteDto(
    val contenido: List<ClienteResponseDto>
)
