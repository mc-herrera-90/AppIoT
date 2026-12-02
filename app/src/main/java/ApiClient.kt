package com.example.appiot

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.android.volley.DefaultRetryPolicy
import com.android.volley.RequestQueue
import com.android.volley.toolbox.StringRequest
import com.android.volley.toolbox.Volley
import org.json.JSONObject

class ApiClient private constructor(context: Context) {

    companion object {
        const val BASE_URL = "http://44.205.88.104/"

        @Volatile
        private var instance: ApiClient? = null

        fun getInstance(context: Context): ApiClient {
            return instance ?: synchronized(this) {
                instance ?: ApiClient(context.applicationContext).also { instance = it }
            }
        }
    }

    private val appContext: Context = context.applicationContext

    private val requestQueue: RequestQueue by lazy {
        Volley.newRequestQueue(appContext)
    }

    fun tieneConexionRed(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun postForm(
        endpoint: String,
        params: Map<String, String>,
        onSuccess: (JSONObject) -> Unit,
        onError: (String) -> Unit
    ) {
        val url = if (endpoint.startsWith("http")) endpoint else BASE_URL + endpoint

        val request = object : StringRequest(
            Method.POST,
            url,
            { response ->
                try {
                    onSuccess(JSONObject(response))
                } catch (e: Exception) {
                    onError("Respuesta no válida del servidor: ${e.message}")
                }
            },
            { error ->
                val msg = error.networkResponse?.statusCode?.let { "Error HTTP $it" }
                    ?: error.localizedMessage
                    ?: "No se pudo conectar con el servidor"
                onError(msg)
            }
        ) {
            override fun getParams(): MutableMap<String, String> = params.toMutableMap()
        }

        request.retryPolicy = DefaultRetryPolicy(
            10_000,
            1,
            DefaultRetryPolicy.DEFAULT_BACKOFF_MULT
        )

        requestQueue.add(request)
    }
}