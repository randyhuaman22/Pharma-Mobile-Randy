package pe.edu.upeu.pharmamobil.platform

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import pe.edu.upeu.pharmamobil.domain.port.Notificador

class NotificadorAndroid(private val contexto: Context) : Notificador {

    override fun notificarSincronizacion(enviadas: Int, stockBajo: Int) {
        if (enviadas <= 0 && stockBajo <= 0) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permitido = ContextCompat.checkSelfPermission(
                contexto,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!permitido) return
        }

        val manager = contexto.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canal = NotificationChannel(
                CANAL_ID,
                "Sincronización PharmaMobil",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Avisos de sincronización offline y alertas de reposición de stock"
            }
            manager.createNotificationChannel(canal)
        }

        val partes = buildList {
            if (enviadas > 0) add("$enviadas cambio(s) sincronizado(s) con PharmaSoft")
            if (stockBajo > 0) add("$stockBajo producto(s) requieren reposición")
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(contexto, CANAL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(contexto)
        }

        val notificacion = builder
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setContentTitle("PharmaMobil")
            .setContentText(partes.joinToString(" · "))
            .setAutoCancel(true)
            .build()

        manager.notify(NOTIFICACION_ID, notificacion)
    }

    private companion object {
        const val CANAL_ID = "pharmamobil_sync"
        const val NOTIFICACION_ID = 1401
    }
}
