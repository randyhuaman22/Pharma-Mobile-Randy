package pe.edu.upeu.pharmamobil.data.remote

data class ConfiguracionApi(
    val urlBase: String = URL_POR_DEFECTO
) {
    companion object {
        const val URL_POR_DEFECTO = "http://10.0.2.2:8080/api/v1/"
    }
}
