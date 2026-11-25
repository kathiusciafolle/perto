package com.bitchat.android.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitchat.android.R
import com.bitchat.android.model.BitchatMessage
import com.bitchat.android.model.BitchatMessageType
import java.io.File
import java.io.FileOutputStream
import java.text.BreakIterator
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.random.Random

// ─────────────────────────────────────────────────────────────────────────────
// Diversão (42–45): sorteio e dados, figurinhas, rabisco e jogo da velha.
// E o emoji grande (37). Tudo viaja como texto com marquinha (o rabisco vai como foto).
// ─────────────────────────────────────────────────────────────────────────────

object PertoFunCodec {
    private val DOT = setOf(RegexOption.DOT_MATCHES_ALL)

    // 42 · Sorteio e dados
    private val drawRegex = Regex("""^🎲 (.+?): (.+) \[dc]$""", DOT)
    data class Draw(val label: String, val result: String)
    fun draw(label: String, result: String) = "🎲 $label: $result [dc]"
    fun parseDraw(content: String) = drawRegex.matchEntire(content.trim())?.let { Draw(it.groupValues[1], it.groupValues[2]) }

    // 43 · Figurinhas
    private val stickerRegex = Regex("""^(\S+) (.+) \[st:(\d{1,2})]$""", DOT)
    data class Sticker(val emoji: String, val caption: String, val index: Int)
    fun sticker(index: Int, caption: String) = "${PertoStickers.emoji(index)} $caption [st:$index]"
    fun parseSticker(content: String) = stickerRegex.matchEntire(content.trim())?.let {
        Sticker(it.groupValues[1], it.groupValues[2], it.groupValues[3].toInt())
    }

    // 45 · Jogo da velha: o estado inteiro do tabuleiro vai em cada jogada.
    private val tttRegex = Regex("""^#️⃣ .* \[ttt:([0-9a-f]{6}):([-XO]{9})]$""", DOT)
    data class Game(val id: String, val board: String)
    fun game(label: String, id: String, board: String): String {
        val rows = board.chunked(3).joinToString("\n") { r -> r.map { if (it == '-') '·' else it }.joinToString(" ") }
        return "#️⃣ $label\n$rows [ttt:$id:$board]"
    }
    fun parseGame(content: String) = tttRegex.matchEntire(content.trim())?.let { Game(it.groupValues[1], it.groupValues[2]) }

    fun winner(board: String): Char? {
        val lines = listOf(
            intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8),
            intArrayOf(0, 3, 6), intArrayOf(1, 4, 7), intArrayOf(2, 5, 8),
            intArrayOf(0, 4, 8), intArrayOf(2, 4, 6),
        )
        for (l in lines) {
            val a = board[l[0]]
            if (a != '-' && a == board[l[1]] && a == board[l[2]]) return a
        }
        return if ('-' !in board) 'E' else null
    }

    /** De quem é a vez: X começa. */
    fun turn(board: String): Char = if (board.count { it == 'X' } <= board.count { it == 'O' }) 'X' else 'O'

    fun preview(content: String): String? {
        parseDraw(content)?.let { return "🎲 ${it.result}" }
        parseSticker(content)?.let { return "${it.emoji} ${it.caption}" }
        if (parseGame(content) != null) return "#️⃣"
        return null
    }
}

/** As figurinhas do Perto: um emoji grande, uma legenda e um fundo colorido. */
object PertoStickers {
    private val emojis = listOf("🎉", "😂", "❤️", "👋", "🙏", "😴", "🍕", "🚗", "🏃", "🤝", "😎", "🔥", "📍", "☕", "🎶", "🥳")
    private val captions = listOf(
        R.string.perto_st_0, R.string.perto_st_1, R.string.perto_st_2, R.string.perto_st_3,
        R.string.perto_st_4, R.string.perto_st_5, R.string.perto_st_6, R.string.perto_st_7,
        R.string.perto_st_8, R.string.perto_st_9, R.string.perto_st_10, R.string.perto_st_11,
        R.string.perto_st_12, R.string.perto_st_13, R.string.perto_st_14, R.string.perto_st_15,
    )
    private val colors = listOf(
        Color(0xFF7F77DD) to Color(0xFFEF9F27), Color(0xFFE24B4A) to Color(0xFFFAC775),
        Color(0xFFD4537E) to Color(0xFFF4C0D1), Color(0xFF1D9E75) to Color(0xFF9FE1CB),
        Color(0xFF378ADD) to Color(0xFFB5D4F4), Color(0xFF26215C) to Color(0xFF7F77DD),
    )
    val count get() = emojis.size
    fun emoji(i: Int) = emojis.getOrElse(i) { "✨" }
    fun captionRes(i: Int) = captions.getOrElse(i) { R.string.perto_st_0 }
    fun brush(i: Int): Brush = colors[i % colors.size].let { (a, b) -> Brush.linearGradient(listOf(a, b)) }
}

