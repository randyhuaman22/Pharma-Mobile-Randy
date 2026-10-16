package pe.edu.upeu.pharmamobil.data.local

data class BorradorProducto(
    val nombre: String,
    val precio: String,
    val stock: String
)

interface AlmacenSeguro {
    fun guardarToken(token: String)
    fun leerToken(): String?
    fun borrarToken()

    fun guardarModoOscuro(activo: Boolean) {}
    fun leerModoOscuro(): Boolean = false

    fun guardarUltimaSync(epochMillis: Long) {}
    fun leerUltimaSync(): Long? = null
    fun limpiarUltimaSync() {}

    fun guardarBorradorProducto(borrador: BorradorProducto) {}
    fun leerBorradorProducto(): BorradorProducto? = null
    fun limpiarBorradorProducto() {}
}
