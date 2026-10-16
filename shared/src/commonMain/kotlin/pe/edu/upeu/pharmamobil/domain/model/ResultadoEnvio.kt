package pe.edu.upeu.pharmamobil.domain.model

sealed interface ResultadoEnvio {
    data class Exito(val idServidor: Long) : ResultadoEnvio
    data class Transitorio(val motivo: String) : ResultadoEnvio
    data class Permanente(
        val motivo: String,
        val codigoHttp: Int = 0,
        val erroresPorCampo: Map<String, String> = emptyMap()
    ) : ResultadoEnvio
}

data class ResumenSync(
    val enviadas: Int = 0,
    val fallidas: Int = 0,
    val pendientes: Int = 0,
    val conflictos: Int = 0
)
