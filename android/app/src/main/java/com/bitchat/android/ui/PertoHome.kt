package com.bitchat.android.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bitchat.android.R
import com.bitchat.android.core.ui.icon.BitChatIcon
import com.bitchat.android.model.BitchatMessage
import com.bitchat.android.model.BitchatMessageType
import com.bitchat.android.ui.theme.ThemePreference
import com.bitchat.android.ui.theme.ThemePreferenceManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.BreakIterator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// ─────────────────────────────────────────────────────────────────────────────
// Perto: tela inicial com as abas Conversas, Perto (radar) e Mural.
// A rede Bluetooth, a criptografia e as conversas continuam sendo as do bitchat;
// aqui só muda como tudo aparece pra pessoa.
// ─────────────────────────────────────────────────────────────────────────────

private val Laranja = Color(0xFFEF9F27)
private val LaranjaEscuro = Color(0xFF412402)

/** Prefixo dos alertas urgentes. Fica igual em todos os idiomas para os celulares se entenderem. */
private const val ALERTA_PREFIXO = "🚨 ALERTA:"

/** De quanto em quanto tempo o SOS se repete (33). */
private const val SOS_INTERVAL_MILLIS = 5 * 60_000L

/** Página do Perto, com o botão de baixar. Usada no "Convidar amigos". */
private const val PERTO_SITE = "https://kathiusciafolle.github.io/perto/"

/** Emojis de perfil oferecidos nas configurações. */
private val ProfileEmojis = listOf(
    "🌻", "🌙", "⭐", "🔥", "🌊", "🍀", "🐱", "🐶", "🦊", "🐼", "🦋", "🐢",
    "🎸", "⚽", "🎨", "📚", "☕", "🍕", "🚲", "🎧",
)

private enum class PertoTab(val labelRes: Int) {
    Conversas(R.string.perto_tab_chats),
    Perto(R.string.perto_tab_nearby),
    Mural(R.string.perto_tab_board),
}

/** Cor da barra de cima e do radar, conforme o tema escolhido. */
private fun barColor(accent: PertoAccent) = when (accent) {
    PertoAccent.Roxo -> Color(0xFF3C3489)
    PertoAccent.VerdeAgua -> Color(0xFF085041)
    PertoAccent.Coral -> Color(0xFF993C1D)
    PertoAccent.Azul -> Color(0xFF0C447C)
    PertoAccent.Rosa -> Color(0xFF72243E)
    PertoAccent.Preto -> Color(0xFF111110)
}

private fun radarColor(accent: PertoAccent) = when (accent) {
    PertoAccent.Roxo -> Color(0xFF26215C)
    PertoAccent.VerdeAgua -> Color(0xFF04342C)
    PertoAccent.Coral -> Color(0xFF4A1B0C)
    PertoAccent.Azul -> Color(0xFF042C53)
    PertoAccent.Rosa -> Color(0xFF4B1528)
    PertoAccent.Preto -> Color.Black
}

private fun radarRing(accent: PertoAccent) = when (accent) {
    PertoAccent.Roxo -> Color(0xFF7F77DD)
    PertoAccent.VerdeAgua -> Color(0xFF1D9E75)
    PertoAccent.Coral -> Color(0xFFD85A30)
    PertoAccent.Azul -> Color(0xFF378ADD)
    PertoAccent.Rosa -> Color(0xFFD4537E)
    PertoAccent.Preto -> Color(0xFF888780)
}

/** Cores de avatar estáveis por pessoa (o mesmo nome sempre ganha a mesma cor). */
private val AvatarColors = listOf(
    Color(0xFF9FE1CB) to Color(0xFF04342C),
    Color(0xFFF5C4B3) to Color(0xFF4A1B0C),
    Color(0xFFFAC775) to Color(0xFF412402),
    Color(0xFFCECBF6) to Color(0xFF26215C),
    Color(0xFFF4C0D1) to Color(0xFF4B1528),
    Color(0xFFB5D4F4) to Color(0xFF042C53),
    Color(0xFFC0DD97) to Color(0xFF173404),
)

private fun avatarColorsFor(seed: String) = AvatarColors[abs(seed.hashCode()) % AvatarColors.size]

/**
 * Perto: o "emoji de perfil" é o primeiro caractere do apelido quando ele é um emoji
 * (por exemplo "🌻 Ana"). Assim todo mundo vê, sem mudar nada na rede.
 */
internal fun splitProfileEmoji(name: String): Pair<String?, String> {
    val s = name.trim()
    if (s.isEmpty()) return null to ""
    val it = BreakIterator.getCharacterInstance().apply { setText(s) }
    val end = it.next().takeIf { e -> e != BreakIterator.DONE } ?: return null to s
    val first = s.substring(0, end)
    val type = Character.getType(first.codePointAt(0))
    val isEmoji = type == Character.OTHER_SYMBOL.toInt() || type == Character.SURROGATE.toInt()
    return if (isEmoji) first to s.substring(end).trim() else null to s
}

private fun initials(name: String): String {
    val clean = splitProfileEmoji(name).second.removePrefix("@")
    if (clean.isEmpty()) return "?"
    val parts = clean.split(' ', '_', '-').filter { it.isNotBlank() }
    return if (parts.size >= 2) "${parts[0].first()}${parts[1].first()}".uppercase()
    else clean.take(2).uppercase()
}

/**
 * Distância aproximada a partir da força do sinal Bluetooth (RSSI, em dBm).
 * Calibrado com celulares reais: colados um no outro costumam dar entre -45 e -65 dBm,
 * então -55 ou mais forte já conta como 100%, e -95 ou mais fraco como 0%.
 */
private fun closeness(rssi: Int?): Float =
    if (rssi == null) 0f else ((rssi + 95).coerceIn(0, 40)) / 40f

@Composable
private fun distanceLabel(rssi: Int?, direct: Boolean): String = stringResource(
    when {
        !direct -> R.string.perto_dist_relay
        rssi == null -> R.string.perto_dist_measuring
        rssi >= -65 -> R.string.perto_dist_very_close
        rssi >= -78 -> R.string.perto_dist_close
        rssi >= -88 -> R.string.perto_dist_medium
        else -> R.string.perto_dist_far
    }
)

private fun distanceColor(rssi: Int?, direct: Boolean): Color = when {
    !direct -> Color(0xFFF0997B)
    rssi == null -> Color(0xFFAFA9EC)
    rssi >= -78 -> Color(0xFF9FE1CB)
    rssi >= -88 -> Color(0xFFFAC775)
    else -> Color(0xFFF0997B)
}

private fun formatTime(date: Date, yesterday: String): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { time = date }
    val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    if (sameDay) return SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
    now.add(Calendar.DAY_OF_YEAR, -1)
    val isYesterday = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    return if (isYesterday) yesterday else SimpleDateFormat("dd/MM", Locale.getDefault()).format(date)
}

