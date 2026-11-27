package pe.edu.upeu.pharmamobil.di

import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import pe.edu.upeu.pharmamobil.data.firebase.TelemetriaFirebase
import pe.edu.upeu.pharmamobil.data.local.CreadorDeDriver
import pe.edu.upeu.pharmamobil.data.local.ProductoLocal
import pe.edu.upeu.pharmamobil.data.remote.ClienteApi
import pe.edu.upeu.pharmamobil.data.remote.ConfiguracionApi
import pe.edu.upeu.pharmamobil.data.remote.ProductoApi
import pe.edu.upeu.pharmamobil.data.remote.crearHttpClient
import pe.edu.upeu.pharmamobil.data.repository.AuthRepositorioRest
import pe.edu.upeu.pharmamobil.data.repository.ClienteRepositorioRest
import pe.edu.upeu.pharmamobil.data.repository.ProductoRepositorioOffline
import pe.edu.upeu.pharmamobil.db.PharmaDb
import pe.edu.upeu.pharmamobil.domain.port.Telemetria
import pe.edu.upeu.pharmamobil.domain.repository.AuthRepository
import pe.edu.upeu.pharmamobil.domain.repository.ClienteRepository
import pe.edu.upeu.pharmamobil.domain.repository.ProductoRepository
import pe.edu.upeu.pharmamobil.domain.session.CoordinadorSesion
import pe.edu.upeu.pharmamobil.domain.usecase.ActualizarProductoUseCase
import pe.edu.upeu.pharmamobil.domain.usecase.CerrarSesionUseCase
import pe.edu.upeu.pharmamobil.domain.usecase.EliminarProductoUseCase
import pe.edu.upeu.pharmamobil.domain.usecase.IniciarSesionUseCase
import pe.edu.upeu.pharmamobil.domain.usecase.ListarClientesUseCase
import pe.edu.upeu.pharmamobil.domain.usecase.ListarProductosUseCase
import pe.edu.upeu.pharmamobil.domain.usecase.ObtenerSesionGuardadaUseCase
import pe.edu.upeu.pharmamobil.domain.usecase.RegistrarClienteUseCase
import pe.edu.upeu.pharmamobil.domain.usecase.RegistrarProductoUseCase
import pe.edu.upeu.pharmamobil.domain.usecase.SincronizarProductosUseCase
import pe.edu.upeu.pharmamobil.presentation.cliente.ClienteViewModel
import pe.edu.upeu.pharmamobil.presentation.detalle.DetalleProductoViewModel
import pe.edu.upeu.pharmamobil.presentation.producto.ProductoViewModel
import pe.edu.upeu.pharmamobil.presentation.sesion.SesionViewModel

val dataModule = module {
    single { ConfiguracionApi() }
    single { CoordinadorSesion() }

    single {
        crearHttpClient(
            motor = get(),
            almacen = get(),
            configuracion = get(),
            coordinadorSesion = get()
        )
    }
    single { ProductoApi(client = get(), coordinadorSesion = get()) }
    single { ClienteApi(client = get(), coordinadorSesion = get()) }

    // 1. Base de datos SQLDelight
    single { PharmaDb(get<CreadorDeDriver>().crear()) }

    // 2. Capa local que traduce SQLite a Dominio
    single { ProductoLocal(base = get()) }

    // 3. Repositorios conectados al backend y SQLite
    single<ProductoRepository> {
        ProductoRepositorioOffline(
            local = get(),
            remoto = get(),
            telemetria = get(),
            notificador = getOrNull()
        )
    }
    single<ClienteRepository> { ClienteRepositorioRest(api = get()) }

    // Repositorio de Autenticación JWT
    single<AuthRepository> { AuthRepositorioRest(cliente = get(), almacen = get()) }
    single<Telemetria> { TelemetriaFirebase() }
}

val domainModule = module {
    factory { RegistrarProductoUseCase(get()) }
    factory { ActualizarProductoUseCase(get()) }
    factory { EliminarProductoUseCase(get()) }
    factory { ListarProductosUseCase(get()) }
    factory { SincronizarProductosUseCase(get()) }

    factory { RegistrarClienteUseCase(get()) }
    factory { ListarClientesUseCase(get()) }

    // Casos de uso de Sesión
    factory { IniciarSesionUseCase(get()) }
    factory { ObtenerSesionGuardadaUseCase(get()) }
    factory {
        CerrarSesionUseCase(
            repositorio = get(),
            productoRepository = getOrNull(),
            almacenSeguro = getOrNull()
        )
    }
}

val presentationModule = module {
    viewModel {
        ProductoViewModel(
            registrarProducto = get(),
            listarProductos = get(),
            sincronizarProductos = get(),
            repository = get(),
            actualizarProducto = getOrNull(),
            eliminarProducto = getOrNull(),
            almacenSeguro = getOrNull()
        )
    }
    viewModelOf(::ClienteViewModel)
    viewModelOf(::DetalleProductoViewModel)
    viewModelOf(::SesionViewModel)
}

expect val platformModule: Module

fun initKoin(configuracionAdicional: KoinApplication.() -> Unit = {}) {
    startKoin {
        allowOverride(true)
        modules(
            dataModule,
            domainModule,
            presentationModule,
            platformModule
        )
        configuracionAdicional()
    }
}
