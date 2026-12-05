package es.aycart.mitele

import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

val Marino = Color(0xFF1B3A6B)
val Rojo = Color(0xFFC62828)
val Fondo = Color(0xFFFAFAF7)
val Texto = Color(0xFF1F2328)
val Gris = Color(0xFF5B6066)
val Borde = Color(0xFFE4E2DC)
val AzulClaro = Color(0xFFE7EFFB)
val Oscuro = Color(0xFF1F2328)
val Oscuro2 = Color(0xFF2E343B)

class MainActivity : ComponentActivity() {
    private lateinit var tv: SamsungTv
    private lateinit var asistente: Asistente

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tv = SamsungTv(applicationContext)
        asistente = Asistente(applicationContext, tv, Cuaderno(applicationContext), Tmdb())
        tv.conectar()
        setContent { PantallaInicio(asistente) }
    }

    override fun onResume() {
        super.onResume()
        if (tv.estado == Estado.ERROR) tv.conectar()
        asistente.comprobarPendiente()
    }
}

@Composable
fun PantallaInicio(a: Asistente) {
    val tv = a.tv
    var ajustando by remember { mutableStateOf<Serie?>(null) }
    val escuchar = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val texto = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!texto.isNullOrBlank()) a.procesar(texto)
    }
    val hablar: () -> Unit = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "¿Qué quieres ver?")
        }
        try { escuchar.launch(intent) } catch (e: Exception) { a.decir("Este móvil no tiene el reconocimiento de voz activado.") }
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Marino, secondary = Rojo, background = Fondo, surface = Color.White)) {
        Surface(Modifier.fillMaxSize(), color = Fondo) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Cabecera(tv)
                    if (tv.estado != Estado.CONECTADA) PanelConexion(tv)
                    if (tv.mensaje.isNotBlank()) Aviso(tv.mensaje)

                    BotonHablar(hablar)
                    if (a.oido.isNotBlank() || a.respuesta.isNotBlank()) Respuesta(a)

                    val series = a.cuaderno.series.filter { it.tipo == "tv" }
                    Titulo("Lo que estoy viendo")
                    if (series.isEmpty()) {
                        Aviso("Aquí saldrán tus series. Pulsa «Pulsa y habla» y di, por ejemplo: «pon Reacher».")
                    } else {
                        series.take(6).forEach { s ->
                            TarjetaSerie(s, onSeguir = { a.ponerSerie(s) }, onTocar = { ajustando = s })
                        }
                    }

                    Titulo("Poner ahora")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Boton("Noticias\nAntena 3", Modifier.weight(1f), alto = 76.dp, tam = 16.sp) { a.procesar("antena 3") }
                        Boton("Fórmula 1", Modifier.weight(1f), alto = 76.dp, tam = 16.sp) { a.procesar("formula 1") }
                        Boton("Motos", Modifier.weight(1f), alto = 76.dp, tam = 16.sp) { a.procesar("motos") }
                    }

                    Titulo("Plataformas")
                    plataformas.chunked(2).forEach { fila ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            fila.forEach { p ->
                                Boton(p.etiqueta, Modifier.weight(1f)) { a.abrirPlataforma(p.etiqueta) }
                            }
                            if (fila.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }

                    Titulo("Canales y volumen")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Boton("Canal +", Modifier.weight(1f)) { tv.tecla("KEY_CHUP") }
                        Boton("Volumen +", Modifier.weight(1f)) { tv.tecla("KEY_VOLUP") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Boton("Canal −", Modifier.weight(1f)) { tv.tecla("KEY_CHDOWN") }
                        Boton("Volumen −", Modifier.weight(1f)) { tv.tecla("KEY_VOLDOWN") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Boton("Silencio", Modifier.weight(1f)) { tv.tecla("KEY_MUTE") }
                        Boton("Encender / Apagar", Modifier.weight(1f), tam = 16.sp) { tv.tecla("KEY_POWER") }
                    }

                    Titulo("Moverse por la pantalla")
                    Cruceta(tv)
                    Spacer(Modifier.height(8.dp))
                }
                BarraMando(tv)
            }
        }

        // Ventanas
        if (a.opciones.isNotEmpty()) DialogoOpciones(a)
        if (a.eligiendoPlataforma != null) DialogoPlataforma(a)
        a.preguntaFin?.let { s -> DialogoFin(a, s) }
        ajustando?.let { s ->
            DialogoAjustar(
                s = a.cuaderno.series.firstOrNull { it.id == s.id } ?: s,
                cuaderno = a.cuaderno,
                onCerrar = { ajustando = null },
            )
        }
    }
}

