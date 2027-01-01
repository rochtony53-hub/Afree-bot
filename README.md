# AfreeBot

Application Android qui ouvre **AFree**, appuie sur **J'aime** et fait **défiler** les vidéos Shorts
en boucle. Aucun login : il suffit d'activer la tâche. Rien n'est envoyé hors du téléphone.

## Utilisation

1. Installez l'APK (artefact `afreebot-debug` de GitHub Actions).
2. **Licence** : collez le jeton reçu de l'administrateur puis **Activer le jeton** (voir « Licence » plus bas).
3. Ouvrez AfreeBot → **Activer l'accessibilité** → choisissez *AfreeBot* → activez.
   - Android 13+ : si l'option est grisée, *Infos de l'app* → ⋮ → **Autoriser les paramètres restreints**.
4. **Choisir l'application AFree** (détectée automatiquement si elle s'appelle « AFree »).
5. **Autoriser l'arrière-plan (batterie)**. Sur Xiaomi/MIUI, activez aussi « Démarrage automatique ».
6. Appuyez sur **ACTIVER LA TÂCHE** : AFree s'ouvre et la boucle démarre.
   Un bouton rouge ■ flottant permet d'arrêter sans quitter AFree (déplaçable). L'écran reste allumé pendant la tâche.
7. **DÉSACTIVER LA TÂCHE** (ou le bouton ■) arrête tout.

La tâche ne fait rien tant qu'AFree n'est pas au premier plan : si vous quittez AFree, elle se met en pause.

## Boucle

`[appuis sur l'onglet Shorts au départ] → J'aime → attente aléatoire → défilement → ...`

Vitesse par défaut : **0,3 s** d'attente et mode rapide activé (réglable).

**Fil qui tourne en boucle** : quand peu de nouvelles vidéos arrivent, le bot voit que les vidéos sont déjà aimées.
Après **10 vidéos déjà aimées d'affilée** (réglable, 0 = jamais), il appuie sur le bouton d'**actualisation** tout en haut
de l'écran (↻), attend le rechargement, puis reprend. Si l'actualisation ne ramène aucune nouvelle vidéo, l'attente
s'allonge (2,5 s → 8 s → 20 s) pour ne pas marteler AFree.

Réglages : attente min/max, probabilité de j'aime, limite par session, pause longue toutes les N vidéos,
actualisation (seuil et position du bouton ↻), position du bouton ❤ (en %), identifiant du bouton (facultatif).

## Compatibilité avec tous les téléphones

Les téléphones n'affichent pas AFree de la même façon (barre de navigation, ratio d'écran, accessibilité). Le bot
s'adapte tout seul :

1. Il essaie plusieurs **méthodes d'appui** sur le ❤ : position calibrée, clic d'accessibilité, appui au centre du
   bouton, 1re icône de la colonne de droite, appui long aux coordonnées par défaut.
2. Après un appui, il **vérifie le résultat** : couleur du cœur (Android 11+), état coché du bouton, compteur de
   j'aime sous le cœur. Il ne re-touche jamais « pour voir » : un 2e appui retirerait le j'aime.
3. Il **retient la méthode qui marche** sur ce téléphone et ne re-vérifie qu'une vidéo sur 10. Si elle cesse de marcher
   (mise à jour d'AFree), il réapprend.
4. Si un j'aime déjà donné est retiré par erreur (compteur −1), il le remet.

Le journal indique ce qui est fait : « J'aime confirmé (méthode … ; couleur 3 % → 62 %, compteur 53 → 54) ».

### Calibrage en un appui (solution universelle)

**Outils → Calibrer le bouton ❤ (1 appui)** : AFree s'ouvre, une consigne apparaît ; touchez le ❤ d'une vidéo.
La position exacte de CE téléphone est enregistrée et utilisée en priorité. Même chose pour le bouton ↻
(**Calibrer le bouton actualiser**). **Effacer le calibrage** remet l'apprentissage à zéro.

### Diagnostic

**Dump de l'écran** copie l'arbre de l'écran ET un résumé « diagnostic AfreeBot » (méthode apprise, bouton ❤ trouvé ou non,
compteur lu, bouton actualiser…). Collez-le pour comprendre pourquoi un téléphone se comporte autrement.

Positions par défaut : ❤ X 91,4 % · Y 46,9 % ; ↻ X 90,7 % · Y 8,0 % (mesurées sur un écran 1080×2400).

## Nouveautés 1.10.8 : Max éclair ≈ 1 s par vidéo, j'aime d'abord

- Attente après le défilement adaptée à la méthode d'appui : ~0,24 s si le j'aime se fait par clic d'accessibilité (insensible à l'animation), ~0,38 s si c'est un appui par geste (sinon l'appui est avalé par l'animation). Cadence visée : ≈ 0,8 à 1 s par vidéo, un j'aime à chaque vidéo.

## Nouveautés 1.10.7 : repli quand les gestes sont refusés (Honor 8X)

- Si le système refuse ou annule les gestes (appui / défilement) 2 fois de suite, le bot bascule sur les **actions d'accessibilité** : clic du bouton ❤ (ou de la 1re icône de la colonne) et défilement de la liste verticale des Shorts, sans aucun geste. Il retente un vrai geste toutes les 15 vidéos.
- Le journal note les refus : « Geste refusé par le système (n) : appareil, Android ».

## Nouveautés 1.10.6 : Max éclair utilise la méthode d'appui apprise

