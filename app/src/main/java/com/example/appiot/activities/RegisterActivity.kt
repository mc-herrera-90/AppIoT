package com.example.appiot.activities

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import cn.pedant.SweetAlert.SweetAlertDialog
import com.example.appiot.ApiClient
import com.example.appiot.R
import com.example.appiot.SyntraDbHelper
import com.example.appiot.UsuarioLocal
import org.json.JSONObject

class RegisterActivity : AppCompatActivity() {

    private var currentStep = 1
    private var isFromCrud = false

    private lateinit var dbHelper: SyntraDbHelper
    private lateinit var apiClient: ApiClient

    private lateinit var layoutStep1: LinearLayout
    private lateinit var layoutStep2: LinearLayout
    private lateinit var layoutStep3: LinearLayout
    private lateinit var tvStepDescription: TextView

    private lateinit var etFirstName: EditText
    private lateinit var etLastName: EditText
    private lateinit var etRegisterEmail: EditText
    private lateinit var etRegisterPassword: EditText
    private lateinit var etConfirmPassword: EditText

    private lateinit var btnRegisterAction: Button
    private lateinit var tvBackToLogin: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register)

        dbHelper = SyntraDbHelper(this)
        apiClient = ApiClient.getInstance(this)

        layoutStep1 = findViewById(R.id.layoutStep1)
        layoutStep2 = findViewById(R.id.layoutStep2)
        layoutStep3 = findViewById(R.id.layoutStep3)
        tvStepDescription = findViewById(R.id.tvStepDescription)

        etFirstName = findViewById(R.id.etFirstName)
        etLastName = findViewById(R.id.etLastName)
        etRegisterEmail = findViewById(R.id.etRegisterEmail)
        etRegisterPassword = findViewById(R.id.etRegisterPassword)
        etConfirmPassword = findViewById(R.id.etConfirmPassword)

        btnRegisterAction = findViewById(R.id.btnRegisterAction)
        tvBackToLogin = findViewById(R.id.tvBackToLogin)

        val letterFilter = android.text.InputFilter { source, start, end, _, _, _ ->
            for (i in start until end) {
                val char = source[i]
                if (!Character.isLetter(char) && !Character.isSpaceChar(char)) {
                    return@InputFilter ""
                }
            }
            null
        }

        etFirstName.filters = arrayOf(letterFilter)
        etLastName.filters = arrayOf(letterFilter)

        btnRegisterAction.setOnClickListener {
            avanzarPaso()
        }

        tvBackToLogin.setOnClickListener {
            finish()
        }

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when (currentStep) {
                    3 -> {
                        animarTransicion(layoutStep3, layoutStep2)
                        tvStepDescription.text = "Información de contacto"
                        btnRegisterAction.text = "SIGUIENTE"
                        currentStep = 2
                    }
                    2 -> {
                        animarTransicion(layoutStep2, layoutStep1)
                        tvStepDescription.text = "Datos Personales"
                        currentStep = 1
                    }
                    1 -> {
                        finish()
                    }
                }
            }
        })

        val tvMainTitle = findViewById<TextView>(R.id.tvMainTitle)
        val ivRegisterLogo = findViewById<ImageView>(R.id.ivRegisterLogo)
        val llBackToLogin = findViewById<LinearLayout>(R.id.llBackToLogin)

        isFromCrud = intent.getBooleanExtra("from_crud", false)

        if (isFromCrud) {
            tvMainTitle.text = "Ingresar usuario"
            ivRegisterLogo.visibility = View.GONE
            llBackToLogin.visibility = View.GONE
        }
    }

    private fun formatName(input: String): String {
        return input.trim().lowercase().split("\\s+".toRegex()).joinToString(" ") { word ->
            word.replaceFirstChar { it.uppercase() }
        }
    }

    private fun avanzarPaso() {
        when (currentStep) {
            1 -> {
                if (etFirstName.text.isBlank() || etLastName.text.isBlank()) {
                    showAlert(SweetAlertDialog.ERROR_TYPE, "Campos obligatorios", "Por favor, ingresa tu nombre y apellido.")
                    return
                }
                animarTransicion(layoutStep1, layoutStep2)
                ocultarTeclado()
                tvStepDescription.text = "Información de contacto"
                currentStep = 2
            }
            2 -> {
                val emailText = etRegisterEmail.text.toString().trim()
                if (emailText.isBlank()) {
                    showAlert(SweetAlertDialog.ERROR_TYPE, "Campo obligatorio", "Por favor, ingresa tu correo electrónico.")
                    return
                }
                if (!android.util.Patterns.EMAIL_ADDRESS.matcher(emailText).matches()) {
                    showAlert(SweetAlertDialog.ERROR_TYPE, "Formato inválido", "Ingresa una dirección de correo válida.")
                    return
                }
                animarTransicion(layoutStep2, layoutStep3)
                tvStepDescription.text = "Seguridad de la cuenta"
                btnRegisterAction.text = "CREAR CUENTA"
                currentStep = 3
            }
            3 -> {
                val pass = etRegisterPassword.text.toString()
                val confPass = etConfirmPassword.text.toString()

                if (pass.isBlank() || confPass.isBlank()) {
                    showAlert(SweetAlertDialog.ERROR_TYPE, "Campos obligatorios", "Por favor, completa ambas contraseñas.")
                    return
                }
                if (pass.length < 6) {
                    showAlert(SweetAlertDialog.ERROR_TYPE, "Contraseña débil", "La contraseña debe tener al menos 6 caracteres.")
                    return
                }
                if (pass != confPass) {
                    showAlert(SweetAlertDialog.ERROR_TYPE, "No coinciden", "Las contraseñas no son idénticas.")
                    return
                }

                registrarUsuarioEnServidor(
                    nombre = formatName(etFirstName.text.toString()),
                    apellido = formatName(etLastName.text.toString()),
                    email = etRegisterEmail.text.toString().trim().lowercase(),
                    clave = pass
                )
            }
        }
    }

    private fun registrarUsuarioEnServidor(
        nombre: String,
        apellido: String,
        email: String,
        clave: String
    ) {
        if (!apiClient.tieneConexionRed()) {
            if (!isFromCrud) {
                showAlert(
                    SweetAlertDialog.WARNING_TYPE,
                    "Sin conexión a internet",
                    "El registro de nuevas cuentas requiere conexión con el servidor."
                )
                return
            }

            guardarUsuarioCrudSinConexion(
                nombre = nombre,
                apellido = apellido,
                email = email,
                clave = clave
            )
            return
        }

        btnRegisterAction.isEnabled = false
        val progressDialog = SweetAlertDialog(this, SweetAlertDialog.PROGRESS_TYPE).apply {
            titleText = "Registrando..."
            setCancelable(false)
            show()
        }

        val params = mapOf(
            "nombre" to nombre,
            "apellido" to apellido,
            "email" to email,
            "clave" to clave
        )

        apiClient.postForm(
            endpoint = "registro.php",
            params = params,
            onSuccess = { json ->
                progressDialog.dismissWithAnimation()
                btnRegisterAction.isEnabled = true

                val ok = json.optBoolean("ok", false)
                val mensaje = json.optString(
                    "mensaje",
                    if (ok) "Usuario registrado correctamente." else "No se pudo completar el registro."
                )

                if (!ok) {
                    showAlert(SweetAlertDialog.ERROR_TYPE, "Error de registro", mensaje)
                    return@postForm
                }

                val idCreado = json.optInt("id", 0)
                if (idCreado > 0) {
                    dbHelper.reemplazarUsuariosRemotos(
                        dbHelper.obtenerUsuariosLocales() + UsuarioLocal(
                            id = idCreado,
                            nombre = nombre,
                            apellido = apellido,
                            email = email,
                            estado = "ACTIVO",
                            sincronizado = true
                        ),
                        respetarPendientes = true
                    )
                }

                val successDialog = SweetAlertDialog(this, SweetAlertDialog.SUCCESS_TYPE).apply {
                    titleText = if (isFromCrud) "Usuario registrado" else "¡Cuenta creada!"
                    contentText = mensaje
                    setCancelable(false)
                    confirmText = "Aceptar"
                    setConfirmClickListener { sDialog ->
                        sDialog.dismissWithAnimation()
                        if (isFromCrud) {
                            finish()
                        } else {
                            val intent = Intent(this@RegisterActivity, LoginActivity::class.java)
                            startActivity(intent)
                            finish()
                        }
                    }
                }
                successDialog.show()
            },
            onError = { errorMsg ->
                progressDialog.dismissWithAnimation()
                btnRegisterAction.isEnabled = true
                showAlert(
                    SweetAlertDialog.ERROR_TYPE,
                    "Error de conexión",
                    "No se pudo comunicar con el servidor: $errorMsg"
                )
            }
        )
    }

    private fun showAlert(type: Int, title: String, message: String) {
        SweetAlertDialog(this, type)
            .setTitleText(title)
            .setContentText(message)
            .show()
    }

    private fun animarTransicion(vistaOcultar: View, vistaMostrar: View) {
        vistaMostrar.alpha = 0f
        vistaMostrar.visibility = View.VISIBLE

        vistaOcultar.animate()
            .alpha(0f)
            .setDuration(300)
            .withEndAction {
                vistaOcultar.visibility = View.GONE
            }

        vistaMostrar.animate()
            .alpha(1f)
            .setDuration(300)
            .setListener(null)
    }

    private fun ocultarTeclado() {
        val view = this.currentFocus
        if (view != null) {
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(view.windowToken, 0)
        }
    }

    private fun guardarUsuarioCrudSinConexion(
        nombre: String,
        apellido: String,
        email: String,
        clave: String
    ) {
        val localesActuales = dbHelper.obtenerUsuariosLocales()
        val existente = localesActuales.firstOrNull { it.email.equals(email, ignoreCase = true) }
        if (existente != null) {
            showAlert(
                SweetAlertDialog.WARNING_TYPE,
                "Correo ya registrado",
                "Ya existe un usuario con ese correo."
            )
            return
        }

        val minId = localesActuales.minOfOrNull { it.id } ?: 0
        val idTemporal = if (minId < 0) minId - 1 else -1

        val nuevoUsuarioLocal = UsuarioLocal(
            id = idTemporal,
            nombre = nombre,
            apellido = apellido,
            email = email,
            estado = "ACTIVO",
            sincronizado = false
        )

        dbHelper.reemplazarUsuariosRemotos(
            localesActuales + nuevoUsuarioLocal,
            respetarPendientes = true
        )

        val payloadJson = JSONObject().apply {
            put("nombre", nombre)
            put("apellido", apellido)
            put("email", email)
            put("clave", clave)
        }.toString()

        dbHelper.encolarOperacion("INSERT", idTemporal, payloadJson)

        val dialog = SweetAlertDialog(this, SweetAlertDialog.WARNING_TYPE).apply {
            titleText = "Guardado sin conexión"
            contentText = "El usuario quedó guardado en SQLite y se sincronizará con el servidor al volver la conexión."
            setCancelable(false)
            confirmText = "Aceptar"
            setConfirmClickListener { sDialog ->
                sDialog.dismissWithAnimation()
                finish()
            }
        }
        dialog.show()
    }
}