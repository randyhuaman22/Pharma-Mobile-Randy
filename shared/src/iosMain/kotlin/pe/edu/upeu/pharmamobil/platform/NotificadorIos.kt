package pe.edu.upeu.pharmamobil.platform

import pe.edu.upeu.pharmamobil.domain.port.Notificador

class NotificadorIos : Notificador {
    override fun notificarSincronizacion(enviadas: Int, stockBajo: Int) {
        // Implementación delegada para iOS
    }
}
