package com.astar.reina.data.provider

import com.astar.reina.domain.model.CloudError
import com.astar.reina.domain.model.CloudException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Cliente HTTP de los proveedores en la nube: sin caché, sin logs, con tiempos cortos. */
class CloudHttp {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    data class Reply(val code: Int, val body: String)

    /** Errores de red → [CloudException] con [CloudError.NETWORK]. Cuerpo limitado a 1 MB. */
    suspend fun execute(request: Request): Reply = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                cont.resumeWithException(CloudException(CloudError.NETWORK, "Sin conexión con el proveedor"))
            }

            override fun onResponse(call: Call, response: Response) {
                val reply = try {
                    response.use {
                        val length = it.body.contentLength()
                        if (length > MAX_BODY) throw IOException("Respuesta demasiado grande")
                        Reply(it.code, it.body.string())
                    }
                } catch (e: IOException) {
                    cont.resumeWithException(CloudException(CloudError.NETWORK, "Respuesta incompleta"))
                    return
                }
                cont.resume(reply)
            }
        })
    }

    private companion object {
        const val MAX_BODY = 1L * 1024 * 1024
    }
}
