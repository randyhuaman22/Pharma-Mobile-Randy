package pe.edu.upeu.pharmamobil.domain.port

interface Notificador {
    fun notificarSincronizacion(enviadas: Int, stockBajo: Int)
}
