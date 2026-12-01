package com.bitchat.android.ui

import android.content.Context
import androidx.annotation.StringRes
import com.bitchat.android.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Perto: cor principal escolhida pela pessoa nas configurações. */
enum class PertoAccent(@StringRes val labelRes: Int) {
    Roxo(R.string.perto_color_purple),
    VerdeAgua(R.string.perto_color_teal),
    Coral(R.string.perto_color_coral),
    // Perto: cores novas (35). "Preto" deixa o fundo preto total no modo escuro (gasta menos bateria).
    Azul(R.string.perto_color_blue),
    Rosa(R.string.perto_color_pink),
    Preto(R.string.perto_color_black),
}

/** Papel de parede das conversas (39). */
enum class PertoWallpaper(@StringRes val labelRes: Int) {
    Nenhum(R.string.perto_wall_none),
    Pontos(R.string.perto_wall_dots),
    Ondas(R.string.perto_wall_waves),
    Degrade(R.string.perto_wall_gradient),
}

/** Perto: quando um amigo fixo foi visto no alcance pela última vez. */
data class PertoLastSeen(val fingerprint: String, val nickname: String, val atMillis: Long)

/**
 * Perto: preferências próprias do app (tema de cor, tempo do Mural, modo silencioso e
 * "visto por último" dos amigos fixos). Fica no próprio celular, nada é enviado pela rede.
 */
object PertoPrefs {
    private const val PREFS = "perto_settings"
    private const val LAST_SEEN_PREFS = "perto_last_seen"
    private const val KEY_ACCENT = "accent"
    private const val KEY_MURAL_HOURS = "mural_hours"
    private const val KEY_QUIET = "quiet_mode"

    /** Opções de tempo do Mural, em horas. 0 = mostrar tudo. */
    val muralHourOptions = listOf(1, 3, 6, 0)

    private val _accent = MutableStateFlow(PertoAccent.Roxo)
    val accent: StateFlow<PertoAccent> = _accent

    private val _muralHours = MutableStateFlow(0)
    val muralHours: StateFlow<Int> = _muralHours

    private val _quiet = MutableStateFlow(false)
    /** Modo silencioso: não vibra nem avisa quando amigos chegam (alertas urgentes continuam). */
    val quiet: StateFlow<Boolean> = _quiet

