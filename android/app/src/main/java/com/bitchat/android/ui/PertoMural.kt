package com.bitchat.android.ui

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.bitchat.android.R
import com.bitchat.android.model.BitchatMessage
import com.bitchat.android.model.BitchatMessageType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.random.Random

private val MuralOrange = Color(0xFFEF9F27)
private val MuralOrangeDark = Color(0xFF412402)

// ─────────────────────────────────────────────────────────────────────────────
// Mural e grupos (14–20): check-in, aviso fixo, temas, caixa de perguntas, contagem
// regressiva, ponto de encontro, fotos e salas. Tudo viaja como texto com marquinha.
// ─────────────────────────────────────────────────────────────────────────────

object PertoMuralCodec {
    private const val KEY = "[0-9a-f]{6}"
    private val DOT = setOf(RegexOption.DOT_MATCHES_ALL)

    fun newId(): String = (0 until 3).joinToString("") { "%02x".format(Random.nextInt(256)) }

    private fun flat(s: String) = s.replace('\n', ' ').trim()

    // 14 · Check-in
    private val checkInRegex = Regex("""^📍 (.*) \[ci]$""", DOT)
    fun checkIn(text: String) = "📍 ${flat(text)} [ci]"
    fun parseCheckIn(content: String): String? = checkInRegex.matchEntire(content.trim())?.groupValues?.get(1)

    // 15 · Aviso fixo
    private val noticeRegex = Regex("""^📌 (.+) \[av]$""", DOT)
    fun notice(label: String, text: String) = "📌 $label: ${text.trim()} [av]"
    fun parseNotice(content: String): String? = noticeRegex.matchEntire(content.trim())?.groupValues?.get(1)

    // 17 · Caixa de perguntas
    private val boxRegex = Regex("""^❓ .+?: (.+) \[qb:($KEY)]$""", DOT)
    private val questionRegex = Regex("""^❓ (.+?) → (.+) \[qa:($KEY)]$""", DOT)
    private val publishedRegex = Regex("""^❓ (.+) \[qp:($KEY)]$""", DOT)
    data class Box(val id: String, val topic: String)
    data class Question(val id: String, val topic: String, val text: String)
    fun box(label: String, id: String, topic: String) = "❓ $label: ${flat(topic)} [qb:$id]"
    fun question(id: String, topic: String, text: String) = "❓ ${flat(topic)} → ${text.trim()} [qa:$id]"
    fun published(id: String, text: String) = "❓ ${text.trim()} [qp:$id]"
    fun parseBox(content: String) = boxRegex.matchEntire(content.trim())?.let { Box(it.groupValues[2], it.groupValues[1]) }
    fun parseQuestion(content: String) = questionRegex.matchEntire(content.trim())?.let {
        Question(it.groupValues[3], it.groupValues[1], it.groupValues[2])
    }
    fun parsePublished(content: String) = publishedRegex.matchEntire(content.trim())?.let {
        Question(it.groupValues[2], "", it.groupValues[1])
    }

    // 18 · Contagem regressiva  ·  27 · Ponto de encontro
    private val eventRegex = Regex("""^(⏰|🤝) (.+) · [0-9:]+ \[ev:([cm]):(\d{10,14})]$""", DOT)
    data class Event(val meeting: Boolean, val title: String, val atMillis: Long)
    fun event(meeting: Boolean, title: String, atMillis: Long): String {
        val hhmm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(atMillis))
        return "${if (meeting) "🤝" else "⏰"} ${flat(title)} · $hhmm [ev:${if (meeting) "m" else "c"}:$atMillis]"
    }
    fun parseEvent(content: String) = eventRegex.matchEntire(content.trim())?.let {
        Event(it.groupValues[3] == "m", it.groupValues[2], it.groupValues[4].toLong())
    }

    /** #temas (16). */
    private val tagRegex = Regex("""(?<![\p{L}\p{N}_])#([\p{L}\p{N}_]{2,24})""")
    fun tags(content: String): List<String> = tagRegex.findAll(content).map { "#" + it.groupValues[1].lowercase() }.toList()

    fun preview(content: String): String? {
        parseCheckIn(content)?.let { return "📍 $it" }
        parseNotice(content)?.let { return "📌 $it" }
        parseBox(content)?.let { return "❓ ${it.topic}" }
        parseQuestion(content)?.let { return "❓ ${it.text}" }
        parsePublished(content)?.let { return "❓ ${it.text}" }
        parseEvent(content)?.let { return (if (it.meeting) "🤝 " else "⏰ ") + it.title }
        return null
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Lembretes (18, 27): uma notificação 5 minutos antes do horário.
// ─────────────────────────────────────────────────────────────────────────────

class PertoReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val title = inputData.getString("title").orEmpty()
        val body = inputData.getString("body").orEmpty()
        PertoNotify.show(applicationContext, inputData.getInt("nid", 4242), title, body)
        return Result.success()
    }
}