- Max éclair n'appuie plus « à l'aveugle » par coordonnées : il utilise la méthode apprise sur le téléphone (clic du bouton ❤ retrouvé juste avant l'appui, ou appui à l'écran si c'est celle-là qui marche), sans lire tout l'écran ni attendre de stabilité. Fonctionne ainsi sur tous les téléphones (y compris Android < 11 sans capture d'écran).
- Un seul contrôle raté (cœur pas orange après l'appui) → retour à la méthode complète pendant 12 vidéos ; 3 échecs → éclair désactivé.
- Le journal indique maintenant au démarrage : version, appareil, Android, taille d'écran.

## Nouveautés 1.10.5 : j'aime vérifié (Rapide / Sûr) + HUD doré

- **Rapide / Sûr** : avant d'appuyer, le cœur est contrôlé ; la vidéo n'est sautée que si deux lectures de suite le voient déjà orange (ou si le bouton indique « aimé »). Après l'appui, on vérifie que le cœur est devenu orange ; sinon nouvel appui (2 au plus). Jamais de 2ᵉ appui sur une vidéo qui a déjà son j'aime ; si le défilement est en retard, on attend que la vidéo change. Case « contrôler le cœur » activée par défaut (nouvelle clé : l'ancien réglage est ignoré). Max reste aveugle / éclair.
- **HUD** : or qui brille (reflet qui balaie le titre, cadre qui pulse) ; le bleu ciel est devenu vert.

## Nouveautés 1.10.4 : Max « éclair » (≈ 0,6 s par vidéo)

- Max n'a plus à relire l'écran à chaque vidéo : ❤ → défilement → ❤ … (départ du défilement fixe, aucun parcours de l'arbre d'accessibilité).
- Contrôle toutes les 8 vidéos : AFree au premier plan, écran = vidéo, la vidéo a bien changé, position réelle du cœur, et le cœur devient bien orange après l'appui. Tout doute (publicité, écran bloqué, appui sans effet) → retour à la méthode complète, puis nouvel essai.
- Case « Max éclair » décochable (décoché = ancien Max). Rapide et Sûr sont inchangés.

## Nouveautés 1.10.3 : le j'aime sur CHAQUE vidéo prime

- L'option « lire le cœur » (Ultra Rapide / Sûr) est **décochée par défaut** : le bot appuie sur ❤ à chaque vidéo, sans jamais en sauter une. Un appui sur une vidéo déjà aimée retire le cœur, mais AFree a déjà compté le j'aime (une seule fois par vidéo), donc rien n'est perdu.
- L'ancien réglage de la 1.10.2 est ignoré (nouvelle clé) : même si la case était cochée, elle repart décochée.

## Nouveautés 1.10.2 : HUD en une seule carte, Ultra sans retirer de j'aime, suivi patient

- **HUD** : une seule carte compacte à gauche (hors de la zone de défilement et du cœur) : mode + vitesse, ❤ total et j'aime/min, secondes par vidéo (moyenne des dernières vidéos), mini-graphique de la dernière minute, état en cours, puis 3 boutons à icônes vectorielles (pause/lecture, vitesse MAX/RAP/SÛR/OFF, ■ menu). Déplaçable en glissant la carte. HUD décoché = seul le petit bouton ■ comme avant.
- **Ultra Rapide / Sûr** : lit le cœur (capture rapide) ; s'il est déjà orange, la vidéo est seulement défilée (aucun j'aime retiré). Cœur illisible ou ambigu = on appuie quand même. **Max reste aveugle** (le plus rapide). Case « lire le cœur » décochable.
- **Suivre (chaîne et profil Shorts)** : le bot reste dans la page tant que le suivi charge ; il ne part que lorsque « Following » s'affiche et reste stable ~1,2 s. Aucun 2ᵉ appui avant 7 s (il annulerait le suivi en cours de chargement).

## Nouveautés 1.10.1 : Ultra fiabilisé + HUD (tout est décochable)
**Cases dans Réglages (chacune enregistrée tout de suite) : décochée = l'ancien comportement (1.9.x) exactement, cochée = le nouveau.**
- **Mode ULTRA** (Shorts, coché par défaut) : UN SEUL appui sur le ❤ par vidéo, sans lire sa couleur, sans capture, sans vérification, **sans jamais passer une vidéo**.
  La vitesse (Max ~0,7 s / **Rapide ~0,9 s** / Sûr ~1,2 s) est grisée quand Ultra est décoché. Ordres de grandeur, selon le téléphone et AFree.
- **Ultra : attendre que la vidéo ait changé** (coché par défaut) : avant d'appuyer, le bot vérifie que la vidéo affichée n'est plus la précédente
  (pseudo + légende). Si le défilement est en retard, il **attend** (≈1,5 s), puis **redéfile** (2 fois au plus) : **jamais un 2e appui sur la même vidéo**.
- Ultra utilise la **méthode d'appui apprise** sur le téléphone (clic du bouton, appui, appui long…), et touche quand l'écran ne bouge plus (un appui pendant
  l'animation du défilement est avalé). Si la méthode n'est pas encore connue, les premières vidéos se font en mode normal (vérifié) pour l'apprendre (« apprentissage » dans le HUD).
- Écran sans vidéo (publicité / chargement) : jamais touché ; en Ultra le bot relit jusqu'à 6 fois (chargement lent) avant de défiler. Le HUD / le compteur indiquent les écrans sans vidéo.
- **HUD** (coché par défaut) : à gauche de l'écran, 3 petits boutons (⏸ pause/reprise, vitesse MAX / RAP / SÛR / OFF, ■ menu/arrêt) + un petit texte à 2 lignes (mode, ❤ compteur, action).
  Le texte laisse passer toutes les touches ; les boutons sont à gauche, loin du ❤ (droite) et du défilement. ■ se déplace en le faisant glisser. Décoché : seul l'ancien bouton ■ reste.
  **OFF** (bouton vitesse) = Ultra désactivé = ancien mode.
- Ultra ignore : « % de j'aime », anti-doublons, attente min/max, mode Turbo. Le compteur compte les **appuis** (non vérifiés) : « [Ultra : N appuis] ».
- Shorts uniquement : les modes Vidéo / Chaîne gardent leur logique actuelle.

## Nouveautés 1.9.22 : jeton avec HEURE limite (« jusqu'à 23h »)

- Nouveau format de jeton (version 5) : date limite **+ heure limite** (par tranches de 10 min). Le jeton cesse de marcher à l'heure choisie ce jour-là (heure du téléphone du client, Madagascar = UTC+3), contrôlée aussi avec l'heure en ligne.
- Les jetons sans heure (format 4, « fin de journée ») continuent de marcher comme avant.
- Il faut cette version d'AfreeBot (1.9.22 ou plus) pour activer un jeton à heure limite ; l'Admin 2.2 l'indique.

## Nouveautés 1.9.21 : aide « Paramètre restreint » (Android 13+)

- L'assistant d'activation de l'accessibilité explique pas à pas comment lever le blocage « Paramètre restreint » (Infos de l'app → ⋮ → Autoriser les paramètres restreints), avec deux boutons : « 1 · Accessibilité » et « 2 · Infos de l'app ».
- Au retour des réglages, si le service n'est toujours pas actif sur Android 13+, une fenêtre propose directement la solution (bouton « Autoriser » vers les Infos de l'app, puis « Réessayer »).

## Nouveautés 1.9.20 : date vérifiée EN LIGNE (horloge reculée + réinstallation sans effet)

- **L'activation d'un jeton lit l'heure en ligne** (en-tête HTTP « Date » de google.com, cloudflare.com ou github.com, en HTTPS) et compare la date limite à CETTE heure, pas à celle du téléphone. Reculer l'horloge puis réinstaller ne permet donc plus de réactiver un jeton expiré.
- **Internet est nécessaire pour activer** (message clair sinon). L'activation est faite en arrière-plan : une fenêtre « Activation… » s'affiche.
- **Relevé périodique** (au plus toutes les 30 min, en arrière-plan, tant que l'application ou le service tourne) : si l'heure en ligne dépasse la fin de la licence, elle expire même si l'horloge du téléphone a été reculée ; si l'horloge est en retard sur l'heure en ligne, « Heure du téléphone incorrecte ».
- Les licences déjà activées (avant 1.9.20) continuent normalement.
- Nouvelle permission : **INTERNET**, utilisée uniquement pour lire l'heure (requête HEAD HTTPS ; aucune donnée personnelle ni jeton n'est envoyé).
- Limite restante : si le téléphone n'a jamais d'Internet et que l'horloge est reculée sans réinstallation, seule la détection de recul locale s'applique.

## Nouveautés 1.9.19 : jeton unique, lié à l'appareil, à date limite (plus de réutilisation)

- **Plus de « durée après activation »** : ce type se recomptait à chaque réinstallation (les données de l'application sont effacées à la désinstallation) et redonnait des jours. Un jeton est maintenant **toujours une date limite absolue** : réinstaller, effacer les données ou activer plus tard ne change pas la date de fin ; après la date, le jeton est refusé même sur un téléphone neuf.
- **Plus de jeton « public »** : le jeton doit porter le **code appareil** du client (« Code appareil » dans Licence). Il ne s'active que sur ce téléphone ; ailleurs : « Ce jeton est réservé à un autre appareil ».
- Anciens formats (durée, génération 1) et jetons sans appareil : refusés à l'activation avec un message clair. Une licence **déjà activée** continue jusqu'à sa fin.
- Renouvellement : un nouveau jeton (même appareil, date plus lointaine) prolonge la licence ; un jeton plus court ne la raccourcit pas ; ressaisir le même jeton ne rallonge rien.
- Date plancher (7/12/2026) : une horloge réglée avant cette date est considérée fausse (état « horloge »).
- Limite connue : sans serveur, un client qui recule l'horloge du téléphone juste après une réinstallation peut encore profiter de la période restante de SON jeton (jamais plus que la date du jeton, jamais sur un autre téléphone). Une vérification de l'heure en ligne pourrait la fermer.

## Nouveautés 1.9.18 : licence de génération 2 (anciens jetons refusés)

- AfreeBot n'accepte plus à l'activation les jetons distribués avant (génération 1) : message « Ce jeton est d'une ancienne génération… Demandez un nouveau jeton ». Seuls les jetons créés par **AfreeBot Admin 2.0 ou plus** (génération 2) s'activent.
- Une licence déjà activée sur un téléphone n'est pas touchée : elle continue jusqu'à sa date de fin.
- Format : l'octet de version du jeton passe à 3 (durée) et 4 (date limite), signé : on ne peut pas transformer un ancien jeton en jeton actuel. Les anciennes versions d'AfreeBot affichent « jeton illisible » pour les jetons de génération 2 (le client doit mettre à jour).

## Nouveautés 1.9.17 : longues sessions fiables, plus de j'aime retiré, Turbo optionnel

- **Reprise automatique** : le bot ne s'arrête plus sur un blocage (liste introuvable, page ou profil impossible à quitter, feuille de commentaires, gestes refusés, erreurs internes). Il remet son état à zéro, relance AFree et repart du début du mode choisi ; il ne s'arrête qu'après 6 reprises en 10 minutes. Journal : « Reprise automatique n/6 : … ».
- **AFree fermé ou planté** (écran d'accueil ou boîte système affichée plus de 20 s) : AFree est relancé automatiquement.
- **Modes Vidéo / Chaîne : fin de liste** : plus d'arrêt « tout est déjà traité ». Le bot remonte en haut (balayage vers le bas = actualisation) et attend de nouvelles vidéos (20 s, puis jusqu'à 2 min).
- **Mémoire des vidéos déjà aimées** : 400 → 8000 entrées, en mémoire vive (recherche instantanée), enregistrée toutes les 15 entrées et à l'arrêt. Avant, sur une longue session le fil bouclait et les vidéos anciennes étaient oubliées, donc ré-appuyées (j'aime retiré).
- **Relecture avant d'appuyer** : si la mémoire dit « déjà aimée » mais que le cœur paraît vide (AFree charge parfois l'état du cœur avec retard), le bot relit la couleur 0,55 s plus tard avant de toucher.
- **Mode Turbo** : ~1 j'aime par seconde, vérification d'un j'aime sur 4 seulement ; **désactivé par défaut** (à cocher dans les réglages).
- **Tâches par défaut** : j'aime seul (commentaires et suivis décochés par défaut).

## Nouveautés 1.9.16 : Turbo avec vérification à chaque j'aime, bouton « Réessayer »

- Mode Turbo (Shorts) : la vérification du j'aime est faite à CHAQUE vidéo (plus de j'aime retiré ou perdu sans le savoir). Seule la cadence est accélérée : la capture de vérification part ~170 ms après l'appui au lieu de 360 ms ; l'ancien « 1 vérification sur 6 » est supprimé.
- Réseau lent / AFree qui ne charge pas (écran noir + roue, bouton « Réessayer » ou Retry en haut) : le bot appuie sur ce bouton puis laisse 2,5 s à AFree pour recharger, avant de défiler ou d'actualiser.
- Cas observé chez un client (Galaxy A13, Android 13, AfreeBot 1.9.1) : AFree restait noir / en chargement. Mettre à jour vers la dernière version (attente de 45 s sur les profils, détection de blocage, actualisation du fil).

