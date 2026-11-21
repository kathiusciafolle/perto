package com.bitchat.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bitchat.android.R
import com.bitchat.android.model.BitchatMessage
import com.bitchat.android.model.BitchatMessageType
import java.security.MessageDigest
import kotlin.random.Random

// ─────────────────────────────────────────────────────────────────────────────
// Perto: reações e enquetes.
//
// Não mexem no protocolo do bitchat: viajam como mensagens de texto comuns, com uma
// marquinha no fim ([r:…], [p:…], [v:…]). O Perto esconde essas mensagens e mostra as
// reações embaixo da mensagem e a enquete como um cartão de votação. Quem usa o bitchat
// original vê um texto legível, por exemplo: ❤️ ↩ “bom dia” [r:1a2b3c].
// ─────────────────────────────────────────────────────────────────────────────

/** Emojis oferecidos ao segurar uma mensagem. */
val PertoReactionEmojis = listOf("❤️", "😂", "👍", "😮", "😢", "🙏")

object PertoMessageCodec {
    private val reactionRegex = Regex("""^(\S+) ↩ “.*” \[r:([0-9a-f]{6})]$""", RegexOption.DOT_MATCHES_ALL)
    private val pollRegex = Regex("""^📊 (.+?)\n(.+)\n\[p:([0-9a-f]{6})]$""", RegexOption.DOT_MATCHES_ALL)
    private val pollOptionRegex = Regex("""^(\d+)\. (.+)$""")
    private val voteRegex = Regex("""^🗳️ .* \[v:([0-9a-f]{6}):(\d+)]$""", RegexOption.DOT_MATCHES_ALL)

    /** Identificação curta e estável de uma mensagem de texto (igual em todos os celulares). */
    fun keyOf(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(content.trim().toByteArray(Charsets.UTF_8))
        return digest.take(3).joinToString("") { "%02x".format(it) }
    }

    fun reaction(emoji: String, target: String): String {
        val snippet = target.replace('\n', ' ').trim().let { if (it.length > 30) it.take(30) + "…" else it }
        return "$emoji ↩ “$snippet” [r:${keyOf(target)}]"
    }

    fun newPollId(): String = (0 until 3).joinToString("") { "%02x".format(Random.nextInt(256)) }

    fun poll(id: String, question: String, options: List<String>): String {
        val lines = options.mapIndexed { i, o -> "${i + 1}. ${o.replace('\n', ' ').trim()}" }
        return "📊 ${question.replace('\n', ' ').trim()}\n${lines.joinToString("\n")}\n[p:$id]"
    }

    fun vote(poll: PertoPoll, option: Int): String =
        "🗳️ “${poll.options.getOrElse(option) { "" }}” · ${poll.question} [v:${poll.id}:${option + 1}]"

    data class Reaction(val emoji: String, val key: String)
    data class Vote(val pollId: String, val option: Int)

    fun parseReaction(content: String): Reaction? =
        reactionRegex.matchEntire(content.trim())?.let { Reaction(it.groupValues[1], it.groupValues[2]) }

    fun parseVote(content: String): Vote? =
        voteRegex.matchEntire(content.trim())?.let { m ->
            m.groupValues[2].toIntOrNull()?.let { Vote(m.groupValues[1], it - 1) }
        }

    fun parsePoll(content: String): PertoPoll? {
        val m = pollRegex.matchEntire(content.trim()) ?: return null
        val options = m.groupValues[2].lines().mapNotNull { pollOptionRegex.matchEntire(it.trim())?.groupValues?.get(2) }
        if (options.size < 2) return null
        return PertoPoll(id = m.groupValues[3], question = m.groupValues[1].trim(), options = options)
    }

    /** Texto curto para a lista de conversas. */
    fun preview(content: String): String? {
        parseReaction(content)?.let { return it.emoji }
        parsePoll(content)?.let { return "📊 ${it.question}" }
        if (parseVote(content) != null) return "🗳️"
        return null
    }

    fun isHidden(content: String): Boolean = parseReaction(content) != null || parseVote(content) != null
}

data class PertoPoll(val id: String, val question: String, val options: List<String>)

