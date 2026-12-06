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
  const log = (s) => { trace.push(s); if (trace.length > 60) trace.shift(); };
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
  const LABELS = "dernier prix|dernière vente|derniere vente|dernier achat|vendue? (?:pour|à|a)|prix moyen|prix";
  const reLabel = new RegExp("(" + LABELS + ")[^\\d]{0,40}?" + NUM, "i");
  const reW = new RegExp(NUM + "\\s*W\\b");
  const NONE = /aucune vente|jamais (?:été )?vendue?|pas encore (?:de vente|vendue?)|aucune transaction|aucun prix|pas de prix|no sales?/i;

  // Description d'une zone, pour ajuster les règles en cas d'échec.
  const outline = (el) => {
    const btns = [...el.querySelectorAll("button,[role=tab],a[href]")].filter(visible).slice(0, 25)
      .map((b) => (b.getAttribute("role") === "tab" ? "tab:" : "") + label(b).slice(0, 30));
    return `boutons ${JSON.stringify(btns)} texte « ${clean(el.innerText).slice(0, 400)} »`;
  };

  const onCollection = () => /^\/collection/.test(location.pathname);
  const searchBox = () => [...document.querySelectorAll("input")].filter(visible).find((i) =>
    i.type === "search" || /recherch|cherch|search|filtr|nom/i.test((i.placeholder || "") + " " + (i.getAttribute("aria-label") || "")));
  const setInput = (el, v) => {
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value").set.call(el, v);
    el.dispatchEvent(new Event("input", { bubbles: true }));
    el.dispatchEvent(new Event("change", { bubbles: true }));
  };

  // Carte de la Collection : titre au nom exact, de préférence avec le badge de la même rareté.
  const findCard = (name, rarity) => {
    const want = norm(name);
    const hits = [...document.querySelectorAll("h1,h2,h3,h4")]
      .filter((h) => norm(h.textContent) === want && !inChrome(h) && !(dialog() && dialog().contains(h)));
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

  const readPrice = (scope) => {
    const panel = (scope.querySelector && [...scope.querySelectorAll("[role=tabpanel]")].filter(visible).pop()) || scope;
    const text = clean(panel.innerText || panel.textContent);
    let m = text.match(reLabel);
    if (m && num(m[2]) !== null) return { price: num(m[2]), label: clean(m[1]).toLowerCase() };
    m = text.match(reW);
    if (m && num(m[1]) !== null) return { price: num(m[1]), label: "W" };
    if (NONE.test(text)) return { price: null, label: clean(text.match(NONE)[0]).toLowerCase() };
    return null;
  };

  const closeDetail = async (url) => {
    document.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", code: "Escape", bubbles: true }));
    (document.activeElement || document.body).dispatchEvent(new KeyboardEvent("keydown", { key: "Escape", code: "Escape", bubbles: true }));
    await sleep(400);
    const d = dialog();
    if (d) {
      const x = [...d.querySelectorAll("button,[role=button]")].find((b) =>
        /fermer|close|retour|back/i.test(label(b) + " " + (b.getAttribute("aria-label") || "")) ||
        /lucide-(x|arrow-left|chevron-left)\b/.test(b.querySelector("svg") ? b.querySelector("svg").getAttribute("class") || "" : ""));
      if (x) x.click();
      await sleep(500);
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
    for (const c of cfg.cards || []) {
      if (Date.now() - start > budget) { log("temps écoulé : arrêt"); break; }
      const res = { rarity: c.rarity, name: c.name, status: "notfound", price: null, label: "" };
      results.push(res);

      const sb = searchBox();
      if (sb) { setInput(sb, c.name); await sleep(1200); }
      let card = findCard(c.name, c.rarity);
      // Sans recherche : défilement pour charger plus de cartes.
      for (let s = 0; !card && !sb && s < 10; s++) {
        window.scrollTo(0, document.documentElement.scrollHeight);
        await sleep(900);
        card = findCard(c.name, c.rarity);
      }
      if (!card) { log(`${c.name} : introuvable dans la Collection`); continue; }

      card.scrollIntoView({ block: "center" });
      if (!safeClick(card, "carte")) { res.status = "refused"; continue; }
      let tab = null;
      for (let t = 0; t < 16 && !tab; t++) { await sleep(500); tab = marketTab(); }
      if (!tab) {
        res.status = "notab";
        log(`${c.name} : onglet « Marché » introuvable`);
        if (diag++ < 2) log("fiche : " + outline(dialog() || document.body));
        await closeDetail(home);
        continue;
      }
      safeClick(tab, "onglet");
      let p = null;
      for (let t = 0; t < 16 && !p; t++) { await sleep(500); p = readPrice(dialog() || document.querySelector("main") || document.body); }
      if (/^\/marketplace/.test(location.pathname)) log(`${c.name} : le clic a mené au Marché général`);
      if (!p) {
        res.status = "noprice";
        log(`${c.name} : prix non repéré dans l'onglet`);
        if (diag++ < 2) log("onglet Marché : " + outline(dialog() || document.querySelector("main") || document.body));
      } else if (p.price === null) {
        res.status = "none"; res.label = p.label;
      } else {
        res.status = "ok"; res.price = p.price; res.label = p.label;
      }
      progress({ done: results.length });
      await closeDetail(home);
      if (location.pathname !== new URL(home).pathname) { log("retour à la Collection impossible : arrêt"); break; }
    }
    const count = (s) => results.filter((r) => r.status === s).length;
    log(`bilan : ${count("ok")} prix, ${count("none")} sans vente, ${count("notfound")} introuvables, ${count("notab") + count("noprice") + count("refused")} non lus`);
    report({ ok: true, url: location.href, results, trace });
  } catch (e) {
    report({ ok: false, reason: "error", error: String(e), trace, url: location.href });
  }
})(__WM_CFG__);
