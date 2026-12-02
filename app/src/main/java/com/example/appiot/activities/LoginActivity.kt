package com.example.appiot.activities

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.appiot.ApiClient
import com.example.appiot.MainActivity
import com.example.appiot.R
import com.example.appiot.SyntraDbHelper
import com.example.appiot.UsuarioLocal
import org.json.JSONObject
import java.util.UUID

class LoginActivity : AppCompatActivity() {

    private lateinit var dbHelper: SyntraDbHelper
    private lateinit var apiClient: ApiClient

    private lateinit var layoutStep1: LinearLayout
    private lateinit var layoutStep2: LinearLayout
    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var tvForgotPassword: TextView
    private lateinit var btnLoginAction: Button
    private lateinit var tvRegister: TextView

    private var pasoActual = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        dbHelper = SyntraDbHelper(this)
        apiClient = ApiClient.getInstance(this)

        layoutStep1 = findViewById(R.id.layoutStep1)
        layoutStep2 = findViewById(R.id.layoutStep2)
        etEmail = findViewById(R.id.etEmail)
        etPassword = findViewById(R.id.etPassword)
        tvForgotPassword = findViewById(R.id.tvForgotPassword)
        btnLoginAction = findViewById(R.id.btnLoginAction)
        tvRegister = findViewById(R.id.tvRegister)

        btnLoginAction.setOnClickListener {
            if (pasoActual == 1) {
                avanzarAPaso2()
            } else {
                intentarLogin()
            }
        }

        tvForgotPassword.setOnClickListener {
            startActivity(Intent(this, RecoverPasswordActivity::class.java))
        }

