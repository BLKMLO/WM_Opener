// Lecture du Marché (wiki-masters.com/marketplace), en lecture seule : aucun clic.
//
// Ce qu'on sait (2026-12-06) : le Marché est à /marketplace (réservé aux comptes connectés) et
// fonctionne par enchères (notifications « marketplace_outbid », « auction_won », « auction_sold »
// dans le code public du site). Sa mise en page n'a jamais été vue : les règles ci-dessous sont
// des suppositions, et le rapport contient un échantillon de la page pour les ajuster.
//
// Pour chaque badge de rareté (style var(--color-rarity-xx), comme sur les autres pages) :
//   annonce = plus grand bloc parent qui ne contient que ce badge ;
//   nom = premier titre du bloc ;
//   prix = 1) nombre suivi de « W », 2) nombre après un libellé (prix, enchère, mise, offre…),
//          3) nombre seul à côté d'une icône de pièce. Sinon : pas de prix (jamais deviné).
(async function (cfg) {
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const report = (o) => { try { window.WMBridge.report(JSON.stringify(o)); } catch (e) {} };
  const trace = [];
  const log = (s) => { trace.push(s); if (trace.length > 40) trace.shift(); };
  const clean = (s) => (s || "").replace(/[\s  ]+/g, " ").trim();
  const pageText = () => clean(document.body && document.body.innerText);

  const RARITY = /^(C|PC|R|SR|UR|L)$/;
  const badges = () => [...document.querySelectorAll("div,span")].filter((b) =>
    !b.children.length && RARITY.test((b.textContent || "").trim()) &&
    /rarity/i.test((b.getAttribute("style") || "") + " " + (b.getAttribute("class") || "")));

  // « 1 250 », « 1.250 », « 1,2k » → entier ; null si illisible.
  const num = (s) => {
    const k = s.match(/^(\d+(?:[.,]\d+)?)\s*k$/i);
    if (k) return Math.round(parseFloat(k[1].replace(",", ".")) * 1000);
    const d = s.replace(/[\s.,  ]/g, "");
    return /^\d{1,9}$/.test(d) ? parseInt(d, 10) : null;
  };
  const NUM = "(\\d{1,3}(?:[ \\u00a0\\u202f.,]\\d{3})+|\\d+(?:[.,]\\d+)?\\s*k\\b|\\d+)";
  const LABELS = "enchère actuelle|enchere actuelle|meilleure offre|prix de départ|mise de départ|achat immédiat|prix|enchère|enchere|mise|offre|actuelle|départ|depart|achat immédiat|achat direct|acheter|buy ?now|bid|price";
  const reW = new RegExp(NUM + "\\s*W\\b");
  const reLabel = new RegExp("(" + LABELS + ")[^\\d]{0,30}?" + NUM, "i");
  const COIN = /coin|coins|wallet|currency|monnaie|piece|pièce|banknote|dollar|euro/i;

  const iconNames = (el) => [...el.querySelectorAll("svg[class*='lucide-']")]
    .map((s) => ((s.getAttribute("class") || "").match(/lucide-([a-z0-9-]+)/g) || [])
      .map((x) => x.slice(7)).filter((x) => x !== "icon").pop())
    .filter(Boolean);

  // Nombre seul dont le voisin est une icône de pièce (svg lucide ou image).
  const coinNumber = (box) => {
    for (const e of box.querySelectorAll("*")) {
      if (e.children.length) continue;
      const t = clean(e.textContent);
      if (!/^\d[\d .,  ]*k?$/i.test(t)) continue;
      const near = [e.previousElementSibling, e.nextElementSibling, e.parentElement]
        .filter(Boolean).map((n) => {
          const svg = n.tagName.toLowerCase() === "svg" ? n : n.querySelector && n.querySelector("svg,img");
          if (!svg) return "";
          return (svg.getAttribute("class") || "") + " " + (svg.getAttribute("alt") || "") + " " + (svg.getAttribute("src") || "");
        }).join(" ");
      if (COIN.test(near) && num(t) !== null) return { price: num(t), how: "icône", label: near.match(COIN)[0] };
    }
    return null;
  };

  const priceOf = (box) => {
    const text = clean(box.innerText || box.textContent);
    let m = text.match(reW);
    if (m && num(m[1]) !== null) {
      const lab = text.slice(0, m.index).match(new RegExp("(" + LABELS + ")[^\\d]{0,30}$", "i"));
      return { price: num(m[1]), how: "W", label: lab ? clean(lab[1]).toLowerCase() : "W" };
    }
    m = text.match(reLabel);
    if (m && num(m[2]) !== null) return { price: num(m[2]), how: "libellé", label: clean(m[1]).toLowerCase() };
    return coinNumber(box);
  };

  // On remonte tant que le parent ne contient pas d'autre badge, ni la barre du site (compteur W).
  const listingOf = (badge, all) => {
    let box = badge.parentElement;
    for (;;) {
      const p = box.parentElement;
      if (!p || p === document.body || p.tagName === "MAIN" || p.querySelector("nav,header")) break;
      if (all.filter((x) => p.contains(x)).length > 1) break;
      box = p;
    }
    return box;
  };

  // Plan d'un bloc, pour le diagnostic : texte, icônes, images.
  const outline = (el, max) => {
    const imgs = [...el.querySelectorAll("img")].slice(0, 4).map((i) => (i.getAttribute("alt") || "") + " " + (i.getAttribute("src") || "").slice(0, 50));
    return `<${el.tagName.toLowerCase()} class="${(el.getAttribute("class") || "").slice(0, 60)}"> texte « ${clean(el.innerText || el.textContent).slice(0, max)} »` +
      ` icônes ${JSON.stringify(iconNames(el).slice(0, 10))} images ${JSON.stringify(imgs)}`;
  };

  const verifying = () => /vérification rapide|bien humain|verify (that )?you are human/i.test(pageText());

  try {
    if (/^\/(login|signup|inscription)/.test(location.pathname)) return report({ ok: false, reason: "login", url: location.href });
    if (!/^\/marketplace/.test(location.pathname)) return report({ ok: false, reason: "page", url: location.href });

    for (let t = 0; t < 45 && verifying(); t++) await sleep(1000);
    if (verifying()) return report({ ok: false, reason: "verification", url: location.href, trace });

    // Attente des annonces (au plus 25 s), puis défilement tant que de nouvelles arrivent.
    let n = 0, stable = 0;
    for (let t = 0; t < 50 && stable < 6; t++) {
      await sleep(500);
      const k = badges().length;
      if (k > 0 && k === n) stable++; else stable = 0;
      n = k;
    }
    log(`annonces au chargement : ${n}`);
    for (let s = 0; s < 8 && n > 0; s++) {
      window.scrollTo(0, document.documentElement.scrollHeight);
      document.querySelectorAll("main,[class*='overflow-y']").forEach((e) => { e.scrollTop = e.scrollHeight; });
      await sleep(1500);
      const k = badges().length;
      if (k <= n) break;
      log(`défilement ${s + 1} : ${k} annonces`);
      n = k;
    }

    const listings = [];
    let unpriced = 0;
    const samples = [];
    const all = badges();
    all.forEach((b) => {
      const box = listingOf(b, all);
      const h = box.querySelector("h1,h2,h3,h4");
      const name = h && clean(h.textContent);
      if (!name) return;
      const p = priceOf(box);
      if (samples.length < 2) samples.push(outline(box, 300));
      if (!p) { unpriced++; return; }
      listings.push({ rarity: b.textContent.trim(), name, price: p.price, how: p.how, label: p.label });
    });

    const hows = {};
    listings.forEach((l) => { hows[l.how + " « " + l.label + " »"] = (hows[l.how + " « " + l.label + " »"] || 0) + 1; });
    if (Object.keys(hows).length) log("prix trouvés par : " + JSON.stringify(hows));
    if (!badges().length) {
      // Aucune carte reconnue : description de la page pour comprendre sa structure.
      log("titres : " + JSON.stringify([...document.querySelectorAll("h1,h2,h3")].slice(0, 8).map((h) => clean(h.textContent).slice(0, 40))));
      log("champs : " + JSON.stringify([...document.querySelectorAll("input,select")].slice(0, 6).map((i) => i.getAttribute("placeholder") || i.name || i.type)));
      log("texte : « " + pageText().slice(0, 500) + " »");
    }
    report({ ok: true, url: location.href, seen: badges().length, unpriced, listings, samples, trace });
  } catch (e) {
    report({ ok: false, reason: "error", error: String(e), trace, url: location.href });
  }
})(__WM_CFG__);
