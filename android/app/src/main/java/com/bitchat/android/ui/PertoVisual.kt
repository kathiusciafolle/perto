package com.bitchat.android.ui

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.bitchat.android.R

// ─────────────────────────────────────────────────────────────────────────────
// Visual (35–41): papel de parede das conversas e o widget da tela inicial.
// ─────────────────────────────────────────────────────────────────────────────

/** Desenha o papel de parede escolhido atrás das mensagens (39). */
@Composable
fun pertoWallpaperModifier(wallpaper: PertoWallpaper): Modifier {
    if (wallpaper == PertoWallpaper.Nenhum) return Modifier
    val c1 = MaterialTheme.colorScheme.primary
    val c2 = MaterialTheme.colorScheme.secondary
    return when (wallpaper) {
        PertoWallpaper.Pontos -> Modifier.drawBehind {
            val step = 26.dp.toPx()
            val r = 1.6.dp.toPx()
            var y = step / 2
            var row = 0
            while (y < size.height) {
                var x = if (row % 2 == 0) step / 2 else step
                while (x < size.width) {
                    drawCircle(c1.copy(alpha = 0.13f), radius = r, center = Offset(x, y))
                    x += step
                }
                y += step
                row++
            }
        }
        PertoWallpaper.Ondas -> Modifier.drawBehind {
            val gap = 34.dp.toPx()
            val amp = 7.dp.toPx()
            var y = gap
            while (y < size.height + gap) {
                val p = Path().apply {
                    moveTo(0f, y)
                    var x = 0f
                    while (x < size.width) {
                        quadraticTo(x + gap / 2, y - amp, x + gap, y)
                        quadraticTo(x + gap * 1.5f, y + amp, x + gap * 2, y)
                        x += gap * 2
                    }
                }
                drawPath(p, c1.copy(alpha = 0.10f), style = Stroke(width = 1.5.dp.toPx()))
                y += gap
            }
        }
        PertoWallpaper.Degrade -> Modifier.drawBehind {
            drawRect(Brush.verticalGradient(listOf(c1.copy(alpha = 0.10f), c2.copy(alpha = 0.10f))))
        }
        PertoWallpaper.Nenhum -> Modifier
    }
}

/**
 * Widget da tela inicial (41): mostra quantas pessoas com o Perto estão no alcance.
 * O app atualiza o número sempre que alguém chega ou sai.
 */
class PertoWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids)
    }

    companion object {
        private const val PREFS = "perto_widget"
        private const val KEY_COUNT = "count"
        private const val KEY_FRIENDS = "friends"

        /** Chamado pelo app quando a quantidade de pessoas por perto muda. */
        fun update(context: Context, peopleNearby: Int, friendsNearby: Int) {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (p.getInt(KEY_COUNT, -1) == peopleNearby && p.getInt(KEY_FRIENDS, -1) == friendsNearby) return
            p.edit().putInt(KEY_COUNT, peopleNearby).putInt(KEY_FRIENDS, friendsNearby).apply()
            val manager = AppWidgetManager.getInstance(context)
            val ids = runCatching {
                manager.getAppWidgetIds(ComponentName(context, PertoWidgetProvider::class.java))
            }.getOrNull() ?: return
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val count = p.getInt(KEY_COUNT, 0).coerceAtLeast(0)
            val friends = p.getInt(KEY_FRIENDS, 0).coerceAtLeast(0)
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val pending = launch?.let {
                android.app.PendingIntent.getActivity(
                    context, 7001, it,
                    android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
                )
            }
            for (id in ids) {
                val views = RemoteViews(context.packageName, R.layout.perto_widget)
                views.setTextViewText(R.id.perto_widget_count, count.toString())
                views.setTextViewText(
                    R.id.perto_widget_label,
                    context.resources.getQuantityString(R.plurals.perto_widget_people, count, count)
                )
                views.setTextViewText(
                    R.id.perto_widget_friends,
                    if (friends > 0) context.resources.getQuantityString(R.plurals.perto_widget_friends, friends, friends) else ""
                )
                pending?.let { views.setOnClickPendingIntent(R.id.perto_widget_root, it) }
                manager.updateAppWidget(id, views)
            }
        }
    }
}