/** Reações e votos já agrupados para uma lista de mensagens. */
class PertoExtras(
    val hiddenIds: Set<String>,
    /** id da mensagem → (emoji → quem reagiu) */
    val reactions: Map<String, Map<String, Set<String>>>,
    /** id da mensagem da enquete → enquete */
    val polls: Map<String, PertoPoll>,
    /** id da enquete → (quem votou → opção) */
    val votes: Map<String, Map<String, Int>>,
) {
    companion object {
        val Empty = PertoExtras(emptySet(), emptyMap(), emptyMap(), emptyMap())

        fun build(messages: List<BitchatMessage>): PertoExtras {
            if (messages.isEmpty()) return Empty
            val hidden = HashSet<String>()
            val polls = HashMap<String, PertoPoll>()
            // Mensagens de texto visíveis por chave, para ligar cada reação à mensagem certa.
            val byKey = HashMap<String, MutableList<BitchatMessage>>()
            val reactionMsgs = ArrayList<Pair<BitchatMessage, PertoMessageCodec.Reaction>>()
            val votes = HashMap<String, LinkedHashMap<String, Int>>()

            for (m in messages.sortedBy { it.timestamp.time }) {
                if (m.type != BitchatMessageType.Message) continue
                val reaction = PertoMessageCodec.parseReaction(m.content)
                if (reaction != null) {
                    hidden += m.id
                    reactionMsgs += m to reaction
                    continue
                }
                val vote = PertoMessageCodec.parseVote(m.content)
                if (vote != null) {
                    hidden += m.id
                    // O último voto de cada pessoa é o que vale.
                    votes.getOrPut(vote.pollId) { LinkedHashMap() }[m.sender] = vote.option
                    continue
                }
                PertoMessageCodec.parsePoll(m.content)?.let { polls[m.id] = it }
                byKey.getOrPut(PertoMessageCodec.keyOf(m.content)) { ArrayList() } += m
            }

            val reactions = HashMap<String, LinkedHashMap<String, MutableSet<String>>>()
            // Cada pessoa tem uma reação por mensagem: reagir de novo troca a anterior.
            val lastByPerson = HashMap<Pair<String, String>, String>()
            for ((msg, r) in reactionMsgs) {
                val candidates = byKey[r.key] ?: continue
                // A mensagem mais recente com o mesmo texto, de antes da reação.
                val target = candidates.lastOrNull { it.timestamp.time <= msg.timestamp.time + 60_000 }
                    ?: candidates.last()
                val who = msg.sender
                val perMessage = reactions.getOrPut(target.id) { LinkedHashMap() }
                lastByPerson[target.id to who]?.let { old -> perMessage[old]?.remove(who) }
                perMessage.getOrPut(r.emoji) { LinkedHashSet() } += who
                lastByPerson[target.id to who] = r.emoji
            }
            val cleaned = reactions.mapValues { (_, m) -> m.filterValues { it.isNotEmpty() }.mapValues { it.value.toSet() } }
                .filterValues { it.isNotEmpty() }
            return PertoExtras(hidden, cleaned, polls, votes)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Telas
// ─────────────────────────────────────────────────────────────────────────────

private val PertoLaranja = Color(0xFFEF9F27)

@Composable
fun PertoReactionChips(
    reactions: Map<String, Set<String>>,
    me: String,
    alignEnd: Boolean,
    onTap: ((String) -> Unit)?,
) {
    if (reactions.isEmpty()) return
    val colorScheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 2.dp),
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start
    ) {
        reactions.forEach { (emoji, people) ->
            val mine = me in people
            Row(
                Modifier
                    .padding(end = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (mine) PertoLaranja.copy(alpha = 0.25f) else colorScheme.surfaceVariant)
                    .then(if (onTap != null) Modifier.clickable { onTap(emoji) } else Modifier)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(emoji, fontSize = 13.sp)
                if (people.size > 1) {
                    Spacer(Modifier.width(3.dp))
                    Text("${people.size}", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun PertoReactionPicker(
    onPick: (String) -> Unit,
    onMore: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perto_react_title)) },
        text = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PertoReactionEmojis.forEach { e ->
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { onPick(e) },
                        contentAlignment = Alignment.Center
                    ) { Text(e, fontSize = 26.sp) }
                }
            }
        },
        confirmButton = {
            if (onMore != null) TextButton(onClick = onMore) { Text(stringResource(R.string.perto_react_more)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_cancel)) } }
    )
}

@Composable
fun PertoPollCard(
    poll: PertoPoll,
    sender: String,
    votes: Map<String, Int>,
    me: String,
    onVote: ((Int) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val total = votes.size
    val myVote = votes[me]
    Column(
        modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .background(colorScheme.surface)
            .padding(12.dp)
    ) {
        Text(stringResource(R.string.perto_poll_by, sender), fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        Text("📊 ${poll.question}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        poll.options.forEachIndexed { i, option ->
            val count = votes.values.count { it == i }
            val frac = if (total == 0) 0f else count.toFloat() / total
            val chosen = myVote == i
            Box(
                Modifier
                    .padding(vertical = 3.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colorScheme.surfaceVariant)
                    .then(if (onVote != null) Modifier.clickable { onVote(i) } else Modifier)
            ) {
                Box(
                    Modifier
                        .matchParentSize()
                        .fillMaxWidth(frac.coerceIn(0f, 1f))
                        .background(PertoLaranja.copy(alpha = if (chosen) 0.45f else 0.22f))
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        (if (chosen) "✓ " else "") + option,
                        modifier = Modifier.weight(1f),
                        fontSize = 14.sp,
                        fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                        color = colorScheme.onSurface
                    )
                    Text("$count", fontSize = 13.sp, color = colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            if (myVote == null) stringResource(R.string.perto_poll_tap_to_vote, total)
            else stringResource(R.string.perto_poll_votes, total),
            fontSize = 12.sp,
            color = colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun PertoCreatePollDialog(onDismiss: () -> Unit, onSend: (String, List<String>) -> Unit) {
    var question by remember { mutableStateOf("") }
    val options = remember { mutableStateListOf("", "") }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perto_poll_create)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.perto_poll_create_hint),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it.take(120); error = false },
                    label = { Text(stringResource(R.string.perto_poll_question)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                options.forEachIndexed { i, o ->
                    OutlinedTextField(
                        value = o,
                        onValueChange = { options[i] = it.take(60); error = false },
                        label = { Text(stringResource(R.string.perto_poll_option, i + 1)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    )
                }
                if (options.size < 6) {
                    TextButton(onClick = { options.add("") }) { Text(stringResource(R.string.perto_poll_add_option)) }
                }
                if (error) {
                    Text(stringResource(R.string.perto_poll_error), color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val q = question.trim()
                    val opts = options.map { it.trim() }.filter { it.isNotEmpty() }
                    if (q.isEmpty() || opts.size < 2) error = true else onSend(q, opts)
                },
                colors = ButtonDefaults.buttonColors(containerColor = PertoLaranja, contentColor = Color(0xFF412402))
            ) { Text(stringResource(R.string.perto_poll_send), fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_cancel)) } }
    )
}
