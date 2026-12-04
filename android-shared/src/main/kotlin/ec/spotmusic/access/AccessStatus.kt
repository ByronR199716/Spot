package ec.spotmusic.access

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** "Mi acceso": tiempo restante, fecha de vencimiento y código enmascarado. */
@Composable
fun AccessStatusCard(modifier: Modifier = Modifier) {
    val status = LocalAccessStatus.current ?: return
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(30_000)
        }
    }
    val leftMs = status.expiresMs - (nowMs + status.serverOffsetMs)
    val expiresText = remember(status.expiresMs, status.serverOffsetMs) {
        SimpleDateFormat("d 'de' MMMM 'de' yyyy, HH:mm", Locale.forLanguageTag("es"))
            .format(Date(status.expiresMs - status.serverOffsetMs))
    }
    Column(
        modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Mi acceso", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        StatusRow("Tiempo restante", formatRemaining(leftMs))
        StatusRow("Vence", expiresText)
        StatusRow("Suscripción", maskCode(status.code))
    }
}

@Composable
private fun StatusRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = AccessMuted, fontSize = 14.sp)
        Text(value, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** Muestra solo los últimos 4 caracteres del código: XXXX-XXXX-AB12. */
private fun maskCode(code: String): String = "XXXX-XXXX-${code.filter { it.isLetterOrDigit() }.uppercase().takeLast(4)}"

private fun formatRemaining(ms: Long): String {
    if (ms <= 0) return "Vencido"
    val totalMinutes = ms / 60_000
    val days = totalMinutes / (60 * 24)
    val hours = (totalMinutes / 60) % 24
    val minutes = totalMinutes % 60
    return when {
        days >= 1 -> "${plural(days, "día", "días")} y ${plural(hours, "hora", "horas")}"
        hours >= 1 -> "${plural(hours, "hora", "horas")} y ${plural(minutes, "minuto", "minutos")}"
        else -> plural(minutes.coerceAtLeast(1), "minuto", "minutos")
    }
}

private fun plural(n: Long, one: String, many: String) = "$n ${if (n == 1L) one else many}"
