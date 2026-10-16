package pe.edu.upeu.pharmamobil.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpResponseValidator
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logging
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import pe.edu.upeu.pharmamobil.data.local.AlmacenSeguro
import pe.edu.upeu.pharmamobil.domain.model.ErrorSesion
import pe.edu.upeu.pharmamobil.domain.session.CoordinadorSesion

fun crearHttpClient(
    motor: HttpClientEngine,
    almacen: AlmacenSeguro,
    esDepuracion: Boolean = true,
    configuracion: ConfiguracionApi = ConfiguracionApi(),
    coordinadorSesion: CoordinadorSesion? = null
): HttpClient = HttpClient(motor) {

    // Mantenemos true para que EjecutarLlamada / Repositorio atrape 401 y 403
    expectSuccess = true

    install(ContentNegotiation) {
        json(Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        })
    }

    install(HttpTimeout) {
        requestTimeoutMillis = 15000
        connectTimeoutMillis = 10000
    }

    defaultRequest {
        val base = if (configuracion.urlBase.endsWith("/")) configuracion.urlBase else "${configuracion.urlBase}/"
        url(base)
        contentType(ContentType.Application.Json)
    }

    install(Auth) {
        bearer {
            loadTokens {
                almacen.leerToken()?.let { BearerTokens(it, "") }
            }
            sendWithoutRequest { peticion ->
                !peticion.url.encodedPath.endsWith("/auth/login")
            }
        }
    }

    HttpResponseValidator {
        handleResponseExceptionWithRequest { cause, request ->
            val respuesta = (cause as? ResponseException)?.response ?: return@handleResponseExceptionWithRequest
            val ruta = request.url.encodedPath
            if (!ruta.endsWith("/auth/login") && !ruta.endsWith("/auth/me")) {
                when (respuesta.status) {
                    HttpStatusCode.Unauthorized -> coordinadorSesion?.notificar(ErrorSesion.SesionExpirada)
                    HttpStatusCode.Forbidden -> coordinadorSesion?.notificar(ErrorSesion.SinPermiso)
                }
            }
        }
    }

    install(Logging) {
        level = if (esDepuracion) LogLevel.HEADERS else LogLevel.NONE
        sanitizeHeader { nombre -> nombre == HttpHeaders.Authorization }
    }
}
