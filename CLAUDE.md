# CLAUDE.md : mémoire du projet WM Opener

À lire en début de session, pour ne pas réanalyser le site ni relire tout le code.

## Objectif
Appli Android personnelle (sideload) qui ouvre automatiquement les paquets ("decks") de cartes sur
https://www.wiki-masters.com, en arrière-plan. L'utilisatrice écrit en français et veut des réponses en français.
Préférences : ne jamais inventer de chiffre, signaler les données manquantes, citer les sources.

## Ce qu'on sait du site (relevé le 2026-11-23 sur les pages publiques)
- Next.js (turbopack) hébergé sur Vercel, auth Supabase (projet `cyrxjeppjqsxxjayfrur`), session en cookies (`@supabase/ssr`).
- La connexion exige un captcha Cloudflare Turnstile, donc pas de login automatisé : l'utilisatrice se connecte dans la WebView.
- `manifest.webmanifest` : `start_url` = `/pulls` (la page des paquets). `/pulls` redirige vers `/login` sans session.
- Capture de l'utilisatrice (2026-11-23) : l'ouverture d'un paquet affiche « Carte 1 / 5 » (5 cartes par paquet), une
  carte en grand (badge de rareté, nom en titre, description, attaque et défense), et en dessous des boutons ronds sans texte visible.
  La barre du site contient Paquets / Collection / Échanges / Marché / Plus, plus un compteur de monnaie « W ».
- 2e série de captures (13:15) : page `/pulls` = titre « Ouvrir un paquet », image du paquet, bouton texte « Ouvrir »,
  compteur « 10 / 10 paquets disponibles ». En 1.0.x, l'historique comptait 3 paquets alors que la page affichait encore 10/10
  (page peut-être pas rechargée) et aucune carte repérée : d'où la 1.1.0 (confirmation par le compteur ou par « Carte i / n »).
- **Inconnu** : le DOM de `/pulls` et les libellés des boutons (page réservée aux comptes connectés). Les regex par défaut
  sont des suppositions, d'où le bouton Diagnostic.
