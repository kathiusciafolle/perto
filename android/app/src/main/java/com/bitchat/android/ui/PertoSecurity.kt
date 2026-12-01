package com.bitchat.android.ui

import android.app.Activity
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bitchat.android.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.MessageDigest
import java.security.SecureRandom

// ─────────────────────────────────────────────────────────────────────────────
// Segurança (29–34): esconder o texto das notificações, bloqueio com PIN ou digital,
// contato de emergência, SOS que se repete e PIN de pânico.
// ─────────────────────────────────────────────────────────────────────────────

/** Texto das notificações (29): sem as marquinhas do Perto e, se pedido, escondido. */
object PertoNotificationText {
    fun forNotification(context: Context, content: String): String {
        val p = context.getSharedPreferences("perto_settings", Context.MODE_PRIVATE)
        if (p.getBoolean(PertoLock.KEY_HIDE_NOTIF, false)) return context.getString(R.string.perto_notif_hidden)
        return PertoMessageCodec.preview(content)
            ?: PertoCodec.preview(content)
            ?: PertoMuralCodec.preview(content)
            ?: PertoFunCodec.preview(content)
            ?: content
    }
}

object PertoLock {
    private const val PREFS = "perto_settings"
    const val KEY_HIDE_NOTIF = "hide_notification_text"
    private const val KEY_PIN = "lock_pin_hash"
    private const val KEY_PANIC_PIN = "panic_pin_hash"
    private const val KEY_SALT = "lock_salt"
    private const val KEY_BIO = "lock_biometric"
    private const val KEY_EMERGENCY = "emergency_contact"
    private const val KEY_EMERGENCY_NAME = "emergency_contact_name"

    /** Depois de quanto tempo fora do app ele pede o PIN de novo. */
    const val RELOCK_AFTER_MILLIS = 30_000L

    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked
    private var backgroundAt = 0L
    private var started = false

