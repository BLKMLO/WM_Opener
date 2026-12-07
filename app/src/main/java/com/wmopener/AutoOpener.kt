package com.wmopener

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/** Pilote une WebView sur la page des paquets et y exécute assets/opener.js. */
object AutoOpener {

    /** Une seule ouverture à la fois (arrière-plan et manuel confondus). */
    val busy = AtomicBoolean(false)

    /** WorkManager arrête un passage au bout de 10 min ; 5 cartes à faire défiler par paquet. */
    private const val TIMEOUT_MS = 9 * 60 * 1000L

    fun buildScript(context: Context, prefs: Prefs, mode: String, maxPacks: Int = prefs.maxPacks): String {
        val cfg = JSONObject()
            .put("open", prefs.openRegex)
            .put("follow", prefs.followRegex)
            .put("exclude", prefs.excludeRegex)
            .put("maxPacks", maxPacks)
            .put("mode", mode)
        val js = context.assets.open("opener.js").bufferedReader().use { it.readText() }
        return js.replace("__WM_CFG__", cfg.toString())
    }

    fun isSiteUrl(url: String?): Boolean =
        url != null && Uri.parse(url).let { it.scheme == "https" && it.host in Prefs.SITE_HOSTS }

    @SuppressLint("SetJavaScriptEnabled")
    fun configure(webView: WebView) {
        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = true
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
    }

