package com.example.appiot

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class SyntraDbHelper(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "syntra_local.db"
        private const val DATABASE_VERSION = 1

        const val TABLE_USUARIOS = "usuarios"
        const val COL_ID = "id"
        const val COL_NOMBRE = "nombre"
        const val COL_APELLIDO = "apellido"
        const val COL_EMAIL = "email"
        const val COL_ESTADO = "estado"
        const val COL_SINCRONIZADO = "sincronizado"

        const val TABLE_COLA_SYNC = "cola_sync"
        const val COL_SYNC_ID = "sync_id"
        const val COL_ACCION = "accion"
        const val COL_USUARIO_ID = "usuario_id"
        const val COL_PAYLOAD_JSON = "payload_json"
    }

    override fun onCreate(db: SQLiteDatabase) {
        val createUsuarios = """
            CREATE TABLE $TABLE_USUARIOS (
                $COL_ID INTEGER PRIMARY KEY,
                $COL_NOMBRE TEXT NOT NULL,
                $COL_APELLIDO TEXT NOT NULL,
                $COL_EMAIL TEXT NOT NULL UNIQUE,
                $COL_ESTADO TEXT NOT NULL DEFAULT 'ACTIVO',
                $COL_SINCRONIZADO INTEGER NOT NULL DEFAULT 1
            )
        """.trimIndent()

        val createColaSync = """
            CREATE TABLE $TABLE_COLA_SYNC (
                $COL_SYNC_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_ACCION TEXT NOT NULL,
                $COL_USUARIO_ID INTEGER NOT NULL,
                $COL_PAYLOAD_JSON TEXT NOT NULL
            )
        """.trimIndent()

        db.execSQL(createUsuarios)
        db.execSQL(createColaSync)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_COLA_SYNC")
        db.execSQL("DROP TABLE IF EXISTS $TABLE_USUARIOS")
        onCreate(db)
    }

    fun reemplazarUsuariosRemotos(
        usuarios: List<UsuarioLocal>,
        respetarPendientes: Boolean = true
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (respetarPendientes) {
                db.delete(TABLE_USUARIOS, "$COL_SINCRONIZADO = 1", null)
            } else {
                db.delete(TABLE_USUARIOS, null, null)
            }

            for (u in usuarios) {
                val values = ContentValues().apply {
                    put(COL_ID, u.id)
                    put(COL_NOMBRE, u.nombre)
                    put(COL_APELLIDO, u.apellido)
                    put(COL_EMAIL, u.email)
                    put(COL_ESTADO, u.estado)
                    put(COL_SINCRONIZADO, if (u.sincronizado) 1 else 0)
                }
                db.insertWithOnConflict(
                    TABLE_USUARIOS,
                    null,
                    values,
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun obtenerUsuariosLocales(): List<UsuarioLocal> {
        val lista = mutableListOf<UsuarioLocal>()
        val db = readableDatabase
        val cursor = db.rawQuery(
            "SELECT $COL_ID, $COL_NOMBRE, $COL_APELLIDO, $COL_EMAIL, $COL_ESTADO, $COL_SINCRONIZADO " +
                    "FROM $TABLE_USUARIOS ORDER BY $COL_ID DESC",
            null
        )
        cursor.use {
            while (it.moveToNext()) {
                lista.add(
                    UsuarioLocal(
                        id = it.getInt(0),
                        nombre = it.getString(1),
                        apellido = it.getString(2),
                        email = it.getString(3),
                        estado = it.getString(4),
                        sincronizado = it.getInt(5) == 1
                    )
                )
            }
        }
        return lista
    }

    fun encolarOperacion(accion: String, usuarioId: Int, payloadJson: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (accion == "UPDATE") {
                db.delete(
                    TABLE_COLA_SYNC,
                    "$COL_USUARIO_ID = ? AND $COL_ACCION = 'UPDATE'",
                    arrayOf(usuarioId.toString())
                )
            } else if (accion == "DELETE") {
                db.delete(
                    TABLE_COLA_SYNC,
                    "$COL_USUARIO_ID = ?",
                    arrayOf(usuarioId.toString())
                )
            }

            val values = ContentValues().apply {
                put(COL_ACCION, accion)
                put(COL_USUARIO_ID, usuarioId)
                put(COL_PAYLOAD_JSON, payloadJson)
            }
            db.insert(TABLE_COLA_SYNC, null, values)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun obtenerColaSync(): List<PendienteSync> {
        val pendientes = mutableListOf<PendienteSync>()
        val db = readableDatabase
        val cursor = db.rawQuery(
            "SELECT $COL_SYNC_ID, $COL_ACCION, $COL_USUARIO_ID, $COL_PAYLOAD_JSON " +
                    "FROM $TABLE_COLA_SYNC ORDER BY $COL_SYNC_ID ASC",
            null
        )
        cursor.use {
            while (it.moveToNext()) {
                pendientes.add(
                    PendienteSync(
                        syncId = it.getInt(0),
                        accion = it.getString(1),
                        usuarioId = it.getInt(2),
                        payloadJson = it.getString(3)
                    )
                )
            }
        }
        return pendientes
    }

    fun eliminarDeColaSync(syncId: Int) {
        val db = writableDatabase
        db.delete(TABLE_COLA_SYNC, "$COL_SYNC_ID = ?", arrayOf(syncId.toString()))
    }
}

data class UsuarioLocal(
    val id: Int,
    val nombre: String,
    val apellido: String,
    val email: String,
    val estado: String,
    val sincronizado: Boolean = true
)

data class PendienteSync(
    val syncId: Int,
    val accion: String,
    val usuarioId: Int,
    val payloadJson: String
)