private fun vibrate(context: Context, millis: Long) {
    runCatching {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        vibrator?.vibrate(VibrationEffect.createOneShot(millis, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Tela principal
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun PertoHome(viewModel: ChatViewModel) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    var tab by rememberSaveable { mutableStateOf(PertoTab.Conversas) }
    val accent by PertoPrefs.accent.collectAsStateWithLifecycle()
    val quiet by PertoPrefs.quiet.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showAlert by remember { mutableStateOf(false) }
    var showPoll by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var findPeer by remember { mutableStateOf<String?>(null) }

    val connectedPeers by viewModel.connectedPeers.collectAsStateWithLifecycle()
    val favorites by viewModel.favoritePeers.collectAsStateWithLifecycle()
    val fingerprints by viewModel.peerFingerprints.collectAsStateWithLifecycle()
    val nicknames by viewModel.peerNicknames.collectAsStateWithLifecycle()
    val unreadPrivate by viewModel.unreadPrivateMessages.collectAsStateWithLifecycle()
    val meshMessages by viewModel.messages.collectAsStateWithLifecycle()
    val currentChannel by viewModel.currentChannel.collectAsStateWithLifecycle()
    val myNickname by viewModel.nickname.collectAsStateWithLifecycle()

    // Atualização pelo próprio app: procura versão nova ao abrir (se a pessoa deixou ligado).
    val updateVm: PertoUpdateViewModel = viewModel()
    LaunchedEffect(Unit) { updateVm.autoCheck() }

    // Perto: bloqueio do app com PIN (30). Pede de novo depois de 30 s fora do app.
    DisposableEffect(Unit) {
        val lifecycle = androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> PertoLock.onForeground(context)
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> PertoLock.onBackground()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // Apagar tudo: o "Apagar tudo" das configurações e o PIN de pânico (34).
    val panicAll = {
        PertoPrefs.clearLastSeen(context)
        PertoLocal.clearAll(context)
        PertoLock.clearAll(context)
        viewModel.panicClearAllData()
    }

    // Alerta urgente: vai para o Mural e, se tiver, também para o contato de emergência (32).
    val sendAlert: (String) -> Unit = { texto ->
        if (viewModel.currentChannel.value != null) viewModel.switchToChannel(null)
        viewModel.sendPertoMuralMessage("$ALERTA_PREFIXO $texto")
        PertoLock.emergencyContact(context)?.let { (fp, _) ->
            pertoTargetForFingerprint(viewModel, fp)?.let { target ->
                viewModel.sendPertoPrivateMessage(target, "$ALERTA_PREFIXO $texto")
            }
        }
    }
    // SOS que se repete a cada 5 minutos até a pessoa parar (33).
    var sosText by rememberSaveable { mutableStateOf<String?>(null) }
    var sosSentAt by rememberSaveable { mutableStateOf(0L) }
    var sosNow by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sosText) {
        while (sosText != null) {
            delay(1_000)
            sosNow = System.currentTimeMillis()
            if (sosNow - sosSentAt >= SOS_INTERVAL_MILLIS) {
                sosText?.let(sendAlert)
                sosSentAt = sosNow
            }
        }
    }
    val aFriend = stringResource(R.string.perto_a_friend)
    val arrivedFmt = stringResource(R.string.perto_friend_arrived)
    val alertFromFmt = stringResource(R.string.perto_alert_from)
    val viewLabel = stringResource(R.string.perto_view)

    // A barra de cima é escura: ícones da barra de status em branco.
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
        }
    }

    // Voltar: das abas Perto/Mural volta pra Conversas antes de sair do app.
    BackHandler(enabled = tab != PertoTab.Conversas && currentChannel == null) {
        tab = PertoTab.Conversas
    }

    // Aviso quando um amigo fixo entra no alcance. A identificação (fingerprint) de quem
    // acabou de conectar pode chegar um instante depois, então guardamos quem já foi avisado
    // enquanto continua no alcance, e reavaliamos sempre que a lista ou os fingerprints mudam.
    var avisados by remember { mutableStateOf(emptySet<String>()) }
    val deliveredFmt = stringResource(R.string.perto_queue_delivered)
    val snackScope = rememberCoroutineScope()
    // Perto: amigos fixos no alcance (por identidade) e quando cada um sumiu, para avisar a saída.
    val amigosNoAlcance = remember { mutableStateMapOf<String, String>() }
    val saindo = remember { mutableStateMapOf<String, Pair<String, Long>>() }
    LaunchedEffect(connectedPeers, fingerprints, favorites) {
        val presentes = connectedPeers.toSet()
        val amigosPresentes = presentes.filter { pid -> fingerprints[pid]?.let { it in favorites } == true }
        val novos = amigosPresentes.filter { it !in avisados }
        avisados = (avisados intersect presentes) + novos
        // "Visto por último": anota quem está no alcance agora.
        PertoPrefs.markSeen(context, amigosPresentes.mapNotNull { pid -> fingerprints[pid]?.let { it to (nicknames[pid] ?: "") } })
        // Quem esteve perto hoje (todo mundo, não só amigos).
        PertoLocal.recordEncounters(connectedPeers.map { pid -> (fingerprints[pid] ?: pid).lowercase() to (nicknames[pid] ?: "") })
        // Widget da tela inicial (41).
        PertoWidgetProvider.update(context, connectedPeers.size, amigosPresentes.size)
        // Mandar quando chegar (48): entrega o que estava esperando essa pessoa.
        connectedPeers.forEach { pid ->
            val fp = fingerprints[pid] ?: return@forEach
            PertoLocal.queuedFor(fp).forEach { q ->
                PertoLocal.removeQueued(q.id)
                viewModel.sendPertoPrivateMessage(pid, q.text) { ok ->
                    if (!ok) PertoLocal.enqueue(q.fingerprint, q.name, q.text)
                }
                val quem = PertoLocal.alias(fp) ?: nicknames[pid] ?: q.name
                snackScope.launch { snackbar.showSnackbar(String.format(deliveredFmt, quem)) }
            }
        }
        // Saídas: quem estava e não está mais. A saída só vira aviso se a pessoa não voltar logo.
        val fpsAgora = amigosPresentes.mapNotNull { pid -> fingerprints[pid]?.let { it to (nicknames[pid] ?: aFriend) } }.toMap()
        amigosNoAlcance.keys.filter { it !in fpsAgora }.forEach { fp ->
            saindo[fp] = (amigosNoAlcance[fp] ?: aFriend) to System.currentTimeMillis()
            amigosNoAlcance.remove(fp)
        }
        fpsAgora.forEach { (fp, nick) -> amigosNoAlcance[fp] = nick; saindo.remove(fp) }
        if (quiet) return@LaunchedEffect
        for (pid in novos) {
            vibrate(context, 120)
            val fp = fingerprints[pid]
            snackbar.showSnackbar(String.format(arrivedFmt, PertoLocal.alias(fp) ?: nicknames[pid] ?: aFriend))
        }
    }
    // Perto: "saiu do alcance" depois de 45 segundos sem voltar (22).
    val leftFmt = stringResource(R.string.perto_friend_left)
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            val agora = System.currentTimeMillis()
            val prontos = saindo.filter { (_, v) -> agora - v.second > 45_000 }
            prontos.keys.forEach { saindo.remove(it) }
            if (!PertoPrefs.quiet.value && PertoPrefs.departureAlerts.value) {
                prontos.forEach { (fp, v) ->
                    snackbar.showSnackbar(String.format(leftFmt, PertoLocal.alias(fp) ?: v.first))
                }
            }
        }
    }
    // Perto: contagem de mensagens para as estatísticas (47).
    val allPrivate by viewModel.privateChats.collectAsStateWithLifecycle()
    val contadas = remember {
        HashSet<String>().apply {
            viewModel.messages.value.forEach { add(it.id) }
            viewModel.privateChats.value.values.forEach { l -> l.forEach { add(it.id) } }
        }
    }
    LaunchedEffect(meshMessages, allPrivate) {
        var enviadas = 0
        var recebidas = 0
        (meshMessages.asSequence() + allPrivate.values.asSequence().flatten()).forEach { m ->
            if (contadas.add(m.id)) {
                if (m.sender == myNickname) enviadas++ else if (m.sender != "system") recebidas++
            }
        }
        PertoLocal.countMessages(enviadas, recebidas)
    }
    // Enquanto o amigo continua no alcance, o "visto por último" vai sendo atualizado.
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            val fps = viewModel.peerFingerprints.value
            val favs = viewModel.favoritePeers.value
            val nicks = viewModel.peerNicknames.value
            PertoPrefs.markSeen(
                context,
                viewModel.connectedPeers.value.mapNotNull { pid ->
                    fps[pid]?.takeIf { it in favs }?.let { it to (nicks[pid] ?: "") }
                }
            )
        }
    }

    // Alerta urgente recebido de alguém por perto. Os alertas que já estavam na tela quando o
    // app abriu não disparam de novo; qualquer alerta novo (inclusive o primeiro) dispara.
    val alertasIniciais = remember {
        viewModel.messages.value.filter { it.content.startsWith(ALERTA_PREFIXO) }.map { it.id }.toSet()
    }
    var lastSeenAlertId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(meshMessages.lastOrNull()?.id) {
        val alert = meshMessages.lastOrNull { it.content.startsWith(ALERTA_PREFIXO) } ?: return@LaunchedEffect
        if (alert.id in alertasIniciais) return@LaunchedEffect
        if (alert.id != lastSeenAlertId) {
            lastSeenAlertId = alert.id
            if (alert.sender != myNickname) {
                vibrate(context, 600)
                val texto = alert.content.removePrefix(ALERTA_PREFIXO).trim()
                val res = snackbar.showSnackbar(
                    message = String.format(alertFromFmt, alert.sender, texto),
                    actionLabel = viewLabel,
                    duration = SnackbarDuration.Long,
                )
                if (res == SnackbarResult.ActionPerformed) tab = PertoTab.Mural
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colorScheme.background)
    ) {
        Column(Modifier.fillMaxSize()) {
            PertoTopBar(
                barColor = barColor(accent),
                selected = tab,
                unreadCount = unreadPrivate.size,
                peerCount = connectedPeers.size,
                onSelect = { tab = it },
                onAlert = { showAlert = true },
                onPoll = if (tab == PertoTab.Mural) ({ showPoll = true }) else null,
                onSettings = { showSettings = true },
                onLogoTap = { viewModel.showAppInfo() },
            )
            sosText?.let { t ->
                PertoSosBanner(
                    text = t,
                    nextInSeconds = (((sosSentAt + SOS_INTERVAL_MILLIS) - sosNow) / 1000).toInt().coerceAtLeast(0),
                    onStop = { sosText = null }
                )
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (tab) {
                    PertoTab.Conversas -> ConversasTab(
                        viewModel = viewModel,
                        onGoToRadar = { tab = PertoTab.Perto },
                    )
                    PertoTab.Perto -> RadarTab(
                        viewModel = viewModel,
                        accent = accent,
                        onFind = { findPeer = it },
                    )
                    PertoTab.Mural -> ChatScreen(viewModel = viewModel, embeddedInTabs = true)
                }
            }
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp)
        )
    }

    if (tab != PertoTab.Mural) PertoSharedDialogs(viewModel)

    if (showAlert) {
        AlertaDialog(
            onDismiss = { showAlert = false },
            onSend = { texto, repetir ->
                showAlert = false
                sendAlert(texto)
                tab = PertoTab.Mural
                if (repetir) {
                    sosText = texto
                    sosSentAt = System.currentTimeMillis()
                }
            }
        )
    }

    if (showPoll) {
        PertoCreatePollDialog(
            onDismiss = { showPoll = false },
            onSend = { question, options ->
                showPoll = false
                viewModel.sendMessage(PertoMessageCodec.poll(PertoMessageCodec.newPollId(), question, options))
            }
        )
    }

    if (showSettings) {
        PertoSettingsDialog(
            viewModel = viewModel,
            updateVm = updateVm,
            onDismiss = { showSettings = false },
        )
    }

    PertoUpdateDialog(updateVm)
    PertoFindMeWatcher(viewModel)

    // Tutorial de primeira vez (46).
    var showTutorial by remember { mutableStateOf(!PertoPrefs.tutorialSeen(context)) }
    if (showTutorial) {
        PertoTutorialDialog(onDone = {
            PertoPrefs.setTutorialSeen(context, true)
            showTutorial = false
        })
    }

    PertoLockScreen(onPanic = panicAll)

    findPeer?.let { pid ->
        AcharAmigoDialog(viewModel = viewModel, peerID = pid, onDismiss = { findPeer = null })
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Barra de cima com as abas
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun PertoTopBar(
    barColor: Color,
    selected: PertoTab,
    unreadCount: Int,
    peerCount: Int,
    onSelect: (PertoTab) -> Unit,
    onAlert: () -> Unit,
    onPoll: (() -> Unit)?,
    onSettings: () -> Unit,
    onLogoTap: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(barColor)
            .statusBarsPadding()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onLogoTap)
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(BitChatIcon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Text("Perto", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.12f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Bluetooth, contentDescription = null, tint = Color(0xFF9FE1CB), modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(3.dp))
                Text("$peerCount", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            if (onPoll != null) {
                IconButton(onClick = onPoll) {
                    Icon(Icons.Outlined.BarChart, contentDescription = stringResource(R.string.perto_poll_create), tint = Color.White)
                }
            }
            IconButton(onClick = onAlert) {
                Icon(Icons.Outlined.Campaign, contentDescription = stringResource(R.string.perto_cd_send_alert), tint = Laranja)
            }
            IconButton(onClick = onSettings) {
                Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.perto_settings_title), tint = Color.White)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            PertoTab.entries.forEach { t ->
                val isSel = t == selected
                Column(
                    Modifier
                        .weight(1f)
                        .clickable { onSelect(t) }
                        .padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(t.labelRes),
                            color = if (isSel) Color.White else Color.White.copy(alpha = 0.62f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (t == PertoTab.Conversas && unreadCount > 0) {
                            Spacer(Modifier.width(6.dp))
                            Badge(containerColor = Laranja, contentColor = LaranjaEscuro) {
                                Text("$unreadCount", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(Modifier.height(9.dp))
                    Box(
                        Modifier
                            .fillMaxWidth(0.7f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                            .background(if (isSel) Laranja else Color.Transparent)
                    )
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Aba Conversas
// ─────────────────────────────────────────────────────────────────────────────

private data class ConversaItem(
    val key: String,
    val name: String,
    val preview: String,
    val time: Date,
    val unread: Int,
    val online: Boolean,
    val favorite: Boolean,
    /** Nome e textos da conversa em minúsculas, para a busca. */
    val searchText: String,
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val archived: Boolean = false,
    /** Identidade estável (para o apelido). */
    val identity: String = key,
    /** Nome que a rede mostra (sem apelido). */
    val networkName: String = name,
    /** Amigo verificado pelo QR code (31). */
    val verified: Boolean = false,
)

private class PreviewLabels(val audio: String, val photo: String, val file: String, val youFmt: String)

private fun previewOf(msg: BitchatMessage, me: String, labels: PreviewLabels): String {
    val body = when (msg.type) {
        BitchatMessageType.Audio -> labels.audio
        BitchatMessageType.Image -> labels.photo
        BitchatMessageType.File -> labels.file
        else -> PertoMessageCodec.preview(msg.content)
            ?: PertoCodec.preview(msg.content)
            ?: PertoMuralCodec.preview(msg.content)
            ?: PertoFunCodec.preview(msg.content)
            ?: msg.content.replace('\n', ' ')
    }
    return if (msg.sender == me) String.format(labels.youFmt, body) else body
}

@Composable
private fun ConversasTab(viewModel: ChatViewModel, onGoToRadar: () -> Unit) {
    val privateChats by viewModel.privateChats.collectAsStateWithLifecycle()
    val unread by viewModel.unreadPrivateMessages.collectAsStateWithLifecycle()
    val nicknames by viewModel.peerNicknames.collectAsStateWithLifecycle()
    val connected by viewModel.connectedPeers.collectAsStateWithLifecycle()
    val favorites by viewModel.favoritePeers.collectAsStateWithLifecycle()
    val fingerprints by viewModel.peerFingerprints.collectAsStateWithLifecycle()
    val me by viewModel.nickname.collectAsStateWithLifecycle()
    val summaries by viewModel.conversations.collectAsStateWithLifecycle()
    val localRev by PertoLocal.revision.collectAsStateWithLifecycle()
    val verifiedFps by viewModel.verifiedFingerprints.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var menuFor by remember { mutableStateOf<ConversaItem?>(null) }
    var aliasFor by remember { mutableStateOf<ConversaItem?>(null) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    var showSaved by remember { mutableStateOf(false) }
    val pinnedKeys = remember(summaries) { summaries.filter { it.isPinned }.flatMap { it.identityAliases + it.conversationID.lowercase() }.toSet() }
    val mutedKeys = remember(summaries) { summaries.filter { it.isMuted }.flatMap { it.identityAliases + it.conversationID.lowercase() }.toSet() }

    val labels = PreviewLabels(
        audio = stringResource(R.string.perto_audio),
        photo = stringResource(R.string.perto_photo),
        file = stringResource(R.string.perto_file),
        youFmt = stringResource(R.string.perto_you_prefix),
    )
    val yesterday = stringResource(R.string.perto_yesterday)

    val items = remember(privateChats, unread, nicknames, connected, favorites, fingerprints, me, labels.youFmt, pinnedKeys, mutedKeys, localRev, verifiedFps) {
        // As conversas de amigos fixos usam um ID de contato (da chave de criptografia), não o
        // ID de quem está no alcance agora. Este mapa liga um ao outro.
        val conversaParaPeer = connected.associateBy { pid ->
            runCatching { com.bitchat.android.services.ContactDirectory.canonicalConversationId(pid) }
                .getOrDefault(pid)
        }
        privateChats.entries
            .filter { it.value.isNotEmpty() }
            .map { (key, msgs) ->
                // Reações e votos não contam como "última mensagem".
                val visiveis = msgs.filterNot {
                    it.type == BitchatMessageType.Message &&
                        (PertoMessageCodec.isHidden(it.content) || PertoCodec.isHidden(it.content))
                }.filterNot { PertoLocal.isDeleted(it.id) }
                    .ifEmpty { msgs }
                val last = visiveis.maxBy { it.timestamp.time }
                val contato = runCatching { com.bitchat.android.services.ContactDirectory.resolve(key) }.getOrNull()
                val peer = conversaParaPeer[key]
                    ?: key.takeIf { it in connected }
                    ?: contato?.meshPeerID?.takeIf { it in connected }
                val networkName = peer?.let { nicknames[it] }
                    ?: nicknames[key]
                    ?: contato?.displayName?.takeIf { it.isNotBlank() }
                    ?: msgs.lastOrNull { it.sender != me && it.sender.isNotBlank() }?.sender
                    ?: msgs.firstNotNullOfOrNull { it.recipientNickname }
                    ?: key.take(8)
                val identity = (peer?.let { fingerprints[it] }
                    ?: runCatching { com.bitchat.android.services.ContactIdentityResolver.fingerprintFromContactConversationId(key) }.getOrNull()
                    ?: key).lowercase()
                val name = PertoLocal.alias(identity) ?: networkName
                val k = key.lowercase()
                val unreadCount = if (key in unread) {
                    msgs.sortedBy { it.timestamp.time }
                        .takeLastWhile { it.sender != me }
                        .size.coerceAtLeast(1)
                } else 0
                ConversaItem(
                    key = key,
                    name = name,
                    preview = previewOf(last, me, labels),
                    time = last.timestamp,
                    unread = unreadCount,
                    online = peer != null,
                    favorite = (peer ?: key).let { fingerprints[it] }?.let { it in favorites } == true ||
                        contato?.isMutualFavorite == true ||
                        com.bitchat.android.services.ContactIdentityResolver.isContactConversationId(key),
                    searchText = (listOf(name, networkName) + visiveis.filter { it.type == BitchatMessageType.Message }.map { it.content })
                        .joinToString("\n")
                        .lowercase(),
                    pinned = k in pinnedKeys,
                    muted = k in mutedKeys,
                    archived = PertoLocal.isArchived(k),
                    identity = identity,
                    networkName = networkName,
                    verified = verifiedFps.any { it.equals(identity, ignoreCase = true) },
                )
            }
            .sortedWith(
                compareByDescending<ConversaItem> { it.pinned }
                    .thenByDescending { it.favorite }
                    .thenByDescending { it.time.time }
            )
    }

    if (items.isEmpty()) {
        EmptyState(
            title = stringResource(R.string.perto_no_chats_title),
            body = stringResource(R.string.perto_no_chats_body),
            action = stringResource(R.string.perto_no_chats_action),
            onAction = onGoToRadar,
        )
        return
    }

    val compact by PertoPrefs.compactList.collectAsStateWithLifecycle()
    val q = query.trim().lowercase()
    val searched = if (q.isEmpty()) items else items.filter { q in it.searchText }
    // Na busca as arquivadas também aparecem; fora dela ficam no fim, recolhidas.
    val filtered = if (q.isEmpty()) searched.filterNot { it.archived } else searched
    val arquivadas = if (q.isEmpty()) searched.filter { it.archived } else emptyList()
    val favoritos = filtered.filter { it.favorite || it.pinned }
    val outros = filtered.filterNot { it.favorite || it.pinned }
    val open = { c: ConversaItem -> viewModel.showPrivateChatSheet(c.key) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = WindowInsets.navigationBars.asPaddingValues()
    ) {
        item(key = "busca") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.perto_search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp, top = 8.dp, bottom = 8.dp)
                )
                IconButton(onClick = { showSaved = true }) {
                    Icon(Icons.Outlined.BookmarkBorder, contentDescription = stringResource(R.string.perto_saved_title))
                }
            }
        }
        if (filtered.isEmpty()) {
            item(key = "nada") {
                Text(
                    stringResource(R.string.perto_search_empty, query.trim()),
                    modifier = Modifier.padding(24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp
                )
            }
        }
        if (favoritos.isNotEmpty()) {
            item { SectionLabel(stringResource(R.string.perto_section_friends)) }
            items(favoritos, key = { "f-" + it.key }) { c ->
                ConversaRow(c, yesterday, compact, onLongClick = { menuFor = c }) { open(c) }
            }
            if (outros.isNotEmpty()) item { SectionLabel(stringResource(R.string.perto_section_others)) }
        }
        items(outros, key = { it.key }) { c ->
            ConversaRow(c, yesterday, compact, onLongClick = { menuFor = c }) { open(c) }
        }
        if (arquivadas.isNotEmpty()) {
            item(key = "arquivadas") {
                val unreadArch = arquivadas.sumOf { it.unread }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { showArchived = !showArchived }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Archive, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        stringResource(R.string.perto_archived_section, arquivadas.size),
                        modifier = Modifier.weight(1f),
                        fontWeight = FontWeight.Medium
                    )
                    if (unreadArch > 0) {
                        Badge(containerColor = Laranja, contentColor = LaranjaEscuro) { Text("$unreadArch") }
                    }
                }
            }
            if (showArchived) {
                items(arquivadas, key = { "a-" + it.key }) { c ->
                    ConversaRow(c, yesterday, compact, onLongClick = { menuFor = c }) { open(c) }
                }
            }
        }
    }

    // Segurar uma conversa: fixar, silenciar, apelido, arquivar (3, 4, 5, 10).
    menuFor?.let { c ->
        AlertDialog(
            onDismissRequest = { menuFor = null },
            title = { Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    SettingAction(stringResource(if (c.pinned) R.string.perto_conv_unpin else R.string.perto_conv_pin)) {
                        menuFor = null; viewModel.toggleConversationPinned(c.key)
                    }
                    SettingAction(stringResource(if (c.muted) R.string.perto_conv_unmute else R.string.perto_conv_mute)) {
                        menuFor = null; viewModel.toggleConversationMuted(c.key)
                    }
                    SettingAction(stringResource(R.string.perto_conv_alias)) { menuFor = null; aliasFor = c }
                    SettingAction(stringResource(if (c.archived) R.string.perto_conv_unarchive else R.string.perto_conv_archive)) {
                        menuFor = null; PertoLocal.setArchived(c.key, !c.archived)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { menuFor = null }) { Text(stringResource(R.string.perto_close)) } }
        )
    }

    aliasFor?.let { c ->
        var text by remember(c.key) { mutableStateOf(PertoLocal.alias(c.identity).orEmpty()) }
        AlertDialog(
            onDismissRequest = { aliasFor = null },
            title = { Text(stringResource(R.string.perto_conv_alias)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.take(30) },
                        label = { Text(stringResource(R.string.perto_alias_label)) },
                        placeholder = { Text(c.networkName) },
                        singleLine = true
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.perto_conv_alias_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = { PertoLocal.setAlias(c.identity, text); aliasFor = null }) {
                    Text(stringResource(R.string.perto_save))
                }
            },
            dismissButton = { TextButton(onClick = { aliasFor = null }) { Text(stringResource(R.string.perto_cancel)) } }
        )
    }

    if (showSaved) PertoSavedMessagesDialog(onDismiss = { showSaved = false })
}

@Composable
private fun SectionLabel(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        text,
        modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp),
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun Avatar(name: String, size: Dp, online: Boolean = false, seed: String = name) {
    val (bg, fg) = avatarColorsFor(seed)
    val emoji = remember(name) { splitProfileEmoji(name).first }
    Box(Modifier.size(size)) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            if (emoji != null) {
                Text(emoji, fontSize = (size.value * 0.5f).sp)
            } else {
                Text(initials(name), color = fg, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.34f).sp)
            }
        }
        if (online) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.3f)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1D9E75))
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversaRow(
    c: ConversaItem,
    yesterday: String,
    compact: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = if (compact) 5.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(c.name, if (compact) 36.dp else 50.dp, online = c.online, seed = c.key)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (c.favorite) {
                    Icon(Icons.Outlined.Star, null, tint = Laranja, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(3.dp))
                }
                if (c.pinned) {
                    Icon(Icons.Outlined.PushPin, null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(3.dp))
                }
                if (c.muted) {
                    Icon(Icons.Outlined.NotificationsOff, null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    c.name,
                    modifier = Modifier.weight(1f, fill = false),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (compact) 15.sp else 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = colorScheme.onBackground
                )
                if (c.verified) {
                    Spacer(Modifier.width(3.dp))
                    Icon(Icons.Filled.Verified, stringResource(R.string.perto_verified), tint = colorScheme.primary, modifier = Modifier.size(14.dp))
                }
                Spacer(Modifier.weight(1f))
                Text(
                    formatTime(c.time, yesterday),
                    fontSize = 12.sp,
                    color = if (c.unread > 0) colorScheme.secondary else colorScheme.onSurfaceVariant,
                    fontWeight = if (c.unread > 0) FontWeight.SemiBold else FontWeight.Normal
                )
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    c.preview,
                    modifier = Modifier.weight(1f),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = colorScheme.onSurfaceVariant
                )
                if (c.unread > 0) {
                    Spacer(Modifier.width(8.dp))
                    Badge(containerColor = Laranja, contentColor = LaranjaEscuro) {
                        Text("${c.unread}", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
    HorizontalDivider(
        modifier = Modifier.padding(start = 78.dp),
        thickness = 0.5.dp,
        color = colorScheme.outlineVariant
    )
}

@Composable
private fun EmptyState(title: String, body: String, action: String?, onAction: () -> Unit, dark: Boolean = false) {
    val textColor = if (dark) Color.White else MaterialTheme.colorScheme.onBackground
    val subColor = if (dark) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Outlined.ChatBubbleOutline, null, tint = subColor, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(14.dp))
        Text(title, color = textColor, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, color = subColor, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 20.sp)
        if (action != null) {
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = Laranja, contentColor = LaranjaEscuro)
            ) { Text(action, fontWeight = FontWeight.SemiBold) }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Aba Perto (radar)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun RadarTab(viewModel: ChatViewModel, accent: PertoAccent, onFind: (String) -> Unit) {
    val connected by viewModel.connectedPeers.collectAsStateWithLifecycle()
    val rawNicknames by viewModel.peerNicknames.collectAsStateWithLifecycle()
    val rssi by viewModel.peerRSSI.collectAsStateWithLifecycle()
    val direct by viewModel.peerDirect.collectAsStateWithLifecycle()
    val favorites by viewModel.favoritePeers.collectAsStateWithLifecycle()
    val fingerprints by viewModel.peerFingerprints.collectAsStateWithLifecycle()
    val lastSeen by PertoPrefs.lastSeen.collectAsStateWithLifecycle()
    val localRev by PertoLocal.revision.collectAsStateWithLifecycle()
    var onlyFriends by rememberSaveable { mutableStateOf(false) }
    var showToday by rememberSaveable { mutableStateOf(false) }
    val verified by viewModel.verifiedFingerprints.collectAsStateWithLifecycle()

    val bg = radarColor(accent)
    val ring = radarRing(accent)
    val card = barColor(accent)

    // Perto: o apelido que a pessoa deu aparece no lugar do nome (5).
    val nicknames = remember(rawNicknames, fingerprints, localRev) {
        rawNicknames.mapValues { (pid, n) -> PertoLocal.alias(fingerprints[pid]) ?: n }
    }
    val isFriend = { pid: String -> fingerprints[pid]?.let { it in favorites } == true }
    // Filtro "só amigos" (21).
    val peers = connected.filter { !onlyFriends || isFriend(it) }.sortedByDescending { closeness(rssi[it]) }
    val today = remember(localRev, connected) { PertoLocal.encountersToday() }

    // Amigos fixos que não estão no alcance agora, com o "visto por último".
    val presentFps = connected.mapNotNull { fingerprints[it] }.toSet()
    val ausentes = lastSeen.values
        .filter { it.fingerprint in favorites && it.fingerprint !in presentFps }
        .sortedByDescending { it.atMillis }

    // Atualiza o "há X minutos" de vez em quando.
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(bg)
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !onlyFriends,
                onClick = { onlyFriends = false },
                label = { Text(stringResource(R.string.perto_radar_all)) },
                colors = FilterChipDefaults.filterChipColors(labelColor = Color.White, selectedContainerColor = card, selectedLabelColor = Color.White)
            )
            FilterChip(
                selected = onlyFriends,
                onClick = { onlyFriends = true },
                label = { Text(stringResource(R.string.perto_radar_friends)) },
                leadingIcon = { Icon(Icons.Outlined.Star, null, tint = Laranja, modifier = Modifier.size(16.dp)) },
                colors = FilterChipDefaults.filterChipColors(labelColor = Color.White, selectedContainerColor = card, selectedLabelColor = Color.White)
            )
        }
        Radar(
            peers = peers,
            nicknames = nicknames,
            rssi = rssi,
            direct = direct,
            ring = ring,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .size(280.dp),
            onPeerTap = { viewModel.showPrivateChatSheet(it) }
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (peers.isEmpty()) stringResource(R.string.perto_radar_searching)
            else pluralStringResource(R.plurals.perto_radar_count, peers.size, peers.size),
            modifier = Modifier.align(Alignment.CenterHorizontally),
            color = Color.White.copy(alpha = 0.75f),
            fontSize = 13.sp
        )
        Spacer(Modifier.height(12.dp))

        if (peers.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.perto_radar_empty_title),
                body = stringResource(R.string.perto_radar_empty_body),
                action = null,
                onAction = {},
                dark = true,
            )
        }

        peers.forEach { pid ->
            val name = nicknames[pid] ?: pid.take(8)
            val isDirect = direct[pid] ?: true
            val isFav = fingerprints[pid]?.let { it in favorites } == true
            Row(
                Modifier
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(card)
                    .clickable { viewModel.showPrivateChatSheet(pid) }
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(name, 38.dp, seed = pid)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            name,
                            modifier = Modifier.weight(1f, fill = false),
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // Selo de amigo verificado pelo QR code (31).
                        if (fingerprints[pid]?.let { it in verified } == true) {
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Filled.Verified, stringResource(R.string.perto_verified), tint = Color(0xFF9FE1CB), modifier = Modifier.size(15.dp))
                        }
                    }
                    Text(distanceLabel(rssi[pid], isDirect), color = distanceColor(rssi[pid], isDirect), fontSize = 12.5.sp)
                }
                IconButton(onClick = { viewModel.toggleFavorite(pid) }) {
                    Icon(
                        if (isFav) Icons.Outlined.Star else Icons.Outlined.StarOutline,
                        contentDescription = stringResource(if (isFav) R.string.perto_cd_unpin else R.string.perto_cd_pin),
                        tint = if (isFav) Laranja else Color.White.copy(alpha = 0.7f)
                    )
                }
                IconButton(onClick = { onFind(pid) }) {
                    Icon(Icons.Outlined.MyLocation, contentDescription = stringResource(R.string.perto_cd_find, name), tint = Color.White)
                }
                IconButton(onClick = { viewModel.showPrivateChatSheet(pid) }) {
                    Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = stringResource(R.string.perto_cd_chat, name), tint = Color.White)
                }
            }
        }

        if (ausentes.isNotEmpty()) {
            SectionLabel(stringResource(R.string.perto_last_seen_title), color = Color.White.copy(alpha = 0.75f))
            ausentes.forEach { s ->
                val name = s.nickname.ifBlank { s.fingerprint.take(8) }
                val quando = DateUtils.getRelativeTimeSpanString(
                    s.atMillis, maxOf(now, s.atMillis), DateUtils.MINUTE_IN_MILLIS
                ).toString()
                Row(
                    Modifier
                        .padding(horizontal = 16.dp, vertical = 3.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(card.copy(alpha = 0.55f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(name, 32.dp, seed = s.fingerprint)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        name,
                        modifier = Modifier.weight(1f),
                        color = Color.White,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        stringResource(R.string.perto_last_seen, quando),
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Quem esteve perto hoje (25).
        if (today.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { showToday = !showToday }
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.perto_today_title, today.size),
                    modifier = Modifier.weight(1f),
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(if (showToday) "▲" else "▼", color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
            }
            if (showToday) {
                val fmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
                today.forEach { e ->
                    val name = PertoLocal.alias(e.key) ?: e.nickname.ifBlank { e.key.take(8) }
                    Row(
                        Modifier
                            .padding(horizontal = 16.dp, vertical = 2.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(card.copy(alpha = 0.4f))
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Avatar(name, 28.dp, seed = e.key)
                        Spacer(Modifier.width(10.dp))
                        Text(name, modifier = Modifier.weight(1f), color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${fmt.format(Date(e.firstMillis))}–${fmt.format(Date(e.lastMillis))}",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Radar(
    peers: List<String>,
    nicknames: Map<String, String>,
    rssi: Map<String, Int>,
    direct: Map<String, Boolean>,
    ring: Color,
    modifier: Modifier,
    onPeerTap: (String) -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "radar")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep"
    )
    BoxWithConstraints(modifier) {
        val sizeDp = maxWidth
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            val c = Offset(size.width / 2f, size.height / 2f)
            listOf(1f, 0.68f, 0.36f).forEachIndexed { i, f ->
                drawCircle(ring.copy(alpha = 0.35f + i * 0.2f), radius = r * f, center = c, style = Stroke(width = 1.5.dp.toPx()))
            }
            rotate(sweep, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        0f to Laranja.copy(alpha = 0.30f),
                        0.18f to Color.Transparent,
                        1f to Color.Transparent,
                        center = c
                    ),
                    radius = r,
                    center = c
                )
            }
            drawCircle(Laranja.copy(alpha = 0.25f), radius = 16.dp.toPx(), center = c)
            drawCircle(Laranja, radius = 9.dp.toPx(), center = c)
        }
        val avatar = 40.dp
        peers.forEach { pid ->
            val isDirect = direct[pid] ?: true
            val near = if (isDirect) closeness(rssi[pid]) else 0f
            val frac = 0.30f + 0.62f * (1f - near)
            val angle = Math.toRadians((abs(pid.hashCode()) % 360).toDouble())
            val radius = sizeDp / 2 * frac
            val x = sizeDp / 2 + radius * cos(angle).toFloat() - avatar / 2
            val y = sizeDp / 2 + radius * sin(angle).toFloat() - avatar / 2
            val name = nicknames[pid] ?: pid.take(8)
            Box(
                Modifier
                    .offset(x = x, y = y)
                    .size(avatar)
                    .clip(CircleShape)
                    .clickable { onPeerTap(pid) }
            ) {
                Avatar(name, avatar, seed = pid)
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// "Achar amigo": quente ou frio pela força do sinal
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun AcharAmigoDialog(viewModel: ChatViewModel, peerID: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val rssiMap by viewModel.peerRSSI.collectAsStateWithLifecycle()
    val connected by viewModel.connectedPeers.collectAsStateWithLifecycle()
    val nicknames by viewModel.peerNicknames.collectAsStateWithLifecycle()
    val name = nicknames[peerID] ?: stringResource(R.string.perto_your_friend)
    val inRange = peerID in connected
    val rssi = if (inRange) rssiMap[peerID] else null
    // O sinal Bluetooth oscila bastante; uma média móvel deixa o "quente ou frio" estável.
    var smoothed by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(rssi) {
        if (rssi != null) {
            val now = closeness(rssi)
            smoothed = smoothed?.let { it * 0.6f + now * 0.4f } ?: now
        }
    }
    val target = smoothed ?: 0f
    val c by animateFloatAsState(target, tween(600), label = "closeness")
    val currentC by rememberUpdatedState(target)
    // Perto: histórico do sinal para o gráfico (24) e som de quente ou frio (23).
    val history = remember { mutableStateListOf<Int>() }
    LaunchedEffect(rssi) {
        if (rssi != null) {
            history += rssi
            while (history.size > PERTO_SIGNAL_HISTORY) history.removeAt(0)
        }
    }
    val sound by PertoPrefs.findSound.collectAsStateWithLifecycle()
    val currentSound by rememberUpdatedState(sound)
    val beeper = remember { PertoBeeper() }
    DisposableEffect(Unit) { onDispose { beeper.release() } }
    var pinged by remember { mutableStateOf(false) }
    val myNick by viewModel.nickname.collectAsStateWithLifecycle()
    val findMeText = stringResource(R.string.perto_findme_request, myNick)

    // Vibra (e apita) mais rápido e mais forte quanto mais perto.
    LaunchedEffect(Unit) {
        while (true) {
            val v = currentC
            if (v > 0f) {
                vibrate(context, (30 + v * 70).toLong())
                if (currentSound) beeper.beep(v)
            }
            delay((1600 - v * 1350).toLong().coerceAtLeast(220))
        }
    }

    val label = stringResource(
        when {
            !inRange -> R.string.perto_find_out
            smoothed == null -> R.string.perto_find_measuring
            c > 0.82f -> R.string.perto_find_hot
            c > 0.62f -> R.string.perto_find_warm
            c > 0.42f -> R.string.perto_find_lukewarm
            c > 0.22f -> R.string.perto_find_cold
            else -> R.string.perto_find_freezing
        }
    )
    val color by animateColorAsState(lerp(Color(0xFF378ADD), Color(0xFFE24B4A), c), label = "heat")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perto_cd_find, name)) },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .padding(vertical = 12.dp)
                        .size((90 + 70 * c).dp)
                        .clip(CircleShape)
                        .background(color.copy(alpha = 0.25f))
                        .border(BorderStroke(3.dp, color), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${(c * 100).toInt()}%", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = color)
                }
                Text(label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.perto_find_hint),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (rssi != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.perto_find_signal, rssi), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (history.size > 1) {
                    Spacer(Modifier.height(6.dp))
                    PertoSignalChart(history.toList(), color)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.perto_find_sound), fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Switch(checked = sound, onCheckedChange = { PertoPrefs.setFindSound(context, it) })
                }
                // "Me encontre": o celular do amigo toca alto (26).
                OutlinedButton(
                    enabled = inRange && !pinged,
                    onClick = {
                        viewModel.sendPertoPrivateMessage(peerID, PertoNearbyCodec.findMe(findMeText))
                        pinged = true
                    }
                ) {
                    Text(stringResource(if (pinged) R.string.perto_findme_sent else R.string.perto_findme_ask))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_close)) } }
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// Alerta urgente para todo mundo no alcance
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun AlertaDialog(onDismiss: () -> Unit, onSend: (String, Boolean) -> Unit) {
    var repetir by remember { mutableStateOf(false) }
    val opcoes = listOf(
        stringResource(R.string.perto_alert_opt1),
        stringResource(R.string.perto_alert_opt2),
        stringResource(R.string.perto_alert_opt3),
        stringResource(R.string.perto_alert_opt4),
    )
    var escolhido by remember { mutableStateOf(opcoes.first()) }
    var outro by remember { mutableStateOf("") }
    var erro by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Campaign, null, tint = Laranja) },
        title = { Text(stringResource(R.string.perto_alert_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.perto_alert_hint),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                opcoes.forEach { o ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { escolhido = o; erro = false }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = escolhido == o, onClick = { escolhido = o; erro = false })
                        Text(o, fontSize = 14.sp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = escolhido == "", onClick = { escolhido = "" })
                    OutlinedTextField(
                        value = outro,
                        onValueChange = { outro = it; escolhido = ""; erro = false },
                        placeholder = { Text(stringResource(R.string.perto_alert_other)) },
                        singleLine = true,
                        isError = erro,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (erro) {
                    Text(stringResource(R.string.perto_alert_error), color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
                // SOS que se repete sozinho (33).
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { repetir = !repetir },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = repetir, onCheckedChange = { repetir = it })
                    Text(stringResource(R.string.perto_sos_repeat), fontSize = 13.sp)
                }
                PertoLock.emergencyContact(LocalContext.current)?.let { (_, nome) ->
                    Text(
                        stringResource(R.string.perto_emergency_also, nome.ifBlank { "?" }),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val texto = if (escolhido.isEmpty()) outro.trim() else escolhido
                    if (texto.isEmpty()) erro = true else onSend(texto, repetir)
                },
                colors = ButtonDefaults.buttonColors(containerColor = Laranja, contentColor = LaranjaEscuro)
            ) { Text(stringResource(R.string.perto_alert_title), fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_cancel)) } }
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// Configurações: perfil, tema, Mural, avisos, convite, segurança
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun PertoSettingsDialog(
    viewModel: ChatViewModel,
    updateVm: PertoUpdateViewModel,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val accent by PertoPrefs.accent.collectAsStateWithLifecycle()
    val muralHours by PertoPrefs.muralHours.collectAsStateWithLifecycle()
    val autoUpdate by PertoPrefs.autoUpdateCheck.collectAsStateWithLifecycle()
    val quiet by PertoPrefs.quiet.collectAsStateWithLifecycle()
    val themePref by ThemePreferenceManager.themeFlow.collectAsStateWithLifecycle()
    val nickname by viewModel.nickname.collectAsStateWithLifecycle()
    var confirmPanic by remember { mutableStateOf(false) }

    // Perfil: emoji + nome, gravados juntos no apelido.
    val (emojiAtual, nomeAtual) = remember(nickname) { splitProfileEmoji(nickname) }
    var emoji by remember(nickname) { mutableStateOf(emojiAtual) }
    var nome by remember(nickname) { mutableStateOf(nomeAtual) }
    val novoApelido = listOfNotNull(emoji, nome.trim().ifEmpty { null }).joinToString(" ")
    val inviteMessage = stringResource(R.string.perto_invite_message, PERTO_SITE)
    val inviteChooser = stringResource(R.string.perto_invite_chooser)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perto_settings_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SettingTitle(stringResource(R.string.perto_settings_profile))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(novoApelido.ifBlank { "?" }, 44.dp, seed = novoApelido)
                    Spacer(Modifier.width(10.dp))
                    OutlinedTextField(
                        value = nome,
                        onValueChange = { nome = it.take(24) },
                        label = { Text(stringResource(R.string.perto_profile_name)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ChoiceChip(label = stringResource(R.string.perto_profile_none), selected = emoji == null, onClick = { emoji = null })
                    ProfileEmojis.forEach { e ->
                        ChoiceChip(label = e, selected = emoji == e, onClick = { emoji = e })
                    }
                }
                Text(
                    stringResource(R.string.perto_profile_hint),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (novoApelido.isNotBlank() && novoApelido != nickname) {
                    TextButton(onClick = { viewModel.setNickname(novoApelido) }) {
                        Text(stringResource(R.string.perto_profile_save), fontWeight = FontWeight.SemiBold)
                    }
                }

                SettingTitle(stringResource(R.string.perto_settings_color))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PertoAccent.entries.forEach { a ->
                        ChoiceChip(
                            label = stringResource(a.labelRes),
                            selected = a == accent,
                            swatch = barColor(a),
                            onClick = { PertoPrefs.setAccent(context, a) }
                        )
                    }
                }
                SettingTitle(stringResource(R.string.perto_settings_mode))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ThemePreference.System to R.string.perto_mode_auto,
                        ThemePreference.Light to R.string.perto_mode_light,
                        ThemePreference.Dark to R.string.perto_mode_dark,
                    ).forEach { (p, l) ->
                        ChoiceChip(label = stringResource(l), selected = p == themePref, onClick = { ThemePreferenceManager.set(context, p) })
                    }
                }
                SettingTitle(stringResource(R.string.perto_settings_mural))
                Text(
                    stringResource(R.string.perto_settings_mural_hint),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PertoPrefs.muralHourOptions.forEach { h ->
                        ChoiceChip(
                            label = if (h == 0) stringResource(R.string.perto_mural_always)
                            else stringResource(R.string.perto_mural_hours, h),
                            selected = h == muralHours,
                            onClick = { PertoPrefs.setMuralHours(context, h) }
                        )
                    }
                }

                SettingTitle(stringResource(R.string.perto_settings_notices))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { PertoPrefs.setQuiet(context, !quiet) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.perto_quiet), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            stringResource(R.string.perto_quiet_hint),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = quiet, onCheckedChange = { PertoPrefs.setQuiet(context, it) })
                }

                SettingTitle(stringResource(R.string.perto_settings_updates))
                Text(
                    stringResource(R.string.perto_update_current, updateVm.currentVersion),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { PertoPrefs.setAutoUpdateCheck(context, !autoUpdate) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.perto_update_auto), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            stringResource(R.string.perto_update_auto_hint),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = autoUpdate, onCheckedChange = { PertoPrefs.setAutoUpdateCheck(context, it) })
                }
                SettingAction(stringResource(R.string.perto_update_check_now)) { onDismiss(); updateVm.check(manual = true) }

                SettingTitle(stringResource(R.string.perto_settings_invite))
                SettingAction(stringResource(R.string.perto_invite_offline)) { onDismiss(); viewModel.showAppInfo() }
                SettingAction(stringResource(R.string.perto_invite_link)) {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, inviteMessage)
                    }
                    runCatching { context.startActivity(Intent.createChooser(send, inviteChooser)) }
                }

                // Perto: opções dos recursos novos (radar, privacidade, visual, praticidade).
                PertoMoreSettings(
                    viewModel = viewModel,
                    sectionTitle = { SettingTitle(it) },
                    action = { text, danger, click -> SettingAction(text, danger, click) },
                    onCloseSettings = onDismiss,
                )

                SettingTitle(stringResource(R.string.perto_settings_security))
                SettingAction(stringResource(R.string.perto_add_qr)) { onDismiss(); viewModel.showVerificationSheet() }
                SettingAction(stringResource(R.string.perto_network)) { onDismiss(); viewModel.showMeshPeerList() }
                SettingAction(stringResource(R.string.perto_about)) { onDismiss(); viewModel.showAppInfo() }
                SettingAction(stringResource(R.string.perto_panic), danger = true) { confirmPanic = true }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_done)) } }
    )

    if (confirmPanic) {
        AlertDialog(
            onDismissRequest = { confirmPanic = false },
            title = { Text(stringResource(R.string.perto_panic_title)) },
            text = { Text(stringResource(R.string.perto_panic_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmPanic = false
                        onDismiss()
                        PertoPrefs.clearLastSeen(context)
                        PertoLocal.clearAll(context)
                        PertoLock.clearAll(context)
                        viewModel.panicClearAllData()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.perto_panic_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmPanic = false }) { Text(stringResource(R.string.perto_cancel)) } }
        )
    }
}

@Composable
private fun SettingTitle(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp
    )
}

@Composable
private fun SettingAction(text: String, danger: Boolean = false, onClick: () -> Unit) {
    Text(
        text,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium
    )
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, swatch: Color? = null, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontSize = 12.sp) },
        leadingIcon = swatch?.let { sw ->
            { Box(Modifier.size(12.dp).clip(CircleShape).background(sw)) }
        }
    )
}