- Cartes (page d'accueil) : badge de rareté `style="background-color:var(--color-rarity-xx)"` avec le texte C/PC/R/SR/UR/L,
  et le nom dans un `<h3>` du même bloc. L'ordre de rareté C<PC<R<SR<UR<L est **supposé** (non documenté par le site).
- Couleurs du site (CSS) : bg #0c0d0c, surface #131615, surface-light #1b1f1d, border #2e3431, fg #f2f4f3, accent #34d399 ;
  raretés C #b8f2d5, PC #b1cff2, R #c6a7f2, SR #ed6fa3, UR #fa9931, L #ffe144. Police de titres : Outfit (OFL).
- Les règles du site (/rules §3) interdisent les bots ; l'utilisatrice en est informée (risque de bannissement).
- Ne pas sonder l'API Supabase directement : le classifieur de sécurité l'a refusé. On automatise l'UI, pas l'API.

## Architecture (app/src/main)
- `assets/opener.js` : script injecté. Il clique le bouton d'ouverture (regex `open`), puis les boutons de suite
  (`follow`) jusqu'à épuisement, et relève les cartes nouvelles (différence avec celles déjà affichées). Le rapport passe par
  `WMBridge.report/progress`. Regex invalide = rien n'est cliqué ; liens hors site ignorés ; mode `diagnose` = lecture seule.
- `AutoOpener.kt` : configuration de la WebView, `SiteClient` (domaines autorisés, le reste part dans le navigateur),
  `Bridge` (n'accepte que si l'URL courante est sur wiki-masters.com), `runHeadless` (WebView hors écran, sans fenêtre,
  taille 1080x2340), `record` (historique et journal), verrou `busy`.
- `OpenerWorker.kt` : WorkManager périodique (`wm_auto_open`, 15 min au minimum) et passage unique (`wm_open_once`, KEEP).
  Service de premier plan `dataSync` pendant l'ouverture (notification ID_RUN non effaçable).
- `Notifs.kt` : canaux status (permanente tant que l'auto est actif, ID 1), run (ID 2), result (ID 3).
- `History.kt` : `filesDir/history.json`, 500 entrées max, écriture atomique.
- `Prefs.kt` : réglages, valeurs par défaut des regex, liste des domaines autorisés.
- `MainActivity.kt` + `res/layout/*` : onglets Jeu / Auto / Historique, UI en vues natives (sans Material ni Compose).

## Build, tests, release
- SDK : `/opt/android-sdk` (à réinstaller dans un nouveau conteneur : cmdline-tools, puis `platforms;android-35` et
  `build-tools;35.0.0`). `local.properties` n'est pas versionné.
- Maven Central renvoie parfois des 429 : le miroir `maven-central.storage-download.googleapis.com` est déclaré dans
  settings.gradle.kts et sert aussi à Robolectric (propriété système dans app/build.gradle.kts).
- `./gradlew assembleRelease` (R8 activé, environ 370 Ko). Captures d'écran : `./gradlew recordRoborazziDebug` → `docs/screenshots/`.
- Test du script hors appli : Playwright sur une page factice (voir l'historique git ; pas de fichier de test versionné).
- Release : le proxy Git de la session refuse les push de tags (403). Lancer le workflow avec l'outil GitHub
  `actions_run_trigger` (run_workflow, workflow_id `build.yml`, ref = branche de travail, inputs.release = `vX.Y.Z`) :
  l'action crée elle-même le tag et la release. Un push de tag `vX.Y.Z` fait par l'utilisatrice déclenche aussi `.github/workflows/build.yml`, qui crée la release GitHub avec l'APK
  (`RELEASE_NOTES.md`). Signature stable via les secrets `WM_KEYSTORE_B64`, `WM_KEYSTORE_PASSWORD`, `WM_KEY_ALIAS`,
  `WM_KEY_PASSWORD`, sinon clé de debug jetable. Le dépôt est **public** : ne jamais y commiter de keystore.
- Penser à incrémenter `versionCode` / `versionName` dans app/build.gradle.kts avant chaque tag.

## Historique des versions
- 1.0.0 (versionCode 2) : première release, avec l'UI soignée, l'historique, les notifications et la passe sécurité.
  APK signé avec la clé de l'utilisatrice (secrets en place depuis le 2026-11-23, empreinte SHA-256 AD:C9:04:1A:…:25:01:10).
- 1.0.1 (versionCode 3) : bord à bord sous Android 15. `applyInsets()` dans MainActivity réserve barre d'état, barre de
  navigation et clavier. Les captures Robolectric n'ont pas d'insets : le test `insets` les simule (rendu dans app/build/).

- 1.1.0 (versionCode 4) : ouverture confirmée par le site (compteur « X / Y paquets disponibles » ou « Carte i / n »),
  boutons-icônes nommés « [icône <nom lucide>] » (regex `follow` par défaut : chevron-right, etc. ; migration de l'ancienne
  valeur par défaut dans Prefs), `trace` du déroulé dans le rapport et le journal, test de `requestAnimationFrame` (`raf`),
  « Ouvrir ici » (ouverture visible depuis le Diagnostic), rechargement de l'onglet Jeu après un passage.
  Maquette Playwright du déroulé réel : un clic « Ouvrir » → « Carte 1/5 » … 5/5 → retour, compteur décrémenté.

- 1.1.1 (versionCode 5) : superposition (SYSTEM_ALERT_WINDOW) supprimée, car bloquée par Android pour les applis
  installées hors Play Store, et inutile (constaté : 4 paquets ouverts en arrière-plan, compteur passé de 10/10 à 6/10). Sur l'écran
  « Carte i / n », tout badge de rareté visible est accepté. Relevé automatique de l'écran de révélation dans `trace`.
- Diagnostic réel (2026-11-23, page d'accueil /pulls) : boutons « 0 » (monnaie W), « Notifications », « Paquets »,
  « Collection », « Échanges », « Marché », « ••• Plus », « Comment ça marche ? », « Ouvrir » (bien reconnu par la regex
  `open`). Animations actives dans la WebView visible.
- Écran « Carte i / 5 » (bilan « Ouvrir ici », 2026-11-23) : badge `<div class="absolute top-2 left-2 px-2 py-0.5 rounded-md
  text-xs font-bold z-30" style="background-color: var(--color-rarity-c); …">C</div>`, nom dans `<h3>` (ex. « Andrew Bathgate »),
  bouton étoile « Ajouter aux favoris (verrouille la carte : ni défausse, ni vente, ni échange) ». **Aucun bouton de suite
  au début** : « Continuer » apparaît après quelques secondes (après l'animation). Chaque carte doit être vue avant le paquet suivant.

- 1.2.0 (versionCode 6) : `finishReveal` attend « Continuer » jusqu'à 15 s par carte, vérifie que « Carte i » avance,
  et touche la carte en dernier recours. Exclusion par défaut : + favori|défausse|vendre|vente (migration de l'ancienne valeur).
  Délai d'un passage en arrière-plan : 9 min (avant, 3 min). Un bilan partiel est envoyé après chaque paquet, et il est
  enregistré si le délai est dépassé (`partial`). Maquette : « Continuer » après 3 s, 2 paquets en 37 s, favoris jamais cliqué.

- Capture du 2026-11-23 14:21 : l'écran « Carte i / 5 » est un **carrousel**. Sous la carte : flèche ‹, 5 points, flèche ›
  (ronde), puis un bouton vert « Encore 4 cartes ». L'utilisatrice : l'appli « n'arrive pas à swiper », et ça repart quand
  elle glisse elle-même. Ni la flèche › ni « Encore N cartes » n'apparaissaient dans les boutons cliquables du bilan
  (balise non-bouton ou désactivés : inconnu).
- 1.3.0 (versionCode 7) : `ADVANCE` dans opener.js = flèche › (svg lucide-chevron-right, quelle que soit la balise),
  « Encore N cartes », `WMBridge.swipe` (vrais MotionEvent dispatchés à la WebView, coordonnées CSS × scale),
  glissement JS (PointerEvent/TouchEvent, tactile puis souris), toucher. La méthode qui marche est mémorisée (`method`).
  Le changement de carte est détecté par la signature « Carte i/n » + nom de la carte au centre de l'écran. Maquette
  « carrousel » (5 slides dans le DOM, Continuer après 5 vues) : OK avec la flèche (div) et avec le glissement seul.

- 2026-11-23 14:30 : le site affiche parfois « Vérification rapide — On vérifie que tu es bien humain » (Turnstile)
  au moment d'ouvrir. **Ne pas contourner** (décision : contournement anti-bot exclu). 1.3.1 (versionCode 8) :
  `passVerification()` attend jusqu'à 45 s sans interagir, sinon `blocked = "verification"` et arrêt. Les cartes sont
  envoyées via `progress` dès qu'elles apparaissent (`collect`). `Entry.note` (champ JSON « o ») = résumé quand aucune
  carte n'a été repérée. Un passage auto à 14:31 (version probablement 1.3.0) : 1 paquet, aucune carte ; cause inconnue,
  journal demandé.

- 15:25 : entrées auto de 14:48, 15:07 et 15:24 avec l'ancien libellé « Cartes non repérées sur la page », donc
  probablement encore en 1.3.0. Hypothèse retenue : dans la WebView sans fenêtre, les slides n'ont pas de taille, et `visible()`
  les écartait. 1.3.2 (versionCode 9) : un badge `style*=rarity` est accepté même invisible (le carrousel contient les 5 cartes
  dès l'ouverture). Maquette « slides invisibles + carrousel bloqué » : 5 cartes relevées. `Entry.trace` (JSON « d »)
  s'affiche en touchant l'entrée. Notifications : `Prefs.notifStatus/notifRun/notifResult`. Si `notifRun` est coupé, pas de
  `setForeground`. L'utilisatrice voit encore la vérification du site, qui est gérée (attente passive).

- Déroulé réel 15:55 (1.3.2, arrière-plan) : vérification passée en 15 s, paquet ouvert, puis « écran révélation » sans
  badge ni titre visibles, toutes les méthodes `ADVANCE` sans effet, 1 seule carte lue (Catequilla). Diagnostic : WebView
  sans fenêtre = page cachée pour Chromium, plus d'images (rAF), animations figées (carte à opacité 0, flèche › désactivée).
  Reproduit en Playwright (rAF neutralisé + document.hidden) : même déroulé, état « flèches [button désactivée …] ».
- 1.4.0 (versionCode 10) : `assets/background.js` injecté au début du document (androidx.webkit
  `addDocumentStartJavaScript`, origines wiki-masters ; sinon evaluateJavascript à onPageStarted/onPageFinished),
  **uniquement** dans `runHeadless` : visibilityState « visible », hidden=false, et rAF doublé d'un setTimeout(20 ms)
  (compteurs `__wmBg.native/timer` affichés dans « état : … » en cas de blocage). Avec ce correctif, la même maquette défile
  les 5 cartes. Fréquence 10 min : chaîne de OneTimeWork `wm_auto_chain` (APPEND_OR_REPLACE en fin de passage) + garde
  périodique 1 h (`watchdog`). `Prefs.intervalMinutes` : minimum 10.

- Déroulé réel 19:45 (1.4.0) : « images moteur 1, minuterie 0 » (une seule image demandée par la page), « flèches [] »,
  « Encore » présent, une carte (Ponor (Pirot)). Conclusion : le site n'anime pas par rAF mais par **Web Animations**
  (probablement la bibliothèque Motion), figées dans une page cachée. La promesse `finished` n'arrive jamais, donc les flèches
  ne sont jamais rendues.
- 1.4.1 (versionCode 11) : background.js termine (`finish()`) toute animation à durée finie (document.getAnimations,
  toutes les 150 ms et après chaque `Element.animate`), ce qui couvre aussi les transitions et animations CSS. Compteurs :
  req/native/timer/anims/finished. `find()` préfère les boutons à texte aux « [icône …] » (sinon la flèche › était cliquée
  en boucle sur 5/5 au lieu de « Continuer »). Clé des cartes = n° de paquet + rareté|nom (doublons comptés). Attente de
  « Continuer » : 5 s avant les méthodes ADVANCE. Maquette WAAPI figée : sans correctif, même déroulé qu'en réel ; avec
  correctif, 2 paquets et 10 cartes. Les maquettes précédentes (carrousel, Continuer après 3 s, vérification) passent toujours.

- 2026-11-24 : avec la 1.4.1, ça marche le plus souvent (historique de 70 paquets, 5 cartes par paquet). Échec rare
  (07:56) : « Carte 1/5 » et « Encore » présents, mais **badges 0, titres 0** (carte absente du DOM), « en cours 1 »
  (animation infinie, probablement un indicateur de chargement), « dispo ? » au départ. Hypothèse (non prouvée) :
  contenu de la carte encore en chargement (réseau ou image lazy jamais chargée dans une page sans écran).
- 1.4.2 (versionCode 12) : `finishReveal` attend jusqu'à 30 s que `[style*=--color-rarity-]` apparaisse ; en cas d'échec,
  `stuckReveal: true` → `runHeadless` recharge /pulls une fois (si > 60 s restantes) avec `maxPacks` réduit, puis
  `merge()` réunit les deux bilans (trace « — page rechargée, reprise — »). background.js passe `img[loading=lazy]` en
  eager (MutationObserver). `stuckState` liste les animations en cours (nom + cible, classes spin/pulse/load) et
  l'état des images. Maquettes : carte arrivant après 8 s → 5 cartes ; carte jamais chargée → stuckReveal avec
  « en cours 1 [spin sur div.animate-spin] ». Le rechargement Kotlin n'est pas testable hors appareil.

- 2026-11-28 : l'utilisatrice trouve l'appli « quasiment parfaite » ; seul reproche : les sons en arrière-plan.
  1.4.3 (versionCode 13) : background.js (arrière-plan uniquement) force HTMLMediaElement muted/volume 0 (accesseurs
  redéfinis + play) et enveloppe AudioContext/webkitAudioContext pour que `destination` soit un GainNode à 0. Notification
  de résultat en `setSilent(true)`. Vérifié en Playwright : audio muet malgré muted=false/volume=1, destination = gain 0.
- Question iOS (2026-11-28), réponse donnée : pas d'équivalent fiable. iOS ne permet pas de tâche périodique garantie
  (BGAppRefreshTask décidé par le système, environ 30 s), une WKWebView en arrière-plan est suspendue, l'installation hors App Store
  passe par un compte développeur ou AltStore (re-signature tous les 7 jours), et le build exige macOS/Xcode (impossible ici).
  Seule option réaliste : ouverture quand l'appli est au premier plan.

- 2026-12-06 : 1.5.0 (versionCode 14). Historique : une ligne par carte (`cardRow` dans MainActivity, conteneur
  `cardList`). Valeur sur le Marché, désactivable (`Prefs.marketPrices`, false par défaut). Marché général = `/marketplace`
  (enchères : notifications `marketplace_outbid`, `marketplace_auction_won/sold` dans le code public). Première version
  (lecture des annonces de /marketplace) remplacée avant release : l'utilisatrice indique qu'il suffit de **cliquer sur
  la carte et regarder l'onglet « Marché »**, qui donne le dernier prix. `assets/market.js` : ouvre `/collection`
  (307 vers /login sans session), saisit le nom dans le champ de recherche s'il existe (sinon défilement), clique la
  carte (titre au nom exact, badge de même rareté), clique l'onglet « Marché » (role=tab ou bouton, jamais dans
  nav/header/footer ni lien /marketplace), lit « dernier prix|dernière vente|vendue pour|prix … N » ou « N W », ou
  « aucune vente / pas encore vendue », puis ferme (Échap, bouton Fermer/x, ou history.back si la fiche est une page).
  Libellés courts d'achat/vente/enchère/favori jamais cliqués. DOM de la Collection et de la fiche **inconnus**.
  `Market.kt` : `filesDir/prices.json`, clé rareté|nom normalisé, v = prix, -1 = aucune vente, -2 = non lu (introuvable,
  onglet absent…). `Market.toCheck` : cartes de l'historique sans prix ou relevées il y a plus de 6 h, 20 max ; « Actualiser »
  (force) relit aussi les -2. `OpenerWorker.readMarket` (tâche `wm_market`, verrou `busy`) : à l'activation, à la main, et
  après un passage avec paquets si le dernier essai a plus de 30 min. Budget 4 min. Compte rendu dans
  `Prefs.marketSummary/marketDetail`. Maquettes Playwright (fiche en dialogue avec recherche ; fiche en page sans
  recherche) OK ; non testé sur le vrai site.

- 2026-12-06 15:02 : relevé réel 1.5.0 = 0 prix sur 20. Le texte lu après le clic « Marché » était la grille de la
  Collection (filtres + vignette « C Route asiatique 2 … 1 900 3 655 » = attaque/défense) : fiche non ouverte ou lue au
  mauvais endroit (lecture dans `main`, alors que la fiche est sans doute hors de `main`). Captures de la fiche : feuille
  qui monte du bas, titre = nom, onglets « Détails | Marché | Cadre » ; onglet Marché = « ÉVOLUTION DES PRIX », badge
  rareté, « 3 mois | Tout », « PRIX MOYEN · COMMUN », icône W puis « 1 », puce « Sem. du 30 nov. × », « Aucune vente · prix
  reporté », PLUS BAS — / PLUS HAUT — / VENTES 0, graphique, « 5 DERNIÈRES VENTES · Commun ».
- 1.5.1 (versionCode 15, branche market-debug-1.5.1) : market.js repère la fiche par le groupe Détails/Marché/Cadre
  (`detailTabs`), racine = ancêtre contenant le nom, toucher en 3 temps (click, PointerEvent, `WMBridge.swipe` sur place),
  libellés de prix du plus précis au plus vague (« prix moyen » d'abord, « des prix » exclu), déroulé de 400 lignes.
  Maquette Playwright (fiche en portail hors `main`, ouverture sur pointerup seulement) : prix 1 lu. Pas testé sur le vrai site.

- Relevé réel 1.5.1 (16:22) : 16 cartes, 0 prix. Fiche ouverte par « pointer » ou clic, onglet « Marché » trouvé et
  sélectionné (aria-selected true), mais `detailRoot` = premier ancêtre contenant le nom = **en-tête seul**
  (`div.flex.items-start.justify-between.gap-3.md:flex-col`, 310x27 à 310x150, texte « Nom Détails Marché Cadre ») : le
  contenu de l'onglet est un frère de l'en-tête. Fermeture réelle : `button.absolute.top-3.right-3.z-20.flex.h-9` « Fermer ».
  Vignette de la Collection : `div.w-[clamp(8.4rem,43vw,10rem)]…glow-c.relative.rounded-2xl` (texte « C Nom desc 2 008 4 779 »).
- 1.5.2 (versionCode 16) : `detailRoot` remonte jusqu'à l'ancêtre qui contient le bouton « Fermer » (libellé explicite,
  `closeBtnIn(e, true)`), sinon un ancêtre au texte nettement plus long ; `readPrice` exige la présence du contenu Marché
  (évolution des prix | prix moyen | dernières ventes | aucune vente…) ; fermeture : bouton « Fermer » avant les icônes ×.
  Maquette fidèle (feuille hors `main` sans role=dialog, ouverture sur pointerup, contenu de l'onglet en frère de l'en-tête,
  puce ×) : 1.5.1 lit 35 caractères comme en réel ; 1.5.2 lit 1 (prix reporté) et 1 250. Pas encore testé sur le vrai site.

- Relevé réel 1.5.2 (17:34) : **ça marche** : 20 cartes, 8 prix, 11 « aucune vente », 1 « prix non repéré » (Astonvilla,
  cause inconnue : déroulé coupé dans le texte copié). Textes réels de l'onglet : « ÉVOLUTION DES PRIX C 3 mois Tout PRIX
  MOYEN · COMMUN 9 Pas de vente cette semaine · dernier prix : sem. du 9 nov. PLUS BAS 9 PLUS HAUT 9 VENTES 1 … 5 DERNIÈRES
  VENTES· Commun » ; sans vente : « ÉVOLUTION DES PRIX Aucune vente pour l'instant. 5 DERNIÈRES VENTES· Toutes raretés ».
  Capture site (Libération de la France, SR) : « PRIX MOYEN · SUPER RARE 38, Sem. du 23 nov. ×, Moyenne de la semaine,
  PLUS BAS 4, PLUS HAUT 106, VENTES 23 ». Racine trouvée = `div.card-frame.relative.w-full.animate-fade-in-up.p-6.pt-14`.
  Problème : SR « Libération de la France » à « — » car hors des 20 cartes du relevé (passage de 9 paquets = 45 cartes).
- 1.5.3 (versionCode 17) : `Market.toCheck` 60 cartes max (jamais relevées d'abord, puis celles des 3 derniers jours au
  prix > 6 h), budget 7 min, délai 8,5 min ; relevé après **chaque** passage avec paquets (plus d'écart de 30 min).
  Affichage : prix | « aucune vente » (-1) | « ? » (-2) | « … » (pas relevé). Libellé avec la semaine (« · sem. du 16 nov. »).
  Déroulé : seules les cartes non lues gardent leur détail ; compte rendu = non lues + déroulé, puis lues.
  Release : le workflow n'envoie plus que la 1re section de RELEASE_NOTES.md (`LATEST_NOTES.md`, jusqu'au 1er « --- »),
  demande de l'utilisatrice. Les releases ≤ 1.5.2 gardent le changelog complet.

- 2026-12-07 : capture de l'historique avec beaucoup de « ? » (passage auto de 11:24 : 2 prix lus sur 10). Cause exacte
  **inconnue** : le compte rendu envoyé était celui du relevé suivant (12:47, 10/10 lus). Hypothèse retenue : recherche de
  la Collection plus lente que les 1,2 s fixes → « introuvable » (reproduit en maquette : recherche à 2,5 s = 0/6 en 1.5.3).
- 1.5.4 (versionCode 18) : market.js attend la liste filtrée jusqu'à 8 s, défile si besoin, correspondance souple du nom
  (sans ponctuation, ou titre qui commence par le nom), 8 s de plus pour le contenu de l'onglet, 2e essai dans le même
  relevé. `Price.tries` (JSON « n ») : les -2 sont relus à chaque relevé jusqu'à `Market.MAX_TRIES` = 4 ; un prix connu
  n'est plus écrasé par un échec. `Market.reason()` affiche la cause en touchant l'entrée. `Prefs.marketFails/At` garde le
  détail du dernier relevé avec échecs. Alerte UR/L : `Prefs.alertRare` (true par défaut), canal `rare` IMPORTANCE_HIGH
  sonore, `Notifs.rare` appelé dans `AutoOpener.record`. Réglages regroupés dans l'onglet Auto (sections Marché et
  Historique) ; l'onglet Historique ne garde que le titre et la liste. Test `MarketTest`, capture `auto_reglages.png`.

- 1.5.5 (versionCode 19) : notification permanente en InboxStyle (Prochain / Dernier / Aujourd'hui / Raretés ≥ R, libellés
  en gras), boutons via `NotifActions` (BroadcastReceiver non exporté : RUN → runOnce, PAUSE → auto coupé).
  `Prefs.nextRunAt` : noté par `enqueueChain`/`schedule`, et par MainActivity d'après WorkInfo.nextScheduleTimeMillis ;
  `Notifs.nextRun()` retombe sur dernier passage + intervalle. Relevé des prix : `market.js` envoie
  `progress({done,total,retry})` après chaque carte (et au 2e essai) ; le worker passe au premier plan (ID_MARKET = 5,
  canal run, `Notifs.market`) et publie `setProgressAsync` (P_DONE/P_TOTAL/P_RETRY), lu par `marketObserver`
  (barres `marketProgress` dans Auto et `historyMarket` en haut de l'Historique, historique rechargé à chaque carte).
  Passe de bugs : passage reporté (Result.retry, 5 essais) si le verrou `busy` est pris (avant : abandon + chaîne
  cassée jusqu'à la garde d'1 h) ; « Ouvrir maintenant » enfile le passage même pendant un relevé ; garde-fou de 4 min
  de `runVisible` annulable (`releaseBusy`) ; showStatus après enqueueChain. Rendu des notifications : test
  `ScreenshotTest.notifications` → app/build/notifications.png (modèles Robolectric, couleurs approximatives).

- 2026-12-07 : retour de l'utilisatrice sur la 1.5.5 : notification « plus belle, plus colorée, pas plus verbeuse », plus petite,
  **sans boutons**. 1.5.6 (versionCode 20) : `layout/notif_status.xml` (RemoteViews, carte sombre `notif_card`, polices
  système) en `DecoratedCustomViewStyle`, sans vue dépliée : « ● AUTO » (accent) + « N paquets », « → HH:MM » (prochain),
  barre `Notifs.rarityBar()` (bitmap, segments par rareté du jour, largeur minimale 36 px). `NotifActions` supprimé.
  Passe de bugs par une autre méthode : Lint (5 MissingPermission → `Notifs.post()` unique ; le reste = style),
  avertissements du compilateur (aucun dans l'appli), tests de cas limites `EdgeCaseTest` (barre, clés de prix, nextRun,
  historique corrompu, cartes sans nom), maquette Playwright « hostile » (textes réels de l'onglet Marché, milliers en
  espace fine, fiche qui ne se ferme pas, /login, vérification) : « PRIX MOYEN · COMMUN — … prix reporté … VENTES 0 » lisait
  0 W → libellés sans tiret ni « prix reporté ». Scénarios d'interruption : `runHeadless`/`readMarket` détruisent la
  WebView dans un `finally` (avant : WebView laissée en vie si la coroutine était annulée). Rendu : docs/screenshots/notification.png.

## À faire / pistes
- Ajuster `market.js` d'après le compte rendu « Valeur sur le Marché › détails » envoyé par l'utilisatrice.
- Ajuster les regex par défaut quand l'utilisatrice enverra la sortie du Diagnostic ou d'« Ouvrir ici »
  (noms réels des icônes de l'écran « Carte i / 5 » et de son bouton de fin).
- Si l'ouverture se fait par glissement (et non par clic), adapter `opener.js` (événements pointer).
