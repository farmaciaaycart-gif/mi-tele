package es.aycart.mitele

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class Resultado(
    val id: Int,
    val tipo: String,   // "tv" o "movie"
    val nombre: String,
    val anio: String,
    val poster: String?,
)

fun urlPoster(poster: String?): String? = poster?.let { "https://image.tmdb.org/t/p/w185$it" }

/** Base de datos pública de series y películas (TMDB): dice en qué plataforma está cada título en España. */
class Tmdb {
    private val clave = BuildConfig.TMDB_KEY
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    val disponible: Boolean get() = clave.isNotBlank()

    private fun pedir(ruta: String, params: Map<String, String> = emptyMap()): JSONObject? {
        val url = "https://api.themoviedb.org/3/$ruta".toHttpUrl().newBuilder().apply {
            addQueryParameter("api_key", clave)
            params.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
        return try {
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (r.isSuccessful) JSONObject(r.body?.string() ?: "{}") else null
            }
        } catch (e: Exception) {
            null
        }
    }

    suspend fun buscar(texto: String): List<Resultado> = withContext(Dispatchers.IO) {
        val j = pedir("search/multi", mapOf("query" to texto, "language" to "es-ES", "include_adult" to "false"))
            ?: return@withContext emptyList()
        val arr = j.optJSONArray("results") ?: return@withContext emptyList()
        (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { it.optString("media_type") == "tv" || it.optString("media_type") == "movie" }
            .take(5)
            .map {
                val tipo = it.optString("media_type")
                val fecha = if (tipo == "tv") it.optString("first_air_date") else it.optString("release_date")
                val poster = it.optString("poster_path")
                Resultado(
                    id = it.optInt("id"),
                    tipo = tipo,
                    nombre = if (tipo == "tv") it.optString("name") else it.optString("title"),
                    anio = fecha.take(4),
                    poster = poster.takeIf { p -> p.isNotBlank() && p != "null" },
                )
            }
    }

    /** Nombres de las plataformas donde se puede ver en España con suscripción. */
    suspend fun proveedores(r: Resultado): List<String> = withContext(Dispatchers.IO) {
        val es = pedir("${r.tipo}/${r.id}/watch/providers")?.optJSONObject("results")?.optJSONObject("ES")
        val arr = es?.optJSONArray("flatrate") ?: return@withContext emptyList()
        (0 until arr.length()).map { arr.getJSONObject(it).optString("provider_name") }
    }

    /** Número de capítulos de cada temporada (sin contar especiales). */
    suspend fun temporadas(id: Int): List<Int> = withContext(Dispatchers.IO) {
        val arr = pedir("tv/$id", mapOf("language" to "es-ES"))?.optJSONArray("seasons") ?: return@withContext emptyList()
        (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { it.optInt("season_number") > 0 }
            .sortedBy { it.optInt("season_number") }
            .map { it.optInt("episode_count") }
    }
}