## Nouveautés 1.9.14 : plus de sortie d'AFree vers le bot (mode Chaîne / Vidéo)

- Cause : après un abonnement, le bot revenait à la liste avec la flèche, puis envoyait un 2e « retour » système trop vite : la liste était déjà affichée, donc AFree se fermait et l'écran AfreeBot réapparaissait.
- Un seul retour à la fois : le bot attend ~1,6 s que l'écran change avant d'en envoyer un autre ; le retour système n'est utilisé que si une page (profil / détail vidéo) est encore affichée.
- Plus de retour système « à l'aveugle » quand l'onglet Vidéos / Chaînes n'est pas trouvé.
- Filet de sécurité : si AFree se ferme juste après un retour du bot, AFree est relancé automatiquement (3 fois max) puis le travail reprend.

## Nouveautés 1.9.13 : AFree en français (« 95 mentions J'aime »)

- **Cause du « liste introuvable » chez les utilisateurs** (vue sur la vidéo envoyée) : AFree en français affiche les cartes
  « Betto • 95 **mentions J'aime** • 0 commentaires ». Le bot cherchait « N likes / N j'aime » (sans « mentions ») et ne reconnaissait
  aucune carte. Les lignes sont maintenant reconnues avec ou sans « mentions », « comm… » tronqué compris ; le compteur « N mentions
  J'aime » de la page vidéo est lu aussi. Les nombres de la clé viennent de ce qui suit chaque séparateur (le nom de la chaîne
  peut contenir des chiffres, ex. user_de47b6033aefcf08be47).
- Tout ce qui est de la 1.9.12 est inclus (lecture tolérante, onglets multilingues, diagnostic dans le Journal).

## Nouveautés 1.9.12 : « liste introuvable » (modes Vidéo / Chaîne)

- **Lecture tolérante de la liste** : si aucune ligne « chaîne • N likes • M comments » n'est reconnue (application dans une autre
  langue, texte découpé autrement), le bot accepte une ligne avec séparateur (• · |) et au moins deux nombres (Vidéo), ou « nombre +
  un mot » (Chaîne). Les deux premiers nombres servent alors de clé de la vidéo.
- **Plus de faux « liste introuvable »** : une carte hors de la zone idéale (34 %-78 %) est utilisée plutôt que rien.
- **Onglets Videos / Channels** reconnus en plusieurs langues et cherchés plus bas dans l'écran (74 %-99 %).
- **Journal** : quand la liste n'est pas trouvée, il note les textes vus à l'écran (haut en bas) ; le message d'arrêt dit d'ouvrir
  l'onglet Videos (ou Channels) dans AFree puis de relancer.

## Nouveautés 1.9.11 : mode Vidéo sans capture d'écran, clé unique par vidéo

- **Mode Vidéo sur les téléphones sans capture d'écran** (Android 10 et moins, ou capture refusée/désactivée) : avant, le bot
  s'arrêtait. Maintenant il vérifie le j'aime avec le compteur **« N likes »** affiché sous le titre : lu avant et après l'appui.
  N+1 = j'aime donné ; N-1 = la vidéo était déjà aimée, le bot **remet aussitôt** le j'aime (non compté) ; compteur illisible ou
  abrégé (1.2k) = il ne touche pas (sécurité). Il relit 3 fois avant de retoucher, jamais d'appui à l'aveugle.
- **Clé unique par vidéo** : chaîne + titre + nombres de j'aime et de commentaires (les vidéos « Vidéo sans titre » d'une même
  chaîne ne se masquent plus). Après un j'aime on mémorise l'état « +1 » ; une vidéo déjà aimée est mémorisée avec son état actuel.
  L'ancienne mémoire des vidéos n'est plus utilisée dans ce mode (chaque vidéo déjà traitée est revérifiée une fois).
- **Cadrage** : une carte n'est ouverte que si sa ligne d'info est dans 34 % - 78 % de la hauteur de l'écran.
- **Anti-blocage** étendu aux listes Vidéo / Chaîne (sans geste ~20 s : petit défilement et reprise).

## Nouveautés 1.9.9 : plus de profil ouvert par un balayage

- **Prévention** : le point de départ de chaque balayage (liste Vidéo / Chaîne, et fil des Shorts) est choisi **hors de tout petit
  élément cliquable** (avatar rond, icône, bouton), pour qu'un défilement n'ouvre jamais un profil.
- **Récupération** : si un profil / une chaîne s'ouvre quand on attend une liste ou une vidéo (ou une vidéo quand on attend une
  chaîne), le bot le reconnaît, **revient** (flèche en haut à gauche, ✕ en haut à droite pour une vidéo, retour système en
  alternance) et reprend la liste, au lieu de défiler sur la mauvaise page. Arrêt avec un message après 10 tentatives.

## Nouveautés 1.9.8 : message « Unable to update the like »

- Le message d'AFree « Unable to update the like / Check your connection and try again… » est reconnu : le bot touche **OK**,
  jette la lecture de couleur faite sous le message, relit le cœur une fois (le j'aime a pu être enregistré malgré le message :
  alors il est compté) puis, s'il n'est pas orange, **passe à la vidéo suivante** sans retoucher (non compté, retenté à un
  prochain passage). Valable aussi en mode Courte.

## Nouveautés 1.9.7 : modes Vidéo / Chaîne et suivi encore plus rapides

- Les attentes des modes Vidéo et Chaîne sont maintenant calculées **en temps réel** (et non en nombre de passages), avec des
  scrutations de 200-250 ms : ouverture de la carte, lecture du cœur, appui, relecture, retour (✕) et défilement enchaînés plus vite.
