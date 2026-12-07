package com.wmopener

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Cas limites (passe de bugs 1.5.6). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class EdgeCaseTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun setup() { History.clear(ctx); Market.clear(ctx) }

    /** Une Légendaire parmi 250 communes doit rester visible dans la barre de la notification. */
    @Test fun rareSegmentVisible() {
        val bmp = Notifs.rarityBar(mapOf("C" to 250, "L" to 1))
        val px = bmp.getPixel(bmp.width - 10, bmp.height / 2)
        assertEquals(0xFFFFE144.toInt(), px)
        assertEquals(0xFFB8F2D5.toInt(), bmp.getPixel(bmp.width / 2, bmp.height / 2))
    }

    @Test fun emptyBarIsGrey() {
        val bmp = Notifs.rarityBar(History.RARITY_ORDER.associateWith { 0 })
        assertEquals(0xFF2E3431.toInt(), bmp.getPixel(bmp.width / 2, bmp.height / 2))
    }

    /** Même carte, accents, casse et espaces insécables différents : même prix. */
    @Test fun priceKeyIgnoresAccentsAndSpaces() {
        Market.update(ctx, JSONObject().put("results", JSONArray().put(JSONObject()
            .put("rarity", "C").put("name", "Comté  d’Anoka").put("status", "ok").put("price", 7))))
        val p = Market.lookup(Market.all(ctx), Card("C", "comte d’anoka"))
        assertEquals(7L, p?.price)
        assertNull(Market.lookup(Market.all(ctx), Card("PC", "Comté d’Anoka")))
    }

    /** Prochain passage : heure programmée, sinon dernier passage + intervalle, sinon inconnu. */
    @Test fun nextRunFallbacks() {
        val prefs = Prefs(ctx).apply { intervalMinutes = 10; nextRunAt = 0; lastRunAt = 0 }
        val now = 1_000_000_000_000L
        assertNull(Notifs.nextRun(prefs, now))
        prefs.lastRunAt = now - 4 * 60_000L
        assertEquals(now + 6 * 60_000L, Notifs.nextRun(prefs, now))
        prefs.nextRunAt = now + 60_000L
        assertEquals(now + 60_000L, Notifs.nextRun(prefs, now))
        prefs.lastRunAt = now - 30 * 60_000L; prefs.nextRunAt = now - 1
        assertNull(Notifs.nextRun(prefs, now))
    }

    /** Historique illisible (fichier corrompu) : liste vide, pas de plantage, et réécrit au prochain ajout. */
    @Test fun corruptHistoryRecovers() {
        java.io.File(ctx.filesDir, "history.json").writeText("{pas du json")
        assertTrue(History.all(ctx).isEmpty())
        History.add(ctx, Entry(1L, "auto", 1, listOf(Card("C", "X"))))
        assertEquals(1, History.all(ctx).size)
    }

    /** Rapport du site sans cartes ou avec cartes sans nom : rien d'inventé. */
    @Test fun parseCardsSkipsBlank() {
        val r = JSONObject().put("cards", JSONArray().put(JSONObject().put("rarity", "C").put("name", ""))
            .put(JSONObject().put("rarity", "R").put("name", "Pompéi")).put("pas un objet"))
        assertEquals(listOf(Card("R", "Pompéi")), History.parseCards(r))
    }
}
