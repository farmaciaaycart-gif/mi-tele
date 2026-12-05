package es.aycart.mitele

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer

/** Quita acentos, mayúsculas y signos para comparar lo que se dice con los nombres. */
fun normalizar(texto: String): String =
    Normalizer.normalize(texto.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

data class Serie(
    val id: Int,
    val tipo: String,              // "tv" o "movie"
    val nombre: String,
    val poster: String?,
    val plataforma: String,
    val temporada: Int = 1,
    val capitulo: Int = 1,         // el capítulo que le toca ver
    val episodios: List<Int> = emptyList(), // nº de capítulos de cada temporada
    val ultimaVez: Long = System.currentTimeMillis(),
)

/** El cuaderno donde la app apunta las series y por qué capítulo va. */
class Cuaderno(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("cuaderno", Context.MODE_PRIVATE)

    var series by mutableStateOf(cargar())
        private set

    private fun cargar(): List<Serie> = try {
        val arr = JSONArray(prefs.getString("series", "[]"))
        (0 until arr.length()).map { aSerie(arr.getJSONObject(it)) }.sortedByDescending { it.ultimaVez }
    } catch (e: Exception) {
        emptyList()
    }

    private fun salvar() {
        val arr = JSONArray()
        series.forEach { arr.put(aJson(it)) }
        prefs.edit().putString("series", arr.toString()).apply()
    }

    fun guardar(s: Serie) {
        series = (listOf(s) + series.filter { it.id != s.id }).sortedByDescending { it.ultimaVez }
        salvar()
    }

    fun quitar(s: Serie) {
        series = series.filter { it.id != s.id }
        if (pendienteId == s.id) quitarPendiente()
        salvar()
    }

    fun ultima(): Serie? = series.filter { it.tipo == "tv" }.maxByOrNull { it.ultimaVez }

    fun buscar(nombre: String): Serie? {
        val n = normalizar(nombre)
        if (n.length < 2) return null
        return series.firstOrNull { normalizar(it.nombre) == n }
            ?: series.firstOrNull { val s = normalizar(it.nombre); s.contains(n) || n.contains(s) }
    }

    fun avanzar(s: Serie): Serie {
        var t = s.temporada
        var c = s.capitulo + 1
        val total = s.episodios.getOrNull(t - 1)
        if (total != null && c > total && t < s.episodios.size) {
            t += 1
            c = 1
        }
        val nueva = s.copy(temporada = t, capitulo = c)
        guardar(nueva)
        return nueva
    }

    fun cambiar(s: Serie, temporada: Int, capitulo: Int): Serie {
        val t = temporada.coerceIn(1, maxOf(1, s.episodios.size, temporada))
        val c = capitulo.coerceAtLeast(1)
        val nueva = s.copy(temporada = t, capitulo = c)
        guardar(nueva)
        return nueva
    }

    fun vistos(s: Serie): Int = s.episodios.take(s.temporada - 1).sum() + (s.capitulo - 1)

    // Serie puesta desde la app y a la espera de preguntar si terminó el capítulo
    val pendienteId: Int get() = prefs.getInt("pend_id", 0)
    val pendienteDesde: Long get() = prefs.getLong("pend_desde", 0)

    fun marcarPendiente(s: Serie) {
        prefs.edit().putInt("pend_id", s.id).putLong("pend_desde", System.currentTimeMillis()).apply()
    }

    fun quitarPendiente() {
        prefs.edit().remove("pend_id").remove("pend_desde").apply()
    }

    private fun aJson(s: Serie) = JSONObject()
        .put("id", s.id).put("tipo", s.tipo).put("nombre", s.nombre)
        .put("poster", s.poster ?: "").put("plataforma", s.plataforma)
        .put("temporada", s.temporada).put("capitulo", s.capitulo)
        .put("episodios", JSONArray(s.episodios)).put("ultimaVez", s.ultimaVez)

    private fun aSerie(j: JSONObject): Serie {
        val ep = j.optJSONArray("episodios") ?: JSONArray()
        return Serie(
            id = j.optInt("id"),
            tipo = j.optString("tipo", "tv"),
            nombre = j.optString("nombre"),
            poster = j.optString("poster").takeIf { it.isNotBlank() },
            plataforma = j.optString("plataforma"),
            temporada = j.optInt("temporada", 1),
            capitulo = j.optInt("capitulo", 1),
            episodios = (0 until ep.length()).map { ep.getInt(it) },
            ultimaVez = j.optLong("ultimaVez"),
        )
    }
}