    private fun p(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun salt(context: Context): String {
        val prefs = p(context)
        prefs.getString(KEY_SALT, null)?.let { return it }
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val s = bytes.joinToString("") { "%02x".format(it) }
        prefs.edit().putString(KEY_SALT, s).apply()
        return s
    }

    private fun hash(context: Context, pin: String): String =
        MessageDigest.getInstance("SHA-256").digest((salt(context) + ":" + pin).toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun hideNotificationText(context: Context) = p(context).getBoolean(KEY_HIDE_NOTIF, false)
    fun setHideNotificationText(context: Context, v: Boolean) = p(context).edit().putBoolean(KEY_HIDE_NOTIF, v).apply()

    fun isEnabled(context: Context) = p(context).getString(KEY_PIN, null) != null
    fun setPin(context: Context, pin: String?) {
        p(context).edit().apply {
            if (pin == null) { remove(KEY_PIN); remove(KEY_PANIC_PIN); remove(KEY_BIO) } else putString(KEY_PIN, hash(context, pin))
        }.apply()
    }

    fun hasPanicPin(context: Context) = p(context).getString(KEY_PANIC_PIN, null) != null
    fun setPanicPin(context: Context, pin: String?) {
        p(context).edit().apply { if (pin == null) remove(KEY_PANIC_PIN) else putString(KEY_PANIC_PIN, hash(context, pin)) }.apply()
    }

    fun biometricOn(context: Context) = p(context).getBoolean(KEY_BIO, false)
    fun setBiometric(context: Context, v: Boolean) = p(context).edit().putBoolean(KEY_BIO, v).apply()

    fun biometricAvailable(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val bm = context.getSystemService(BiometricManager::class.java) ?: return false
        return bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    enum class Result { Ok, Panic, Wrong }

    fun check(context: Context, pin: String): Result {
        val h = hash(context, pin)
        val prefs = p(context)
        return when (h) {
            prefs.getString(KEY_PIN, null) -> Result.Ok
            prefs.getString(KEY_PANIC_PIN, null) -> Result.Panic
            else -> Result.Wrong
        }
    }

    fun unlock() { _locked.value = false }

    /** Chamar quando o app abre ou volta do fundo. */
    fun onForeground(context: Context) {
        if (!isEnabled(context)) { _locked.value = false; started = true; return }
        val now = System.currentTimeMillis()
        if (!started || (backgroundAt > 0 && now - backgroundAt > RELOCK_AFTER_MILLIS)) _locked.value = true
        started = true
    }

    fun onBackground() { backgroundAt = System.currentTimeMillis() }

    // ── Contato de emergência (32) ───────────────────────────────────────────
    fun emergencyContact(context: Context): Pair<String, String>? {
        val prefs = p(context)
        val fp = prefs.getString(KEY_EMERGENCY, null) ?: return null
        return fp to prefs.getString(KEY_EMERGENCY_NAME, "").orEmpty()
    }

    fun setEmergencyContact(context: Context, fingerprint: String?, name: String?) {
        p(context).edit().apply {
            if (fingerprint == null) { remove(KEY_EMERGENCY); remove(KEY_EMERGENCY_NAME) }
            else { putString(KEY_EMERGENCY, fingerprint); putString(KEY_EMERGENCY_NAME, name.orEmpty()) }
        }.apply()
    }

    fun clearAll(context: Context) {
        p(context).edit().remove(KEY_PIN).remove(KEY_PANIC_PIN).remove(KEY_BIO)
            .remove(KEY_EMERGENCY).remove(KEY_EMERGENCY_NAME).remove(KEY_HIDE_NOTIF).apply()
        _locked.value = false
    }
}

/** Para onde mandar uma mensagem privada para um amigo pela identidade (fingerprint). */
fun pertoTargetForFingerprint(viewModel: ChatViewModel, fingerprint: String): String? {
    viewModel.connectedPeers.value.firstOrNull { pid ->
        viewModel.peerFingerprints.value[pid]?.equals(fingerprint, ignoreCase = true) == true
    }?.let { return it }
    return runCatching {
        com.bitchat.android.services.ContactIdentityResolver.contactConversationIdForFingerprint(fingerprint)
    }.getOrNull()
}

/**
 * Tela de bloqueio (30, 34). Abre como janela por cima de tudo (inclusive das conversas).
 * O PIN de pânico apaga tudo e o app abre normal, como se fosse a primeira vez.
 */
@Composable
fun PertoLockScreen(onPanic: () -> Unit) {
    val context = LocalContext.current
    val locked by PertoLock.locked.collectAsState()
    if (!locked) return
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val bioPrompt = stringResource(R.string.perto_lock_bio_title)
    val bioCancel = stringResource(R.string.perto_cancel)
    val canBio = remember { PertoLock.biometricOn(context) && PertoLock.biometricAvailable(context) }

    fun tryBiometric() {
        if (!canBio || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val activity = context as? Activity ?: return
        runCatching {
            BiometricPrompt.Builder(activity)
                .setTitle(bioPrompt)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK)
                .setNegativeButton(bioCancel, activity.mainExecutor) { _, _ -> }
                .build()
                .authenticate(CancellationSignal(), activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        PertoLock.unlock()
                    }
                })
        }
    }

    LaunchedEffect(Unit) { tryBiometric() }

    fun submit() {
        when (PertoLock.check(context, pin)) {
            PertoLock.Result.Ok -> { pin = ""; PertoLock.unlock() }
            PertoLock.Result.Panic -> { pin = ""; onPanic(); PertoLock.unlock() }
            PertoLock.Result.Wrong -> { wrong = true; pin = "" }
        }
    }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        BackHandler { (context as? Activity)?.moveTaskToBack(true) }
        Surface(Modifier.fillMaxSize(), color = Color(0xFF26215C)) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Outlined.Lock, null, tint = Color.White, modifier = Modifier.size(40.dp))
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.perto_lock_title), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(maxOf(4, pin.length)) { i ->
                        Box(
                            Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(if (i < pin.length) Color(0xFFEF9F27) else Color.White.copy(alpha = 0.3f))
                        )
                    }
                }
                if (wrong) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.perto_lock_wrong), color = Color(0xFFF0997B), fontSize = 13.sp)
                }
                Spacer(Modifier.height(24.dp))
                val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "bio", "0", "del")
                keys.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        row.forEach { k ->
                            Box(
                                Modifier
                                    .padding(vertical = 8.dp)
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .background(if (k == "bio" && !canBio) Color.Transparent else Color.White.copy(alpha = 0.10f))
                                    .clickable(enabled = k != "bio" || canBio) {
                                        wrong = false
                                        when (k) {
                                            "del" -> pin = pin.dropLast(1)
                                            "bio" -> tryBiometric()
                                            else -> if (pin.length < 8) pin += k
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                when (k) {
                                    "del" -> Icon(Icons.Outlined.Backspace, stringResource(R.string.perto_lock_delete), tint = Color.White)
                                    "bio" -> if (canBio) Icon(Icons.Outlined.Fingerprint, stringResource(R.string.perto_lock_bio_title), tint = Color.White)
                                    else -> Text(k, color = Color.White, fontSize = 26.sp)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    enabled = pin.length >= 4,
                    onClick = { submit() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF9F27), contentColor = Color(0xFF412402))
                ) { Text(stringResource(R.string.perto_lock_open), fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

/** Janela para criar um PIN (digitar duas vezes). */
@Composable
fun PertoPinSetupDialog(title: String, hint: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    val ok = a.length in 4..8 && a.all { it.isDigit() } && a == b
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(hint, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = a,
                    onValueChange = { a = it.filter(Char::isDigit).take(8) },
                    label = { Text(stringResource(R.string.perto_lock_pin)) },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword)
                )
                OutlinedTextField(
                    value = b,
                    onValueChange = { b = it.filter(Char::isDigit).take(8) },
                    label = { Text(stringResource(R.string.perto_lock_pin_again)) },
                    singleLine = true,
                    isError = b.isNotEmpty() && a != b,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword)
                )
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onSave(a) }) { Text(stringResource(R.string.perto_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.perto_cancel)) } }
    )
}

/** Faixa vermelha enquanto o SOS está se repetindo (33). */
@Composable
fun PertoSosBanner(text: String, nextInSeconds: Int, onStop: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color(0xFFE24B4A))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(R.string.perto_sos_active, text, nextInSeconds / 60, nextInSeconds % 60),
            color = Color.White,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onStop) { Text(stringResource(R.string.perto_sos_stop), color = Color.White, fontWeight = FontWeight.Bold) }
    }
}
