package com.bitchat.android.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitchat.android.R
import com.bitchat.android.model.BitchatMessage
import com.bitchat.android.model.BitchatMessageType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ─────────────────────────────────────────────────────────────────────────────
// Praticidade (46–50) e as configurações novas de todos os lotes.
// ─────────────────────────────────────────────────────────────────────────────

/** Tutorial de primeira vez (46). */
@Composable
fun PertoTutorialDialog(onDone: () -> Unit) {
    val pages = listOf(
        "📡" to (R.string.perto_tut_1_title to R.string.perto_tut_1_body),
        "📍" to (R.string.perto_tut_2_title to R.string.perto_tut_2_body),
        "⭐" to (R.string.perto_tut_3_title to R.string.perto_tut_3_body),
        "🚨" to (R.string.perto_tut_4_title to R.string.perto_tut_4_body),
    )
    var page by remember { mutableStateOf(0) }
    val (emoji, texts) = pages[page]
    AlertDialog(
        onDismissRequest = {},
        title = null,
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(emoji, fontSize = 54.sp)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(texts.first), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(texts.second), fontSize = 15.sp, textAlign = TextAlign.Center, lineHeight = 21.sp)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    pages.indices.forEach { i ->
                        Box(
                            Modifier
                                .size(if (i == page) 10.dp else 7.dp)
                                .clip(CircleShape)
                                .background(if (i == page) Color(0xFFEF9F27) else MaterialTheme.colorScheme.outline)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { if (page < pages.lastIndex) page++ else onDone() }) {
                Text(stringResource(if (page < pages.lastIndex) R.string.perto_tut_next else R.string.perto_tut_start))
            }
        },
        dismissButton = {
            if (page < pages.lastIndex) TextButton(onClick = onDone) { Text(stringResource(R.string.perto_tut_skip)) }
        }
    )
}

/** Estatísticas (47). */
@Composable
fun PertoStatsDialog(onDismiss: () -> Unit) {
    val rev by PertoLocal.revision.collectAsStateWithLifecycle()
    val met = remember(rev) { PertoLocal.peopleMet() }
    val today = remember(rev) { PertoLocal.encountersToday().size }
    val sent = remember(rev) { PertoLocal.messagesSent() }
    val received = remember(rev) { PertoLocal.messagesReceived() }
    val since = remember { SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(PertoLocal.firstUseMillis())) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perto_stats_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StatRow("👥", stringResource(R.string.perto_stats_met), met.toString())
                StatRow("📍", stringResource(R.string.perto_stats_today), today.toString())
                StatRow("📤", stringResource(R.string.perto_stats_sent), sent.toString())
                StatRow("📥", stringResource(R.string.perto_stats_received), received.toString())
                Text(stringResource(R.string.perto_stats_since, since), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_close)) } }
    )
}

@Composable
private fun StatRow(emoji: String, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(emoji, fontSize = 22.sp)
        Spacer(Modifier.width(10.dp))
        Text(label, modifier = Modifier.weight(1f))
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    }
}

// ── Backup (50) ──────────────────────────────────────────────────────────────

object PertoBackup {
    private fun msgToJson(m: BitchatMessage) = JSONObject()
        .put("id", m.id).put("sender", m.sender).put("content", m.content)
        .put("ts", m.timestamp.time).put("private", m.isPrivate)
        .put("recipient", m.recipientNickname ?: JSONObject.NULL)
        .put("senderPeerID", m.senderPeerID ?: JSONObject.NULL)

    private fun msgFromJson(o: JSONObject) = BitchatMessage(
        id = o.getString("id"),
        sender = o.getString("sender"),
        content = o.getString("content"),
        timestamp = Date(o.getLong("ts")),
        isPrivate = o.optBoolean("private"),
        recipientNickname = o.optString("recipient").takeIf { it.isNotBlank() && it != "null" },
        senderPeerID = o.optString("senderPeerID").takeIf { it.isNotBlank() && it != "null" },
    )

    /** Só mensagens de texto (fotos e áudios ficam de fora do arquivo). */
    fun export(mural: List<BitchatMessage>, privates: Map<String, List<BitchatMessage>>): String {
        val root = JSONObject().put("app", "Perto").put("version", 1).put("createdAt", System.currentTimeMillis())
        root.put("mural", JSONArray().apply { mural.filter { it.type == BitchatMessageType.Message }.forEach { put(msgToJson(it)) } })
        val priv = JSONObject()
        privates.forEach { (k, list) ->
            val texts = list.filter { it.type == BitchatMessageType.Message }
            if (texts.isNotEmpty()) priv.put(k, JSONArray().apply { texts.forEach { put(msgToJson(it)) } })
        }
        root.put("private", priv)
        return root.toString()
    }