        tvRegister.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }
    }

    private fun avanzarAPaso2() {
        val email = etEmail.text.toString().trim()
        if (email.isEmpty()) {
            etEmail.error = "Ingresa tu correo electrónico"
            etEmail.requestFocus()
            return
        }

        pasoActual = 2
        layoutStep2.visibility = View.VISIBLE
        btnLoginAction.text = "INICIAR SESIÓN"
        etPassword.requestFocus()
    }

    private fun intentarLogin() {
        val email = etEmail.text.toString().trim()
        val clave = etPassword.text.toString().trim()

        if (email.isEmpty()) {
            pasoActual = 1
            layoutStep2.visibility = View.GONE
            btnLoginAction.text = "SIGUIENTE"
            etEmail.error = "Ingresa tu correo electrónico"
            etEmail.requestFocus()
            return
        }

        if (clave.isEmpty()) {
            etPassword.error = "Ingresa tu contraseña"
            etPassword.requestFocus()
            return
        }

        btnLoginAction.isEnabled = false

        if (apiClient.tieneConexionRed()) {
            loginRemoto(email, clave)
        } else {
            loginOffline(email)
        }
    }

    private fun loginRemoto(email: String, clave: String) {
        val params = mapOf(
            "email" to email,
            "clave" to clave
        )

        apiClient.postForm(
            endpoint = "login.php",
            params = params,
            onSuccess = { json ->
                val ok = json.optBoolean("ok", false)
                val mensaje = json.optString("mensaje", "Respuesta recibida")

                if (!ok) {
                    btnLoginAction.isEnabled = true
                    Toast.makeText(this, mensaje, Toast.LENGTH_LONG).show()
                    return@postForm
                }

                val usuarioObj = json.optJSONObject("usuario")
                val token = json.optString(
                    "token",
                    usuarioObj?.optString("token", "") ?: ""
                ).ifBlank {
                    json.optString("access_token", "").ifBlank {
                        UUID.randomUUID().toString()
                    }
                }

                val nombreMostrar = construirNombreUsuario(usuarioObj, email)
                guardarSesionUsuario(usuarioObj, email, nombreMostrar, token)

                sincronizarUsuariosDesdeServidor {
                    btnLoginAction.isEnabled = true
                    Toast.makeText(this, "Bienvenid@, $nombreMostrar", Toast.LENGTH_SHORT).show()
                    irAMain(nombreMostrar, token)
                }
            },
            onError = { errorMsg ->
                Toast.makeText(
                    this,
                    "Sin acceso directo al servidor ($errorMsg). Probando caché local...",
                    Toast.LENGTH_SHORT
                ).show()
                loginOffline(email)
            }
        )
    }

    private fun loginOffline(email: String) {
        val local = dbHelper.obtenerUsuariosLocales().firstOrNull {
            it.email.equals(email, ignoreCase = true)
        }

        btnLoginAction.isEnabled = true

        if (local == null) {
            Toast.makeText(
                this,
                "Sin conexión y sin registro previo de este correo en el dispositivo.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        if (local.estado.equals("BLOQUEADO", ignoreCase = true)) {
            Toast.makeText(
                this,
                "Esta cuenta está bloqueada por recuperación de contraseña.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val nombreMostrar = "${local.nombre} ${local.apellido}".trim().ifBlank { local.email }
        val tokenOffline = "offline-${UUID.randomUUID()}"
        guardarSesionLocal(local, nombreMostrar, tokenOffline)

        Toast.makeText(
            this,
            "Bienvenid@, $nombreMostrar (sin conexión)",
            Toast.LENGTH_SHORT
        ).show()
        irAMain(nombreMostrar, tokenOffline)
    }

    private fun construirNombreUsuario(usuarioObj: JSONObject?, fallbackEmail: String): String {
        if (usuarioObj == null) return fallbackEmail
        val nombre = usuarioObj.optString("nombre", "").trim()
        val apellido = usuarioObj.optString("apellido", "").trim()
        val completo = "$nombre $apellido".trim()
        return completo.ifBlank {
            usuarioObj.optString("email", fallbackEmail).ifBlank { fallbackEmail }
        }
    }

    private fun sincronizarUsuariosDesdeServidor(onComplete: () -> Unit) {
        apiClient.postForm(
            endpoint = "usuarios_listar.php",
            params = emptyMap(),
            onSuccess = { json ->
                if (json.optBoolean("ok", false)) {
                    val arr = json.optJSONArray("usuarios")
                    if (arr != null) {
                        val lista = mutableListOf<UsuarioLocal>()
                        for (i in 0 until arr.length()) {
                            val item = arr.optJSONObject(i) ?: continue
                            lista.add(
                                UsuarioLocal(
                                    id = item.optInt("id", 0),
                                    nombre = item.optString("nombre", ""),
                                    apellido = item.optString("apellido", ""),
                                    email = item.optString("email", ""),
                                    estado = item.optString("estado", "ACTIVO"),
                                    sincronizado = true
                                )
                            )
                        }
                        dbHelper.reemplazarUsuariosRemotos(lista, respetarPendientes = true)
                    }
                }
                onComplete()
            },
            onError = {
                onComplete()
            }
        )
    }

    private fun guardarSesionUsuario(
        usuarioObj: JSONObject?,
        email: String,
        nombreMostrar: String,
        token: String
    ) {
        val prefs = getSharedPreferences("syntra_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putInt("usuario_id", usuarioObj?.optInt("id", 0) ?: 0)
            .putString("usuario_nombre", usuarioObj?.optString("nombre", "") ?: nombreMostrar)
            .putString("usuario_apellido", usuarioObj?.optString("apellido", "") ?: "")
            .putString("usuario_nombre_completo", nombreMostrar)
            .putString("usuario_email", usuarioObj?.optString("email", email) ?: email)
            .putString("usuario_estado", usuarioObj?.optString("estado", "ACTIVO") ?: "ACTIVO")
            .putString("usuario_token", token)
            .apply()
    }

    private fun guardarSesionLocal(local: UsuarioLocal, nombreMostrar: String, token: String) {
        val prefs = getSharedPreferences("syntra_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putInt("usuario_id", local.id)
            .putString("usuario_nombre", local.nombre)
            .putString("usuario_apellido", local.apellido)
            .putString("usuario_nombre_completo", nombreMostrar)
            .putString("usuario_email", local.email)
            .putString("usuario_estado", local.estado)
            .putString("usuario_token", token)
            .apply()
    }

    private fun irAMain(nombreUsuario: String, token: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra("user_name", nombreUsuario)
            putExtra("user_token", token)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }
}