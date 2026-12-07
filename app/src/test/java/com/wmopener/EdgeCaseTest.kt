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

    /** Une Légendaire parmi 250 communes reste visible dans l'anneau de la notification. */
    @Test fun rareArcVisible() {
        val bmp = Notifs.rarityRing(mapOf("C" to 250, "L" to 1))
        // Couleur L (#F2C300) quelque part sur le cercle.
        val size = bmp.width; val r = size / 2 - size * 0.135
        val found = (0 until 360).any { d ->
            val a = Math.toRadians(d.toDouble())
            bmp.getPixel((size / 2 + r * Math.cos(a)).toInt(), (size / 2 + r * Math.sin(a)).toInt()) == 0xFFF2C300.toInt()
        }
        assertTrue(found)
    }

    @Test fun emptyRingIsGrey() {
        val bmp = Notifs.rarityRing(History.RARITY_ORDER.associateWith { 0 })
        assertEquals(0x669E9E9E, bmp.getPixel(bmp.width / 2, (bmp.width * 0.135).toInt()))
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