    /**
     * Client qui garde la WebView sur le site : tout autre domaine s'ouvre dans le
     * navigateur du téléphone (le pont JavaScript n'est jamais exposé à un site tiers).
     */
    open class SiteClient(private val ctx: Context, private val external: Boolean) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val u = request.url
            if (u.scheme == "https" && u.host in Prefs.NAV_HOSTS) return false
            if (external && request.isForMainFrame && (u.scheme == "https" || u.scheme == "http" || u.scheme == "mailto")) {
                try {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: ActivityNotFoundException) { }
            }
            return true
        }
    }

    /**
     * Pont JS → appli. Les messages ne sont acceptés que si la WebView est
     * actuellement sur wiki-masters.com (vérifié sur le thread principal).
     */
    class Bridge(
        private val webView: () -> WebView?,
        private val onProgress: (JSONObject) -> Unit = {},
        private val onReport: (JSONObject) -> Unit,
    ) {
        private val main = Handler(Looper.getMainLooper())

        private fun dispatch(json: String, cb: (JSONObject) -> Unit) {
            main.post {
                if (!isSiteUrl(webView()?.url)) return@post
                val obj = try { JSONObject(json) } catch (_: Exception) { return@post }
                cb(obj)
            }
        }

        @JavascriptInterface fun report(json: String) = dispatch(json, onReport)
        @JavascriptInterface fun progress(json: String) = dispatch(json, onProgress)

        /**
         * Vrai glissement tactile, envoyé par Android à la WebView (évènements « de confiance »,
         * comme un doigt). Coordonnées en pixels CSS de la page ; ramenées dans les limites de la vue.
         */
        @JavascriptInterface
        fun swipe(x1: Float, y1: Float, x2: Float, y2: Float) {
            main.post {
                val wv = webView() ?: return@post
                if (!isSiteUrl(wv.url)) return@post
                @Suppress("DEPRECATION") val s = wv.scale
                val w = wv.width.toFloat().coerceAtLeast(1f); val h = wv.height.toFloat().coerceAtLeast(1f)
                fun cx(x: Float) = (x * s).coerceIn(1f, w - 1f)
                fun cy(y: Float) = (y * s).coerceIn(1f, h - 1f)
                val down = SystemClock.uptimeMillis()
                fun send(action: Int, x: Float, y: Float, t: Long) {
                    val e = MotionEvent.obtain(down, t, action, cx(x), cy(y), 0)
                    e.source = InputDevice.SOURCE_TOUCHSCREEN
                    wv.dispatchTouchEvent(e); e.recycle()
                }
                send(MotionEvent.ACTION_DOWN, x1, y1, down)
                val steps = 14
                for (k in 1..steps) main.postDelayed({
                    send(MotionEvent.ACTION_MOVE, x1 + (x2 - x1) * k / steps, y1 + (y2 - y1) * k / steps, down + k * 16L)
                }, k * 16L)
                main.postDelayed({ send(MotionEvent.ACTION_UP, x2, y2, down + (steps + 1) * 16L) }, (steps + 1) * 16L)
            }
        }
    }

    /** WebView hors écran, taille de téléphone, page « visible » (voir assets/background.js). */
    private class Headless(context: Context) {
        val webView = WebView(context)
        val bgScript = context.assets.open("background.js").bufferedReader().use { it.readText() }
        val docStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

        init {
            configure(webView)
            // WebView sans fenêtre : on lui donne une taille d'écran de téléphone pour la mise en page.
            // (La superposition, essayée en 1.0/1.1, est bloquée par Android pour les applis
            // installées hors Play Store, et l'ouverture fonctionne sans elle.)
            webView.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2340, View.MeasureSpec.EXACTLY)
            )
            webView.layout(0, 0, 1080, 2340)
            if (docStart) WebViewCompat.addDocumentStartJavaScript(webView, bgScript, Prefs.SITE_HOSTS.map { "https://$it" }.toSet())
            webView.onResume()
            webView.resumeTimers()
        }

        fun destroy() {
            CookieManager.getInstance().flush()
            webView.stopLoading()
            webView.removeJavascriptInterface("WMBridge")
            webView.destroy()
        }
    }

    /**
     * Relevé du Marché en arrière-plan (lecture seule, assets/market.js). À appeler sur le
     * thread principal, sous le verrou `busy`.
     */
    suspend fun readMarket(context: Context, force: Boolean = false, onProgress: (done: Int, total: Int, retry: Boolean) -> Unit = { _, _, _ -> }): JSONObject {
        val cards = Market.toCheck(context, force)
        if (cards.isEmpty()) return JSONObject().put("ok", false).put("reason", "nothing")
        onProgress(0, cards.size, false)
        val h = Headless(context)
        val done = CompletableDeferred<JSONObject>()
        h.webView.addJavascriptInterface(Bridge({ h.webView }, {
            onProgress(it.optInt("done"), it.optInt("total", cards.size), it.optBoolean("retry"))
        }) { done.complete(it) }, "WMBridge")
        val script = context.assets.open("market.js").bufferedReader().use { it.readText() }
            .replace("__WM_CFG__", JSONObject()
                .put("budgetMs", MARKET_BUDGET_MS)
                .put("cards", org.json.JSONArray().apply { cards.forEach { put(JSONObject().put("rarity", it.rarity).put("name", it.name)) } })
                .toString())
        var injected = false
        h.webView.webViewClient = object : SiteClient(context, external = false) {
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (!h.docStart && isSiteUrl(url)) view.evaluateJavascript(h.bgScript, null)
            }
            override fun onPageFinished(view: WebView, url: String) {
                if (injected || !isSiteUrl(url)) return
                injected = true
                if (!h.docStart) view.evaluateJavascript(h.bgScript, null)
                view.evaluateJavascript(script, null)
            }
        }
        // try/finally : si Android arrête la tâche (coroutine annulée), la page cachée est quand même
        // détruite, au lieu de continuer à tourner sans personne pour lire son bilan (1.5.6).
        try {
            h.webView.loadUrl(MARKET_URL)
            return withTimeoutOrNull(MARKET_TIMEOUT_MS) { done.await() }
                ?: JSONObject().put("ok", false).put("reason", "timeout")
        } finally { h.destroy() }
    }

    /** Les fiches des cartes s'ouvrent depuis la Collection (onglet « Marché » = dernier prix). */
    const val MARKET_URL = "https://www.wiki-masters.com/collection"
    private const val MARKET_BUDGET_MS = 7 * 60 * 1000L
    private const val MARKET_TIMEOUT_MS = (8.5 * 60 * 1000).toLong()

    /** Ouverture en arrière-plan. À appeler sur le thread principal. */
    suspend fun runHeadless(context: Context, onProgress: (Int) -> Unit = {}): JSONObject {
        val prefs = Prefs(context)
        val h = Headless(context)
        val webView = h.webView
        val bgScript = h.bgScript
        val docStart = h.docStart
        var done = CompletableDeferred<JSONObject>()
        var last: JSONObject? = null
        var openedBefore = 0   // paquets ouverts lors d'une tentative précédente (avant rechargement)
        webView.addJavascriptInterface(
            Bridge({ webView }, { last = it; onProgress(openedBefore + it.optInt("opened")) }) { done.complete(it) }, "WMBridge"
        )

        var script = buildScript(context, prefs, "open")
        var injected = false
        webView.webViewClient = object : SiteClient(context, external = false) {
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (!docStart && isSiteUrl(url)) view.evaluateJavascript(bgScript, null)
            }
            override fun onPageFinished(view: WebView, url: String) {
                if (injected) return
                if (!isSiteUrl(url)) return
                injected = true
                if (!docStart) view.evaluateJavascript(bgScript, null)
                view.evaluateJavascript(script, null)
            }
        }
        try {
            webView.loadUrl(prefs.pullsUrl)

            val deadline = System.currentTimeMillis() + TIMEOUT_MS
            suspend fun await(): JSONObject =
                withTimeoutOrNull((deadline - System.currentTimeMillis()).coerceAtLeast(1)) { done.await() }
                    ?: last?.takeIf { it.optInt("opened") > 0 }?.put("ok", true)?.put("partial", true)
                    ?: JSONObject().put("ok", false).put("reason", "timeout")

            var result = await()
            // Écran des cartes resté bloqué (carte jamais chargée…) : on recharge la page une fois et
            // on reprend. Le site garde le paquet ouvert ; le script termine la révélation en cours.
            if (result.optBoolean("stuckReveal") && deadline - System.currentTimeMillis() > 60_000) {
                val first = result
                openedBefore = first.optInt("opened")
                last = null
                done = CompletableDeferred()
                script = buildScript(context, prefs, "open", (prefs.maxPacks - openedBefore).coerceAtLeast(1))
                injected = false
                webView.loadUrl(prefs.pullsUrl)
                result = merge(first, await())
            }
            return result
        } finally {
            // Même si Android arrête le passage : plus aucun clic après la fin de la tâche (1.5.6).
            h.destroy()
        }
    }

    /** Réunit les bilans de deux tentatives (avant / après rechargement de la page). */
    private fun merge(a: JSONObject, b: JSONObject): JSONObject {
        fun arr(o: JSONObject, k: String) = o.optJSONArray(k) ?: org.json.JSONArray()
        val cards = org.json.JSONArray().apply {
            arr(a, "cards").let { for (i in 0 until it.length()) put(it.get(i)) }
            arr(b, "cards").let { for (i in 0 until it.length()) put(it.get(i)) }
        }
        val trace = org.json.JSONArray().apply {
            arr(a, "trace").let { for (i in 0 until it.length()) put(it.get(i)) }
            put("— page rechargée, reprise —")
            arr(b, "trace").let { for (i in 0 until it.length()) put(it.get(i)) }
        }
        return JSONObject(b.toString())
            .put("ok", a.optBoolean("ok") || b.optBoolean("ok"))
            .put("opened", a.optInt("opened") + b.optInt("opened"))
            .put("noEffect", a.optInt("noEffect") + b.optInt("noEffect"))
            .put("cards", cards).put("trace", trace).put("reloaded", true)
    }

    /** Enregistre le résultat (historique, journal, état) et renvoie un résumé lisible. */
    fun record(context: Context, r: JSONObject, source: String): String {
        val prefs = Prefs(context)
        val summary = summarize(r)
        // Journal court : une ligne par passage ; « Rien à ouvrir » des passages auto n'est pas noté (le plus
        // fréquent). Le déroulé n'est gardé que pour un passage anormal (diagnostic compris).
        val n0 = r.optInt("opened")
        val cards0 = r.optJSONArray("cards")?.length() ?: 0
        val problem = !r.optBoolean("ok") || r.optBoolean("partial") || r.optBoolean("reloaded") || !r.isNull("blocked") ||
            r.optInt("noEffect") > 0 || (n0 > 0 && cards0 < n0 * 5)
        val diag = source == "diagnostic" || r.optString("mode") == "diagnose"
        if (problem || diag || n0 > 0 || source != "auto") prefs.addLog("[$source] $summary")
        if (problem || diag) r.optJSONArray("trace")?.let { t ->
            val lines = (0 until t.length()).map { "    · " + t.optString(it) }
            if (lines.isNotEmpty()) prefs.addLog("[$source] déroulé :\n" + lines.joinToString("\n"))
        }
        if (source == "diagnostic" || r.optString("mode") == "diagnose") return summary
        prefs.lastRunAt = System.currentTimeMillis()
        prefs.lastRunSummary = summary
        if (r.optBoolean("ok")) prefs.sessionAlertSent = false
        val n = r.optInt("opened")
        if (n > 0) {
            val cards = History.parseCards(r)
            val trace = r.optJSONArray("trace")?.let { t -> (0 until t.length()).map { t.optString(it) } }.orEmpty()
            History.add(context, Entry(System.currentTimeMillis(), source, n, cards,
                if (cards.isEmpty()) summary else "", trace.takeLast(60)))
            // Alerte carte UR ou L (réglable dans l'onglet Auto).
            val rare = cards.filter { it.rarity == "UR" || it.rarity == "L" }
            if (rare.isNotEmpty() && prefs.alertRare) Notifs.rare(context, rare)
        }
        return summary
    }

    /** Enregistre un relevé du Marché (prix, compte rendu, journal) et renvoie le résumé. */
    fun recordMarket(context: Context, r: JSONObject): String {
        val prefs = Prefs(context)
        val summary = Market.summarize(r)
        val now = System.currentTimeMillis()
        prefs.marketTriedAt = now
        if (r.optBoolean("ok")) { Market.update(context, r); prefs.marketAt = System.currentTimeMillis() }
        if (r.optString("reason") == "nothing") { prefs.marketSummary = summary; return summary }
        // Échecs et déroulé d'abord : le texte copié reste court et les problèmes ne sont pas coupés.
        var badCount = 0
        val detail = buildString {
            val res = r.optJSONArray("results")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
            fun line(o: JSONObject) = "· ${o.optString("rarity")} ${o.optString("name")} → " + when (o.optString("status")) {
                "ok" -> "${Market.format(o.optLong("price"))} (${o.optString("label")})"
                "none" -> "aucune vente"
                "notfound" -> "introuvable dans la Collection"
                "notab" -> "onglet Marché introuvable"
                "noprice" -> "prix non repéré"
                else -> o.optString("status")
            }
            val (good, bad) = res.partition { it.optString("status") in setOf("ok", "none") }
            badCount = bad.size
            if (bad.isNotEmpty()) { append("Non lues :\n"); bad.forEach { append(line(it)).append('\n') } }
            r.optJSONArray("trace")?.let { t ->
                if (t.length() > 0) append(if (isEmpty()) "Déroulé :\n" else "\nDéroulé (cartes non lues seulement) :\n")
                for (i in 0 until t.length()) append("· ").append(t.optString(i)).append('\n')
            }
            if (good.isNotEmpty()) { append("\nLues :\n"); good.forEach { append(line(it)).append('\n') } }
            if (r.has("url")) append("\nPage : ").append(r.optString("url"))
        }
        prefs.marketSummary = summary
        prefs.marketDetail = detail
        if (badCount > 0) { prefs.marketFails = detail.substringBefore("\nLues :"); prefs.marketFailsAt = now }
        prefs.addLog("[marché] $summary")
        return summary
    }

    fun summarize(r: JSONObject): String = when {
        !r.optBoolean("ok") -> when (r.optString("reason")) {
            "login" -> "Session expirée, reconnectez-vous."
            "timeout" -> "La page n'a pas répondu à temps."
            "bad_regex" -> "Expression de détection invalide : ${r.optString("error")}"
            else -> "Échec : ${r.optString("error").ifEmpty { r.optString("reason") }}"
        }
        r.optString("mode") == "diagnose" -> "Diagnostic : ${r.optJSONArray("buttons")?.length() ?: 0} bouton(s) visibles."
        r.optInt("opened") == 0 && r.optInt("noEffect") > 0 ->
            "Clic sur « Ouvrir » sans effet." + if (!r.optBoolean("raf", true))
                " Animations suspendues en arrière-plan." else " Voir le journal."
        r.optInt("opened") == 0 && r.optString("blocked") == "verification" ->
            "Arrêté par la vérification anti-robot du site."
        r.optInt("opened") == 0 -> "Rien à ouvrir."
        else -> {
            val n = r.optInt("opened"); val c = r.optJSONArray("cards")?.length() ?: 0
            "$n paquet${if (n > 1) "s" else ""} ouvert${if (n > 1) "s" else ""}" +
                (if (c > 0) ", $c carte${if (c > 1) "s" else ""} détectée${if (c > 1) "s" else ""}" else "") +
                when {
                    r.optString("blocked") == "verification" -> ". Arrêt : vérification anti-robot du site."
                    r.optBoolean("partial") -> " (passage interrompu : délai dépassé)."
                    else -> "."
                }
        }
    }
}