    fun parse(json: String): Pair<List<BitchatMessage>, Map<String, List<BitchatMessage>>>? = runCatching {
        val root = JSONObject(json)
        if (root.optString("app") != "Perto") return null
        val mural = root.optJSONArray("mural")?.let { a -> (0 until a.length()).map { msgFromJson(a.getJSONObject(it)) } }.orEmpty()
        val privObj = root.optJSONObject("private")
        val priv = privObj?.keys()?.asSequence()?.associateWith { k ->
            val a = privObj.getJSONArray(k)
            (0 until a.length()).map { msgFromJson(a.getJSONObject(it)) }
        }.orEmpty()
        mural to priv
    }.getOrNull()
}

// ─────────────────────────────────────────────────────────────────────────────
// Configurações novas (entram na janela de Configurações do Perto)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun PertoMoreSettings(
    viewModel: ChatViewModel,
    sectionTitle: @Composable (String) -> Unit,
    action: @Composable (String, Boolean, () -> Unit) -> Unit,
    onCloseSettings: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val departure by PertoPrefs.departureAlerts.collectAsStateWithLifecycle()
    val compact by PertoPrefs.compactList.collectAsStateWithLifecycle()
    val fontScale by PertoPrefs.fontScale.collectAsStateWithLifecycle()
    val wallpaper by PertoPrefs.wallpaper.collectAsStateWithLifecycle()
    val bubbleColors by PertoPrefs.bubbleColors.collectAsStateWithLifecycle()
    val battery by PertoPrefs.batterySaver.collectAsStateWithLifecycle()
    var discreet by remember { mutableStateOf(PertoDiscreet.isOn(context)) }
    var hideNotif by remember { mutableStateOf(PertoLock.hideNotificationText(context)) }
    var lockOn by remember { mutableStateOf(PertoLock.isEnabled(context)) }
    var panicOn by remember { mutableStateOf(PertoLock.hasPanicPin(context)) }
    var bio by remember { mutableStateOf(PertoLock.biometricOn(context)) }
    var emergency by remember { mutableStateOf(PertoLock.emergencyContact(context)) }
    var dialog by remember { mutableStateOf<String?>(null) }
    val bioAvailable = remember { PertoLock.biometricAvailable(context) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val json = PertoBackup.export(viewModel.messages.value, viewModel.privateChats.value)
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) } != null }.getOrDefault(false)
            }
            Toast.makeText(context, context.getString(if (ok) R.string.perto_backup_saved else R.string.perto_backup_error), Toast.LENGTH_LONG).show()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val parsed = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
                    ?.let { PertoBackup.parse(it) }
            }
            if (parsed == null) {
                Toast.makeText(context, context.getString(R.string.perto_backup_error), Toast.LENGTH_LONG).show()
            } else {
                viewModel.importPertoBackup(parsed.first, parsed.second) { n ->
                    Toast.makeText(context, context.getString(R.string.perto_backup_restored, n), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // ── Perto e radar ──
    sectionTitle(stringResource(R.string.perto_settings_nearby))
    SwitchRow(stringResource(R.string.perto_departure), stringResource(R.string.perto_departure_hint), departure) {
        PertoPrefs.setDepartureAlerts(context, it)
    }
    SwitchRow(stringResource(R.string.perto_discreet), stringResource(R.string.perto_discreet_hint), discreet) {
        PertoDiscreet.set(context, viewModel, it); discreet = it
    }

    // ── Segurança ──
    sectionTitle(stringResource(R.string.perto_settings_privacy))
    SwitchRow(stringResource(R.string.perto_hide_notif), stringResource(R.string.perto_hide_notif_hint), hideNotif) {
        PertoLock.setHideNotificationText(context, it); hideNotif = it
    }
    SwitchRow(stringResource(R.string.perto_lock), stringResource(R.string.perto_lock_hint), lockOn) { on ->
        if (on) dialog = "pin" else { PertoLock.setPin(context, null); lockOn = false; panicOn = false; bio = false }
    }
    if (lockOn && bioAvailable) {
        SwitchRow(stringResource(R.string.perto_lock_bio), null, bio) { PertoLock.setBiometric(context, it); bio = it }
    }
    if (lockOn) {
        SwitchRow(stringResource(R.string.perto_panic_pin), stringResource(R.string.perto_panic_pin_hint), panicOn) { on ->
            if (on) dialog = "panic" else { PertoLock.setPanicPin(context, null); panicOn = false }
        }
    }
    action(
        emergency?.let { stringResource(R.string.perto_emergency_set, it.second.ifBlank { "?" }) }
            ?: stringResource(R.string.perto_emergency_choose),
        false
    ) { dialog = "emergency" }

    // ── Visual ──
    sectionTitle(stringResource(R.string.perto_settings_look))
    Text(stringResource(R.string.perto_font_size), fontSize = 13.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PertoPrefs.fontScaleOptions.forEach { s ->
            FilterChip(
                selected = s == fontScale,
                onClick = { PertoPrefs.setFontScale(context, s) },
                label = { Text("A", fontSize = (13 * s).sp) }
            )
        }
    }
    Text(stringResource(R.string.perto_wallpaper), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PertoWallpaper.entries.forEach { w ->
            FilterChip(selected = w == wallpaper, onClick = { PertoPrefs.setWallpaper(context, w) }, label = { Text(stringResource(w.labelRes), fontSize = 12.sp) })
        }
    }
    SwitchRow(stringResource(R.string.perto_bubble_colors), stringResource(R.string.perto_bubble_colors_hint), bubbleColors) {
        PertoPrefs.setBubbleColors(context, it)
        if (it) com.bitchat.android.ui.theme.ChatUiModeManager.set(context, com.bitchat.android.ui.theme.ChatUiMode.Bubbles)
    }
    SwitchRow(stringResource(R.string.perto_compact), null, compact) { PertoPrefs.setCompactList(context, it) }
    Text(stringResource(R.string.perto_widget_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

    // ── Praticidade ──
    sectionTitle(stringResource(R.string.perto_settings_practical))
    SwitchRow(stringResource(R.string.perto_battery), stringResource(R.string.perto_battery_hint), battery) { PertoPrefs.setBatterySaver(context, it) }
    action(stringResource(R.string.perto_stats_title), false) { dialog = "stats" }
    action(stringResource(R.string.perto_tut_again), false) { dialog = "tutorial" }
    action(stringResource(R.string.perto_backup_export), false) {
        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        exportLauncher.launch("perto-backup-$stamp.json")
    }
    action(stringResource(R.string.perto_backup_import), false) { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
    Text(stringResource(R.string.perto_backup_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

    when (dialog) {
        "pin" -> PertoPinSetupDialog(
            title = stringResource(R.string.perto_lock),
            hint = stringResource(R.string.perto_lock_setup_hint),
            onSave = { PertoLock.setPin(context, it); lockOn = true; dialog = null },
            onDismiss = { dialog = null }
        )
        "panic" -> PertoPinSetupDialog(
            title = stringResource(R.string.perto_panic_pin),
            hint = stringResource(R.string.perto_panic_pin_setup_hint),
            onSave = { pin ->
                if (PertoLock.check(context, pin) == PertoLock.Result.Ok) {
                    Toast.makeText(context, context.getString(R.string.perto_panic_pin_same), Toast.LENGTH_LONG).show()
                } else {
                    PertoLock.setPanicPin(context, pin); panicOn = true; dialog = null
                }
            },
            onDismiss = { dialog = null }
        )
        "emergency" -> EmergencyContactDialog(
            onPick = { fp, name -> PertoLock.setEmergencyContact(context, fp, name); emergency = fp?.let { it to name.orEmpty() }; dialog = null },
            onDismiss = { dialog = null }
        )
        "stats" -> PertoStatsDialog(onDismiss = { dialog = null })
        "tutorial" -> PertoTutorialDialog(onDone = { dialog = null })
    }
}

@Composable
private fun SwitchRow(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (hint != null) Text(hint, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Escolher o contato de emergência entre os amigos fixos (32). */
@Composable
private fun EmergencyContactDialog(onPick: (String?, String?) -> Unit, onDismiss: () -> Unit) {
    val lastSeen by PertoPrefs.lastSeen.collectAsStateWithLifecycle()
    val friends = remember(lastSeen) {
        lastSeen.values.map { it.fingerprint to (PertoLocal.alias(it.fingerprint) ?: it.nickname.ifBlank { it.fingerprint.take(8) }) }
            .sortedBy { it.second.lowercase() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.perto_emergency_title)) },
        text = {
            Column {
                Text(stringResource(R.string.perto_emergency_hint), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                if (friends.isEmpty()) {
                    Text(stringResource(R.string.perto_emergency_empty), fontSize = 13.sp)
                }
                friends.forEach { (fp, name) ->
                    Text(
                        "⭐ $name",
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onPick(fp, name) }
                            .padding(vertical = 10.dp, horizontal = 4.dp)
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(null, null) }) { Text(stringResource(R.string.perto_emergency_remove)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_close)) } }
    )
}
