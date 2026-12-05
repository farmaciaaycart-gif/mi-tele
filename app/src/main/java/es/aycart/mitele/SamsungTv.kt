package es.aycart.mitele

import android.content.Context
import android.net.ConnectivityManager
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.net.Inet4Address
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

enum class Estado { SIN_TELE, CONECTANDO, ESPERANDO_PERMISO, CONECTADA, ERROR }

data class AppTele(val id: String, val nombre: String, val tipo: Int)

/**
 * Habla con la tele Samsung por la wifi de casa, igual que hace Smart View.
 * La primera vez la tele muestra un aviso "¿Permitir?"; después guardamos el permiso (token).
 */
class SamsungTv(private val ctx: Context) {

    private val prefs = ctx.getSharedPreferences("tele", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var estado by mutableStateOf(Estado.SIN_TELE)
        private set
    var mensaje by mutableStateOf("")
        private set
    var ip by mutableStateOf(prefs.getString("ip", "") ?: "")
        private set
    var buscando by mutableStateOf(false)
        private set
    var apps by mutableStateOf<List<AppTele>>(emptyList())
        private set

    private var ws: WebSocket? = null

    // La tele usa un certificado propio; solo hablamos con ella dentro de casa.
    private val cliente: OkHttpClient by lazy {
        val confiarEnTodo = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        val ssl = SSLContext.getInstance("TLS")
        ssl.init(null, arrayOf<TrustManager>(confiarEnTodo), SecureRandom())
        OkHttpClient.Builder()
            .sslSocketFactory(ssl.socketFactory, confiarEnTodo)
            .hostnameVerifier { _, _ -> true }
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    private val clienteRapido: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(500, TimeUnit.MILLISECONDS)
            .readTimeout(1000, TimeUnit.MILLISECONDS)
            .build()
    }

    fun conectar(nuevaIp: String? = null) {
        if (nuevaIp != null) {
            ip = nuevaIp.trim()
            prefs.edit().putString("ip", ip).apply()
        }
        if (ip.isBlank()) {
            estado = Estado.SIN_TELE
            return
        }
        ws?.close(1000, null)
        ws = null
        estado = Estado.CONECTANDO
        mensaje = ""

        val nombre = Base64.encodeToString("MI TELE".toByteArray(), Base64.NO_WRAP)
        val token = prefs.getString("token_$ip", null)
        val url = buildString {
            append("wss://").append(ip).append(":8002/api/v2/channels/samsung.remote.control?name=").append(nombre)
            if (!token.isNullOrBlank()) append("&token=").append(token)
        }

        ws = cliente.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (ws === webSocket && estado == Estado.CONECTANDO) estado = Estado.ESPERANDO_PERMISO
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (ws === webSocket) recibir(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (ws !== webSocket) return
                ws = null
                estado = Estado.ERROR
                mensaje = "No encuentro la tele. Comprueba que está encendida y en la misma wifi que el móvil."
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (ws !== webSocket) return
                ws = null
                estado = Estado.ERROR
                mensaje = "Se ha perdido la conexión con la tele."
            }
        })
    }

    private fun recibir(texto: String) {
        val j = try { JSONObject(texto) } catch (e: Exception) { return }
        when (j.optString("event")) {
            "ms.channel.connect" -> {
                val token = j.optJSONObject("data")?.optString("token").orEmpty()
                if (token.isNotBlank()) prefs.edit().putString("token_$ip", token).apply()
                estado = Estado.CONECTADA
                mensaje = ""
                pedirApps()
            }
            "ms.channel.unauthorized" -> {
                estado = Estado.ERROR
                mensaje = "La tele no ha dado permiso. Pulsa «Volver a conectar» y acepta el aviso en la tele con el mando."
            }
            "ms.channel.timeOut" -> {
                estado = Estado.ERROR
                mensaje = "Nadie aceptó el aviso en la tele a tiempo. Vuelve a intentarlo."
            }
            "ed.installedApp.get" -> {
                val lista = j.optJSONObject("data")?.optJSONArray("data") ?: return
                apps = (0 until lista.length()).map { lista.getJSONObject(it) }.map {
                    AppTele(it.optString("appId"), it.optString("name"), it.optInt("app_type", 2))
                }
            }
        }
    }

    private fun enviar(orden: JSONObject): Boolean {
        val socket = ws
        if (socket == null || estado != Estado.CONECTADA) {
            if (estado != Estado.CONECTANDO && estado != Estado.ESPERANDO_PERMISO) conectar()
            return false
        }
        return socket.send(orden.toString())
    }

    /** Pulsa una tecla del mando, por ejemplo KEY_PAUSE o KEY_VOLUP. */
    fun tecla(codigo: String): Boolean = enviar(
        JSONObject()
            .put("method", "ms.remote.control")
            .put("params", JSONObject()
                .put("Cmd", "Click")
                .put("DataOfCmd", codigo)
                .put("Option", "false")
                .put("TypeOfRemote", "SendRemoteKey"))
    )

    /** Marca un número de canal tecla a tecla (para el deco, si la tele se lo pasa). */
    fun canal(numero: Int) {
        scope.launch {
            numero.toString().forEach { c ->
                tecla("KEY_$c")
                delay(350)
            }
        }
    }

    private fun pedirApps(): Boolean = enviar(
        JSONObject()
            .put("method", "ms.channel.emit")
            .put("params", JSONObject().put("event", "ed.installedApp.get").put("to", "host"))
    )

    /** Abre una app de la tele buscándola por su nombre (Netflix, DAZN…). */
    fun abrir(etiqueta: String, claves: List<String>): Boolean {
        val app = apps.firstOrNull { a -> claves.any { a.nombre.contains(it, ignoreCase = true) } }
        if (app == null) {
            mensaje = if (apps.isEmpty()) "Todavía estoy leyendo las apps de la tele. Prueba otra vez en un momento."
            else "No encuentro $etiqueta instalada en la tele."
            if (apps.isEmpty()) pedirApps()
            return false
        }
        mensaje = ""
        return enviar(
            JSONObject()
                .put("method", "ms.channel.emit")
                .put("params", JSONObject()
                    .put("event", "ed.apps.launch")
                    .put("to", "host")
                    .put("data", JSONObject()
                        .put("appId", app.id)
                        .put("action_type", if (app.tipo == 2) "DEEP_LINK" else "NATIVE_LAUNCH")))
        )
    }

    /** Busca la tele en la wifi de casa probando todas las direcciones. */
    fun buscar() {
        if (buscando) return
        buscando = true
        mensaje = "Buscando la tele en la wifi…"
        scope.launch {
            val base = ipDelMovil()?.substringBeforeLast('.')
            if (base == null) {
                buscando = false
                mensaje = "El móvil no está conectado a la wifi de casa."
                return@launch
            }
            val encontrada = coroutineScope {
                (1..254).map { n ->
                    async { if (esTeleSamsung("$base.$n")) "$base.$n" else null }
                }.awaitAll().firstOrNull { it != null }
            }
            buscando = false
            if (encontrada != null) {
                mensaje = ""
                conectar(encontrada)
            } else {
                mensaje = "No he encontrado la tele. Enciéndela y vuelve a buscar."
            }
        }
    }

    private fun esTeleSamsung(host: String): Boolean = try {
        clienteRapido.newCall(Request.Builder().url("http://$host:8001/api/v2/").build()).execute().use { r ->
            r.isSuccessful && (r.body?.string() ?: "").contains("Samsung", ignoreCase = true)
        }
    } catch (e: Exception) {
        false
    }

    private fun ipDelMovil(): String? {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return null
        val red = cm.activeNetwork ?: return null
        val lp = cm.getLinkProperties(red) ?: return null
        return lp.linkAddresses.map { it.address }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    }
}
