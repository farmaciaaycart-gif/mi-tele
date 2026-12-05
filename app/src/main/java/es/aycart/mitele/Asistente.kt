package es.aycart.mitele

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

data class Plataforma(val etiqueta: String, val claves: List<String>)

val plataformas = listOf(
    Plataforma("Netflix", listOf("netflix")),
    Plataforma("Prime Video", listOf("prime video", "amazon")),
    Plataforma("Disney+", listOf("disney")),
    Plataforma("Apple TV", listOf("apple tv")),
    Plataforma("DAZN", listOf("dazn")),
    Plataforma("Movistar+", listOf("movistar")),
    Plataforma("HBO Max", listOf("hbo max", "max")),
    Plataforma("SkyShowtime", listOf("skyshowtime")),
    Plataforma("YouTube", listOf("youtube")),
)

fun plataformaDeProveedor(proveedor: String): String? {
    val n = proveedor.lowercase()
    return when {
        "netflix" in n -> "Netflix"
        "prime video" in n || n.startsWith("amazon prime") -> "Prime Video"
        "disney" in n -> "Disney+"
        "apple tv" in n -> "Apple TV"
        "movistar" in n -> "Movistar+"
        "dazn" in n -> "DAZN"
        "youtube" in n -> "YouTube"
        "skyshowtime" in n -> "SkyShowtime"
        n == "max" || "hbo" in n -> "HBO Max"
        else -> null
    }
}

/** Plataformas que tienen dentro del deco de Movistar+ (entrada HDMI 1). */
val enElDeco = setOf("HBO Max", "SkyShowtime", "Disney+", "Apple TV", "DAZN")

/** Entiende lo que se le dice y lo convierte en órdenes para la tele y el cuaderno. */
class Asistente(ctx: Context, val tv: SamsungTv, val cuaderno: Cuaderno, private val tmdb: Tmdb) {

    var oido by mutableStateOf("")
        private set
    var respuesta by mutableStateOf("")
        private set
    var pensando by mutableStateOf(false)
        private set
    var opciones by mutableStateOf<List<Resultado>>(emptyList())
        private set
    var eligiendoPlataforma by mutableStateOf<Resultado?>(null)
        private set
    var plataformasPosibles by mutableStateOf<List<String>>(emptyList())
        private set
    var preguntaFin by mutableStateOf<Serie?>(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var voz: TextToSpeech? = null

    init {
        voz = TextToSpeech(ctx.applicationContext) { estado ->
            if (estado == TextToSpeech.SUCCESS) voz?.language = Locale("es", "ES")
        }
    }

    fun decir(texto: String) {
        respuesta = texto
        voz?.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "mitele")
    }

    private fun hay(t: String, vararg palabras: String) =
        palabras.any { Regex("(^| )" + Regex.escape(it) + "( |$)").containsMatchIn(t) }

    private fun empieza(t: String, vararg palabras: String) =
        palabras.any { t == it || t.startsWith("$it ") }

