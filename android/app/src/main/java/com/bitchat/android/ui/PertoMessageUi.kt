package com.bitchat.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Reply
import androidx.compose.material.icons.outlined.Shortcut
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitchat.android.R
import com.bitchat.android.model.BitchatMessage
import com.bitchat.android.model.BitchatMessageType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val PertoOrange = Color(0xFFEF9F27)

/** Quanto tempo depois de mandar ainda dá para editar uma mensagem (13). */
const val PERTO_EDIT_WINDOW_MILLIS = 15 * 60_000L

// ─────────────────────────────────────────────────────────────────────────────
// O que aparece na lista: edições aplicadas, respostas, encaminhadas, apagadas para mim
// e mensagens que já "sumiram".
// ─────────────────────────────────────────────────────────────────────────────

class PertoView(
    /** Mensagens que aparecem, já com o texto que deve ser mostrado. */
    val visible: List<BitchatMessage>,
    /** id → mensagem como chegou da rede (para reagir, responder e editar pelo texto original). */
    val original: Map<String, BitchatMessage>,
    val replies: Map<String, PertoCodec.Reply>,
    val forwards: Map<String, PertoCodec.Forward>,
    val edited: Set<String>,
) {
    companion object {
        fun build(messages: List<BitchatMessage>, hiddenByExtras: Set<String>, cutoffMillis: Long): PertoView {
            val original = HashMap<String, BitchatMessage>(messages.size)
            messages.forEach { original[it.id] = it }

            // Edições: cada uma troca o texto da mensagem do mesmo autor com aquele texto original.
            val editedBody = HashMap<String, String>()
            val editIds = HashSet<String>()
            val byKeyAndSender = HashMap<Pair<String, String>, MutableList<BitchatMessage>>()
            val sorted = messages.sortedBy { it.timestamp.time }
            for (m in sorted) {
                if (m.type != BitchatMessageType.Message) continue
                if (PertoCodec.parseEdit(m.content) == null) {
                    byKeyAndSender.getOrPut(PertoMessageCodec.keyOf(m.content) to m.sender) { ArrayList() } += m
                }
            }
            for (m in sorted) {
                if (m.type != BitchatMessageType.Message) continue
                val e = PertoCodec.parseEdit(m.content) ?: continue
                editIds += m.id
                val target = byKeyAndSender[e.key to m.sender]?.lastOrNull { it.timestamp.time <= m.timestamp.time } ?: continue
                editedBody[target.id] = e.body
            }

            val replies = HashMap<String, PertoCodec.Reply>()
            val forwards = HashMap<String, PertoCodec.Forward>()
            val deleted = PertoLocal.deletedIds()
            val visible = ArrayList<BitchatMessage>(messages.size)
            for (m in messages) {
                if (m.id in hiddenByExtras || m.id in editIds || m.id in deleted) continue
                if (cutoffMillis > 0 && m.timestamp.time < cutoffMillis) continue
                if (m.type != BitchatMessageType.Message) {
                    visible += m
                    continue
                }
                val content = editedBody[m.id] ?: m.content
                val reply = PertoCodec.parseReply(content)
                val forward = if (reply == null) PertoCodec.parseForward(content) else null
                reply?.let { replies[m.id] = it }
                forward?.let { forwards[m.id] = it }
                val shown = reply?.body ?: forward?.body ?: content
                visible += if (shown != m.content) m.copy(content = shown) else m
            }
            return PertoView(visible, original, replies, forwards, editedBody.keys)
        }
    }
}

