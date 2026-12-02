package com.example.appiot

import android.content.Context
import org.json.JSONObject

class SyncManager(context: Context) {

    private val appContext: Context = context.applicationContext
    private val dbHelper = SyntraDbHelper(appContext)
    private val apiClient = ApiClient.getInstance(appContext)

    fun sincronizarSiHayConexion(
        onComplete: (enviados: Int, pendientesRestantes: Int) -> Unit = { _, _ -> }
    ) {
        if (!apiClient.tieneConexionRed()) {
            onComplete(0, dbHelper.obtenerColaSync().size)
            return
        }

        val pendientes = dbHelper.obtenerColaSync()
        if (pendientes.isEmpty()) {
            refrescarUsuariosDesdeServidor {
                onComplete(0, 0)
            }
            return
        }

        procesarColaSecuencial(
            cola = pendientes,
            indice = 0,
            enviados = 0,
            onDone = { totalEnviados ->
                val restantes = dbHelper.obtenerColaSync().size
                if (restantes == 0) {
                    refrescarUsuariosDesdeServidor {
                        onComplete(totalEnviados, 0)
                    }
                } else {
                    onComplete(totalEnviados, restantes)
                }
            }
        )
    }

    private fun procesarColaSecuencial(
        cola: List<PendienteSync>,
        indice: Int,
        enviados: Int,
        onDone: (Int) -> Unit
    ) {
        if (indice >= cola.size) {
            onDone(enviados)
            return
        }

        val item = cola[indice]
        val payload = try {
            JSONObject(item.payloadJson)
        } catch (_: Exception) {
            JSONObject()
        }

        when (item.accion) {
            "INSERT" -> {
                val params = mapOf(
                    "nombre" to payload.optString("nombre", ""),
                    "apellido" to payload.optString("apellido", ""),
                    "email" to payload.optString("email", ""),
                    "clave" to payload.optString("clave", "")
                )

                apiClient.postForm(
                    endpoint = "registro.php",
                    params = params,
                    onSuccess = { json ->
                        if (json.optBoolean("ok", false)) {
                            dbHelper.eliminarDeColaSync(item.syncId)
                            procesarColaSecuencial(cola, indice + 1, enviados + 1, onDone)
                        } else {
                            procesarColaSecuencial(cola, indice + 1, enviados, onDone)
                        }
                    },
                    onError = {
                        procesarColaSecuencial(cola, indice + 1, enviados, onDone)
                    }
                )
            }

            "UPDATE" -> {
                val params = mapOf(
                    "id" to payload.optInt("id", item.usuarioId).toString(),
                    "nombre" to payload.optString("nombre", ""),
                    "apellido" to payload.optString("apellido", ""),
                    "email" to payload.optString("email", ""),
                    "estado" to payload.optString("estado", "ACTIVO")
                )

                apiClient.postForm(
                    endpoint = "usuarios_modificar.php",
                    params = params,
                    onSuccess = { json ->
                        if (json.optBoolean("ok", false)) {
                            dbHelper.eliminarDeColaSync(item.syncId)
                            procesarColaSecuencial(cola, indice + 1, enviados + 1, onDone)
                        } else {
                            procesarColaSecuencial(cola, indice + 1, enviados, onDone)
                        }
                    },
                    onError = {
                        procesarColaSecuencial(cola, indice + 1, enviados, onDone)
                    }
                )
            }

            "DELETE" -> {
                val idEliminar = payload.optInt("id", item.usuarioId)
                apiClient.postForm(
                    endpoint = "usuarios_eliminar.php",
                    params = mapOf("id" to idEliminar.toString()),
                    onSuccess = { json ->
                        if (json.optBoolean("ok", false)) {
                            dbHelper.eliminarDeColaSync(item.syncId)
                            procesarColaSecuencial(cola, indice + 1, enviados + 1, onDone)
                        } else {
                            procesarColaSecuencial(cola, indice + 1, enviados, onDone)
                        }
                    },
                    onError = {
                        procesarColaSecuencial(cola, indice + 1, enviados, onDone)
                    }
                )
            }

            else -> {
                procesarColaSecuencial(cola, indice + 1, enviados, onDone)
            }
        }
    }

    fun refrescarUsuariosDesdeServidor(onFinished: () -> Unit = {}) {
        if (!apiClient.tieneConexionRed()) {
            onFinished()
            return
        }

        apiClient.postForm(
            endpoint = "usuarios_listar.php",
            params = emptyMap(),
            onSuccess = { json ->
                if (json.optBoolean("ok", false)) {
                    val arr = json.optJSONArray("usuarios")
                    if (arr != null) {
                        val lista = mutableListOf<UsuarioLocal>()
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            lista.add(
                                UsuarioLocal(
                                    id = obj.optInt("id", 0),
                                    nombre = obj.optString("nombre", ""),
                                    apellido = obj.optString("apellido", ""),
                                    email = obj.optString("email", ""),
                                    estado = obj.optString("estado", "ACTIVO"),
                                    sincronizado = true
                                )
                            )
                        }
                        dbHelper.reemplazarUsuariosRemotos(lista, respetarPendientes = true)
                    }
                }
                onFinished()
            },
            onError = {
                onFinished()
            }
        )
    }
}