    fun procesar(texto: String) {
        oido = texto
        val t = normalizar(texto)
        if (t.isBlank()) return

        when {
            // ¿Cuántos capítulos llevo de…?
            (hay(t, "cuantos", "cuantas", "cuanto") && (t.contains("capitulo") || hay(t, "llevo", "visto"))) -> {
                val nombre = t.substringAfterLast(" de ", "")
                val s = cuaderno.buscar(nombre) ?: cuaderno.ultima()
                if (s == null) decir("Todavía no tengo apuntada ninguna serie.")
                else decir("De ${s.nombre} llevas ${cuaderno.vistos(s)} capítulos. Te toca la temporada ${s.temporada}, capítulo ${s.capitulo}, en ${s.plataforma}.")
            }

            // He terminado el capítulo
            (hay(t, "termine", "acabe") || t.contains("he terminado") || t.contains("he acabado")) -> {
                val s = cuaderno.ultima()
                if (s == null) decir("No sé qué serie estabas viendo.")
                else terminado(s)
            }

            // Enséñame lo que estoy viendo
            (t.contains("estoy viendo") || t.contains("mis series") || hay(t, "ensename")) -> {
                val lista = cuaderno.series.filter { it.tipo == "tv" }
                if (lista.isEmpty()) decir("Todavía no tengo apuntada ninguna serie. Dime, por ejemplo, pon Reacher.")
                else decir("Estás viendo: " + lista.take(5).joinToString(", ") { "${it.nombre} en ${it.plataforma}" } + ".")
            }

            // La última serie
            (hay(t, "ultima", "ultimo") || t.contains("estaba viendo") || t.contains("sigue la serie") ||
                t.contains("seguir viendo") || t.contains("continua la serie")) -> {
                val s = cuaderno.ultima()
                if (s == null) decir("Todavía no tengo apuntada ninguna serie.")
                else ponerSerie(s)
            }

            // Mando
            empieza(t, "para", "parala", "paralo", "pausa", "pausala", "stop", "deten", "detenla") && !hay(t, "pon") ->
                orden("KEY_PAUSE", "En pausa.")
            empieza(t, "sigue", "continua", "reanuda", "play", "dale", "quita la pausa") ->
                orden("KEY_PLAY", "Seguimos.")
            hay(t, "atras", "atrasa", "atrasalo", "retrocede", "rebobina", "vuelve atras") ->
                orden("KEY_REWIND", "Atrasando.")
            hay(t, "adelanta", "adelantalo", "avanza") ->
                orden("KEY_FF", "Adelantando.")
            hay(t, "silencio", "mute") || t.contains("quita el sonido") ->
                orden("KEY_MUTE", "Silencio.")
            hay(t, "sube", "subir") || t.contains("mas alto") || t.contains("mas volumen") ->
                ordenVeces("KEY_VOLUP", 3, "Subo el volumen.")
            hay(t, "baja", "bajar") || t.contains("mas bajo") || t.contains("menos volumen") ->
                ordenVeces("KEY_VOLDOWN", 3, "Bajo el volumen.")
            hay(t, "apaga", "apagar", "enciende", "encender") ->
                orden("KEY_POWER", "Hecho.")

            // Canales (por el deco)
            canalDe(t) != null -> {
                val (numero, nombre) = canalDe(t)!!
                tv.canal(numero)
                decir("Poniendo $nombre.")
            }

            // Deportes
            t.contains("formula") || hay(t, "f1") || t.contains("carrera de coches") ->
                abrirPlataforma("DAZN", "Abriendo DAZN para la Fórmula 1.")
            hay(t, "motos", "motogp", "moto") || t.contains("moto gp") ->
                abrirPlataforma("DAZN", "Abriendo DAZN para las motos.")

            // Plataformas por su nombre
            plataformaDicha(t) != null -> {
                val p = plataformaDicha(t)!!
                abrirPlataforma(p, "Abriendo $p.")
            }

            // Una serie o película por su nombre
            else -> {
                val q = limpiarTitulo(t)
                if (q.isBlank()) decir("No te he entendido. Prueba con: pon Reacher, o para.")
                else buscarTitulo(q)
            }
        }
    }

    private fun canalDe(t: String): Pair<Int, String>? {
        Regex("canal (\\d{1,3})").find(t)?.let { return it.groupValues[1].toInt() to "el canal ${it.groupValues[1]}" }
        return when {
            hay(t, "antena 3", "antena tres") -> 3 to "Antena 3"
            hay(t, "telecinco", "tele 5", "tele cinco") -> 5 to "Telecinco"
            hay(t, "la sexta", "lasexta") -> 6 to "La Sexta"
            hay(t, "la 1", "la uno", "la primera", "tve") -> 1 to "La 1"
            hay(t, "la 2", "la dos") -> 2 to "La 2"
            Regex("(canal|noticias de|pon) cuatro").containsMatchIn(t) -> 4 to "Cuatro"
            else -> null
        }
    }

