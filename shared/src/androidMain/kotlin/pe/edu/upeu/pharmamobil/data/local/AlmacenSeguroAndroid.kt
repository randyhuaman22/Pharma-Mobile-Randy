package pe.edu.upeu.pharmamobil.data.local

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class AlmacenSeguroAndroid(contexto: Context) : AlmacenSeguro {

    private val llave = MasterKey.Builder(contexto)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        contexto,
        "sesion_segura",
        llave,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    override fun guardarToken(token: String) {
        prefs.edit().putString(CLAVE_TOKEN, token).apply()
    }

    override fun leerToken(): String? = prefs.getString(CLAVE_TOKEN, null)

    override fun borrarToken() {
        prefs.edit().remove(CLAVE_TOKEN).apply()
    }

    override fun guardarModoOscuro(activo: Boolean) {
        prefs.edit().putBoolean(CLAVE_TEMA, activo).apply()
    }

    override fun leerModoOscuro(): Boolean = prefs.getBoolean(CLAVE_TEMA, false)

    override fun guardarUltimaSync(epochMillis: Long) {
        prefs.edit().putLong(CLAVE_ULTIMA_SYNC, epochMillis).apply()
    }

    override fun leerUltimaSync(): Long? =
        if (prefs.contains(CLAVE_ULTIMA_SYNC)) prefs.getLong(CLAVE_ULTIMA_SYNC, 0L) else null

    override fun limpiarUltimaSync() {
        prefs.edit().remove(CLAVE_ULTIMA_SYNC).apply()
    }

    override fun guardarBorradorProducto(borrador: BorradorProducto) {
        prefs.edit()
            .putString(CLAVE_BORRADOR_NOMBRE, borrador.nombre)
            .putString(CLAVE_BORRADOR_PRECIO, borrador.precio)
            .putString(CLAVE_BORRADOR_STOCK, borrador.stock)
            .apply()
    }

    override fun leerBorradorProducto(): BorradorProducto? {
        val nombre = prefs.getString(CLAVE_BORRADOR_NOMBRE, null).orEmpty()
        val precio = prefs.getString(CLAVE_BORRADOR_PRECIO, null).orEmpty()
        val stock = prefs.getString(CLAVE_BORRADOR_STOCK, null).orEmpty()
        if (nombre.isBlank() && precio.isBlank() && stock.isBlank()) return null
        return BorradorProducto(nombre = nombre, precio = precio, stock = stock)
    }

    override fun limpiarBorradorProducto() {
        prefs.edit()
            .remove(CLAVE_BORRADOR_NOMBRE)
            .remove(CLAVE_BORRADOR_PRECIO)
            .remove(CLAVE_BORRADOR_STOCK)
            .apply()
    }

    private companion object {
        const val CLAVE_TOKEN = "jwt"
        const val CLAVE_TEMA = "modo_oscuro"
        const val CLAVE_ULTIMA_SYNC = "ultima_sync"
        const val CLAVE_BORRADOR_NOMBRE = "borrador_prod_nombre"
        const val CLAVE_BORRADOR_PRECIO = "borrador_prod_precio"
        const val CLAVE_BORRADOR_STOCK = "borrador_prod_stock"
    }
}