object PertoNotify {
    private const val CHANNEL = "perto_reminders"

    fun show(context: Context, id: Int, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, context.getString(R.string.perto_reminder_channel), NotificationManager.IMPORTANCE_HIGH)
                )
            }
        }
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val pending = launch?.let {
            android.app.PendingIntent.getActivity(
                context, id, it,
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .apply { pending?.let { setContentIntent(it) } }
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }

    /** Agenda o lembrete de um encontro. Chamar de novo para o mesmo id não duplica. */
    fun scheduleEventReminder(context: Context, messageId: String, event: PertoMuralCodec.Event) {
        val now = System.currentTimeMillis()
        if (event.atMillis <= now) return
        val fireAt = maxOf(now, event.atMillis - 5 * 60_000L)
        val hhmm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(event.atMillis))
        val req = OneTimeWorkRequestBuilder<PertoReminderWorker>()
            .setInitialDelay(fireAt - now, TimeUnit.MILLISECONDS)
            .setInputData(
                workDataOf(
                    "title" to (if (event.meeting) "🤝 " else "⏰ ") + event.title,
                    "body" to context.getString(R.string.perto_reminder_body, hhmm),
                    "nid" to (messageId.hashCode() and 0x7fffffff),
                )
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("perto-reminder-$messageId", ExistingWorkPolicy.KEEP, req)
    }

    fun cancelEventReminder(context: Context, messageId: String) {
        WorkManager.getInstance(context).cancelUniqueWork("perto-reminder-$messageId")
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Cartões do Mural
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PertoCardShell(
    sender: String,
    isMine: Boolean,
    topSpacing: Dp,
    accent: Color,
    onLongPress: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = topSpacing + 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .combinedClickable(onClick = {}, onLongClick = onLongPress)
            .padding(12.dp)
    ) {
        Text(
            if (isMine) stringResource(R.string.perto_you) else sender,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(4.dp))
        content()
    }
}

/** Texto "faltam X" ou "começou". */
@Composable
fun countdownLabel(atMillis: Long, now: Long): String {
    val diff = atMillis - now
    if (diff <= 0) return stringResource(R.string.perto_event_now)
    val min = (diff / 60_000L).toInt()
    return when {
        min < 1 -> stringResource(R.string.perto_event_less_minute)
        min < 60 -> stringResource(R.string.perto_event_in_minutes, min)
        else -> stringResource(R.string.perto_event_in_hours, min / 60, min % 60)
    }
}

@Composable
fun rememberNow(periodMillis: Long = 30_000): Long {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(periodMillis) {
        while (true) {
            delay(periodMillis)
            now = System.currentTimeMillis()
        }
    }
    return now
}

/** Desenha os cartões do Mural e grupos. */
class PertoMuralCards(private val viewModel: ChatViewModel, private val context: Context) {

    fun handles(m: BitchatMessage): Boolean {
        val c = m.content
        return PertoMuralCodec.parseCheckIn(c) != null || PertoMuralCodec.parseNotice(c) != null ||
            PertoMuralCodec.parseBox(c) != null || PertoMuralCodec.parseQuestion(c) != null ||
            PertoMuralCodec.parsePublished(c) != null || PertoMuralCodec.parseEvent(c) != null
    }

    @Composable
    fun Render(message: BitchatMessage, isMine: Boolean, topSpacing: Dp, onLongPress: () -> Unit) {
        val c = message.content
        PertoMuralCodec.parseCheckIn(c)?.let { text ->
            val fmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = topSpacing + 2.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    "📍 " + stringResource(R.string.perto_checkin_line, if (isMine) stringResource(R.string.perto_you) else message.sender, fmt.format(message.timestamp)) +
                        if (text.isNotBlank()) " · $text" else "",
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return
        }
        PertoMuralCodec.parseNotice(c)?.let { text ->
            PertoCardShell(message.sender, isMine, topSpacing, MuralOrange, onLongPress) {
                Text("📌 $text", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            return
        }
        PertoMuralCodec.parseEvent(c)?.let { ev ->
            EventCard(message, ev, isMine, topSpacing, onLongPress)
            return
        }
        PertoMuralCodec.parseBox(c)?.let { box ->
            BoxCard(message, box, isMine, topSpacing, onLongPress)
            return
        }
        PertoMuralCodec.parseQuestion(c)?.let { q ->
            QuestionCard(message, q, isMine, topSpacing, onLongPress)
            return
        }
        PertoMuralCodec.parsePublished(c)?.let { q ->
            PertoCardShell(stringResource(R.string.perto_box_anonymous), false, topSpacing, Color(0xFF7F77DD), onLongPress) {
                Text("❓ ${q.text}", fontSize = 15.sp)
            }
            return
        }
    }

    @Composable
    private fun EventCard(message: BitchatMessage, ev: PertoMuralCodec.Event, isMine: Boolean, topSpacing: Dp, onLongPress: () -> Unit) {
        val now = rememberNow()
        val fmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
        val rev by PertoLocal.revision.collectAsState()
        val reminded = remember(rev) { PertoLocal.isReminderOn(message.id) }
        // Ponto de encontro: lembrete automático para todo mundo que recebe (dá para desligar).
        LaunchedEffect(message.id) {
            if (ev.meeting && !PertoLocal.isReminderOff(message.id) && ev.atMillis > System.currentTimeMillis()) {
                PertoNotify.scheduleEventReminder(context, message.id, ev)
                PertoLocal.setReminder(message.id, true)
            }
        }
        PertoCardShell(message.sender, isMine, topSpacing, if (ev.meeting) Color(0xFF1D9E75) else MuralOrange, onLongPress) {
            Text((if (ev.meeting) "🤝 " else "⏰ ") + ev.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.perto_event_at, fmt.format(Date(ev.atMillis))) + " · " + countdownLabel(ev.atMillis, now),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (ev.atMillis > now) {
                Spacer(Modifier.height(6.dp))
                if (reminded) {
                    OutlinedButton(onClick = {
                        PertoNotify.cancelEventReminder(context, message.id)
                        PertoLocal.setReminder(message.id, false)
                    }) { Text(stringResource(R.string.perto_event_remind_off)) }
                } else {
                    Button(onClick = {
                        PertoNotify.scheduleEventReminder(context, message.id, ev)
                        PertoLocal.setReminder(message.id, true)
                    }) { Text(stringResource(R.string.perto_event_remind)) }
                }
            }
        }
    }

    @Composable
    private fun BoxCard(message: BitchatMessage, box: PertoMuralCodec.Box, isMine: Boolean, topSpacing: Dp, onLongPress: () -> Unit) {
        var asking by remember { mutableStateOf(false) }
        var text by remember { mutableStateOf("") }
        var sent by remember { mutableStateOf(false) }
        PertoCardShell(message.sender, isMine, topSpacing, Color(0xFF7F77DD), onLongPress) {
            Text("❓ ${box.topic}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(if (isMine) R.string.perto_box_mine_hint else R.string.perto_box_hint, message.sender),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!isMine) {
                Spacer(Modifier.height(6.dp))
                if (sent) {
                    Text(stringResource(R.string.perto_box_sent), fontSize = 13.sp, color = Color(0xFF1D9E75))
                } else {
                    Button(onClick = { asking = true }) { Text(stringResource(R.string.perto_box_ask)) }
                }
            }
        }
        if (asking) {
            AlertDialog(
                onDismissRequest = { asking = false },
                title = { Text(box.topic) },
                text = {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.take(300) },
                        placeholder = { Text(stringResource(R.string.perto_box_question_hint)) }
                    )
                },
                confirmButton = {
                    TextButton(enabled = text.isNotBlank(), onClick = {
                        val target = message.senderPeerID ?: viewModel.getPeerIDForNickname(message.sender)
                        if (target != null) {
                            viewModel.sendPertoPrivateMessage(target, PertoMuralCodec.question(box.id, box.topic, text))
                            sent = true
                        }
                        asking = false
                    }) { Text(stringResource(R.string.perto_send)) }
                },
                dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.perto_cancel)) } }
            )
        }
    }

    @Composable
    private fun QuestionCard(message: BitchatMessage, q: PertoMuralCodec.Question, isMine: Boolean, topSpacing: Dp, onLongPress: () -> Unit) {
        val rev by PertoLocal.revision.collectAsState()
        val published = remember(rev) { PertoLocal.isPublished(message.id) }
        PertoCardShell(message.sender, isMine, topSpacing, Color(0xFF7F77DD), onLongPress) {
            Text(stringResource(R.string.perto_box_question_for, q.topic), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(q.text, fontSize = 15.sp)
            if (!isMine) {
                Spacer(Modifier.height(6.dp))
                if (published) {
                    Text(stringResource(R.string.perto_box_published), fontSize = 13.sp, color = Color(0xFF1D9E75))
                } else {
                    Button(onClick = {
                        viewModel.sendPertoMuralMessage(PertoMuralCodec.published(q.id, q.text))
                        PertoLocal.setPublished(message.id)
                    }) { Text(stringResource(R.string.perto_box_publish)) }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Barra do Mural: aviso fixo, check-in, temas, encontros, perguntas, fotos e salas
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun PertoMuralToolbar(
    viewModel: ChatViewModel,
    messages: List<BitchatMessage>,
    selectedTag: String?,
    onSelectTag: (String?) -> Unit,
    onOpenImages: (List<String>, Int) -> Unit,
    extraChips: @Composable RowScope.() -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val me by viewModel.nickname.collectAsState()
    val now = rememberNow(60_000)
    var dialog by remember { mutableStateOf<String?>(null) }
    val noticeLabel = stringResource(R.string.perto_notice_label)
    val boxLabel = stringResource(R.string.perto_box_label)

    val notice = remember(messages) {
        messages.lastOrNull { PertoMuralCodec.parseNotice(it.content) != null }
            ?.takeIf { now - it.timestamp.time < 24 * 3_600_000L }
    }
    val checkIns = remember(messages, now / 300_000) {
        messages.filter { PertoMuralCodec.parseCheckIn(it.content) != null && now - it.timestamp.time < 3 * 3_600_000L }
            .groupBy { it.sender }
            .mapValues { (_, v) -> v.maxOf { it.timestamp.time } }
            .toList()
            .sortedByDescending { it.second }
    }
    val tags = remember(messages) {
        messages.takeLast(300).flatMap { PertoMuralCodec.tags(it.content) }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }
            .take(8).map { it.key }
    }
    val images = remember(messages) {
        messages.filter { it.type == BitchatMessageType.Image }.map { it.content.trim() }
    }

    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background.copy(alpha = 0.96f))) {
        if (notice != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(MuralOrange.copy(alpha = 0.18f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "📌 " + (PertoMuralCodec.parseNotice(notice.content) ?: "") + " — " + notice.sender,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedTag != null) {
                FilterChip(selected = true, onClick = { onSelectTag(null) }, label = { Text("$selectedTag ✕", fontSize = 12.sp) })
            }
            AssistChip(
                onClick = { dialog = "checkin" },
                label = {
                    Text(
                        if (checkIns.isEmpty()) stringResource(R.string.perto_checkin_chip)
                        else stringResource(R.string.perto_checkin_chip_count, checkIns.size),
                        fontSize = 12.sp
                    )
                }
            )
            AssistChip(onClick = { dialog = "notice" }, label = { Text(stringResource(R.string.perto_notice_chip), fontSize = 12.sp) })
            AssistChip(onClick = { dialog = "meeting" }, label = { Text(stringResource(R.string.perto_meeting_chip), fontSize = 12.sp) })
            AssistChip(onClick = { dialog = "countdown" }, label = { Text(stringResource(R.string.perto_countdown_chip), fontSize = 12.sp) })
            AssistChip(onClick = { dialog = "box" }, label = { Text(stringResource(R.string.perto_box_chip), fontSize = 12.sp) })
            extraChips()
            if (images.isNotEmpty()) {
                AssistChip(onClick = { dialog = "photos" }, label = { Text(stringResource(R.string.perto_photos_chip, images.size), fontSize = 12.sp) })
            }
            AssistChip(onClick = { dialog = "rooms" }, label = { Text(stringResource(R.string.perto_rooms_chip), fontSize = 12.sp) })
            tags.filter { it != selectedTag }.forEach { t ->
                FilterChip(selected = false, onClick = { onSelectTag(t) }, label = { Text(t, fontSize = 12.sp) })
            }
        }
    }

    when (dialog) {
        "checkin" -> CheckInDialog(checkIns, me, onCheckIn = { text ->
            viewModel.sendMessage(PertoMuralCodec.checkIn(text))
            dialog = null
        }, onDismiss = { dialog = null })
        "notice" -> TextInputDialog(
            title = stringResource(R.string.perto_notice_title),
            hint = stringResource(R.string.perto_notice_hint),
            onSend = { t ->
                viewModel.sendMessage(PertoMuralCodec.notice(noticeLabel, t))
                dialog = null
            },
            onDismiss = { dialog = null }
        )
        "box" -> TextInputDialog(
            title = stringResource(R.string.perto_box_title),
            hint = stringResource(R.string.perto_box_topic_hint),
            onSend = { t ->
                viewModel.sendMessage(PertoMuralCodec.box(boxLabel, PertoMuralCodec.newId(), t))
                dialog = null
            },
            onDismiss = { dialog = null }
        )
        "meeting", "countdown" -> EventDialog(
            meeting = dialog == "meeting",
            onSend = { title, at ->
                viewModel.sendMessage(PertoMuralCodec.event(dialog == "meeting", title, at))
                dialog = null
            },
            onDismiss = { dialog = null }
        )
        "photos" -> PhotoGridDialog(images, onOpen = { i -> dialog = null; onOpenImages(images, i) }, onDismiss = { dialog = null })
        "rooms" -> RoomsDialog(viewModel, onDismiss = { dialog = null })
    }
}


@Composable
private fun CheckInDialog(
    checkIns: List<Pair<String, Long>>,
    me: String,
    onCheckIn: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    val fmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val defaultText = stringResource(R.string.perto_checkin_default)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perto_checkin_title)) },
        text = {
            Column {
                if (checkIns.isEmpty()) {
                    Text(stringResource(R.string.perto_checkin_empty), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                        checkIns.forEach { (who, at) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                Text(if (who == me) "$who ✓" else who, modifier = Modifier.weight(1f))
                                Text(fmt.format(Date(at)), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(80) },
                    placeholder = { Text(stringResource(R.string.perto_checkin_where)) },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(onClick = { onCheckIn(text.trim().ifEmpty { defaultText }) }) { Text(stringResource(R.string.perto_checkin_do)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_close)) } }
    )
}

@Composable
fun TextInputDialog(title: String, hint: String, onSend: (String) -> Unit, onDismiss: () -> Unit, confirm: String? = null) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(value = text, onValueChange = { text = it.take(300) }, placeholder = { Text(hint) })
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onSend(text.trim()) }) {
                Text(confirm ?: stringResource(R.string.perto_send))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_cancel)) } }
    )
}

