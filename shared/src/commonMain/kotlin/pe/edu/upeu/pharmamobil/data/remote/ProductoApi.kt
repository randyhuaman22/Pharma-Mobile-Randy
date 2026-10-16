package pe.edu.upeu.pharmamobil.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import pe.edu.upeu.pharmamobil.data.remote.dto.CrearProductoRequestDto
import pe.edu.upeu.pharmamobil.data.remote.dto.ErrorServidorDto
import pe.edu.upeu.pharmamobil.data.remote.dto.PaginaProductoDto
import pe.edu.upeu.pharmamobil.data.remote.dto.ProductoDto
import pe.edu.upeu.pharmamobil.domain.model.ErrorSesion
import pe.edu.upeu.pharmamobil.domain.model.OperacionProducto
import pe.edu.upeu.pharmamobil.domain.model.Producto
import pe.edu.upeu.pharmamobil.domain.model.ResultadoEnvio
import pe.edu.upeu.pharmamobil.domain.session.CoordinadorSesion

class ProductoApi(
    private val client: HttpClient,
    private val coordinadorSesion: CoordinadorSesion? = null
) {

    private val jsonError = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun obtenerProductos(limite: Int = 50): List<ProductoDto> {
        val respuestaPaginada = client.get("productos") {
            parameter("tamanio", limite)
        }.body<PaginaProductoDto>()

        return respuestaPaginada.contenido
    }

    suspend fun enviar(producto: Producto): ResultadoEnvio = when (producto.operacion) {
        OperacionProducto.CREAR -> enviarCreacion(producto)
        OperacionProducto.ACTUALIZAR -> enviarActualizacion(producto)
        OperacionProducto.ELIMINAR -> enviarEliminacion(producto.id)
    }

    suspend fun enviarCreacion(producto: Producto): ResultadoEnvio =
        ejecutarEnvio(esperaCuerpoProducto = true) {
            client.post("productos") {
                expectSuccess = false
                contentType(ContentType.Application.Json)
                setBody(producto.aRequestDto())
            }
        }

    suspend fun enviarActualizacion(producto: Producto): ResultadoEnvio =
        ejecutarEnvio(esperaCuerpoProducto = true) {
            client.put("productos/${producto.id}") {
                expectSuccess = false
                contentType(ContentType.Application.Json)
                setBody(producto.aRequestDto())
            }
        }

    suspend fun enviarEliminacion(id: Long): ResultadoEnvio =
        ejecutarEnvio(esperaCuerpoProducto = false) {
            client.delete("productos/$id") {
                expectSuccess = false
            }
        }

    // Compatibilidad con invocaciones previas
    suspend fun registrar(producto: Producto): ResultadoEnvio = enviar(producto)

    private fun Producto.aRequestDto() = CrearProductoRequestDto(
        nombre = nombre,
        precio = precio,
        stock = stock,
        estado = true,
        categoriaId = 1L
    )

    private suspend fun ejecutarEnvio(
        esperaCuerpoProducto: Boolean,
        llamada: suspend () -> HttpResponse
    ): ResultadoEnvio {
        return try {
            val respuesta = llamada()
            when {
                respuesta.status.isSuccess() -> {
                    val idServidor = if (esperaCuerpoProducto) {
                        runCatching { respuesta.body<ProductoDto>().id }.getOrDefault(0L)
                    } else {
                        0L
                    }
                    ResultadoEnvio.Exito(idServidor)
                }

                respuesta.status == HttpStatusCode.Unauthorized -> {
                    coordinadorSesion?.notificar(ErrorSesion.SesionExpirada)
                    ResultadoEnvio.Permanente("Sesión vencida", codigoHttp = 401)
                }

                respuesta.status == HttpStatusCode.Forbidden -> {
                    coordinadorSesion?.notificar(ErrorSesion.SinPermiso)
                    val detalle = leerErrorServidor(respuesta)
                    ResultadoEnvio.Permanente(
                        motivo = detalle?.message ?: "Sin privilegios para modificar productos",
                        codigoHttp = 403
                    )
                }

                respuesta.status == HttpStatusCode.Conflict -> {
                    val detalle = leerErrorServidor(respuesta)
                    val motivo = detalle?.message ?: "Conflicto: ya existe un producto con ese nombre"
                    ResultadoEnvio.Permanente(
                        motivo = motivo,
                        codigoHttp = 409,
                        erroresPorCampo = mapOf("nombre" to motivo)
                    )
                }

                respuesta.status == HttpStatusCode.BadRequest ||
                        respuesta.status == HttpStatusCode.UnprocessableEntity -> {
                    val detalle = leerErrorServidor(respuesta)
                    val erroresCampo = detalle?.validationErrors.orEmpty()
                    val mensajeServidor = detalle?.message
                    val motivo = when {
                        erroresCampo.isNotEmpty() -> erroresCampo.values.joinToString(" · ")
                        !mensajeServidor.isNullOrBlank() -> mensajeServidor
                        else -> "Datos inválidos rechazados por el servidor"
                    }
                    ResultadoEnvio.Permanente(
                        motivo = motivo,
                        codigoHttp = respuesta.status.value,
                        erroresPorCampo = erroresCampo
                    )
                }

                respuesta.status == HttpStatusCode.NotFound -> {
                    val detalle = leerErrorServidor(respuesta)
                    ResultadoEnvio.Permanente(
                        motivo = detalle?.message ?: "Recurso o categoría no encontrada",
                        codigoHttp = 404
                    )
                }

                respuesta.status.value in 500..599 ||
                        respuesta.status == HttpStatusCode.RequestTimeout ->
                    ResultadoEnvio.Transitorio("Servidor no disponible (HTTP ${respuesta.status.value})")

                else ->
                    ResultadoEnvio.Transitorio("Error temporal (HTTP ${respuesta.status.value})")
            }
        } catch (e: Exception) {
            ResultadoEnvio.Transitorio(e.message ?: "Sin conexión con el servidor")
        }
    }

    private suspend fun leerErrorServidor(respuesta: HttpResponse): ErrorServidorDto? {
        val cuerpo = runCatching { respuesta.bodyAsText() }.getOrNull() ?: return null
        if (cuerpo.isBlank()) return null
        return runCatching { jsonError.decodeFromString<ErrorServidorDto>(cuerpo) }.getOrNull()
    }
}