    private fun plataformaDicha(t: String): String? {
        val sinPon = t.removePrefix("pon ").removePrefix("ponme ").removePrefix("abre ").removePrefix("abreme ").trim()
        if (sinPon.split(" ").size > 3) return null
        return when {
            sinPon.contains("netflix") -> "Netflix"
            sinPon.contains("prime") || sinPon.contains("amazon") -> "Prime Video"
            sinPon.contains("disney") -> "Disney+"
            sinPon.contains("apple") -> "Apple TV"
            sinPon.contains("dazn") || sinPon.contains("dazon") || sinPon.contains("das on") -> "DAZN"
            sinPon.contains("movistar") || sinPon.contains("canal plus") || sinPon.contains("deco") -> "Movistar+"
            sinPon.contains("hbo") || sinPon == "max" -> "HBO Max"
            sinPon.contains("sky") -> "SkyShowtime"
            sinPon.contains("youtube") -> "YouTube"
            else -> null
        }
    }

    private fun limpiarTitulo(t: String): String {
        var q = t
        val prefijos = listOf(
            "quiero ver la serie ", "quiero ver la pelicula ", "quiero ver ",
            "ponme la serie ", "pon la serie ", "ponme la pelicula ", "pon la pelicula ",
            "busca la serie ", "busca la pelicula ", "busca ", "ponme ", "pon ", "abre ",
        )
        for (p in prefijos) if (q.startsWith(p)) { q = q.removePrefix(p); break }
        return q.removePrefix("el ").removePrefix("la ").removePrefix("los ").removePrefix("las ").trim()
    }

    private fun orden(tecla: String, texto: String) {
        if (tv.tecla(tecla)) decir(texto) else decir("La tele no está conectada.")
    }

    private fun ordenVeces(tecla: String, veces: Int, texto: String) {
        if (!tv.tecla(tecla)) { decir("La tele no está conectada."); return }
        scope.launch { repeat(veces - 1) { delay(200); tv.tecla(tecla) } }
        decir(texto)
    }

    fun abrirPlataforma(etiqueta: String, texto: String? = null): Boolean {
        if (etiqueta == "Movistar+") {
            val ok = tv.tecla("KEY_HDMI1")
            decir(if (ok) "Poniendo el deco de Movistar+." else "La tele no está conectada.")
            return ok
        }
        val p = plataformas.firstOrNull { it.etiqueta == etiqueta } ?: return false
        val enLaTele = tv.apps.any { a -> p.claves.any { a.nombre.contains(it, ignoreCase = true) } }
        if (!enLaTele && tv.apps.isNotEmpty() && etiqueta in enElDeco) {
            val ok = tv.tecla("KEY_HDMI1")
            decir(if (ok) "$etiqueta la tienes en el deco. Te pongo Movistar+: entra en sus aplicaciones y elige $etiqueta." else "La tele no está conectada.")
            return ok
        }
        val ok = tv.abrir(p.etiqueta, p.claves)
        if (ok) texto?.let { decir(it) } else decir(tv.mensaje.ifBlank { "La tele no está conectada." })
        return ok
    }

    fun ponerSerie(s: Serie) {
        // ¿Es la última serie que vio en esa plataforma? Netflix la pone delante con «Seguir viendo».
        val ultimaAhi = cuaderno.series.filter { it.plataforma == s.plataforma }.maxByOrNull { it.ultimaVez }
        val autoOk = false // Netflix no siempre pone delante su serie: mejor que él elija en «Seguir viendo»
        val actualizada = s.copy(ultimaVez = System.currentTimeMillis())
        cuaderno.guardar(actualizada)
        if (s.tipo == "tv") cuaderno.marcarPendiente(actualizada)
        val texto = when {
            s.tipo != "tv" -> "Abriendo ${s.nombre} en ${s.plataforma}."
            autoOk -> "Poniendo ${s.nombre} en Netflix. Te toca la temporada ${s.temporada}, capítulo ${s.capitulo}. Empieza en unos segundos."
            else -> "Abriendo ${s.plataforma}. Te toca ${s.nombre}, temporada ${s.temporada}, capítulo ${s.capitulo}. En la tele, baja con las flechas hasta «Seguir viendo» y pulsa OK."
        }
        val ok = abrirPlataforma(s.plataforma, texto)
        if (ok && autoOk) scope.launch { delay(9000); tv.tecla("KEY_ENTER") }
    }

