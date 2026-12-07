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

    /** Couleur des notifications (pastille de l'icône) : caramel, assorti aux thèmes Noir et Beige. */
    private const val ACCENT = 0xFFA47B4F.toInt()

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

    /** Seul point d'affichage des notifications : autorisation vérifiée, refus d'Android sans plantage. */
    @android.annotation.SuppressLint("MissingPermission")
    fun post(ctx: Context, id: Int, n: Notification) {
        if (!canPost(ctx)) return
        try { NotificationManagerCompat.from(ctx).notify(id, n) } catch (_: SecurityException) { }
    }

    private fun openApp(ctx: Context, tab: String) = PendingIntent.getActivity(
        ctx, tab.hashCode(),
        Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, tab)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun hhmm(t: Long) = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(t))

    /** Prochain passage estimé (null si inconnu) : noté à la programmation, sinon dernier passage + intervalle. */
    fun nextRun(prefs: Prefs, now: Long = System.currentTimeMillis()): Long? = when {
        prefs.nextRunAt > now -> prefs.nextRunAt
        prefs.lastRunAt > 0 && prefs.lastRunAt + prefs.intervalMinutes * 60_000L > now -> prefs.lastRunAt + prefs.intervalMinutes * 60_000L
        else -> null
    }

    /** Raretés, en teintes moyennes lisibles sur un volet de notifications clair comme sombre. */
    private val RING_COLORS = mapOf(
        "C" to 0xFF5CCB98.toInt(), "PC" to 0xFF6FA3E0.toInt(), "R" to 0xFFA07FE6.toInt(),
        "SR" to 0xFFE05A92.toInt(), "UR" to 0xFFF28A1E.toInt(), "L" to 0xFFF2C300.toInt(),
    )

    /**
     * Anneau des cartes du jour, un arc par rareté (proportionnel, avec un minimum pour qu'une
     * Légendaire parmi beaucoup de communes reste visible). Gris si aucune carte.
     */
    fun rarityRing(counts: Map<String, Int>, size: Int = 192): android.graphics.Bitmap {
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val stroke = size * 0.15f
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE; strokeWidth = stroke; strokeCap = android.graphics.Paint.Cap.BUTT
        }
        val pad = stroke / 2 + size * 0.06f
        val oval = android.graphics.RectF(pad, pad, size - pad, size - pad)
        val parts = History.RARITY_ORDER.filter { (counts[it] ?: 0) > 0 }
        val total = parts.sumOf { counts[it] ?: 0 }
        if (total == 0) {
            paint.color = 0x669E9E9E
            c.drawArc(oval, 0f, 360f, false, paint)
            return bmp
        }
        val gap = if (parts.size > 1) 6f else 0f
        val minSweep = 16f
        val free = (360f - parts.size * (gap + minSweep)).coerceAtLeast(0f)
        var start = -90f
        for (r in parts) {
            val sweep = minSweep + free * (counts[r] ?: 0) / total
            paint.color = RING_COLORS[r] ?: 0xFF9E9E9E.toInt()
            c.drawArc(oval, start + gap / 2, sweep, false, paint)
            start += sweep + gap
        }
        return bmp
    }

    /** Nombre de cartes du jour par rareté. */
    private fun todayCounts(today: List<Entry>) =
        History.RARITY_ORDER.associateWith { r -> today.sumOf { e -> e.cards.count { it.rarity == r } } }

    /**
     * Notification permanente : notification Android ordinaire, deux lignes (paquets du jour, prochain
     * passage), sans boutons ; la couleur vient de l'anneau des raretés du jour.
     */
    fun showStatus(ctx: Context) {
        val prefs = Prefs(ctx)
        if (!prefs.autoEnabled || !prefs.notifStatus) { cancelStatus(ctx); return }
        if (!canPost(ctx)) return
        channels(ctx)
        val startOfDay = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val today = History.all(ctx).filter { it.time >= startOfDay }
        val packs = today.sumOf { it.opened }
        val next = nextRun(prefs)
        val n = NotificationCompat.Builder(ctx, CH_STATUS)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(ACCENT)
            .setLargeIcon(rarityRing(todayCounts(today)))
            .setContentTitle("$packs paquet${if (packs > 1) "s" else ""} aujourd'hui")
            .setContentText("Prochain passage ${next?.let { "à " + hhmm(it) } ?: "bientôt"}")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSilent(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .setContentIntent(openApp(ctx, MainActivity.TAB_AUTO))
            .build()
        post(ctx, ID_STATUS, n)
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
        post(ctx, ID_RESULT, n)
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
        post(ctx, ID_RARE + (System.currentTimeMillis() / 1000 % 100000).toInt() * 10, n)
    }
}