/** Emoji grande quando a mensagem é só 1 a 3 emojis (37). */
object PertoBigEmoji {
    fun isBigEmoji(content: String): Boolean {
        val s = content.trim()
        if (s.isEmpty() || s.length > 40 || s.any { it.isLetterOrDigit() }) return false
        val it = BreakIterator.getCharacterInstance().apply { setText(s) }
        var count = 0
        var start = it.first()
        var end = it.next()
        while (end != BreakIterator.DONE) {
            val g = s.substring(start, end)
            if (g.isNotBlank()) {
                val type = Character.getType(g.codePointAt(0))
                val emoji = type == Character.OTHER_SYMBOL.toInt() || type == Character.SURROGATE.toInt() ||
                    g.codePointAt(0) in 0x2600..0x27BF
                if (!emoji) return false
                count++
            }
            start = end
            end = it.next()
        }
        return count in 1..3
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun Render(message: BitchatMessage, isMine: Boolean, topSpacing: Dp, onLongPress: () -> Unit) {
        val fmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = topSpacing + 2.dp)
                .combinedClickable(onClick = {}, onLongClick = onLongPress),
            horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
        ) {
            if (!isMine) {
                Text(message.sender, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            }
            Text(message.content.trim(), fontSize = 44.sp, lineHeight = 52.sp)
            Text(fmt.format(message.timestamp), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

class PertoFunCards(private val viewModel: ChatViewModel, private val context: Context) {
    /** Quem começou cada jogo (é o X). */
    private val gameCreator = HashMap<String, String>()

    fun hiddenIds(messages: List<BitchatMessage>): Set<String> {
        val latest = HashMap<String, BitchatMessage>()
        val hidden = HashSet<String>()
        for (m in messages.sortedBy { it.timestamp.time }) {
            if (m.type != BitchatMessageType.Message) continue
            val g = PertoFunCodec.parseGame(m.content) ?: continue
            if (g.board == "---------") gameCreator.putIfAbsent(g.id, m.sender)
            latest[g.id]?.let { hidden += it.id }
            latest[g.id] = m
        }
        return hidden
    }

    fun handles(m: BitchatMessage): Boolean {
        val c = m.content
        return PertoFunCodec.parseDraw(c) != null || PertoFunCodec.parseSticker(c) != null || PertoFunCodec.parseGame(c) != null
    }

    @Composable
    fun Render(message: BitchatMessage, isMine: Boolean, topSpacing: Dp, onLongPress: () -> Unit) {
        val c = message.content
        PertoFunCodec.parseDraw(c)?.let { d ->
            PertoCardShell(message.sender, isMine, topSpacing, Color(0xFF378ADD), onLongPress) {
                Text("🎲 ${d.label}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(d.result, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
            return
        }
        PertoFunCodec.parseSticker(c)?.let { s -> StickerView(message, s, isMine, topSpacing, onLongPress); return }
        PertoFunCodec.parseGame(c)?.let { g -> GameCard(message, g, isMine, topSpacing, onLongPress); return }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun StickerView(message: BitchatMessage, s: PertoFunCodec.Sticker, isMine: Boolean, topSpacing: Dp, onLongPress: () -> Unit) {
        Column(
            Modifier.fillMaxWidth().padding(top = topSpacing + 4.dp),
            horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
        ) {
            if (!isMine) Text(message.sender, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Column(
                Modifier
                    .size(140.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(PertoStickers.brush(s.index))
                    .combinedClickable(onClick = {}, onLongClick = onLongPress),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(s.emoji, fontSize = 54.sp)
                Text(s.caption, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            }
        }
    }

    @Composable
    private fun GameCard(message: BitchatMessage, g: PertoFunCodec.Game, isMine: Boolean, topSpacing: Dp, onLongPress: () -> Unit) {
        val me by viewModel.nickname.collectAsStateWithLifecycle()
        val creator = gameCreator[g.id]
        // Quem começou é o X. Sem saber quem começou, quem mandou a última jogada não joga agora.
        val mySymbol: Char? = when {
            creator == null -> null
            creator == me -> 'X'
            else -> 'O'
        }
        val winner = PertoFunCodec.winner(g.board)
        val turn = PertoFunCodec.turn(g.board)
        val myTurn = winner == null && (if (mySymbol != null) mySymbol == turn else !isMine)
        val symbolToPlay = mySymbol ?: turn
        val gameLabel = stringResource(R.string.perto_ttt_label)
        PertoCardShell(message.sender, isMine, topSpacing, Color(0xFF7F77DD), onLongPress) {
            Text("#️⃣ " + gameLabel, fontWeight = FontWeight.SemiBold)
            Text(
                when (winner) {
                    'E' -> stringResource(R.string.perto_ttt_draw)
                    null -> if (myTurn) stringResource(R.string.perto_ttt_your_turn, symbolToPlay.toString())
                    else stringResource(R.string.perto_ttt_wait)
                    else -> if (winner == mySymbol) stringResource(R.string.perto_ttt_you_won)
                    else stringResource(R.string.perto_ttt_won, winner.toString())
                },
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Column(Modifier.align(Alignment.CenterHorizontally)) {
                for (r in 0 until 3) {
                    Row {
                        for (col in 0 until 3) {
                            val i = r * 3 + col
                            val cell = g.board[i]
                            Box(
                                Modifier
                                    .padding(3.dp)
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                                    .clickable(enabled = myTurn && cell == '-') {
                                        val nb = g.board.substring(0, i) + symbolToPlay + g.board.substring(i + 1)
                                        viewModel.sendMessage(PertoFunCodec.game(gameLabel, g.id, nb))
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (cell == '-') "" else cell.toString(),
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (cell == 'X') Color(0xFFE24B4A) else Color(0xFF378ADD)
                                )
                            }
                        }
                    }
                }
            }
            if (winner != null) {
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = {
                    viewModel.sendMessage(PertoFunCodec.game(gameLabel, PertoMuralCodec.newId(), "---------"))
                }) { Text(stringResource(R.string.perto_ttt_again)) }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Botões de diversão (no Mural e em cima da caixa de texto das conversas)
// ─────────────────────────────────────────────────────────────────────────────

/**
 * [send] manda um texto na conversa; [sendImage] manda uma foto (o rabisco);
 * [allowGame] liga o jogo da velha (só nas conversas privadas).
 */
@Composable
fun RowScope.PertoFunChips(
    viewModel: ChatViewModel,
    send: (String) -> Unit = { viewModel.sendMessage(it) },
    sendImage: ((String) -> Unit)? = null,
    allowGame: Boolean = false,
) {
    var dialog by remember { mutableStateOf<String?>(null) }
    val gameLabel = stringResource(R.string.perto_ttt_label)
    AssistChip(onClick = { dialog = "draw" }, label = { Text(stringResource(R.string.perto_draw_chip), fontSize = 12.sp) })
    AssistChip(onClick = { dialog = "stickers" }, label = { Text(stringResource(R.string.perto_stickers_chip), fontSize = 12.sp) })
    AssistChip(onClick = { dialog = "doodle" }, label = { Text(stringResource(R.string.perto_doodle_chip), fontSize = 12.sp) })
    if (allowGame) {
        AssistChip(
            onClick = { send(PertoFunCodec.game(gameLabel, PertoMuralCodec.newId(), "---------")) },
            label = { Text(stringResource(R.string.perto_ttt_chip), fontSize = 12.sp) }
        )
    }
    when (dialog) {
        "draw" -> DrawDialog(viewModel, onResult = { label, result -> send(PertoFunCodec.draw(label, result)); dialog = null }, onDismiss = { dialog = null })
        "stickers" -> StickerPicker(onPick = { i, caption -> send(PertoFunCodec.sticker(i, caption)); dialog = null }, onDismiss = { dialog = null })
        "doodle" -> DoodleDialog(
            onSend = { path ->
                dialog = null
                if (sendImage != null) sendImage(path) else viewModel.sendImageNote(null, viewModel.currentChannel.value, path)
            },
            onDismiss = { dialog = null }
        )
    }
}

@Composable
private fun DrawDialog(viewModel: ChatViewModel, onResult: (String, String) -> Unit, onDismiss: () -> Unit) {
    val connected by viewModel.connectedPeers.collectAsStateWithLifecycle()
    val nicknames by viewModel.peerNicknames.collectAsStateWithLifecycle()
    val me by viewModel.nickname.collectAsStateWithLifecycle()
    var options by remember { mutableStateOf("") }
    val diceLabel = stringResource(R.string.perto_draw_dice)
    val coinLabel = stringResource(R.string.perto_draw_coin)
    val heads = stringResource(R.string.perto_draw_heads)
    val tails = stringResource(R.string.perto_draw_tails)
    val personLabel = stringResource(R.string.perto_draw_person)
    val optionLabel = stringResource(R.string.perto_draw_option)
    val people = (connected.mapNotNull { nicknames[it] } + me).distinct()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perto_draw_title)) },
        text = {
            Column {
                Text(stringResource(R.string.perto_draw_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                SettingActionFun("🎲 $diceLabel") { onResult(diceLabel, "${Random.nextInt(1, 7)}") }
                SettingActionFun("🪙 $coinLabel") { onResult(coinLabel, if (Random.nextBoolean()) heads else tails) }
                SettingActionFun("👤 $personLabel (${people.size})") {
                    if (people.isNotEmpty()) onResult(personLabel, people.random())
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = options,
                    onValueChange = { options = it.take(200) },
                    label = { Text(stringResource(R.string.perto_draw_options_label)) },
                    placeholder = { Text(stringResource(R.string.perto_draw_options_hint)) }
                )
                val list = options.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }
                TextButton(enabled = list.size >= 2, onClick = { onResult(optionLabel, list.random()) }) {
                    Text(stringResource(R.string.perto_draw_options_go))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_close)) } }
    )
}

@Composable
private fun SettingActionFun(text: String, onClick: () -> Unit) {
    Text(
        text,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        color = MaterialTheme.colorScheme.primary,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium
    )
}

@Composable
private fun StickerPicker(onPick: (Int, String) -> Unit, onDismiss: () -> Unit) {
    val captions = (0 until PertoStickers.count).map { stringResource(PertoStickers.captionRes(it)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perto_stickers_title)) },
        text = {
            LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.heightIn(max = 420.dp)) {
                items((0 until PertoStickers.count).toList()) { i ->
                    Column(
                        Modifier
                            .padding(4.dp)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(PertoStickers.brush(i))
                            .clickable { onPick(i, captions[i]) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(PertoStickers.emoji(i), fontSize = 30.sp)
                        Text(captions[i], color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_close)) } }
    )
}

/** Rabisco rápido que vira foto (44). */
@Composable
private fun DoodleDialog(onSend: (String) -> Unit, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val palette = listOf(Color(0xFF26215C), Color(0xFFE24B4A), Color(0xFFEF9F27), Color(0xFF1D9E75), Color(0xFF378ADD), Color(0xFFD4537E))
    var color by remember { mutableStateOf(palette.first()) }
    val strokes = remember { mutableStateListOf<Pair<Color, List<Offset>>>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perto_doodle_title)) },
        text = {
            Column {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(color) {
                            detectDragGestures(
                                onDragStart = { current = listOf(it) },
                                onDrag = { change, _ -> current = current + change.position },
                                onDragEnd = { if (current.size > 1) strokes += color to current; current = emptyList() }
                            )
                        }
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val draw = { c: Color, pts: List<Offset> ->
                            if (pts.size > 1) {
                                val p = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
                                drawPath(p, c, style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                        strokes.forEach { (c, pts) -> draw(c, pts) }
                        draw(color, current)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    palette.forEach { c ->
                        Box(
                            Modifier
                                .size(if (c == color) 32.dp else 26.dp)
                                .clip(CircleShape)
                                .background(c)
                                .clickable { color = c }
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { strokes.clear() }) { Text(stringResource(R.string.perto_doodle_clear)) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = strokes.isNotEmpty(), onClick = {
                val path = saveDoodle(context, strokes.toList(), canvasSize)
                if (path != null) onSend(path)
            }) { Text(stringResource(R.string.perto_send)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_cancel)) } }
    )
}

private fun saveDoodle(context: Context, strokes: List<Pair<Color, List<Offset>>>, size: IntSize): String? = runCatching {
    val side = 720
    val scale = if (size.width > 0) side.toFloat() / size.width else 1f
    val bmp = android.graphics.Bitmap.createBitmap(side, side, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    canvas.drawColor(android.graphics.Color.WHITE)
    val paint = android.graphics.Paint().apply {
        isAntiAlias = true
        style = android.graphics.Paint.Style.STROKE
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
        strokeWidth = 22f
    }
    for ((c, pts) in strokes) {
        paint.color = c.toArgb()
        val p = android.graphics.Path()
        p.moveTo(pts[0].x * scale, pts[0].y * scale)
        pts.drop(1).forEach { p.lineTo(it.x * scale, it.y * scale) }
        canvas.drawPath(p, paint)
    }
    val dir = File(context.cacheDir, "perto_doodles").apply { mkdirs() }
    val file = File(dir, "rabisco_${System.currentTimeMillis()}.jpg")
    FileOutputStream(file).use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
    file.absolutePath
}.getOrNull()
