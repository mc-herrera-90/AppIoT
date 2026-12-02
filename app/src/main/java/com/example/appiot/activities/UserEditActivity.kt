package com.example.appiot.activities

import android.os.Bundle
import android.util.Patterns
import android.widget.Button
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import cn.pedant.SweetAlert.SweetAlertDialog
import com.example.appiot.ApiClient
import com.example.appiot.R
import com.example.appiot.SyntraDbHelper
import com.example.appiot.UsuarioLocal
import org.json.JSONObject

class UserEditActivity : AppCompatActivity() {

    private lateinit var dbHelper: SyntraDbHelper
    private lateinit var apiClient: ApiClient

    private lateinit var firstName: EditText
    private lateinit var lastName: EditText
    private lateinit var email: EditText
    private lateinit var btnSave: Button
    private lateinit var btnDelete: Button

    private var userId: Int = 0
    private var originalEmail = ""
    private var originalFirstName = ""
    private var originalLastName = ""
    private var originalEmailInput = ""
    private var originalEstado = "ACTIVO"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_user_edit)

        dbHelper = SyntraDbHelper(this)
        apiClient = ApiClient.getInstance(this)

        firstName = findViewById(R.id.etEditFirstName)
        lastName = findViewById(R.id.etEditLastName)
        email = findViewById(R.id.etEditEmail)
        btnSave = findViewById(R.id.btnSaveChanges)
        btnDelete = findViewById(R.id.btnDeleteUser)

        // Filtro para bloquear números y caracteres especiales
        val letterFilter = android.text.InputFilter { source, start, end, _, _, _ ->
            for (i in start until end) {
                val char = source[i]
                if (!Character.isLetter(char) && !Character.isSpaceChar(char)) {
                    return@InputFilter ""
                }
            }
            null
        }

        firstName.filters = arrayOf(letterFilter)
        lastName.filters = arrayOf(letterFilter)

        userId = intent.getIntExtra("user_id", 0)
        originalEmail = intent.getStringExtra("user_email") ?: ""

        if (!loadUser()) {
            SweetAlertDialog(this, SweetAlertDialog.ERROR_TYPE)
                .setTitleText("Usuario no encontrado")
                .setContentText("No fue posible cargar los datos del usuario.")
                .setConfirmClickListener {
                    it.dismissWithAnimation()
                    finish()
                }
                .show()
            return
        }

        btnSave.setOnClickListener {
            saveChanges()
        }

        btnDelete.setOnClickListener {
            confirmDelete()
        }
    }

    private fun loadUser(): Boolean {
        val locales = dbHelper.obtenerUsuariosLocales()
        val encontrado = locales.firstOrNull {
            (userId > 0 && it.id == userId) ||
                    (originalEmail.isNotBlank() && it.email.equals(originalEmail, ignoreCase = true))
        } ?: return false

        userId = encontrado.id
        originalFirstName = encontrado.nombre
        originalLastName = encontrado.apellido
        originalEmailInput = encontrado.email
        originalEmail = encontrado.email
        originalEstado = encontrado.estado

        firstName.setText(originalFirstName)
        lastName.setText(originalLastName)
        email.setText(originalEmailInput)
        return true
    }

    // Función para normalizar nombres
    private fun formatName(input: String): String {
        return input.trim().lowercase().split("\\s+".toRegex()).joinToString(" ") { word ->
            word.replaceFirstChar { it.uppercase() }
        }
    }

    private fun saveChanges() {
        val rawName = firstName.text.toString()
        val rawSurname = lastName.text.toString()

        // Sanitizamos y formateamos antes de guardar o comparar
        val name = formatName(rawName)
        val surname = formatName(rawSurname)
        val newEmail = email.text.toString().trim().lowercase()

        when {
            // Comparación mejorada considerando el formato
            name == formatName(originalFirstName) &&
                    surname == formatName(originalLastName) &&
                    newEmail == originalEmailInput.lowercase() -> {
                showAlert(
                    SweetAlertDialog.WARNING_TYPE,
                    "Sin cambios",
                    "No se han detectado modificaciones en los datos del usuario."
                )
            }

            name.length < 2 || surname.length < 2 -> {
                showAlert(
                    SweetAlertDialog.ERROR_TYPE,
                    "Datos inválidos",
                    "Ingresa un nombre y apellido válidos."
                )
            }

            !Patterns.EMAIL_ADDRESS.matcher(newEmail).matches() -> {
                showAlert(
                    SweetAlertDialog.ERROR_TYPE,
                    "Correo inválido",
                    "Ingresa una dirección de correo válida."
                )
            }

            emailAlreadyUsed(newEmail) -> {
                showAlert(
                    SweetAlertDialog.WARNING_TYPE,
                    "Correo duplicado",
                    "Otro usuario ya utiliza ese correo."
                )
            }

            else -> {
                actualizarEnServidorOSqlite(name, surname, newEmail)
            }
        }
    }

    private fun actualizarEnServidorOSqlite(name: String, surname: String, newEmail: String) {
        if (!apiClient.tieneConexionRed()) {
            guardarCambioLocalPendiente(name, surname, newEmail)
            return
        }

        btnSave.isEnabled = false
        val progress = SweetAlertDialog(this, SweetAlertDialog.PROGRESS_TYPE).apply {
            titleText = "Guardando cambios..."
            setCancelable(false)
            show()
        }

        val params = mapOf(
            "id" to userId.toString(),
            "nombre" to name,
            "apellido" to surname,
            "email" to newEmail,
            "estado" to originalEstado
        )

        apiClient.postForm(
            endpoint = "usuarios_modificar.php",
            params = params,
            onSuccess = { json ->
                progress.dismissWithAnimation()
                btnSave.isEnabled = true

                val ok = json.optBoolean("ok", false)
                val mensaje = json.optString("mensaje", "Respuesta del servidor.")

                if (!ok) {
                    showAlert(SweetAlertDialog.ERROR_TYPE, "No se pudo guardar", mensaje)
                    return@postForm
                }

                actualizarCacheUsuarioLocal(name, surname, newEmail, sincronizado = true)

                SweetAlertDialog(this, SweetAlertDialog.SUCCESS_TYPE)
                    .setTitleText("Cambios guardados")
                    .setContentText(mensaje)
                    .setConfirmClickListener {
                        it.dismissWithAnimation()
                        finish()
                    }
                    .show()
            },
            onError = { errorMsg ->
                progress.dismissWithAnimation()
                btnSave.isEnabled = true
                guardarCambioLocalPendiente(name, surname, newEmail, "Sin red directa ($errorMsg)")
            }
        )
    }

    private fun guardarCambioLocalPendiente(
        name: String,
        surname: String,
        newEmail: String,
        motivo: String = "Sin conexión a internet"
    ) {
        actualizarCacheUsuarioLocal(name, surname, newEmail, sincronizado = false)

        val payload = JSONObject().apply {
            put("id", userId)
            put("nombre", name)
            put("apellido", surname)
            put("email", newEmail)
            put("estado", originalEstado)
        }.toString()

        dbHelper.encolarOperacion("UPDATE", userId, payload)

        SweetAlertDialog(this, SweetAlertDialog.WARNING_TYPE)
            .setTitleText("Guardado sin conexión")
            .setContentText("$motivo. El cambio quedó guardado en SQLite y se sincronizará al reconectar.")
            .setConfirmClickListener {
                it.dismissWithAnimation()
                finish()
            }
            .show()
    }

    private fun actualizarCacheUsuarioLocal(
        name: String,
        surname: String,
        newEmail: String,
        sincronizado: Boolean
    ) {
        val actualizados = dbHelper.obtenerUsuariosLocales().map { u ->
            if (u.id == userId) {
                u.copy(
                    nombre = name,
                    apellido = surname,
                    email = newEmail,
                    sincronizado = sincronizado
                )
            } else {
                u
            }
        }
        dbHelper.reemplazarUsuariosRemotos(actualizados, respetarPendientes = false)
    }

    private fun confirmDelete() {
        SweetAlertDialog(this, SweetAlertDialog.WARNING_TYPE)
            .setTitleText("Eliminar usuario")
            .setContentText("Esta acción no se puede deshacer. ¿Deseas continuar?")
            .setCancelText("Cancelar")
            .setConfirmText("Eliminar")
            .setConfirmClickListener {
                it.dismissWithAnimation()
                deleteUser()
            }
            .show()
    }

    private fun deleteUser() {
        if (!apiClient.tieneConexionRed()) {
            eliminarLocalPendiente()
            return
        }

        btnDelete.isEnabled = false
        val progress = SweetAlertDialog(this, SweetAlertDialog.PROGRESS_TYPE).apply {
            titleText = "Eliminando usuario..."
            setCancelable(false)
            show()
        }

        apiClient.postForm(
            endpoint = "usuarios_eliminar.php",
            params = mapOf("id" to userId.toString()),
            onSuccess = { json ->
                progress.dismissWithAnimation()
                btnDelete.isEnabled = true

                val ok = json.optBoolean("ok", false)
                val mensaje = json.optString("mensaje", "Respuesta del servidor.")

                if (!ok) {
                    showAlert(SweetAlertDialog.ERROR_TYPE, "No se pudo eliminar", mensaje)
                    return@postForm
                }

                eliminarDeCacheLocal()

                SweetAlertDialog(this, SweetAlertDialog.SUCCESS_TYPE)
                    .setTitleText("Usuario eliminado")
                    .setContentText(mensaje)
                    .setConfirmClickListener {
                        it.dismissWithAnimation()
                        finish()
                    }
                    .show()
            },
            onError = { errorMsg ->
                progress.dismissWithAnimation()
                btnDelete.isEnabled = true
                eliminarLocalPendiente("Sin red directa ($errorMsg)")
            }
        )
    }

    private fun eliminarLocalPendiente(motivo: String = "Sin conexión a internet") {
        eliminarDeCacheLocal()

        val payload = JSONObject().apply {
            put("id", userId)
        }.toString()

        dbHelper.encolarOperacion("DELETE", userId, payload)

        SweetAlertDialog(this, SweetAlertDialog.WARNING_TYPE)
            .setTitleText("Eliminado localmente")
            .setContentText("$motivo. Se eliminará del servidor cuando vuelva la conexión.")
            .setConfirmClickListener {
                it.dismissWithAnimation()
                finish()
            }
            .show()
    }

    private fun eliminarDeCacheLocal() {
        val restantes = dbHelper.obtenerUsuariosLocales().filterNot { it.id == userId }
        dbHelper.reemplazarUsuariosRemotos(restantes, respetarPendientes = false)
    }

    private fun emailAlreadyUsed(value: String): Boolean {
        return dbHelper.obtenerUsuariosLocales().any { saved ->
            saved.id != userId && saved.email.equals(value, ignoreCase = true)
        }
    }

    private fun showAlert(type: Int, title: String, message: String) {
        SweetAlertDialog(this, type)
            .setTitleText(title)
            .setContentText(message)
            .show()
    }
}