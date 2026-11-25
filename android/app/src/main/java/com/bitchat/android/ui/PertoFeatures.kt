package com.bitchat.android.ui

import android.content.Context
import android.content.SharedPreferences
import com.bitchat.android.model.BitchatMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

// ─────────────────────────────────────────────────────────────────────────────
// Perto: recursos de conversa que viajam como texto comum.
//
// Como as reações e enquetes, nada aqui muda o protocolo do bitchat: cada recurso é uma
// mensagem de texto com uma marquinha no fim ([q:…], [e:…], [fw] …). O Perto entende a
// marquinha e mostra do jeito certo; quem usa o bitchat original lê um texto normal.
// ─────────────────────────────────────────────────────────────────────────────

object PertoCodec {
    private const val KEY = "[0-9a-f]{6}"

    private fun oneLine(s: String, max: Int = 40): String {
        val flat = s.replace('\n', ' ').replace('”', '"').trim()
        return if (flat.length > max) flat.take(max) + "…" else flat
    }

    // ── Responder citando (1) ────────────────────────────────────────────────
    private val replyRegex = Regex("""^↪ (.+?): “(.*?)” \[q:($KEY)]\n(.+)$""", RegexOption.DOT_MATCHES_ALL)

    data class Reply(val sender: String, val snippet: String, val key: String, val body: String)

    fun reply(target: BitchatMessage, targetContent: String, body: String): String =
        "↪ ${oneLine(target.sender, 24)}: “${oneLine(displayText(targetContent))}” [q:${PertoMessageCodec.keyOf(targetContent)}]\n$body"

    fun parseReply(content: String): Reply? = replyRegex.matchEntire(content)?.let {
        Reply(it.groupValues[1], it.groupValues[2], it.groupValues[3], it.groupValues[4])
    }

    // ── Editar (13) ──────────────────────────────────────────────────────────
    private val editRegex = Regex("""^✏️ (.+) \[e:($KEY)]$""", RegexOption.DOT_MATCHES_ALL)

    data class Edit(val key: String, val body: String)

    /** [originalContent] é o texto original (sem edições) da mensagem que está sendo editada. */
    fun edit(originalContent: String, newBody: String): String =
        "✏️ ${newBody.trim()} [e:${PertoMessageCodec.keyOf(originalContent)}]"

    fun parseEdit(content: String): Edit? = editRegex.matchEntire(content.trim())?.let {
        Edit(it.groupValues[2], it.groupValues[1])
    }

    // ── Encaminhar (2) ───────────────────────────────────────────────────────
    private val forwardRegex = Regex("""^⤴️ (.+?):\n(.*) \[fw]$""", RegexOption.DOT_MATCHES_ALL)

    data class Forward(val from: String, val body: String)

    fun forward(originalSender: String, body: String): String = "⤴️ ${oneLine(originalSender, 24)}:\n${displayText(body)} [fw]"

    fun parseForward(content: String): Forward? = forwardRegex.matchEntire(content.trim())?.let {
        Forward(it.groupValues[1], it.groupValues[2])
    }

    /** O texto que a pessoa escreveu, sem as marquinhas de resposta ou encaminhamento. */
    fun displayText(content: String): String =
        parseReply(content)?.body
            ?: parseForward(content)?.body
            ?: parseEdit(content)?.body
            ?: content

    /** Mensagens que só servem para mudar outras (não aparecem sozinhas). */
    fun isHidden(content: String): Boolean = parseEdit(content) != null

    /** Texto curto para a lista de conversas. */
    fun preview(content: String): String? {
        parseReply(content)?.let { return it.body.replace('\n', ' ') }
        parseForward(content)?.let { return "⤴️ " + it.body.replace('\n', ' ') }
        if (parseEdit(content) != null) return "✏️"
        return null
    }
}

/** Uma mensagem guardada nas "Mensagens salvas" (8). */
data class PertoSavedMessage(
    val id: String,
    val sender: String,
    val text: String,
    val atMillis: Long,
    val where: String,
)