- **Preuve supplémentaire du j'aime Vidéo** : le « N likes » sous le titre (ex. 2 → 3) est lu avant/après l'appui ; il vient
  confirmer la couleur du cœur (jamais seul : il faut aussi une hausse d'orange).
- Suivre (profil des Shorts) : ouverture du profil, lecture du bouton, appui et retour raccourcis. L'attente maximale du bouton
  reste de 45 s (il arrive parfois après ~20 s).

## Nouveautés 1.9.6 : j'aime Vidéo plus sûr, vitesse maximale

- **J'aime du mode Vidéo** (même logique que Courte : jamais d'appui à l'aveugle, vérification par la couleur, essais multiples) :
  - la page vidéo est reconnue même sans la zone « Add a public comment » (compteurs de la rangée des boutons, ou bouton j'aime par
    sa description en haut de page) ;
  - si la carte ne s'ouvre pas : nouvel appui sur la miniature puis sur le titre ;
  - jusqu'à **4 appuis** avec 3 méthodes (appui court, appui long, appui sur le compteur), mais **toujours après une relecture de la
    couleur** : un cœur déjà orange (ou en hausse nette de ≥ 10 % par rapport à avant l'appui) n'est plus jamais retouché.
- **Vitesse** : attente min/max acceptée jusqu'à **0,05 s** (valeur par défaut des nouvelles installations : 0,1 s) ; défilement,
  vérification, lecture d'écran et boucle principale raccourcis. Limite physique : Android espace les captures d'écran d'~0,33 s,
  et chaque j'aime en demande 2 (avant / après).

## Nouveautés 1.9.5 : compteurs alignés, tâches par défaut

- **Compteurs** : un j'aime « envoyé sans erreur mais non vérifiable » est désormais compté dans le total (avant, il était
  seulement affiché à part, d'où un compteur du bot plus bas que celui d'AFree). Le détail « dont N non vérifié(s) » reste affiché.
  Nouveau bouton **Remettre les compteurs à zéro** (écran principal) pour comparer avec AFree à partir de 0.
- **Tâches par défaut** : j'aime + commentaires (Suivre décoché sur une installation neuve ; un réglage déjà enregistré est conservé).
- Commentaires : ouverture de la feuille, saisie et envoi un peu plus rapides (la vérification après envoi est inchangée).

## Nouveautés 1.9.4 : plus rapide, plus fiable

- **Plus rapide** : attentes fixes raccourcies partout (vérification du j'aime ~420 ms, défilement ~300-450 ms, profil / suivre,
  listes Vidéo et Chaîne). L'écart entre deux captures d'écran passe à 380 ms (limite Android ~333 ms).
- **Jamais de vidéo sans j'aime (Courte)** : si l'appui échoue ou n'a aucun effet, le bot réessaie tout de suite (2 fois) avant de
  passer. Un écran sans vidéo reconnue (chargement, retour de profil) est relu 2 fois avant de défiler, puis un seul indice suffit.
- **Anti-blocage** : si le bot ne fait plus aucun geste depuis ~20 s (hors pauses voulues), il repart de zéro sur l'écran courant
  (nouvelle lecture et nouvel appui) ; au 2e blocage de suite il défile.
- **Suivre (profil)** : attente par le temps (jusqu'à 45 s pour l'ouverture du profil comme pour le bouton Follow), nouvel appui sur
  le pseudo si le profil ne s'ouvre pas, et si le profil n'est jamais reconnu le bot recule proprement au lieu de défiler dessus.
- Modes Vidéo / Chaîne : plus de retour automatique « profil / commentaires ouverts par erreur » pendant ces modes.

## Nouveautés 1.9.3 : modes Vidéo et Chaîne, menu du bouton flottant

- **3 modes de travail** (Paramètres → carte *Mode de travail*, ou menu du bouton rose flottant) :
  - **Courte** : le fil des Shorts, comme avant (j'aime, suivre, commentaires).
  - **Vidéo** : onglet *Videos*. Le bot touche une vidéo, donne le **j'aime** (cœur **blanc** = pas encore → il touche ;
    **orange** = déjà fait → il ne touche pas), puis revient (✕ en haut à droite), fait un **petit défilement** et passe à la
    vidéo suivante. Ce mode exige la capture d'écran (Android 11+) pour lire la couleur du cœur.
  - **Chaîne** : onglet *Channels*. Le bot ouvre la première chaîne, touche **Follow** (« Follow » = pas encore ;
    **« Following »** = déjà suivie → il ne touche pas), puis revient (flèche en haut à gauche), défile un peu et ouvre la
    chaîne suivante. Le bouton Follow peut mettre ~20 s à apparaître : le bot attend jusqu'à ~35 s.
  - Ce qui est déjà traité (avant ou pendant) est mémorisé et **jamais retouché** ; « Oublier les vidéos / comptes mémorisés »
    remet tout à zéro. Arrêt automatique en fin de liste.
- **Bouton rose flottant** : un appui ouvre un menu **Cacher ce bouton · Courte · Vidéo · Chaîne · Arrêt** (le mode actif est
  coché ; « Cacher » rend le bouton invisible jusqu'au prochain démarrage ; « Arrêt » arrête la tâche).
- **Suivre (Shorts)** : le bot attend le bouton Follow jusqu'à ~35 s (au lieu de ~10 s).

## Nouveautés 1.9.2 : suivre par la couleur, erreur de commentaire, j'aime plus sûr

- **Suivre : la couleur décide.** Le libellé reste « Follow » même une fois le compte suivi : le bot lit donc la couleur du
  bouton (capture d'écran). **Orange plein = pas encore suivi → il touche** ; **gris / blanc = déjà suivi → il ne touche
  pas** et revient. Après l'appui il vérifie que le bouton n'est plus orange (suivi confirmé), puis revient aussitôt à la
  vidéo (flèche en haut). Le bouton arrive parfois tard : le bot l'attend jusqu'à environ 10 s au lieu d'abandonner.
- **« Unable to post comment / Please try again in a moment. »** : le bot touche **OK** (sinon il restait bloqué), puis
  retente l'envoi une fois ; au 2e refus le commentaire est abandonné (non compté) et la vidéo continue. Un commentaire n'est
  compté qu'environ 1,7 s après l'appui, si aucune erreur n'est apparue entre-temps.
- **J'aime** : si la couleur du cœur est illisible, le bot relit une fois l'écran avant d'appuyer (évite de retirer un j'aime
  déjà donné).
- Pour faire les 3 tâches sur CHAQUE vidéo : cochez j'aime, suivre, commentaires et « Ordre mélangé », et **décochez
  « Aléatoire »** (le mode aléatoire tire au hasard un sous-ensemble de tâches par vidéo).

## Nouveautés 1.9.1 : ordre équilibré, envoi du commentaire, suivi

- **Attente min / max** : la valeur la plus basse acceptée est maintenant **0,1 s** (avant : 0,2 s).
- **Icônes WhatsApp et Telegram** : les logos fournis sont utilisés (`res/drawable-nodpi/ic_contact_chat.png` = WhatsApp,
  `ic_contact_send.png` = Telegram, 128 × 128).

- **Ordre équilibré des tâches** (case « Ordre mélangé ») : sur chaque vidéo le bot fait j'aime + suivre + commentaire, mais
  l'ordre change à chaque vidéo de façon **équilibrée** : les 6 ordres possibles passent tous (sac mélangé), la 1re tâche n'est
  jamais la même que sur la vidéo précédente et le même ordre ne se répète jamais deux fois de suite. Le journal affiche
  « Ordre de cette vidéo : suivre → j'aime → commentaire ».
- **Commentaire : le bot appuie sur le bouton ORANGE « envoyer »** (capture d'écran, Android 11+) : il repère le bouton orange à
  droite du champ, le touche, puis vérifie qu'il n'est plus orange (champ vidé). Le commentaire n'est compté qu'après cette
  vérification, et ensuite seulement la feuille est fermée (✕).
  - Si aucun bouton orange n'apparaît (texte non pris en compte par AFree), le texte est effacé et **recollé** pour activer le bouton.
  - Si la capture n'est pas disponible : envoi classique (bouton reconnu, sinon coordonnées) puis ancienne vérification.
  - Jamais plus de 2 appuis par commentaire (pas de doublon) ; si le bouton reste orange, le commentaire n'est pas compté.
- **Suivre** : dès que le bouton Suivre est touché (ou que le compte est déjà suivi), le bot **revient aussitôt à la vidéo** avec la
  flèche de retour en haut à gauche (retour système en secours). Plus de défilement du profil.

## Nouveautés 1.9.0 : langues, WhatsApp et Telegram

- **Langue FR / EN** : carte **Langue** tout en haut des **Paramètres** (⚙). Le choix est enregistré et appliqué à tout
  l'écran, aux messages, aux boîtes de dialogue et à l'état du bot. Le journal technique reprend aussi la langue choisie.
  Les commentaires publiés sur AFree ne changent pas (ils restent ceux de la liste modifiable).
- **Licence : contact par WhatsApp et Telegram**, l'un sous l'autre, avec une icône (WhatsApp **+261322064574**, Telegram **@afreebotelegram**).
  - **WhatsApp** : ouvre la discussion avec le message et le **code appareil** déjà écrits.
  - **Telegram** : ouvre la discussion avec `@afreebotelegram` ; le message (avec le code appareil) est **copié** dans le presse-papiers, il suffit
    de le coller (Telegram ne permet pas de pré-écrire un message par lien). Sans l'application, le lien web `t.me` s'ouvre.
- Les icônes sont des PNG dans `res/drawable-nodpi/` (`ic_contact_chat.png`, `ic_contact_send.png`) : remplacez-les par
  d'autres images du même nom si besoin ; un PNG garde ses couleurs d'origine.
- Description du service d'accessibilité aussi en anglais (`values-en`, selon la langue du système Android).

## Nouveautés 1.8.0 : interface gamer

- **Nouvelle icône** (robot bleu au cœur rouge) : lanceur Android (adaptative, ronde, thématique) et logo de l'accueil.
- **Accueil épuré** : robot, **gros bouton power** façon application VPN (bleu au repos, vert avec ondes quand la tâche
  tourne), statistiques, et la **licence (jeton)**. Rien d'autre.
- **Bouton flottant ⚙ en bas à gauche** : ouvre le panneau **Paramètres** (accessibilité, application AFree, tâches,
  commentaires, outils, réglages, journal). Retour ou ‹ = fermer et enregistrer.
- Style gamer (type Opera GX) : fond sombre, néons bleu / rouge, coins coupés en diagonale, police condensée en majuscules.

## Nouveautés 1.7.2

- **Mode par défaut = tout ensemble** : j'aime + commentaire + suivre sur chaque vidéo, dans un **ordre différent à chaque
  vidéo** (case « Ordre mélangé », cochée par défaut). On peut cocher une seule tâche pour ne faire que celle-là.
- **Commentaires tournants** : les 10 modèles sont tous utilisés (ordre au hasard) avant qu'un modèle revienne.

## Nouveautés 1.7.1

- **Publicité / écran sans publication : aucun clic, plus strict** : un pseudo `@...` seul ne suffit plus pour croire à une
  vidéo (une publicité peut en afficher un). Il faut le bouton ❤, ou pseudo + compteurs, ou pseudo + au moins 2 icônes
  cliquables dans la colonne de droite.
- **Compteur de j'aime exact** : un j'aime sans aucune preuve (couleur, compteur et état illisibles) n'est plus compté dans
  « confirmés » ; il apparaît à part : « (+N non vérifié(s)) ».
- **Suivre** : le bot attend que le bouton Suivre soit chargé avant de conclure « déjà suivi ».

## Nouveautés 1.7.0

### J'aime : plus jamais de j'aime retiré
- **Vérification à chaque appui** (couleur du ❤ avant/après, état du bouton, compteur). Si l'appui a *retiré* un j'aime
  déjà donné, le bot **le remet aussitôt** et compte la vidéo comme « déjà aimée » (pas comme un j'aime).
- Seuil « déjà aimé » **appris sur ce téléphone** (couleur d'un vrai j'aime confirmé) et protégé contre les vidéos à fond
  orange (la couleur autour du bouton est comparée à celle du ❤).
- **Compteur exact** : un j'aime n'est compté qu'après vérification (jamais avant). Un j'aime refusé par AFree, sans effet
  ou retiré n'est pas compté. Le journal montre la preuve : `couleur 3% → 62%, compteur 30 → 31`.

### Actualisation
- Quand tout est déjà traité (N vidéos d'affilée, 10 par défaut), **ou** quand le défilement ne change plus l'écran
  (fin de la liste), **ou** après 4 écrans sans vidéo : le bot appuie sur le bouton **↻ actualiser** (attente 2,5 s → 8 s → 20 s).

### Publicités / écrans sans vidéo : aucun clic
- Le bot ne clique que s'il voit une **vraie publication** : pseudo `@...` en bas à gauche, compteurs (j'aime,
  commentaires) à droite, ou bouton ❤. Sinon (publicité, fil vide) : **aucun clic**, il défile.
- Si une publicité ouvre quand même une autre application (navigateur, Play Store…) juste après un appui, le bot revient
  tout seul : retour système ×3, puis relance d'AFree. Les défilements ne sont jamais considérés comme des appuis.

### Tâches (carte « Tâches du bot »)
Cochez **J'aime**, **Suivre**, **Commentaires**, et/ou **Aléatoire** :
- Tout ce qui est coché s'enchaîne sur chaque vidéo : **j'aime → commentaire → fermer les commentaires → profil de
  l'auteur → Suivre → défilement du profil → retour → vidéo suivante**.
- **Aléatoire** : chaque vidéo reçoit un mélange au hasard (au moins une tâche) des tâches cochées.
- **Commentaires** : une zone de texte contient **10 exemples standard** (un par ligne, modifiables). Le bot en choisit
  un au hasard (jamais deux fois le même d'affilée), l'écrit dans le champ d'AFree, envoie, puis ferme. Boutons
  « Coller des commentaires » (presse-papiers) et « Remettre les 10 exemples ».
- **Suivre** ne touche que le bouton exactement nommé *Follow / Suivre* (jamais *Following / Abonné* : pas de désabonnement).
  Un compte déjà suivi et une vidéo déjà commentée sont mémorisés (« Oublier les vidéos / comptes mémorisés » pour effacer).

### Android 16
Mesure de l'écran par `WindowMetrics`, copie des noeuds sans API retirée, service déclaré `isAccessibilityTool`
(mode Protection avancée d'Android 16), gestion du clavier à l'écran, aucune relance d'activité sans nécessité.
Sur Android 13+ : *Infos de l'app → ⋮ → Autoriser les paramètres restreints* avant d'activer l'accessibilité.

## Licence

AfreeBot demande un **jeton** fourni par l'administrateur (application **AfreeBot Admin**, dépôt `Afreebot-admi`).

Deux types de jetons :

- **Durée** (ex. 4 ou 30 jours) : les jours **commencent à l'activation** ; un jeton jamais utilisé n'expire jamais ;
  il **ne sert qu'une fois** (mémorisé, il ne peut plus être réutilisé) ; un nouveau jeton activé pendant une licence
  en cours **ajoute** ses jours.
- **Date limite** (ex. « jusqu'au 30 décembre ») : valable jusqu'à cette date **incluse**, pour tous les téléphones,
  nouveaux ou déjà activés. La date compte, pas le jour d'activation : ressaisir le jeton (réinstallation, données
  effacées) ne rallonge rien. Après la date, le jeton est refusé. Pratique à partager à plusieurs.

Dans les deux cas :
- Un jeton peut être **lié à un téléphone** (code appareil `A1B2-C3D4` affiché dans l'écran Licence).
- Le jeton est **signé** (ECDSA P-256) : AfreeBot ne contient que la clé publique, il peut vérifier un jeton mais
  jamais en fabriquer. Reculer l'heure du téléphone suspend la licence.
- Licence expirée ? Les boutons **WhatsApp** et **Telegram** ouvrent la discussion avec l'administrateur (code appareil déjà inscrit ou copié).

**Installer la clé publique (une seule fois)** : dans AfreeBot Admin → *Clé de signature* → *Copier la commande Termux*,
collez-la dans Termux (elle écrit `app/src/main/assets/license_pubkey.txt`, commit et push). Tant que ce fichier
contient `NON_CONFIGUREE`, l'application reste verrouillée.

Limite honnête : sans serveur, le « jeton déjà utilisé » (jetons à durée) est mémorisé sur le téléphone du client ; effacer
les données ou réinstaller permet de le ressaisir et de repartir pour la même durée. Les jetons à **date limite** n'ont pas ce
défaut. Pour une protection totale des jetons à durée il faut un registre en ligne.
Gardez ce dépôt **privé** : un dépôt public permet à n'importe qui de reconstruire l'application sans licence.

## Tests

`bash tests/run-tests.sh` (JVM, sans Android) : règles de texte, verdicts d'appui, apprentissage de la méthode,
simulation de plusieurs téléphones, format et signature des jetons, règles de licence. Lancé aussi par GitHub Actions
avant chaque build.

## Design et icône

Thème neon (cyan / rose / violet) assorti à l'icône : un petit robot neon adorable avec un cœur sur la poitrine.
Les sources sont dans `branding/` (`icon.svg`, `robot.svg`, aperçu `icon-512.png`). L'icône est fournie en
adaptative (Android 8+), ronde, et monochrome (icônes thématiques Android 13+).

## Sécurités de la boucle

- Un bouton déjà actif (case cochée) n'est jamais re-touché : pas de « dé-aimer ».
- Si le bouton ❤ est dans un grand conteneur cliquable (la vidéo), on tape au centre du bouton
  au lieu de cliquer le conteneur (ce qui mettrait la vidéo en pause).
- Si l'onglet Shorts disparaît après un appui, la boucle continue tout de suite.
- **Détection par la couleur du cœur** (Android 11+) : avant chaque j'aime, une petite capture d'écran vérifie si le
  cœur est orange (déjà aimé) ou vide. Orange → on ne touche pas ; vide → on aime. Rien n'est enregistré : seule la part
  de pixels orange est calculée. Si la capture est indisponible, le bot se rabat sur le texte et la mémoire des vidéos.
  Après une mise à jour, désactivez puis réactivez l'accessibilité pour que la permission de capture soit prise en compte.
- Anti-doublons : chaque vidéo aimée est mémorisée (pseudo + légende propre à la vidéo, 400 dernières). Si elle revient
  dans le fil, le bot ne la touche pas (un 2e appui retirerait le j'aime). Une légende automatique du type
  « Vidéo sans titre » ne permet pas de distinguer deux vidéos : dans ce cas la vidéo n'est jamais ignorée à tort.
  Case « anti-doublons » et bouton « Oublier » dans Réglages.
- Si AFree affiche « Unable to like the video », le message est fermé (OK) et le compteur est corrigé.
- Si un profil d'utilisateur s'ouvre par erreur, le bot revient en arrière (retour système, puis flèche de retour).
- Le texte « love/like/heart » d'une légende n'est jamais pris pour le bouton ❤ (seule la colonne de droite compte).
- Le défilement démarre à droite de la légende pour ne jamais toucher le pseudo/avatar.
- Arrêt automatique après 5 gestes refusés ou 8 erreurs internes consécutives.

## v1.10.9 : « toujours liker »
- **Garde-fou** : si 4 vidéos de suite passent SANS aucun appui sur le ❤ (lecture « déjà orange », mémoire « doublon », écran jugé « sans vidéo »), le bot passe en mode « toujours liker » : il touche le ❤ quand même (tous les modes : Max, Rapide, Sûr, Off). Seul l'état fiable « coché » d'un bouton accessible est encore respecté.
- Le mode s'arrête dès qu'un j'aime est confirmé (cœur orange après l'appui) ou après 8 appuis forcés.
- Reconnaissance d'une vidéo : la 1re icône cliquable de la colonne de droite suffit (hors publicité), plus seulement un bouton nommé « j'aime ».
- Mots de bouton ajoutés : favori, favorite, curtir, gefällt, mag ich, mi piace.
- Le journal indique « Aucun appui sur N vidéos… mode toujours liker » et « J'aime confirmé : retour au fonctionnement normal ».

## v1.10.10 : la vidéo ne défile pas → défilement renforcé, jamais un 2e appui
Constat (vidéo d'un téléphone Redmi Note 7 Pro, Android 10, stockage presque plein) : après un ❤, le défilement ne fait pas avancer la vidéo ; le bot restait sur la même vidéo et la retouchait.
- **Jamais un 2e appui sur la même vidéo** : si, après le ❤ et 2 défilements refaits, la vidéo est toujours là (même pseudo + légende), elle est marquée « bloquée » et n'est plus touchée tant qu'elle reste à l'écran. Un écran illisible ne vaut plus « la vidéo a changé ».
- **Défilement de plus en plus appuyé** à chaque échec : niveau 1 = geste long et lent (300-400 ms, jusqu'à 20 % de la hauteur) ; niveau 2 = très lent (520-670 ms) ; niveau 3 = action d'accessibilité « défiler » (1 fois sur 2) en alternance avec le geste très lent ; puis, après 6 essais, bouton ↻ (actualiser le fil). Une pause de 300 ms de plus après chaque geste renforcé.
- Après le 1er défilement refait, l'attente est réduite de moitié (on insiste au lieu d'attendre).
- Les écrans « sans vidéo reconnue » (hors publicité) utilisent aussi le défilement renforcé : 1er écran → niveau 1, 2e → niveau 2, 3e → niveau 3, 4e → actualisation (règle existante).
- **Rien ne change quand le défilement marche** : le geste habituel (90-130 ms en Ultra) reste le même ; le niveau revient à 0 dès qu'une autre vidéo apparaît.
- Le journal indique « Défilement renforcé niveau N (X ms) », « la vidéo ne bouge pas, elle ne sera pas retouchée » et « la vidéo défile de nouveau ».
- Limite : non testé sur un vrai téléphone. Si le problème continue : Réglages → « Dump de l'écran » pendant que la vidéo reste bloquée, puis « Partager le dernier dump » et copier le Journal.

## Nouveautés 1.12.0 : mise à jour en ligne

- Nouvelle carte **Mise à jour** dans les Paramètres + proposition automatique à l'ouverture (au plus toutes les 6 h).
- L'administrateur publie la version depuis l'application Admin (bouton « Publier ») : un fichier `update.json` **signé** (même clé que les jetons) est écrit à la racine du dépôt.
- L'appli ne propose que : produit `afreebot`, version plus récente, adresse `https://github.com/rochtony53-hub/Afree-bot/releases/download/…`, signature valide. Taille et SHA-256 du fichier sont revérifiés avant l'installation.
- Android demande toujours de confirmer l'installation (et d'autoriser « Installer des applis inconnues » une fois).
- Le workflow crée une release GitHub `v<versionName>` (APK + release.json) ; changer `versionCode`/`versionName` à chaque nouvelle version.
- Aucun changement des règles du robot, de la licence ni du service d'accessibilité.

## v1.11.2 : appui dès que le ❤ vide est là (sans attendre que la vidéo démarre)
- Avant : le bot attendait au moins 0,8 s (1,2 s si le téléphone ne lit pas la couleur du ❤) après l'arrivée de la vidéo. **Maintenant : dès que le ❤ est présent, actif, stable (2 lectures identiques de suite) et VIDE, il appuie** (Android sans lecture de la couleur : 0,4 s). La vidéo n'a plus besoin d'être en lecture.
- Inchangé : jamais d'appui sur un ❤ déjà orange, vérification orange après l'appui, attente sans limite si le ❤ n'est pas prêt, défilement ~0,1 s après le j'aime.

## v1.11.1 : flow « j'aime d'abord, puis défilement immédiat » (demandé)
- **On attend le ❤ aussi longtemps qu'il faut** (secondes ou minutes) : plus d'abandon au bout de 14 s, plus d'abandon après 4 appuis. Tant que le j'aime n'est pas fait (ou que la vidéo est déjà aimée), **le bot ne défile JAMAIS**. Le journal écrit « Pro : j'attends toujours le j'aime… » toutes les 60 s (avec la raison : bouton ❤ introuvable / inactif / écran pas stable).
- **Défilement ~0,1 s après le j'aime** (confirmé orange, ou déjà aimé) : délai plafonné à 0,1 s puis défilement (avant : délai des Réglages + 0,12 s).
- Après 4 appuis sans ❤ orange : pas de rafale, une nouvelle série d'appuis toutes les 20 s.
- Le chien de garde n'interrompt plus l'attente du j'aime ; le « défilement forcé après 90 s sur la même vidéo » ne joue que lorsque le j'aime est déjà fait et que le défilement reste sans effet.
- Limites : Android qui ne permet pas de lire la couleur du ❤ : l'appui est considéré « envoyé » 0,8 s après (comme avant, non vérifiable). Une vidéo dont le ❤ n'existe jamais (j'aime désactivé) bloque le bot jusqu'à intervention : voir le journal.

## v1.11.0 : fiabilité (Rapport, Test 1 vidéo, surveillance, taux de réussite, règles en ligne, longue durée)
- **Rapport** : bouton « Partager le Rapport » (et « Copier ») : version d'AfreeBot, téléphone, Android, version d'AFree, réglages, compteurs, taux de réussite, dernier test, début du dernier dump, 220 dernières lignes du journal. Tout jeton de licence est masqué automatiquement.
- **Test 1 vidéo** : ouvre AFree et vérifie : service connecté, licence, gestes autorisés, écran lisible, AFree au premier plan, ❤ trouvé et disponible, état du ❤, vérification de la couleur possible ou non. Résultat ✓/✗ + « PRÊT / PROBLÈME » dans une fenêtre, avec bouton Rapport. Il ne touche à aucun bouton (lecture seule).
- **Surveillance renforcée** : (1) aucune action → relance du travail, 3e et 5e fois AFree remis au premier plan, 6e fois reprise automatique ; (2) **même vidéo depuis 90 s** alors que des gestes partent → défilement forcé, puis relance d'AFree, puis reprise automatique.
- **Taux de réussite** : sur les 15 dernières vidéos, j'aime confirmé/envoyé ÷ (confirmé + envoyé + abandonné) ; « déjà aimé » n'est pas compté. En dessous de **60 %** (au moins 10 vidéos) le bot **s'arrête** avec le message correspondant. Case à décocher dans « Fiabilité ». Le taux est écrit dans le journal et dans le Rapport.
- **Règles en ligne (`rules.json`)** : AfreeBot télécharge `rules.json` (dépôt `Afree-bot`, branche `main`, HTTPS) au plus toutes les 6 h et **ajoute** ses mots aux listes intégrées : `like_words`, `not_like_words`, `liked_labels`, `ad_words` (3 à 40 caractères, 60 par liste, 20 Ko maximum). Rien n'est jamais remplacé ni exécuté ; fichier invalide = ignoré. Pour corriger un libellé après une mise à jour d'AFree : modifiez `rules.json`, augmentez `version`, poussez sur GitHub. Case et bouton « Mettre à jour maintenant » dans « Fiabilité ».
- **Longue durée** : l'écran reste allumé pendant que le bot travaille (case) ; bouton batterie « sans restriction » (demande directe) ; bouton « Démarrage automatique » (Xiaomi/Redmi/Poco, Oppo, Huawei, Vivo, sinon infos de l'app) ; guide (verrouiller l'app dans les récents, Samsung…). Permission ajoutée : `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
- Non essayé sur un vrai téléphone. Tests JVM : Règles 298, Licence 73, Fiabilité 36 (Health, RulesJson, Rapport/masquage, mots ajoutés).

## v1.10.18 : « Écran illisible » (fenêtre d'AFree introuvable)
- Cause : le message « Écran illisible, nouvel essai… » apparaît quand Android ne donne **aucune fenêtre active** au bot (`getRootInActiveWindow()` = null) alors qu'AFree est bien affiché. Sans fenêtre, le bot ne voit ni le ❤ ni le compteur : il ne peut ni aimer ni confirmer.
- Correctif 1 : le service demande aussi la lecture des **fenêtres interactives** ; si la fenêtre active est nulle, le bot cherche la fenêtre d'application d'AFree dans la liste des fenêtres et la lit.
- Correctif 2 (si toujours illisible) : essais toutes les 1 s ; au 5e et au 12e essai, **AFree est remis au premier plan** (aucun appui ni balayage) ; au 20e (~25 s), reprise automatique (déjà existante : max 6 en 10 min).
- Journal : au 3e essai puis tous les 10 essais, la liste des fenêtres vues par Android est écrite (« Écran illisible (n) ; fenêtres : [type … actif … paquet] ») ; « Écran de nouveau lisible après n essais » quand ça revient. Envoyez ces lignes si ça persiste.
- Non essayé sur un vrai téléphone. Le mode pro n'a pas changé : il ne défile qu'après un j'aime confirmé, ou après 14 s sans pouvoir l'obtenir (écran illisible = pas de j'aime possible).

## v1.10.17 : jeton « public » de nouveau accepté (court, 31 jours maximum)
- Un jeton **sans code appareil** (« public ») s'active de nouveau, sur n'importe quel téléphone, **à condition que sa fin soit à 31 jours au plus de l'heure en ligne** au moment de l'activation. Plus long : message « Ce jeton public est trop long (31 jours maximum) ».
- Date limite et/ou heure limite : comme les jetons personnels (heure en ligne, anti-recul d'horloge, réinstallation sans gain de jours).
- Jeton lié à un appareil : inchangé (code appareil obligatoire, durée libre). Anciens formats (durée, génération 1) : toujours refusés.
- L'Admin émet ces jetons à partir de la version 2.5.2 (case « Jeton public », produit AfreeBot) ; le jeton public n'est pas envoyé au cloud et n'est pas compté comme vendu.

## v1.10.16 : retour de l'ancien numéro WhatsApp
- Le bouton **WhatsApp** (et le numéro de la carte Licence) redevient **+261322064574** ; le lien du nouveau numéro (v1.10.14) est retiré. Telegram inchangé. Le mode unique « pro » de la v1.10.15 est conservé tel quel.

## v1.10.15 : MODE UNIQUE « pro » (attendre le ❤ disponible, appuyer, confirmer orange, puis défiler)
Problème (mise à jour d'AFree) : le bouton ❤ n'est **pas disponible** tant que la vidéo n'est pas lancée. Le bot appuyait trop tôt (appui ignoré), notait la vidéo comme « déjà aimée », puis défilait : aucun j'aime, et la mémoire empêchait de réessayer.
- **Tous les modes sont supprimés** (Ultra Max / Rapide / Sûr, Max éclair, Turbo, mode rapide, « toujours liker », anti-doublons réglable) : ils sont masqués dans les Réglages et ne sont plus utilisés ; la pastille bleue de vitesse du HUD disparaît, le HUD affiche « PRO ». Les modes de travail COURTE / VIDÉO / CHAÎNE restent.
- **Un seul fonctionnement, pour chaque vidéo (Shorts)** :
  1. **Attendre que le ❤ soit disponible** : bouton trouvé, **actif** (`enabled`, si le téléphone l'expose), écran stable sur 2 lectures, vidéo à l'écran depuis au moins 0,8 s (1,2 s si le téléphone ne peut pas lire la couleur).
  2. Si le ❤ est **déjà orange** (couleur, bouton coché, libellé « Unlike / Aimé… », bouton sélectionné) : on ne touche à rien.
  3. Sinon on **appuie**, puis on **lit le ❤** : orange = **confirmé** ; pas orange = on attend **au moins 1 s** et **2 lectures** (le coloriage peut tarder, un rappui trop tôt retirerait le j'aime), puis on **rappuie** (4 appuis au plus).
  4. **On ne défile qu'après la confirmation orange.** Si rien n'est confirmé en **14 s**, on passe à la vidéo suivante **sans la compter ni la mémoriser** (pour ne pas rester bloqué).
- **La mémoire « vidéo déjà aimée » n'est écrite qu'après confirmation** (avant : dès l'appui).
- Android 11+ : confirmation par la **couleur** du ❤ (capture d'écran). Android 10 : pas de lecture de couleur ; confirmation par bouton coché / compteur de j'aime ; sinon « envoyé, non vérifiable » (compté à part) après 0,8 s.
- Le journal écrit `Pro : appui N … je vérifie`, `J'aime confirmé #…`, `Pro : j'aime NON confirmé…`, `Pro : cœur déjà aimé […]`.
- Le défilement se fait ~0,8 s après la confirmation (puis l'attente min/max réglée). Non testé sur un vrai téléphone ni avec la version actuelle d'AFree.

## v1.10.14 : nouveau numéro WhatsApp
- Le bouton **WhatsApp** (et le texte du numéro dans la carte Licence) utilise désormais **+261386610309** (https://wa.me/261386610309) à la place de l'ancien +261322064574. Telegram est inchangé. Rien d'autre n'est modifié.

## v1.10.13 : thème clair façon AFree (plat, sans lueur), logo fixe et plus petit
Demande : même allure que l'application AFree (capture), logo qui ne bouge plus et plus petit, plus de lueurs qui s'étalent.
- **Logo fixe** : l'animation de flottement du robot est supprimée (thèmes clair et sombre) ; le logo passe de 72 à 44 dp, le titre de 30 à 22 sp (thème clair).
- **Thème clair façon AFree** : fond gris-bleu clair (#F6F7FB), panneaux pêche (#FDE9D8) à coins arrondis et bordure fine, champs blancs, texte presque noir (#111827), accent ORANGE (#F97316) ; boutons pleins orange unis, sans dégradé. Les coins « coupés » (style gamer) deviennent des coins arrondis en thème clair.
- **Aucune lueur en thème clair** : plus d'ombre de lueur sous le titre, les chiffres des statistiques et les boutons ; le gros bouton power est un disque plein orange (vert quand la tâche tourne) avec symbole blanc, sans halo ni ondes (170 dp au lieu de 220) ; le bouton Paramètres est un disque orange avec engrenage blanc.
- Le thème sombre d'origine reste identique (hors logo fixe), choisissable dans Paramètres > Thème.
- **Détection « déjà aimé » renforcée (tous les Android)** : le bot ne touche jamais un ❤ déjà donné. Signes lus sur le bouton : (1) coché ; (2) libellé « Unlike / Liked / Aimé / Je n'aime plus / Déjà aimé / Retirer le j'aime » (AVANT, un tel libellé faisait « perdre » le bouton et le bot touchait alors la 1re icône de la colonne de droite, donc le ❤ : il retirait le j'aime) ; (3) bouton « sélectionné » (pris en compte seulement après avoir vu le ❤ non sélectionné au moins une fois, pour éviter un faux « déjà aimé » permanent) ; en plus de la mémoire des vidéos déjà aimées (si « éviter les doublons ») et de la couleur du cœur (Android 11+). Valable en Ultra, en mode normal et en éclair (contrôle). Le journal écrit la raison.
- **Journal « Cœur lu »** : au début de chaque session, 4 lignes montrent ce que le téléphone expose du ❤ (coché / sélectionné / libellé). Utile si un téléphone (Android 10) n'expose rien : envoyer ces lignes.
- Limite : sur Android 10, si AFree n'expose AUCUN état du ❤ (ni coché, ni sélectionné, ni libellé), un j'aime donné à la main avant le bot ne peut pas être reconnu (seule la mémoire du bot protège).
- Les règles de suivre, commentaire et défilement ne sont pas modifiées. Non testé sur un vrai téléphone.

## v1.10.12 : défilement plein, commentaire confirmé, HUD noir et vif, thème clair orange
- **Défilement beaucoup plus long** : le doigt part vers 84-87 % de la hauteur et monte jusqu'à 10-14 % (≈ 73 % de la hauteur, avant ≈ 45 %). Plus de la moitié de la page : la vidéo « prend » même si le téléphone est lent ou perd la vitesse du geste (avant, elle bougeait un peu puis revenait). Durée un peu plus longue pour garder la même vitesse du doigt (Ultra 160-209 ms). Renforcé : 6,5-9,5 % puis 3,5-6,5 % de la hauteur, zone de départ différente à chaque niveau.
- **Réaction plus rapide** : si la vidéo ne change pas, on redéfile après ≈ 9 lectures (≈ 1,1 s) au lieu de 12.
- **Jamais de j'aime retiré** (1.10.11, conservé) : ❤ contrôlé avant d'appuyer (bouton coché, mémoire des vidéos déjà aimées, couleur du cœur sur Android 11+ ; « Contrôler le cœur » est actif par défaut), et le garde-fou « toujours liker » ne force plus un appui sur une vidéo déjà aimée.
- **Commentaire : on ne quitte la feuille que lorsqu'il est vraiment parti** (comme « Following » pour suivre) : champ vide ET commentaire visible dans la liste (≥ 1,2 s après l'appui) ; champ vide mais pas encore visible : on patiente jusqu'à 3,5 s ; texte encore dans le champ : on attend jusqu'à 6 s (envoi en cours, ni sortie ni 2e appui), puis un 2e appui au plus, puis abandon sans compter.
- **HUD** : fond noir, bordure noire épaisse et nette sur toutes les lettres, rose vif, bleu vif, titre doré brillant, cadre doré qui pulse, billes d'argile 3D ; même taille, rien ne dépasse de la carte.
- **Thème clair par défaut** : fond crème, tous les panneaux ORANGE, textes foncés ; carte « Thème » dans les Paramètres pour revenir au thème sombre.
- Non testé sur un vrai téléphone.

## v1.10.11 : jamais de j'aime retiré, défilement plus long, HUD en argile 3D
Demandes : le bot retirait encore des j'aime (il touchait le ❤ sans regarder s'il était déjà donné), le défilement doit être plus long (la vidéo restait sur un Redmi 7), et le HUD doit être en 3D avec des lettres en relief, sans grandir.
- **Le garde-fou « toujours liker » (1.10.9) ne force plus jamais un appui sur une vidéo déjà aimée.** Avant, 4 vidéos « déjà aimées » de suite le faisaient toucher le ❤ quand même (donc retirer des j'aime). Maintenant, « déjà aimée / doublon » n'entre plus dans ce garde-fou ; il ne sert qu'aux écrans « sans vidéo reconnue ».
- **Ultra ne touche jamais un cœur déjà donné, sur tous les Android** : (1) bouton accessible coché, (2) vidéo déjà aimée par le bot (mémoire pseudo + légende, si « éviter les doublons » est actif), (3) couleur du cœur (Android 11+, Rapide / Sûr avec « contrôler le cœur »). Le journal indique la raison : « Ultra : cœur déjà aimé [bouton coché / déjà aimée par le bot (mémoire) / couleur du cœur] ».
- **Limite connue** : sur Android 10 (ex. Redmi Note 7 Pro) la couleur du cœur ne peut pas être lue ; une vidéo aimée AVANT par la personne elle-même (hors mémoire du bot) ne peut donc pas être reconnue. Le mode Max éclair reste aveugle par conception (pas de lecture entre deux vidéos).
- **Défilement plus long** : le geste habituel monte jusqu'à 14-20 % de la hauteur (avant : 26-32 %), durée un peu plus longue pour garder la même vitesse du doigt (Ultra 110-159 ms, avant 90-129). Le point de départ du doigt ne change pas.
- **Défilement renforcé** (vidéo qui ne bouge pas) : même escalade qu'en 1.10.10 mais plus longue (arrivée 9-13 % puis 5-9 %), et **chaque niveau change la zone de départ du doigt** (centre, gauche, droite) : si une zone avalait le geste, le suivant part ailleurs.
- **HUD « argile 3D »** : carte bombée (ombre portée, reflet en haut, ombre en bas, cadre doré qui pulse), lettres gonflées avec contour sombre, ombre et reflet, mini-graphique en creux avec barres arrondies, 3 boutons en billes d'argile (vert, bleu, rose). Même taille qu'avant (la carte ne grandit pas).
- Non testé sur un vrai téléphone (l'aperçu du HUD n'est qu'une image approximative).

## Build et signature

- Push sur `main` → GitHub Actions construit `AfreeBot.apk`.
- Signature stable (mises à jour sans désinstaller) : lancez **une fois** `bash setup-signing.sh` dans Termux.
  Il crée la clé, enregistre les secrets `AFREEBOT_KEYSTORE_BASE64` et `AFREEBOT_KS_PASS`, et sauvegarde la clé
  dans `Download/`. **Conservez cette sauvegarde** : sans elle, impossible de mettre l'APK à jour.

## Avertissement

AFree peut détecter l'automatisation et restreindre un compte. Utilisation sous votre responsabilité.
