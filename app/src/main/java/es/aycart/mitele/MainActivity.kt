package es.aycart.mitele

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tv = SamsungTv(applicationContext)
        tv.conectar()
        setContent { PantallaInicio(tv) }
    }

    override fun onResume() {
        super.onResume()
        if (tv.estado == Estado.ERROR) tv.conectar()
    }
}

data class Plataforma(val etiqueta: String, val claves: List<String>)

val plataformas = listOf(
    Plataforma("Netflix", listOf("netflix")),
    Plataforma("Prime Video", listOf("prime video", "amazon")),
    Plataforma("Disney+", listOf("disney")),
    Plataforma("Apple TV", listOf("apple tv")),
    Plataforma("DAZN", listOf("dazn")),
    Plataforma("Movistar+", listOf("movistar")),
    Plataforma("YouTube", listOf("youtube")),
)

@Composable
fun PantallaInicio(tv: SamsungTv) {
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

                    Titulo("Poner una plataforma")
                    plataformas.chunked(2).forEach { fila ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            fila.forEach { p ->
                                Boton(p.etiqueta, Modifier.weight(1f)) { tv.abrir(p.etiqueta, p.claves) }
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
                    Boton("Volver a conectar", Modifier.fillMaxWidth()) { tv.conectar() }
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
