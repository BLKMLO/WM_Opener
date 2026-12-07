package com.wmopener

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Relecture automatique des fiches illisibles (« ? ») aux relevés suivants (1.5.4). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MarketTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun setup() {
        History.clear(ctx); Market.clear(ctx)
        History.add(ctx, Entry(System.currentTimeMillis(), "auto", 1, listOf(Card("C", "JaME"), Card("SR", "TERF"))))
    }

    private fun report(vararg r: Pair<String, String>) = JSONObject().put("results", JSONArray().apply {
        r.forEach { (n, st) -> put(JSONObject().put("rarity", if (n == "TERF") "SR" else "C").put("name", n).put("status", st).put("price", 5)) }
    })

    @Test fun failedCardsAreRetriedUpToMaxTries() {
        Market.update(ctx, report("JaME" to "ok", "TERF" to "notfound"))
        repeat(Market.MAX_TRIES - 1) { i ->
            assertEquals("essai ${i + 2}", listOf("TERF"), Market.toCheck(ctx).map { it.name })
            Market.update(ctx, report("TERF" to "noprice"))
        }
        assertEquals(Market.MAX_TRIES, Market.all(ctx).values.first { it.price == -2L }.tries)
        assertEquals(emptyList<String>(), Market.toCheck(ctx).map { it.name })
        assertEquals(listOf("TERF"), Market.toCheck(ctx, force = true).map { it.name })
    }

    @Test fun knownPriceKeptOnTransientFailure() {
        Market.update(ctx, report("JaME" to "ok", "TERF" to "ok"))
        Market.update(ctx, report("JaME" to "notfound"))
        assertEquals(5L, Market.lookup(Market.all(ctx), Card("C", "JaME"))!!.price)
    }
}
