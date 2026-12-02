package com.example.appiot.activities

import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import cn.pedant.SweetAlert.SweetAlertDialog
import com.example.appiot.ApiClient
import com.example.appiot.R

class RecoverPasswordActivity : AppCompatActivity() {

    private lateinit var apiClient: ApiClient

    private lateinit var email: EditText
    private lateinit var recoveryCode: EditText
    private lateinit var newPassword: EditText
    private lateinit var confirmPassword: EditText

    private lateinit var emailStep: LinearLayout
    private lateinit var codeStep: LinearLayout
    private lateinit var passwordStep: LinearLayout

    private lateinit var btnSendCode: Button
    private lateinit var btnVerifyCode: Button
    private lateinit var btnChangePassword: Button

    private var verifiedEmail = ""
    private var verifiedCode = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_recover_password)

        apiClient = ApiClient.getInstance(this)

        email = findViewById(R.id.etRecoveryEmail)
        recoveryCode = findViewById(R.id.etRecoveryCode)
        newPassword = findViewById(R.id.etNewPassword)
        confirmPassword = findViewById(R.id.etConfirmPassword)

        emailStep = findViewById(R.id.layoutEmailStep)
        codeStep = findViewById(R.id.layoutCodeStep)
        passwordStep = findViewById(R.id.layoutPasswordStep)

        btnSendCode = findViewById(R.id.btnSendCode)
        btnVerifyCode = findViewById(R.id.btnVerifyCode)
        btnChangePassword = findViewById(R.id.btnChangePassword)

        // Etapa 1: verificar correo y enviar código por correo desde AWS
        btnSendCode.setOnClickListener {
            verifyEmail()
        }

        // Etapa 2: validar código en servidor
        btnVerifyCode.setOnClickListener {
            verifyCode()
        }

        // Etapa 3: cambiar contraseña y desbloquear cuenta en servidor
        btnChangePassword.setOnClickListener {
            changePassword()
        }
    }

    private fun verifyEmail() {
        val emailText = email.text.toString().trim().lowercase()

        when {
            emailText.isEmpty() -> {
                showAlert(
                    SweetAlertDialog.ERROR_TYPE,
                    "Campo obligatorio",
                    "Ingresa tu correo electrónico."
                )
            }

            !Patterns.EMAIL_ADDRESS.matcher(emailText).matches() -> {
                showAlert(
                    SweetAlertDialog.ERROR_TYPE,
                    "Correo inválido",
                    "Ingresa una dirección de correo válida."
                )
            }

            !apiClient.tieneConexionRed() -> {
                showAlert(
                    SweetAlertDialog.WARNING_TYPE,
                    "Sin conexión",
                    "Se requiere conexión a internet para enviar el código de recuperación."
                )
            }

            else -> {
                btnSendCode.isEnabled = false
                val progress = SweetAlertDialog(this, SweetAlertDialog.PROGRESS_TYPE).apply {
                    titleText = "Enviando código..."
                    setCancelable(false)
                    show()
                }

                apiClient.postForm(
                    endpoint = "recuperar_solicitar.php",
                    params = mapOf("email" to emailText),
                    onSuccess = { json ->
                        progress.dismissWithAnimation()
                        btnSendCode.isEnabled = true

                        val ok = json.optBoolean("ok", false)
                        val mensaje = json.optString("mensaje", "Respuesta del servidor.")

                        if (!ok) {
                            showAlert(SweetAlertDialog.ERROR_TYPE, "Error", mensaje)
                            return@postForm
                        }

                        verifiedEmail = emailText
                        SweetAlertDialog(this, SweetAlertDialog.SUCCESS_TYPE)
                            .setTitleText("Código enviado")
                            .setContentText(mensaje)
                            .setConfirmText("Continuar")
                            .setConfirmClickListener {
                                it.dismissWithAnimation()
                                emailStep.visibility = View.GONE
                                codeStep.visibility = View.VISIBLE
                            }
                            .show()
                    },
                    onError = { errorMsg ->
                        progress.dismissWithAnimation()
                        btnSendCode.isEnabled = true
                        showAlert(
                            SweetAlertDialog.ERROR_TYPE,
                            "Error de conexión",
                            "No se pudo solicitar el código: $errorMsg"
                        )
                    }
                )
            }
        }
    }

    private fun verifyCode() {
        val enteredCode = recoveryCode.text.toString().trim()

        if (enteredCode.isEmpty()) {
            showAlert(
                SweetAlertDialog.ERROR_TYPE,
                "Campo obligatorio",
                "Ingresa el código de recuperación."
            )
            return
        }

        if (enteredCode.length != 6) {
            showAlert(
                SweetAlertDialog.ERROR_TYPE,
                "Código incorrecto",
                "El código debe tener 6 dígitos."
            )
            return
        }

        if (!apiClient.tieneConexionRed()) {
            showAlert(
                SweetAlertDialog.WARNING_TYPE,
                "Sin conexión",
                "Se requiere conexión a internet para verificar el código."
            )
            return
        }

        btnVerifyCode.isEnabled = false
        val progress = SweetAlertDialog(this, SweetAlertDialog.PROGRESS_TYPE).apply {
            titleText = "Verificando código..."
            setCancelable(false)
            show()
        }

        apiClient.postForm(
            endpoint = "recuperar_verificar.php",
            params = mapOf(
                "email" to verifiedEmail,
                "codigo" to enteredCode
            ),
            onSuccess = { json ->
                progress.dismissWithAnimation()
                btnVerifyCode.isEnabled = true

                val ok = json.optBoolean("ok", false)
                val mensaje = json.optString("mensaje", "Respuesta del servidor.")

                if (!ok) {
                    showAlert(SweetAlertDialog.ERROR_TYPE, "Código no válido", mensaje)
                    return@postForm
                }

                verifiedCode = enteredCode
                codeStep.visibility = View.GONE
                passwordStep.visibility = View.VISIBLE

                showAlert(
                    SweetAlertDialog.SUCCESS_TYPE,
                    "Código verificado",
                    mensaje
                )
            },
            onError = { errorMsg ->
                progress.dismissWithAnimation()
                btnVerifyCode.isEnabled = true
                showAlert(
                    SweetAlertDialog.ERROR_TYPE,
                    "Error de conexión",
                    "No se pudo verificar el código: $errorMsg"
                )
            }
        )
    }

    private fun changePassword() {
        val passwordText = newPassword.text.toString()
        val confirmation = confirmPassword.text.toString()

        when {
            !isStrongPassword(passwordText) -> {
                showAlert(
                    SweetAlertDialog.ERROR_TYPE,
                    "Contraseña débil",
                    "Debe tener al menos 8 caracteres, una mayúscula, una minúscula, un número y un carácter especial."
                )
            }

            passwordText != confirmation -> {
                showAlert(
                    SweetAlertDialog.ERROR_TYPE,
                    "Las contraseñas no coinciden",
                    "Verifica que ambas contraseñas sean iguales."
                )
            }

            !apiClient.tieneConexionRed() -> {
                showAlert(
                    SweetAlertDialog.WARNING_TYPE,
                    "Sin conexión",
                    "Se requiere conexión a internet para actualizar la contraseña."
                )
            }

            else -> {
                btnChangePassword.isEnabled = false
                val progress = SweetAlertDialog(this, SweetAlertDialog.PROGRESS_TYPE).apply {
                    titleText = "Actualizando contraseña..."
                    setCancelable(false)
                    show()
                }

                apiClient.postForm(
                    endpoint = "recuperar_cambiar.php",
                    params = mapOf(
                        "email" to verifiedEmail,
                        "codigo" to verifiedCode,
                        "nueva_clave" to passwordText
                    ),
                    onSuccess = { json ->
                        progress.dismissWithAnimation()
                        btnChangePassword.isEnabled = true

                        val ok = json.optBoolean("ok", false)
                        val mensaje = json.optString("mensaje", "Respuesta del servidor.")

                        if (!ok) {
                            showAlert(SweetAlertDialog.ERROR_TYPE, "Error al actualizar", mensaje)
                            return@postForm
                        }

                        SweetAlertDialog(this, SweetAlertDialog.SUCCESS_TYPE)
                            .setTitleText("Contraseña actualizada")
                            .setContentText(mensaje)
                            .setConfirmText("Volver al Login")
                            .setConfirmClickListener {
                                it.dismissWithAnimation()
                                finish()
                            }
                            .show()
                    },
                    onError = { errorMsg ->
                        progress.dismissWithAnimation()
                        btnChangePassword.isEnabled = true
                        showAlert(
                            SweetAlertDialog.ERROR_TYPE,
                            "Error de conexión",
                            "No se pudo cambiar la contraseña: $errorMsg"
                        )
                    }
                )
            }
        }
    }

    private fun isStrongPassword(password: String): Boolean {
        return password.length >= 8 &&
                password.any { it.isUpperCase() } &&
                password.any { it.isLowerCase() } &&
                password.any { it.isDigit() } &&
                password.any { !it.isLetterOrDigit() }
    }

    private fun showAlert(type: Int, title: String, message: String) {
        SweetAlertDialog(this, type)
            .setTitleText(title)
            .setContentText(message)
            .show()
    }
}