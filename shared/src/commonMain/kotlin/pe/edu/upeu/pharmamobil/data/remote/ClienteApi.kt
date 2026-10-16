package pe.edu.upeu.pharmamobil.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import pe.edu.upeu.pharmamobil.data.remote.dto.ClienteRequestDto
import pe.edu.upeu.pharmamobil.data.remote.dto.ClienteResponseDto
import pe.edu.upeu.pharmamobil.data.remote.dto.ErrorServidorDto
import pe.edu.upeu.pharmamobil.data.remote.dto.PaginaClienteDto
import pe.edu.upeu.pharmamobil.domain.model.Cliente
import pe.edu.upeu.pharmamobil.domain.model.ErrorSesion
import pe.edu.upeu.pharmamobil.domain.session.CoordinadorSesion
import pe.edu.upeu.pharmamobil.domain.usecase.ClienteInvalidoException
import pe.edu.upeu.pharmamobil.domain.usecase.ErroresDeCliente
import pe.edu.upeu.pharmamobil.domain.usecase.SinPrivilegioException

class ClienteApi(
    private val client: HttpClient,
    private val coordinadorSesion: CoordinadorSesion? = null
) {
    private val jsonError = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun listar(limite: Int = 50): List<ClienteResponseDto> {
        val respuesta = client.get("clientes") {
            expectSuccess = false
            parameter("tamanio", limite)
        }
        when {
            respuesta.status.isSuccess() -> return respuesta.body<PaginaClienteDto>().contenido
            respuesta.status == HttpStatusCode.Unauthorized -> {
                coordinadorSesion?.notificar(ErrorSesion.SesionExpirada)
                throw IllegalStateException("Sesión vencida")
            }
            respuesta.status == HttpStatusCode.Forbidden -> {
                coordinadorSesion?.notificar(ErrorSesion.SinPermiso)
                throw SinPrivilegioException("Sin privilegios para consultar clientes")
            }
            else -> throw IllegalStateException("No se pudieron cargar los clientes (HTTP ${respuesta.status.value})")
        }
    }

    suspend fun crear(cliente: Cliente): ClienteResponseDto {
        val (nombres, apellidos) = resolverNombresYApellidos(cliente.nombre, cliente.apellidos)
        val dniFinal = cliente.dni.ifBlank { generarDniTemporal(cliente) }

        val respuesta = client.post("clientes") {
            expectSuccess = false
            contentType(ContentType.Application.Json)
            setBody(
                ClienteRequestDto(
                    dni = dniFinal,
                    nombres = nombres,
                    apellidos = apellidos,
                    email = cliente.correo,
                    telefono = cliente.telefono,
                    direccion = cliente.direccion,
                    estado = true
                )
            )
        }

        if (respuesta.status.isSuccess()) {
            return respuesta.body()
        }

        val cuerpo = runCatching { respuesta.bodyAsText() }.getOrNull().orEmpty()
        val detalle = runCatching { jsonError.decodeFromString<ErrorServidorDto>(cuerpo) }.getOrNull()

        when (respuesta.status) {
            HttpStatusCode.Unauthorized -> {
                coordinadorSesion?.notificar(ErrorSesion.SesionExpirada)
                throw IllegalStateException("Sesión vencida")
            }
            HttpStatusCode.Forbidden -> {
                coordinadorSesion?.notificar(ErrorSesion.SinPermiso)
                throw SinPrivilegioException(detalle?.message ?: "Sin privilegios para registrar clientes")
            }
            HttpStatusCode.BadRequest, HttpStatusCode.UnprocessableEntity -> {
                val campos = detalle?.validationErrors.orEmpty()
                if (campos.isNotEmpty()) {
                    throw ClienteInvalidoException(
                        ErroresDeCliente(
                            nombre = campos["nombres"] ?: campos["apellidos"],
                            correo = campos["email"],
                            telefono = campos["telefono"],
                            dni = campos["dni"]
                        )
                    )
                }
                throw IllegalStateException(detalle?.message ?: "Datos inválidos rechazados por el servidor")
            }
            HttpStatusCode.Conflict -> {
                val msg = detalle?.message ?: "El cliente ya existe en el sistema"
                throw ClienteInvalidoException(ErroresDeCliente(correo = msg))
            }
            else -> throw IllegalStateException(detalle?.message ?: "Error del servidor (HTTP ${respuesta.status.value})")
        }
    }

    private fun resolverNombresYApellidos(nombre: String, apellidos: String): Pair<String, String> {
        val limpio = nombre.trim()
        if (apellidos.isNotBlank()) return limpio to apellidos.trim()
        val partes = limpio.split(Regex("\\s+"), limit = 2)
        val n = partes.getOrElse(0) { limpio }.padEnd(2, '.')
        val a = partes.getOrNull(1)?.takeIf { it.length >= 2 } ?: "Cliente"
        return n to a
    }

    private fun generarDniTemporal(cliente: Cliente): String {
        val hash = (cliente.correo.hashCode().toLong() and 0x7FFFFFFFL) % 90_000_000L + 10_000_000L
        return hash.toString().padStart(8, '0').take(8)
    }
}
