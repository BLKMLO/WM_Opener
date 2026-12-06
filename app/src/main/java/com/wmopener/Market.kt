package com.wmopener

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.util.Locale

/** Prix relevé pour une carte : le plus bas des annonces vues lors d'un relevé du Marché. */
data class Price(val price: Long, val listings: Int, val time: Long, val label: String)

/**
 * Valeurs du Marché (filesDir/prices.json). Chaque relevé met à jour les cartes vues ; une carte
 * absente du dernier relevé garde son ancien prix, affiché comme ancien (date conservée).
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
                o.getJSONObject(k).let { Price(it.getLong("v"), it.optInt("n"), it.getLong("t"), it.optString("l")) }
            }
        } catch (_: Exception) { emptyMap() }
        cache = f.lastModified() to map
        return map
    }

    /** Prix d'une carte : même rareté et même nom (accents et casse ignorés). */
    fun lookup(prices: Map<String, Price>, c: Card): Price? = prices[key(c.rarity, c.name)]

    /** Enregistre un relevé (rapport de market.js) ; renvoie le nombre de cartes à prix. */
    @Synchronized
    fun update(ctx: Context, r: JSONObject, now: Long = System.currentTimeMillis()): Int {
        val a = r.optJSONArray("listings") ?: JSONArray()
        val seen = HashMap<String, Price>()
        for (i in 0 until a.length()) {
            val l = a.optJSONObject(i) ?: continue
            val name = l.optString("name"); val rar = l.optString("rarity"); val v = l.optLong("price", -1)
            if (name.isBlank() || v < 0) continue
            val k = key(rar, name)
            val old = seen[k]
            seen[k] = if (old == null || v < old.price) Price(v, (old?.listings ?: 0) + 1, now, l.optString("label"))
                else old.copy(listings = old.listings + 1)
        }
        val merged = all(ctx) + seen
        val o = JSONObject()
        merged.forEach { (k, p) -> o.put(k, JSONObject().put("v", p.price).put("n", p.listings).put("t", p.time).put("l", p.label)) }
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
            "login" -> "Marché : session expirée."
            "verification" -> "Marché : arrêté par la vérification anti-robot du site."
            "timeout" -> "Marché : la page n'a pas répondu à temps."
            "page" -> "Marché : la page a redirigé ailleurs (${r.optString("url")})."
            else -> "Marché : échec (${r.optString("error").ifEmpty { r.optString("reason") }})."
        }
        else -> {
            val seen = r.optInt("seen"); val priced = r.optJSONArray("listings")?.length() ?: 0
            "Marché : $seen annonce${if (seen > 1) "s" else ""} vue${if (seen > 1) "s" else ""}, " +
                "$priced avec un prix lisible" + (if (r.optInt("unpriced") > 0) ", ${r.optInt("unpriced")} sans prix repéré" else "") + "."
        }
    }
}
