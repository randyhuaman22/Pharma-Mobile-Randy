package pe.edu.upeu.pharmamobil.data.repository

import pe.edu.upeu.pharmamobil.data.remote.ClienteApi
import pe.edu.upeu.pharmamobil.data.remote.dto.ClienteResponseDto
import pe.edu.upeu.pharmamobil.domain.model.Cliente
import pe.edu.upeu.pharmamobil.domain.repository.ClienteRepository

class ClienteRepositorioRest(
    private val api: ClienteApi
) : ClienteRepository {

    override suspend fun registrar(cliente: Cliente): Cliente =
        api.crear(cliente).aDominio()

    override suspend fun listar(): List<Cliente> =
        api.listar().filter { it.estado }.map { it.aDominio() }

    private fun ClienteResponseDto.aDominio(): Cliente = Cliente(
        id = id,
        nombre = "$nombres $apellidos".trim().ifBlank { nombres },
        correo = email,
        telefono = telefono,
        dni = dni,
        apellidos = apellidos,
        direccion = direccion
    )
}
