package pe.edu.upeu.pharmamobil.data.local

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSUserDefaults

@OptIn(ExperimentalForeignApi::class)
class AlmacenSeguroIos : AlmacenSeguro {

    private val defaults = NSUserDefaults.standardUserDefaults

    override fun guardarToken(token: String) {
        defaults.setObject(token, forKey = CLAVE_TOKEN)
    }

    override fun leerToken(): String? = defaults.stringForKey(CLAVE_TOKEN)

    override fun borrarToken() {
        defaults.removeObjectForKey(CLAVE_TOKEN)
    }

    override fun guardarModoOscuro(activo: Boolean) {
        defaults.setBool(activo, forKey = CLAVE_TEMA)
    }

    override fun leerModoOscuro(): Boolean = defaults.boolForKey(CLAVE_TEMA)

    override fun guardarUltimaSync(epochMillis: Long) {
        defaults.setDouble(epochMillis.toDouble(), forKey = CLAVE_ULTIMA_SYNC)
    }

    override fun leerUltimaSync(): Long? {
        val valor = defaults.objectForKey(CLAVE_ULTIMA_SYNC) ?: return null
        return (valor as? Number)?.toLong()
    }

    override fun limpiarUltimaSync() {
        defaults.removeObjectForKey(CLAVE_ULTIMA_SYNC)
    }

    override fun guardarBorradorProducto(borrador: BorradorProducto) {
        defaults.setObject(borrador.nombre, forKey = CLAVE_BORRADOR_NOMBRE)
        defaults.setObject(borrador.precio, forKey = CLAVE_BORRADOR_PRECIO)
        defaults.setObject(borrador.stock, forKey = CLAVE_BORRADOR_STOCK)
    }

    override fun leerBorradorProducto(): BorradorProducto? {
        val nombre = defaults.stringForKey(CLAVE_BORRADOR_NOMBRE).orEmpty()
        val precio = defaults.stringForKey(CLAVE_BORRADOR_PRECIO).orEmpty()
        val stock = defaults.stringForKey(CLAVE_BORRADOR_STOCK).orEmpty()
        if (nombre.isBlank() && precio.isBlank() && stock.isBlank()) return null
        return BorradorProducto(nombre = nombre, precio = precio, stock = stock)
    }

    override fun limpiarBorradorProducto() {
        defaults.removeObjectForKey(CLAVE_BORRADOR_NOMBRE)
        defaults.removeObjectForKey(CLAVE_BORRADOR_PRECIO)
        defaults.removeObjectForKey(CLAVE_BORRADOR_STOCK)
    }

    private companion object {
        const val CLAVE_TOKEN = "pharmamobil_jwt"
        const val CLAVE_TEMA = "pharmamobil_modo_oscuro"
        const val CLAVE_ULTIMA_SYNC = "pharmamobil_ultima_sync"
        const val CLAVE_BORRADOR_NOMBRE = "pharmamobil_borrador_nombre"
        const val CLAVE_BORRADOR_PRECIO = "pharmamobil_borrador_precio"
        const val CLAVE_BORRADOR_STOCK = "pharmamobil_borrador_stock"
    }
}
