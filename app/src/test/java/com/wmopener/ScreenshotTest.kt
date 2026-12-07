package com.wmopener

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Génère des captures de l'interface (./gradlew recordRoborazziDebug).
 * Les données d'historique sont fictives et servent uniquement au rendu.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setup() {
        WorkManagerTestInitHelper.initializeTestWorkManager(ctx, Configuration.Builder().build())
        History.clear(ctx)
        Market.clear(ctx)
        Prefs(ctx).marketPrices = false
        Prefs(ctx).theme = Prefs.THEME_NOIR
        val now = System.currentTimeMillis()
        History.add(ctx, Entry(now - 26 * 3600_000L, "auto", 1, listOf(Card("C", "Origami"), Card("PC", "Hibou"), Card("R", "Colisée"))))
        History.add(ctx, Entry(now - 3 * 3600_000L, "auto", 2, listOf(
            Card("C", "Abeille"), Card("C", "Chat"), Card("PC", "Pieuvre"), Card("R", "Stonehenge"),
            Card("SR", "Marie Curie"), Card("UR", "Titanic"))))
        History.add(ctx, Entry(now - 20 * 60_000L, "manuel", 1, emptyList()))
        History.add(ctx, Entry(now - 5 * 60_000L, "auto", 1, listOf(Card("L", "Soleil"), Card("C", "Origami"), Card("R", "Pompéi"))))
        Prefs(ctx).apply { autoEnabled = true; lastRunAt = now - 5 * 60_000L; lastRunSummary = "1 paquet ouvert." }
    }

    private fun shot(tab: String, name: String) {
        val a = Robolectric.buildActivity(MainActivity::class.java,
            android.content.Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, tab)).setup().get()
        a.window.decorView.captureRoboImage("../docs/screenshots/$name.png")
    }

    @Test fun insets() {
        val a = Robolectric.buildActivity(MainActivity::class.java,
            android.content.Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_AUTO)).setup().get()
        val d = a.resources.displayMetrics.density
        val bars = androidx.core.graphics.Insets.of(0, (24 * d).toInt(), 0, (48 * d).toInt())
        val insets = androidx.core.view.WindowInsetsCompat.Builder()
            .setInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars(), bars).build()
        val root = a.findViewById<android.view.View>(R.id.root)
        androidx.core.view.ViewCompat.dispatchApplyWindowInsets(root, insets)
        root.requestLayout()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        a.window.decorView.captureRoboImage("build/insets_check.png")
    }

    @Test fun auto() = shot(MainActivity.TAB_AUTO, "auto")
    @Test fun autoBeige() { Prefs(ctx).theme = Prefs.THEME_BEIGE; shot(MainActivity.TAB_AUTO, "auto_beige") }
    @Test fun historyBeige() { Prefs(ctx).theme = Prefs.THEME_BEIGE; shot(MainActivity.TAB_HISTORY, "historique_beige") }
    @Test fun history() = shot(MainActivity.TAB_HISTORY, "historique")

    /** Bas de l'onglet Auto : notifications (dont l'alerte UR/L), Marché, Historique. */
    @Test fun autoSettings() {
        val a = Robolectric.buildActivity(MainActivity::class.java,
            android.content.Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_AUTO)).setup().get()
        val sv = a.findViewById<android.widget.ScrollView>(R.id.pageAuto)
        sv.scrollTo(0, a.findViewById<android.view.View>(R.id.rowNotifStatus).let { (it.parent as android.view.View).top - (60 * a.resources.displayMetrics.density).toInt() })
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        a.window.decorView.captureRoboImage("../docs/screenshots/auto_reglages.png")
    }

    /** Valeurs du Marché (données de démonstration) : prix récent, prix ancien (atténué), « — ». */
    @Test fun historyMarket() {
        val now = System.currentTimeMillis()
        fun listing(r: String, n: String, v: Int) = org.json.JSONObject().put("rarity", r).put("name", n).put("price", v).put("label", "dernier prix").put("status", "ok")
        Market.update(ctx, org.json.JSONObject().put("results", org.json.JSONArray().put(listing("SR", "Marie Curie", 2400))), now - 2 * 86400_000L)
        Market.update(ctx, org.json.JSONObject().put("results", org.json.JSONArray()
            .put(listing("L", "Soleil", 12500)).put(listing("C", "Origami", 12))
            .put(listing("R", "Pompéi", 180)).put(org.json.JSONObject().put("rarity", "C").put("name", "Chat").put("status", "none")).put(listing("UR", "Titanic", 5200)).put(listing("C", "Abeille", 9))), now)
        Prefs(ctx).apply { marketPrices = true; marketAt = now; marketTriedAt = now; marketSummary = "Prix : 6 cartes cherchées, 6 prix lus, 0 sans vente." }
        shot(MainActivity.TAB_HISTORY, "historique_marche")
    }

    /** Rendu approximatif (modèles Android de Robolectric) de la notification permanente dépliée et du relevé. */
    @Test fun notifications() {
        org.robolectric.Shadows.shadowOf(ctx as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        Prefs(ctx).apply { notifStatus = true; intervalMinutes = 10; nextRunAt = System.currentTimeMillis() + 7 * 60_000L; lastRunSummary = "2 paquets ouverts, 10 cartes détectées." }
        Notifs.showStatus(ctx)
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
        val status = org.robolectric.Shadows.shadowOf(nm).getNotification(Notifs.ID_STATUS)
        val box = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.VERTICAL; setBackgroundColor(0xFF303030.toInt()); setPadding(24, 24, 24, 24) }
        val b = android.app.Notification.Builder.recoverBuilder(ctx, status)
        box.addView(b.createContentView().apply(ctx, box))
        box.addView(android.view.View(ctx), android.widget.LinearLayout.LayoutParams(1, 40))
        box.addView(android.app.Notification.Builder.recoverBuilder(ctx, Notifs.market(ctx, 12, 40, false)).createContentView().apply(ctx, box))
        val w = 1080
        box.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED))
        box.layout(0, 0, w, box.measuredHeight)
        val bmp = android.graphics.Bitmap.createBitmap(w, box.measuredHeight, android.graphics.Bitmap.Config.ARGB_8888)
        box.draw(android.graphics.Canvas(bmp))
        java.io.File("build/notifications.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Barre de progression du relevé (forcée visible pour le rendu). */
    @Test fun marketProgress() {
        Prefs(ctx).marketPrices = true
        val a = Robolectric.buildActivity(MainActivity::class.java,
            android.content.Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_HISTORY)).setup().get()
        a.findViewById<android.view.View>(R.id.historyMarket).visibility = android.view.View.VISIBLE
        a.findViewById<android.widget.TextView>(R.id.historyMarketText).text = "Relevé des prix : 12 / 40 cartes"
        a.findViewById<android.widget.ProgressBar>(R.id.historyMarketBar).apply { isIndeterminate = false; max = 40; progress = 12 }
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        a.window.decorView.captureRoboImage("build/market_progress.png")
    }
}