/** Mensagem fixada no topo de uma conversa (9). */
data class PertoPinnedMessage(val id: String, val sender: String, val text: String)

/**
 * Perto: coisas que ficam só neste celular — mensagens apagadas para mim, salvas, fixadas,
 * tempo para sumir, apelidos, conversas arquivadas e rascunhos do Mural. Nada disso vai pela rede.
 */
object PertoLocal {
    private const val PREFS = "perto_local"
    private const val K_DELETED = "deleted_ids"
    private const val K_SAVED = "saved_messages"
    private const val K_PINNED = "pinned_messages"
    private const val K_DISAPPEAR = "disappear_hours"
    private const val K_ALIASES = "aliases"
    private const val K_ARCHIVED = "archived"
    private const val K_DRAFTS = "drafts"

    /** Opções de "mensagens somem", em horas. 0 = nunca. */
    val disappearOptions = listOf(0, 1, 24, 24 * 7)

    private val _revision = MutableStateFlow(0L)
    /** Muda sempre que algo daqui muda, para as telas se redesenharem. */
    val revision: StateFlow<Long> = _revision

    @Volatile private var prefs: SharedPreferences? = null

    private var deleted: Set<String> = emptySet()
    private var saved: List<PertoSavedMessage> = emptyList()
    private var pinned: Map<String, PertoPinnedMessage> = emptyMap()
    private var disappear: Map<String, Int> = emptyMap()
    private var aliases: Map<String, String> = emptyMap()
    private var archived: Set<String> = emptySet()
    private var drafts: Map<String, String> = emptyMap()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        deleted = p.getStringSet(K_DELETED, emptySet()).orEmpty().toSet()
        archived = p.getStringSet(K_ARCHIVED, emptySet()).orEmpty().toSet()
        saved = runCatching {
            val arr = JSONArray(p.getString(K_SAVED, "[]"))
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                PertoSavedMessage(o.getString("id"), o.optString("sender"), o.optString("text"), o.optLong("at"), o.optString("where"))
            }
        }.getOrDefault(emptyList())
        pinned = readMap(p, K_PINNED).mapNotNull { (k, v) ->
            runCatching {
                val o = JSONObject(v)
                k to PertoPinnedMessage(o.getString("id"), o.optString("sender"), o.optString("text"))
            }.getOrNull()
        }.toMap()
        disappear = readMap(p, K_DISAPPEAR).mapNotNull { (k, v) -> v.toIntOrNull()?.let { k to it } }.toMap()
        aliases = readMap(p, K_ALIASES)
        drafts = readMap(p, K_DRAFTS)
        prefs = p
        bump()
    }

    private fun readMap(p: SharedPreferences, key: String): Map<String, String> = runCatching {
        val o = JSONObject(p.getString(key, "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }
    }.getOrDefault(emptyMap())

    private fun writeMap(key: String, map: Map<String, String>) {
        prefs?.edit()?.putString(key, JSONObject(map).toString())?.apply()
    }

    private fun bump() { _revision.value = _revision.value + 1 }

    // ── Apagar só para mim (11) ──────────────────────────────────────────────
    fun isDeleted(id: String) = id in deleted
    fun deletedIds(): Set<String> = deleted
    fun deleteForMe(id: String) {
        deleted = deleted + id
        prefs?.edit()?.putStringSet(K_DELETED, deleted)?.apply()
        bump()
    }

    // ── Mensagens salvas (8) ─────────────────────────────────────────────────
    fun saved(): List<PertoSavedMessage> = saved
    fun isSaved(id: String) = saved.any { it.id == id }
    fun toggleSaved(m: BitchatMessage, text: String, where: String) {
        saved = if (isSaved(m.id)) saved.filterNot { it.id == m.id }
        else saved + PertoSavedMessage(m.id, m.sender, text, m.timestamp.time, where)
        val arr = JSONArray()
        saved.forEach {
            arr.put(JSONObject().put("id", it.id).put("sender", it.sender).put("text", it.text).put("at", it.atMillis).put("where", it.where))
        }
        prefs?.edit()?.putString(K_SAVED, arr.toString())?.apply()
        bump()
    }

    // ── Fixar mensagem (9) ───────────────────────────────────────────────────
    fun pinnedIn(conversation: String): PertoPinnedMessage? = pinned[conversation]
    fun setPinned(conversation: String, msg: PertoPinnedMessage?) {
        pinned = if (msg == null) pinned - conversation else pinned + (conversation to msg)
        writeMap(K_PINNED, pinned.mapValues { (_, v) -> JSONObject().put("id", v.id).put("sender", v.sender).put("text", v.text).toString() })
        bump()
    }

    // ── Mensagens que somem (12) ─────────────────────────────────────────────
    fun disappearHours(conversation: String): Int = disappear[conversation] ?: 0
    fun setDisappearHours(conversation: String, hours: Int) {
        disappear = if (hours <= 0) disappear - conversation else disappear + (conversation to hours)
        writeMap(K_DISAPPEAR, disappear.mapValues { it.value.toString() })
        bump()
    }

    // ── Apelidos (5) ─────────────────────────────────────────────────────────
    fun alias(identity: String?): String? = identity?.let { aliases[it.lowercase()] }?.takeIf { it.isNotBlank() }
    fun setAlias(identity: String, alias: String?) {
        val k = identity.lowercase()
        aliases = if (alias.isNullOrBlank()) aliases - k else aliases + (k to alias.trim().take(30))
        writeMap(K_ALIASES, aliases)
        bump()
    }

    // ── Arquivar conversas (10) ──────────────────────────────────────────────
    fun isArchived(key: String) = key.lowercase() in archived
    fun setArchived(key: String, value: Boolean) {
        val k = key.lowercase()
        archived = if (value) archived + k else archived - k
        prefs?.edit()?.putStringSet(K_ARCHIVED, archived)?.apply()
        bump()
    }

    // ── Rascunhos fora das conversas privadas (6) ────────────────────────────
    fun draft(conversation: String): String = drafts[conversation].orEmpty()
    fun setDraft(conversation: String, text: String) {
        if (drafts[conversation].orEmpty() == text) return
        drafts = if (text.isEmpty()) drafts - conversation else drafts + (conversation to text)
        writeMap(K_DRAFTS, drafts)
    }

    // ── Lembretes de encontro e perguntas publicadas (17, 18, 27) ────────────
    private const val K_REMIND_ON = "reminders_on"
    private const val K_REMIND_OFF = "reminders_off"
    private const val K_PUBLISHED = "published_questions"

    private fun set(key: String): Set<String> = prefs?.getStringSet(key, emptySet()).orEmpty()
    private fun put(key: String, value: Set<String>) {
        prefs?.edit()?.putStringSet(key, value.toSet())?.apply()
        bump()
    }

    fun isReminderOn(id: String) = id in set(K_REMIND_ON)
    /** A pessoa desligou o lembrete automático deste encontro. */
    fun isReminderOff(id: String) = id in set(K_REMIND_OFF)
    fun setReminder(id: String, on: Boolean) {
        put(K_REMIND_ON, if (on) set(K_REMIND_ON) + id else set(K_REMIND_ON) - id)
        put(K_REMIND_OFF, if (on) set(K_REMIND_OFF) - id else set(K_REMIND_OFF) + id)
    }

    fun isPublished(id: String) = id in set(K_PUBLISHED)
    fun setPublished(id: String) = put(K_PUBLISHED, set(K_PUBLISHED) + id)

    // ── Quem esteve perto hoje (25) e estatísticas (47) ──────────────────────
    private const val K_ENCOUNTERS = "encounters_today"
    private const val K_ENCOUNTER_DAY = "encounters_day"
    private const val K_MET = "people_met"
    private const val K_SENT = "count_sent"
    private const val K_RECEIVED = "count_received"
    private const val K_FIRST_USE = "first_use"

    data class Encounter(val key: String, val nickname: String, val firstMillis: Long, val lastMillis: Long)

    private fun today(): String = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())

    fun encountersToday(): List<Encounter> {
        val p = prefs ?: return emptyList()
        if (p.getString(K_ENCOUNTER_DAY, "") != today()) return emptyList()
        return readMap(p, K_ENCOUNTERS).mapNotNull { (k, v) ->
            val parts = v.split('|', limit = 3)
            if (parts.size < 3) null else Encounter(k, parts[2], parts[0].toLongOrNull() ?: 0, parts[1].toLongOrNull() ?: 0)
        }.sortedByDescending { it.lastMillis }
    }

    /** Anota quem está no alcance agora: [seen] = (identidade, apelido). */
    fun recordEncounters(seen: List<Pair<String, String>>, now: Long = System.currentTimeMillis()) {
        val p = prefs ?: return
        if (seen.isEmpty()) return
        val day = today()
        val current = if (p.getString(K_ENCOUNTER_DAY, "") == day) readMap(p, K_ENCOUNTERS).toMutableMap() else mutableMapOf()
        for ((key, nick) in seen) {
            val first = current[key]?.substringBefore('|')?.toLongOrNull() ?: now
            current[key] = "$first|$now|${nick.ifBlank { current[key]?.split('|', limit = 3)?.getOrNull(2).orEmpty() }}"
        }
        val met = p.getStringSet(K_MET, emptySet()).orEmpty() + seen.map { it.first }
        p.edit()
            .putString(K_ENCOUNTER_DAY, day)
            .putString(K_ENCOUNTERS, JSONObject(current as Map<*, *>).toString())
            .putStringSet(K_MET, met)
            .apply()
        bump()
    }

    fun peopleMet(): Int = prefs?.getStringSet(K_MET, emptySet())?.size ?: 0
    fun messagesSent(): Long = prefs?.getLong(K_SENT, 0) ?: 0
    fun messagesReceived(): Long = prefs?.getLong(K_RECEIVED, 0) ?: 0
    fun firstUseMillis(): Long {
        val p = prefs ?: return System.currentTimeMillis()
        val v = p.getLong(K_FIRST_USE, 0)
        if (v > 0) return v
        val now = System.currentTimeMillis()
        p.edit().putLong(K_FIRST_USE, now).apply()
        return now
    }

    fun countMessages(sent: Int, received: Int) {
        val p = prefs ?: return
        if (sent == 0 && received == 0) return
        p.edit()
            .putLong(K_SENT, p.getLong(K_SENT, 0) + sent)
            .putLong(K_RECEIVED, p.getLong(K_RECEIVED, 0) + received)
            .apply()
    }

    // ── Mandar quando chegar (48) ────────────────────────────────────────────
    private const val K_QUEUE = "send_on_arrival"

    data class Queued(val id: String, val fingerprint: String, val name: String, val text: String, val atMillis: Long)

    fun queued(): List<Queued> = runCatching {
        val arr = JSONArray(prefs?.getString(K_QUEUE, "[]") ?: "[]")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Queued(o.getString("id"), o.getString("fp"), o.optString("name"), o.getString("text"), o.optLong("at"))
        }
    }.getOrDefault(emptyList())

    fun queuedFor(fingerprint: String) = queued().filter { it.fingerprint.equals(fingerprint, ignoreCase = true) }

    private fun writeQueue(list: List<Queued>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("fp", it.fingerprint).put("name", it.name).put("text", it.text).put("at", it.atMillis)) }
        prefs?.edit()?.putString(K_QUEUE, arr.toString())?.apply()
        bump()
    }

    fun enqueue(fingerprint: String, name: String, text: String) {
        writeQueue(queued() + Queued(java.util.UUID.randomUUID().toString(), fingerprint.lowercase(), name, text, System.currentTimeMillis()))
    }

    fun removeQueued(id: String) = writeQueue(queued().filterNot { it.id == id })

    /** Usado no "Apagar tudo". */
    fun clearAll(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        deleted = emptySet(); saved = emptyList(); pinned = emptyMap(); disappear = emptyMap()
        aliases = emptyMap(); archived = emptySet(); drafts = emptyMap()
        bump()
    }
}