    private fun buscarTitulo(q: String) {
        cuaderno.buscar(q)?.let { ponerSerie(it); return }
        if (!tmdb.disponible) { decir("No puedo buscar series ahora mismo."); return }
        pensando = true
        respuesta = "Buscando «$q»…"
        scope.launch {
            val resultados = tmdb.buscar(q)
            pensando = false
            when {
                resultados.isEmpty() -> decir("No encuentro ninguna serie ni película que se llame $q.")
                resultados.size == 1 || normalizar(resultados[0].nombre) == normalizar(q) -> elegido(resultados[0])
                else -> {
                    opciones = resultados.take(4)
                    decir("He encontrado varias. Toca la que quieres.")
                }
            }
        }
    }

    fun elegido(r: Resultado) {
        opciones = emptyList()
        pensando = true
        respuesta = "Mirando dónde está ${r.nombre}…"
        scope.launch {
            val nuestras = tmdb.proveedores(r).mapNotNull { plataformaDeProveedor(it) }.distinct()
            pensando = false
            when (nuestras.size) {
                1 -> poner(r, nuestras[0])
                0 -> {
                    eligiendoPlataforma = r
                    plataformasPosibles = plataformas.map { it.etiqueta }
                    decir("No sé en qué plataforma está ${r.nombre}. Dime dónde la ves.")
                }
                else -> {
                    eligiendoPlataforma = r
                    plataformasPosibles = nuestras
                    decir("${r.nombre} está en ${nuestras.joinToString(" y ")}. ¿Dónde la quieres ver?")
                }
            }
        }
    }

    fun plataformaElegida(etiqueta: String) {
        val r = eligiendoPlataforma ?: return
        eligiendoPlataforma = null
        plataformasPosibles = emptyList()
        poner(r, etiqueta)
    }

    private fun poner(r: Resultado, plataforma: String) {
        val existente = cuaderno.series.firstOrNull { it.id == r.id }
        if (existente != null) {
            ponerSerie(existente.copy(plataforma = plataforma))
            return
        }
        scope.launch {
            val episodios = if (r.tipo == "tv") tmdb.temporadas(r.id) else emptyList()
            val s = Serie(r.id, r.tipo, r.nombre, r.poster, plataforma, episodios = episodios)
            ponerSerie(s)
            if (r.tipo == "tv") {
                delay(4500)
                respuesta = "La he apuntado en el capítulo 1. Si vas por otro, toca la serie en la lista para cambiarlo."
            }
        }
    }

    fun terminado(s: Serie) {
        preguntaFin = null
        cuaderno.quitarPendiente()
        val n = cuaderno.avanzar(s)
        decir("Apuntado. La próxima vez toca la temporada ${n.temporada}, capítulo ${n.capitulo} de ${n.nombre}.")
    }

    fun noTerminado() {
        preguntaFin = null
        cuaderno.quitarPendiente()
    }

    /** Al volver a la app, si se puso una serie hace rato, pregunta si terminó el capítulo. */
    fun comprobarPendiente() {
        val id = cuaderno.pendienteId
        if (id == 0) return
        val minutos = (System.currentTimeMillis() - cuaderno.pendienteDesde) / 60000
        if (minutos < 15) return
        if (minutos > 24 * 60) { cuaderno.quitarPendiente(); return }
        preguntaFin = cuaderno.series.firstOrNull { it.id == id }
    }

    fun cancelar() {
        opciones = emptyList()
        eligiendoPlataforma = null
        plataformasPosibles = emptyList()
        pensando = false
    }
}
