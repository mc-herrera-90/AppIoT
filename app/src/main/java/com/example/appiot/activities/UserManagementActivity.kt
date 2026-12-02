package com.example.appiot.activities

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.appiot.R
import com.example.appiot.SyncManager

class UserManagementActivity : AppCompatActivity() {

    private lateinit var syncManager: SyncManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_user_management)

        syncManager = SyncManager(this)

        val btnAddUser = findViewById<Button>(R.id.btnAddUser)
        val btnListUsers = findViewById<Button>(R.id.btnListUsers)

        // Abrir formulario de registro en "Modo CRUD"
        btnAddUser.setOnClickListener {
            val intent = Intent(this, RegisterActivity::class.java)
            intent.putExtra("from_crud", true)
            startActivity(intent)
        }

        // Abrir listado de usuarios
        btnListUsers.setOnClickListener {
            startActivity(Intent(this, UserListActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        syncManager.sincronizarSiHayConexion { enviados, pendientesRestantes ->
            if (enviados > 0) {
                Toast.makeText(
                    this,
                    "Sincronizados $enviados cambio(s) pendiente(s) con el servidor.",
                    Toast.LENGTH_SHORT
                ).show()
            } else if (pendientesRestantes > 0) {
                Toast.makeText(
                    this,
                    "Tienes $pendientesRestantes cambio(s) guardado(s) sin conexión.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
}