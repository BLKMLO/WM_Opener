## WM Opener 1.5.6

- **Notification permanente plus petite et colorée** : une seule ligne (« ● AUTO  4 paquets », heure du prochain passage) et une barre aux couleurs des raretés obtenues aujourd'hui. Plus de boutons, plus de texte déplié.
- Corrections trouvées par une nouvelle passe (analyse Lint, tests de cas limites, maquette « hostile » du site) :
  - Si Android arrêtait un passage en cours, la page cachée continuait de tourner sans rien enregistrer, et un autre passage pouvait démarrer en même temps. Elle est maintenant fermée dans tous les cas.
  - Prix : une fiche affichant « Prix moyen — » avec « prix reporté » aurait donné « 0 W » au lieu d'« aucune vente ».
  - Barre des raretés : une Légendaire au milieu de nombreuses communes restait visible (largeur minimale par rareté).
  - Toutes les notifications passent par une seule fonction qui vérifie l'autorisation (5 alertes Lint levées).

---

## WM Opener 1.5.5

- **Notification permanente redessinée** : repliée, elle donne le prochain passage et les paquets du jour. Dépliée : prochain passage, dernier passage (« 13:50 · 2 paquets, 10 cartes »), bilan du jour, raretés obtenues (« 1 L · 1 UR · 2 SR »). Deux boutons : **Ouvrir maintenant** et **Pause**.
- **Barre de progression du relevé des prix** : dans une notification (« 12 / 40 cartes », puis « 2e essai »), dans l'onglet Auto (section Marché) et en haut de l'Historique. Les prix s'affichent au fur et à mesure de la lecture.
- Corrections :
  - Un passage auto qui tombait pendant un relevé des prix était abandonné, et les passages rapprochés (10 min) pouvaient s'arrêter jusqu'à 1 h. Il est maintenant reporté de quelques minutes.
  - « Ouvrir maintenant » ne faisait rien pendant un relevé des prix. Le passage est maintenant lancé juste après.
  - Après « Ouvrir ici », un garde-fou pouvait libérer 4 min plus tard le verrou d'un passage en arrière-plan, et deux ouvertures pouvaient alors tourner en même temps.
  - « Actualiser » pendant un relevé n'affichait rien. Un message le signale maintenant.

---

## WM Opener 1.5.4