fun copyToClipboard(context: Context, text: String) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Perto", text))
        Toast.makeText(context, context.getString(R.string.perto_act_copied), Toast.LENGTH_SHORT).show()
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Segurar uma mensagem: reações e ações
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PertoMessageActionsSheet(
    message: BitchatMessage,
    shownText: String,
    isMine: Boolean,
    isSaved: Boolean,
    isPinned: Boolean,
    onReact: ((String) -> Unit)?,
    onReply: (() -> Unit)?,
    onForward: (() -> Unit)?,
    onCopy: () -> Unit,
    onToggleSave: () -> Unit,
    onTogglePin: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onDeleteForMe: () -> Unit,
    onDisappear: (() -> Unit)?,
    onMore: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                shownText.replace('\n', ' '),
                modifier = Modifier.padding(horizontal = 20.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (onReact != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    PertoReactionEmojis.forEach { e ->
                        Box(
                            Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onReact(e) },
                            contentAlignment = Alignment.Center
                        ) { Text(e, fontSize = 22.sp) }
                    }
                }
            }
            HorizontalDivider()
            if (onReply != null) ActionRow(Icons.Outlined.Reply, stringResource(R.string.perto_act_reply), onReply)
            if (onForward != null) ActionRow(Icons.Outlined.Shortcut, stringResource(R.string.perto_act_forward), onForward)
            ActionRow(Icons.Outlined.ContentCopy, stringResource(R.string.perto_act_copy), onCopy)
            ActionRow(
                if (isSaved) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                stringResource(if (isSaved) R.string.perto_act_unsave else R.string.perto_act_save),
                onToggleSave
            )
            if (onTogglePin != null) {
                ActionRow(
                    Icons.Outlined.PushPin,
                    stringResource(if (isPinned) R.string.perto_act_unpin else R.string.perto_act_pin),
                    onTogglePin
                )
            }
            if (isMine && onEdit != null) ActionRow(Icons.Outlined.Edit, stringResource(R.string.perto_act_edit), onEdit)
            ActionRow(Icons.Outlined.DeleteOutline, stringResource(R.string.perto_act_delete_me), onDeleteForMe)
            if (onDisappear != null) ActionRow(Icons.Outlined.Timer, stringResource(R.string.perto_act_disappear), onDisappear)
            if (onMore != null) ActionRow(Icons.Outlined.MoreHoriz, stringResource(R.string.perto_react_more), onMore)
        }
    }
}

@Composable
private fun ActionRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(label, fontSize = 15.sp)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Pedaços que aparecem junto da mensagem
// ─────────────────────────────────────────────────────────────────────────────

/** Citação da mensagem respondida, em cima da resposta (1). */
@Composable
fun PertoQuote(reply: PertoCodec.Reply, alignEnd: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start
    ) {
        Row(
            Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                .height(IntrinsicSize.Min)
        ) {
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(PertoOrange)
            )
            Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                Text(reply.sender, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                Text(
                    reply.snippet,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Marquinha "Encaminhada de …" ou "editada" (2, 13). */
@Composable
fun PertoMessageTag(text: String, alignEnd: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start
    ) {
        Text(text, fontSize = 11.sp, fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Faixa da mensagem fixada no topo da conversa (9). */
@Composable
fun PertoPinnedBar(pinned: PertoPinnedMessage, onClick: () -> Unit, onUnpin: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 2.dp
    ) {
        Row(
            Modifier
                .clickable(onClick = onClick)
                .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.PushPin, null, tint = PertoOrange, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.perto_pinned_label) + " · " + pinned.sender,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(pinned.text.replace('\n', ' '), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onUnpin) {
                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.perto_act_unpin), modifier = Modifier.size(18.dp))
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Em cima da caixa de texto: respondendo a… e respostas rápidas (1, 7)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun PertoComposerBar(
    replyTo: BitchatMessage?,
    onCancelReply: () -> Unit,
    showQuickReplies: Boolean,
    onQuickReply: (String) -> Unit,
    modifier: Modifier = Modifier,
    funChips: (@Composable RowScope.() -> Unit)? = null,
    // Mandar quando chegar (48): [onQueue] guarda o texto digitado; [pendingCount] mostra quantos esperam.
    onQueue: (() -> Unit)? = null,
    pendingCount: Int = 0,
    friendName: String = "",
) {
    if (replyTo == null && !showQuickReplies && onQueue == null && pendingCount == 0) return
    if (onQueue != null || pendingCount > 0) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (pendingCount > 0) {
                Text(
                    stringResource(R.string.perto_queue_pending, pendingCount, friendName),
                    modifier = Modifier.weight(1f),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (onQueue != null) {
                AssistChip(onClick = onQueue, label = { Text(stringResource(R.string.perto_queue_action, friendName), fontSize = 12.sp) })
            }
        }
    }
    if (replyTo == null && !showQuickReplies) return
    val quick = listOf(
        stringResource(R.string.perto_quick_1),
        stringResource(R.string.perto_quick_2),
        stringResource(R.string.perto_quick_3),
        stringResource(R.string.perto_quick_4),
        stringResource(R.string.perto_quick_5),
        stringResource(R.string.perto_quick_6),
    )
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        if (replyTo != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(PertoOrange))
                Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(
                        stringResource(R.string.perto_replying_to, replyTo.sender),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        PertoCodec.displayText(replyTo.content).replace('\n', ' '),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onCancelReply) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.perto_cancel), modifier = Modifier.size(18.dp))
                }
            }
        }
        if (showQuickReplies) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                funChips?.invoke(this)
                quick.forEach { q ->
                    SuggestionChip(onClick = { onQuickReply(q) }, label = { Text(q, fontSize = 12.sp) })
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Janelas
// ─────────────────────────────────────────────────────────────────────────────

/** Para onde encaminhar: o Mural ou uma das conversas (2). */
@Composable
fun PertoForwardDialog(viewModel: ChatViewModel, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    val privateChats by viewModel.privateChats.collectAsStateWithLifecycle()
    val nicknames by viewModel.peerNicknames.collectAsStateWithLifecycle()
    val me by viewModel.nickname.collectAsStateWithLifecycle()
    val targets = remember(privateChats, nicknames, me) {
        privateChats.entries
            .filter { it.value.isNotEmpty() }
            .map { (key, msgs) ->
                val contato = runCatching { com.bitchat.android.services.ContactDirectory.resolve(key) }.getOrNull()
                val name = PertoLocal.alias(pertoIdentityOf(viewModel, key))
                    ?: nicknames[key]
                    ?: contato?.meshPeerID?.let { nicknames[it] }
                    ?: contato?.displayName?.takeIf { it.isNotBlank() }
                    ?: msgs.lastOrNull { it.sender != me && it.sender.isNotBlank() }?.sender
                    ?: key.take(8)
                Triple(key, name, msgs.maxOf { it.timestamp.time })
            }
            .sortedByDescending { it.third }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perto_forward_title)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                item {
                    Text(
                        stringResource(R.string.perto_forward_mural),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onPick(null) }
                            .padding(vertical = 12.dp, horizontal = 6.dp),
                        fontWeight = FontWeight.SemiBold
                    )
                }
                items(targets, key = { it.first }) { (key, name, _) ->
                    Text(
                        name,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onPick(key) }
                            .padding(vertical = 12.dp, horizontal = 6.dp)
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_cancel)) } }
    )
}