    private val _lastSeen = MutableStateFlow<Map<String, PertoLastSeen>>(emptyMap())
    val lastSeen: StateFlow<Map<String, PertoLastSeen>> = _lastSeen

    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _accent.value = runCatching { PertoAccent.valueOf(p.getString(KEY_ACCENT, null)!!) }
            .getOrDefault(PertoAccent.Roxo)
        _muralHours.value = p.getInt(KEY_MURAL_HOURS, 0)
        _autoUpdateCheck.value = p.getBoolean(KEY_AUTO_UPDATE, true)
        _compactList.value = p.getBoolean(KEY_COMPACT, false)
        _fontScale.value = p.getFloat(KEY_FONT_SCALE, 1.0f)
        _wallpaper.value = runCatching { PertoWallpaper.valueOf(p.getString(KEY_WALLPAPER, null)!!) }.getOrDefault(PertoWallpaper.Nenhum)
        _bubbleColors.value = p.getBoolean(KEY_BUBBLE_COLORS, false)
        _batterySaver.value = p.getBoolean(KEY_BATTERY_SAVER, false)
        if (_batterySaver.value) com.bitchat.android.mesh.PowerManager.setUserBatterySaver(context, true)
        _departureAlerts.value = p.getBoolean(KEY_DEPARTURE, true)
        _findSound.value = p.getBoolean(KEY_FIND_SOUND, true)
        _quiet.value = p.getBoolean(KEY_QUIET, false)
        val seen = context.applicationContext.getSharedPreferences(LAST_SEEN_PREFS, Context.MODE_PRIVATE)
        _lastSeen.value = seen.all.mapNotNull { (fp, v) ->
            val s = v as? String ?: return@mapNotNull null
            val at = s.substringBefore('|').toLongOrNull() ?: return@mapNotNull null
            fp to PertoLastSeen(fp, s.substringAfter('|', ""), at)
        }.toMap()
        loaded = true
    }

    fun setAccent(context: Context, accent: PertoAccent) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_ACCENT, accent.name).apply()
        _accent.value = accent
    }

    fun setMuralHours(context: Context, hours: Int) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_MURAL_HOURS, hours).apply()
        _muralHours.value = hours
    }

    fun muralLabel(hours: Int): String = if (hours == 0) "Sempre" else "${hours}h"

    // ── Perto e radar ────────────────────────────────────────────────────────
    private const val KEY_DEPARTURE = "departure_alerts"
    private const val KEY_FIND_SOUND = "find_sound"
    private val _departureAlerts = MutableStateFlow(true)
    /** Avisar quando um amigo fixo sai do alcance (22). */
    val departureAlerts: StateFlow<Boolean> = _departureAlerts
    private val _findSound = MutableStateFlow(true)
    /** Som de "quente ou frio" no Achar (23). */
    val findSound: StateFlow<Boolean> = _findSound

    fun setDepartureAlerts(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_DEPARTURE, value).apply()
        _departureAlerts.value = value
    }

    fun setFindSound(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_FIND_SOUND, value).apply()
        _findSound.value = value
    }

    // ── Praticidade ──────────────────────────────────────────────────────────
    private const val KEY_BATTERY_SAVER = "battery_saver"
    private const val KEY_TUTORIAL_SEEN = "tutorial_seen"
    private val _batterySaver = MutableStateFlow(false)
    /** Economia de bateria (49): procura pessoas com menos frequência. */
    val batterySaver: StateFlow<Boolean> = _batterySaver

    fun setBatterySaver(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_BATTERY_SAVER, value).apply()
        _batterySaver.value = value
        com.bitchat.android.mesh.PowerManager.setUserBatterySaver(context, value)
    }

    fun tutorialSeen(context: Context) = prefs(context).getBoolean(KEY_TUTORIAL_SEEN, false)
    fun setTutorialSeen(context: Context, value: Boolean) = prefs(context).edit().putBoolean(KEY_TUTORIAL_SEEN, value).apply()

    // ── Visual ───────────────────────────────────────────────────────────────
    private const val KEY_COMPACT = "compact_list"
    private val _compactList = MutableStateFlow(false)
    /** Lista de conversas em modo compacto (38). */
    val compactList: StateFlow<Boolean> = _compactList

    fun setCompactList(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_COMPACT, value).apply()
        _compactList.value = value
    }

    private const val KEY_FONT_SCALE = "font_scale"
    private const val KEY_WALLPAPER = "wallpaper"
    private const val KEY_BUBBLE_COLORS = "bubble_colors"
    /** Tamanhos de letra oferecidos (36). */
    val fontScaleOptions = listOf(0.9f, 1.0f, 1.15f, 1.3f)
    private val _fontScale = MutableStateFlow(1.0f)
    val fontScale: StateFlow<Float> = _fontScale
    private val _wallpaper = MutableStateFlow(PertoWallpaper.Nenhum)
    val wallpaper: StateFlow<PertoWallpaper> = _wallpaper
    private val _bubbleColors = MutableStateFlow(false)
    /** Cada amigo com a sua cor de balão (40). */
    val bubbleColors: StateFlow<Boolean> = _bubbleColors

    fun setFontScale(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_FONT_SCALE, value).apply()
        _fontScale.value = value
    }

    fun setWallpaper(context: Context, value: PertoWallpaper) {
        prefs(context).edit().putString(KEY_WALLPAPER, value.name).apply()
        _wallpaper.value = value
    }

    fun setBubbleColors(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_BUBBLE_COLORS, value).apply()
        _bubbleColors.value = value
    }

    // ── Atualizações ─────────────────────────────────────────────────────────
    private const val KEY_AUTO_UPDATE = "auto_update_check"
    private const val KEY_LAST_UPDATE_CHECK = "last_update_check"
    private const val KEY_SKIPPED_UPDATE = "skipped_update_version"

    private val _autoUpdateCheck = MutableStateFlow(true)
    /** Se o Perto procura versões novas sozinho quando abre (só com internet). */
    val autoUpdateCheck: StateFlow<Boolean> = _autoUpdateCheck

    fun setAutoUpdateCheck(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_UPDATE, enabled).apply()
        _autoUpdateCheck.value = enabled
    }

    fun lastUpdateCheck(context: Context): Long = prefs(context).getLong(KEY_LAST_UPDATE_CHECK, 0L)

    fun setLastUpdateCheck(context: Context, millis: Long) {
        prefs(context).edit().putLong(KEY_LAST_UPDATE_CHECK, millis).apply()
    }

    /** Versão que a pessoa mandou "deixar pra depois": o aviso automático não insiste nela. */
    fun skippedUpdate(context: Context): String? = prefs(context).getString(KEY_SKIPPED_UPDATE, null)

    fun setSkippedUpdate(context: Context, version: String?) {
        prefs(context).edit().putString(KEY_SKIPPED_UPDATE, version).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun setQuiet(context: Context, quiet: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_QUIET, quiet).apply()
        _quiet.value = quiet
    }

    /** Guarda que estes amigos fixos estão no alcance agora. */
    fun markSeen(context: Context, seen: List<Pair<String, String>>, now: Long = System.currentTimeMillis()) {
        if (seen.isEmpty()) return
        val edit = context.applicationContext.getSharedPreferences(LAST_SEEN_PREFS, Context.MODE_PRIVATE).edit()
        val updated = _lastSeen.value.toMutableMap()
        for ((fp, nick) in seen) {
            val name = nick.ifBlank { updated[fp]?.nickname.orEmpty() }
            updated[fp] = PertoLastSeen(fp, name, now)
            edit.putString(fp, "$now|$name")
        }
        edit.apply()
        _lastSeen.value = updated
    }

    /** Usado no "Apagar tudo": esquece também o visto por último. */
    fun clearLastSeen(context: Context) {
        context.applicationContext.getSharedPreferences(LAST_SEEN_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        _lastSeen.value = emptyMap()
    }
}
