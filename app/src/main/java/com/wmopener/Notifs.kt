package com.wmopener

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Notifs {
    const val CH_STATUS = "status"   // permanente tant que l'auto est actif
    const val CH_RUN = "run"         // pendant une ouverture (service de premier plan)
    const val CH_RESULT = "result"   // paquets ouverts, session expirée
    const val CH_RARE = "rare"       // carte UR ou L obtenue (sonore)

    const val ID_STATUS = 1
    const val ID_RUN = 2
    private const val ID_RESULT = 3
    private const val ID_RARE = 4

    private const val ACCENT = 0xFF34D399.toInt()

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_STATUS, "Mode automatique actif", NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) },
            NotificationChannel(CH_RUN, "Ouverture en cours", NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) },
            NotificationChannel(CH_RESULT, "Paquets ouverts", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CH_RARE, "Carte UR ou L", NotificationManager.IMPORTANCE_HIGH),
        ))
    }

    private fun canPost(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openApp(ctx: Context, tab: String) = PendingIntent.getActivity(
        ctx, tab.hashCode(),
        Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, tab)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun hhmm(t: Long) = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(t))

    /** Notification permanente : affichée tant que le mode automatique est actif. */
    fun showStatus(ctx: Context) {
        val prefs = Prefs(ctx)
        if (!prefs.autoEnabled || !prefs.notifStatus) { cancelStatus(ctx); return }
        if (!canPost(ctx)) return
        channels(ctx)
        val last = if (prefs.lastRunAt > 0) "Dernier passage ${hhmm(prefs.lastRunAt)} · ${prefs.lastRunSummary}" else "Premier passage à venir"
        val n = NotificationCompat.Builder(ctx, CH_STATUS)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(ACCENT)
            .setContentTitle("Ouverture auto · toutes les ${prefs.intervalMinutes} min")
            .setContentText(last)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSilent(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .setContentIntent(openApp(ctx, MainActivity.TAB_AUTO))
            .build()
        NotificationManagerCompat.from(ctx).notify(ID_STATUS, n)
    }

    fun cancelStatus(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(ID_STATUS)

    /** Notification du service de premier plan, non effaçable pendant l'ouverture. */
    fun running(ctx: Context, opened: Int): Notification {
        channels(ctx)
        return NotificationCompat.Builder(ctx, CH_RUN)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(ACCENT)
            .setContentTitle("Ouverture des paquets…")
            .setContentText(if (opened == 0) "Chargement de la page" else "$opened ouvert${if (opened > 1) "s" else ""} pour l'instant")
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setContentIntent(openApp(ctx, MainActivity.TAB_AUTO))
            .build()
    }

    fun result(ctx: Context, title: String, text: String) {
        if (!canPost(ctx) || !Prefs(ctx).notifResult) return
        channels(ctx)
        val n = NotificationCompat.Builder(ctx, CH_RESULT)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(ACCENT)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(ctx, MainActivity.TAB_HISTORY))
            .setSilent(true)          // ni son ni vibration : l'appli travaille en silence
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(ID_RESULT, n)
    }

    /** Alerte carte UR ou L : notification sonore (contrairement aux autres), indépendante de « Résultats ». */
    fun rare(ctx: Context, cards: List<Card>) {
        if (!canPost(ctx)) return
        channels(ctx)
        val hasL = cards.any { it.rarity == "L" }
        val title = when {
            cards.size > 1 -> "${cards.size} cartes rares !"
            hasL -> "Carte Légendaire !"
            else -> "Carte Ultra Rare !"
        }
        val text = cards.joinToString(" · ") { "${it.rarity} ${it.name}" }
        val n = NotificationCompat.Builder(ctx, CH_RARE)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(if (hasL) 0xFFFFE144.toInt() else 0xFFFA9931.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(Notification.CATEGORY_EVENT)
            .setContentIntent(openApp(ctx, MainActivity.TAB_HISTORY))
            .setAutoCancel(true)
            .build()
        // Identifiant propre à chaque alerte : deux alertes rapprochées restent visibles toutes les deux.
        NotificationManagerCompat.from(ctx).notify(ID_RARE + (System.currentTimeMillis() / 1000 % 100000).toInt() * 10, n)
    }
}