/** Editar uma mensagem que eu mandei (13). */
@Composable
fun PertoEditDialog(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perto_edit_title)) },
        text = {
            Column {
                OutlinedTextField(value = text, onValueChange = { text = it.take(1000) }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.perto_edit_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank() && text.trim() != initial.trim(),
                onClick = { onSave(text.trim()) }
            ) { Text(stringResource(R.string.perto_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_cancel)) } }
    )
}

@Composable
fun perteDisappearLabel(hours: Int): String = when (hours) {
    0 -> stringResource(R.string.perto_disappear_off)
    1 -> stringResource(R.string.perto_disappear_1h)
    24 -> stringResource(R.string.perto_disappear_24h)
    else -> stringResource(R.string.perto_disappear_7d)
}

/** Mensagens que somem desta conversa (12). */
@Composable
fun PertoDisappearDialog(current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Timer, null) },
        title = { Text(stringResource(R.string.perto_disappear_title)) },
        text = {
            Column {
                PertoLocal.disappearOptions.forEach { h ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onPick(h) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = h == current, onClick = { onPick(h) })
                        Text(perteDisappearLabel(h))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.perto_disappear_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_close)) } }
    )
}

/** Lista das mensagens salvas (8). */
@Composable
fun PertoSavedMessagesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val rev by PertoLocal.revision.collectAsStateWithLifecycle()
    val saved = remember(rev) { PertoLocal.saved().sortedByDescending { it.atMillis } }
    val fmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Bookmark, null, tint = PertoOrange) },
        title = { Text(stringResource(R.string.perto_saved_title)) },
        text = {
            if (saved.isEmpty()) {
                Text(stringResource(R.string.perto_saved_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(saved, key = { it.id }) { s ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { copyToClipboard(context, s.text) }
                                .padding(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    s.sender + (if (s.where.isNotBlank()) " · ${s.where}" else ""),
                                    modifier = Modifier.weight(1f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(fmt.format(Date(s.atMillis)), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(s.text, fontSize = 14.sp)
                            Text(
                                stringResource(R.string.perto_saved_remove),
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        PertoLocal.toggleSaved(
                                            BitchatMessage(id = s.id, sender = s.sender, content = s.text, timestamp = Date(s.atMillis)),
                                            s.text,
                                            s.where
                                        )
                                    }
                                    .padding(4.dp),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_close)) } }
    )
}

/** Identidade estável de uma pessoa, para apelidos e outras preferências (5). */
fun pertoIdentityOf(viewModel: ChatViewModel, peerOrConversation: String): String {
    val fp = viewModel.peerFingerprints.value[peerOrConversation]
        ?: runCatching {
            com.bitchat.android.services.ContactIdentityResolver.fingerprintFromContactConversationId(peerOrConversation)
        }.getOrNull()
        ?: runCatching {
            com.bitchat.android.services.ContactDirectory.resolve(peerOrConversation).meshPeerID
                ?.let { viewModel.peerFingerprints.value[it] }
        }.getOrNull()
    return (fp ?: peerOrConversation).lowercase()
}
