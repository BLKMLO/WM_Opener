// Dernier prix des cartes, lu sur leur fiche (onglet « Marché »), depuis la Collection.
//
// Ce qu'on sait (2026-12-06) : d'après l'utilisatrice, il suffit de cliquer sur une carte puis de
// regarder l'onglet « Marché » de la fiche, qui donne le dernier prix. La Collection est à
// /collection (réservée aux comptes connectés). La mise en page de la Collection et de la fiche n'a
// jamais été vue : les règles ci-dessous sont des suppositions, et le rapport décrit la page en cas
// d'échec pour les ajuster.
//
// Clics effectués, et seulement ceux-là : la carte cherchée, l'onglet « Marché » de sa fiche, la
// fermeture de la fiche. Saisie du nom dans le champ de recherche s'il existe. Un élément dont le
// libellé évoque un achat, une vente, une enchère ou un favori n'est jamais cliqué.
(async function (cfg) {
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const report = (o) => { try { window.WMBridge.report(JSON.stringify(o)); } catch (e) {} };
  const progress = (o) => { try { window.WMBridge.progress(JSON.stringify(o)); } catch (e) {} };
  const trace = [];
  // Déroulé : détaillé seulement pour les cartes dont le prix n'a pas été lu (1.5.3 ; avant, le texte
  // copié était trop long et coupé avant les échecs).
  let cur = null;
  const log = (s) => {
    const line = String(s).slice(0, 700);
    if (cur) cur.push(line); else { trace.push(line); if (trace.length > 300) trace.shift(); }
  };
  const clean = (s) => (s || "").replace(/[\s  ]+/g, " ").trim();
  const norm = (s) => clean(s).normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase();
  const start = Date.now();
  const budget = cfg.budgetMs || 150000;
  const NEVER = /achet|acheter|buy|pay|vend|vente|sell|enchér|encher|bid|mise|offre|favori|défausse|defausse|échange|echange|supprim/i;

  const label = (el) => clean(el.innerText || el.textContent) || el.getAttribute("aria-label") || el.getAttribute("title") || "";
  const visible = (el) => {
    const r = el.getBoundingClientRect();
    const cs = getComputedStyle(el);
    return r.width > 0 && r.height > 0 && cs.visibility !== "hidden" && cs.display !== "none";
  };
  const inChrome = (el) => !!el.closest("nav,header,footer");
  const dialog = () => [...document.querySelectorAll("[role=dialog],[aria-modal=true],dialog[open]")].filter(visible).pop() || null;
  const safeClick = (el, what) => {
    const t = label(el);
    // Libellé court seulement : une carte entière contient sa description, qui peut contenir ces mots.
    if (t.length < 40 && NEVER.test(t) && !/^march[ée]$/i.test(t)) { log(`clic refusé (${what}) : « ${t.slice(0, 40)} »`); return false; }
    el.click();
    return true;
  };

  // Nombres : « 1 250 », « 1.250 », « 1,2k ».
  const NUM = "(\\d{1,3}(?:[ \\u00a0\\u202f.,]\\d{3})+|\\d+(?:[.,]\\d+)?\\s*k\\b|\\d+)";
  const num = (s) => {
    const k = s.match(/^(\d+(?:[.,]\d+)?)\s*k$/i);
    if (k) return Math.round(parseFloat(k[1].replace(",", ".")) * 1000);
    const d = s.replace(/[\s.,  ]/g, "");
    return /^\d{1,9}$/.test(d) ? parseInt(d, 10) : null;
  };
  // Du plus précis au plus vague ; « Évolution des prix » (titre du graphique) n'est pas un prix.
  // « prix reporté » n'est pas un libellé de prix (1.5.6). Un tiret (« PRIX MOYEN · COMMUN — ») veut dire
  // « pas de prix » : le nombre suivant (PLUS BAS, VENTES 0…) n'est pas pris (avant : « 0 W » au lieu d'« aucune vente »).
  const LABELS = ["prix moyen", "dernier prix", "derni[èe]re vente", "dernier achat", "vendue? (?:pour|à|a)", "(?<!des )prix(?! moyen| report)"];
  const reLabels = LABELS.map((l) => new RegExp("(" + l + ")[^\\d—–]{0,40}?" + NUM, "i"));
  const reW = new RegExp(NUM + "\\s*W\\b");
  const NONE = /aucune vente|jamais (?:été )?vendue?|pas encore (?:de vente|vendue?)|aucune transaction|aucun prix|pas de prix|no sales?/i;

  // Description d'une zone, pour ajuster les règles en cas d'échec.
  const outline = (el) => {
    const btns = [...el.querySelectorAll("button,[role=tab],a[href]")].filter(visible).slice(0, 25)
      .map((b) => (b.getAttribute("role") === "tab" ? "tab:" : "") + label(b).slice(0, 30));
    return `boutons ${JSON.stringify(btns)} texte « ${clean(el.innerText).slice(0, 400)} »`;
  };

  // Description courte d'un élément : balise, rôle, classes, lien, texte.
  const desc = (el) => {
    if (!el) return "(aucun)";
    const cls = (typeof el.className === "string" ? el.className : (el.getAttribute("class") || "")).trim().split(/\s+/).slice(0, 6).join(".");
    const r = el.getBoundingClientRect();
    return `<${el.tagName.toLowerCase()}${el.getAttribute("role") ? " role=" + el.getAttribute("role") : ""}` +
      `${cls ? " ." + cls : ""}${el.getAttribute("href") ? " href=" + el.getAttribute("href") : ""}>` +
      ` [${Math.round(r.left)},${Math.round(r.top)} ${Math.round(r.width)}x${Math.round(r.height)}]` +
      ` « ${label(el).slice(0, 60)} »`;
  };
  const chain = (el) => { const out = []; for (let e = el, k = 0; e && e !== document.body && k < 8; e = e.parentElement, k++) out.push(e.tagName.toLowerCase() + (e.getAttribute("role") ? "[" + e.getAttribute("role") + "]" : "")); return out.join(" < "); };

  // Toucher : clic DOM, puis évènements pointer/souris, puis vrai toucher Android (WMBridge.swipe sur place).
  const fire = (el, x, y, type, buttons) => el.dispatchEvent(new PointerEvent(type, {
    bubbles: true, cancelable: true, composed: true, pointerId: 9, pointerType: "touch", isPrimary: true,
    clientX: x, clientY: y, button: 0, buttons }));
  const jsTap = (el) => {
    const r = el.getBoundingClientRect(), x = r.left + r.width / 2, y = r.top + r.height / 2;
    const o = { bubbles: true, cancelable: true, clientX: x, clientY: y };
    fire(el, x, y, "pointerdown", 1); el.dispatchEvent(new MouseEvent("mousedown", o));
    fire(el, x, y, "pointerup", 0); el.dispatchEvent(new MouseEvent("mouseup", o));
    el.dispatchEvent(new MouseEvent("click", o));
  };
  const nativeTap = (el) => {
    const r = el.getBoundingClientRect(), x = r.left + r.width / 2, y = r.top + r.height / 2;
    try { window.WMBridge.swipe(x, y, x, y); return true; } catch (e) { return false; }
  };
  const TAPS = [["clic", (el) => el.click()], ["pointer", jsTap], ["toucher Android", nativeTap]];

  // Fiche ouverte : onglet « Marché » entouré de « Détails » et « Cadre » (captures du 2026-12-06).
  // La barre du bas a aussi un « Marché » : ses voisins sont Paquets/Collection…, donc exclu.
  const detailTabs = () => {
    const cands = [...document.querySelectorAll("[role=tab],button,a,div,span")]
      .filter((e) => /^march[ée]$/i.test(label(e)) && visible(e));
    for (const e of cands) {
      let g = e.parentElement;
      for (let k = 0; k < 3 && g; k++, g = g.parentElement) {
        const t = clean(g.innerText);
        if (/d[ée]tails/i.test(t) && /cadre/i.test(t) && t.length < 80) return { tab: e, group: g };
      }
    }
    return null;
  };
  // Racine de la fiche. Relevé réel 1.5.1 : le premier ancêtre contenant le nom n'est que l'en-tête
  // (« Nom Détails Marché Cadre », 310x50) ; le contenu de l'onglet est à côté. On remonte donc
  // jusqu'au bloc qui contient aussi le bouton « Fermer » de la fiche (en haut à droite de la feuille).
  const detailRoot = (tab, name) => {
    const want = norm(name);
    let named = null;
    let e = tab.parentElement;
    for (let k = 0; k < 20 && e && e !== document.body; k++, e = e.parentElement) {
      if (!named && norm(e.innerText).includes(want)) named = e;
      if (named && closeBtnIn(e, true) && !inChrome(e)) return e;
    }
    // Sinon : ancêtre de l'en-tête dont le texte est nettement plus long (contenu de l'onglet compris).
    if (named) {
      const base = clean(named.innerText).length;
      for (let g = named.parentElement, k = 0; g && g !== document.body && k < 8; g = g.parentElement, k++)
        if (clean(g.innerText).length > base + 40) return g;
    }
    return dialog() || named || document.body;
  };
  const allMarche = () => [...document.querySelectorAll("[role=tab],button,a,div,span")]
    .filter((e) => /^march[ée]$/i.test(label(e)) && !e.querySelector("[role=tab],button,a"))
    .slice(0, 8).map((e) => `${desc(e)} vis=${visible(e)} nav=${inChrome(e)} chemin ${chain(e)}`);

  const onCollection = () => /^\/collection/.test(location.pathname);
  const searchBox = () => [...document.querySelectorAll("input")].filter(visible).find((i) =>
    i.type === "search" || /recherch|cherch|search|filtr|nom/i.test((i.placeholder || "") + " " + (i.getAttribute("aria-label") || "")));
  const setInput = (el, v) => {
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value").set.call(el, v);
    el.dispatchEvent(new Event("input", { bubbles: true }));
    el.dispatchEvent(new Event("change", { bubbles: true }));
  };

  // Carte de la Collection : titre au nom exact, de préférence avec le badge de la même rareté.
  // À défaut (1.5.4) : même nom sans ponctuation, ou titre qui commence par le nom (compteur « ×2 »…).
  const loose = (s) => norm(s).replace(/[^\p{L}\p{N}]+/gu, " ").trim();
  const findCard = (name, rarity) => {
    const want = norm(name), wl = loose(name);
    // Titres de la Collection seulement (pas celui d'une fiche restée ouverte).
    const dlg = dialog(), dt = detailTabs(), sheet = dt && dt.group.parentElement;
    const titles = [...document.querySelectorAll("h1,h2,h3,h4")]
      .filter((h) => !inChrome(h) && !(dlg && dlg.contains(h)) && !(sheet && sheet.contains(h)));
    let hits = titles.filter((h) => norm(h.textContent) === want);
    if (!hits.length) hits = titles.filter((h) => loose(h.textContent) === wl);
    if (!hits.length && wl.length >= 4) hits = titles.filter((h) => loose(h.textContent).startsWith(wl + " "));
    let best = null;
    for (const h of hits) {
      let block = h.parentElement;
      for (let k = 0; k < 6 && block && !block.querySelector("[style*='rarity']"); k++) block = block.parentElement;
      const badge = block && block.querySelector("[style*='rarity']");
      const ok = badge && clean(badge.textContent) === rarity;
      const target = h.closest("button,a[href],[role=button]") || (block && block.closest("button,a[href],[role=button]")) || block || h;
      if (ok) return target;
      best = best || target;
    }
    return best;
  };

  const marketTab = () => {
    const scope = dialog() || document;
    const all = [...scope.querySelectorAll("[role=tab],button,a,div,span")]
      .filter((e) => /^march[ée]$/i.test(label(e)) && visible(e) && !inChrome(e) &&
        !(e.tagName === "A" && /\/marketplace/.test(e.getAttribute("href") || "")));
    return all.find((e) => e.getAttribute("role") === "tab") || all.find((e) => e.tagName === "BUTTON") ||
      all.find((e) => !e.querySelector("*")) || all[0] || null;
  };

  let lastText = "";
  const readPrice = (scope) => {
    const panel = (scope.querySelector && [...scope.querySelectorAll("[role=tabpanel]")].filter(visible).pop()) || scope;
    const text = clean(panel.innerText || panel.textContent);
    lastText = text;
    // Contenu de l'onglet Marché pas encore affiché (captures : « Évolution des prix », « Prix moyen »,
    // « 5 dernières ventes ») : on ne lit rien, pour ne pas prendre un nombre de l'onglet Détails.
    if (!/[ée]volution des prix|prix moyen|derni[èe]res? ventes?|dernier prix|aucune vente|vendue? pour|pas encore vendue?/i.test(text)) return null;
    let m = null;
    for (const re of reLabels) { m = text.match(re); if (m) break; }
    if (m && num(m[2]) !== null) {
      let lb = clean(m[1]).toLowerCase();
      // « Pas de vente cette semaine · dernier prix : sem. du 16 nov. » (relevé réel 1.5.2)
      const wk = text.match(/dernier prix\s*:?\s*(sem\.? du [^·]{1,20}?\.?)(?= PLUS| \d|$)/i) || text.match(/(sem\.? du \d{1,2} \S+)/i);
      if (wk) lb += " · " + clean(wk[1]).toLowerCase();
      if (/prix report|pas de vente cette semaine/i.test(text)) lb += " (pas de vente cette semaine)";
      return { price: num(m[2]), label: lb };
    }
    m = text.match(reW);
    if (m && num(m[1]) !== null) return { price: num(m[1]), label: "W" };
    if (NONE.test(text)) return { price: null, label: clean(text.match(NONE)[0]).toLowerCase() };
    return null;
  };

  const CLOSE_ICON = /lucide-(x|chevron-down|chevron-up|arrow-left|chevron-left)\b/;
  // Bouton « Fermer » de la fiche d'abord (libellé explicite), icône seulement à défaut : l'onglet
  // Marché contient aussi une puce « Sem. du 30 nov. × » qu'il ne faut pas prendre pour la fermeture.
  const closeBtnIn = (d, strict) => {
    const bs = [...d.querySelectorAll("button,[role=button]")];
    const named = bs.find((b) => /^(fermer|close)$/i.test(clean(label(b))) || /fermer|close/i.test(b.getAttribute("aria-label") || ""));
    if (named || strict) return named || null;
    return bs.find((b) => /retour|back/i.test(label(b) + " " + (b.getAttribute("aria-label") || "")) ||
      CLOSE_ICON.test(b.querySelector("svg") ? b.querySelector("svg").getAttribute("class") || "" : "")) || null;
  };
  const closeDetail = async (url) => {
    document.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", code: "Escape", bubbles: true }));
    (document.activeElement || document.body).dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", code: "Escape", bubbles: true }));
    await sleep(400);
    let x = null;
    const d = dialog();
    if (d) x = closeBtnIn(d);
    const dt = detailTabs();
    // Fiche sans role=dialog : bouton « Fermer » dans un ancêtre des onglets, sinon une icône de fermeture.
    for (let g = dt && dt.group, k = 0; !x && g && g !== document.body && k < 10; g = g.parentElement, k++) x = closeBtnIn(g, true);
    for (let g = dt && dt.group, k = 0; !x && g && g !== document.body && k < 10; g = g.parentElement, k++) x = closeBtnIn(g);
    if (d || dt) {
      log(`fermeture : bouton ${desc(x)}`);
      if (x) { x.click(); await sleep(600); }
      if (detailTabs() && x) { jsTap(x); await sleep(600); }
      if (detailTabs()) log("fermeture : la fiche semble toujours ouverte");
    }
    // Fiche ouverte comme une page : retour à la Collection.
    const path = new URL(url).pathname;
    if (location.pathname !== path) { history.back(); for (let t = 0; t < 20 && location.pathname !== path; t++) await sleep(250); await sleep(800); }
  };

  const verifying = () => /vérification rapide|bien humain|verify (that )?you are human/i.test(clean(document.body.innerText));

  try {
    if (/^\/(login|signup|inscription)/.test(location.pathname)) return report({ ok: false, reason: "login", url: location.href });
    for (let t = 0; t < 45 && verifying(); t++) await sleep(1000);
    if (verifying()) return report({ ok: false, reason: "verification", url: location.href, trace });
    if (!onCollection()) return report({ ok: false, reason: "page", url: location.href });

    // Chargement de la Collection (au plus 20 s).
    for (let t = 0; t < 40 && !document.querySelector("[style*='rarity']"); t++) await sleep(500);
    await sleep(1000);
    const home = location.href;
    const box = searchBox();
    log(`collection : ${document.querySelectorAll("[style*='rarity']").length} cartes affichées, recherche ${box ? "« " + (box.placeholder || box.type) + " »" : "absente"}`);
    if (!document.querySelector("[style*='rarity']")) log("page : " + outline(document.body));

    const results = [];
    let diag = 0;
    // Fin d'une carte : son déroulé n'est gardé que si le prix n'a pas été lu.
    const flush = () => {
      if (!cur) return;
      const lines = cur, ok = cur.res && (cur.res.status === "ok" || cur.res.status === "none");
      cur = null;
      if (!ok) lines.forEach((l) => log(l));
    };
    // Lecture d'une carte ; renvoie false s'il faut arrêter le relevé.
    const readCard = async (c, res, pass) => {
      res.status = "notfound";
      flush();
      cur = [];
      cur.res = res;
      if (pass > 1) log(`(2e essai)`);

      if (detailTabs()) { log("une fiche est encore ouverte : fermeture"); await closeDetail(home); }
      const sb = searchBox();
      let card = null;
      if (sb) {
        // Recherche : on attend que la liste se mette à jour (jusqu'à 8 s ; avant 1.5.4, 1,2 s fixes).
        if (pass > 1 || sb.value === c.name) { setInput(sb, ""); await sleep(500); }
        setInput(sb, c.name);
        await sleep(600);
        for (let t = 0; t < 19 && !card; t++) { card = findCard(c.name, c.rarity); if (!card) await sleep(400); }
      } else card = findCard(c.name, c.rarity);
      log(`— ${c.rarity} ${c.name} — url ${location.pathname}, recherche ${sb ? "« " + sb.value + " »" : "absente"}, ` +
        `${document.querySelectorAll("[style*='rarity']").length} badges, titres ${JSON.stringify([...document.querySelectorAll("h1,h2,h3,h4")].filter((h) => !inChrome(h)).slice(0, 6).map((h) => clean(h.textContent).slice(0, 30)))}`);
      // Sans recherche, ou recherche sans résultat visible : défilement pour charger plus de cartes.
      for (let s = 0; !card && s < (sb ? 4 : 10); s++) {
        window.scrollTo(0, document.documentElement.scrollHeight);
        await sleep(900);
        card = findCard(c.name, c.rarity);
      }
      if (!card) { log(`${c.name} : introuvable dans la Collection`); window.scrollTo(0, 0); return true; }
      log(`cible : ${desc(card)} · chemin ${chain(card)}`);

      card.scrollIntoView({ block: "center" });
      await sleep(300);
      const t0 = label(card);
      if (t0.length < 40 && NEVER.test(t0)) { res.status = "refused"; log(`clic refusé : « ${t0} »`); return true; }
      // Ouverture de la fiche : trois façons de toucher, jusqu'à voir « Détails / Marché / Cadre ».
      let dt = null;
      for (const [how, fn] of TAPS) {
        const before = location.pathname;
        fn(card);
        for (let t = 0; t < 8 && !dt; t++) { await sleep(500); dt = detailTabs(); }
        log(`ouverture par ${how} : ${dt ? "fiche vue" : "pas de fiche"}, url ${before} → ${location.pathname}, dialogue ${dialog() ? "oui" : "non"}`);
        if (dt) break;
        if (location.pathname !== before) break;
      }
      let tab = dt ? dt.tab : null;
      if (!tab) {
        tab = marketTab();
        log(`onglet par l'ancienne règle : ${desc(tab)}${tab ? " · chemin " + chain(tab) : ""}`);
        log("éléments « Marché » : " + JSON.stringify(allMarche()));
        if (diag++ < 3) log("page après le toucher : " + outline(dialog() || document.body));
        if (!tab || inChrome(tab) || /\/market/.test(tab.getAttribute("href") || "")) {
          res.status = "notab";
          log(`${c.name} : fiche non ouverte, onglet « Marché » introuvable`);
          await closeDetail(home);
          return true;
        }
      }
      const root = detailRoot(tab, c.name);
      log(`onglet : ${desc(tab)} · groupe « ${dt ? clean(dt.group.innerText) : "?"} » · fiche ${desc(root)}`);
      let p = null;
      for (const [how, fn] of TAPS) {
        const before = location.pathname;
        fn(tab);
        for (let t = 0; t < 8 && !p; t++) { await sleep(500); p = readPrice(root); }
        log(`onglet par ${how} : ${p ? "prix lu" : "rien"}, url ${before} → ${location.pathname}, sélection ${tab.getAttribute("aria-selected") || tab.getAttribute("data-state") || "?"}`);
        if (p || location.pathname !== before) break;
      }
      // Onglet sélectionné mais données encore en chargement (réseau lent) : jusqu'à 8 s de plus.
      for (let t = 0; t < 16 && !p && !/^\/marketplace/.test(location.pathname); t++) { await sleep(500); p = readPrice(root); }
      if (/^\/marketplace/.test(location.pathname)) log(`${c.name} : le clic a mené au Marché général`);
      log(`texte lu (${lastText.length} car.) : « ${lastText.slice(0, 500)} »`);
      if (!p) {
        res.status = "noprice";
        log(`${c.name} : prix non repéré dans l'onglet`);
        if (diag++ < 3) log("onglet Marché : " + outline(root));
      } else if (p.price === null) {
        res.status = "none"; res.label = p.label;
      } else {
        res.status = "ok"; res.price = p.price; res.label = p.label;
      }
      await closeDetail(home);
      if (location.pathname !== new URL(home).pathname) { flush(); log("retour à la Collection impossible : arrêt"); return false; }
      return true;
    };

    const cards = cfg.cards || [];
    let stop = false;
    for (const c of cards) {
      if (Date.now() - start > budget) { flush(); log(`temps écoulé : arrêt (${cards.length - results.length} cartes au prochain relevé)`); stop = true; break; }
      const res = { rarity: c.rarity, name: c.name, status: "notfound", price: null, label: "" };
      results.push(res);
      const go = await readCard(c, res, 1);
      // Progression (barre dans l'appli et dans la notification) : après chaque carte, lue ou non.
      progress({ done: results.length, total: cards.length });
      if (!go) { stop = true; break; }
    }
    // Deuxième essai (1.5.4) pour les cartes non lues, s'il reste du temps : la plupart des échecs
    // sont passagers (liste pas encore filtrée, fiche lente à charger).
    const failed = results.filter((r) => !["ok", "none"].includes(r.status));
    if (!stop && failed.length) {
      flush();
      log(`2e essai pour ${failed.length} carte(s) non lue(s)`);
      progress({ done: 0, total: failed.length, retry: true });
      for (let i = 0; i < failed.length; i++) {
        const res = failed[i];
        if (Date.now() - start > budget) { flush(); log("temps écoulé : 2e essai interrompu"); break; }
        const go = await readCard(res, res, 2);
        progress({ done: i + 1, total: failed.length, retry: true });
        if (!go) break;
      }
    }
    flush();
    const count = (s) => results.filter((r) => r.status === s).length;
    log(`bilan : ${count("ok")} prix, ${count("none")} sans vente, ${count("notfound")} introuvables, ${count("notab") + count("noprice") + count("refused")} non lus`);
    report({ ok: true, url: location.href, results, trace });
  } catch (e) {
    if (cur) { cur.forEach((l) => trace.push(l)); cur = null; }
    report({ ok: false, reason: "error", error: String(e), trace, url: location.href });
  }
})(__WM_CFG__);
