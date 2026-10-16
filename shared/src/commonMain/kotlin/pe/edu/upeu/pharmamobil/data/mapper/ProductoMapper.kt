package pe.edu.upeu.pharmamobil.data.mapper

import pe.edu.upeu.pharmamobil.data.remote.dto.ProductoDto
import pe.edu.upeu.pharmamobil.domain.model.Producto

fun ProductoDto.toDomain(): Producto {
    val precioLimpio = if (precio > 0) precio else 1.0
    val nombreLimpio = if (nombre.isNotBlank()) nombre else "Producto sin nombre"

    return Producto(
        id = id,
        nombre = nombreLimpio,
        precio = precioLimpio,
        stock = stock,
        actualizadoEn = parsearFechaIsoAMillis(fechaModificacion)
    )
}

internal fun parsearFechaIsoAMillis(iso: String?): Long {
    if (iso.isNullOrBlank()) return 0L
    val partes = iso.trim().split("T")
    if (partes.size < 2) return 0L
    val fecha = partes[0].split("-")
    val horaBase = partes[1].substringBefore(".").substringBefore("Z").substringBefore("+")
    val hora = horaBase.split(":")
    if (fecha.size != 3 || hora.size < 2) return 0L

    val anioOriginal = fecha[0].toLongOrNull() ?: return 0L
    val mes = fecha[1].toIntOrNull() ?: return 0L
    val dia = fecha[2].toIntOrNull() ?: return 0L
    val hh = hora[0].toLongOrNull() ?: 0L
    val mm = hora[1].toLongOrNull() ?: 0L
    val ss = hora.getOrNull(2)?.toLongOrNull() ?: 0L

    val y = if (mes <= 2) anioOriginal - 1 else anioOriginal
    val era = (if (y >= 0) y else y - 399) / 400
    val yoe = y - era * 400
    val doy = (153 * (mes + if (mes > 2) -3 else 9) + 2) / 5 + dia - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    val diasDesdeEpoch = era * 146097 + doe - 719468
    return (diasDesdeEpoch * 86_400L + hh * 3_600L + mm * 60L + ss) * 1_000L
}
