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
    const val ID_MARKET = 5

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

    private fun every(min: Long) = when {
        min % 60 == 0L -> "${min / 60} h"
        else -> "$min min"
    }

    /** Prochain passage estimé (null si inconnu) : noté à la programmation, sinon dernier passage + intervalle. */
    fun nextRun(prefs: Prefs, now: Long = System.currentTimeMillis()): Long? = when {
        prefs.nextRunAt > now -> prefs.nextRunAt
        prefs.lastRunAt > 0 && prefs.lastRunAt + prefs.intervalMinutes * 60_000L > now -> prefs.lastRunAt + prefs.intervalMinutes * 60_000L
        else -> null
    }

    private fun bold(label: String, rest: String): CharSequence = android.text.SpannableStringBuilder().apply {
        append(label, android.text.style.StyleSpan(android.graphics.Typeface.BOLD), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        append("  ").append(rest)
    }

    /** Bouton d'action de la notification permanente (« Ouvrir maintenant », « Pause »). */
    private fun action(ctx: Context, act: String, title: String) = NotificationCompat.Action.Builder(
        0, title,
        PendingIntent.getBroadcast(ctx, act.hashCode(),
            Intent(ctx, NotifActions::class.java).setAction(act),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    ).build()

    /**
     * Notification permanente, tant que le mode automatique est actif. Repliée : prochain passage et
     * paquets du jour. Dépliée : dernier passage, prochain passage, bilan du jour par rareté. Boutons
     * « Ouvrir maintenant » et « Pause ».
     */
    fun showStatus(ctx: Context) {
        val prefs = Prefs(ctx)
        if (!prefs.autoEnabled || !prefs.notifStatus) { cancelStatus(ctx); return }
        if (!canPost(ctx)) return
        channels(ctx)
        val now = System.currentTimeMillis()
        val startOfDay = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val today = History.all(ctx).filter { it.time >= startOfDay }
        val packs = today.sumOf { it.opened }
        val cards = today.sumOf { it.cards.size }
        // Raretés du jour à partir de R, de la plus haute à la plus basse : « 1 UR · 2 SR · 4 R ».
        val rarities = listOf("L", "UR", "SR", "R").mapNotNull { r ->
            today.sumOf { e -> e.cards.count { it.rarity == r } }.takeIf { it > 0 }?.let { "$it $r" }
        }.joinToString(" · ")
        val next = nextRun(prefs, now)
        val nextText = next?.let { "≈ ${hhmm(it)}" } ?: "dès que possible"
        val packsText = "$packs paquet${if (packs > 1) "s" else ""} aujourd'hui"

        // Résumé court du dernier passage : « 2 paquets, 10 cartes » (le texte complet est trop long pour une ligne).
        val last = prefs.lastRunSummary.replace(Regex(" (ouverts?|détectées?)"), "").trim().removeSuffix(".")
        val style = NotificationCompat.InboxStyle()
            .addLine(bold("Prochain", nextText))
            .addLine(bold("Dernier", if (prefs.lastRunAt > 0) "${hhmm(prefs.lastRunAt)} · $last" else "aucun pour l'instant"))
            .addLine(bold("Aujourd'hui", packsText.removeSuffix(" aujourd'hui") + if (cards > 0) " · $cards carte${if (cards > 1) "s" else ""}" else ""))
        if (rarities.isNotEmpty()) style.addLine(bold("Raretés", rarities))
        val n = NotificationCompat.Builder(ctx, CH_STATUS)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(ACCENT)
            .setContentTitle("Ouverture auto · toutes les ${every(prefs.intervalMinutes)}")
            .setContentText("Prochain passage $nextText · $packsText")
            .setStyle(style)
            .addAction(action(ctx, NotifActions.RUN, "Ouvrir maintenant"))
            .addAction(action(ctx, NotifActions.PAUSE, "Pause"))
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

    /** Relevé des prix en cours : barre de progression (cartes lues / cartes à lire). */
    fun market(ctx: Context, done: Int, total: Int, retry: Boolean): Notification {
        channels(ctx)
        return NotificationCompat.Builder(ctx, CH_RUN)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(ACCENT)
            .setContentTitle(if (retry) "Relevé des prix · 2e essai" else "Relevé des prix")
            .setShowWhen(false)
            .setContentText(if (total <= 0) "Chargement de la Collection" else "$done / $total carte${if (total > 1) "s" else ""}")
            .setProgress(total.coerceAtLeast(0), done.coerceIn(0, total.coerceAtLeast(0)), total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setContentIntent(openApp(ctx, MainActivity.TAB_HISTORY))
            .build()
    }

    fun cancelMarket(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(ID_MARKET)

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
