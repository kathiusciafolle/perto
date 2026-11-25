package com.bitchat.android.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitchat.android.R
import com.bitchat.android.model.BitchatMessage
import kotlinx.coroutines.delay
import kotlin.random.Random

// ─────────────────────────────────────────────────────────────────────────────
// Perto e radar (21–28): "me encontre", som e gráfico do sinal, modo discreto.
// ─────────────────────────────────────────────────────────────────────────────

object PertoNearbyCodec {
    private val findRegex = Regex("""^🔔 (.+) \[fm]$""", RegexOption.DOT_MATCHES_ALL)
    private val foundRegex = Regex("""^📣 (.+) \[fm-ok]$""", RegexOption.DOT_MATCHES_ALL)

    fun findMe(text: String) = "🔔 $text [fm]"
    fun foundMe(text: String) = "📣 $text [fm-ok]"
    fun isFindMe(content: String) = findRegex.matches(content.trim())
    fun isFoundMe(content: String) = foundRegex.matches(content.trim())
    fun text(content: String): String =
        findRegex.matchEntire(content.trim())?.groupValues?.get(1)
            ?: foundRegex.matchEntire(content.trim())?.groupValues?.get(1)
            ?: content
}

/** Bipe curto para o "quente ou frio" (23). */
class PertoBeeper {
    private var tone: ToneGenerator? = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }.getOrNull()

    fun beep(closeness: Float) {
        val t = if (closeness > 0.75f) ToneGenerator.TONE_PROP_BEEP2 else ToneGenerator.TONE_PROP_BEEP
        runCatching { tone?.startTone(t, (60 + closeness * 80).toInt()) }
    }

    fun release() {
        runCatching { tone?.release() }
        tone = null
    }
}

/** Gráfico do sinal Bluetooth ao vivo no "Achar" (24). [values] em dBm. */
@Composable
fun PertoSignalChart(values: List<Int>, color: Color, modifier: Modifier = Modifier) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.fillMaxWidth().height(70.dp)) {
        // Linhas de referência: perto (-65) e longe (-88).
        listOf(-65, -78, -88).forEach { ref ->
            val y = size.height * (1f - ((ref + 100).coerceIn(0, 60) / 60f))
            drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        }
        if (values.size < 2) return@Canvas
        val step = size.width / (PERTO_SIGNAL_HISTORY - 1)
        val offset = PERTO_SIGNAL_HISTORY - values.size
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = (offset + i) * step
            val y = size.height * (1f - ((v + 100).coerceIn(0, 60) / 60f))
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(width = 3.dp.toPx()))
    }
}

const val PERTO_SIGNAL_HISTORY = 40

private fun vibratePattern(context: Context) {
    runCatching {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 200, 500, 200, 900), -1))
    }
}

/**
 * "Me encontre" (26): quando um amigo pede, o celular toca alto e vibra até a pessoa
 * responder. Fica de olho nas conversas privadas.
 */
@Composable
fun PertoFindMeWatcher(viewModel: ChatViewModel) {
    val context = LocalContext.current
    val privateChats by viewModel.privateChats.collectAsStateWithLifecycle()
    val me by viewModel.nickname.collectAsStateWithLifecycle()
    // Pedidos que já estavam aqui quando o app abriu não tocam de novo.
    val handled = remember {
        mutableStateListOf<String>().apply {
            viewModel.privateChats.value.values.flatten().filter { PertoNearbyCodec.isFindMe(it.content) }.forEach { add(it.id) }
        }
    }
    var ringing by remember { mutableStateOf<Pair<String, BitchatMessage>?>(null) }

    LaunchedEffect(privateChats) {
        if (ringing != null) return@LaunchedEffect
        val now = System.currentTimeMillis()
        for ((key, msgs) in privateChats) {
            val req = msgs.lastOrNull {
                PertoNearbyCodec.isFindMe(it.content) && it.sender != me && it.id !in handled &&
                    now - it.timestamp.time < 5 * 60_000L
            } ?: continue
            handled += req.id
            ringing = key to req
            break
        }
    }

    val current = ringing ?: return
    val (conversation, req) = current
    val ringtone = remember(req.id) {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            RingtoneManager.getRingtone(context, uri)?.apply {
                audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            }
        }.getOrNull()
    }
    LaunchedEffect(req.id) {
        runCatching { ringtone?.play() }
        // Para sozinho depois de 1 minuto.
        repeat(20) {
            vibratePattern(context)
            delay(3_000)
        }
        runCatching { ringtone?.stop() }
    }
    DisposableEffect(req.id) { onDispose { runCatching { ringtone?.stop() } } }
    val hereText = stringResource(R.string.perto_findme_here)
    val stop = { runCatching { ringtone?.stop() }; ringing = null }
    AlertDialog(
        onDismissRequest = {},
        icon = { Icon(Icons.Outlined.NotificationsActive, null, tint = Color(0xFFE24B4A)) },
        title = { Text(stringResource(R.string.perto_findme_title, req.sender)) },
        text = { Text(stringResource(R.string.perto_findme_body)) },
        confirmButton = {
            Button(onClick = {
                viewModel.sendPertoPrivateMessage(conversation, PertoNearbyCodec.foundMe(hereText))
                stop()
            }) { Text(stringResource(R.string.perto_findme_reply)) }
        },
        dismissButton = { TextButton(onClick = stop) { Text(stringResource(R.string.perto_findme_stop)) } }
    )
}

/** Modo discreto (28): o nome vira "anon1234" e volta quando desliga. */
object PertoDiscreet {
    private const val PREFS = "perto_settings"
    private const val KEY_ON = "discreet_on"
    private const val KEY_REAL = "discreet_real_nickname"

    fun isOn(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false)

    fun set(context: Context, viewModel: ChatViewModel, on: Boolean) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (on == isOn(context)) return
        if (on) {
            p.edit().putBoolean(KEY_ON, true).putString(KEY_REAL, viewModel.nickname.value).apply()
            viewModel.setNickname("anon${Random.nextInt(1000, 9999)}")
        } else {
            val real = p.getString(KEY_REAL, null)
            p.edit().putBoolean(KEY_ON, false).remove(KEY_REAL).apply()
            if (!real.isNullOrBlank()) viewModel.setNickname(real)
        }
    }
}
