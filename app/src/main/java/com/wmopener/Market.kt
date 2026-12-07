package com.wmopener

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.util.Locale

/** Dernier prix d'une carte, lu sur sa fiche (onglet « Marché ») ; -1 = aucune vente affichée, -2 = non lu. */
data class Price(val price: Long, val time: Long, val label: String, val tries: Int = 0) {
    val sold get() = price >= 0
}

/**
 * Derniers prix des cartes (filesDir/prices.json). Chaque relevé met à jour les cartes lues ; les
 * autres gardent leur dernier prix connu, avec sa date.
 */
object Market {
    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, "prices.json")

    fun norm(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("\\s+"), " ").trim().lowercase(Locale.ROOT)

    private fun key(rarity: String, name: String) = rarity + "|" + norm(name)

    @Volatile private var cache: Pair<Long, Map<String, Price>>? = null

    @Synchronized
    fun all(ctx: Context): Map<String, Price> {
        val f = file(ctx)
        cache?.let { if (it.first == f.lastModified()) return it.second }
        val map = try {
            val o = JSONObject(f.readText()).getJSONObject("p")
            o.keys().asSequence().associateWith { k ->
                o.getJSONObject(k).let { Price(it.getLong("v"), it.getLong("t"), it.optString("l"), it.optInt("n")) }
            }
        } catch (_: Exception) { emptyMap() }
        cache = f.lastModified() to map
        return map
    }

    /** Prix d'une carte : même rareté et même nom (accents et casse ignorés). */
    fun lookup(prices: Map<String, Price>, c: Card): Price? = prices[key(c.rarity, c.name)]

    /** Fiche illisible (-2) relue automatiquement à chacun des relevés suivants, jusqu'à ce nombre d'essais. */
    const val MAX_TRIES = 4

    /**
     * Cartes à relever, [max] au plus : d'abord celles jamais relevées (les plus récentes d'abord),
     * puis les fiches illisibles (-2) essayées moins de [MAX_TRIES] fois (1.5.4 ; avant, elles
     * attendaient 6 h ou le bouton « Actualiser »), puis celles des 3 derniers jours dont le prix a plus
     * de [maxAgeMs]. [force] (bouton « Actualiser ») : toutes les fiches illisibles sont relues.
     */
    fun toCheck(ctx: Context, force: Boolean = false, max: Int = 60, maxAgeMs: Long = 6 * 3600_000L, now: Long = System.currentTimeMillis()): List<Card> {
        val prices = all(ctx)
        val seen = History.all(ctx).asSequence()
            .flatMap { e -> e.cards.asSequence().map { it to e.time } }
            .distinctBy { key(it.first.rarity, it.first.name) }.toList()
        val fresh = seen.filter { prices[key(it.first.rarity, it.first.name)] == null }
        val failed = seen.filter { (c, _) ->
            val p = prices[key(c.rarity, c.name)] ?: return@filter false
            p.price == -2L && (force || p.tries < MAX_TRIES)
        }
        val stale = seen.filter { (c, t) ->
            val p = prices[key(c.rarity, c.name)] ?: return@filter false
            now - p.time > maxAgeMs && now - t < 3 * 86400_000L
        }
        return (fresh + failed + stale).map { it.first }.distinct().take(max)
    }

    /** Cause d'un « ? » (statut noté par market.js), en clair. */
    fun reason(status: String): String = when (status) {
        "notfound" -> "carte introuvable dans la Collection"
        "notab" -> "fiche non ouverte"
        "noprice" -> "prix non repéré dans l'onglet Marché"
        "refused" -> "clic refusé par sécurité"
        else -> "fiche illisible"
    }

    /** Enregistre un relevé (rapport de market.js) ; renvoie le nombre de cartes mises à jour. */
    @Synchronized
    fun update(ctx: Context, r: JSONObject, now: Long = System.currentTimeMillis()): Int {
        val a = r.optJSONArray("results") ?: JSONArray()
        val seen = HashMap<String, Price>()
        val old = all(ctx)
        for (i in 0 until a.length()) {
            val l = a.optJSONObject(i) ?: continue
            val name = l.optString("name"); if (name.isBlank()) continue
            val k = key(l.optString("rarity"), name)
            seen[k] = when (l.optString("status")) {
                "ok" -> Price(l.optLong("price"), now, l.optString("label"))
                "none" -> Price(-1, now, l.optString("label"))
                // Carte introuvable ou fiche illisible : on compte les essais. Un prix déjà connu est
                // gardé (échec passager), la carte sera relue au prochain relevé de prix anciens.
                else -> old[k]?.takeIf { it.price != -2L }
                    ?: Price(-2, now, l.optString("status"), (old[k]?.tries ?: 0) + 1)
            }
        }
        val merged = old + seen
        val o = JSONObject()
        merged.forEach { (k, p) -> o.put(k, JSONObject().put("v", p.price).put("t", p.time).put("l", p.label).apply { if (p.tries > 0) put("n", p.tries) }) }
        val tmp = File(file(ctx).path + ".tmp")
        tmp.writeText(JSONObject().put("p", o).toString())
        tmp.renameTo(file(ctx))
        cache = null
        return seen.size
    }

    @Synchronized
    fun clear(ctx: Context) { file(ctx).delete(); cache = null }

    fun format(v: Long): String = String.format(Locale.FRANCE, "%,d", v).replace(' ', ' ').replace(' ', ' ') + " W"

    /** Résumé lisible d'un relevé. */
    fun summarize(r: JSONObject): String = when {
        !r.optBoolean("ok") -> when (r.optString("reason")) {
            "login" -> "Prix : session expirée."
            "verification" -> "Prix : arrêté par la vérification anti-robot du site."
            "timeout" -> "Prix : la page n'a pas répondu à temps."
            "page" -> "Prix : la Collection a redirigé ailleurs (${r.optString("url")})."
            "nothing" -> "Prix : toutes les cartes ont un prix récent."
            else -> "Prix : échec (${r.optString("error").ifEmpty { r.optString("reason") }})."
        }
        else -> {
            val a = r.optJSONArray("results") ?: JSONArray()
            val st = (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("status") }
            fun n(vararg k: String) = st.count { it in k }
            "Prix : ${st.size} carte${if (st.size > 1) "s" else ""} cherchée${if (st.size > 1) "s" else ""}, " +
                "${n("ok")} prix lu${if (n("ok") > 1) "s" else ""}, ${n("none")} sans vente" +
                (if (n("notfound") > 0) ", ${n("notfound")} introuvable${if (n("notfound") > 1) "s" else ""}" else "") +
                (if (n("notab", "noprice", "refused") > 0) ", ${n("notab", "noprice", "refused")} non lue${if (n("notab", "noprice", "refused") > 1) "s" else ""}" else "") + "."
        }
    }
}