- **Moins de « ? » dans les prix** : quand la recherche de la Collection mettait plus d'1,2 s à répondre, la carte était déclarée introuvable. L'appli attend maintenant jusqu'à 8 s que la liste se mette à jour, fait défiler si besoin, et accepte un titre au nom légèrement différent (ponctuation, compteur). Le contenu de l'onglet « Marché » a aussi 8 s de plus pour charger.
- **Deuxième essai** dans le même relevé pour chaque carte non lue.
- **Les « ? » sont relus automatiquement** aux relevés suivants (jusqu'à 4 fois). Avant, ils attendaient 6 h ou le bouton « Actualiser ». Un prix déjà connu n'est plus remplacé par « ? » après un échec passager.
- La cause d'un « ? » est affichée en touchant l'entrée (introuvable, fiche non ouverte, prix non repéré), et « Dernier relevé › » garde le détail du dernier relevé qui a eu des échecs.
- **Alerte carte UR ou L** (onglet Auto › Notifications, activée par défaut) : notification sonore avec le nom des cartes.
- **Tous les réglages dans l'onglet Auto** : « Valeur sur le Marché » (interrupteur et dernier relevé) et « Effacer l'historique » ont quitté l'onglet Historique, qui ne montre plus que les cartes.

---

## WM Opener 1.5.3

- **Toutes les cartes d'un passage ont leur prix** : le relevé est lancé après chaque passage qui ouvre des paquets (avant : au plus toutes les 30 min) et traite jusqu'à 60 cartes (avant : 20), les nouvelles d'abord. Avec 9 paquets (45 cartes), une partie restait sans prix, comme « Libération de la France ».
- **Affichage plus clair** à droite de chaque carte : le prix en W, « aucune vente » (carte jamais vendue dans sa rareté), « … » (pas encore relevée), « ? » (fiche illisible). Avant, ces trois cas affichaient tous « — ».
- **Semaine du prix** : quand la semaine en cours n'a pas eu de vente, le site affiche le prix de la dernière semaine avec ventes ; l'appli le note (ex. « prix moyen · sem. du 16 nov. »), visible en touchant une entrée.
- **Compte rendu plus court** (« détails › Copier ») : les cartes non lues et leur déroulé viennent en premier ; le déroulé des cartes lues n'est plus recopié.
- Les notes de chaque release GitHub ne contiennent plus que la dernière version.

---

## WM Opener 1.5.2

- **Prix du Marché enfin lus** : en 1.5.1, la fiche s'ouvrait et l'onglet « Marché » était bien sélectionné, mais l'appli lisait le prix dans l'en-tête de la fiche (nom + « Détails / Marché / Cadre ») au lieu du contenu de l'onglet, placé juste à côté. Elle lit maintenant toute la fiche, jusqu'à son bouton « Fermer ».
- Le prix n'est lu qu'une fois le contenu de l'onglet Marché affiché (« Évolution des prix », « Prix moyen »…), pour ne jamais prendre un nombre de l'onglet Détails (attaque, défense).
- Fermeture : le bouton « Fermer » de la fiche passe avant les icônes « × » (la puce « Sem. du 30 nov. × » de l'onglet Marché n'est plus prise pour la fermeture).

---

## WM Opener 1.5.1 (diagnostic du Marché)

- **Ouverture de la fiche** : l'appli repère maintenant la fiche à ses onglets « Détails / Marché / Cadre » (et plus seulement une fenêtre de dialogue). Si un simple clic ne l'ouvre pas, elle essaie un toucher simulé, puis un vrai toucher Android.
- **Lecture du prix** : le prix est lu dans la fiche elle-même, sous « Prix moyen ». Quand la semaine n'a pas eu de vente, le prix reporté est gardé et signalé « aucune vente, prix reporté ». Le titre « Évolution des prix » n'est plus pris pour un prix.
- **Déroulé très détaillé** (version de diagnostic) : pour chaque carte, la recherche, l'élément touché, la méthode qui a ouvert la fiche, l'onglet trouvé et le texte lu. « Valeur sur le Marché › détails › Copier » pour l'envoyer.

---

## WM Opener 1.5.0

- **Historique plus lisible** : une ligne par carte (rareté, puis nom), au lieu de toutes les cartes à la suite.
- **Valeur sur le Marché** (expérimental, désactivée par défaut ; interrupteur en haut de l'onglet Historique) : à droite de chaque carte, son dernier prix. L'appli ouvre la Collection en arrière-plan, touche la carte, puis l'onglet « Marché » de sa fiche, et lit le prix. Aucun achat, aucune vente, aucune enchère.
  - « — » : prix pas encore relevé, carte jamais vendue, ou fiche illisible (le détail s'affiche en touchant une entrée). Un prix grisé a plus de 24 h.
  - Relevé à l'activation, puis après un passage qui ouvre des paquets (au plus toutes les 30 min, 20 cartes au plus, les plus récentes d'abord). Un prix est relu au bout de 6 h. « détails › Actualiser » lance un relevé à la main.
  - La Collection et la fiche d'une carte n'ont jamais été vues (pages réservées aux comptes connectés) : la lecture repose sur des suppositions. « détails › » montre ce qui a été lu, carte par carte, et décrit la page en cas d'échec. À envoyer si les prix manquent ou sont faux.

---

## WM Opener 1.4.3

- **Silence en arrière-plan** : la page invisible ne joue plus aucun son (tirage, cartes…). Les éléments audio sont forcés en muet et le son Web Audio passe par un volume à zéro. L'onglet Jeu garde ses sons.
- **Notification « paquets ouverts » silencieuse** : plus de son ni de vibration.

---

## WM Opener 1.4.2

- **Carte pas encore chargée** : quand l'écran « Carte 1 / 5 » s'affiche avant la carte elle-même (réseau lent, image en cours de chargement), l'appli attend jusqu'à 30 s qu'elle arrive au lieu d'abandonner.
- **Rechargement de secours** : si l'écran des cartes reste bloqué malgré tout, la page est rechargée une fois et l'ouverture reprend. Le déroulé l'indique (« page rechargée, reprise »).
- **Images** : en arrière-plan, les images à chargement différé (« lazy ») sont chargées immédiatement. Une page sans écran ne les aurait jamais chargées.
- Le déroulé, en cas de blocage, indique aussi ce qui tourne encore (indicateur de chargement…) et l'état des images.

---

## WM Opener 1.4.1

- **Une seule carte par paquet en arrière-plan** : le site anime l'arrivée des cartes avec les animations natives du navigateur, qui restent figées dans une page cachée. Les flèches n'apparaissaient donc jamais. En arrière-plan, l'appli termine maintenant chaque animation dès qu'elle commence, et ses évènements de fin partent normalement.
- **Dernière carte** : « Continuer » est cliqué en priorité sur la flèche ›, qui ne mène plus nulle part sur la dernière carte.
- **Doublons** : une même carte tirée dans deux paquets d'un même passage compte deux fois.
- Le déroulé, en cas de blocage, détaille les animations (créées, terminées, en cours) et le nombre de badges et de titres présents.

---

## WM Opener 1.4.0

- **Défilement des cartes en arrière-plan** : la page invisible était considérée comme cachée par le moteur du navigateur, qui figeait ses animations. La carte restait transparente et la flèche › désactivée, d'où une seule carte lue par paquet. L'appli annonce désormais une page visible et relaie les animations par une minuterie quand le moteur n'en produit plus. La vérification anti-robot n'est pas touchée.
- **Fréquence de 10 min** : Android interdit les tâches périodiques de moins de 15 min. En 10 min, chaque passage programme donc le suivant, et une tâche de garde (toutes les heures) relance la chaîne si elle s'interrompt. Android peut retarder ces passages en économie d'énergie.
- En cas de blocage, le déroulé indique l'état des flèches et du bouton « Encore », ainsi que le nombre d'images d'animation produites.

---

## WM Opener 1.3.2

- **Cartes dans l'historique** : les 5 cartes du carrousel sont lues dès l'ouverture du paquet, même invisibles. En arrière-plan, la page n'est pas affichée et les cartes n'avaient pas de taille, donc l'appli les ignorait.
- **Déroulé de chaque passage** : touchez une entrée de l'historique pour voir les cartes et le déroulé pas à pas (avec un bouton Copier).
- **Notifications réglables** (onglet Auto) : permanente, pendant l'ouverture, résultats. Chacune peut être coupée sans arrêter le mode automatique. Sans la notification d'ouverture, Android peut interrompre un passage plus facilement.

---

## WM Opener 1.3.1

- **Vérification anti-robot du site** (« Vérification rapide… On vérifie que tu es bien humain ») : l'appli la reconnaît et attend qu'elle se termine d'elle-même, jusqu'à 45 s, sans jamais interagir avec elle. Si elle reste affichée, le passage s'arrête et l'historique l'indique.
- **Cartes dans l'historique** : chaque carte repérée est transmise aussitôt. Un passage interrompu (délai, vérification) garde donc les cartes déjà vues.
- Quand aucune carte n'a été repérée, l'historique en donne la raison (résumé du passage).

---

## WM Opener 1.3.0

- **Défilement des cartes** : l'écran « Carte i / 5 » est un carrousel. Pour passer à la carte suivante, l'appli essaie dans l'ordre : la flèche ›, le bouton « Encore N cartes », un vrai glissement tactile envoyé par Android (comme un doigt), un glissement simulé, puis un toucher sur la carte. La première méthode qui fonctionne est retenue pour la suite.
- Quand les 5 cartes ont été vues, l'appli clique « Continuer » et passe au paquet suivant.
- Le journal indique la méthode retenue (« avance par … »).

---

## WM Opener 1.2.0

- **Les 5 cartes de chaque paquet sont vues** : sur l'écran « Carte i / 5 », l'appli attend que le bouton « Continuer » apparaisse (jusqu'à 15 s par carte), le clique, puis passe à la carte suivante. Elle n'ouvre le paquet suivant qu'une fois les 5 cartes vues. En dernier recours, elle touche la carte.
- **Jamais de clic sur « Ajouter aux favoris »** (qui verrouille la carte), ni sur défausse ou vente : ajoutés aux boutons interdits.
- **Passages longs** : jusqu'à 9 min par passage (10 paquets × 5 cartes). Si le délai est dépassé, les paquets déjà ouverts restent dans l'historique.

---

## WM Opener 1.1.1

- **Superposition retirée** : Android la bloque pour les applis installées hors Play Store (« paramètre restreint »), et l'ouverture en arrière-plan fonctionne sans elle (vérifié : 4 paquets ouverts, compteur passé de 10 à 6). Une autorisation sensible en moins.
- **Cartes** : sur l'écran « Carte i / 5 », tout badge de rareté visible est pris en compte, même sans indice dans son style.
- **Déroulé** : la première fois que l'écran « Carte i / 5 » apparaît, ses boutons, badges et titres sont notés dans le bilan (« Ouvrir ici ») et dans le journal, pour ajuster la détection.

---

## WM Opener 1.1.0

### Corrigé
- **Faux décomptes** : un paquet n'est plus compté sur un simple clic. Il faut que le site le confirme (baisse du compteur « X / 10 paquets disponibles » ou apparition de l'écran « Carte 1 / 5 »). Un clic sans effet est signalé comme tel.
- **Écran « Carte i / 5 »** : les boutons ronds sans texte sont maintenant reconnus par leur icône (flèche « suivant »). Le bouton de fermeture (✕) n'est jamais cliqué.
- **Cartes non repérées** : la détection accepte les badges de rareté par style ou par classe.
- L'onglet Jeu se recharge après un passage en arrière-plan, pour afficher le vrai compteur.

### Nouveau
- **Diagnostic** affiche le compteur de paquets, l'écran de révélation, l'état des animations et les boutons-icônes.
- Bouton **Ouvrir ici** dans le Diagnostic : lance une ouverture dans l'onglet Jeu, sous vos yeux, avec le déroulé pas à pas.
- Journal technique : le déroulé de chaque passage et l'utilisation (ou non) de la superposition.

---

## WM Opener 1.0.1

### Correctif
- Android 15 : l'en-tête passait sous la barre d'état et les onglets sous les boutons de navigation. Les marges système sont maintenant réservées (et le clavier remonte l'écran).

Mise à jour : installez par-dessus la 1.0.0 signée (même clé, l'historique et la connexion sont conservés).

---

## WM Opener 1.0.0

Ouverture automatique des paquets wiki-masters.com en arrière-plan.

**Installation** : téléchargez `WM_Opener-vX.Y.Z.apk` ci-dessous, ouvrez-le sur le téléphone et autorisez l'installation depuis cette source.

### Contenu
- Onglets **Jeu** (le site), **Auto** (pilotage) et **Historique**.
- Mode automatique (15 min à 4 h) avec une notification permanente tant qu'il est actif, et une notification non effaçable pendant chaque ouverture.
- Historique des ouvertures avec les cartes repérées. On peut supprimer une entrée (appui long) ou tout effacer.
- Diagnostic : liste les boutons de la page et indique ceux que l'appli cliquerait.

### Sécurité
- Aucun clic sur un bouton d'achat, de monnaie premium ou de publicité (liste modifiable). Si cette liste est invalide, rien n'est cliqué.
- L'appli reste sur wiki-masters.com : les liens externes s'ouvrent dans le navigateur, et le pont JavaScript ne répond qu'au site.
- Session exclue des sauvegardes Android.

### Limites connues
- Le texte des boutons de la page des paquets n'a pas pu être vérifié (page réservée aux comptes connectés). Lancez **Diagnostic** au premier usage.
- La détection des cartes s'appuie sur la structure observée sur la page d'accueil du site. Elle est approximative.
- Android impose 15 min minimum entre deux passages automatiques, et peut les retarder en économie d'énergie.
