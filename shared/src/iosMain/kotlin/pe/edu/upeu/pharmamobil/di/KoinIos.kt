package pe.edu.upeu.pharmamobil.di

import org.koin.dsl.module
import pe.edu.upeu.pharmamobil.data.remote.ConfiguracionApi
import platform.Foundation.NSBundle

/**
 * Punto de arranque de Koin para iOS. Se invoca desde iOSApp.swift.
 *
 * Kotlin/Native antepone "do" a las funciones cuyo nombre empieza con "init",
 * asi que del lado Swift esta funcion se llama KoinIosKt.doInitKoinIos().
 */
fun initKoinIos() {
    val urlPlist = (NSBundle.mainBundle.objectForInfoDictionaryKey("API_BASE_URL") as? String)
        ?.takeIf { it.isNotBlank() && !it.contains("$(") }
        ?: ConfiguracionApi.URL_POR_DEFECTO

    initKoin {
        modules(module {
            single { ConfiguracionApi(urlPlist) }
        })
    }
}
