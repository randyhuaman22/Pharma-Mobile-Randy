package pe.edu.upeu.pharmamobil.domain

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import pe.edu.upeu.pharmamobil.data.local.ProductoLocal
import pe.edu.upeu.pharmamobil.data.remote.ProductoApi
import pe.edu.upeu.pharmamobil.data.remote.dto.LoginResponseDto
import pe.edu.upeu.pharmamobil.data.repository.ProductoRepositorioOffline
import pe.edu.upeu.pharmamobil.db.PharmaDb
import pe.edu.upeu.pharmamobil.domain.model.ErrorSesion
import pe.edu.upeu.pharmamobil.domain.model.OperacionProducto
import pe.edu.upeu.pharmamobil.domain.model.Producto
import pe.edu.upeu.pharmamobil.domain.permiso.EstadoPermiso
import pe.edu.upeu.pharmamobil.domain.permiso.GestorPermisos
import pe.edu.upeu.pharmamobil.domain.permiso.Permiso
import pe.edu.upeu.pharmamobil.domain.port.Notificador
import pe.edu.upeu.pharmamobil.domain.session.CoordinadorSesion
import pe.edu.upeu.pharmamobil.domain.usecase.ProductoInvalidoException
import pe.edu.upeu.pharmamobil.domain.usecase.SinPrivilegioException
import pe.edu.upeu.pharmamobil.domain.usecase.SincronizarProductosUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SincronizacionTest {

    private fun crearBaseDatosEnMemoria(): ProductoLocal {
        val driver = crearDriverEnMemoria()
        return ProductoLocal(PharmaDb(driver))
    }

    private fun armarCasoDeUso(
        motor: MockEngine,
        local: ProductoLocal,
        coordinador: CoordinadorSesion? = null,
        notificador: Notificador? = null
    ): Pair<ProductoRepositorioOffline, SincronizarProductosUseCase> {
        val httpClient = HttpClient(motor) {
            install(ContentNegotiation) { json() }
        }
        val remoto = ProductoApi(httpClient, coordinador)
        val repositorio = ProductoRepositorioOffline(local, remoto, notificador = notificador)
        return repositorio to SincronizarProductosUseCase(repositorio)
    }

    private val productoPrueba = Producto(id = -1L, nombre = "Ibuprofeno", precio = 15.5, stock = 10)

    @Test
    fun unFalloTransitorioSumaIntentoNoMarcaFallida() = runTest {
        val motor = MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }
        val local = crearBaseDatosEnMemoria()
        val (_, caso) = armarCasoDeUso(motor, local)

        val productoPendiente = local.guardarPendiente(productoPrueba, ahora = 1000L)
        val resultado = caso()

        assertTrue(resultado.isFailure)

        val filaLocal = local.porId(productoPendiente.id)!!
        assertEquals(1, filaLocal.intentos)
        assertTrue(filaLocal.producto.pendiente)
        assertFalse(filaLocal.producto.fallida)
        assertEquals(1, local.contarPendientes(ProductoRepositorioOffline.MAX_INTENTOS))
        assertEquals(0, local.contarFallidas(ProductoRepositorioOffline.MAX_INTENTOS))
    }

    @Test
    fun unFalloPermanenteMarcaLaFilaYNoLaReintenta() = runTest {
        var enviosPost = 0
        val motor = MockEngine { request ->
            if (request.method == HttpMethod.Post) {
                enviosPost++
            }
            respondError(HttpStatusCode.Conflict)
        }
        val local = crearBaseDatosEnMemoria()
        val (_, caso) = armarCasoDeUso(motor, local)

        val productoPendiente = local.guardarPendiente(productoPrueba, ahora = 1000L)
        caso()
        caso() // Segunda sincronización no debe reintentar la fila permanente

        val filaFallida = local.porId(productoPendiente.id)!!
        assertEquals(ProductoRepositorioOffline.MAX_INTENTOS, filaFallida.intentos)
        assertTrue(filaFallida.producto.pendiente)
        assertTrue(filaFallida.producto.fallida)
        assertEquals(0, local.contarPendientes(ProductoRepositorioOffline.MAX_INTENTOS))
        assertEquals(1, local.contarFallidas(ProductoRepositorioOffline.MAX_INTENTOS))
        assertEquals(1, enviosPost)

        val observado = local.observar().first().first { it.id == productoPendiente.id }
        assertTrue(observado.fallida)
    }

    @Test
    fun crudActualizaYEliminaOfflineYSincronizaAlRecuperarRed() = runTest {
        val metodosEjecutados = mutableListOf<HttpMethod>()
        var eliminadoEnServidor = false
        val motor = MockEngine { request ->
            metodosEjecutados.add(request.method)
            when (request.method) {
                HttpMethod.Put -> respond(
                    content = """{"id": 10, "nombre": "Ibuprofeno Forte", "precio": 20.0, "stock": 15}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                )
                HttpMethod.Delete -> {
                    eliminadoEnServidor = true
                    respond(content = "", status = HttpStatusCode.NoContent)
                }
                HttpMethod.Get -> respond(
                    content = if (eliminadoEnServidor) {
                        """{"contenido": []}"""
                    } else {
                        """{"contenido": [{"id": 10, "nombre": "Ibuprofeno Forte", "precio": 20.0, "stock": 15}]}"""
                    },
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                )
                else -> respondError(HttpStatusCode.BadRequest)
            }
        }
        val local = crearBaseDatosEnMemoria()
        val (repo, caso) = armarCasoDeUso(motor, local)

        // Simulamos un producto sincronizado con ID 10 en base local
        local.reemplazarSincronizados(listOf(Producto(id = 10L, nombre = "Ibuprofeno", precio = 15.5, stock = 10)))

        // Editamos y verificamos PUT
        local.guardarActualizacionPendiente(
            Producto(id = 10L, nombre = "Ibuprofeno Forte", precio = 20.0, stock = 15),
            ahora = 2000L
        )
        assertEquals(OperacionProducto.ACTUALIZAR, local.porId(10L)?.producto?.operacion)
        val resPut = caso()
        assertTrue(resPut.isSuccess)
        assertTrue(HttpMethod.Put in metodosEjecutados)

        // Eliminamos offline y verificamos DELETE
        local.marcarEliminadoPendiente(10L, ahora = 3000L)
        assertTrue(local.observar().first().none { it.id == 10L })
        val resDelete = caso()
        assertTrue(resDelete.isSuccess)
        assertTrue(HttpMethod.Delete in metodosEjecutados)
        assertNull(local.porId(10L))
        assertEquals(0, repo.observarPendientes().first())
    }

    @Test
    fun errorDeValidacionDelServidorLlegaAlCampoExacto() = runTest {
        val motor = MockEngine {
            respond(
                content = """{"status":400,"message":"Existen errores de validación","validationErrors":{"nombre":"El nombre debe tener entre 3 y 150 caracteres"}}""",
                status = HttpStatusCode.BadRequest,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            )
        }
        val local = crearBaseDatosEnMemoria()
        val (repo, _) = armarCasoDeUso(motor, local)

        val ex = assertFailsWith<ProductoInvalidoException> {
            repo.registrar(Producto(id = 0L, nombre = "AB", precio = 10.0, stock = 5))
        }
        assertEquals("El nombre debe tener entre 3 y 150 caracteres", ex.errores.nombre)
        assertEquals(0, local.contarPendientes())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun error403NotificaSinPrivilegioYNoCierraSesion() = runTest {
        val coordinador = CoordinadorSesion()
        val recibidos = mutableListOf<ErrorSesion>()
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            coordinador.eventos.collect { recibidos.add(it) }
        }
        val motor = MockEngine {
            respond(
                content = """{"status":403,"message":"No tiene permisos para realizar esta operación"}""",
                status = HttpStatusCode.Forbidden,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            )
        }
        val local = crearBaseDatosEnMemoria()
        val (repo, _) = armarCasoDeUso(motor, local, coordinador)

        assertFailsWith<SinPrivilegioException> {
            repo.registrar(Producto(id = 0L, nombre = "Amoxicilina", precio = 12.0, stock = 8))
        }
        assertEquals(listOf<ErrorSesion>(ErrorSesion.SinPermiso), recibidos)
        job.cancel()
    }

    @Test
    fun conflictoDeTimestampGanaElServidorMasReciente() = runTest {
        val local = crearBaseDatosEnMemoria()
        val productoLocal = local.guardarPendiente(productoPrueba, ahora = 1_000_000L)
        local.confirmar(productoLocal.id, 50L)
        local.guardarActualizacionPendiente(
            Producto(id = 50L, nombre = "Version Local Antigua", precio = 10.0, stock = 5),
            ahora = 1_500_000L
        )

        // Servidor reporta modificación en 2026 (timestamp muy superior a 1_500_000L)
        val conflictos = local.reemplazarSincronizados(
            listOf(
                Producto(
                    id = 50L,
                    nombre = "Version Servidor Mas Reciente",
                    precio = 12.0,
                    stock = 9,
                    actualizadoEn = 1_795_000_000_000L
                )
            )
        )

        assertEquals(1, conflictos)
        val final = local.porId(50L)!!
        assertEquals("Version Servidor Mas Reciente", final.producto.nombre)
        assertFalse(final.producto.pendiente)
    }

    @Test
    fun gestorPermisosFalsoModelaLosTresEstadosSinDispositivo() = runTest {
        val fakePermisos = object : GestorPermisos {
            private val estados = mutableMapOf(
                Permiso.NOTIFICACIONES to EstadoPermiso.Denegado,
                Permiso.CAMARA to EstadoPermiso.DenegadoParaSiempre
            )
            var ajustesAbiertos = false

            override suspend fun estado(permiso: Permiso): EstadoPermiso =
                estados[permiso] ?: EstadoPermiso.Denegado

            override suspend fun solicitar(permiso: Permiso): EstadoPermiso {
                val actual = estado(permiso)
                val siguiente = when (actual) {
                    EstadoPermiso.Concedido -> EstadoPermiso.Concedido
                    EstadoPermiso.Denegado -> EstadoPermiso.Concedido
                    EstadoPermiso.DenegadoParaSiempre -> EstadoPermiso.DenegadoParaSiempre
                }
                estados[permiso] = siguiente
                return siguiente
            }

            override fun abrirAjustes() {
                ajustesAbiertos = true
            }
        }

        assertEquals(EstadoPermiso.Denegado, fakePermisos.estado(Permiso.NOTIFICACIONES))
        assertEquals(EstadoPermiso.Concedido, fakePermisos.solicitar(Permiso.NOTIFICACIONES))
        assertEquals(EstadoPermiso.DenegadoParaSiempre, fakePermisos.estado(Permiso.CAMARA))

        fakePermisos.abrirAjustes()
        assertTrue(fakePermisos.ajustesAbiertos)
    }

    @Test
    fun sincronizarFiltraProductosInactivosYNotificaEnviosYStockBajo() = runTest {
        var notificadoEnviadas = 0
        var notificadoStockBajo = 0
        val fakeNotificador = object : Notificador {
            override fun notificarSincronizacion(enviadas: Int, stockBajo: Int) {
                notificadoEnviadas = enviadas
                notificadoStockBajo = stockBajo
            }
        }
        val motor = MockEngine { request ->
            when (request.method) {
                HttpMethod.Post -> respond(
                    content = """{"id": 25, "nombre": "Azitromicina", "precio": 18.0, "stock": 4, "estado": true}""",
                    status = HttpStatusCode.Created,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                )
                HttpMethod.Get -> respond(
                    content = """{"contenido": [
                        {"id": 25, "nombre": "Azitromicina", "precio": 18.0, "stock": 4, "estado": true},
                        {"id": 99, "nombre": "Producto Eliminado", "precio": 10.0, "stock": 15, "estado": false}
                    ]}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                )
                else -> respondError(HttpStatusCode.BadRequest)
            }
        }
        val local = crearBaseDatosEnMemoria()
        val (_, caso) = armarCasoDeUso(motor, local, notificador = fakeNotificador)

        local.guardarPendiente(Producto(id = -1L, nombre = "Azitromicina", precio = 18.0, stock = 4), ahora = 1000L)
        val res = caso()

        assertTrue(res.isSuccess)
        val activos = local.observar().first()
        assertEquals(1, activos.size)
        assertEquals(25L, activos.single().id)
        assertEquals(1, notificadoEnviadas)
        assertEquals(1, notificadoStockBajo)
    }

    @Test
    fun loginResponseDtoLeeNombreDesdeEmpleadoNombreEnAuthMe() {
        val dto = LoginResponseDto(
            username = "admin",
            empleadoNombre = "Henry Ticona Flores",
            permisos = listOf("CATALOGO_LEER", "CATALOGO_ESCRIBIR")
        )
        val sesion = dto.aSesion(tokenActual = "jwt-demo")
        assertEquals("Henry Ticona Flores", sesion.nombreCompleto)
        assertTrue(sesion.puede("CATALOGO_ESCRIBIR"))
    }
}
