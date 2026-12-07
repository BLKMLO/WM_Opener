# CLAUDE.md : mémoire du projet WM Opener

Appli Android personnelle (sideload) qui ouvre les paquets de cartes de https://www.wiki-masters.com en arrière-plan,
et relève leur prix sur le Marché. Réponses en français. Préférences de l'utilisatrice : ne jamais inventer de chiffre,
signaler les données manquantes, citer les sources. Elle veut des textes **courts** (journal, notes, MD).

## Le site (constaté)
- Next.js sur Vercel, auth Supabase en cookies. Connexion avec captcha Turnstile : l'utilisatrice se connecte dans la WebView.
- Règles du site (/rules §3) : bots interdits ; l'utilisatrice connaît le risque. **Ne pas contourner** la vérification
  « On vérifie que tu es bien humain » (attente passive 45 s puis arrêt). Ne pas sonder l'API Supabase : on pilote l'UI.
- `/pulls` : « Ouvrir », compteur « X / 10 paquets disponibles ». Ouverture : carrousel « Carte i / 5 », badge
  `style="background-color: var(--color-rarity-xx)"` (C, PC, R, SR, UR, L ; ordre supposé), nom en `<h3>`,
  « Continuer » après l'animation, flèche ›, « Encore N cartes », étoile favoris (jamais cliquée).
- Animations en Web Animations (Motion) : figées dans une WebView sans écran, d'où `background.js`.
- `/collection` : recherche « Rechercher par titre ou catégorie... », fiche en feuille (hors `main`, sans role=dialog),
  onglets Détails / Marché / Cadre, bouton « Fermer ». Onglet Marché, textes réels : « PRIX MOYEN · COMMUN 9 Pas de vente
  cette semaine · dernier prix : sem. du 9 nov. PLUS BAS 9 … », « Aucune vente pour l'instant. », SR : « PRIX MOYEN ·
  SUPER RARE 38 Sem. du 23 nov. × ».
- Couleurs du site : raretés C #b8f2d5, PC #b1cff2, R #c6a7f2, SR #ed6fa3, UR #fa9931, L #ffe144.

## Code (app/src/main)
- `assets/opener.js` : ouverture (regex open/follow/exclude), lecture des cartes, `trace`, rapport via `WMBridge`.
- `assets/background.js` : WebView cachée seulement : page « visible », rAF doublé, animations terminées, images
  chargées tout de suite, son coupé.
- `assets/market.js` : prix depuis la Collection (recherche, fiche, onglet Marché, fermeture), 2e essai des ratés,
  `progress({done,total,retry})`.
- `AutoOpener.kt` : WebView, `Bridge`, `runHeadless` / `readMarket` (WebView détruite dans un `finally`), `record`
  (journal : détail seulement si passage anormal), verrou `busy`.
- `OpenerWorker.kt` : WorkManager (périodique ≥ 15 min, chaîne pour 10 min + garde 1 h, passage unique, relevé
  `wm_market`). Verrou pris : `Result.retry()`. Premier plan `dataSync`.
- `Notifs.kt` : canaux status / run / result / rare. Tout passe par `post()`. Permanente = notification standard,
  2 lignes, anneau des raretés du jour en grande icône (`rarityRing`), sans boutons.
- `Market.kt` : `prices.json` (v = prix, -1 aucune vente, -2 illisible relu jusqu'à 4 fois). `History.kt` : `history.json`.
- `Prefs.kt` : réglages, dont `theme` (noir | beige | systeme).
- `MainActivity.kt` : onglets Jeu / Auto / Historique, vues natives. Thème : `attachBaseContext` force le mode nuit
  (Noir = `values-night`, Beige = `values`). Tous les réglages sont dans l'onglet Auto.

## Build, tests, release
- SDK `/opt/android-sdk` (platforms;android-35, build-tools;35.0.0). `local.properties` non versionné.
- `./gradlew assembleRelease testDebugUnitTest recordRoborazziDebug lintDebug`. Captures → `docs/screenshots/`,
  rendu des notifications → `app/build/notifications.png` (approximatif).
- Scripts JS : maquettes Playwright dans le scratchpad (non versionnées).
- Release : incrémenter `versionCode`/`versionName`, ajouter une section courte en tête de `RELEASE_NOTES.md`, pousser,
  puis `gh api -X POST repos/blkmlo/wm_opener/actions/workflows/build.yml/dispatches -f ref=<branche>
  -f 'inputs[release]=vX.Y.Z'` (le push de tags est refusé ; le workflow crée tag et release, signée avec les secrets
  `WM_KEYSTORE_*`). Dépôt public : jamais de keystore commité.

## Historique (résumé)
- 1.0–1.1 : première version, notifications, historique, Diagnostic, bord à bord.
- 1.2–1.3 : attente de « Continuer », carrousel (flèche, glissement), vérification du site attendue sans contournement.
- 1.4 : `background.js` (page cachée réanimée), rechargement si la carte ne charge pas, son coupé.
- 1.5.0–1.5.3 : prix sur le Marché (fiche de la carte, onglet Marché), 60 cartes par relevé.
- 1.5.4 : « ? » relus, recherche attendue 8 s, alerte UR/L, réglages regroupés dans Auto.
- 1.5.5 : barre de progression du relevé ; passage reporté si le verrou est pris.
- 1.5.6 : WebView détruite si la tâche est arrêtée ; « Prix moyen — » n'est plus lu comme 0 W.
- 1.6.0 : thèmes Noir / Beige / téléphone (plus de vert), notification standard avec anneau des raretés (l'utilisatrice
  a trouvé moches la version à boutons de la 1.5.5 et la carte sombre de la 1.5.6), journal et MD raccourcis.

## Pistes
- Ajuster `market.js` d'après les comptes rendus « Dernier relevé › » de l'utilisatrice.
- Regex par défaut à revoir si le Diagnostic montre d'autres libellés.