@Composable
private fun EventDialog(meeting: Boolean, onSend: (String, Long) -> Unit, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var time by remember {
        val cal = Calendar.getInstance().apply { add(Calendar.MINUTE, 30) }
        mutableStateOf("%02d:%02d".format(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)))
    }
    val parsed = remember(time) {
        Regex("""^(\d{1,2}):(\d{2})$""").matchEntire(time.trim())?.let { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            if (h in 0..23 && min in 0..59) {
                val cal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, min); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                }
                // Horário que já passou hoje = amanhã.
                if (cal.timeInMillis < System.currentTimeMillis() - 60_000) cal.add(Calendar.DAY_OF_YEAR, 1)
                cal.timeInMillis
            } else null
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (meeting) R.string.perto_meeting_title else R.string.perto_countdown_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(80) },
                    label = { Text(stringResource(if (meeting) R.string.perto_meeting_place else R.string.perto_countdown_what)) },
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = time,
                    onValueChange = { time = it.take(5) },
                    label = { Text(stringResource(R.string.perto_event_time)) },
                    singleLine = true,
                    isError = parsed == null
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(if (meeting) R.string.perto_meeting_hint else R.string.perto_countdown_hint),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && parsed != null, onClick = { onSend(title.trim(), parsed!!) }) {
                Text(stringResource(R.string.perto_send))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_cancel)) } }
    )
}