@Composable
fun BotonHablar(onClick: () -> Unit) {
    val vibrar = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Marino)
            .clickable { vibrar.performHapticFeedback(HapticFeedbackType.LongPress); onClick() }
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(Color(0x2EFFFFFF)),
            contentAlignment = Alignment.Center
        ) {
            Text("🎤", fontSize = 30.sp)
        }
        Column {
            Text("Pulsa y habla", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("«Pon la última serie que vi»", color = Color(0xEBFFFFFF), fontSize = 16.sp)
        }
    }
}

@Composable
fun Respuesta(a: Asistente) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .border(2.dp, Marino, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (a.oido.isNotBlank()) Text("Has dicho: «${a.oido}»", fontSize = 15.sp, color = Gris)
        if (a.respuesta.isNotBlank()) Text(a.respuesta, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Texto)
    }
}

@Composable
fun Portada(poster: String?, nombre: String, ancho: Dp, alto: Dp) {
    val url = urlPoster(poster)
    if (url != null) {
        AsyncImage(
            model = url,
            contentDescription = nombre,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(ancho, alto).clip(RoundedCornerShape(10.dp))
        )
    } else {
        Box(
            Modifier.size(ancho, alto).clip(RoundedCornerShape(10.dp)).background(Marino),
            contentAlignment = Alignment.Center
        ) {
            Text(nombre.take(1).uppercase(), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun TarjetaSerie(s: Serie, onSeguir: () -> Unit, onTocar: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .border(1.dp, Borde, RoundedCornerShape(18.dp))
            .clickable { onTocar() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Portada(s.poster, s.nombre, 58.dp, 84.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(s.nombre, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Texto)
            Text("${s.plataforma} · Temporada ${s.temporada}", fontSize = 15.sp, color = Gris)
            Text("Toca el capítulo ${s.capitulo}", fontSize = 16.sp, color = Texto, fontWeight = FontWeight.Bold)
        }
        Boton("Poner", fondo = Marino, color = Color.White, borde = false, alto = 52.dp, tam = 17.sp) { onSeguir() }
    }
}

@Composable
fun DialogoOpciones(a: Asistente) {
    AlertDialog(
        onDismissRequest = { a.cancelar() },
        title = { Text("¿Cuál es?", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                a.opciones.forEach { r ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, Borde, RoundedCornerShape(14.dp))
                            .clickable { a.elegido(r) }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Portada(r.poster, r.nombre, 50.dp, 74.dp)
                        Column {
                            Text(r.nombre, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text((if (r.tipo == "tv") "Serie" else "Película") + (if (r.anio.isNotBlank()) " · ${r.anio}" else ""), fontSize = 15.sp, color = Gris)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { a.cancelar() }) { Text("Cancelar", fontSize = 17.sp) } }
    )
}

@Composable
fun DialogoPlataforma(a: Asistente) {
    val r = a.eligiendoPlataforma ?: return
    AlertDialog(
        onDismissRequest = { a.cancelar() },
        title = { Text("¿Dónde ves ${r.nombre}?", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                a.plataformasPosibles.forEach { p ->
                    Boton(p, Modifier.fillMaxWidth(), alto = 56.dp) { a.plataformaElegida(p) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { a.cancelar() }) { Text("Cancelar", fontSize = 17.sp) } }
    )
}

@Composable
fun DialogoFin(a: Asistente, s: Serie) {
    AlertDialog(
        onDismissRequest = { a.noTerminado() },
        title = { Text("¿Has terminado el capítulo ${s.capitulo} de ${s.nombre}?", fontWeight = FontWeight.Bold, fontSize = 22.sp) },
        text = { Text("${s.plataforma} · Temporada ${s.temporada}", fontSize = 17.sp, color = Gris) },
        confirmButton = {
            Boton("Sí, lo terminé", fondo = Marino, color = Color.White, borde = false) { a.terminado(s) }
        },
        dismissButton = {
            Boton("No, a medias") { a.noTerminado() }
        }
    )
}

@Composable
fun DialogoAjustar(s: Serie, cuaderno: Cuaderno, onCerrar: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(s.nombre, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("¿Por dónde vas?", fontSize = 17.sp, color = Gris)
                Contador("Temporada", s.temporada,
                    menos = { cuaderno.cambiar(s, s.temporada - 1, 1) },
                    mas = { cuaderno.cambiar(s, s.temporada + 1, 1) })
                Contador("Capítulo", s.capitulo,
                    menos = { cuaderno.cambiar(s, s.temporada, s.capitulo - 1) },
                    mas = { cuaderno.cambiar(s, s.temporada, s.capitulo + 1) })
                Text("Ya has visto ${cuaderno.vistos(s)} capítulos.", fontSize = 16.sp, color = Texto)
                TextButton(onClick = { cuaderno.quitar(s); onCerrar() }) {
                    Text("Quitar de la lista", color = Rojo, fontSize = 16.sp)
                }
            }
        },
        confirmButton = { Boton("Listo", fondo = Marino, color = Color.White, borde = false, alto = 52.dp) { onCerrar() } }
    )
}

@Composable
fun Contador(etiqueta: String, valor: Int, menos: () -> Unit, mas: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(etiqueta, fontSize = 18.sp, modifier = Modifier.width(110.dp))
        Boton("−", alto = 52.dp, tam = 24.sp, modifier = Modifier.width(56.dp)) { menos() }
        Text("$valor", fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(44.dp))
        Boton("+", alto = 52.dp, tam = 24.sp, modifier = Modifier.width(56.dp)) { mas() }
    }
}

@Composable
fun Cabecera(tv: SamsungTv) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("MI TELE", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Texto, modifier = Modifier.weight(1f))
        val (texto, fondo, color) = when (tv.estado) {
            Estado.CONECTADA -> Triple("Tele conectada", AzulClaro, Marino)
            Estado.CONECTANDO -> Triple("Conectando…", AzulClaro, Marino)
            Estado.ESPERANDO_PERMISO -> Triple("Acepta en la tele", Color(0xFFFDECEA), Rojo)
            Estado.SIN_TELE -> Triple("Sin tele", Color(0xFFFDECEA), Rojo)
            Estado.ERROR -> Triple("Sin conexión", Color(0xFFFDECEA), Rojo)
        }
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(fondo).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(8.dp))
            Text(texto, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun PanelConexion(tv: SamsungTv) {
    var ipEscrita by remember { mutableStateOf(tv.ip) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (tv.estado) {
            Estado.ESPERANDO_PERMISO -> {
                Text("En la tele ha salido un aviso.", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Texto)
                Text("Pulsa «Permitir» con el mando de la tele. Solo hace falta la primera vez.", fontSize = 17.sp, color = Gris)
                Text("Si en la tele no sale ningún aviso, pulsa aquí:", fontSize = 15.sp, color = Gris)
                Boton("Volver a conectar", Modifier.fillMaxWidth(), fondo = Marino, color = Color.White, borde = false) { tv.pedirPermisoDeNuevo() }
            }
            Estado.CONECTANDO -> {
                Text("Conectando con la tele…", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Texto)
            }
            else -> {
                Text("Conectar con la tele", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Texto)
                Text("Enciende la tele y comprueba que el móvil está en la wifi de casa.", fontSize = 16.sp, color = Gris)
                Boton(
                    if (tv.buscando) "Buscando…" else "Buscar la tele",
                    Modifier.fillMaxWidth(), fondo = Marino, color = Color.White, borde = false
                ) { tv.buscar() }
                if (tv.ip.isNotBlank()) {
                    Boton("Volver a conectar", Modifier.fillMaxWidth()) { tv.pedirPermisoDeNuevo() }
                }
                Text("O escribe la dirección de la tele (la ves en la tele: Configuración › General › Red › Estado de red › Ajustes IP):", fontSize = 14.sp, color = Gris)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = ipEscrita,
                        onValueChange = { ipEscrita = it },
                        placeholder = { Text("192.168.1.50") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    Boton("Conectar", fondo = Marino, color = Color.White, borde = false, alto = 56.dp) {
                        if (ipEscrita.isNotBlank()) tv.conectar(ipEscrita)
                    }
                }
            }
        }
    }
}

@Composable
fun Aviso(texto: String) {
    Text(
        texto,
        fontSize = 16.sp,
        color = Color(0xFF173A6E),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFEAF1FB))
            .padding(14.dp)
    )
}

@Composable
fun Titulo(texto: String) {
    Text(texto, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Texto)
}

@Composable
fun Cruceta(tv: SamsungTv) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Spacer(Modifier.weight(1f))
            Boton("▲", Modifier.weight(1f), tam = 24.sp) { tv.tecla("KEY_UP") }
            Spacer(Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Boton("◀", Modifier.weight(1f), tam = 24.sp) { tv.tecla("KEY_LEFT") }
            Boton("OK", Modifier.weight(1f), fondo = Marino, color = Color.White, borde = false, tam = 22.sp) { tv.tecla("KEY_ENTER") }
            Boton("▶", Modifier.weight(1f), tam = 24.sp) { tv.tecla("KEY_RIGHT") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Spacer(Modifier.weight(1f))
            Boton("▼", Modifier.weight(1f), tam = 24.sp) { tv.tecla("KEY_DOWN") }
            Spacer(Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Boton("Volver", Modifier.weight(1f)) { tv.tecla("KEY_RETURN") }
            Boton("Inicio", Modifier.weight(1f)) { tv.tecla("KEY_HOME") }
        }
    }
}

@Composable
fun BarraMando(tv: SamsungTv) {
    var pausado by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Oscuro)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Boton("« Atrasar", Modifier.weight(1f), fondo = Oscuro2, color = Color.White, borde = false, alto = 68.dp, tam = 16.sp) {
            tv.tecla("KEY_REWIND")
        }
        Boton(
            if (pausado) "Seguir" else "Pausa",
            Modifier.weight(1.3f), fondo = Rojo, color = Color.White, borde = false, alto = 68.dp, tam = 20.sp
        ) {
            if (tv.tecla(if (pausado) "KEY_PLAY" else "KEY_PAUSE")) pausado = !pausado
        }
        Boton("Adelantar »", Modifier.weight(1f), fondo = Oscuro2, color = Color.White, borde = false, alto = 68.dp, tam = 16.sp) {
            tv.tecla("KEY_FF")
        }
    }
}

@Composable
fun Boton(
    texto: String,
    modifier: Modifier = Modifier,
    fondo: Color = Color.White,
    color: Color = Texto,
    borde: Boolean = true,
    alto: Dp = 64.dp,
    tam: TextUnit = 18.sp,
    onClick: () -> Unit,
) {
    val vibrar = LocalHapticFeedback.current
    Button(
        onClick = {
            vibrar.performHapticFeedback(HapticFeedbackType.LongPress)
            onClick()
        },
        modifier = modifier.height(alto),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = fondo, contentColor = color),
        border = if (borde) BorderStroke(1.dp, Borde) else null,
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
        Text(texto, fontSize = tam, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}
