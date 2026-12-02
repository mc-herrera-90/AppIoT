package com.example.appiot.activities

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.appiot.ApiClient
import com.example.appiot.R
import com.example.appiot.SyntraDbHelper
import com.example.appiot.UsuarioLocal
import com.example.appiot.SyncManager
import java.text.Normalizer
import java.util.Locale

class UserListActivity : AppCompatActivity() {

    private lateinit var dbHelper: SyntraDbHelper
    private lateinit var apiClient: ApiClient

    private lateinit var searchUser: EditText
    private lateinit var listUsers: ListView
    private lateinit var userCount: TextView
    private lateinit var emptyUsers: TextView

    private val allUsers = mutableListOf<UsuarioLocal>()
    private val filteredUsers = mutableListOf<UsuarioLocal>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_user_list)

        dbHelper = SyntraDbHelper(this)
        apiClient = ApiClient.getInstance(this)

        searchUser = findViewById(R.id.etSearchUser)
        listUsers = findViewById(R.id.lvUsers)
        userCount = findViewById(R.id.tvUserCount)
        emptyUsers = findViewById(R.id.tvEmptyUsers)

        listUsers.adapter = object : BaseAdapter() {

            override fun getCount(): Int = filteredUsers.size

            override fun getItem(position: Int): UsuarioLocal =
                filteredUsers[position]

            override fun getItemId(position: Int): Long =
                filteredUsers[position].id.toLong()

            override fun getView(
                position: Int,
                convertView: View?,
                parent: ViewGroup
            ): View {
                val view = convertView ?: layoutInflater.inflate(
                    android.R.layout.simple_list_item_2,
                    parent,
                    false
                )

                val user = getItem(position)

                val firstLine = view.findViewById<TextView>(android.R.id.text1)
                val secondLine = view.findViewById<TextView>(android.R.id.text2)

                firstLine.text = "${user.nombre} ${user.apellido}".trim()
                secondLine.text = "${user.email} (${user.estado})"

                firstLine.setTextColor(getColor(R.color.text_primary))
                secondLine.setTextColor(getColor(R.color.text_secondary))

                return view
            }
        }

        listUsers.setOnItemClickListener { _, _, position, _ ->
            val selectedUser = filteredUsers[position]

            val intent = Intent(this, UserEditActivity::class.java).apply {
                putExtra("user_id", selectedUser.id)
                putExtra("user_nombre", selectedUser.nombre)
                putExtra("user_apellido", selectedUser.apellido)
                putExtra("user_email", selectedUser.email)
                putExtra("user_estado", selectedUser.estado)
            }
            startActivity(intent)
        }

        cargarYRefrescar()

        searchUser.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?, start: Int, count: Int, after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?, start: Int, before: Int, count: Int
            ) {
                filterUsers(s.toString())
            }

            override fun afterTextChanged(s: Editable?) {}
        })
    }

    override fun onResume() {
        super.onResume()
        cargarYRefrescar()
    }

    private fun cargarYRefrescar() {
        loadLocalUsers()
        filterUsers(searchUser.text.toString())

        if (apiClient.tieneConexionRed()) {
            SyncManager(this).sincronizarSiHayConexion { _, _ ->
                loadLocalUsers()
                filterUsers(searchUser.text.toString())
            }
        }
    }

    private fun loadLocalUsers() {
        allUsers.clear()
        allUsers.addAll(dbHelper.obtenerUsuariosLocales())
    }

    private fun sincronizarDesdeServidor() {
        apiClient.postForm(
            endpoint = "usuarios_listar.php",
            params = emptyMap(),
            onSuccess = { json ->
                if (!json.optBoolean("ok", false)) return@postForm
                val arr = json.optJSONArray("usuarios") ?: return@postForm

                val remotos = mutableListOf<UsuarioLocal>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    remotos.add(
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

                dbHelper.reemplazarUsuariosRemotos(remotos, respetarPendientes = true)
                loadLocalUsers()
                filterUsers(searchUser.text.toString())
            },
            onError = {
                // Si falla la red, se mantiene lo cargado desde SQLite
            }
        )
    }

    private fun filterUsers(query: String) {
        filteredUsers.clear()

        val normalizedQuery = normalize(query)

        for (user in allUsers) {
            val nombreNorm = normalize(user.nombre)
            val apellidoNorm = normalize(user.apellido)
            val emailNorm = normalize(user.email)

            if (
                normalizedQuery.isEmpty() ||
                nombreNorm.contains(normalizedQuery) ||
                apellidoNorm.contains(normalizedQuery) ||
                emailNorm.contains(normalizedQuery)
            ) {
                filteredUsers.add(user)
            }
        }

        updateList()
    }

    private fun updateList() {
        (listUsers.adapter as BaseAdapter).notifyDataSetChanged()

        userCount.text = "Usuarios encontrados: ${filteredUsers.size}"

        val isEmpty = filteredUsers.isEmpty()

        emptyUsers.visibility = if (isEmpty) View.VISIBLE else View.GONE
        listUsers.visibility = if (isEmpty) View.GONE else View.VISIBLE

        if (allUsers.isEmpty()) {
            emptyUsers.text = "Todavía no hay usuarios registrados."
        } else if (isEmpty) {
            emptyUsers.text = "No se encontraron usuarios."
        }
    }

    private fun normalize(value: String): String {
        return Normalizer.normalize(
            value.lowercase(Locale.ROOT),
            Normalizer.Form.NFD
        ).replace(Regex("\\p{Mn}+"), "")
    }
}