@Composable
private fun PhotoGridDialog(paths: List<String>, onOpen: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perto_photos_title)) },
        text = {
            LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.heightIn(max = 460.dp)) {
                items(paths.indices.reversed().toList()) { i ->
                    PhotoThumb(paths[i], Modifier.padding(2.dp).aspectRatio(1f).clip(RoundedCornerShape(6.dp)).clickable { onOpen(i) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_close)) } }
    )
}

@Composable
private fun PhotoThumb(path: String, modifier: Modifier) {
    val bmp by produceState<android.graphics.Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(path, opts)
                var sample = 1
                while (opts.outWidth / sample > 300 || opts.outHeight / sample > 300) sample *= 2
                android.graphics.BitmapFactory.decodeFile(path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
        }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        bmp?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

/** Salas: criar ou entrar num toque, e voltar para o Mural (20). */
@Composable
private fun RoomsDialog(viewModel: ChatViewModel, onDismiss: () -> Unit) {
    val joined by viewModel.joinedChannels.collectAsState()
    val current by viewModel.currentChannel.collectAsState()
    var name by remember { mutableStateOf("") }
    val clean = name.trim().removePrefix("#").replace(Regex("[^\\p{L}\\p{N}_-]"), "").take(24).lowercase()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perto_rooms_title)) },
        text = {
            Column {
                if (current != null) {
                    Text(
                        stringResource(R.string.perto_rooms_back),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { viewModel.switchToChannel(null); onDismiss() }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
                joined.sorted().forEach { ch ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { viewModel.switchToChannel(ch); onDismiss() }
                            .padding(vertical = 10.dp, horizontal = 4.dp)
                    ) {
                        Text(ch, modifier = Modifier.weight(1f), fontWeight = if (ch == current) FontWeight.Bold else FontWeight.Normal)
                        TextButton(onClick = { viewModel.leaveChannel(ch) }) { Text(stringResource(R.string.perto_rooms_leave)) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(25) },
                    label = { Text(stringResource(R.string.perto_rooms_name)) },
                    prefix = { Text("#") },
                    singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.perto_rooms_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(enabled = clean.length >= 2, onClick = {
                viewModel.joinChannel("#$clean")
                onDismiss()
            }) { Text(stringResource(R.string.perto_rooms_join)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_close)) } }
    )
}
